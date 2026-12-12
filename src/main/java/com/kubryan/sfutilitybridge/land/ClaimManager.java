package com.kubryan.sfutilitybridge.land;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.service.ServiceResult;
import org.bukkit.Bukkit;
import org.bukkit.HeightMap;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.regex.Pattern;

/**
 * 領地核心管理器：管理空間索引、面積額度、建立/刪除/改名、Flag 判定與安全存檔。
 */
public final class ClaimManager {

    public static final String USE_PERMISSION = "sfutilitybridge.land.use";
    private static final Pattern SAFE_NAME_PATTERN =
            Pattern.compile("^[a-zA-Z0-9_\\-\\u4e00-\\u9fa5]{1,16}$");
    private static final long AUTO_SAVE_INTERVAL_TICKS = 20L * 60L * 2L; // 每 2 分鐘自動非同步存檔一次

    public record CreationResult(boolean success, @Nullable Claim claim, ServiceResult message) {}

    private final SFUtilityBridge plugin;
    private final LandSettings settings;
    private final ClaimRepository repository;
    private final FlagResolver flagResolver;
    private final PlaytimeManager playtimeManager;

    private final Map<UUID, PlayerLandProfile> profiles = new ConcurrentHashMap<>();
    private final Map<UUID, Claim> claimsById = new ConcurrentHashMap<>();
    private final Map<UUID, Set<UUID>> claimIdsByOwner = new ConcurrentHashMap<>();
    // 空間索引：worldName(lowercase) -> chunkKey(x,z) -> 涵蓋該區塊的領地清單
    private final Map<String, Map<Long, List<Claim>>> chunkIndex = new HashMap<>();

    private volatile boolean dirty = false;
    private final AtomicLong dirtyVersion = new AtomicLong(0L);
    private BukkitTask autoSaveTask;

    public ClaimManager(SFUtilityBridge plugin) {
        this.plugin = Objects.requireNonNull(plugin, "plugin");
        this.settings = new LandSettings(plugin);
        this.repository = new ClaimRepository(plugin);
        this.flagResolver = new FlagResolver(settings, claimsById::get);
        this.playtimeManager = new PlaytimeManager(plugin, settings, this::getOrCreateProfile, this::markDirty);
        loadFromDisk();
    }

    public void start() {
        playtimeManager.start();
        if (autoSaveTask != null) {
            autoSaveTask.cancel();
        }
        autoSaveTask = Bukkit.getScheduler().runTaskTimer(
                plugin,
                () -> {
                    if (dirty) {
                        saveAsync();
                    }
                },
                AUTO_SAVE_INTERVAL_TICKS,
                AUTO_SAVE_INTERVAL_TICKS
        );
    }

    public void reload() {
        settings.reload();
        if (settings.isEnabled()) {
            playtimeManager.start();
        } else {
            playtimeManager.stop();
        }
    }

    public void shutdown() {
        playtimeManager.stop();
        if (autoSaveTask != null) {
            autoSaveTask.cancel();
            autoSaveTask = null;
        }
        saveSync();
    }

    public LandSettings settings() { return settings; }
    public FlagResolver flagResolver() { return flagResolver; }
    public PlaytimeManager playtimeManager() { return playtimeManager; }
    public boolean isDegradedMode() { return repository.isDegradedMode(); }

    public boolean canUseLand(Player player) {
        return player != null && (player.isOp()
                || player.hasPermission(USE_PERMISSION)
                || player.hasPermission("sfutilitybridge.use"));
    }

    // =========================================================================
    // 面積額度與玩家資料
    // =========================================================================

    public PlayerLandProfile getOrCreateProfile(UUID playerUuid) {
        return profiles.computeIfAbsent(playerUuid, id -> new PlayerLandProfile(id, 0L, false, 1));
    }

    public long getMaxAllowedArea(UUID playerUuid) {
        PlayerLandProfile profile = getOrCreateProfile(playerUuid);
        long activeMinutes = profile.activePlaytimeSeconds() / 60L;
        long bonus = (activeMinutes * settings.areaPerHour()) / 60L;
        return Math.min(settings.maxArea(), settings.initialArea() + bonus);
    }

    public long getUsedArea(UUID playerUuid) {
        if (playerUuid == null) {
            return 0L;
        }
        long total = 0L;
        for (Claim claim : claimsById.values()) {
            if (claim.isSubClaim()) {
                continue;
            }
            if (claim.owner().equals(playerUuid)) {
                total += claim.ownerUsedArea();
            } else {
                total += claim.getContribution(playerUuid);
            }
        }
        return total;
    }

    public long getContributedAreaToOthers(UUID playerUuid) {
        if (playerUuid == null) {
            return 0L;
        }
        long total = 0L;
        for (Claim claim : claimsById.values()) {
            if (!claim.isSubClaim() && !claim.owner().equals(playerUuid)) {
                total += claim.getContribution(playerUuid);
            }
        }
        return total;
    }

    public long getRemainingArea(UUID playerUuid) {
        return Math.max(0L, getMaxAllowedArea(playerUuid) - getUsedArea(playerUuid));
    }

    // =========================================================================
    // 空間索引查詢
    // =========================================================================

    public @Nullable Claim getClaimById(UUID claimId) {
        return claimsById.get(claimId);
    }

    public @Nullable Claim getClaimAt(Location location) {
        if (location == null || location.getWorld() == null) {
            return null;
        }
        return getClaimAt(location.getWorld().getName(), location.getBlockX(), location.getBlockZ());
    }

    public @Nullable Claim getClaimAt(String worldName, int blockX, int blockZ) {
        if (worldName == null) {
            return null;
        }
        Map<Long, List<Claim>> worldMap = chunkIndex.get(worldName.toLowerCase(Locale.ROOT));
        if (worldMap == null) {
            return null;
        }
        List<Claim> bucket = worldMap.get(chunkKey(blockX >> 4, blockZ >> 4));
        if (bucket == null || bucket.isEmpty()) {
            return null;
        }
        Claim matchedMain = null;
        for (Claim claim : bucket) {
            if (claim.contains(worldName, blockX, blockZ)) {
                if (claim.isSubClaim()) {
                    return claim; // 子領地優先於父領地
                }
                matchedMain = claim;
            }
        }
        return matchedMain;
    }

    public List<Claim> getPlayerClaims(UUID ownerUuid) {
        Set<UUID> ids = claimIdsByOwner.get(ownerUuid);
        if (ids == null || ids.isEmpty()) {
            return List.of();
        }
        List<Claim> list = new ArrayList<>(ids.size());
        for (UUID id : ids) {
            Claim claim = claimsById.get(id);
            if (claim != null) {
                list.add(claim);
            }
        }
        list.sort(Comparator.comparingLong(Claim::createdAt));
        return list;
    }

    public boolean hasOverlap(String worldName, int minX, int maxX, int minZ, int maxZ) {
        return hasOverlapExcluding(null, worldName, minX, maxX, minZ, maxZ);
    }

    public boolean hasOverlapExcluding(@Nullable UUID excludeClaimId, String worldName, int minX, int maxX, int minZ, int maxZ) {
        Map<Long, List<Claim>> worldMap = chunkIndex.get(worldName.toLowerCase(Locale.ROOT));
        if (worldMap == null || worldMap.isEmpty()) {
            return false;
        }
        int cMinX = minX >> 4;
        int cMaxX = maxX >> 4;
        int cMinZ = minZ >> 4;
        int cMaxZ = maxZ >> 4;
        Set<UUID> checked = new HashSet<>();

        for (int cx = cMinX; cx <= cMaxX; cx++) {
            for (int cz = cMinZ; cz <= cMaxZ; cz++) {
                List<Claim> bucket = worldMap.get(chunkKey(cx, cz));
                if (bucket == null) {
                    continue;
                }
                for (Claim existing : bucket) {
                    if (excludeClaimId != null && excludeClaimId.equals(existing.id())) {
                        continue;
                    }
                    if (checked.add(existing.id()) && existing.overlaps(worldName, minX, maxX, minZ, maxZ)) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    // =========================================================================
    // 建立、刪除、改名與傳送點計算
    // =========================================================================

    public CreationResult createClaim(Player player, World world, int x1, int z1, int x2, int z2) {
        if (!canUseLand(player)) {
            return new CreationResult(false, null, ServiceResult.noPermission());
        }
        if (!settings.isEnabled()) {
            return new CreationResult(false, null, ServiceResult.fail("messages.land-disabled", "&c領地系統目前已停用。"));
        }
        if (repository.isDegradedMode()) {
            return new CreationResult(false, null, ServiceResult.fail("messages.land-degraded", "&c領地資料目前處於保護降級模式，暫時無法建立新領地，請聯繫管理員。"));
        }
        if (world == null || !settings.isWorldAllowed(world.getName())) {
            return new CreationResult(false, null, ServiceResult.fail("messages.land-world-not-allowed", "&c此世界不允許建立領地。"));
        }

        int minX = Math.min(x1, x2);
        int maxX = Math.max(x1, x2);
        int minZ = Math.min(z1, z2);
        int maxZ = Math.max(z1, z2);
        int width = maxX - minX + 1;
        int depth = maxZ - minZ + 1;

        if (width < settings.minWidth() || depth < settings.minDepth()) {
            return new CreationResult(false, null, ServiceResult.fail(
                    "messages.land-too-small",
                    "&c領地尺寸過小（目前 %width%×%depth%，最小需 %minWidth%×%minDepth%）。",
                    Map.of(
                            "%width%", String.valueOf(width),
                            "%depth%", String.valueOf(depth),
                            "%minWidth%", String.valueOf(settings.minWidth()),
                            "%minDepth%", String.valueOf(settings.minDepth())
                    )
            ));
        }

        UUID ownerUuid = player.getUniqueId();
        List<Claim> owned = getPlayerClaims(ownerUuid);
        if (owned.size() >= settings.maxClaimsPerPlayer()) {
            return new CreationResult(false, null, ServiceResult.fail(
                    "messages.land-max-claims",
                    "&c你已達到領地數量上限（%max% 塊）。",
                    Map.of("%max%", String.valueOf(settings.maxClaimsPerPlayer()))
            ));
        }

        long area = (long) width * (long) depth;
        long remaining = getRemainingArea(ownerUuid);
        if (area > remaining) {
            return new CreationResult(false, null, ServiceResult.fail(
                    "messages.land-insufficient-area",
                    "&c剩餘領地面積不足（需要 %need% 格，目前剩餘 %remaining% 格）。",
                    Map.of(
                            "%need%", String.valueOf(area),
                            "%remaining%", String.valueOf(remaining)
                    )
            ));
        }

        if (hasOverlap(world.getName(), minX, maxX, minZ, maxZ)) {
            return new CreationResult(false, null, ServiceResult.fail(
                    "messages.land-overlap",
                    "&c選取範圍與既有領地重疊，請調整位置後重試。"
            ));
        }

        PlayerLandProfile profile = getOrCreateProfile(ownerUuid);
        int number = profile.allocateNextClaimNumber();
        String defaultName = "領地 " + number;
        long now = System.currentTimeMillis();

        Claim claim = new Claim(
                UUID.randomUUID(),
                ownerUuid,
                defaultName,
                world.getName(),
                world.getUID(),
                minX,
                maxX,
                minZ,
                maxZ,
                null,
                now,
                now
        );

        registerClaim(claim);
        markDirty();
        saveAsync();

        return new CreationResult(true, claim, ServiceResult.ok(
                "messages.land-created",
                "&a已成功建立領地 &f%name% &7（%width%×%depth%，共 %area% 格）",
                Map.of(
                        "%name%", claim.name(),
                        "%width%", String.valueOf(width),
                        "%depth%", String.valueOf(depth),
                        "%area%", String.valueOf(area)
                )
        ));
    }

    public ServiceResult deleteClaim(Player actor, UUID claimId) {
        Claim claim = claimsById.get(claimId);
        if (claim == null) {
            return ServiceResult.fail("messages.land-not-found", "&c找不到指定的領地。");
        }
        if (!flagResolver.isAdminBypass(actor) && !claim.owner().equals(actor.getUniqueId())) {
            return ServiceResult.noPermission();
        }
        if (repository.isDegradedMode()) {
            return ServiceResult.fail("messages.land-degraded", "&c領地資料處於保護降級模式，暫時無法刪除。");
        }

        unregisterClaim(claim);
        markDirty();
        saveAsync();

        return ServiceResult.ok(
                "messages.land-deleted",
                "&a已刪除領地 &f%name%&a，面積 &e%area% &a格已歸還至額度。",
                Map.of("%name%", claim.name(), "%area%", String.valueOf(claim.area()))
        );
    }

    public ServiceResult renameClaim(Player actor, UUID claimId, String rawNewName) {
        Claim claim = claimsById.get(claimId);
        if (claim == null) {
            return ServiceResult.fail("messages.land-not-found", "&c找不到指定的領地。");
        }
        if (!flagResolver.canManageClaim(actor, claim)) {
            return ServiceResult.noPermission();
        }
        if (rawNewName == null || !SAFE_NAME_PATTERN.matcher(rawNewName.trim()).matches()) {
            return ServiceResult.fail(
                    "messages.land-name-invalid",
                    "&c領地名稱格式無效（限 1~16 字元，僅支援中英文、數字、底線與連字號）。"
            );
        }
        String newName = rawNewName.trim();
        for (Claim owned : getPlayerClaims(claim.owner())) {
            if (!owned.id().equals(claim.id()) && owned.name().equalsIgnoreCase(newName)) {
                return ServiceResult.fail(
                        "messages.land-name-duplicate",
                        "&c你已有同名領地 &f%name%&c，請改用其他名稱。",
                        Map.of("%name%", newName)
                );
            }
        }

        String oldName = claim.name();
        claim.setName(newName);
        markDirty();
        saveAsync();

        return ServiceResult.ok(
                "messages.land-renamed",
                "&a已將領地 &f%old% &a重新命名為 &f%new%&a。",
                Map.of("%old%", oldName, "%new%", newName)
        );
    }

    /**
     * 類 Residence 風格領地擴充／縮減方向定義。
     */
    public enum ExpandDirection {
        NORTH("北 (-Z)"),
        SOUTH("南 (+Z)"),
        WEST("西 (-X)"),
        EAST("東 (+X)"),
        ALL("四面全方向");

        private final String displayName;

        ExpandDirection(String displayName) {
            this.displayName = displayName;
        }

        public String displayName() {
            return displayName;
        }

        public static ExpandDirection fromPlayerFacing(Player player) {
            float yaw = ((player.getLocation().getYaw() % 360.0f) + 360.0f) % 360.0f;
            if (yaw >= 315.0f || yaw < 45.0f) {
                return SOUTH;
            }
            if (yaw >= 45.0f && yaw < 135.0f) {
                return WEST;
            }
            if (yaw >= 135.0f && yaw < 225.0f) {
                return NORTH;
            }
            return EAST;
        }

        public static @Nullable ExpandDirection parse(String raw) {
            if (raw == null || raw.isBlank()) {
                return null;
            }
            return switch (raw.trim().toLowerCase(Locale.ROOT)) {
                case "n", "north", "北" -> NORTH;
                case "s", "south", "南" -> SOUTH;
                case "w", "west", "西" -> WEST;
                case "e", "east", "東" -> EAST;
                case "a", "all", "around", "全", "全方向", "四面" -> ALL;
                default -> null;
            };
        }
    }

    /**
     * Residence 風格：往指定方向（或面朝方向）擴充領地指定格數。
     */
    public ServiceResult expandClaim(Player actor, UUID claimId, ExpandDirection direction, int amount) {
        return resizeClaim(actor, claimId, direction, amount, true);
    }

    /**
     * Residence 風格：從指定方向（或面朝方向）縮減領地指定格數並歸還額度。
     */
    public ServiceResult contractClaim(Player actor, UUID claimId, ExpandDirection direction, int amount) {
        return resizeClaim(actor, claimId, direction, amount, false);
    }

    private ServiceResult resizeClaim(Player actor, UUID claimId, ExpandDirection direction, int amount, boolean expand) {
        Claim claim = claimsById.get(claimId);
        if (claim == null) {
            return ServiceResult.fail("messages.land-not-found", "&c找不到指定的領地。");
        }
        boolean isOwnerOrAdmin = flagResolver.isAdminBypass(actor)
                || claim.owner().equals(actor.getUniqueId())
                || flagResolver.canManageClaim(actor, claim);
        if (expand) {
            if (!flagResolver.canExpandClaim(actor, claim)) {
                return ServiceResult.fail(
                        "messages.land-expand-no-permission",
                        "&c你沒有權限擴充領地 &f%name%&c（需由領地主授予「協助擴充領地」或「領地管理員」權限）。",
                        Map.of("%name%", claim.name())
                );
            }
        } else {
            boolean canShrinkOwnContribution = flagResolver.canExpandClaim(actor, claim)
                    && claim.getContribution(actor.getUniqueId()) > 0L;
            if (!isOwnerOrAdmin && !canShrinkOwnContribution) {
                return ServiceResult.noPermission();
            }
        }
        if (!settings.isEnabled()) {
            return ServiceResult.fail("messages.land-disabled", "&c領地系統目前已停用。");
        }
        if (repository.isDegradedMode()) {
            return ServiceResult.fail("messages.land-degraded", "&c領地資料處於保護降級模式，暫時無法修改領地範圍。");
        }
        if (direction == null) {
            return ServiceResult.fail("messages.land-expand-invalid-dir", "&c無效的方向，請輸入 north / south / east / west / all（或面向該方向省略方向參數）。");
        }
        if (amount <= 0 || amount > 500) {
            return ServiceResult.fail("messages.land-expand-invalid-amount", "&c格數必須為 1 ～ 500 之間的正整數。");
        }

        int newMinX = claim.minX();
        int newMaxX = claim.maxX();
        int newMinZ = claim.minZ();
        int newMaxZ = claim.maxZ();
        int delta = expand ? amount : -amount;

        switch (direction) {
            case NORTH -> newMinZ -= delta;
            case SOUTH -> newMaxZ += delta;
            case WEST -> newMinX -= delta;
            case EAST -> newMaxX += delta;
            case ALL -> {
                newMinX -= delta;
                newMaxX += delta;
                newMinZ -= delta;
                newMaxZ += delta;
            }
        }

        if (newMinX > newMaxX || newMinZ > newMaxZ) {
            return ServiceResult.fail("messages.land-too-small", "&c縮減後的領地尺寸過小。");
        }

        int newWidth = newMaxX - newMinX + 1;
        int newDepth = newMaxZ - newMinZ + 1;
        if (newWidth < settings.minWidth() || newDepth < settings.minDepth()) {
            return ServiceResult.fail(
                    "messages.land-too-small",
                    "&c領地尺寸過小（變更後 %width%×%depth%，最小需 %minWidth%×%minDepth%）。",
                    Map.of(
                            "%width%", String.valueOf(newWidth),
                            "%depth%", String.valueOf(newDepth),
                            "%minWidth%", String.valueOf(settings.minWidth()),
                            "%minDepth%", String.valueOf(settings.minDepth())
                    )
            );
        }

        long oldArea = claim.area();
        long newArea = (long) newWidth * (long) newDepth;
        long deltaArea = newArea - oldArea;
        UUID actorUuid = actor.getUniqueId();
        boolean payingAsFriend = !actorUuid.equals(claim.owner());

        if (deltaArea > 0) {
            // 仿 Residence：由執行擴充的操作者本人（領地主或受信任好友）扣除自己的領地額度
            long remaining = getRemainingArea(actorUuid);
            if (deltaArea > remaining) {
                return ServiceResult.fail(
                        "messages.land-insufficient-area",
                        "&c你的剩餘領地面積不足（擴充需額外 %need% 格，你目前剩餘 %remaining% 格）。",
                        Map.of(
                                "%need%", String.valueOf(deltaArea),
                                "%remaining%", String.valueOf(remaining)
                        )
                );
            }
            if (hasOverlapExcluding(claim.id(), claim.worldName(), newMinX, newMaxX, newMinZ, newMaxZ)) {
                return ServiceResult.fail(
                        "messages.land-overlap",
                        "&c擴充後的範圍與其他既有領地重疊，請調整方向或格數後重試。"
                );
            }
        } else if (deltaArea < 0 && !isOwnerOrAdmin) {
            long contributed = claim.getContribution(actorUuid);
            if (Math.abs(deltaArea) > contributed) {
                return ServiceResult.fail(
                        "messages.land-contract-exceeds-contribution",
                        "&c你最多僅能縮減自己曾贊助的額度（目前贊助 %contributed% 格，本次欲縮減 %want% 格）。",
                        Map.of(
                                "%contributed%", String.valueOf(contributed),
                                "%want%", String.valueOf(Math.abs(deltaArea))
                        )
                );
            }
        }

        // 先從空間索引移除舊邊界，更新座標與贊助額度後重新寫入索引
        unregisterClaim(claim);
        claim.setBounds(newMinX, newMaxX, newMinZ, newMaxZ);
        if (deltaArea > 0 && payingAsFriend) {
            claim.addContribution(actorUuid, deltaArea);
        } else if (deltaArea < 0) {
            claim.reconcileContributionsAfterShrink(actorUuid, Math.abs(deltaArea));
        }
        registerClaim(claim);
        markDirty();
        saveAsync();

        if (plugin.getBoundaryDisplayManager() != null && actor != null && actor.isOnline()) {
            plugin.getBoundaryDisplayManager().showClaim(actor, claim);
        }

        if (expand) {
            String payerNote = payingAsFriend ? "扣除你的個人額度 +" : "消耗 +";
            return ServiceResult.ok(
                    "messages.land-expanded",
                    "&a已將領地 &f%name% &a往 &e%dir% &a擴充 &e%amount% &a格！&7（新尺寸 %width%×%depth%，共 %area% 格，" + payerNote + "%delta% 格）",
                    Map.of(
                            "%name%", claim.name(),
                            "%dir%", direction.displayName(),
                            "%amount%", String.valueOf(amount),
                            "%width%", String.valueOf(newWidth),
                            "%depth%", String.valueOf(newDepth),
                            "%area%", String.valueOf(newArea),
                            "%delta%", String.valueOf(deltaArea)
                    )
            );
        }
        return ServiceResult.ok(
                "messages.land-contracted",
                "&a已將領地 &f%name% &a從 &e%dir% &a縮減 &e%amount% &a格！&7（新尺寸 %width%×%depth%，共 %area% 格，歸還 %refund% 格）",
                Map.of(
                        "%name%", claim.name(),
                        "%dir%", direction.displayName(),
                        "%amount%", String.valueOf(amount),
                        "%width%", String.valueOf(newWidth),
                        "%depth%", String.valueOf(newDepth),
                        "%area%", String.valueOf(newArea),
                        "%refund%", String.valueOf(Math.abs(deltaArea))
                )
        );
    }

    public @Nullable Location resolveTeleportLocation(Claim claim) {
        if (claim == null) {
            return null;
        }
        World world = (claim.worldUuid() != null) ? Bukkit.getWorld(claim.worldUuid()) : null;
        if (world == null) {
            world = Bukkit.getWorld(claim.worldName());
        }
        if (world == null) {
            return null;
        }
        int centerX = (claim.minX() + claim.maxX()) / 2;
        int centerZ = (claim.minZ() + claim.maxZ()) / 2;

        Location centerSafe = findSafeColumnLocation(world, centerX, centerZ);
        if (centerSafe != null) {
            return centerSafe;
        }

        // 中心點不安全（虛空／岩漿／地獄基岩頂）時，在領地範圍內螺旋搜尋安全落點
        for (int r = 2; r <= 8; r += 2) {
            for (int dx = -r; dx <= r; dx += 2) {
                for (int dz = -r; dz <= r; dz += 2) {
                    if (Math.abs(dx) != r && Math.abs(dz) != r) {
                        continue;
                    }
                    int tx = centerX + dx;
                    int tz = centerZ + dz;
                    if (tx < claim.minX() || tx > claim.maxX() || tz < claim.minZ() || tz > claim.maxZ()) {
                        continue;
                    }
                    Location candidate = findSafeColumnLocation(world, tx, tz);
                    if (candidate != null) {
                        return candidate;
                    }
                }
            }
        }
        return null;
    }

    private static @Nullable Location findSafeColumnLocation(World world, int x, int z) {
        int minY = world.getMinHeight();
        int maxY = world.getMaxHeight();
        if (world.getEnvironment() == World.Environment.NETHER) {
            int scanTop = Math.min(120, maxY - 3);
            for (int y = scanTop; y >= minY + 1; y--) {
                if (isSafeLandingSpot(world, x, y, z)) {
                    return new Location(world, x + 0.5, y + 1.0, z + 0.5);
                }
            }
            return null;
        }

        int highestY = world.getHighestBlockYAt(x, z, HeightMap.MOTION_BLOCKING_NO_LEAVES);
        if (highestY < minY) {
            return null;
        }
        if (isSafeLandingSpot(world, x, highestY, z)) {
            return new Location(world, x + 0.5, highestY + 1.0, z + 0.5);
        }
        return null;
    }

    private static boolean isSafeLandingSpot(World world, int x, int groundY, int z) {
        if (groundY < world.getMinHeight() || groundY + 2 >= world.getMaxHeight()) {
            return false;
        }
        Block ground = world.getBlockAt(x, groundY, z);
        Material groundType = ground.getType();
        if (!groundType.isSolid() || isHazardousGround(groundType)) {
            return false;
        }
        Block feet = world.getBlockAt(x, groundY + 1, z);
        Block head = world.getBlockAt(x, groundY + 2, z);
        return isPassableSafe(feet) && isPassableSafe(head);
    }

    private static boolean isPassableSafe(Block block) {
        Material type = block.getType();
        return block.isPassable() && !block.isLiquid() && !isHazardousGround(type);
    }

    private static boolean isHazardousGround(Material mat) {
        return mat == Material.LAVA
                || mat == Material.WATER
                || mat == Material.FIRE
                || mat == Material.SOUL_FIRE
                || mat == Material.MAGMA_BLOCK
                || mat == Material.CACTUS
                || mat == Material.CAMPFIRE
                || mat == Material.SOUL_CAMPFIRE
                || mat == Material.SWEET_BERRY_BUSH
                || mat == Material.POWDER_SNOW
                || mat == Material.WITHER_ROSE;
    }

    public void markDirty() {
        dirtyVersion.incrementAndGet();
        this.dirty = true;
    }

    public void saveAsync() {
        if (repository.isDegradedMode()) {
            return;
        }
        long snapshotVersion = dirtyVersion.get();
        List<PlayerLandProfile> profileSnapshot = snapshotProfiles();
        List<Claim> claimSnapshot = snapshotClaims();
        repository.saveAsync(profileSnapshot, claimSnapshot).whenComplete((ok, err) -> {
            if (Boolean.TRUE.equals(ok) && err == null && dirtyVersion.get() == snapshotVersion) {
                this.dirty = false;
            }
        });
    }

    public void saveSync() {
        if (repository.isDegradedMode()) {
            return;
        }
        long snapshotVersion = dirtyVersion.get();
        boolean ok = repository.save(snapshotProfiles(), snapshotClaims());
        if (ok && dirtyVersion.get() == snapshotVersion) {
            this.dirty = false;
        }
    }

    private List<PlayerLandProfile> snapshotProfiles() {
        List<PlayerLandProfile> list = new ArrayList<>(profiles.size());
        for (PlayerLandProfile profile : profiles.values()) {
            list.add(profile.snapshotCopy());
        }
        return list;
    }

    private List<Claim> snapshotClaims() {
        List<Claim> list = new ArrayList<>(claimsById.size());
        for (Claim claim : claimsById.values()) {
            list.add(claim.snapshotCopy());
        }
        return list;
    }

    // =========================================================================
    // 內部索引維護
    // =========================================================================

    private void loadFromDisk() {
        profiles.clear();
        claimsById.clear();
        claimIdsByOwner.clear();
        chunkIndex.clear();

        ClaimRepository.LoadedData loaded = repository.load();
        profiles.putAll(loaded.profiles());
        for (Claim claim : loaded.claims().values()) {
            registerClaim(claim);
        }
    }

    private void registerClaim(Claim claim) {
        claimsById.put(claim.id(), claim);
        claimIdsByOwner.computeIfAbsent(claim.owner(), ignored -> ConcurrentHashMap.newKeySet()).add(claim.id());

        String worldKey = claim.worldName().toLowerCase(Locale.ROOT);
        Map<Long, List<Claim>> worldMap = chunkIndex.computeIfAbsent(worldKey, ignored -> new HashMap<>());
        int cMinX = claim.minX() >> 4;
        int cMaxX = claim.maxX() >> 4;
        int cMinZ = claim.minZ() >> 4;
        int cMaxZ = claim.maxZ() >> 4;

        for (int cx = cMinX; cx <= cMaxX; cx++) {
            for (int cz = cMinZ; cz <= cMaxZ; cz++) {
                worldMap.computeIfAbsent(chunkKey(cx, cz), ignored -> new ArrayList<>(2)).add(claim);
            }
        }
    }

    private void unregisterClaim(Claim claim) {
        claimsById.remove(claim.id());
        Set<UUID> owned = claimIdsByOwner.get(claim.owner());
        if (owned != null) {
            owned.remove(claim.id());
        }

        String worldKey = claim.worldName().toLowerCase(Locale.ROOT);
        Map<Long, List<Claim>> worldMap = chunkIndex.get(worldKey);
        if (worldMap == null) {
            return;
        }
        int cMinX = claim.minX() >> 4;
        int cMaxX = claim.maxX() >> 4;
        int cMinZ = claim.minZ() >> 4;
        int cMaxZ = claim.maxZ() >> 4;

        for (int cx = cMinX; cx <= cMaxX; cx++) {
            for (int cz = cMinZ; cz <= cMaxZ; cz++) {
                long key = chunkKey(cx, cz);
                List<Claim> bucket = worldMap.get(key);
                if (bucket != null) {
                    bucket.removeIf(c -> c.id().equals(claim.id()));
                    if (bucket.isEmpty()) {
                        worldMap.remove(key);
                    }
                }
            }
        }
    }

    private static long chunkKey(int chunkX, int chunkZ) {
        return (((long) chunkX) << 32) ^ (chunkZ & 0xffffffffL);
    }
}