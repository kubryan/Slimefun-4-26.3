package com.kubryan.sfutilitybridge.land;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.service.ServiceResult;
import org.bukkit.Bukkit;
import org.bukkit.HeightMap;
import org.bukkit.Location;
import org.bukkit.World;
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
        long total = 0L;
        for (Claim claim : getPlayerClaims(playerUuid)) {
            if (!claim.isSubClaim()) {
                total += claim.area();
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
        int y = world.getHighestBlockYAt(centerX, centerZ, HeightMap.MOTION_BLOCKING_NO_LEAVES);
        return new Location(world, centerX + 0.5, y + 1.0, centerZ + 0.5);
    }

    public void markDirty() {
        this.dirty = true;
    }

    public void saveAsync() {
        if (repository.isDegradedMode()) {
            return;
        }
        List<PlayerLandProfile> profileSnapshot = new ArrayList<>(profiles.values());
        List<Claim> claimSnapshot = new ArrayList<>(claimsById.values());
        this.dirty = false;
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> repository.save(profileSnapshot, claimSnapshot));
    }

    public void saveSync() {
        if (repository.isDegradedMode()) {
            return;
        }
        repository.save(new ArrayList<>(profiles.values()), new ArrayList<>(claimsById.values()));
        this.dirty = false;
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