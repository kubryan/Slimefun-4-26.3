package com.kubryan.sfutilitybridge.land;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.service.ServiceResult;
import org.bukkit.Bukkit;
import org.bukkit.HeightMap;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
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
    // 空間索引：worldName(lowercase) -> chunkKey(x,z) -> 涵蓋該區塊的領地清單（使用併發容器防跨執行緒讀取異常）
    private final Map<String, Map<Long, List<Claim>>> chunkIndex = new ConcurrentHashMap<>();

    private volatile boolean dirty = false;
    private final AtomicLong dirtyVersion = new AtomicLong(0L);
    private BukkitTask autoSaveTask;
    private BukkitTask auraTask;

    public ClaimManager(SFUtilityBridge plugin) {
        this.plugin = Objects.requireNonNull(plugin, "plugin");
        this.settings = new LandSettings(plugin);
        this.repository = new ClaimRepository(plugin);
        this.flagResolver = new FlagResolver(settings, claimsById::get);
        this.flagResolver.setSquadGrantLookup((claimId, playerUuid) -> {
            var sqModule = this.plugin.getSquadModule();
            if (sqModule == null) {
                return null;
            }
            return sqModule.getManager()
                    .getResourceGrantLevel(com.kubryan.sfutilitybridge.squad.SquadLinkModule.LAND,
                            claimId.toString(), playerUuid)
                    .orElse(null);
        });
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
        if (auraTask != null) {
            auraTask.cancel();
        }
        auraTask = Bukkit.getScheduler().runTaskTimer(plugin, this::tickClaimAuras, 40L, 40L);
    }

    private void tickClaimAuras() {
        if (!settings.isEnabled()) {
            return;
        }
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (!player.isOnline() || player.isDead()) {
                continue;
            }
            Claim claim = getClaimAt(player.getLocation());
            if (claim == null) {
                continue;
            }
            if (flagResolver.resolveEnvironmentFlag(claim, LandFlag.HEALING)) {
                AttributeInstance maxHpAttr = player.getAttribute(Attribute.MAX_HEALTH);
                double maxHp = (maxHpAttr != null) ? maxHpAttr.getValue() : 20.0;
                double hp = player.getHealth();
                if (hp > 0.0 && hp < maxHp) {
                    player.setHealth(Math.min(maxHp, hp + 1.0));
                }
            }
            if (flagResolver.resolveEnvironmentFlag(claim, LandFlag.FEED)) {
                int food = player.getFoodLevel();
                if (food < 20) {
                    player.setFoodLevel(Math.min(20, food + 1));
                }
            }
        }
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
        if (auraTask != null) {
            auraTask.cancel();
            auraTask = null;
        }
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

    /**
     * 判定玩家是否可傳送進入指定領地（比照 Residence：管理員／擁有者／未被封鎖且允許 TP 與 MOVE）。
     */
    public boolean canTeleportToClaim(@Nullable Player player, @Nullable Claim claim) {
        if (player == null || claim == null) {
            return false;
        }
        if (flagResolver.isAdminBypass(player) || claim.owner().equals(player.getUniqueId())) {
            return true;
        }
        if (claim.isBanned(player.getUniqueId())) {
            return false;
        }
        return flagResolver.isAllowed(player, claim, LandFlag.TP)
                && flagResolver.isAllowed(player, claim, LandFlag.MOVE);
    }

    /**
     * 判定玩家是否屬於該領地的「好友／受信任／小隊共居」成員（不含領地擁有者本人）。
     */
    public boolean isSharedMemberOf(@Nullable Player player, @Nullable Claim claim) {
        if (player == null || claim == null) {
            return false;
        }
        UUID uuid = player.getUniqueId();
        if (claim.owner().equals(uuid) || claim.isBanned(uuid)) {
            return false;
        }
        if (flagResolver.hasSquadGrant(claim, uuid)) {
            return true;
        }
        Map<LandFlag, FlagState> playerFlags = claim.getPlayerFlagsView().get(uuid);
        if (playerFlags != null && !playerFlags.isEmpty()) {
            for (FlagState state : playerFlags.values()) {
                if (state == FlagState.ALLOW) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * 取得所有「好友信任或統一小隊共居授權」給此玩家的他人領地（比照 Residence 好友領地清單）。
     */
    public List<Claim> getSharedClaimsFor(@Nullable Player player) {
        if (player == null) {
            return List.of();
        }
        List<Claim> list = new ArrayList<>();
        for (Claim claim : claimsById.values()) {
            if (isSharedMemberOf(player, claim)) {
                list.add(claim);
            }
        }
        list.sort(Comparator.comparing(Claim::name, String.CASE_INSENSITIVE_ORDER)
                .thenComparingLong(Claim::createdAt));
        return list;
    }

    /**
     * 取得全服所有設為公開的領地（唯讀快照，供活體拓荒圖誌等伺服器級彙整使用）。
     */
    public List<Claim> getAllPublicClaims() {
        List<Claim> list = new ArrayList<>();
        for (Claim claim : claimsById.values()) {
            if (claim.isPublic()) {
                list.add(claim);
            }
        }
        list.sort(Comparator.comparing(Claim::name, String.CASE_INSENSITIVE_ORDER)
                .thenComparingLong(Claim::createdAt));
        return list;
    }

    /**
     * 取得所有設為公開且此玩家有權傳送進入的領地（比照 Residence 公開傳送列表）。
     */
    public List<Claim> getPublicClaimsFor(@Nullable Player player) {
        if (player == null) {
            return List.of();
        }
        List<Claim> list = new ArrayList<>();
        for (Claim claim : claimsById.values()) {
            if (claim.isPublic() && canTeleportToClaim(player, claim)) {
                list.add(claim);
            }
        }
        list.sort(Comparator.comparing(Claim::name, String.CASE_INSENSITIVE_ORDER)
                .thenComparingLong(Claim::createdAt));
        return list;
    }

    /**
     * 產生 /land tp 與 /res tp 的自動補全清單（含自己領地、好友／小隊共享領地與公開領地；重名時自動補上「擁有者:領地名」）。
     */
    public List<String> getTeleportableClaimSuggestions(@Nullable Player player) {
        if (player == null) {
            return List.of();
        }
        Map<UUID, Claim> visible = new LinkedHashMap<>();
        for (Claim c : getPlayerClaims(player.getUniqueId())) {
            visible.put(c.id(), c);
        }
        for (Claim c : getSharedClaimsFor(player)) {
            if (canTeleportToClaim(player, c)) {
                visible.putIfAbsent(c.id(), c);
            }
        }
        for (Claim c : getPublicClaimsFor(player)) {
            visible.putIfAbsent(c.id(), c);
        }
        if (flagResolver.isAdminBypass(player)) {
            for (Claim c : claimsById.values()) {
                visible.putIfAbsent(c.id(), c);
            }
        }

        List<ClaimNameEntry> entries = new ArrayList<>(visible.size());
        for (Claim c : visible.values()) {
            String ownerName = Bukkit.getOfflinePlayer(c.owner()).getName();
            if (ownerName == null || ownerName.isBlank()) {
                ownerName = c.owner().toString().substring(0, 8);
            }
            entries.add(new ClaimNameEntry(c.name(), ownerName, c.owner().equals(player.getUniqueId())));
        }
        return formatTeleportableSuggestions(entries);
    }

    public record ClaimNameEntry(String claimName, String ownerName, boolean ownedByViewer) {
    }

    public static List<String> formatTeleportableSuggestions(List<ClaimNameEntry> entries) {
        if (entries == null || entries.isEmpty()) {
            return List.of();
        }
        Map<String, Integer> nameCounts = new HashMap<>();
        for (ClaimNameEntry e : entries) {
            String key = e.claimName().toLowerCase(Locale.ROOT);
            nameCounts.merge(key, 1, Integer::sum);
        }
        List<String> out = new ArrayList<>(entries.size());
        Set<String> seen = new LinkedHashSet<>();
        for (ClaimNameEntry e : entries) {
            String key = e.claimName().toLowerCase(Locale.ROOT);
            boolean duplicate = nameCounts.getOrDefault(key, 0) > 1;
            String token = (duplicate && !e.ownedByViewer())
                    ? (e.ownerName() + ":" + e.claimName())
                    : e.claimName();
            if (seen.add(token.toLowerCase(Locale.ROOT))) {
                out.add(token);
            }
            if (duplicate && e.ownedByViewer()) {
                String qualified = e.ownerName() + ":" + e.claimName();
                if (seen.add(qualified.toLowerCase(Locale.ROOT))) {
                    out.add(qualified);
                }
            }
        }
        return out;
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
        if (plugin.getSquadModule() != null) {
            plugin.getSquadModule().getManager().unlinkResourceGlobally(
                    com.kubryan.sfutilitybridge.squad.SquadLinkModule.LAND, claimId.toString());
        }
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
        if (claim.hasSpawn()) {
            World sw = Bukkit.getWorld(claim.spawnWorld());
            if (sw != null) {
                return new Location(sw, claim.spawnX(), claim.spawnY(), claim.spawnZ(), claim.spawnYaw(), claim.spawnPitch());
            }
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

    public List<PlayerLandProfile> getAllProfilesSnapshot() {
        return snapshotProfiles();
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

    // =========================================================================
    // 領地 2.0（Phase 1）：範本、進出訊息、傳送點、踢人與黑名單
    // =========================================================================

    public boolean canManageClaimV2(Player player, Claim claim) {
        if (player == null || claim == null) {
            return false;
        }
        return player.isOp()
                || player.hasPermission("sfutilitybridge.land.admin")
                || claim.owner().equals(player.getUniqueId())
                || flagResolver.isAllowed(player, claim, LandFlag.ADMIN);
    }

    public @Nullable Claim findClaimByNameForPlayer(Player player, String rawQuery) {
        if (rawQuery == null || rawQuery.isBlank()) {
            return null;
        }
        String query = rawQuery.trim();
        // 優先找自己擁有的同名領地
        if (player != null) {
            Set<UUID> owned = claimIdsByOwner.getOrDefault(player.getUniqueId(), Set.of());
            for (UUID id : owned) {
                Claim c = claimsById.get(id);
                if (c != null && c.name().equalsIgnoreCase(query)) {
                    return c;
                }
            }
        }
        // 支援「擁有者:領地名稱」語法
        int colon = query.indexOf(':');
        if (colon > 0 && colon < query.length() - 1) {
            String ownerName = query.substring(0, colon).trim();
            String claimName = query.substring(colon + 1).trim();
            Player onlineOwner = Bukkit.getPlayerExact(ownerName);
            org.bukkit.OfflinePlayer owner = (onlineOwner != null) ? onlineOwner : Bukkit.getOfflinePlayerIfCached(ownerName);
            if (owner == null) {
                return null;
            }
            Set<UUID> ids = claimIdsByOwner.getOrDefault(owner.getUniqueId(), Set.of());
            for (UUID id : ids) {
                Claim c = claimsById.get(id);
                if (c != null && c.name().equalsIgnoreCase(claimName)) {
                    return c;
                }
            }
        }
        // 優先於「好友信任／小隊共居領地」中比對同名領地（比照 Residence 好友可直接 /res tp <名稱>）
        if (player != null) {
            for (Claim c : claimsById.values()) {
                if (c.name().equalsIgnoreCase(query)
                        && isSharedMemberOf(player, c)
                        && canTeleportToClaim(player, c)) {
                    return c;
                }
            }
        }
        // 最後於全服公開或允許該玩家傳送的領地中比對名稱
        for (Claim c : claimsById.values()) {
            if (c.name().equalsIgnoreCase(query)
                    && (c.isPublic() || canTeleportToClaim(player, c))) {
                return c;
            }
        }
        return null;
    }

    public ServiceResult applyPreset(Player actor, Claim claim, LandFlagPreset preset) {
        if (!canManageClaimV2(actor, claim)) {
            return ServiceResult.fail("messages.no-permission", "&c你沒有權限管理此領地。");
        }
        if (preset == null) {
            return ServiceResult.fail("messages.land-invalid-preset", "&c無效的權限範本（可用：home / shop / coop / afk）。");
        }
        preset.applyTo(claim);
        markDirty();
        return ServiceResult.ok("messages.land-preset-applied",
                "&a已為領地 &f" + claim.name() + " &a套用範本「&e" + preset.displayName() + "&a」（個別好友名單已保留）。");
    }

    private final Map<UUID, Long> lastGuestbookSignMs = new ConcurrentHashMap<>();
    private static final int MAX_GUESTBOOK_PER_VISITOR = 3;
    private static final long GUESTBOOK_SIGN_COOLDOWN_MS = 30_000L;

    public ServiceResult addGuestbookMessage(Player author, Claim claim, String rawMessage) {
        if (author == null || claim == null) {
            return ServiceResult.fail("messages.land-not-found", "&c找不到目標領地。");
        }
        boolean isManager = flagResolver.canManageClaim(author, claim);
        if (!claim.isGuestbookEnabled() && !isManager) {
            return ServiceResult.fail("messages.land-guestbook-disabled", "&e此領地目前已關閉訪客留言板。");
        }
        if (claim.isBanned(author.getUniqueId()) && !isManager) {
            return ServiceResult.fail("messages.land-banned", "&c你位於此領地黑名單內，無法留言。");
        }
        String clean = Claim.sanitizeGuestbookMessage(rawMessage);
        if (clean == null) {
            return ServiceResult.fail("messages.land-guestbook-empty", "&e留言內容不可為空（最多 60 字）。");
        }
        long now = System.currentTimeMillis();
        if (!isManager) {
            if (claim.countGuestbookByAuthor(author.getUniqueId()) >= MAX_GUESTBOOK_PER_VISITOR) {
                return ServiceResult.fail("messages.land-guestbook-limit",
                        "&e你在單一領地最多保留 " + MAX_GUESTBOOK_PER_VISITOR + " 則留言，請先刪除舊留言再重留。");
            }
            Long last = lastGuestbookSignMs.get(author.getUniqueId());
            if (last != null && (now - last) < GUESTBOOK_SIGN_COOLDOWN_MS) {
                long waitSec = Math.max(1L, ((GUESTBOOK_SIGN_COOLDOWN_MS - (now - last)) + 999L) / 1000L);
                return ServiceResult.fail("messages.land-guestbook-cooldown",
                        "&e留言過於頻繁，請於 " + waitSec + " 秒後再試。");
            }
        }

        Claim.GuestbookEntry created = claim.addGuestbookEntry(author.getUniqueId(), author.getName(), clean, now);
        if (created == null) {
            return ServiceResult.fail("messages.land-guestbook-empty", "&e留言內容無效。");
        }
        lastGuestbookSignMs.put(author.getUniqueId(), now);
        markDirty();
        saveAsync();

        if (!claim.owner().equals(author.getUniqueId())) {
            Player owner = Bukkit.getPlayer(claim.owner());
            if (owner != null && owner.isOnline()) {
                owner.sendMessage(com.kubryan.sfutilitybridge.gui.BaseMenu.colorizeItemText(
                        "&b[領地留言板] &f" + author.getName() + " &7在你的領地「&a" + claim.name() + "&7」留下新留言：&f" + created.message()));
            }
        }
        return ServiceResult.ok("messages.land-guestbook-signed",
                "&a✔ 已於領地「&f" + claim.name() + "&a」留下訪客留言！");
    }

    public ServiceResult deleteGuestbookMessage(Player actor, Claim claim, UUID entryId) {
        if (actor == null || claim == null || entryId == null) {
            return ServiceResult.fail("messages.land-not-found", "&c找不到目標留言。");
        }
        Claim.GuestbookEntry entry = claim.findGuestbookEntry(entryId);
        if (entry == null) {
            return ServiceResult.fail("messages.land-guestbook-not-found", "&c該則留言已不存在。");
        }
        boolean canDelete = flagResolver.canManageClaim(actor, claim)
                || entry.authorUuid().equals(actor.getUniqueId());
        if (!canDelete) {
            return ServiceResult.noPermission();
        }
        claim.removeGuestbookEntry(entryId);
        markDirty();
        saveAsync();
        return ServiceResult.ok("messages.land-guestbook-deleted", "&7已刪除該則訪客留言。");
    }

    public ServiceResult toggleGuestbook(Player actor, Claim claim) {
        if (actor == null || claim == null) {
            return ServiceResult.fail("messages.land-not-found", "&c找不到目標領地。");
        }
        if (!flagResolver.canManageClaim(actor, claim)) {
            return ServiceResult.noPermission();
        }
        boolean next = !claim.isGuestbookEnabled();
        claim.setGuestbookEnabled(next);
        markDirty();
        saveAsync();
        return ServiceResult.ok("messages.land-guestbook-toggled",
                next ? "&a已開啟領地「&f" + claim.name() + "&a」訪客留言板。"
                        : "&e已關閉領地「&f" + claim.name() + "&e」訪客留言板。");
    }

    public ServiceResult setClaimMessage(Player actor, Claim claim, boolean isEnter, @Nullable String rawMsg) {
        if (!canManageClaimV2(actor, claim)) {
            return ServiceResult.fail("messages.no-permission", "&c你沒有權限管理此領地。");
        }
        boolean clear = (rawMsg == null || rawMsg.isBlank() || "clear".equalsIgnoreCase(rawMsg.trim()) || "清除".equals(rawMsg.trim()));
        if (isEnter) {
            claim.setEnterMessage(clear ? null : rawMsg);
        } else {
            claim.setLeaveMessage(clear ? null : rawMsg);
        }
        markDirty();
        String kind = isEnter ? "進入" : "離開";
        return ServiceResult.ok("messages.land-msg-updated",
                clear ? "&e已清除領地 &f" + claim.name() + " &e的" + kind + "訊息。"
                        : "&a已設定領地 &f" + claim.name() + " &a的" + kind + "訊息。");
    }

    public ServiceResult setClaimMessageChannel(Player actor, Claim claim, Claim.MessageChannel channel) {
        if (!canManageClaimV2(actor, claim)) {
            return ServiceResult.fail("messages.no-permission", "&c你沒有權限管理此領地。");
        }
        claim.setMessageChannel(channel);
        markDirty();
        return ServiceResult.ok("messages.land-msg-channel-updated",
                "&a已將領地 &f" + claim.name() + " &a的進出訊息顯示位置設為 &e" + claim.messageChannel().label() + "&a。");
    }

    public ServiceResult setClaimSpawn(Player actor, Claim claim, Location loc) {
        if (!canManageClaimV2(actor, claim)) {
            return ServiceResult.fail("messages.no-permission", "&c你沒有權限管理此領地。");
        }
        if (loc == null || loc.getWorld() == null || !claim.contains(loc.getWorld().getName(), loc.getBlockX(), loc.getBlockZ())) {
            return ServiceResult.fail("messages.land-spawn-outside", "&c傳送點必須位於領地 &f" + claim.name() + " &c的範圍內。");
        }
        claim.setSpawn(loc.getWorld().getName(), loc.getX(), loc.getY(), loc.getZ(), loc.getYaw(), loc.getPitch());
        markDirty();
        return ServiceResult.ok("messages.land-spawn-set",
                "&a已將領地 &f" + claim.name() + " &a的傳送點設在目前位置。");
    }

    public ServiceResult setClaimPublic(Player actor, Claim claim, boolean pub, @Nullable String desc) {
        if (!canManageClaimV2(actor, claim)) {
            return ServiceResult.fail("messages.no-permission", "&c你沒有權限管理此領地。");
        }
        claim.setPublic(pub);
        if (desc != null) {
            claim.setDescription(desc);
        }
        markDirty();
        return ServiceResult.ok("messages.land-public-updated",
                pub ? "&a已將領地 &f" + claim.name() + " &a設為公開展示。"
                        : "&e已將領地 &f" + claim.name() + " &e設為非公開。");
    }

    public ServiceResult setClaimIcon(Player actor, Claim claim, @Nullable Material icon) {
        if (!canManageClaimV2(actor, claim)) {
            return ServiceResult.fail("messages.no-permission", "&c你沒有權限管理此領地。");
        }
        if (icon == null || icon.isAir() || !icon.isItem()) {
            claim.setIconMaterial(null);
            markDirty();
            return ServiceResult.ok("messages.land-icon-reset", "&e已恢復領地 &f" + claim.name() + " &e的預設圖示。");
        }
        claim.setIconMaterial(icon.name());
        markDirty();
        return ServiceResult.ok("messages.land-icon-updated", "&a已將領地 &f" + claim.name() + " &a圖示更換為 &e" + icon.name() + "&a。");
    }

    public @Nullable Location resolveClaimTeleportLocation(Claim claim) {
        if (claim == null) {
            return null;
        }
        if (claim.hasSpawn()) {
            World sw = Bukkit.getWorld(claim.spawnWorld());
            if (sw != null) {
                return new Location(sw, claim.spawnX(), claim.spawnY(), claim.spawnZ(), claim.spawnYaw(), claim.spawnPitch());
            }
        }
        World w = Bukkit.getWorld(claim.worldName());
        if (w == null) {
            return null;
        }
        int cx = (claim.minX() + claim.maxX()) / 2;
        int cz = (claim.minZ() + claim.maxZ()) / 2;
        int topY = w.getHighestBlockYAt(cx, cz, HeightMap.MOTION_BLOCKING_NO_LEAVES);
        return new Location(w, cx + 0.5, topY + 1.0, cz + 0.5);
    }

    public ServiceResult teleportPlayerToClaim(Player player, Claim claim) {
        if (player == null || claim == null) {
            return ServiceResult.fail("messages.land-not-found", "&c找不到指定的領地。");
        }
        boolean isAdmin = player.isOp() || player.hasPermission("sfutilitybridge.land.admin");
        if (!isAdmin && claim.isBanned(player.getUniqueId())) {
            return ServiceResult.fail("messages.land-deny-banned", "&c你已被領地 &f" + claim.name() + " &c列入黑名單，無法傳送進入。");
        }
        if (!isAdmin && (!flagResolver.isAllowed(player, claim, LandFlag.TP)
                || !flagResolver.isAllowed(player, claim, LandFlag.MOVE))) {
            return ServiceResult.fail("messages.land-deny-tp", "&c你沒有權限傳送至領地 &f" + claim.name() + "&c。");
        }
        var cooldownMgr = plugin.getCooldownManager();
        if (cooldownMgr != null && !isAdmin) {
            long rem = cooldownMgr.getRemainingSeconds(player, "land-tp");
            if (rem > 0L) {
                return ServiceResult.fail("messages.on-cooldown", "&e領地傳送冷卻中，請於 &f" + rem + " &e秒後再試。");
            }
        }
        Location dest = resolveClaimTeleportLocation(claim);
        if (dest == null) {
            return ServiceResult.fail("messages.land-tp-world-missing", "&c該領地所在世界目前未載入。");
        }
        if (plugin.getSoulProjectionManager() != null && plugin.getSoulProjectionManager().isProjecting(player)) {
            plugin.getSoulProjectionManager().forceReturnBeforeTeleport(player);
        }
        Runnable performTp = () -> {
            if (!player.isOnline()) return;
            player.setFallDistance(0.0f);
            player.teleport(dest);
            if (cooldownMgr != null) {
                cooldownMgr.applyCooldown(player, "land-tp");
            }
            player.sendMessage(com.kubryan.sfutilitybridge.gui.BaseMenu.colorizeItemText(
                    "&a[領地] 已傳送至領地 &f" + claim.name() + "&a。"
            ));
        };
        var animManager = plugin.getHomeTeleportAnimationManager();
        if (animManager != null && animManager.isAnimationEnabledFor(player)) {
            animManager.startTeleport(
                    player,
                    com.kubryan.sfutilitybridge.teleport.HomeTeleportAnimationSession.TeleportKind.LAND,
                    claim.name(),
                    dest,
                    null
            );
            if (cooldownMgr != null) {
                cooldownMgr.applyCooldown(player, "land-tp");
            }
            return ServiceResult.ok("messages.teleport-warmup", "&e正在準備傳送至領地 &f" + claim.name() + "&e...");
        }
        performTp.run();
        return ServiceResult.ok("messages.land-tp-success", "&a已傳送至領地 &f" + claim.name() + "&a。");
    }

    public ServiceResult kickPlayerFromClaim(Player actor, Claim claim, Player target) {
        if (!canManageClaimV2(actor, claim)) {
            return ServiceResult.fail("messages.no-permission", "&c你沒有權限管理此領地。");
        }
        if (target == null || !target.isOnline()) {
            return ServiceResult.fail("messages.player-not-found", "&c找不到該在線玩家。");
        }
        if (claim.owner().equals(target.getUniqueId()) || target.isOp() || target.hasPermission("sfutilitybridge.land.admin")) {
            return ServiceResult.fail("messages.land-kick-immune", "&c無法驅離領地擁有者或管理員。");
        }
        if (!claim.contains(target.getWorld().getName(), target.getLocation().getBlockX(), target.getLocation().getBlockZ())) {
            return ServiceResult.fail("messages.land-kick-outside", "&e該玩家目前不在領地 &f" + claim.name() + " &e範圍內。");
        }
        Location exit = findSafeOutsideLocation(claim);
        target.teleport(exit);
        target.sendMessage(com.kubryan.sfutilitybridge.gui.BaseMenu.colorizeItemText(
                "&c[領地] 你已被 &f" + actor.getName() + " &c請離領地 &f" + claim.name() + "&c。"
        ));
        return ServiceResult.ok("messages.land-kick-success",
                "&a已將 &f" + target.getName() + " &a請離領地 &f" + claim.name() + "&a。");
    }

    public ServiceResult banPlayerFromClaim(Player actor, Claim claim, org.bukkit.OfflinePlayer target) {
        if (!canManageClaimV2(actor, claim)) {
            return ServiceResult.fail("messages.no-permission", "&c你沒有權限管理此領地。");
        }
        if (target == null || target.getUniqueId() == null) {
            return ServiceResult.fail("messages.player-not-found", "&c找不到該玩家。");
        }
        UUID targetId = target.getUniqueId();
        if (claim.owner().equals(targetId)) {
            return ServiceResult.fail("messages.land-ban-owner", "&c無法將領地擁有者列入黑名單。");
        }
        if (!claim.isBanned(targetId) && claim.getBannedUuidsView().size() >= settings.maxBannedPerClaim()) {
            return ServiceResult.fail("messages.land-ban-limit",
                    "&c此領地黑名單已達上限（" + settings.maxBannedPerClaim() + " 人）。");
        }
        claim.addBan(targetId);
        markDirty();
        Player online = target.getPlayer();
        if (online != null && online.isOnline()
                && !online.isOp() && !online.hasPermission("sfutilitybridge.land.admin")
                && claim.contains(online.getWorld().getName(), online.getLocation().getBlockX(), online.getLocation().getBlockZ())) {
            online.teleport(findSafeOutsideLocation(claim));
            online.sendMessage(com.kubryan.sfutilitybridge.gui.BaseMenu.colorizeItemText(
                    "&c[領地] 你已被領地 &f" + claim.name() + " &c列入黑名單並移出領地。"
            ));
        }
        String name = target.getName() != null ? target.getName() : targetId.toString().substring(0, 8);
        return ServiceResult.ok("messages.land-ban-success",
                "&a已將 &f" + name + " &a加入領地 &f" + claim.name() + " &a黑名單。");
    }

    public ServiceResult unbanPlayerFromClaim(Player actor, Claim claim, UUID targetId, String displayName) {
        if (!canManageClaimV2(actor, claim)) {
            return ServiceResult.fail("messages.no-permission", "&c你沒有權限管理此領地。");
        }
        if (!claim.removeBan(targetId)) {
            return ServiceResult.fail("messages.land-unban-missing", "&e該玩家不在黑名單中。");
        }
        markDirty();
        return ServiceResult.ok("messages.land-unban-success",
                "&a已將 &f" + displayName + " &a移出領地 &f" + claim.name() + " &a黑名單。");
    }

    public Location findSafeOutsideLocation(Claim claim) {
        World w = Bukkit.getWorld(claim.worldName());
        if (w == null) {
            w = Bukkit.getWorlds().get(0);
            return w.getSpawnLocation();
        }
        int cx = (claim.minX() + claim.maxX()) / 2;
        int cz = (claim.minZ() + claim.maxZ()) / 2;
        int[][] candidates = {
                {cx, claim.minZ() - 2},
                {cx, claim.maxZ() + 2},
                {claim.minX() - 2, cz},
                {claim.maxX() + 2, cz}
        };
        for (int[] c : candidates) {
            int y = w.getHighestBlockYAt(c[0], c[1], HeightMap.MOTION_BLOCKING_NO_LEAVES);
            Block floor = w.getBlockAt(c[0], y, c[1]);
            Block feet = w.getBlockAt(c[0], y + 1, c[1]);
            Block head = w.getBlockAt(c[0], y + 2, c[1]);
            if (floor.getType().isSolid() && floor.getType() != Material.LAVA
                    && floor.getType() != Material.MAGMA_BLOCK
                    && feet.getType().isAir() && head.getType().isAir()) {
                return new Location(w, c[0] + 0.5, y + 1.0, c[1] + 0.5);
            }
        }
        return w.getSpawnLocation();
    }
}