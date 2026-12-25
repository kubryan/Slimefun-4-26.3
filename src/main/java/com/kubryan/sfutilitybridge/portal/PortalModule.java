package com.kubryan.sfutilitybridge.portal;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.database.DatabaseManager;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import com.kubryan.sfutilitybridge.land.Claim;
import com.kubryan.sfutilitybridge.land.ClaimManager;
import com.kubryan.sfutilitybridge.land.LandFlag;
import com.kubryan.sfutilitybridge.module.BridgeModule;
import com.kubryan.sfutilitybridge.portal.PortalModels.PortalFrameBounds;
import com.kubryan.sfutilitybridge.portal.PortalModels.PortalNode;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.HandlerList;
import org.bukkit.plugin.PluginManager;
import org.jetbrains.annotations.Nullable;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

/**
 * 科技傳送門網路模組總控（實作 {@link BridgeModule}，支援 {@code /sfbridge reload portal}）。
 * <p>
 * 預設 {@code enabled: false}；未啟用時不註冊事件監聽器，確保零錯誤與零效能開銷。
 * Task 4～6（{@code BlockDisplay} 門膜、秒傳服務、Java GUI／基岩版表單）將直接掛接於此模組。
 */
public final class PortalModule implements BridgeModule {

    public static final String MODULE_ID = "portal";
    public static final String ADMIN_PERMISSION = "sfutilitybridge.portal.admin";

    private final SFUtilityBridge plugin;
    private final PortalRepository repository;
    private final PortalSlimefunRegistry slimefunRegistry;
    private final PortalProtectionListener protectionListener;
    private final PortalDisplayManager displayManager;
    private final PortalTeleportService teleportService;

    private volatile PortalConfig config;
    private boolean listenersRegistered = false;

    /** 執行期快取：已通過驗證的節點框架邊界（加速破壞檢查與後續 Display／AABB 查詢）。 */
    private final Map<String, PortalFrameBounds> activeBoundsByNodeId = new ConcurrentHashMap<>();

    // 供 Task 4 / Task 6 掛接的擴充回呼
    @Nullable
    private BiConsumer<Player, PortalNode> coreInteractHook;
    @Nullable
    private Consumer<PortalNode> nodeDeconstructedHook;

    public PortalModule(SFUtilityBridge plugin) {
        this.plugin = plugin;
        this.config = PortalConfig.fromConfig(plugin.getConfig());
        File yamlFallback = new File(plugin.getDataFolder(), "content/portals.yml");
        this.repository = new PortalRepository(plugin.getLogger(), yamlFallback);
        this.repository.setSquadAccessLookup((freqId, playerUuid) -> {
            var sqModule = this.plugin.getSquadModule();
            return sqModule != null && sqModule.getManager().hasResourceAccess(
                    com.kubryan.sfutilitybridge.squad.SquadLinkModule.PORTAL, freqId, playerUuid);
        });
        this.repository.setOnFrequencyDeleted(freqId -> {
            var sqModule = this.plugin.getSquadModule();
            if (sqModule != null) {
                sqModule.getManager().unlinkResourceGlobally(
                        com.kubryan.sfutilitybridge.squad.SquadLinkModule.PORTAL, freqId);
            }
        });
        this.slimefunRegistry = new PortalSlimefunRegistry(plugin, this);
        this.protectionListener = new PortalProtectionListener(this);
        this.displayManager = new PortalDisplayManager(plugin, this);
        this.teleportService = new PortalTeleportService(plugin, this);
    }

    @Override
    public String id() {
        return MODULE_ID;
    }

    @Override
    public String displayName() {
        return "科技傳送門網路";
    }

    public PortalConfig getConfig() {
        return config;
    }

    public PortalRepository getRepository() {
        return repository;
    }

    public PortalDisplayManager getDisplayManager() {
        return displayManager;
    }

    public PortalTeleportService getTeleportService() {
        return teleportService;
    }

    public boolean isEnabled() {
        return config.isEnabled();
    }

    public void setCoreInteractHook(@Nullable BiConsumer<Player, PortalNode> hook) {
        this.coreInteractHook = hook;
    }

    public void setNodeDeconstructedHook(@Nullable Consumer<PortalNode> hook) {
        this.nodeDeconstructedHook = hook;
    }

    public Optional<PortalFrameBounds> getCachedBounds(String nodeId) {
        if (nodeId == null) {
            return Optional.empty();
        }
        return Optional.ofNullable(activeBoundsByNodeId.get(nodeId));
    }

    public Optional<PortalFrameBounds> resolveOrCacheBounds(PortalNode node) {
        if (node == null) {
            return Optional.empty();
        }
        PortalFrameBounds cached = activeBoundsByNodeId.get(node.id());
        if (cached != null) {
            return Optional.of(cached);
        }
        World world = Bukkit.getWorld(node.world());
        if (world == null || !world.isChunkLoaded(node.x() >> 4, node.z() >> 4)) {
            return Optional.empty();
        }
        Optional<PortalFrameBounds> validated = PortalFrameValidator.validate(world, node.x(), node.y(), node.z(), config);
        validated.ifPresent(b -> activeBoundsByNodeId.put(node.id(), b));
        return validated;
    }

    public void notifyBindTransition(PortalModels.BindTransition transition) {
        if (transition == null) {
            return;
        }
        displayManager.syncNodeDisplay(transition.updatedNode());
        if (transition.previousPeerNode() != null) {
            displayManager.syncNodeDisplay(transition.previousPeerNode());
        }
        if (transition.newPeerNode() != null) {
            displayManager.syncNodeDisplay(transition.newPeerNode());
        }
    }

    public void notifyColorChanged(String frequencyId, PortalColor newColor) {
        displayManager.updateColorForFrequency(frequencyId, newColor);
    }

    public void notifyNodesChanged(List<PortalNode> affectedNodes) {
        if (affectedNodes == null) {
            return;
        }
        for (PortalNode n : affectedNodes) {
            displayManager.syncNodeDisplay(n);
        }
    }

    /** 註冊資料庫遷移（應於 {@code start()} 之前執行，即使目前 {@code enabled: false} 亦確保表結構就緒）。 */
    public void initializeDatabase() {
        DatabaseManager db = plugin.getDatabaseManager();
        if (db == null || !db.isAvailable()) {
            if (config.isEnabled()) {
                repository.initializeYamlOnly();
            }
            return;
        }
        try {
            db.registerMigrations(List.of(PortalRepository.createMigrationV1()));
        } catch (Exception ex) {
            plugin.getLogger().warning("註冊科技傳送門資料庫遷移失敗，將改用本地 YAML 降級模式：" + ex.getMessage());
            if (config.isEnabled()) {
                repository.initializeYamlOnly();
            }
            return;
        }
        if (config.isEnabled()) {
            initializeRepositoryFromDb(db);
        }
    }

    /** 於 Slimefun 註冊階段呼叫（須早於 {@code SfuResearchRegistry.registerAll}）。 */
    public void registerSlimefunItems() {
        if (!config.isEnabled()) {
            return;
        }
        if (!Bukkit.getPluginManager().isPluginEnabled("Slimefun")) {
            plugin.getLogger().warning("未偵測到 Slimefun4，略過科技傳送門物品註冊。");
            return;
        }
        slimefunRegistry.register();
    }

    public void start() {
        this.config = PortalConfig.fromConfig(plugin.getConfig());
        if (!config.isEnabled()) {
            unregisterListeners();
            activeBoundsByNodeId.clear();
            return;
        }
        ensureRepositoryLoaded();
        registerListeners();
        rebuildLoadedNodeBounds();
        displayManager.start();
        teleportService.start();
        plugin.getLogger().info("已啟用科技傳送門網路（已載入節點：" + repository.getAllNodes().size()
                + "，儲存後端：" + (repository.isUsingDatabase() ? "資料庫" : "YAML 降級") + "）。");
    }

    @Override
    public void reload() {
        this.config = PortalConfig.fromConfig(plugin.getConfig());
        if (!config.isEnabled()) {
            teleportService.stop();
            displayManager.shutdown();
            unregisterListeners();
            activeBoundsByNodeId.clear();
            plugin.getLogger().info("科技傳送門網路已依設定停用。");
            return;
        }
        if (!slimefunRegistry.isRegistered() && Bukkit.getPluginManager().isPluginEnabled("Slimefun")) {
            plugin.getLogger().warning("科技傳送門物品尚未註冊；將 enabled 由 false 改為 true 後需完整重啟伺服器以註冊 Slimefun 配方與研究。");
        }
        ensureRepositoryLoaded();
        registerListeners();
        rebuildLoadedNodeBounds();
        displayManager.start();
        teleportService.start();
        plugin.getLogger().info("已重載科技傳送門網路設定（白名單世界：" + config.getAllowedWorlds() + "）。");
    }

    public void shutdown() {
        teleportService.stop();
        displayManager.shutdown();
        unregisterListeners();
        activeBoundsByNodeId.clear();
    }

    private void ensureRepositoryLoaded() {
        DatabaseManager db = plugin.getDatabaseManager();
        if (db != null && db.isAvailable()) {
            initializeRepositoryFromDb(db);
        } else {
            repository.initializeYamlOnly();
        }
    }

    private void initializeRepositoryFromDb(DatabaseManager db) {
        PortalRepository.ConnectionExecutor executor = new PortalRepository.ConnectionExecutor() {
            @Override
            public <T> T withConnection(PortalRepository.SqlWork<T> work) throws java.sql.SQLException {
                return db.withConnection(work::apply);
            }
        };
        repository.initializeWithExecutor(executor, db.getDialect(), db.getConfig().tablePrefix());
    }

    private void registerListeners() {
        if (listenersRegistered) {
            return;
        }
        PluginManager pm = plugin.getServer().getPluginManager();
        pm.registerEvents(protectionListener, plugin);
        pm.registerEvents(displayManager, plugin);
        listenersRegistered = true;
    }

    private void unregisterListeners() {
        if (!listenersRegistered) {
            return;
        }
        HandlerList.unregisterAll(protectionListener);
        HandlerList.unregisterAll(displayManager);
        listenersRegistered = false;
    }

    // =========================================================================
    // 放置、互動與解構規則（含世界白名單與領地權限）
    // =========================================================================

    public boolean isWorldAllowed(World world) {
        if (world == null) {
            return false;
        }
        return config.isWorldAllowed(world.getName(), PortalConfig.DEFAULT_DUNGEON_WORLD);
    }

    public boolean canPlacePortalBlock(Player player, Block block, boolean isCore) {
        if (!config.isEnabled()) {
            player.sendMessage(BaseMenu.colorizeItemText("&c科技傳送門網路目前已停用。"));
            return false;
        }
        if (!isWorldAllowed(block.getWorld())) {
            player.sendMessage(BaseMenu.colorizeItemText("&c此世界禁止放置科技傳送門框架或核心。"));
            return false;
        }
        if (!hasLandBuildPermission(player, block.getLocation())) {
            player.sendMessage(BaseMenu.colorizeItemText(isCore
                    ? "&c你在此領地沒有建築權限，無法放置傳送門核心。"
                    : "&c你在此領地沒有建築權限，無法放置傳送門框架。"));
            return false;
        }
        return true;
    }

    public void handleCorePlaced(Player player, Block coreBlock) {
        Optional<PortalFrameBounds> boundsOpt = PortalFrameValidator.validate(
                coreBlock.getWorld(), coreBlock.getX(), coreBlock.getY(), coreBlock.getZ(), config);
        if (boundsOpt.isEmpty()) {
            player.sendMessage(BaseMenu.colorizeItemText(
                    "&e[傳送門] 已放置核心，但尚未偵測到完整閉合框架（需直立矩形，內徑 "
                            + config.getFrameLimits().minInnerWidth() + "×" + config.getFrameLimits().minInnerHeight()
                            + " 至 " + config.getFrameLimits().maxInnerWidth() + "×" + config.getFrameLimits().maxInnerHeight()
                            + "）。補齊後右鍵核心即可自動驗證！"
            ));
            return;
        }
        PortalFrameBounds bounds = boundsOpt.get();
        PortalNode node = repository.upsertNode(
                coreBlock.getWorld().getName(),
                coreBlock.getX(), coreBlock.getY(), coreBlock.getZ(),
                bounds.axis(), bounds.innerWidth(), bounds.innerHeight(),
                player.getUniqueId()
        );
        activeBoundsByNodeId.put(node.id(), bounds);
        player.sendMessage(BaseMenu.colorizeItemText(
                "&a[傳送門] 框架驗證成功！尺寸 &f" + bounds.innerWidth() + "×" + bounds.innerHeight()
                        + " &7（軸向：" + bounds.axis().name() + "）。右鍵核心即可設定頻率與顏色！"
        ));
    }

    public void handleCoreInteract(Player player, Block coreBlock) {
        if (!config.isEnabled()) {
            player.sendMessage(BaseMenu.colorizeItemText("&c科技傳送門網路目前已停用。"));
            return;
        }
        if (!isWorldAllowed(coreBlock.getWorld())) {
            player.sendMessage(BaseMenu.colorizeItemText("&c此世界禁止使用科技傳送門。"));
            return;
        }
        if (!hasLandBuildPermission(player, coreBlock.getLocation())
                && !player.hasPermission(ADMIN_PERMISSION)) {
            player.sendMessage(BaseMenu.colorizeItemText("&c你在此領地沒有權限操作傳送門核心。"));
            return;
        }

        Optional<PortalFrameBounds> boundsOpt = PortalFrameValidator.validate(
                coreBlock.getWorld(), coreBlock.getX(), coreBlock.getY(), coreBlock.getZ(), config);
        if (boundsOpt.isEmpty()) {
            // 若原本存在節點但現在結構已不完整，立即清理降級
            repository.getNodeByPos(coreBlock.getWorld().getName(), coreBlock.getX(), coreBlock.getY(), coreBlock.getZ())
                    .ifPresent(this::deconstructNode);
            player.sendMessage(BaseMenu.colorizeItemText(
                    "&c[傳送門] 尚未偵測到有效的閉合框架（需使用 SFU 科技傳送門框架，門洞內須全為空氣，內徑 "
                            + config.getFrameLimits().minInnerWidth() + "×" + config.getFrameLimits().minInnerHeight()
                            + " 至 " + config.getFrameLimits().maxInnerWidth() + "×" + config.getFrameLimits().maxInnerHeight() + "）。"
            ));
            return;
        }

        PortalFrameBounds bounds = boundsOpt.get();
        PortalNode node = repository.upsertNode(
                coreBlock.getWorld().getName(),
                coreBlock.getX(), coreBlock.getY(), coreBlock.getZ(),
                bounds.axis(), bounds.innerWidth(), bounds.innerHeight(),
                player.getUniqueId()
        );
        activeBoundsByNodeId.put(node.id(), bounds);

        BiConsumer<Player, PortalNode> hook = this.coreInteractHook;
        if (hook != null) {
            hook.accept(player, node);
            return;
        }
        if (plugin.getBedrockFormManager() != null && plugin.getBedrockFormManager().openPortalForm(player, node)) {
            return;
        }
        new PortalGui(plugin, player, this, node.id()).open();
    }

    public boolean isTrackedFrameOrCore(Block block) {
        if (block == null) {
            return false;
        }
        String worldName = block.getWorld().getName();
        int x = block.getX();
        int y = block.getY();
        int z = block.getZ();
        for (Map.Entry<String, PortalFrameBounds> entry : activeBoundsByNodeId.entrySet()) {
            Optional<PortalNode> nodeOpt = repository.getNodeById(entry.getKey());
            if (nodeOpt.isPresent()
                    && worldName.equals(nodeOpt.get().world())
                    && entry.getValue().isRequiredFrameOrCoreBlock(x, y, z, config.getFrameLimits().allowMissingCorners())) {
                return true;
            }
        }
        return false;
    }

    public void handlePortalBlockBroken(Block block) {
        if (block == null) {
            return;
        }
        String worldName = block.getWorld().getName();
        int x = block.getX();
        int y = block.getY();
        int z = block.getZ();

        List<PortalNode> affected = new ArrayList<>();
        // 1. 直接匹配核心座標
        repository.getNodeByPos(worldName, x, y, z).ifPresent(affected::add);

        // 2. 匹配快取中涵蓋該方塊的所有外框節點（忽略可選角落，避免拆除裝飾角落誤斷線）
        boolean allowMissingCorners = config.getFrameLimits().allowMissingCorners();
        for (Map.Entry<String, PortalFrameBounds> entry : activeBoundsByNodeId.entrySet()) {
            if (entry.getValue().isRequiredFrameOrCoreBlock(x, y, z, allowMissingCorners)) {
                repository.getNodeById(entry.getKey())
                        .filter(n -> worldName.equals(n.world()))
                        .ifPresent(n -> {
                            if (affected.stream().noneMatch(a -> a.id().equals(n.id()))) {
                                affected.add(n);
                            }
                        });
            }
        }

        for (PortalNode node : affected) {
            deconstructNode(node);
        }
    }

    private void deconstructNode(PortalNode node) {
        activeBoundsByNodeId.remove(node.id());
        displayManager.removeNodeDisplays(node.id());
        Optional<PortalNode> peerOpt = repository.removeNode(node.id());
        peerOpt.ifPresent(peer -> displayManager.removeNodeDisplays(peer.id()));

        Consumer<PortalNode> hook = this.nodeDeconstructedHook;
        if (hook != null) {
            hook.accept(node);
            peerOpt.ifPresent(hook);
        }
        // 通知在線擁有者（若有對端則提示已降回 1/2）
        Player owner = Bukkit.getPlayer(node.ownerUuid());
        if (owner != null && owner.isOnline()) {
            owner.sendMessage(BaseMenu.colorizeItemText(peerOpt.isPresent()
                    ? "&e[傳送門] 框架或核心已被拆除，已解除連線並將對端降回 1/2 等待配對狀態。"
                    : "&e[傳送門] 框架或核心已被拆除，節點已移除。"));
        }
    }

    private void rebuildLoadedNodeBounds() {
        activeBoundsByNodeId.clear();
        for (PortalNode node : repository.getAllNodes()) {
            World world = Bukkit.getWorld(node.world());
            if (world == null || !world.isChunkLoaded(node.x() >> 4, node.z() >> 4)) {
                continue;
            }
            PortalFrameValidator.validate(world, node.x(), node.y(), node.z(), config)
                    .ifPresent(bounds -> activeBoundsByNodeId.put(node.id(), bounds));
        }
    }

    private boolean hasLandBuildPermission(Player player, Location location) {
        ClaimManager claimManager = plugin.getClaimManager();
        if (claimManager == null || !claimManager.settings().isEnabled()) {
            return true;
        }
        Claim claim = claimManager.getClaimAt(location);
        if (claim == null) {
            return true;
        }
        return claimManager.flagResolver().isAllowed(player, claim, LandFlag.BUILD);
    }
}
