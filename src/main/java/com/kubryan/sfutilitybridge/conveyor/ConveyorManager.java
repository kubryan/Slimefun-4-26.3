package com.kubryan.sfutilitybridge.conveyor;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.conveyor.ConveyorBudgetPolicy.BeltCandidate;
import com.kubryan.sfutilitybridge.conveyor.ConveyorBudgetPolicy.BudgetDecision;
import com.kubryan.sfutilitybridge.conveyor.ConveyorBudgetPolicy.BudgetTier;
import com.kubryan.sfutilitybridge.conveyor.ConveyorDiffEngine.DetectedTransfer;
import com.kubryan.sfutilitybridge.conveyor.ConveyorDiffEngine.DiffOutcome;
import com.kubryan.sfutilitybridge.conveyor.ConveyorModels.BeltSpeed;
import com.kubryan.sfutilitybridge.conveyor.ConveyorModels.BeltVisualState;
import com.kubryan.sfutilitybridge.conveyor.ConveyorModels.BlockPos;
import com.kubryan.sfutilitybridge.conveyor.ConveyorModels.ConveyorBelt;
import com.kubryan.sfutilitybridge.conveyor.ConveyorModels.ConveyorItemFingerprint;
import com.kubryan.sfutilitybridge.conveyor.ConveyorModels.ConveyorTheme;
import com.kubryan.sfutilitybridge.conveyor.ConveyorModels.DetectMode;
import com.kubryan.sfutilitybridge.conveyor.ConveyorModels.OpResult;
import com.kubryan.sfutilitybridge.conveyor.ConveyorPathMath.PathSegment;
import com.kubryan.sfutilitybridge.conveyor.ConveyorPathMath.ValidationResult;
import com.kubryan.sfutilitybridge.database.DatabaseManager;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import com.kubryan.sfutilitybridge.land.Claim;
import com.kubryan.sfutilitybridge.land.ClaimManager;
import com.kubryan.sfutilitybridge.land.LandFlag;
import com.kubryan.sfutilitybridge.module.BridgeModule;
import com.kubryan.sfutilitybridge.preferences.PlayerPreferencesManager;
import io.github.thebusybiscuit.slimefun4.api.items.SlimefunItem;
import io.github.thebusybiscuit.slimefun4.core.networks.cargo.CargoNet;
import io.github.thebusybiscuit.slimefun4.implementation.Slimefun;
import me.mrCookieSlime.Slimefun.api.BlockStorage;
import me.mrCookieSlime.Slimefun.api.inventory.BlockMenu;
import me.mrCookieSlime.Slimefun.api.item_transport.ItemTransportFlow;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.Container;
import org.bukkit.block.DoubleChest;
import org.bukkit.block.data.Directional;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerItemHeldEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.world.ChunkUnloadEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.EnchantmentStorageMeta;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.PotionMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionType;
import org.bukkit.scheduler.BukkitTask;
import org.jetbrains.annotations.Nullable;

import java.io.File;
import java.sql.SQLException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 視覺輸送帶總控管理器（實作 {@link BridgeModule} 與 {@link Listener}）：
 * <ul>
 *     <li>驗證 Slimefun4 {@code CargoNet} 同網、同頻道與節點有效性（100% 尊重原版物流）。</li>
 *     <li>週期性只讀容器／{@code BlockMenu} 快照差異比對（絕不修改任何真實物品）。</li>
 *     <li>整合 48 格休眠、全服 1500 實體／80 條智慧預算降級、Java／基岩鋪設狀態機與個人隱藏偏好。</li>
 * </ul>
 */
public final class ConveyorManager implements BridgeModule, Listener {

    public static final String MODULE_ID = "conveyor";
    public static final String USE_PERMISSION = "sfutilitybridge.conveyor.use";
    public static final String ADMIN_PERMISSION = "sfutilitybridge.conveyor.admin";
    public static final String BYPASS_PERMISSION = "sfutilitybridge.conveyor.bypass";

    public static final String NODE_INPUT_ID = "CARGO_NODE_INPUT";
    public static final String NODE_CONNECTOR_ID = "CARGO_NODE";
    public static final String NODE_OUTPUT_ID = "CARGO_NODE_OUTPUT";
    public static final String NODE_OUTPUT_ADV_ID = "CARGO_NODE_OUTPUT_ADVANCED";

    private static final long SESSION_TIMEOUT_MS = 60_000L;
    private static final long MINUTE_WINDOW_MS = 60_000L;
    private static final PlainTextComponentSerializer PLAIN = PlainTextComponentSerializer.plainText();

    private final SFUtilityBridge plugin;
    private final ConveyorRepository repository;
    private final ConveyorSlimefunRegistry slimefunRegistry;
    private final ConveyorRenderer renderer;
    private final NamespacedKey viewerVisiblePdcKey;

    private volatile ConveyorConfig config;
    private long tickCounter = 0L;

    @Nullable
    private BukkitTask animationTask;
    @Nullable
    private BukkitTask sampleTask;
    @Nullable
    private BukkitTask maintenanceTask;

    /** 單條輸送帶的執行期動態狀態 */
    private final Map<String, BeltRuntime> runtimes = new ConcurrentHashMap<>();
    /** 玩家鋪設工作階段 */
    private final Map<UUID, PlacementSession> placementSessions = new ConcurrentHashMap<>();
    /** 最近一次玩家對容器執行點擊／拖曳的 tick（供單端模式排除手動拿取） */
    private final Map<String, Long> containerInteractTicks = new ConcurrentHashMap<>();

    public ConveyorManager(SFUtilityBridge plugin) {
        this.plugin = Objects.requireNonNull(plugin, "plugin");
        this.config = ConveyorConfig.fromConfig(plugin.getConfig());
        File yamlFallback = new File(plugin.getDataFolder(), "content/conveyors.yml");
        this.repository = new ConveyorRepository(plugin.getLogger(), yamlFallback);
        this.slimefunRegistry = new ConveyorSlimefunRegistry(plugin);
        this.renderer = new ConveyorRenderer(plugin);
        this.viewerVisiblePdcKey = new NamespacedKey(plugin, "visual_conveyor_visible");
    }

    /** 玩家鋪設中的暫存狀態 */
    public static final class PlacementSession {
        private final String worldName;
        private final BlockPos inputNode;
        private final int cargoFrequency;
        private final List<BlockPos> relayNodes = new ArrayList<>();
        private boolean continuousMode;
        private long lastActivityMs;

        PlacementSession(String worldName, BlockPos inputNode, int cargoFrequency) {
            this.worldName = worldName;
            this.inputNode = inputNode;
            this.cargoFrequency = cargoFrequency;
            this.continuousMode = false;
            this.lastActivityMs = System.currentTimeMillis();
        }

        public String worldName() { return worldName; }
        public BlockPos inputNode() { return inputNode; }
        public int cargoFrequency() { return cargoFrequency; }
        public List<BlockPos> relayNodes() { return List.copyOf(relayNodes); }
        public boolean isContinuousMode() { return continuousMode; }
        public void setContinuousMode(boolean value) { this.continuousMode = value; touch(); }
        public void touch() { this.lastActivityMs = System.currentTimeMillis(); }
        public boolean isExpired(long nowMs) { return (nowMs - lastActivityMs) > SESSION_TIMEOUT_MS; }

        public BlockPos lastPoint() {
            return relayNodes.isEmpty() ? inputNode : relayNodes.get(relayNodes.size() - 1);
        }

        public List<BlockPos> allCurrentPoints() {
            List<BlockPos> list = new ArrayList<>(relayNodes.size() + 1);
            list.add(inputNode);
            list.addAll(relayNodes);
            return list;
        }
    }

    private record FlowSample(long timestampMs, int count) {
    }

    private static final class BeltRuntime {
        List<PathSegment> segments;
        int[] boundingBox;
        BeltVisualState state = BeltVisualState.SLEEPING;
        BudgetTier budgetTier = BudgetTier.FULL;
        boolean bedrockOnlyViewers = false;

        Map<ConveyorItemFingerprint, Integer> prevSrcCounts;
        Map<ConveyorItemFingerprint, Integer> prevDstCounts;
        final Map<ConveyorItemFingerprint, ItemStack> displayCache = new HashMap<>();
        long lastTransferTick = -1L;
        long lastSpawnTick = -1L;
        final Deque<FlowSample> recentMinuteFlows = new ArrayDeque<>();

        BeltRuntime(ConveyorBelt belt) {
            rebuildGeometry(belt);
        }

        void rebuildGeometry(ConveyorBelt belt) {
            List<BlockPos> wps = belt.allWaypoints();
            this.segments = ConveyorPathMath.buildSegmentsUnchecked(wps);
            this.boundingBox = ConveyorPathMath.computeBoundingBox(wps);
        }

        void resetSnapshots() {
            this.prevSrcCounts = null;
            this.prevDstCounts = null;
            this.displayCache.clear();
        }

        void recordFlow(long nowMs, int count) {
            if (count <= 0) return;
            recentMinuteFlows.addLast(new FlowSample(nowMs, count));
            pruneFlow(nowMs);
        }

        int getLastMinuteCount(long nowMs) {
            pruneFlow(nowMs);
            int sum = 0;
            for (FlowSample fs : recentMinuteFlows) {
                sum += fs.count();
            }
            return sum;
        }

        private void pruneFlow(long nowMs) {
            while (!recentMinuteFlows.isEmpty() && (nowMs - recentMinuteFlows.peekFirst().timestampMs()) > MINUTE_WINDOW_MS) {
                recentMinuteFlows.pollFirst();
            }
        }
    }

    // =========================================================================
    // BridgeModule 與生命週期
    // =========================================================================

    @Override
    public String id() {
        return MODULE_ID;
    }

    @Override
    public String displayName() {
        return "視覺輸送帶";
    }

    public ConveyorConfig getConfig() {
        return config;
    }

    public ConveyorRepository getRepository() {
        return repository;
    }

    public ConveyorRenderer getRenderer() {
        return renderer;
    }

    public ConveyorSlimefunRegistry getSlimefunRegistry() {
        return slimefunRegistry;
    }

    public boolean isFeatureEnabled() {
        return config.enabled();
    }

    /** 註冊資料庫遷移（早於 start 呼叫）。 */
    public void initializeDatabase() {
        DatabaseManager db = plugin.getDatabaseManager();
        if (db == null || !db.isAvailable()) {
            repository.initializeYamlOnly();
            return;
        }
        try {
            db.registerMigration(ConveyorRepository.createMigrationV1());
        } catch (Exception ex) {
            plugin.getLogger().warning("註冊視覺輸送帶資料庫遷移失敗，改用本地 YAML 降級模式：" + ex.getMessage());
            repository.initializeYamlOnly();
            return;
        }
        initRepoFromDatabase(db);
    }

    private void initRepoFromDatabase(DatabaseManager db) {
        ConveyorRepository.ConnectionExecutor exec = new ConveyorRepository.ConnectionExecutor() {
            @Override
            public <T> T withConnection(ConveyorRepository.SqlWork<T> work) throws SQLException {
                return db.withConnection(conn -> {
                    try {
                        return work.apply(conn);
                    } catch (SQLException ex) {
                        throw new RuntimeException(ex);
                    }
                });
            }
        };
        repository.initializeWithExecutor(exec, db.getDialect(), db.getConfig().tablePrefix());
        // 執行期將寫入切為非同步執行緒
        repository.setWriteExecutor(task -> {
            if (plugin.isEnabled()) {
                Bukkit.getScheduler().runTaskAsynchronously(plugin, task);
            } else {
                task.run();
            }
        });
    }

    /** 向 Slimefun4 註冊視覺輸送帶捲道具（於 SfuResearchRegistry 之前呼叫）。 */
    public void registerSlimefunItems() {
        if (!Bukkit.getPluginManager().isPluginEnabled("Slimefun")) {
            plugin.getLogger().warning("未偵測到 Slimefun4，略過視覺輸送帶道具註冊。");
            return;
        }
        slimefunRegistry.register();
    }

    public void start() {
        this.config = ConveyorConfig.fromConfig(plugin.getConfig());
        stopTasks();
        renderer.cleanupAllWorlds();
        runtimes.clear();
        placementSessions.clear();

        if (!config.enabled()) {
            return;
        }

        for (Player online : Bukkit.getOnlinePlayers()) {
            renderer.setViewerHidden(online, !isVisibleFor(online));
        }

        for (ConveyorBelt belt : repository.getAllBelts()) {
            runtimes.put(belt.id(), new BeltRuntime(belt));
        }

        startTasks();
        plugin.getLogger().info("已啟用視覺輸送帶系統（已載入 " + runtimes.size()
                + " 條輸送帶，儲存後端：" + (repository.isUsingDatabase() ? "資料庫" : "YAML 降級") + "）。");
    }

    @Override
    public void reload() {
        this.config = ConveyorConfig.fromConfig(plugin.getConfig());
        stopTasks();
        renderer.cleanupAllWorlds();
        runtimes.clear();
        placementSessions.clear();

        if (!config.enabled()) {
            plugin.getLogger().info("視覺輸送帶系統已依設定停用。");
            return;
        }

        DatabaseManager db = plugin.getDatabaseManager();
        if (db != null && db.isAvailable()) {
            initRepoFromDatabase(db);
        } else {
            repository.initializeYamlOnly();
        }

        for (Player online : Bukkit.getOnlinePlayers()) {
            renderer.setViewerHidden(online, !isVisibleFor(online));
        }
        for (ConveyorBelt belt : repository.getAllBelts()) {
            runtimes.put(belt.id(), new BeltRuntime(belt));
        }
        startTasks();
        plugin.getLogger().info("已熱重載視覺輸送帶系統（活躍上限：" + config.maxActiveBelts()
                + " 條 / " + config.maxTotalDisplayEntities() + " 實體）。");
    }

    public void shutdown() {
        stopTasks();
        repository.setWriteExecutor(Runnable::run);
        renderer.cleanupAllWorlds();
        runtimes.clear();
        placementSessions.clear();
        containerInteractTicks.clear();
    }

    private void startTasks() {
        // 1. 2-tick 視覺動畫排程
        this.animationTask = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            tickCounter += 2L;
            if (runtimes.isEmpty()) {
                return;
            }
            Map<String, ConveyorBelt> activeMap = new HashMap<>();
            for (ConveyorBelt belt : repository.getAllBelts()) {
                BeltRuntime rt = runtimes.get(belt.id());
                if (rt != null && rt.state == BeltVisualState.ACTIVE && belt.enabled()) {
                    activeMap.put(belt.id(), belt);
                }
            }
            renderer.tickAnimations(activeMap);
        }, 2L, 2L);

        // 2. 容器快照比對排程（預設每 10 ticks）
        long samplePeriod = Math.max(2L, config.sampleIntervalTicks());
        this.sampleTask = Bukkit.getScheduler().runTaskTimer(plugin, this::tickSnapshots, samplePeriod, samplePeriod);

        // 3. 20-tick 休眠巡檢、CargoNet 驗證與全服預算分配
        this.maintenanceTask = Bukkit.getScheduler().runTaskTimer(plugin, this::tickMaintenance, 10L, 20L);
    }

    private void stopTasks() {
        if (animationTask != null) {
            animationTask.cancel();
            animationTask = null;
        }
        if (sampleTask != null) {
            sampleTask.cancel();
            sampleTask = null;
        }
        if (maintenanceTask != null) {
            maintenanceTask.cancel();
            maintenanceTask = null;
        }
    }

    // =========================================================================
    // 個人觀看偏好（/conveyor toggle ＋ PlayerPreferencesManager）
    // =========================================================================

    public boolean isVisibleFor(@Nullable Player player) {
        if (player == null) {
            return true;
        }
        Byte val = player.getPersistentDataContainer().get(viewerVisiblePdcKey, PersistentDataType.BYTE);
        return val == null || val != 0;
    }

    public boolean toggleVisibleFor(Player player) {
        boolean next = !isVisibleFor(player);
        setVisibleFor(player, next);
        return next;
    }

    public void setVisibleFor(Player player, boolean visible) {
        if (player == null) {
            return;
        }
        player.getPersistentDataContainer().set(viewerVisiblePdcKey, PersistentDataType.BYTE, (byte) (visible ? 1 : 0));
        renderer.setViewerHidden(player, !visible);
        PlayerPreferencesManager.notifyIfReady(plugin, player);
    }

    // =========================================================================
    // 狀態查詢、管理權限與單條操作
    // =========================================================================

    public BeltVisualState getState(String beltId) {
        BeltRuntime rt = runtimes.get(beltId);
        return rt != null ? rt.state : BeltVisualState.SLEEPING;
    }

    public int getRecentMinuteFlow(String beltId) {
        BeltRuntime rt = runtimes.get(beltId);
        return rt != null ? rt.getLastMinuteCount(System.currentTimeMillis()) : 0;
    }

    public double getBeltLength(ConveyorBelt belt) {
        BeltRuntime rt = runtimes.get(belt.id());
        if (rt != null) {
            return ConveyorPathMath.totalLength(rt.segments);
        }
        return ConveyorPathMath.totalLength(ConveyorPathMath.buildSegmentsUnchecked(belt.allWaypoints()));
    }

    /**
     * 列出指定玩家可管理的輸送帶（預設排序：物流斷線置頂，其餘依建立時間）。
     */
    public List<ConveyorBelt> listPlayerBeltsSorted(Player player) {
        List<ConveyorBelt> list = new ArrayList<>(repository.findByOwner(player.getUniqueId()));
        list.sort(Comparator
                .comparing((ConveyorBelt b) -> getState(b.id()) != BeltVisualState.CARGO_DISCONNECTED)
                .thenComparingLong(ConveyorBelt::createdAt));
        return list;
    }

    public int countDisconnectedFor(UUID ownerUuid) {
        int count = 0;
        for (ConveyorBelt b : repository.findByOwner(ownerUuid)) {
            if (getState(b.id()) == BeltVisualState.CARGO_DISCONNECTED) {
                count++;
            }
        }
        return count;
    }

    /** 權限檢查：擁有者、同領地具 BUILD + CONTAINER 權限成員、或管理員。 */
    public boolean canManageBelt(Player player, ConveyorBelt belt) {
        if (player == null || belt == null) {
            return false;
        }
        if (player.isOp() || player.hasPermission(ADMIN_PERMISSION)) {
            return true;
        }
        if (belt.ownerUuid().equals(player.getUniqueId())) {
            return true;
        }
        World world = Bukkit.getWorld(belt.worldName());
        if (world == null) {
            return false;
        }
        Location inputLoc = new Location(world, belt.inputNode().x(), belt.inputNode().y(), belt.inputNode().z());
        ClaimManager cm = plugin.getClaimManager();
        if (cm == null || !cm.settings().isEnabled()) {
            return false;
        }
        Claim claim = cm.getClaimAt(inputLoc);
        if (claim == null) {
            return false;
        }
        return cm.flagResolver().isAllowed(player, claim, LandFlag.BUILD)
                && cm.flagResolver().isAllowed(player, claim, LandFlag.CONTAINER);
    }

    public boolean hasNodeLandPermission(Player player, Location loc) {
        if (player == null || loc == null) {
            return false;
        }
        if (player.isOp() || player.hasPermission(ADMIN_PERMISSION)) {
            return true;
        }
        ClaimManager cm = plugin.getClaimManager();
        if (cm == null || !cm.settings().isEnabled()) {
            return true;
        }
        Claim claim = cm.getClaimAt(loc);
        if (claim == null) {
            return true;
        }
        return cm.flagResolver().isAllowed(player, claim, LandFlag.BUILD)
                && cm.flagResolver().isAllowed(player, claim, LandFlag.CONTAINER);
    }

    public OpResult<ConveyorBelt> cycleDetectMode(Player player, String beltId) {
        Optional<ConveyorBelt> opt = repository.getById(beltId);
        if (opt.isEmpty()) return OpResult.fail("找不到該條視覺輸送帶。");
        ConveyorBelt belt = opt.get();
        if (!canManageBelt(player, belt)) return OpResult.fail("你沒有權限修改此視覺輸送帶。");
        ConveyorBelt updated = belt.withDetectMode(belt.detectMode().next());
        OpResult<ConveyorBelt> res = repository.updateBelt(updated);
        if (res.success()) {
            BeltRuntime rt = runtimes.get(beltId);
            if (rt != null) rt.resetSnapshots();
        }
        return res;
    }

    public OpResult<ConveyorBelt> cycleTheme(Player player, String beltId) {
        Optional<ConveyorBelt> opt = repository.getById(beltId);
        if (opt.isEmpty()) return OpResult.fail("找不到該條視覺輸送帶。");
        ConveyorBelt belt = opt.get();
        if (!canManageBelt(player, belt)) return OpResult.fail("你沒有權限修改此視覺輸送帶。");
        ConveyorBelt updated = belt.withTheme(belt.theme().next());
        OpResult<ConveyorBelt> res = repository.updateBelt(updated);
        if (res.success()) {
            forceRefreshBeltVisual(updated);
        }
        return res;
    }

    public OpResult<ConveyorBelt> cycleSpeed(Player player, String beltId) {
        Optional<ConveyorBelt> opt = repository.getById(beltId);
        if (opt.isEmpty()) return OpResult.fail("找不到該條視覺輸送帶。");
        ConveyorBelt belt = opt.get();
        if (!canManageBelt(player, belt)) return OpResult.fail("你沒有權限修改此視覺輸送帶。");
        BeltSpeed next = BeltSpeed.nearest(belt.speedBlocksPerSec()).next();
        return repository.updateBelt(belt.withSpeed(next.blocksPerSec()));
    }

    public OpResult<ConveyorBelt> toggleBeltEnabled(Player player, String beltId) {
        Optional<ConveyorBelt> opt = repository.getById(beltId);
        if (opt.isEmpty()) return OpResult.fail("找不到該條視覺輸送帶。");
        ConveyorBelt belt = opt.get();
        if (!canManageBelt(player, belt)) return OpResult.fail("你沒有權限修改此視覺輸送帶。");
        ConveyorBelt updated = belt.withEnabled(!belt.enabled());
        OpResult<ConveyorBelt> res = repository.updateBelt(updated);
        if (res.success()) {
            if (!updated.enabled()) {
                renderer.despawnBelt(beltId);
                BeltRuntime rt = runtimes.get(beltId);
                if (rt != null) {
                    rt.state = BeltVisualState.PAUSED;
                    rt.resetSnapshots();
                }
            } else {
                forceRefreshBeltVisual(updated);
            }
        }
        return res;
    }

    public OpResult<ConveyorBelt> deleteBelt(Player player, String beltId) {
        Optional<ConveyorBelt> opt = repository.getById(beltId);
        if (opt.isEmpty()) return OpResult.fail("找不到該條視覺輸送帶。");
        ConveyorBelt belt = opt.get();
        if (!canManageBelt(player, belt)) return OpResult.fail("你沒有權限刪除此視覺輸送帶。");
        repository.deleteBelt(beltId);
        renderer.despawnBelt(beltId);
        runtimes.remove(beltId);
        return OpResult.ok(belt, "已移除視覺輸送帶（不影響原本的 Slimefun 物流節點與容器）。");
    }

    public int cleanupDisconnectedForPlayer(Player player) {
        UUID ownerUuid = player.getUniqueId();
        List<ConveyorBelt> removed = repository.deleteMatching(b ->
                b.ownerUuid().equals(ownerUuid) && getState(b.id()) == BeltVisualState.CARGO_DISCONNECTED);
        for (ConveyorBelt b : removed) {
            renderer.despawnBelt(b.id());
            runtimes.remove(b.id());
        }
        return removed.size();
    }

    public int adminCleanupAndResync() {
        int removed = renderer.cleanupAllWorlds();
        for (BeltRuntime rt : runtimes.values()) {
            rt.resetSnapshots();
        }
        if (config.enabled()) {
            tickMaintenance();
        }
        return removed;
    }

    private void forceRefreshBeltVisual(ConveyorBelt belt) {
        BeltRuntime rt = runtimes.computeIfAbsent(belt.id(), ignored -> new BeltRuntime(belt));
        rt.rebuildGeometry(belt);
        if (rt.state == BeltVisualState.ACTIVE || rt.state == BeltVisualState.BUDGET_DEGRADED) {
            boolean slats = config.renderMovingSlats() && !(config.bedrockFriendlyMode() && rt.bedrockOnlyViewers);
            renderer.syncBelt(belt, rt.segments, rt.budgetTier, config.renderRails(), slats);
        }
    }

    // =========================================================================
    // 鋪設狀態機（Java ＋ 基岩版共用核心 API）
    // =========================================================================

    @Nullable
    public PlacementSession getPlacementSession(UUID playerUuid) {
        PlacementSession s = placementSessions.get(playerUuid);
        if (s != null && s.isExpired(System.currentTimeMillis())) {
            placementSessions.remove(playerUuid);
            return null;
        }
        return s;
    }

    public void cancelPlacementSession(Player player, boolean notify) {
        PlacementSession removed = placementSessions.remove(player.getUniqueId());
        if (removed != null && notify) {
            player.sendMessage(BaseMenu.colorizeItemText("&e[視覺輸送帶] 已取消目前的鋪設進度。"));
        }
    }

    public OpResult<PlacementSession> beginSessionAtInput(Player player, Block inputBlock) {
        if (!config.enabled()) {
            return OpResult.fail("視覺輸送帶系統目前未啟用。");
        }
        if (!player.hasPermission(USE_PERMISSION)) {
            return OpResult.fail("你沒有權限使用視覺輸送帶。");
        }
        String sfId = BlockStorage.checkID(inputBlock);
        if (!NODE_INPUT_ID.equals(sfId)) {
            return OpResult.fail("起點必須為 Slimefun「物流輸入節點（CARGO_NODE_INPUT）」。");
        }
        Location loc = inputBlock.getLocation();
        if (!hasNodeLandPermission(player, loc)) {
            return OpResult.fail("你沒有此領地的建置與容器權限，無法於此建立視覺輸送帶。");
        }
        List<CargoNet> nets = getCargoNetworks(loc);
        if (nets.isEmpty()) {
            return OpResult.fail("此物流輸入節點尚未接入任何運作中的 Slimefun 貨運網路（請確認已放置 CARGO_MANAGER 且距離在範圍內）。");
        }
        int freq = readNodeFrequency(loc);
        PlacementSession session = new PlacementSession(
                inputBlock.getWorld().getName(),
                new BlockPos(inputBlock.getX(), inputBlock.getY(), inputBlock.getZ()),
                freq
        );
        placementSessions.put(player.getUniqueId(), session);
        player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 0.7f, 1.3f);
        return OpResult.ok(session,
                "已設定起點 (" + session.inputNode().formatShort() + "，頻道 #" + freq + " "
                        + ConveyorModels.channelColorLabel(freq) + ")。請依序點擊中繼連接節點（可選）或同頻道輸出節點。");
    }

    public OpResult<PlacementSession> addRelayNode(Player player, Block relayBlock) {
        PlacementSession session = getPlacementSession(player.getUniqueId());
        if (session == null) {
            return OpResult.fail("請先選擇一個物流輸入節點作為起點。");
        }
        String sfId = BlockStorage.checkID(relayBlock);
        if (!NODE_CONNECTOR_ID.equals(sfId)) {
            return OpResult.fail("中繼轉角必須為 Slimefun「物流連接節點（CARGO_NODE）」。");
        }
        if (!session.worldName().equals(relayBlock.getWorld().getName())) {
            return OpResult.fail("視覺輸送帶不可跨世界鋪設。");
        }
        if (!hasNodeLandPermission(player, relayBlock.getLocation())) {
            return OpResult.fail("你沒有此中繼節點所在領地的建置與容器權限。");
        }
        boolean bypass = player.isOp() || player.hasPermission(BYPASS_PERMISSION);
        if (!bypass && session.relayNodes().size() >= config.maxRelayNodes()) {
            return OpResult.fail("中繼轉角數量已達上限（" + config.maxRelayNodes() + " 個）。");
        }
        BlockPos nextPos = new BlockPos(relayBlock.getX(), relayBlock.getY(), relayBlock.getZ());
        if (nextPos.equals(session.inputNode()) || session.relayNodes().contains(nextPos)) {
            return OpResult.fail("此中繼節點已在目前路徑中，請選擇其他連接節點。");
        }

        // 驗證與起點屬同一張 CargoNet
        World world = relayBlock.getWorld();
        List<BlockPos> candidatePoints = new ArrayList<>(session.allCurrentPoints());
        candidatePoints.add(nextPos);
        if (findSharedCargoNet(world, candidatePoints) == null) {
            return OpResult.fail("此中繼節點與起點不在同一張 Slimefun 貨運網路中。");
        }

        // 驗證 Create 幾何約束
        double maxSeg = bypass ? Double.MAX_VALUE : config.maxSegmentLengthBlocks();
        double maxTotal = bypass ? Double.MAX_VALUE : config.maxTotalLengthBlocks();
        ValidationResult segCheck = ConveyorPathMath.validateSegment(session.lastPoint(), nextPos, maxSeg);
        if (!segCheck.valid()) {
            return OpResult.fail(segCheck.errorMessage());
        }
        ValidationResult pathCheck = ConveyorPathMath.validatePath(candidatePoints, maxSeg, maxTotal, bypass ? -1 : config.maxRelayNodes());
        if (!pathCheck.valid()) {
            return OpResult.fail(pathCheck.errorMessage());
        }

        session.relayNodes.add(nextPos);
        session.touch();
        player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_HAT, 0.7f, 1.4f);
        return OpResult.ok(session,
                String.format(java.util.Locale.ROOT,
                        "已新增第 %d 個中繼轉角 (%s)，目前累計長度 %.1f 格。",
                        session.relayNodes.size(), nextPos.formatShort(), pathCheck.totalLength()));
    }

    public OpResult<String> undoLastRelay(Player player) {
        PlacementSession session = getPlacementSession(player.getUniqueId());
        if (session == null) {
            return OpResult.fail("目前沒有進行中的輸送帶鋪設。");
        }
        if (session.relayNodes.isEmpty()) {
            placementSessions.remove(player.getUniqueId());
            return OpResult.ok("已取消起點設定並結束鋪設。", "已取消起點設定並結束鋪設。");
        }
        BlockPos removed = session.relayNodes.remove(session.relayNodes.size() - 1);
        session.touch();
        player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 0.9f);
        return OpResult.ok("已撤銷中繼點 (" + removed.formatShort() + ")，剩餘 " + session.relayNodes.size() + " 個中繼點。",
                "已撤銷中繼點 (" + removed.formatShort() + ")，剩餘 " + session.relayNodes.size() + " 個中繼點。");
    }

    public OpResult<ConveyorBelt> finishSessionAtOutput(Player player, Block outputBlock) {
        PlacementSession session = getPlacementSession(player.getUniqueId());
        if (session == null) {
            return OpResult.fail("請先選擇一個物流輸入節點作為起點。");
        }
        String sfId = BlockStorage.checkID(outputBlock);
        if (!NODE_OUTPUT_ID.equals(sfId) && !NODE_OUTPUT_ADV_ID.equals(sfId)) {
            return OpResult.fail("終點必須為 Slimefun「物流輸出節點」或「進階物流輸出節點」。");
        }
        if (!session.worldName().equals(outputBlock.getWorld().getName())) {
            return OpResult.fail("視覺輸送帶不可跨世界鋪設。");
        }
        if (!hasNodeLandPermission(player, outputBlock.getLocation())) {
            return OpResult.fail("你沒有此輸出節點所在領地的建置與容器權限。");
        }

        World world = outputBlock.getWorld();
        BlockPos outputPos = new BlockPos(outputBlock.getX(), outputBlock.getY(), outputBlock.getZ());
        List<BlockPos> allPoints = new ArrayList<>(session.allCurrentPoints());
        allPoints.add(outputPos);

        // 1. 檢查同網
        if (findSharedCargoNet(world, allPoints) == null) {
            return OpResult.fail("起點、中繼節點與終點必須屬於同一張運作中的 Slimefun 貨運網路（CargoNet）。");
        }

        // 2. 檢查同頻道
        Location inputLoc = new Location(world, session.inputNode().x(), session.inputNode().y(), session.inputNode().z());
        int inputFreq = readNodeFrequency(inputLoc);
        int outputFreq = readNodeFrequency(outputBlock.getLocation());
        if (inputFreq != outputFreq) {
            return OpResult.fail("頻道不一致：起點為頻道 #" + inputFreq + "（" + ConveyorModels.channelColorLabel(inputFreq)
                    + "），終點為頻道 #" + outputFreq + "（" + ConveyorModels.channelColorLabel(outputFreq) + "），請先調整為同頻道。");
        }

        // 3. 檢查 Create 幾何約束
        boolean bypass = player.isOp() || player.hasPermission(BYPASS_PERMISSION);
        double maxSeg = bypass ? Double.MAX_VALUE : config.maxSegmentLengthBlocks();
        double maxTotal = bypass ? Double.MAX_VALUE : config.maxTotalLengthBlocks();
        ValidationResult pathRes = ConveyorPathMath.validatePath(allPoints, maxSeg, maxTotal, bypass ? -1 : config.maxRelayNodes());
        if (!pathRes.valid()) {
            return OpResult.fail(pathRes.errorMessage());
        }

        // 4. 寫入資料庫
        OpResult<ConveyorBelt> created = repository.createBelt(
                player.getUniqueId(),
                world.getName(),
                session.inputNode(),
                outputPos,
                session.relayNodes(),
                inputFreq,
                config.maxPerPlayer(),
                bypass
        );
        if (!created.success() || created.value() == null) {
            return created;
        }

        placementSessions.remove(player.getUniqueId());
        ConveyorBelt belt = created.value();
        BeltRuntime rt = new BeltRuntime(belt);
        rt.state = BeltVisualState.ACTIVE;
        runtimes.put(belt.id(), rt);
        // 立刻執行一次維護同步，讓新鋪好的輸送帶當場現身
        tickMaintenance();
        player.playSound(player.getLocation(), Sound.BLOCK_ANVIL_USE, 0.5f, 1.5f);
        return OpResult.ok(belt, String.format(java.util.Locale.ROOT,
                "已成功建立視覺輸送帶！（頻道 #%d %s，全長 %.1f 格，%d 個中繼轉角）",
                inputFreq, ConveyorModels.channelColorLabel(inputFreq), pathRes.totalLength(), belt.relayNodes().size()));
    }

    // =========================================================================
    // Slimefun CargoNet 驗證與只讀快照核心
    // =========================================================================

    private static List<CargoNet> getCargoNetworks(Location loc) {
        try {
            return Slimefun.getNetworkManager().getNetworksFromLocation(loc, CargoNet.class);
        } catch (Throwable ignored) {
            return List.of();
        }
    }

    @Nullable
    private static CargoNet findSharedCargoNet(World world, List<BlockPos> points) {
        if (world == null || points == null || points.isEmpty()) {
            return null;
        }
        Location firstLoc = new Location(world, points.get(0).x(), points.get(0).y(), points.get(0).z());
        List<CargoNet> candidates = getCargoNetworks(firstLoc);
        if (candidates.isEmpty()) {
            return null;
        }
        for (CargoNet net : candidates) {
            boolean allConnected = true;
            for (int i = 1; i < points.size(); i++) {
                BlockPos p = points.get(i);
                Location loc = new Location(world, p.x(), p.y(), p.z());
                if (!net.connectsTo(loc)) {
                    allConnected = false;
                    break;
                }
            }
            if (allConnected) {
                return net;
            }
        }
        return null;
    }

    public static int readNodeFrequency(Location loc) {
        try {
            String raw = BlockStorage.getLocationInfo(loc, "frequency");
            if (raw == null || raw.isBlank()) {
                return 0;
            }
            int parsed = Integer.parseInt(raw.trim());
            return Math.max(0, Math.min(15, parsed));
        } catch (Throwable ignored) {
            return 0;
        }
    }

    public static boolean isAnyCargoNode(@Nullable Block block) {
        if (block == null) return false;
        String id = BlockStorage.checkID(block);
        return NODE_INPUT_ID.equals(id) || NODE_CONNECTOR_ID.equals(id)
                || NODE_OUTPUT_ID.equals(id) || NODE_OUTPUT_ADV_ID.equals(id);
    }

    private boolean validateBeltTopologyLive(World world, ConveyorBelt belt) {
        List<BlockPos> all = belt.allWaypoints();
        for (BlockPos p : all) {
            if (!world.isChunkLoaded(p.x() >> 4, p.z() >> 4)) {
                return false;
            }
        }
        Location inLoc = new Location(world, belt.inputNode().x(), belt.inputNode().y(), belt.inputNode().z());
        Location outLoc = new Location(world, belt.outputNode().x(), belt.outputNode().y(), belt.outputNode().z());

        if (!NODE_INPUT_ID.equals(BlockStorage.checkID(inLoc))) {
            return false;
        }
        String outId = BlockStorage.checkID(outLoc);
        if (!NODE_OUTPUT_ID.equals(outId) && !NODE_OUTPUT_ADV_ID.equals(outId)) {
            return false;
        }
        for (BlockPos relay : belt.relayNodes()) {
            Location rLoc = new Location(world, relay.x(), relay.y(), relay.z());
            if (!NODE_CONNECTOR_ID.equals(BlockStorage.checkID(rLoc))) {
                return false;
            }
        }
        if (findSharedCargoNet(world, all) == null) {
            return false;
        }
        int inFreq = readNodeFrequency(inLoc);
        int outFreq = readNodeFrequency(outLoc);
        return inFreq == outFreq && inFreq == belt.cargoFrequency();
    }

    @Nullable
    private static Block resolveAttachedContainerBlock(World world, BlockPos nodePos) {
        if (!world.isChunkLoaded(nodePos.x() >> 4, nodePos.z() >> 4)) {
            return null;
        }
        Block nodeBlock = world.getBlockAt(nodePos.x(), nodePos.y(), nodePos.z());
        if (nodeBlock.getType() == Material.PLAYER_WALL_HEAD && nodeBlock.getBlockData() instanceof Directional dir) {
            Block attached = nodeBlock.getRelative(dir.getFacing().getOppositeFace());
            if (world.isChunkLoaded(attached.getX() >> 4, attached.getZ() >> 4)) {
                return attached;
            }
            return null;
        }
        // 防呆：若節點頭顱置於容器上方
        Block below = nodeBlock.getRelative(BlockFace.DOWN);
        if (world.isChunkLoaded(below.getX() >> 4, below.getZ() >> 4)) {
            if (BlockStorage.hasInventory(below) || below.getState() instanceof Container) {
                return below;
            }
        }
        return null;
    }

    /** 歸一化容器座標鍵（確保原版 DoubleChest 左右兩半映射到同一鍵，供單端互動排除使用）。 */
    @Nullable
    private static String normalizeContainerKey(@Nullable Block attachedBlock) {
        if (attachedBlock == null) {
            return null;
        }
        if (!BlockStorage.hasInventory(attachedBlock) && attachedBlock.getState() instanceof Container c) {
            InventoryHolder holder = c.getInventory().getHolder();
            if (holder instanceof DoubleChest dc && dc.getLeftSide() instanceof Container left) {
                Location l = left.getLocation();
                return l.getWorld().getName() + ":" + l.getBlockX() + "," + l.getBlockY() + "," + l.getBlockZ();
            }
        }
        return attachedBlock.getWorld().getName() + ":"
                + attachedBlock.getX() + "," + attachedBlock.getY() + "," + attachedBlock.getZ();
    }

    @Nullable
    private static String normalizeInventoryKey(@Nullable Inventory inv) {
        if (inv == null) return null;
        Location loc = inv.getLocation();
        if (loc == null || loc.getWorld() == null) return null;
        InventoryHolder holder = inv.getHolder();
        if (holder instanceof DoubleChest dc && dc.getLeftSide() instanceof Container left) {
            Location l = left.getLocation();
            return l.getWorld().getName() + ":" + l.getBlockX() + "," + l.getBlockY() + "," + l.getBlockZ();
        }
        return loc.getWorld().getName() + ":" + loc.getBlockX() + "," + loc.getBlockY() + "," + loc.getBlockZ();
    }

    /**
     * 100% 只讀容器／BlockMenu 快照掃描：
     * - Slimefun 機器 BlockMenu 優先只讀 WITHDRAW（起點）／INSERT（終點）槽位，無定義時 fallback 掃非空槽。
     * - 原版 Container（含 DoubleChest）讀取整份 Inventory。
     * - 全程僅呼叫 getItem / getItemInSlot，絕不修改任何物品。
     */
    private static Map<ConveyorItemFingerprint, Integer> snapshotReadOnly(
            @Nullable Block attachedBlock,
            boolean isSource,
            Map<ConveyorItemFingerprint, ItemStack> displayCache
    ) {
        if (attachedBlock == null) {
            return Map.of();
        }
        Map<ConveyorItemFingerprint, Integer> counts = new HashMap<>();

        if (BlockStorage.hasInventory(attachedBlock)) {
            BlockMenu menu = BlockStorage.getInventory(attachedBlock);
            if (menu == null) {
                return Map.of();
            }
            int[] slots = null;
            try {
                if (menu.getPreset() != null) {
                    slots = menu.getPreset().getSlotsAccessedByItemTransport(
                            menu,
                            isSource ? ItemTransportFlow.WITHDRAW : ItemTransportFlow.INSERT,
                            null
                    );
                }
            } catch (Throwable ignored) {
                slots = null;
            }
            ItemStack[] contents = menu.getContents();
            int size = contents != null ? contents.length : 0;
            if (slots != null && slots.length > 0) {
                for (int slot : slots) {
                    if (slot >= 0 && slot < size) {
                        accumulateItem(menu.getItemInSlot(slot), counts, displayCache);
                    }
                }
            } else {
                for (int slot = 0; slot < size; slot++) {
                    accumulateItem(contents[slot], counts, displayCache);
                }
            }
            return counts;
        }

        if (attachedBlock.getState() instanceof Container container) {
            Inventory inv = container.getInventory();
            ItemStack[] contents = inv.getContents();
            for (ItemStack stack : contents) {
                accumulateItem(stack, counts, displayCache);
            }
        }
        return counts;
    }

    private static void accumulateItem(
            @Nullable ItemStack stack,
            Map<ConveyorItemFingerprint, Integer> counts,
            Map<ConveyorItemFingerprint, ItemStack> displayCache
    ) {
        if (stack == null || stack.getType().isAir() || stack.getAmount() <= 0) {
            return;
        }
        ConveyorItemFingerprint fp = fingerprintOf(stack);
        counts.merge(fp, stack.getAmount(), Integer::sum);
        displayCache.computeIfAbsent(fp, ignored -> {
            ItemStack copy = stack.clone();
            copy.setAmount(1);
            return copy;
        });
    }

    public static ConveyorItemFingerprint fingerprintOf(ItemStack stack) {
        String matName = stack.getType().name();
        SlimefunItem sfItem = SlimefunItem.getByItem(stack);
        String sfId = sfItem != null ? sfItem.getId() : "";
        int nameHash = 0;
        int cmd = 0;
        String potionType = "";
        boolean hasEnchants = !stack.getEnchantments().isEmpty();

        if (stack.hasItemMeta()) {
            ItemMeta meta = stack.getItemMeta();
            if (meta != null) {
                if (meta.hasDisplayName() && meta.displayName() != null) {
                    nameHash = PLAIN.serialize(meta.displayName()).hashCode();
                }
                if (meta.hasCustomModelData()) {
                    cmd = meta.getCustomModelData();
                }
                if (meta instanceof PotionMeta pm) {
                    PotionType pt = pm.getBasePotionType();
                    if (pt != null) {
                        potionType = pt.name();
                    }
                }
                if (!hasEnchants && meta instanceof EnchantmentStorageMeta esm) {
                    hasEnchants = !esm.getStoredEnchants().isEmpty();
                }
            }
        }
        return new ConveyorItemFingerprint(matName, sfId, nameHash, cmd, potionType, hasEnchants);
    }

    // =========================================================================
    // 週期巡檢（休眠、斷網偵測、全服預算）與快照採樣
    // =========================================================================

    private void tickMaintenance() {
        if (!config.enabled()) {
            return;
        }
        long nowMs = System.currentTimeMillis();
        placementSessions.entrySet().removeIf(e -> e.getValue().isExpired(nowMs));

        List<ConveyorBelt> allBelts = repository.getAllBelts();
        if (allBelts.isEmpty()) {
            return;
        }

        double activeRadiusSq = config.visualActiveRadiusSquared();
        List<BeltCandidate> candidates = new ArrayList<>();
        Map<String, ConveyorBelt> beltsById = new HashMap<>(allBelts.size());
        Map<String, Boolean> bedrockOnlyMap = new HashMap<>();

        for (ConveyorBelt belt : allBelts) {
            beltsById.put(belt.id(), belt);
            BeltRuntime rt = runtimes.computeIfAbsent(belt.id(), ignored -> new BeltRuntime(belt));

            if (!belt.enabled()) {
                rt.state = BeltVisualState.PAUSED;
                rt.resetSnapshots();
                renderer.despawnBelt(belt.id());
                continue;
            }

            World world = Bukkit.getWorld(belt.worldName());
            if (world == null) {
                rt.state = BeltVisualState.SLEEPING;
                rt.resetSnapshots();
                renderer.despawnBelt(belt.id());
                continue;
            }

            // 1. 檢查 48 格內是否有在線玩家（排除個人關閉輸送帶視覺者仍讓鄰近可見玩家觸發）
            double nearestDistSq = Double.MAX_VALUE;
            boolean anyJavaViewer = false;
            boolean anyViewer = false;
            for (Player p : world.getPlayers()) {
                Location pl = p.getLocation();
                double dSq = ConveyorPathMath.distanceSquaredToBox(pl.getX(), pl.getY(), pl.getZ(), rt.boundingBox);
                if (dSq <= activeRadiusSq) {
                    if (dSq < nearestDistSq) {
                        nearestDistSq = dSq;
                    }
                    if (isVisibleFor(p)) {
                        anyViewer = true;
                        boolean isBedrock = plugin.getBedrockFormManager() != null
                                && plugin.getBedrockFormManager().isBedrockPlayer(p);
                        if (!isBedrock) {
                            anyJavaViewer = true;
                        }
                    }
                }
            }

            if (nearestDistSq > activeRadiusSq || !anyViewer) {
                rt.state = BeltVisualState.SLEEPING;
                rt.resetSnapshots();
                renderer.despawnBelt(belt.id());
                continue;
            }

            // 2. 檢查區塊載入狀態與 Slimefun CargoNet 拓撲＋頻道
            boolean chunksLoaded = true;
            for (BlockPos wp : belt.allWaypoints()) {
                if (!world.isChunkLoaded(wp.x() >> 4, wp.z() >> 4)) {
                    chunksLoaded = false;
                    break;
                }
            }
            if (!chunksLoaded) {
                rt.state = BeltVisualState.SLEEPING;
                rt.resetSnapshots();
                renderer.despawnBelt(belt.id());
                continue;
            }

            if (!validateBeltTopologyLive(world, belt)) {
                rt.state = BeltVisualState.CARGO_DISCONNECTED;
                rt.resetSnapshots();
                renderer.despawnBelt(belt.id());
                continue;
            }

            // 3. 納入全服預算候選
            boolean bedrockOnly = !anyJavaViewer;
            bedrockOnlyMap.put(belt.id(), bedrockOnly);
            boolean desiredSlats = config.renderMovingSlats() && !(config.bedrockFriendlyMode() && bedrockOnly);
            int estFull = ConveyorBudgetPolicy.estimateFullEntities(
                    rt.segments, belt.allWaypoints().size(),
                    config.renderRails(), desiredSlats,
                    Math.max(2, renderer.getActiveItemCount(belt.id()))
            );
            int estDegraded = ConveyorBudgetPolicy.estimateDegradedEntities(rt.segments);
            candidates.add(new BeltCandidate(belt.id(), rt.lastTransferTick, nearestDistSq, estFull, estDegraded));
        }

        // 4. 依 GCP 友善預算評估 FULL vs DEGRADED_BASE_ONLY
        BudgetDecision decision = ConveyorBudgetPolicy.evaluate(
                candidates,
                tickCounter,
                config.activeFlowPriorityTicks(),
                config.maxActiveBelts(),
                config.maxTotalDisplayEntities()
        );

        for (Map.Entry<String, BudgetTier> entry : decision.tiers().entrySet()) {
            String beltId = entry.getKey();
            BudgetTier tier = entry.getValue();
            ConveyorBelt belt = beltsById.get(beltId);
            BeltRuntime rt = runtimes.get(beltId);
            if (belt == null || rt == null) continue;

            boolean bedrockOnly = Boolean.TRUE.equals(bedrockOnlyMap.get(beltId));
            rt.bedrockOnlyViewers = bedrockOnly;
            rt.budgetTier = tier;
            BeltVisualState prevState = rt.state;
            rt.state = (tier == BudgetTier.FULL) ? BeltVisualState.ACTIVE : BeltVisualState.BUDGET_DEGRADED;

            if (prevState != BeltVisualState.ACTIVE && rt.state == BeltVisualState.ACTIVE) {
                rt.resetSnapshots();
            } else if (rt.state == BeltVisualState.BUDGET_DEGRADED) {
                rt.resetSnapshots();
            }

            boolean desiredSlats = config.renderMovingSlats() && !(config.bedrockFriendlyMode() && bedrockOnly);
            renderer.syncBelt(belt, rt.segments, tier, config.renderRails(), desiredSlats);
        }
    }

    private void tickSnapshots() {
        if (!config.enabled() || runtimes.isEmpty()) {
            return;
        }
        long nowMs = System.currentTimeMillis();
        for (ConveyorBelt belt : repository.getAllBelts()) {
            BeltRuntime rt = runtimes.get(belt.id());
            if (rt == null || rt.state != BeltVisualState.ACTIVE || rt.budgetTier != BudgetTier.FULL || !belt.enabled()) {
                continue;
            }
            World world = Bukkit.getWorld(belt.worldName());
            if (world == null) {
                continue;
            }
            Block srcBlock = resolveAttachedContainerBlock(world, belt.inputNode());
            Block dstBlock = resolveAttachedContainerBlock(world, belt.outputNode());
            if (srcBlock == null && belt.detectMode() != DetectMode.SINGLE_TARGET) {
                continue;
            }
            if (dstBlock == null && belt.detectMode() != DetectMode.SINGLE_SOURCE) {
                continue;
            }

            Map<ConveyorItemFingerprint, Integer> currSrc = (srcBlock != null)
                    ? snapshotReadOnly(srcBlock, true, rt.displayCache)
                    : Map.of();
            Map<ConveyorItemFingerprint, Integer> currDst = (dstBlock != null)
                    ? snapshotReadOnly(dstBlock, false, rt.displayCache)
                    : Map.of();

            if (rt.prevSrcCounts == null || rt.prevDstCounts == null) {
                // 剛喚醒首輪僅建立基準快照，不觸發誤報動畫
                rt.prevSrcCounts = currSrc;
                rt.prevDstCounts = currDst;
                continue;
            }

            String srcKey = normalizeContainerKey(srcBlock);
            String dstKey = normalizeContainerKey(dstBlock);
            boolean srcRecentInteract = isContainerRecentlyInteracted(srcKey);
            boolean dstRecentInteract = isContainerRecentlyInteracted(dstKey);

            DiffOutcome outcome = ConveyorDiffEngine.computeDiff(
                    belt.detectMode(),
                    rt.prevSrcCounts, currSrc,
                    rt.prevDstCounts, currDst,
                    srcRecentInteract, dstRecentInteract,
                    renderer.getActiveItemCount(belt.id()),
                    config.maxItemsPerBelt(),
                    tickCounter,
                    rt.lastSpawnTick,
                    config.minSpawnIntervalTicks()
            );

            rt.prevSrcCounts = currSrc;
            rt.prevDstCounts = currDst;

            if (outcome.hasAnyTransfer()) {
                rt.lastTransferTick = tickCounter;
                rt.recordFlow(nowMs, outcome.totalTransferredItems());
                int spawnedIdx = 0;
                for (DetectedTransfer transfer : outcome.transfers()) {
                    ItemStack visualStack = rt.displayCache.get(transfer.fingerprint());
                    if (visualStack == null) {
                        continue;
                    }
                    for (int k = 0; k < transfer.iconsToSpawn(); k++) {
                        renderer.spawnVisualItem(belt.id(), visualStack, spawnedIdx * 0.45);
                        spawnedIdx++;
                    }
                }
                if (spawnedIdx > 0) {
                    rt.lastSpawnTick = tickCounter;
                }
            }
        }
    }

    private boolean isContainerRecentlyInteracted(@Nullable String containerKey) {
        if (containerKey == null) return false;
        Long last = containerInteractTicks.get(containerKey);
        return last != null && (tickCounter - last) <= ConveyorDiffEngine.PLAYER_INTERACT_SUPPRESS_TICKS;
    }

    // =========================================================================
    // 事件監聽器（工具互動、單端防誤觸、生命週期清理）
    // =========================================================================

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = false)
    public void onPlayerInteract(PlayerInteractEvent event) {
        if (!config.enabled() || event.getHand() != EquipmentSlot.HAND) {
            return;
        }
        Player player = event.getPlayer();
        ItemStack held = player.getInventory().getItemInMainHand();
        if (!ConveyorSlimefunRegistry.isConveyorBeltTool(held)) {
            // 空手或手持任何其他物品一律放行（絕不干擾 Slimefun 原版節點 GUI）
            return;
        }
        if (!player.hasPermission(USE_PERMISSION)) {
            return;
        }

        Action action = event.getAction();
        Block clicked = event.getClickedBlock();
        boolean isBedrock = plugin.getBedrockFormManager() != null
                && plugin.getBedrockFormManager().isBedrockPlayer(player);

        // 1. 點擊空氣：處理取消／叫回基岩鋪設表單
        if (action == Action.RIGHT_CLICK_AIR || action == Action.LEFT_CLICK_AIR) {
            PlacementSession active = getPlacementSession(player.getUniqueId());
            if (active == null) {
                return;
            }
            if (isBedrock && plugin.getBedrockFormManager().openConveyorSessionControlForm(player)) {
                event.setCancelled(true);
                return;
            }
            if (action == Action.RIGHT_CLICK_AIR && player.isSneaking()) {
                event.setCancelled(true);
                cancelPlacementSession(player, true);
            } else if (action == Action.LEFT_CLICK_AIR && player.isSneaking()) {
                event.setCancelled(true);
                OpResult<String> undoRes = undoLastRelay(player);
                player.sendMessage(BaseMenu.colorizeItemText((undoRes.success() ? "&e" : "&c") + "[視覺輸送帶] " + undoRes.message()));
            }
            return;
        }

        // 2. Java 潛行左鍵方塊：鋪設中撤銷上一個中繼點
        if (!isBedrock && action == Action.LEFT_CLICK_BLOCK && player.isSneaking()) {
            if (getPlacementSession(player.getUniqueId()) != null) {
                event.setCancelled(true);
                OpResult<String> undoRes = undoLastRelay(player);
                player.sendMessage(BaseMenu.colorizeItemText((undoRes.success() ? "&e" : "&c") + "[視覺輸送帶] " + undoRes.message()));
            }
            return;
        }

        // 3. 點擊 Slimefun 物流節點（Java 右鍵；基岩左鍵／右鍵皆可觸發）
        boolean triggerClick = isBedrock
                ? (action == Action.RIGHT_CLICK_BLOCK || action == Action.LEFT_CLICK_BLOCK)
                : (action == Action.RIGHT_CLICK_BLOCK);
        if (!triggerClick || clicked == null || !isAnyCargoNode(clicked)) {
            return;
        }

        // 攔截事件防止打開原版節點介面或誤觸
        event.setCancelled(true);

        if (isBedrock) {
            handleBedrockNodeClick(player, clicked);
        } else {
            handleJavaNodeClick(player, clicked);
        }
    }

    private void handleBedrockNodeClick(Player player, Block clicked) {
        PlacementSession session = getPlacementSession(player.getUniqueId());
        String nodeId = BlockStorage.checkID(clicked);
        if (session != null && session.isContinuousMode()) {
            if (NODE_CONNECTOR_ID.equals(nodeId)) {
                OpResult<PlacementSession> res = addRelayNode(player, clicked);
                player.sendMessage(BaseMenu.colorizeItemText((res.success() ? "&a" : "&c") + "[視覺輸送帶] " + res.message()));
                return;
            }
            if (NODE_OUTPUT_ID.equals(nodeId) || NODE_OUTPUT_ADV_ID.equals(nodeId)) {
                OpResult<ConveyorBelt> res = finishSessionAtOutput(player, clicked);
                player.sendMessage(BaseMenu.colorizeItemText((res.success() ? "&a" : "&c") + "[視覺輸送帶] " + res.message()));
                return;
            }
        }
        if (plugin.getBedrockFormManager() != null) {
            plugin.getBedrockFormManager().openConveyorNodeInteractForm(player, clicked);
        }
    }

    private void handleJavaNodeClick(Player player, Block clicked) {
        PlacementSession session = getPlacementSession(player.getUniqueId());
        String nodeId = BlockStorage.checkID(clicked);

        if (session == null) {
            List<ConveyorBelt> endpointBelts = repository.findByEndpoint(
                    clicked.getWorld().getName(), clicked.getX(), clicked.getY(), clicked.getZ());

            // 既有端點互動分流：非潛行開管理 GUI；潛行右鍵既有 INPUT 直接拉新輸送帶
            if (!endpointBelts.isEmpty() && !(player.isSneaking() && NODE_INPUT_ID.equals(nodeId))) {
                List<ConveyorBelt> manageable = endpointBelts.stream()
                        .filter(b -> canManageBelt(player, b))
                        .toList();
                if (manageable.isEmpty()) {
                    player.sendMessage(BaseMenu.colorizeItemText("&c[視覺輸送帶] 此端點已有他人的視覺輸送帶，你沒有管理權限。"));
                    return;
                }
                if (manageable.size() == 1) {
                    new ConveyorMenu(plugin, player, this, manageable.get(0).id(),
                            NODE_INPUT_ID.equals(nodeId) ? clicked : null).open();
                } else {
                    new ConveyorMenu(plugin, player, this, manageable,
                            NODE_INPUT_ID.equals(nodeId) ? clicked : null).open();
                }
                return;
            }

            if (NODE_INPUT_ID.equals(nodeId)) {
                OpResult<PlacementSession> res = beginSessionAtInput(player, clicked);
                player.sendMessage(BaseMenu.colorizeItemText((res.success() ? "&a" : "&c") + "[視覺輸送帶] " + res.message()));
            } else {
                player.sendMessage(BaseMenu.colorizeItemText(
                        "&e[視覺輸送帶] 請先右鍵一個「物流輸入節點（CARGO_NODE_INPUT）」作為起點；或輸入 &b/conveyor &e管理既有輸送帶。"));
            }
            return;
        }

        // 鋪設進行中
        if (NODE_CONNECTOR_ID.equals(nodeId)) {
            OpResult<PlacementSession> res = addRelayNode(player, clicked);
            player.sendMessage(BaseMenu.colorizeItemText((res.success() ? "&a" : "&c") + "[視覺輸送帶] " + res.message()));
        } else if (NODE_OUTPUT_ID.equals(nodeId) || NODE_OUTPUT_ADV_ID.equals(nodeId)) {
            OpResult<ConveyorBelt> res = finishSessionAtOutput(player, clicked);
            player.sendMessage(BaseMenu.colorizeItemText((res.success() ? "&a" : "&c") + "[視覺輸送帶] " + res.message()));
        } else if (NODE_INPUT_ID.equals(nodeId)) {
            player.sendMessage(BaseMenu.colorizeItemText(
                    "&e[視覺輸送帶] 目前已設定起點 (" + session.inputNode().formatShort()
                            + ")，請點擊中繼連接節點或輸出節點，或潛行右鍵空氣取消。"));
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onInventoryClick(InventoryClickEvent event) {
        if (!config.enabled()) return;
        String key = normalizeInventoryKey(event.getView().getTopInventory());
        if (key != null) {
            containerInteractTicks.put(key, tickCounter);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onInventoryDrag(InventoryDragEvent event) {
        if (!config.enabled()) return;
        String key = normalizeInventoryKey(event.getView().getTopInventory());
        if (key != null) {
            containerInteractTicks.put(key, tickCounter);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onItemHeldChange(PlayerItemHeldEvent event) {
        Player player = event.getPlayer();
        if (!placementSessions.containsKey(player.getUniqueId())) {
            return;
        }
        ItemStack next = player.getInventory().getItem(event.getNewSlot());
        if (!ConveyorSlimefunRegistry.isConveyorBeltTool(next)) {
            // 延後比對不立即打斷，但刷新超時由 60s 控管；若玩家明確換手 60s 自動取消
            PlacementSession s = placementSessions.get(player.getUniqueId());
            if (s != null && s.isExpired(System.currentTimeMillis())) {
                placementSessions.remove(player.getUniqueId());
            }
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerJoin(PlayerJoinEvent event) {
        if (!config.enabled()) return;
        Player player = event.getPlayer();
        renderer.setViewerHidden(player, !isVisibleFor(player));
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerQuit(PlayerQuitEvent event) {
        UUID uuid = event.getPlayer().getUniqueId();
        placementSessions.remove(uuid);
        renderer.clearViewer(uuid);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onChunkUnload(ChunkUnloadEvent event) {
        renderer.cleanupChunk(event.getChunk());
    }
}
