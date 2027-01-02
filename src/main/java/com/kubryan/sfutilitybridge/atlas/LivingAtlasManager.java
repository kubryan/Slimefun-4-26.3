package com.kubryan.sfutilitybridge.atlas;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.atlas.AtlasModels.CellCoord;
import com.kubryan.sfutilitybridge.atlas.AtlasModels.CounterKey;
import com.kubryan.sfutilitybridge.atlas.AtlasModels.FacilityCounterRecord;
import com.kubryan.sfutilitybridge.atlas.AtlasModels.TrailEdgeKey;
import com.kubryan.sfutilitybridge.atlas.AtlasModels.WeeklyCellKey;
import com.kubryan.sfutilitybridge.atlas.AtlasModels.WeeklyCellRecord;
import com.kubryan.sfutilitybridge.atlas.AtlasModels.WeeklyTrailRecord;
import com.kubryan.sfutilitybridge.atlas.AtlasModels.WorldBiomeKey;
import com.kubryan.sfutilitybridge.atlas.AtlasModels.WorldBiomeRecord;
import com.kubryan.sfutilitybridge.atlas.LivingAtlasPublisher.PublishOutcome;
import com.kubryan.sfutilitybridge.atlas.LivingAtlasTileStore.TileUpload;
import com.kubryan.sfutilitybridge.cableway.CablewayModels.AccessPolicy;
import com.kubryan.sfutilitybridge.cableway.CablewayModels.CablewayLine;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import com.kubryan.sfutilitybridge.land.Claim;
import com.kubryan.sfutilitybridge.module.BridgeModule;
import com.kubryan.sfutilitybridge.portal.PortalModels.PortalFrequency;
import com.kubryan.sfutilitybridge.portal.PortalModels.PortalNode;
import com.kubryan.sfutilitybridge.portal.PortalVisibility;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.scheduler.BukkitTask;
import org.jetbrains.annotations.Nullable;

import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 活體拓荒圖誌與熱力地圖（Living Atlas）核心管理模組（含 Dynmap 風格高清實景圖磚與點對點交通廊道）：
 * <ul>
 *     <li>1 像素 = 1 方塊（256×256 PNG 圖磚），玩家走過自動背景渲染周邊 5×5 區塊，方塊變更防抖重繪，支援 {@code /sfbridge atlas render} 補掃既有大陸（不生成新地形）。</li>
 *     <li>低頻採樣在線玩家 64×64 格足跡、生態域首次發現與相鄰格網點對點移動線段（trails）。</li>
 *     <li>串接開放領地造訪人次（排領主＋30 分鐘冷卻）、公開纜車搭乘、公開傳送門與公開地標熱度。</li>
 *     <li>單筆原子 Commit 同步快照與變更圖磚至 GitHub {@code atlas-data} 分支（$0 免費、免開對外 port）。</li>
 * </ul>
 */
public final class LivingAtlasManager implements BridgeModule, Listener {

    private static final long DB_FLUSH_INTERVAL_TICKS = 20L * 300L; // 每 5 分鐘批次落盤一次
    private static final long CHUNK_RERENDER_DEBOUNCE_MS = 30_000L; // 同一區塊建築變更防抖 30 秒重繪一次

    private record ChunkRenderTarget(String world, int cx, int cz) {
    }

    private final SFUtilityBridge plugin;
    private final NamespacedKey contributePrefKey;
    private final LivingAtlasRepository repository;
    private final LivingAtlasTileStore tileStore;
    private final LivingAtlasPublisher publisher;

    private final Map<WeeklyCellKey, WeeklyCellRecord> weeklyCells = new ConcurrentHashMap<>();
    private final Map<WorldBiomeKey, WorldBiomeRecord> worldBiomes = new ConcurrentHashMap<>();
    private final Map<CounterKey, FacilityCounterRecord> facilityCounters = new ConcurrentHashMap<>();
    private final Map<TrailEdgeKey, WeeklyTrailRecord> weeklyTrails = new ConcurrentHashMap<>();

    private final Set<WeeklyCellKey> dirtyCellKeys = ConcurrentHashMap.newKeySet();
    private final Set<WorldBiomeKey> dirtyBiomeKeys = ConcurrentHashMap.newKeySet();
    private final Set<CounterKey> dirtyCounterKeys = ConcurrentHashMap.newKeySet();
    private final Set<TrailEdgeKey> dirtyTrailKeys = ConcurrentHashMap.newKeySet();

    private final Map<String, Long> claimVisitCooldowns = new ConcurrentHashMap<>();
    private final Map<UUID, CellCoord> lastPlayerCell = new ConcurrentHashMap<>();
    private final Map<ChunkRenderTarget, Long> chunkLastRenderedMs = new ConcurrentHashMap<>();
    private final Deque<ChunkRenderTarget> passiveRenderQueue = new ArrayDeque<>();
    private final Set<ChunkRenderTarget> passiveRenderQueuedSet = new HashSet<>();

    private volatile LivingAtlasConfig config;
    private BukkitTask sampleTask;
    private BukkitTask dbFlushTask;
    private BukkitTask publishTask;
    private BukkitTask tileDrainTask;
    private BukkitTask backfillTask;

    public LivingAtlasManager(SFUtilityBridge plugin) {
        this.plugin = plugin;
        this.contributePrefKey = new NamespacedKey(plugin, "sfu_atlas_contribute");
        this.repository = new LivingAtlasRepository(plugin.getDatabaseManager(), plugin.getLogger());
        this.tileStore = new LivingAtlasTileStore(plugin.getDataFolder(), plugin.getLogger());
        this.publisher = new LivingAtlasPublisher(plugin.getDataFolder(), plugin.getLogger(), this.tileStore);
        this.config = LivingAtlasConfig.fromConfig(plugin.getConfig());
    }

    public void initializeDatabase() {
        repository.initialize();
        var loaded = repository.loadAllSync();
        weeklyCells.clear();
        weeklyCells.putAll(loaded.weeklyCells());
        worldBiomes.clear();
        worldBiomes.putAll(loaded.worldBiomes());
        facilityCounters.clear();
        facilityCounters.putAll(loaded.facilityCounters());
        weeklyTrails.clear();
        weeklyTrails.putAll(loaded.weeklyTrails());
    }

    public void start() {
        restartTasks();
        publisher.reconfigureHttpServer(config);
        // 啟動後延遲 6 秒自動匯出快照（若 GitHub Push 已就緒則一併自動推送，免等待 30 分鐘首輪週期）
        if (config.enabled()) {
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (config.enabled()) {
                    exportSnapshotAsync(config.isGithubPushReady());
                }
            }, 120L);
        }
    }

    @Override
    public String id() {
        return "living-atlas";
    }

    @Override
    public String displayName() {
        return "活體拓荒圖誌";
    }

    public boolean isFeatureEnabled() {
        return config.enabled();
    }

    public LivingAtlasConfig config() {
        return config;
    }

    public LivingAtlasPublisher publisher() {
        return publisher;
    }

    public LivingAtlasTileStore tileStore() {
        return tileStore;
    }

    @Override
    public void reload() {
        this.config = LivingAtlasConfig.fromConfig(plugin.getConfig());
        restartTasks();
        publisher.reconfigureHttpServer(config);
    }

    public void shutdown() {
        stopTasks();
        cancelBackfillTask();
        publisher.stopHttpServer();
        tileStore.shutdown();
        flushDirtySync();
        claimVisitCooldowns.clear();
        lastPlayerCell.clear();
        chunkLastRenderedMs.clear();
        passiveRenderQueue.clear();
        passiveRenderQueuedSet.clear();
    }

    // ==================== 個人隱私偏好開關 ====================

    public boolean isContributeEnabledFor(@Nullable Player player) {
        if (!config.enabled() || player == null) {
            return false;
        }
        Byte val = player.getPersistentDataContainer().get(contributePrefKey, PersistentDataType.BYTE);
        return val == null || val == (byte) 1;
    }

    public boolean toggleContribute(@Nullable Player player) {
        if (player == null) {
            return false;
        }
        boolean next = !isContributeEnabledFor(player);
        player.getPersistentDataContainer().set(contributePrefKey, PersistentDataType.BYTE, next ? (byte) 1 : (byte) 0);
        com.kubryan.sfutilitybridge.preferences.PlayerPreferencesManager.notifyIfReady(plugin, player);
        return next;
    }

    // ==================== 公開設施事件掛鉤 ====================

    public void recordPublicClaimVisit(@Nullable Claim claim, @Nullable Player player) {
        LivingAtlasConfig cfg = this.config;
        if (!cfg.enabled() || claim == null || player == null || !claim.isPublic()) {
            return;
        }
        if (claim.owner().equals(player.getUniqueId())) {
            return;
        }
        if (player.getGameMode() == GameMode.SPECTATOR || isSoulProjecting(player)) {
            return;
        }
        if (LivingAtlasPolicy.isExcludedWorld(claim.worldName(), cfg.excludedWorlds())) {
            return;
        }

        long now = System.currentTimeMillis();
        long cooldownMs = cfg.claimVisitCooldownMinutes() * 60_000L;
        String claimId = claim.id().toString();
        String cdKey = player.getUniqueId() + ":" + claimId;
        Long last = claimVisitCooldowns.get(cdKey);
        if (!LivingAtlasPolicy.canRecordVisit(last, now, cooldownMs)) {
            return;
        }
        claimVisitCooldowns.put(cdKey, now);
        incrementCounter(AtlasModels.COUNTER_CLAIM_VISIT, claimId, claim.worldName(), now);
    }

    public void recordCablewayRide(@Nullable CablewayLine line, @Nullable Player player) {
        LivingAtlasConfig cfg = this.config;
        if (!cfg.enabled() || line == null || player == null) {
            return;
        }
        if (line.accessPolicy() != AccessPolicy.PUBLIC) {
            return;
        }
        if (LivingAtlasPolicy.isExcludedWorld(line.worldName(), cfg.excludedWorlds())) {
            return;
        }
        incrementCounter(AtlasModels.COUNTER_CABLEWAY_RIDE, line.lineId().toString(), line.worldName(), System.currentTimeMillis());
    }

    public void recordPortalUse(@Nullable PortalFrequency freq, @Nullable PortalNode source, @Nullable Player player) {
        LivingAtlasConfig cfg = this.config;
        if (!cfg.enabled() || freq == null || source == null || player == null) {
            return;
        }
        if (freq.visibility() != PortalVisibility.PUBLIC) {
            return;
        }
        if (LivingAtlasPolicy.isExcludedWorld(source.world(), cfg.excludedWorlds())) {
            return;
        }
        incrementCounter(AtlasModels.COUNTER_PORTAL_USE, freq.id(), source.world(), System.currentTimeMillis());
    }

    public void recordWarpUse(@Nullable String warpName, @Nullable String worldName, @Nullable Player player) {
        LivingAtlasConfig cfg = this.config;
        if (!cfg.enabled() || warpName == null || warpName.isBlank() || player == null) {
            return;
        }
        if (worldName != null && LivingAtlasPolicy.isExcludedWorld(worldName, cfg.excludedWorlds())) {
            return;
        }
        String normalizedKey = warpName.trim().toLowerCase(Locale.ROOT);
        incrementCounter(AtlasModels.COUNTER_WARP_USE, normalizedKey, worldName != null ? worldName : "", System.currentTimeMillis());
    }

    // ==================== 建築方塊變動與圖磚自動重繪 ====================

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBlockPlace(BlockPlaceEvent event) {
        recordArchitecturalDelta(event.getPlayer(), event.getBlockPlaced(), true);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBlockBreak(BlockBreakEvent event) {
        recordArchitecturalDelta(event.getPlayer(), event.getBlock(), false);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerQuit(PlayerQuitEvent event) {
        UUID pid = event.getPlayer().getUniqueId();
        lastPlayerCell.remove(pid);
        String prefix = pid + ":";
        claimVisitCooldowns.keySet().removeIf(k -> k.startsWith(prefix));
    }

    private void recordArchitecturalDelta(@Nullable Player player, @Nullable Block block, boolean placed) {
        LivingAtlasConfig cfg = this.config;
        if (!cfg.enabled() || player == null || block == null) {
            return;
        }
        World world = block.getWorld();
        String worldName = world.getName();
        if (LivingAtlasPolicy.isExcludedWorld(worldName, cfg.excludedWorlds())) {
            return;
        }

        // 高清實景圖磚：任何地表變動防抖重繪該區塊（30 秒內不重複重繪，零負擔）
        if (cfg.tilesEnabled()) {
            enqueuePassiveChunkRender(worldName, block.getX() >> 4, block.getZ() >> 4, CHUNK_RERENDER_DEBOUNCE_MS);
        }

        if (player.getGameMode() == GameMode.CREATIVE || player.getGameMode() == GameMode.SPECTATOR) {
            return;
        }
        if (isSoulProjecting(player) || !isContributeEnabledFor(player)) {
            return;
        }
        if (!LivingAtlasPolicy.isArchitecturalBlockName(block.getType().name())) {
            return;
        }

        int cx = LivingAtlasPolicy.toCellCoord(block.getX(), cfg.cellSizeBlocks());
        int cz = LivingAtlasPolicy.toCellCoord(block.getZ(), cfg.cellSizeBlocks());
        String weekKey = LivingAtlasPolicy.isoWeekKey(Instant.now(), ZoneId.systemDefault());
        WeeklyCellKey key = new WeeklyCellKey(worldName, weekKey, cx, cz);

        weeklyCells.compute(key, (k, existing) -> {
            if (existing == null) {
                return new WeeklyCellRecord(worldName, weekKey, cx, cz, placed ? 1 : 0, placed ? 0 : 1, 0, 0, 0, "unknown");
            }
            return new WeeklyCellRecord(
                    existing.world(), existing.weekKey(), existing.cx(), existing.cz(),
                    existing.placed() + (placed ? 1 : 0),
                    existing.broken() + (placed ? 0 : 1),
                    existing.travelWalk(), existing.travelVehicle(), existing.travelElytra(),
                    existing.dominantBiome()
            );
        });
        dirtyCellKeys.add(key);
    }

    // ==================== 低頻足跡、點對點廊道與被動圖磚採樣 ====================

    private void tickSampleOnlinePlayers() {
        LivingAtlasConfig cfg = this.config;
        if (!cfg.enabled()) {
            return;
        }
        Instant now = Instant.now();
        long nowMs = now.toEpochMilli();
        String weekKey = LivingAtlasPolicy.isoWeekKey(now, ZoneId.systemDefault());

        for (Player player : Bukkit.getOnlinePlayers()) {
            if (!player.isOnline() || player.isDead()) {
                continue;
            }
            if (player.getGameMode() == GameMode.SPECTATOR || isSoulProjecting(player) || isPlayerAfk(player)) {
                continue;
            }

            Location loc = player.getLocation();
            World world = loc.getWorld();
            if (world == null) {
                continue;
            }
            String worldName = world.getName();
            if (LivingAtlasPolicy.isExcludedWorld(worldName, cfg.excludedWorlds())) {
                continue;
            }

            int bx = loc.getBlockX();
            int by = loc.getBlockY();
            int bz = loc.getBlockZ();

            // 被動渲染玩家周邊 5×5 已載入區塊（10 分鐘內已渲染過即略過）
            if (cfg.tilesEnabled()) {
                int pChunkX = bx >> 4;
                int pChunkZ = bz >> 4;
                int r = cfg.passiveTileChunkRadius();
                for (int dx = -r; dx <= r; dx++) {
                    for (int dz = -r; dz <= r; dz++) {
                        enqueuePassiveChunkRender(worldName, pChunkX + dx, pChunkZ + dz, 600_000L);
                    }
                }
            }

            if (!isContributeEnabledFor(player)) {
                lastPlayerCell.remove(player.getUniqueId());
                continue;
            }

            int cx = LivingAtlasPolicy.toCellCoord(bx, cfg.cellSizeBlocks());
            int cz = LivingAtlasPolicy.toCellCoord(bz, cfg.cellSizeBlocks());
            CellCoord currentCell = new CellCoord(worldName, cx, cz);

            // 記錄點對點移動廊道線段（排除同格停留與遠距離傳送，僅計距離^2 ∈ [1, 8] 的連續行進）
            CellCoord prev = lastPlayerCell.put(player.getUniqueId(), currentCell);
            if (prev != null && worldName.equals(prev.world())) {
                int dcx = cx - prev.cx();
                int dcz = cz - prev.cz();
                int distSq = dcx * dcx + dcz * dcz;
                if (distSq >= 1 && distSq <= 8) {
                    TrailEdgeKey edgeKey = TrailEdgeKey.normalized(worldName, weekKey, prev.cx(), prev.cz(), cx, cz);
                    weeklyTrails.compute(edgeKey, (k, existing) -> new WeeklyTrailRecord(
                            edgeKey.world(), edgeKey.weekKey(), edgeKey.ax(), edgeKey.az(), edgeKey.bx(), edgeKey.bz(),
                            (existing == null ? 0 : existing.count()) + 1
                    ));
                    dirtyTrailKeys.add(edgeKey);
                }
            }

            String biomeKey = LivingAtlasPolicy.normalizeBiomeKey(world.getBiome(bx, by, bz).getKey().toString());
            int walkInc = 0, vehicleInc = 0, elytraInc = 0;
            if (player.isGliding()) {
                elytraInc = 1;
            } else if (player.isInsideVehicle()) {
                vehicleInc = 1;
            } else {
                walkInc = 1;
            }

            WeeklyCellKey cellKey = new WeeklyCellKey(worldName, weekKey, cx, cz);
            boolean isNewCellThisWeek = !weeklyCells.containsKey(cellKey);
            final int wInc = walkInc;
            final int vInc = vehicleInc;
            final int eInc = elytraInc;

            weeklyCells.compute(cellKey, (k, existing) -> {
                if (existing == null) {
                    return new WeeklyCellRecord(worldName, weekKey, cx, cz, 0, 0, wInc, vInc, eInc, biomeKey);
                }
                String resolvedBiome = !"unknown".equals(biomeKey) ? biomeKey : existing.dominantBiome();
                return new WeeklyCellRecord(
                        existing.world(), existing.weekKey(), existing.cx(), existing.cz(),
                        existing.placed(), existing.broken(),
                        existing.travelWalk() + wInc,
                        existing.travelVehicle() + vInc,
                        existing.travelElytra() + eInc,
                        resolvedBiome
                );
            });
            dirtyCellKeys.add(cellKey);

            if (!"unknown".equals(biomeKey)) {
                WorldBiomeKey wbKey = new WorldBiomeKey(worldName, biomeKey);
                worldBiomes.compute(wbKey, (k, existing) -> {
                    if (existing == null) {
                        return new WorldBiomeRecord(worldName, biomeKey, nowMs, 1);
                    }
                    int nextCells = isNewCellThisWeek ? existing.exploredCells() + 1 : existing.exploredCells();
                    return new WorldBiomeRecord(existing.world(), existing.biomeKey(), existing.firstSeenAt(), nextCells);
                });
                dirtyBiomeKeys.add(wbKey);
            }
        }
    }

    private void enqueuePassiveChunkRender(String worldName, int chunkX, int chunkZ, long minIntervalMs) {
        ChunkRenderTarget target = new ChunkRenderTarget(worldName, chunkX, chunkZ);
        long now = System.currentTimeMillis();
        Long last = chunkLastRenderedMs.get(target);
        if (last != null && (now - last) < minIntervalMs) {
            return;
        }
        if (passiveRenderQueuedSet.add(target)) {
            passiveRenderQueue.addLast(target);
        }
    }

    /**
     * 每 2 ticks 最多於主執行緒擷取 2 個「已載入」區塊的 {@code ChunkSnapshot} 送交背景圖磚池，完全不影響 TPS。
     */
    private void tickDrainPassiveTileQueue() {
        if (!config.enabled() || !config.tilesEnabled() || passiveRenderQueue.isEmpty()) {
            return;
        }
        int processed = 0;
        long now = System.currentTimeMillis();
        while (processed < 2 && !passiveRenderQueue.isEmpty()) {
            ChunkRenderTarget target = passiveRenderQueue.pollFirst();
            passiveRenderQueuedSet.remove(target);
            if (target == null) break;

            World world = Bukkit.getWorld(target.world());
            if (world == null || !world.isChunkLoaded(target.cx(), target.cz())) {
                continue;
            }
            Chunk chunk = world.getChunkAt(target.cx(), target.cz());
            chunkLastRenderedMs.put(target, now);
            tileStore.submitChunkSnapshot(
                    chunk.getChunkSnapshot(true, true, false),
                    world.getEnvironment(),
                    world.getMinHeight(),
                    world.getMaxHeight()
            );
            processed++;
        }
    }

    // ==================== 管理員低速背景補掃既有已生成大陸（絕不生成新地形） ====================

    public void startBackfillRender(CommandSender sender, World world, int centerX, int centerZ, int radiusBlocks) {
        LivingAtlasConfig cfg = this.config;
        if (!cfg.enabled() || !cfg.tilesEnabled()) {
            sender.sendMessage(BaseMenu.colorizeItemText("&e[LivingAtlas] 高清圖磚渲染目前已停用（gameplay/living-atlas.yml）。"));
            return;
        }
        if (LivingAtlasPolicy.isExcludedWorld(world.getName(), cfg.excludedWorlds())) {
            sender.sendMessage(BaseMenu.colorizeItemText("&e[LivingAtlas] 世界 &f" + world.getName() + " &e在排除清單中，無法補掃。"));
            return;
        }
        if (backfillTask != null) {
            sender.sendMessage(BaseMenu.colorizeItemText("&e[LivingAtlas] 已有正在進行中的補掃任務，可先輸入 &f/sfbridge atlas render stop &e中止。"));
            return;
        }

        int clampedRadius = Math.max(64, Math.min(cfg.maxRenderRadiusBlocks(), radiusBlocks));
        int chunkRadius = (clampedRadius + 15) >> 4;
        int centerCx = centerX >> 4;
        int centerCz = centerZ >> 4;
        final String worldName = world.getName();
        final java.io.File regionDir = resolveRegionDirectory(world);

        // 純記憶體產生螺旋座標清單（絕不在主執行緒呼叫會阻塞磁碟 I/O 的 world.isChunkGenerated！）
        // 僅先以極輕量的 region/*.mca 檔案存在清單過濾完全空白的 32×32 大區，其餘交由 getChunkAtAsync(cx, cz, false) 全非同步判定
        Set<Long> existingRegions = scanExistingRegionCoords(regionDir);
        List<int[]> targets = new ArrayList<>();
        for (int dx = -chunkRadius; dx <= chunkRadius; dx++) {
            for (int dz = -chunkRadius; dz <= chunkRadius; dz++) {
                if (dx * dx + dz * dz > chunkRadius * chunkRadius) continue;
                int cx = centerCx + dx;
                int cz = centerCz + dz;
                if (!existingRegions.isEmpty()) {
                    long rKey = packRegionKey(Math.floorDiv(cx, 32), Math.floorDiv(cz, 32));
                    if (!existingRegions.contains(rKey)) {
                        continue;
                    }
                }
                targets.add(new int[]{cx, cz, dx * dx + dz * dz});
            }
        }
        targets.sort(java.util.Comparator.comparingInt(a -> a[2]));

        if (targets.isEmpty()) {
            sender.sendMessage(BaseMenu.colorizeItemText("&e[LivingAtlas] 指定範圍內沒有已生成的區域檔可渲染。"));
            return;
        }

        sender.sendMessage(BaseMenu.colorizeItemText(
                "&a[LivingAtlas] 開始零阻塞背景補掃 &f" + worldName
                        + " &a中心 (" + centerX + ", " + centerZ + ") 半徑 &e" + clampedRadius + " 格&a，"
                        + "待檢視 &e" + targets.size() + " &a個候選區塊（全程非同步、絕不生成新地形；可隨時 /sfbridge atlas render stop 停止）。"
        ));

        final int total = targets.size();
        final int[] cursor = {0};
        final int[] scanned = {0};
        final int[] rendered = {0};
        final int[] inFlight = {0};

        this.backfillTask = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            World w = Bukkit.getWorld(worldName);
            if (w == null) {
                cancelBackfillTask();
                return;
            }
            if (inFlight[0] >= 6) {
                return;
            }
            int dispatched = 0;
            while (dispatched < 4 && cursor[0] < total && inFlight[0] < 6) {
                int[] pair = targets.get(cursor[0]++);
                int cx = pair[0];
                int cz = pair[1];
                inFlight[0]++;
                dispatched++;

                w.getChunkAtAsync(cx, cz, false).whenComplete((chunk, ex) -> Bukkit.getScheduler().runTask(plugin, () -> {
                    inFlight[0] = Math.max(0, inFlight[0] - 1);
                    scanned[0]++;
                    if (ex == null && chunk != null) {
                        tileStore.submitChunkSnapshot(
                                chunk.getChunkSnapshot(true, true, false),
                                w.getEnvironment(),
                                w.getMinHeight(),
                                w.getMaxHeight()
                        );
                        rendered[0]++;
                    }
                    if (scanned[0] % 512 == 0) {
                        sender.sendMessage(BaseMenu.colorizeItemText(
                                "&7[LivingAtlas] 補掃進度：已檢視 &e" + scanned[0] + " / " + total
                                        + " &7格（已渲染 &a" + rendered[0] + " &7區塊｜圖磚 &f" + tileStore.totalTileCount() + " 張&7）"
                        ));
                    }
                }));
            }

            if (cursor[0] >= total && inFlight[0] == 0) {
                cancelBackfillTask();
                sender.sendMessage(BaseMenu.colorizeItemText(
                        "&a[LivingAtlas] 背景補掃完成！共渲染 &e" + rendered[0] + " &a個既有區塊，"
                                + "目前共 &e" + tileStore.totalTileCount() + " 張高清圖磚（待推送 " + tileStore.dirtyTileCount() + " 張）。"
                                + " &7輸入 &f/sfbridge atlas push &7即可立即推送至網頁！"
                ));
            }
        }, 2L, 2L);
    }

    private static java.io.File resolveRegionDirectory(World world) {
        java.io.File folder = world.getWorldFolder();
        java.io.File direct = new java.io.File(folder, "region");
        if (direct.isDirectory()) return direct;
        java.io.File dimNether = new java.io.File(folder, "DIM-1/region");
        if (dimNether.isDirectory()) return dimNether;
        java.io.File dimEnd = new java.io.File(folder, "DIM1/region");
        if (dimEnd.isDirectory()) return dimEnd;
        return direct;
    }

    static Set<Long> scanExistingRegionCoords(@Nullable java.io.File regionDir) {
        if (regionDir == null || !regionDir.isDirectory()) {
            return Set.of();
        }
        String[] names = regionDir.list();
        if (names == null || names.length == 0) {
            return Set.of();
        }
        Set<Long> out = new HashSet<>(names.length);
        for (String name : names) {
            if (!name.startsWith("r.") || !name.endsWith(".mca")) continue;
            String middle = name.substring(2, name.length() - 4);
            int dot = middle.indexOf('.');
            if (dot <= 0 || dot >= middle.length() - 1) continue;
            try {
                int rx = Integer.parseInt(middle.substring(0, dot));
                int rz = Integer.parseInt(middle.substring(dot + 1));
                out.add(packRegionKey(rx, rz));
            } catch (NumberFormatException ignored) {
            }
        }
        return out;
    }

    static long packRegionKey(int rx, int rz) {
        return (((long) rx) << 32) | (rz & 0xFFFFFFFFL);
    }

    private void cancelBackfillTask() {
        if (backfillTask != null) {
            backfillTask.cancel();
            backfillTask = null;
        }
    }

    // ==================== 快照與圖磚原子匯出推送 ====================

    public CompletableFuture<PublishOutcome> exportSnapshotAsync(boolean pushGithub) {
        if (!Bukkit.isPrimaryThread()) {
            CompletableFuture<PublishOutcome> future = new CompletableFuture<>();
            Bukkit.getScheduler().runTask(plugin, () ->
                    exportSnapshotAsync(pushGithub).whenComplete((res, ex) -> {
                        if (ex != null) future.completeExceptionally(ex);
                        else future.complete(res);
                    }));
            return future;
        }
        String json = LivingAtlasSnapshotBuilder.buildSnapshotJson(
                plugin,
                config,
                weeklyCells.values(),
                worldBiomes.values(),
                facilityCounters,
                weeklyTrails.values(),
                tileStore,
                Instant.now()
        );
        List<TileUpload> dirtyTiles = (pushGithub && config.tilesEnabled())
                ? tileStore.drainDirtyTilesForPush(config.maxTilesPerPush())
                : List.of();
        return publisher.publishAsync(json, dirtyTiles, config, pushGithub);
    }

    public int countActiveWorlds() {
        Set<String> worlds = new HashSet<>();
        for (WeeklyCellRecord r : weeklyCells.values()) worlds.add(r.world());
        for (WorldBiomeRecord b : worldBiomes.values()) worlds.add(b.world());
        return worlds.size();
    }

    public double getOverworldCoveragePercent() {
        Set<String> discovered = new HashSet<>();
        for (WorldBiomeRecord b : worldBiomes.values()) {
            if ("world".equalsIgnoreCase(b.world())) {
                discovered.add(b.biomeKey());
            }
        }
        return LivingAtlasPolicy.computeBiomeCoveragePercent(LivingAtlasPolicy.WorldCategory.OVERWORLD, discovered);
    }

    // ==================== 玩家與管理員指令 ====================

    public void handlePlayerAtlasCommand(CommandSender sender) {
        if (!config.enabled()) {
            sender.sendMessage(BaseMenu.colorizeItemText("&e[活體拓荒圖誌] 此模組目前尚未啟用（gameplay/living-atlas.yml）。"));
            return;
        }
        if (sender instanceof Player player && plugin.getBedrockFormManager() != null
                && plugin.getBedrockFormManager().isBedrockPlayer(player)) {
            if (plugin.getBedrockFormManager().openLivingAtlasForm(player)) {
                return;
            }
        }

        double overworldPct = getOverworldCoveragePercent();
        int trackedWorlds = Math.max(1, countActiveWorlds());
        String url = config.webUrl();

        sender.sendMessage(BaseMenu.colorizeItemText("&6&l══════ 伺服器活體拓荒圖誌（Living Atlas） ══════"));
        sender.sendMessage(BaseMenu.colorizeItemText(
                "&7主世界生態域探索進度：&e" + overworldPct + "% &8｜ &7已收錄世界：&f" + trackedWorlds + " 個 &8｜ &7高清實景圖磚：&f"
                        + tileStore.totalTileCount() + " 張"
        ));
        if (sender instanceof Player p) {
            boolean contrib = isContributeEnabledFor(p);
            sender.sendMessage(BaseMenu.colorizeItemText(
                    "&7個人匿名拓荒統計貢獻：" + (contrib ? "&a✔ 開啟中" : "&c✘ 已關閉")
                            + " &8（可於 /sfu 個人設定隨時切換）"
            ));
        }

        Component linkLine = Component.text("▸ 點擊開啟網頁互動高清地圖：", NamedTextColor.GOLD)
                .append(Component.text(url, NamedTextColor.AQUA, TextDecoration.UNDERLINED)
                        .clickEvent(ClickEvent.openUrl(url))
                        .hoverEvent(HoverEvent.showText(Component.text("點擊在瀏覽器開啟伺服器活體拓荒圖誌", NamedTextColor.YELLOW))));
        sender.sendMessage(linkLine);
    }

    public void handleAdminCommand(CommandSender sender, String[] args) {
        if (!sender.hasPermission("sfutilitybridge.admin")) {
            BaseMenu.sendConfigMessage(plugin, sender, "messages.no-permission", "&c你沒有使用此指令的權限。");
            return;
        }
        String sub = args.length >= 2 ? args[1].toLowerCase(Locale.ROOT) : "status";
        switch (sub) {
            case "status" -> sendAdminStatus(sender);
            case "export" -> {
                sender.sendMessage(BaseMenu.colorizeItemText("&e[LivingAtlas] 正在彙整並寫出本地圖誌快照..."));
                exportSnapshotAsync(false).thenAccept(outcome -> Bukkit.getScheduler().runTask(plugin, () -> {
                    if (outcome.localWritten()) {
                        sender.sendMessage(BaseMenu.colorizeItemText("&a[LivingAtlas] 本地快照已匯出：&f" + outcome.localPath()));
                    } else {
                        sender.sendMessage(BaseMenu.colorizeItemText("&c[LivingAtlas] 本地匯出失敗或設定已停用，請查看後台日誌。"));
                    }
                }));
            }
            case "push" -> {
                if (args.length >= 3 && "all".equalsIgnoreCase(args[2])) {
                    tileStore.markAllExistingTilesDirty();
                }
                int pending = tileStore.dirtyTileCount();
                sender.sendMessage(BaseMenu.colorizeItemText(
                        "&e[LivingAtlas] 正在單筆原子推送快照與待同步圖磚（本次最多 "
                                + Math.min(pending, config.maxTilesPerPush()) + "/" + pending + " 張）至 &f" + config.githubBranch() + "&e..."
                ));
                exportSnapshotAsync(true).thenAccept(outcome -> Bukkit.getScheduler().runTask(plugin, () -> {
                    if (outcome.githubSucceeded()) {
                        int remain = tileStore.dirtyTileCount();
                        String extra = remain > 0 ? " &7（尚餘 " + remain + " 張圖磚，可再輸入 /sfbridge atlas push 續推）" : "";
                        sender.sendMessage(BaseMenu.colorizeItemText("&a[LivingAtlas] " + outcome.githubMessage() + extra));
                    } else {
                        sender.sendMessage(BaseMenu.colorizeItemText("&c[LivingAtlas] " + outcome.githubMessage()));
                    }
                }));
            }
            case "render" -> handleRenderSubcommand(sender, args);
            case "reset" -> {
                if (args.length < 3 || args[2].isBlank()) {
                    sender.sendMessage(BaseMenu.colorizeItemText("&e用法：&f/sfbridge atlas reset <世界名稱>"));
                    return;
                }
                String targetWorld = args[2].trim();
                resetWorldData(targetWorld);
                sender.sendMessage(BaseMenu.colorizeItemText("&a[LivingAtlas] 已清除世界 &f" + targetWorld + " &a的歷史圖誌資料與本機圖磚。"));
            }
            default -> sender.sendMessage(BaseMenu.colorizeItemText(
                    "&e用法：&f/sfbridge atlas [status|export|push [all]|render [半徑|stop]|reset <世界名稱>]"
            ));
        }
    }

    private void handleRenderSubcommand(CommandSender sender, String[] args) {
        if (args.length >= 3 && "stop".equalsIgnoreCase(args[2])) {
            if (backfillTask != null) {
                cancelBackfillTask();
                sender.sendMessage(BaseMenu.colorizeItemText("&a[LivingAtlas] 已中止進行中的背景補掃任務。"));
            } else {
                sender.sendMessage(BaseMenu.colorizeItemText("&7[LivingAtlas] 目前沒有正在執行的補掃任務。"));
            }
            return;
        }
        int radius = 512;
        if (args.length >= 3) {
            try {
                radius = Integer.parseInt(args[2]);
            } catch (NumberFormatException e) {
                sender.sendMessage(BaseMenu.colorizeItemText("&c半徑必須為整數格數（例如 512、1024），或輸入 stop 停止。"));
                return;
            }
        }
        World targetWorld;
        int cx, cz;
        if (sender instanceof Player player) {
            targetWorld = player.getWorld();
            cx = player.getLocation().getBlockX();
            cz = player.getLocation().getBlockZ();
        } else {
            targetWorld = Bukkit.getWorld("world");
            if (targetWorld == null && !Bukkit.getWorlds().isEmpty()) {
                targetWorld = Bukkit.getWorlds().get(0);
            }
            if (targetWorld == null) {
                sender.sendMessage(BaseMenu.colorizeItemText("&c找不到可補掃的世界。"));
                return;
            }
            Location spawn = targetWorld.getSpawnLocation();
            cx = spawn.getBlockX();
            cz = spawn.getBlockZ();
        }
        startBackfillRender(sender, targetWorld, cx, cz, radius);
    }

    public List<String> tabCompleteAdmin(String[] args) {
        if (args.length == 2) {
            return List.of("status", "export", "push", "render", "reset").stream()
                    .filter(s -> s.startsWith(args[1].toLowerCase(Locale.ROOT)))
                    .toList();
        }
        if (args.length == 3 && "push".equalsIgnoreCase(args[1])) {
            return "all".startsWith(args[2].toLowerCase(Locale.ROOT)) ? List.of("all") : List.of();
        }
        if (args.length == 3 && "render".equalsIgnoreCase(args[1])) {
            return List.of("256", "512", "1024", "2048", "stop").stream()
                    .filter(s -> s.startsWith(args[2].toLowerCase(Locale.ROOT)))
                    .toList();
        }
        if (args.length == 3 && "reset".equalsIgnoreCase(args[1])) {
            String prefix = args[2].toLowerCase(Locale.ROOT);
            Set<String> worlds = new LinkedHashSet<>();
            for (World w : Bukkit.getWorlds()) worlds.add(w.getName());
            for (WeeklyCellRecord r : weeklyCells.values()) worlds.add(r.world());
            return worlds.stream().filter(w -> w.toLowerCase(Locale.ROOT).startsWith(prefix)).toList();
        }
        return List.of();
    }

    public void resetWorldData(String worldName) {
        weeklyCells.keySet().removeIf(k -> worldName.equals(k.world()));
        dirtyCellKeys.removeIf(k -> worldName.equals(k.world()));
        worldBiomes.keySet().removeIf(k -> worldName.equals(k.world()));
        dirtyBiomeKeys.removeIf(k -> worldName.equals(k.world()));
        weeklyTrails.keySet().removeIf(k -> worldName.equals(k.world()));
        dirtyTrailKeys.removeIf(k -> worldName.equals(k.world()));
        facilityCounters.entrySet().removeIf(e -> worldName.equals(e.getValue().world()));
        dirtyCounterKeys.removeIf(k -> !facilityCounters.containsKey(k));
        chunkLastRenderedMs.keySet().removeIf(k -> worldName.equals(k.world()));
        tileStore.deleteWorldTiles(worldName);
        repository.deleteWorldSync(worldName);
        if (config.enabled()) {
            exportSnapshotAsync(false);
        }
    }

    private void sendAdminStatus(CommandSender sender) {
        LivingAtlasConfig cfg = this.config;
        PublishOutcome last = publisher.getLastOutcome();
        sender.sendMessage(BaseMenu.colorizeItemText("&6&l══════ Living Atlas 運行狀態 ══════"));
        sender.sendMessage(BaseMenu.colorizeItemText(
                "&7模組狀態：" + (cfg.enabled() ? "&a啟用" : "&c停用")
                        + " &8｜ &7高清圖磚：" + (cfg.tilesEnabled() ? "&a1px=1格 (" + tileStore.totalTileCount() + " 張 / 待推 " + tileStore.dirtyTileCount() + ")" : "&7停用")
                        + " &8｜ &7補掃：" + (backfillTask != null ? "&e進行中" : "&7閒置")
        ));
        sender.sendMessage(BaseMenu.colorizeItemText(
                "&7週格網：&e" + weeklyCells.size()
                        + " &8｜ &7生態域：&e" + worldBiomes.size()
                        + " &8｜ &7移動廊道線：&e" + weeklyTrails.size()
                        + " &8｜ &7設施計數：&e" + facilityCounters.size()
        ));
        sender.sendMessage(BaseMenu.colorizeItemText(
                "&7GitHub 推送：" + (cfg.isGithubPushReady()
                        ? "&a就緒 &7(" + cfg.githubRepo() + "@" + cfg.githubBranch() + ")"
                        : (cfg.githubEnabled() ? "&e已啟用但未設定 Token" : "&7未啟用（僅本地匯出）"))
        ));
        sender.sendMessage(BaseMenu.colorizeItemText(
                "&7選用 HTTP 端點：" + (publisher.isHttpRunning()
                        ? "&a運行中 &7(http://" + cfg.httpBindHost() + ":" + cfg.httpPort() + cfg.httpPath() + ")"
                        : "&7關閉")
        ));
        if (last != null) {
            sender.sendMessage(BaseMenu.colorizeItemText(
                    "&7最近一次匯出：本地=" + (last.localWritten() ? "&a成功" : "&c失敗/略過")
                            + " &7｜ GitHub=" + (last.githubAttempted() ? (last.githubSucceeded() ? "&a成功" : "&c失敗") : "&7未執行")
                            + " &8(" + last.githubMessage() + ")"
            ));
        }
    }

    // ==================== 排程與持久化 ====================

    private void restartTasks() {
        stopTasks();
        LivingAtlasConfig cfg = this.config;
        if (!cfg.enabled()) {
            return;
        }
        long sampleTicks = cfg.sampleIntervalSeconds() * 20L;
        this.sampleTask = Bukkit.getScheduler().runTaskTimer(plugin, this::tickSampleOnlinePlayers, sampleTicks, sampleTicks);
        this.tileDrainTask = Bukkit.getScheduler().runTaskTimer(plugin, this::tickDrainPassiveTileQueue, 4L, 2L);
        this.dbFlushTask = Bukkit.getScheduler().runTaskTimer(plugin, this::flushDirtyAsync, DB_FLUSH_INTERVAL_TICKS, DB_FLUSH_INTERVAL_TICKS);
        long syncTicks = cfg.syncIntervalMinutes() * 60L * 20L;
        this.publishTask = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            flushDirtyAsync();
            exportSnapshotAsync(cfg.isGithubPushReady());
        }, syncTicks, syncTicks);
    }

    private void stopTasks() {
        if (sampleTask != null) { sampleTask.cancel(); sampleTask = null; }
        if (tileDrainTask != null) { tileDrainTask.cancel(); tileDrainTask = null; }
        if (dbFlushTask != null) { dbFlushTask.cancel(); dbFlushTask = null; }
        if (publishTask != null) { publishTask.cancel(); publishTask = null; }
    }

    private void incrementCounter(String kind, String entityId, String world, long nowMs) {
        CounterKey key = new CounterKey(kind, entityId);
        facilityCounters.compute(key, (k, existing) -> {
            long next = (existing == null ? 0L : existing.totalCount()) + 1L;
            String resolvedWorld = (world != null && !world.isBlank()) ? world : (existing != null ? existing.world() : "");
            return new FacilityCounterRecord(kind, entityId, resolvedWorld, next, nowMs);
        });
        dirtyCounterKeys.add(key);
    }

    private void flushDirtyAsync() {
        DirtySnapshot snap = drainDirtySnapshot();
        if (snap == null) return;
        repository.saveBatchAsync(snap.cells(), snap.biomes(), snap.counters(), snap.trails(), snap.keepWeeks());
    }

    private void flushDirtySync() {
        DirtySnapshot snap = drainDirtySnapshot();
        if (snap == null) return;
        repository.saveBatchSync(snap.cells(), snap.biomes(), snap.counters(), snap.trails(), snap.keepWeeks());
    }

    private record DirtySnapshot(
            List<WeeklyCellRecord> cells,
            List<WorldBiomeRecord> biomes,
            List<FacilityCounterRecord> counters,
            List<WeeklyTrailRecord> trails,
            Set<String> keepWeeks
    ) {
    }

    private @Nullable DirtySnapshot drainDirtySnapshot() {
        if (dirtyCellKeys.isEmpty() && dirtyBiomeKeys.isEmpty() && dirtyCounterKeys.isEmpty() && dirtyTrailKeys.isEmpty()) {
            return null;
        }
        List<WeeklyCellRecord> cells = new ArrayList<>();
        for (WeeklyCellKey k : new ArrayList<>(dirtyCellKeys)) {
            dirtyCellKeys.remove(k);
            WeeklyCellRecord rec = weeklyCells.get(k);
            if (rec != null) cells.add(rec);
        }
        List<WorldBiomeRecord> biomes = new ArrayList<>();
        for (WorldBiomeKey k : new ArrayList<>(dirtyBiomeKeys)) {
            dirtyBiomeKeys.remove(k);
            WorldBiomeRecord rec = worldBiomes.get(k);
            if (rec != null) biomes.add(rec);
        }
        List<FacilityCounterRecord> counters = new ArrayList<>();
        for (CounterKey k : new ArrayList<>(dirtyCounterKeys)) {
            dirtyCounterKeys.remove(k);
            FacilityCounterRecord rec = facilityCounters.get(k);
            if (rec != null) counters.add(rec);
        }
        List<WeeklyTrailRecord> trails = new ArrayList<>();
        for (TrailEdgeKey k : new ArrayList<>(dirtyTrailKeys)) {
            dirtyTrailKeys.remove(k);
            WeeklyTrailRecord rec = weeklyTrails.get(k);
            if (rec != null) trails.add(rec);
        }

        Set<String> keepWeeks = new LinkedHashSet<>(
                LivingAtlasPolicy.recentWeekKeys(Instant.now(), ZoneId.systemDefault(), config.historyWeeks())
        );
        weeklyCells.keySet().removeIf(k -> !keepWeeks.contains(k.weekKey()));
        weeklyTrails.keySet().removeIf(k -> !keepWeeks.contains(k.weekKey()));

        return new DirtySnapshot(cells, biomes, counters, trails, keepWeeks);
    }

    private boolean isSoulProjecting(Player player) {
        return plugin.getSoulProjectionManager() != null && plugin.getSoulProjectionManager().isProjecting(player);
    }

    private boolean isPlayerAfk(Player player) {
        return plugin.getAfkProtectionManager() != null && plugin.getAfkProtectionManager().isAfk(player);
    }
}
