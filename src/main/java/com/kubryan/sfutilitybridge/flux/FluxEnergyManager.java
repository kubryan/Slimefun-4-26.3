package com.kubryan.sfutilitybridge.flux;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.flux.FluxAllocationEngine.NodeRequest;
import com.kubryan.sfutilitybridge.flux.FluxModels.FluxAccessMode;
import com.kubryan.sfutilitybridge.flux.FluxModels.FluxColor;
import com.kubryan.sfutilitybridge.flux.FluxModels.FluxNetwork;
import com.kubryan.sfutilitybridge.flux.FluxModels.FluxNode;
import com.kubryan.sfutilitybridge.flux.FluxModels.FluxNodeType;
import com.kubryan.sfutilitybridge.flux.FluxModels.NetworkRuntimeState;
import com.kubryan.sfutilitybridge.flux.FluxModels.PasswordHasher;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import com.kubryan.sfutilitybridge.input.InputValidator;
import com.kubryan.sfutilitybridge.land.Claim;
import com.kubryan.sfutilitybridge.land.ClaimManager;
import com.kubryan.sfutilitybridge.land.LandFlag;
import com.kubryan.sfutilitybridge.module.BridgeModule;
import com.kubryan.sfutilitybridge.service.ServiceResult;
import com.kubryan.sfutilitybridge.squad.SquadModule;
import io.github.thebusybiscuit.slimefun4.api.items.SlimefunItem;
import io.github.thebusybiscuit.slimefun4.core.attributes.EnergyNetComponent;
import io.github.thebusybiscuit.slimefun4.core.attributes.EnergyNetProvider;
import io.github.thebusybiscuit.slimefun4.core.networks.energy.EnergyNet;
import io.github.thebusybiscuit.slimefun4.core.networks.energy.EnergyNetComponentType;
import io.github.thebusybiscuit.slimefun4.implementation.Slimefun;
import me.mrCookieSlime.Slimefun.api.BlockStorage;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.Lightable;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.block.BlockPistonExtendEvent;
import org.bukkit.event.block.BlockPistonRetractEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.scheduler.BukkitTask;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 通量無線電力網路核心管理器（{@link BridgeModule} id = {@code "flux-energy"}）：
 * <ul>
 *     <li>管理所有無線電力網路與節點（總控制台／輸入點／輸出點）的生命週期、權限與持久化。</li>
 *     <li>實作強制總控制台啟動、優先級＋公平分攤電力調度、防同能源網迴路與單機 6 面直充。</li>
 * </ul>
 */
public final class FluxEnergyManager implements BridgeModule, Listener {

    public static final String ADMIN_PERM = "sfutilitybridge.flux.admin";

    private static final BlockFace[] SIX_FACES = {
            BlockFace.UP, BlockFace.DOWN, BlockFace.NORTH, BlockFace.SOUTH, BlockFace.EAST, BlockFace.WEST
    };

    private final SFUtilityBridge plugin;
    private FluxRepository repository;
    private FluxSlimefunRegistry slimefunRegistry;

    private final Map<UUID, FluxNetwork> networksById = new ConcurrentHashMap<>();
    private final Map<String, FluxNode> nodesByKey = new ConcurrentHashMap<>();

    // EnergyNet 模式當 tick 預配額（blockKey -> grantJ），僅於 getGeneratedOutput 實際呼叫時扣池
    private final Map<String, Integer> pendingEnergyNetGrants = new ConcurrentHashMap<>();
    // 記錄 EnergyNet 模式本 tick 實際發放總量（networkId -> outputJ），於下一次 tick 匯總至 J/s
    private final Map<UUID, AtomicLong> energyNetOutputAccum = new ConcurrentHashMap<>();

    private long sfTickCounter = 0L;
    private BukkitTask schedulerTask;
    private BukkitTask autoSaveTask;
    private boolean started = false;

    // 設定值
    private boolean enabled = true;
    private int maxNetworksPerPlayer = 5;
    private int maxNodesPerNetwork = 64;
    private long networkBufferCapacity = 5_000_000L;
    private int maxTransferPerTick = 131_072;
    private boolean requireControllerChunkLoaded = false;
    private boolean allowAdjacentDirectCharge = true;
    private Material controllerMaterial = Material.SCULK_CATALYST;
    private Material plugMaterial = Material.WAXED_OXIDIZED_COPPER_BULB;
    private Material pointMaterial = Material.WAXED_COPPER_BULB;

    public FluxEnergyManager(SFUtilityBridge plugin) {
        this.plugin = plugin;
        loadConfig();
    }

    @Override
    public String id() {
        return "flux-energy";
    }

    @Override
    public String displayName() {
        return "通量無線電力網路";
    }

    public boolean isFeatureEnabled() {
        return enabled;
    }

    public int getMaxNetworksPerPlayer() {
        return maxNetworksPerPlayer;
    }

    public int getMaxNodesPerNetwork() {
        return maxNodesPerNetwork;
    }

    public long getNetworkBufferCapacity() {
        return networkBufferCapacity;
    }

    public int getMaxTransferPerTick() {
        return maxTransferPerTick;
    }

    public boolean isRequireControllerChunkLoaded() {
        return requireControllerChunkLoaded;
    }

    public boolean isAllowAdjacentDirectCharge() {
        return allowAdjacentDirectCharge;
    }

    public Material getControllerMaterial() {
        return controllerMaterial;
    }

    public Material getPlugMaterial() {
        return plugMaterial;
    }

    public Material getPointMaterial() {
        return pointMaterial;
    }

    public void loadConfig() {
        ConfigurationSection sec = plugin.getConfig().getConfigurationSection("flux-energy");
        if (sec == null) {
            enabled = true;
            maxNetworksPerPlayer = 5;
            maxNodesPerNetwork = 64;
            networkBufferCapacity = 5_000_000L;
            maxTransferPerTick = 131_072;
            requireControllerChunkLoaded = false;
            allowAdjacentDirectCharge = true;
            controllerMaterial = Material.SCULK_CATALYST;
            plugMaterial = Material.WAXED_OXIDIZED_COPPER_BULB;
            pointMaterial = Material.WAXED_COPPER_BULB;
            return;
        }
        enabled = sec.getBoolean("enabled", true);
        maxNetworksPerPlayer = Math.max(1, sec.getInt("max-networks-per-player", 5));
        maxNodesPerNetwork = Math.max(2, sec.getInt("max-nodes-per-network", 64));
        networkBufferCapacity = Math.max(10_000L, sec.getLong("network-buffer-capacity", 5_000_000L));
        maxTransferPerTick = Math.max(64, sec.getInt("max-transfer-per-tick", 131_072));
        requireControllerChunkLoaded = sec.getBoolean("require-controller-chunk-loaded", false);
        allowAdjacentDirectCharge = sec.getBoolean("allow-adjacent-direct-charge", true);

        ConfigurationSection matSec = sec.getConfigurationSection("materials");
        controllerMaterial = parseBlockMaterial(matSec != null ? matSec.getString("controller") : null, Material.SCULK_CATALYST);
        plugMaterial = parseBlockMaterial(matSec != null ? matSec.getString("plug") : null, Material.WAXED_OXIDIZED_COPPER_BULB);
        pointMaterial = parseBlockMaterial(matSec != null ? matSec.getString("point") : null, Material.WAXED_COPPER_BULB);
    }

    private static Material parseBlockMaterial(String raw, Material fallback) {
        if (raw == null || raw.isBlank()) {
            return fallback;
        }
        Material mat = Material.matchMaterial(raw.trim().toUpperCase(Locale.ROOT));
        return (mat != null && mat.isBlock() && !mat.isAir()) ? mat : fallback;
    }

    public void initializeDatabase() {
        this.repository = new FluxRepository(plugin, plugin.getDatabaseManager());
        this.repository.initialize();
        FluxRepository.LoadedData loaded = repository.loadAllSync();
        networksById.clear();
        nodesByKey.clear();
        for (FluxNetwork net : loaded.networks()) {
            net.setBufferEnergy(Math.min(net.getBufferEnergy(), networkBufferCapacity));
            net.clearDirty();
            networksById.put(net.getNetworkId(), net);
        }
        for (FluxNode node : loaded.nodes()) {
            if (node.getNetworkId() != null && !networksById.containsKey(node.getNetworkId())) {
                node.setNetworkId(null);
            }
            node.clearDirty();
            nodesByKey.put(node.getBlockKey(), node);
        }
        // 清理懸空的 controllerBlockKey
        for (FluxNetwork net : networksById.values()) {
            String ctrlKey = net.getControllerBlockKey();
            if (ctrlKey != null) {
                FluxNode ctrlNode = nodesByKey.get(ctrlKey);
                if (ctrlNode == null || ctrlNode.getNodeType() != FluxNodeType.CONTROLLER
                        || !net.getNetworkId().equals(ctrlNode.getNetworkId())) {
                    net.setControllerBlockKey(null);
                }
            }
        }
        plugin.getLogger().info("[Flux] 已載入 " + networksById.size() + " 條通量無線電力網路與 " + nodesByKey.size() + " 個節點。");
    }

    public void registerSlimefunItems() {
        if (!enabled || !Bukkit.getPluginManager().isPluginEnabled("Slimefun")) {
            return;
        }
        if (slimefunRegistry == null) {
            slimefunRegistry = new FluxSlimefunRegistry(plugin, this);
        }
        slimefunRegistry.register();
    }

    public void start() {
        if (started) {
            return;
        }
        started = true;
        int tickRate = resolveSlimefunTickRate();
        schedulerTask = Bukkit.getScheduler().runTaskTimer(plugin, this::tickFluxNetworks, tickRate, tickRate);
        autoSaveTask = Bukkit.getScheduler().runTaskTimer(plugin, this::flushDirtyIfNeeded, 600L, 600L);
    }

    @Override
    public void reload() {
        loadConfig();
        for (FluxNetwork net : networksById.values()) {
            if (net.getBufferEnergy() > networkBufferCapacity) {
                net.setBufferEnergy(networkBufferCapacity);
            }
        }
    }

    public void shutdown() {
        if (schedulerTask != null) {
            schedulerTask.cancel();
            schedulerTask = null;
        }
        if (autoSaveTask != null) {
            autoSaveTask.cancel();
            autoSaveTask = null;
        }
        pendingEnergyNetGrants.clear();
        energyNetOutputAccum.clear();
        started = false;
        if (repository != null) {
            repository.saveAllSync(networksById.values(), nodesByKey.values());
        }
    }

    private int resolveSlimefunTickRate() {
        try {
            if (Bukkit.getPluginManager().isPluginEnabled("Slimefun") && Slimefun.getTickerTask() != null) {
                return Math.max(1, Slimefun.getTickerTask().getTickRate());
            }
        } catch (Throwable ignored) {
            // 退回預設值 10 ticks (0.5s)
        }
        return 10;
    }

    private double resolveSfTicksPerSecond() {
        return 20.0 / resolveSlimefunTickRate();
    }

    private void flushDirtyIfNeeded() {
        if (repository == null) {
            return;
        }
        boolean anyDirty = false;
        for (FluxNetwork net : networksById.values()) {
            if (net.isDirty()) {
                net.clearDirty();
                anyDirty = true;
            }
        }
        for (FluxNode node : nodesByKey.values()) {
            if (node.isDirty()) {
                node.clearDirty();
                anyDirty = true;
            }
        }
        if (anyDirty) {
            repository.saveAllAsync(networksById.values(), nodesByKey.values());
        }
    }

    private void persistImmediatelyAsync() {
        if (repository == null) {
            return;
        }
        for (FluxNetwork net : networksById.values()) {
            net.clearDirty();
        }
        for (FluxNode node : nodesByKey.values()) {
            node.clearDirty();
        }
        repository.saveAllAsync(networksById.values(), nodesByKey.values());
    }

    // ==================== 領地與權限檢查 ====================

    public boolean isAdmin(Player player) {
        return player != null && (player.isOp() || player.hasPermission(ADMIN_PERM));
    }

    public boolean isInSameSquad(UUID playerA, UUID playerB) {
        if (playerA == null || playerB == null) {
            return false;
        }
        if (playerA.equals(playerB)) {
            return true;
        }
        SquadModule squadModule = plugin.getSquadModule();
        if (squadModule == null || !squadModule.getConfig().isEnabled()) {
            return false;
        }
        return squadModule.getManager().isSameSquad(playerA, playerB);
    }

    public boolean canAccessNetwork(Player player, FluxNetwork network) {
        if (player == null || network == null) {
            return false;
        }
        return FluxAllocationEngine.canAccessNetwork(
                network,
                player.getUniqueId(),
                isAdmin(player),
                isInSameSquad(player.getUniqueId(), network.getOwnerUuid())
        );
    }

    public boolean canManageNetwork(Player player, FluxNetwork network) {
        if (player == null || network == null) {
            return false;
        }
        return FluxAllocationEngine.canManageNetwork(network, player.getUniqueId(), isAdmin(player));
    }

    public boolean canPlaceFluxBlock(Player player, Block block) {
        if (!enabled) {
            BaseMenu.sendConfigMessage(plugin, player, "messages.feature-not-enabled", "&e通量無線電力網路目前已停用。");
            return false;
        }
        if (isAdmin(player)) {
            return true;
        }
        ClaimManager cm = plugin.getClaimManager();
        if (cm != null && cm.settings().isEnabled()) {
            Claim claim = cm.getClaimAt(block.getLocation());
            if (claim != null && !cm.flagResolver().isAllowed(player, claim, LandFlag.PLACE)) {
                player.sendMessage(BaseMenu.colorizeItemText("&c你沒有在此領地放置通量方塊的權限。"));
                return false;
            }
        }
        return true;
    }

    public boolean canBreakFluxBlock(Player player, Block block) {
        if (isAdmin(player)) {
            return true;
        }
        ClaimManager cm = plugin.getClaimManager();
        if (cm != null && cm.settings().isEnabled()) {
            Claim claim = cm.getClaimAt(block.getLocation());
            if (claim != null) {
                boolean allowed = cm.flagResolver().isAllowed(player, claim, LandFlag.DESTROY)
                        && cm.flagResolver().isAllowed(player, claim, LandFlag.SF_MACHINE_BREAK);
                if (!allowed) {
                    player.sendMessage(BaseMenu.colorizeItemText("&c你沒有在此領地破壞通量方塊的權限。"));
                    return false;
                }
            }
        }
        return true;
    }

    public boolean canUseFluxBlock(Player player, Block block) {
        if (!enabled) {
            BaseMenu.sendConfigMessage(plugin, player, "messages.feature-not-enabled", "&e通量無線電力網路目前已停用。");
            return false;
        }
        if (isAdmin(player)) {
            return true;
        }
        ClaimManager cm = plugin.getClaimManager();
        if (cm != null && cm.settings().isEnabled()) {
            Claim claim = cm.getClaimAt(block.getLocation());
            if (claim != null) {
                boolean allowed = cm.flagResolver().isAllowed(player, claim, LandFlag.USE)
                        && cm.flagResolver().isAllowed(player, claim, LandFlag.SF_MACHINE_USE);
                if (!allowed) {
                    player.sendMessage(BaseMenu.colorizeItemText("&c你沒有在此領地操作通量方塊的權限。"));
                    return false;
                }
            }
        }
        return true;
    }

    // ==================== 節點放置與破壞 ====================

    public FluxNode registerPlacedNode(Player player, Block block, FluxNodeType type) {
        String key = FluxModels.makeBlockKey(block.getLocation());
        FluxNode node = new FluxNode(
                key,
                block.getWorld().getName(),
                block.getX(),
                block.getY(),
                block.getZ(),
                type,
                player.getUniqueId(),
                null,
                FluxNode.defaultLabel(type, block.getX(), block.getY(), block.getZ()),
                true,
                0,
                0
        );
        nodesByKey.put(key, node);
        updateBulbLitState(block, false);
        persistImmediatelyAsync();
        return node;
    }

    public void unregisterBrokenNode(Block block, Player breaker) {
        if (block == null) {
            return;
        }
        String key = FluxModels.makeBlockKey(block.getLocation());
        pendingEnergyNetGrants.remove(key);
        FluxNode removed = nodesByKey.remove(key);
        if (removed == null) {
            return;
        }
        if (removed.getNodeType() == FluxNodeType.CONTROLLER && removed.getNetworkId() != null) {
            FluxNetwork net = networksById.get(removed.getNetworkId());
            if (net != null && key.equals(net.getControllerBlockKey())) {
                net.setControllerBlockKey(null);
                if (breaker != null && breaker.isOnline()) {
                    breaker.sendMessage(BaseMenu.colorizeItemText(
                            "&e[通量電力] &7已拆除網路 " + net.getColoredName()
                                    + " &7的總控制台，傳電已暫停（所有節點與 &b"
                                    + FluxModels.formatEnergy(net.getBufferEnergy())
                                    + " &7緩衝電量皆已保留，重新放置並綁定總控制台即可無縫恢復）。"
                    ));
                }
            }
        }
        persistImmediatelyAsync();
    }

    // ==================== 網路與節點 CRUD ====================

    public FluxNode getNodeAt(Location loc) {
        if (loc == null || loc.getWorld() == null) {
            return null;
        }
        return nodesByKey.get(FluxModels.makeBlockKey(loc));
    }

    public FluxNode getNodeByKey(String blockKey) {
        return blockKey != null ? nodesByKey.get(blockKey) : null;
    }

    public FluxNetwork getNetwork(UUID networkId) {
        return networkId != null ? networksById.get(networkId) : null;
    }

    public Collection<FluxNetwork> getAllNetworksView() {
        return Collections.unmodifiableCollection(networksById.values());
    }

    public List<FluxNetwork> getAccessibleNetworks(Player player) {
        List<FluxNetwork> list = new ArrayList<>();
        for (FluxNetwork net : networksById.values()) {
            if (canAccessNetwork(player, net)) {
                list.add(net);
            }
        }
        list.sort(Comparator.comparing((FluxNetwork n) -> !n.getOwnerUuid().equals(player.getUniqueId()))
                .thenComparing(FluxNetwork::getName, String.CASE_INSENSITIVE_ORDER));
        return list;
    }

    public List<FluxNetwork> getBindableNetworksForNode(Player player, FluxNodeType nodeType) {
        List<FluxNetwork> list = new ArrayList<>();
        for (FluxNetwork net : networksById.values()) {
            if (nodeType == FluxNodeType.CONTROLLER) {
                // 總控制台只能綁定自己擁有（或管理員）且目前無總控制台的網路
                if (canManageNetwork(player, net) && net.getControllerBlockKey() == null) {
                    list.add(net);
                }
            } else {
                // Plug/Point 可看見自己有權存取的網路 + 所有 PASSWORD 網路（需驗密碼）
                if (canAccessNetwork(player, net) || (net.getAccessMode() == FluxAccessMode.PASSWORD && net.hasPassword())) {
                    list.add(net);
                }
            }
        }
        list.sort(Comparator.comparing((FluxNetwork n) -> !n.getOwnerUuid().equals(player.getUniqueId()))
                .thenComparing(FluxNetwork::getName, String.CASE_INSENSITIVE_ORDER));
        return list;
    }

    public List<FluxNode> getNodesInNetwork(UUID networkId, FluxNodeType filterType) {
        if (networkId == null) {
            return List.of();
        }
        List<FluxNode> list = new ArrayList<>();
        for (FluxNode node : nodesByKey.values()) {
            if (networkId.equals(node.getNetworkId())) {
                if (filterType == null || node.getNodeType() == filterType) {
                    list.add(node);
                }
            }
        }
        list.sort(Comparator.comparing((FluxNode n) -> n.getNodeType().ordinal())
                .thenComparing(Comparator.comparingInt(FluxNode::getPriority).reversed())
                .thenComparing(FluxNode::getBlockKey));
        return list;
    }

    public int countNonControllerNodes(UUID networkId) {
        int count = 0;
        for (FluxNode node : nodesByKey.values()) {
            if (networkId.equals(node.getNetworkId()) && node.getNodeType() != FluxNodeType.CONTROLLER) {
                count++;
            }
        }
        return count;
    }

    public record NodeOnlineCounts(int plugsLoaded, int plugsTotal, int pointsLoaded, int pointsTotal) {
    }

    public NodeOnlineCounts countLoadedNodes(UUID networkId) {
        int pl = 0, pt = 0, ol = 0, ot = 0;
        for (FluxNode node : nodesByKey.values()) {
            if (!networkId.equals(node.getNetworkId())) {
                continue;
            }
            boolean loaded = isNodeChunkLoaded(node);
            if (node.getNodeType() == FluxNodeType.PLUG) {
                pt++;
                if (loaded) pl++;
            } else if (node.getNodeType() == FluxNodeType.POINT) {
                ot++;
                if (loaded) ol++;
            }
        }
        return new NodeOnlineCounts(pl, pt, ol, ot);
    }

    public NetworkRuntimeState evaluateRuntimeState(FluxNetwork network) {
        if (network == null) {
            return NetworkRuntimeState.NO_CONTROLLER;
        }
        boolean ctrlLoaded = false;
        if (network.getControllerBlockKey() != null) {
            FluxNode ctrl = nodesByKey.get(network.getControllerBlockKey());
            ctrlLoaded = ctrl != null && isNodeChunkLoaded(ctrl);
        }
        return FluxAllocationEngine.evaluateRuntimeState(network, requireControllerChunkLoaded, ctrlLoaded);
    }

    public boolean isNodeChunkLoaded(FluxNode node) {
        if (node == null) {
            return false;
        }
        World w = Bukkit.getWorld(node.getWorldName());
        if (w == null) {
            return false;
        }
        return w.isChunkLoaded(node.getX() >> 4, node.getZ() >> 4);
    }

    public ServiceResult createNetworkAndBindController(Player player, FluxNode controllerNode, String rawName) {
        if (controllerNode == null || controllerNode.getNodeType() != FluxNodeType.CONTROLLER) {
            return ServiceResult.fail("messages.internal-error", "&c找不到有效的通量總控制台方塊。");
        }
        if (controllerNode.getNetworkId() != null) {
            return ServiceResult.fail("messages.flux-controller-already-bound", "&e此總控制台已綁定網路，請先解綁或拆除後再建立新網路。");
        }
        String cleanName = sanitizeName(rawName, 24);
        if (cleanName.isEmpty()) {
            return ServiceResult.fail("messages.flux-invalid-name", "&c網路名稱不可為空（最多 24 字）。");
        }

        long ownedCount = networksById.values().stream()
                .filter(n -> n.getOwnerUuid().equals(player.getUniqueId()))
                .count();
        if (!isAdmin(player) && ownedCount >= maxNetworksPerPlayer) {
            return ServiceResult.fail(
                    "messages.flux-network-limit",
                    "&c你最多只能建立 &e%max% &c條通量無線電力網路。",
                    Map.of("%max%", String.valueOf(maxNetworksPerPlayer))
            );
        }
        boolean duplicate = networksById.values().stream()
                .anyMatch(n -> n.getOwnerUuid().equals(player.getUniqueId())
                        && n.getName().equalsIgnoreCase(cleanName));
        if (duplicate) {
            return ServiceResult.fail("messages.flux-duplicate-name", "&c你已經有一條同名的通量網路，請更換名稱。");
        }

        FluxNetwork net = new FluxNetwork(
                UUID.randomUUID(),
                player.getUniqueId(),
                player.getName(),
                cleanName,
                FluxColor.RED,
                FluxAccessMode.PRIVATE,
                null,
                0L,
                controllerNode.getBlockKey(),
                true,
                List.of(),
                System.currentTimeMillis()
        );
        networksById.put(net.getNetworkId(), net);
        controllerNode.setNetworkId(net.getNetworkId());
        persistImmediatelyAsync();
        return ServiceResult.ok(
                "messages.flux-network-created",
                "&a已建立通量無線電力網路 &f%name% &a並完成總控制台綁定！",
                Map.of("%name%", net.getName())
        );
    }

    public ServiceResult bindControllerToNetwork(Player player, FluxNode controllerNode, UUID networkId) {
        FluxNetwork net = networksById.get(networkId);
        if (net == null || controllerNode == null || controllerNode.getNodeType() != FluxNodeType.CONTROLLER) {
            return ServiceResult.fail("messages.internal-error", "&c找不到目標網路或總控制台。");
        }
        if (!canManageNetwork(player, net)) {
            return ServiceResult.noPermission();
        }
        if (net.getControllerBlockKey() != null && !net.getControllerBlockKey().equals(controllerNode.getBlockKey())) {
            return ServiceResult.fail("messages.flux-controller-occupied", "&c該網路已綁定另一座運作中的總控制台，每條網路限綁定 1 座。");
        }
        if (controllerNode.getNetworkId() != null && !controllerNode.getNetworkId().equals(networkId)) {
            FluxNetwork oldNet = networksById.get(controllerNode.getNetworkId());
            if (oldNet != null && controllerNode.getBlockKey().equals(oldNet.getControllerBlockKey())) {
                oldNet.setControllerBlockKey(null);
            }
        }
        net.setControllerBlockKey(controllerNode.getBlockKey());
        net.setOwnerName(player.getName());
        controllerNode.setNetworkId(networkId);
        persistImmediatelyAsync();
        return ServiceResult.ok(
                "messages.flux-controller-bound",
                "&a已將此總控制台綁定至網路 &f%name%&a，電力傳輸已恢復！",
                Map.of("%name%", net.getName())
        );
    }

    public ServiceResult bindNodeToNetwork(Player player, FluxNode node, UUID networkId, String suppliedPassword) {
        if (node == null || node.getNodeType() == FluxNodeType.CONTROLLER) {
            return ServiceResult.fail("messages.internal-error", "&c找不到有效的通量節點。");
        }
        FluxNetwork net = networksById.get(networkId);
        if (net == null) {
            return ServiceResult.fail("messages.flux-network-missing", "&c目標無線電力網路已不存在。");
        }

        if (!canAccessNetwork(player, net)) {
            if (net.getAccessMode() == FluxAccessMode.PASSWORD && net.hasPassword()) {
                if (suppliedPassword == null || !PasswordHasher.verify(suppliedPassword, net.getPasswordHash())) {
                    return ServiceResult.fail("messages.flux-wrong-password", "&c網路密碼錯誤，綁定失敗。");
                }
                net.addAuthorizedMember(player.getUniqueId());
            } else {
                return ServiceResult.noPermission();
            }
        }

        if (!networkId.equals(node.getNetworkId()) && countNonControllerNodes(networkId) >= maxNodesPerNetwork) {
            return ServiceResult.fail(
                    "messages.flux-node-limit",
                    "&c此網路已達節點數量上限（&e%max% &c個 Plug/Point）。",
                    Map.of("%max%", String.valueOf(maxNodesPerNetwork))
            );
        }

        node.setNetworkId(networkId);
        node.setLoopWarning(false);
        persistImmediatelyAsync();
        return ServiceResult.ok(
                "messages.flux-node-bound",
                "&a已將「&f%node%&a」綁定至網路 &f%name%&a！",
                Map.of("%node%", node.getLabel(), "%name%", net.getName())
        );
    }

    public ServiceResult unbindNode(Player actor, String blockKey) {
        FluxNode node = nodesByKey.get(blockKey);
        if (node == null || node.getNetworkId() == null) {
            return ServiceResult.fail("messages.flux-node-unbound", "&7此節點目前尚未綁定任何網路。");
        }
        FluxNetwork net = networksById.get(node.getNetworkId());
        boolean allowed = isAdmin(actor)
                || (net != null && canManageNetwork(actor, net))
                || actor.getUniqueId().equals(node.getOwnerUuid())
                || (net != null && canAccessNetwork(actor, net));
        if (!allowed) {
            return ServiceResult.noPermission();
        }
        if (node.getNodeType() == FluxNodeType.CONTROLLER && net != null
                && blockKey.equals(net.getControllerBlockKey())) {
            net.setControllerBlockKey(null);
        }
        node.setNetworkId(null);
        node.setLoopWarning(false);
        node.recordTickTransfer(0, resolveSfTicksPerSecond());
        pendingEnergyNetGrants.remove(blockKey);
        updateLoadedNodeBulb(node, false);
        persistImmediatelyAsync();
        return ServiceResult.ok(
                "messages.flux-node-unbound-ok",
                "&e已將節點「&f%node%&e」從網路解除綁定。",
                Map.of("%node%", node.getLabel())
        );
    }

    public ServiceResult toggleNetworkEnabled(Player actor, UUID networkId) {
        FluxNetwork net = networksById.get(networkId);
        if (net == null) {
            return ServiceResult.fail("messages.flux-network-missing", "&c目標無線電力網路已不存在。");
        }
        if (!canManageNetwork(actor, net)) {
            return ServiceResult.noPermission();
        }
        boolean next = !net.isControllerEnabled();
        net.setControllerEnabled(next);
        if (!next) {
            net.recordTickFlow(0L, 0L, resolveSfTicksPerSecond());
        }
        persistImmediatelyAsync();
        return ServiceResult.ok(
                next ? "messages.flux-network-resumed" : "messages.flux-network-paused",
                next ? "&a已開啟網路 &f%name% &a的電力總開關。" : "&e已暫停網路 &f%name% &e的電力總開關。",
                Map.of("%name%", net.getName())
        );
    }

    public ServiceResult renameNetwork(Player actor, UUID networkId, String rawName) {
        FluxNetwork net = networksById.get(networkId);
        if (net == null) {
            return ServiceResult.fail("messages.flux-network-missing", "&c目標無線電力網路已不存在。");
        }
        if (!canManageNetwork(actor, net)) {
            return ServiceResult.noPermission();
        }
        String clean = sanitizeName(rawName, 24);
        if (clean.isEmpty()) {
            return ServiceResult.fail("messages.flux-invalid-name", "&c網路名稱不可為空（最多 24 字）。");
        }
        boolean duplicate = networksById.values().stream()
                .anyMatch(n -> !n.getNetworkId().equals(networkId)
                        && n.getOwnerUuid().equals(net.getOwnerUuid())
                        && n.getName().equalsIgnoreCase(clean));
        if (duplicate) {
            return ServiceResult.fail("messages.flux-duplicate-name", "&c已有同名的通量網路，請更換名稱。");
        }
        net.setName(clean);
        persistImmediatelyAsync();
        return ServiceResult.ok("messages.flux-network-renamed", "&a已將網路重新命名為 &f%name%&a。", Map.of("%name%", clean));
    }

    public ServiceResult cycleNetworkColor(Player actor, UUID networkId) {
        FluxNetwork net = networksById.get(networkId);
        if (net == null) {
            return ServiceResult.fail("messages.flux-network-missing", "&c目標無線電力網路已不存在。");
        }
        if (!canManageNetwork(actor, net)) {
            return ServiceResult.noPermission();
        }
        net.setColor(net.getColor().next());
        persistImmediatelyAsync();
        return ServiceResult.ok(
                "messages.flux-network-color",
                "&a已切換網路代表色為 " + net.getColor().legacyCode() + net.getColor().displayName() + "&a。"
        );
    }

    public ServiceResult cycleAccessMode(Player actor, UUID networkId) {
        FluxNetwork net = networksById.get(networkId);
        if (net == null) {
            return ServiceResult.fail("messages.flux-network-missing", "&c目標無線電力網路已不存在。");
        }
        if (!canManageNetwork(actor, net)) {
            return ServiceResult.noPermission();
        }
        net.setAccessMode(net.getAccessMode().next());
        persistImmediatelyAsync();
        return ServiceResult.ok(
                "messages.flux-access-mode",
                "&a已將存取模式切換為 &f%mode%&a。",
                Map.of("%mode%", net.getAccessMode().label())
        );
    }

    public ServiceResult setNetworkPassword(Player actor, UUID networkId, String plainPassword) {
        FluxNetwork net = networksById.get(networkId);
        if (net == null) {
            return ServiceResult.fail("messages.flux-network-missing", "&c目標無線電力網路已不存在。");
        }
        if (!canManageNetwork(actor, net)) {
            return ServiceResult.noPermission();
        }
        String trimmed = (plainPassword != null) ? plainPassword.trim() : "";
        if (trimmed.length() < 3 || trimmed.length() > 32) {
            return ServiceResult.fail("messages.flux-password-length", "&c密碼長度須介於 3～32 字元。");
        }
        net.setPasswordHash(PasswordHasher.hash(trimmed));
        net.setAccessMode(FluxAccessMode.PASSWORD);
        persistImmediatelyAsync();
        return ServiceResult.ok("messages.flux-password-set", "&a已更新網路密碼並啟用「密碼保護」模式（採加鹽雜湊安全儲存）。");
    }

    public ServiceResult addAuthorizedMemberByName(Player actor, UUID networkId, String targetName) {
        FluxNetwork net = networksById.get(networkId);
        if (net == null) {
            return ServiceResult.fail("messages.flux-network-missing", "&c目標無線電力網路已不存在。");
        }
        if (!canManageNetwork(actor, net)) {
            return ServiceResult.noPermission();
        }
        String name = (targetName != null) ? targetName.trim() : "";
        if (name.isEmpty()) {
            return ServiceResult.fail("messages.player-not-found", "&c請輸入有效的玩家名稱。");
        }
        org.bukkit.OfflinePlayer resolved = com.kubryan.sfutilitybridge.input.InputValidator.resolveCachedOfflinePlayer(name);
        if (resolved == null) {
            return ServiceResult.fail("messages.player-not-found", "&c找不到曾上線過的玩家：" + name);
        }
        UUID targetUuid = resolved.getUniqueId();
        if (targetUuid.equals(net.getOwnerUuid())) {
            return ServiceResult.fail("messages.flux-member-self", "&7擁有者本身已具備完整權限。");
        }
        boolean added = net.addAuthorizedMember(targetUuid);
        if (!added) {
            return ServiceResult.fail("messages.flux-member-exists", "&e該玩家已在授權成員清單中。");
        }
        persistImmediatelyAsync();
        return ServiceResult.ok(
                "messages.flux-member-added",
                "&a已將 &f%player% &a加入網路授權成員清單。",
                Map.of("%player%", resolved.getName() != null ? resolved.getName() : name)
        );
    }

    public ServiceResult removeAuthorizedMember(Player actor, UUID networkId, UUID targetUuid) {
        FluxNetwork net = networksById.get(networkId);
        if (net == null) {
            return ServiceResult.fail("messages.flux-network-missing", "&c目標無線電力網路已不存在。");
        }
        if (!canManageNetwork(actor, net)) {
            return ServiceResult.noPermission();
        }
        if (net.removeAuthorizedMember(targetUuid)) {
            persistImmediatelyAsync();
            return ServiceResult.ok("messages.flux-member-removed", "&e已移除該成員之網路授權。");
        }
        return ServiceResult.fail("messages.flux-member-missing", "&7該玩家不在授權清單中。");
    }

    public ServiceResult deleteNetwork(Player actor, UUID networkId) {
        FluxNetwork net = networksById.get(networkId);
        if (net == null) {
            return ServiceResult.fail("messages.flux-network-missing", "&c目標無線電力網路已不存在。");
        }
        if (!canManageNetwork(actor, net)) {
            return ServiceResult.noPermission();
        }
        networksById.remove(networkId);
        energyNetOutputAccum.remove(networkId);
        for (FluxNode node : nodesByKey.values()) {
            if (networkId.equals(node.getNetworkId())) {
                node.setNetworkId(null);
                node.setLoopWarning(false);
                node.recordTickTransfer(0, resolveSfTicksPerSecond());
                pendingEnergyNetGrants.remove(node.getBlockKey());
                updateLoadedNodeBulb(node, false);
            }
        }
        persistImmediatelyAsync();
        return ServiceResult.ok(
                "messages.flux-network-deleted",
                "&c已刪除通量無線電力網路 &f%name% &c（殘餘緩衝電量已一併清空，所有節點已自動解綁）。",
                Map.of("%name%", net.getName())
        );
    }

    public ServiceResult toggleNodeEnabled(Player actor, FluxNode node) {
        if (node == null || node.getNodeType() == FluxNodeType.CONTROLLER) {
            return ServiceResult.fail("messages.internal-error", "&c找不到有效的通量節點。");
        }
        if (!canEditNode(actor, node)) {
            return ServiceResult.noPermission();
        }
        node.setEnabled(!node.isEnabled());
        if (!node.isEnabled()) {
            node.recordTickTransfer(0, resolveSfTicksPerSecond());
            pendingEnergyNetGrants.remove(node.getBlockKey());
            updateLoadedNodeBulb(node, false);
        }
        persistImmediatelyAsync();
        return ServiceResult.ok(
                "messages.flux-node-toggled",
                node.isEnabled() ? "&a已啟用此通量節點。" : "&e已暫停此通量節點。"
        );
    }

    public ServiceResult adjustNodePriority(Player actor, FluxNode node, int delta) {
        if (node == null || node.getNodeType() == FluxNodeType.CONTROLLER) {
            return ServiceResult.fail("messages.internal-error", "&c找不到有效的通量節點。");
        }
        if (!canEditNode(actor, node)) {
            return ServiceResult.noPermission();
        }
        node.setPriority(node.getPriority() + delta);
        persistImmediatelyAsync();
        return ServiceResult.ok(
                "messages.flux-node-priority",
                "&a已調整節點優先級為 &e%priority%&a。",
                Map.of("%priority%", String.valueOf(node.getPriority()))
        );
    }

    public ServiceResult cycleNodeTransferLimit(Player actor, FluxNode node) {
        if (node == null || node.getNodeType() == FluxNodeType.CONTROLLER) {
            return ServiceResult.fail("messages.internal-error", "&c找不到有效的通量節點。");
        }
        if (!canEditNode(actor, node)) {
            return ServiceResult.noPermission();
        }
        int next = FluxModels.nextTransferLimitPreset(node.getTransferLimit(), maxTransferPerTick);
        node.setTransferLimit(next);
        persistImmediatelyAsync();
        String label = next <= 0 ? ("伺服器封頂 (" + maxTransferPerTick + " J/tick)") : (next + " J/tick");
        return ServiceResult.ok(
                "messages.flux-node-limit-changed",
                "&a已切換單 tick 傳輸上限為 &b%limit%&a。",
                Map.of("%limit%", label)
        );
    }

    public ServiceResult renameNode(Player actor, FluxNode node, String rawLabel) {
        if (node == null) {
            return ServiceResult.fail("messages.internal-error", "&c找不到有效的通量節點。");
        }
        if (!canEditNode(actor, node)) {
            return ServiceResult.noPermission();
        }
        String clean = sanitizeName(rawLabel, 28);
        if (clean.isEmpty()) {
            return ServiceResult.fail("messages.flux-invalid-name", "&c節點名稱不可為空（最多 28 字）。");
        }
        node.setLabel(clean);
        persistImmediatelyAsync();
        return ServiceResult.ok("messages.flux-node-renamed", "&a已將節點重新命名為 &f%label%&a。", Map.of("%label%", clean));
    }

    public boolean canEditNode(Player player, FluxNode node) {
        if (player == null || node == null) {
            return false;
        }
        if (isAdmin(player)) {
            return true;
        }
        if (node.getNetworkId() != null) {
            FluxNetwork net = networksById.get(node.getNetworkId());
            if (net != null) {
                return canAccessNetwork(player, net);
            }
        }
        return player.getUniqueId().equals(node.getOwnerUuid());
    }

    private static String sanitizeName(String raw, int maxLen) {
        if (raw == null) {
            return "";
        }
        String stripped = raw.replace('§', '&').replaceAll("&[0-9a-fA-Fk-oK-OrR]", "").trim();
        if (stripped.length() > maxLen) {
            stripped = stripped.substring(0, maxLen).trim();
        }
        return stripped;
    }

    // ==================== Slimefun 統一電力調度迴圈 ====================

    private void tickFluxNetworks() {
        if (!enabled || !Bukkit.getPluginManager().isPluginEnabled("Slimefun")) {
            return;
        }
        sfTickCounter++;
        double sfTicksPerSec = resolveSfTicksPerSecond();

        // 1. 整理各網路所屬節點清單（O(N) 單次掃描）
        Map<UUID, List<FluxNode>> plugsByNet = new HashMap<>();
        Map<UUID, List<FluxNode>> pointsByNet = new HashMap<>();
        for (FluxNode node : nodesByKey.values()) {
            UUID netId = node.getNetworkId();
            if (netId == null) {
                node.recordTickTransfer(0, sfTicksPerSec);
                node.setLoopWarning(false);
                continue;
            }
            if (node.getNodeType() == FluxNodeType.PLUG) {
                plugsByNet.computeIfAbsent(netId, k -> new ArrayList<>()).add(node);
            } else if (node.getNodeType() == FluxNodeType.POINT) {
                pointsByNet.computeIfAbsent(netId, k -> new ArrayList<>()).add(node);
            }
        }

        // 先清除上個 tick 未被 EnergyNet 領走的殘餘預配額（不扣池，零損耗）
        pendingEnergyNetGrants.clear();
        // 防刷電守衛：每座無能源網之獨立發電機每個 sf-tick 最多被直抽呼叫 getGeneratedOutput 一次
        Set<String> polledStandaloneGenerators = new HashSet<>();

        // 2. 逐條網路執行收電（Plug）與分電（Point）
        for (FluxNetwork net : networksById.values()) {
            UUID netId = net.getNetworkId();
            List<FluxNode> plugs = plugsByNet.getOrDefault(netId, List.of());
            List<FluxNode> points = pointsByNet.getOrDefault(netId, List.of());

            // 結算上一個 tick EnergyNet 實際發放的輸出量
            AtomicLong prevEnOutput = energyNetOutputAccum.remove(netId);
            long enOutputCarried = (prevEnOutput != null) ? prevEnOutput.get() : 0L;

            NetworkRuntimeState state = evaluateRuntimeState(net);
            if (!state.isOperational()) {
                net.recordTickFlow(0L, 0L, sfTicksPerSec);
                for (FluxNode plug : plugs) {
                    plug.recordTickTransfer(0, sfTicksPerSec);
                    plug.setLoopWarning(false);
                    updateLoadedNodeBulb(plug, false);
                }
                for (FluxNode point : points) {
                    point.recordTickTransfer(0, sfTicksPerSec);
                    point.setLoopWarning(false);
                    updateLoadedNodeBulb(point, false);
                }
                continue;
            }

            // 標記哪些 EnergyNet 含有本網路的 Plug（防同網路回流迴路）
            Set<EnergyNet> plugEnergyNets = Collections.newSetFromMap(new IdentityHashMap<>());
            Map<EnergyNet, List<FluxNode>> sameNetPlugsInEnergyNet = new IdentityHashMap<>();

            // --- Phase A: Plug 收電（模式 A：能源網收電 / 模式 B：無調節器時 6 面直抽旁邊發電機＆電容） ---
            List<NodeRequest> plugOffers = new ArrayList<>();
            Map<String, LoadedPlugContext> loadedPlugMap = new HashMap<>();
            List<LoadedPlugContext> directPullPlugs = new ArrayList<>();

            for (FluxNode plug : plugs) {
                plug.setLoopWarning(false);
                if (!plug.isEnabled() || !isNodeChunkLoaded(plug)) {
                    plug.recordTickTransfer(0, sfTicksPerSec);
                    continue;
                }
                Location loc = toLoadedLocation(plug);
                if (loc == null) {
                    continue;
                }
                SlimefunItem sfItem = BlockStorage.check(loc);
                if (!(sfItem instanceof EnergyNetComponent plugComp) || !FluxModels.PLUG_ID.equals(sfItem.getId())) {
                    continue;
                }
                EnergyNet eNet = EnergyNet.getNetworkFromLocation(loc);
                int effLimit = FluxAllocationEngine.resolveEffectiveLimit(plug.getTransferLimit(), maxTransferPerTick);
                if (eNet != null) {
                    plugEnergyNets.add(eNet);
                    sameNetPlugsInEnergyNet.computeIfAbsent(eNet, k -> new ArrayList<>()).add(plug);
                    plug.setDirectChargeMode(false);
                    int charge = plugComp.getCharge(loc);
                    loadedPlugMap.put(plug.getBlockKey(), new LoadedPlugContext(plug, loc, plugComp, false, effLimit));
                    if (charge > 0 && effLimit > 0) {
                        plugOffers.add(new NodeRequest(plug.getBlockKey(), plug.getPriority(), charge, effLimit));
                    }
                } else if (allowAdjacentDirectCharge && effLimit > 0) {
                    plug.setDirectChargeMode(true);
                    LoadedPlugContext dCtx = new LoadedPlugContext(plug, loc, plugComp, true, effLimit);
                    directPullPlugs.add(dCtx);
                    // 若 Plug 自身快取尚有殘餘電量也納入優先收電
                    int selfCharge = plugComp.getCharge(loc);
                    if (selfCharge > 0) {
                        loadedPlugMap.put(plug.getBlockKey(), dCtx);
                        plugOffers.add(new NodeRequest(plug.getBlockKey(), plug.getPriority(), selfCharge, effLimit));
                    }
                } else {
                    plug.setDirectChargeMode(false);
                    plug.recordTickTransfer(0, sfTicksPerSec);
                    updateBulbLitState(loc.getBlock(), false);
                }
            }

            long remainingSpace = Math.max(0L, networkBufferCapacity - net.getBufferEnergy());
            Map<String, Integer> plugTakes = FluxAllocationEngine.allocateByPriority(plugOffers, remainingSpace);
            long tickInputTotal = 0L;
            Map<String, Integer> plugTransferredMap = new HashMap<>();
            for (LoadedPlugContext ctx : loadedPlugMap.values()) {
                int take = plugTakes.getOrDefault(ctx.node().getBlockKey(), 0);
                if (take > 0) {
                    ctx.component().removeCharge(ctx.location(), take);
                    net.setBufferEnergy(Math.min(networkBufferCapacity, net.getBufferEnergy() + take));
                    tickInputTotal += take;
                    plugTransferredMap.merge(ctx.node().getBlockKey(), take, Integer::sum);
                }
                if (!ctx.directMode()) {
                    ctx.node().recordTickTransfer(take, sfTicksPerSec);
                    updateBulbLitState(ctx.location().getBlock(), take > 0);
                }
            }

            // 模式 B：對無能源網之 Plug 按優先級 6 面直抽相鄰發電機（風車／水車／EcoPower／無盡太陽能＆反應爐）與電容
            if (!directPullPlugs.isEmpty()) {
                directPullPlugs.sort((a, b) -> Integer.compare(b.node().getPriority(), a.node().getPriority()));
                for (LoadedPlugContext ctx : directPullPlugs) {
                    int alreadyPulled = plugTransferredMap.getOrDefault(ctx.node().getBlockKey(), 0);
                    int nodeBudget = Math.max(0, ctx.effectiveLimit() - alreadyPulled);
                    long netSpace = Math.max(0L, networkBufferCapacity - net.getBufferEnergy());
                    int maxTake = (int) Math.min(nodeBudget, netSpace);
                    int directPulled = 0;
                    if (maxTake > 0) {
                        directPulled = pullFromAdjacentGenerators(
                                ctx.location().getBlock(),
                                maxTake,
                                polledStandaloneGenerators,
                                plugEnergyNets,
                                sameNetPlugsInEnergyNet,
                                ctx.node()
                        );
                        if (directPulled > 0) {
                            net.setBufferEnergy(Math.min(networkBufferCapacity, net.getBufferEnergy() + directPulled));
                            tickInputTotal += directPulled;
                        }
                    }
                    int totalNodePulled = alreadyPulled + directPulled;
                    ctx.node().recordTickTransfer(totalNodePulled, sfTicksPerSec);
                    updateBulbLitState(ctx.location().getBlock(), totalNodePulled > 0);
                }
            }

            // --- Phase B: Point 需求蒐集（模式 A：能源網 / 模式 B：單機 6 面直充） ---
            List<NodeRequest> pointDemands = new ArrayList<>();
            Map<String, LoadedPointContext> loadedPointMap = new HashMap<>();
            Map<EnergyNet, Long> remainingNetDemandMap = new IdentityHashMap<>();

            for (FluxNode point : points) {
                point.setLoopWarning(false);
                if (!point.isEnabled() || !isNodeChunkLoaded(point)) {
                    point.recordTickTransfer(0, sfTicksPerSec);
                    continue;
                }
                Location loc = toLoadedLocation(point);
                if (loc == null) {
                    continue;
                }
                SlimefunItem sfItem = BlockStorage.check(loc);
                if (sfItem == null || !FluxModels.POINT_ID.equals(sfItem.getId())) {
                    continue;
                }
                int effLimit = FluxAllocationEngine.resolveEffectiveLimit(point.getTransferLimit(), maxTransferPerTick);
                if (effLimit <= 0) {
                    point.recordTickTransfer(0, sfTicksPerSec);
                    updateBulbLitState(loc.getBlock(), false);
                    continue;
                }

                EnergyNet eNet = EnergyNet.getNetworkFromLocation(loc);
                if (eNet != null) {
                    // 防同網路回流迴路：同能源網同時存在同網路 Plug 與 Point → 暫停回流並標記警告
                    if (plugEnergyNets.contains(eNet)) {
                        point.setLoopWarning(true);
                        point.setDirectChargeMode(false);
                        point.recordTickTransfer(0, sfTicksPerSec);
                        updateBulbLitState(loc.getBlock(), false);
                        for (FluxNode conflictingPlug : sameNetPlugsInEnergyNet.getOrDefault(eNet, List.of())) {
                            conflictingPlug.setLoopWarning(true);
                        }
                        continue;
                    }

                    long netRemaining = remainingNetDemandMap.computeIfAbsent(eNet, this::computeSafeEnergyNetDemand);
                    int demand = (int) Math.min(effLimit, Math.max(0L, netRemaining));
                    if (demand > 0) {
                        remainingNetDemandMap.put(eNet, Math.max(0L, netRemaining - demand));
                        pointDemands.add(new NodeRequest(point.getBlockKey(), point.getPriority(), demand, effLimit));
                    } else {
                        point.recordTickTransfer(0, sfTicksPerSec);
                        updateBulbLitState(loc.getBlock(), false);
                    }
                    point.setDirectChargeMode(false);
                    loadedPointMap.put(point.getBlockKey(), new LoadedPointContext(point, loc, false, List.of()));
                } else if (allowAdjacentDirectCharge) {
                    // 防雙倍充電：若本 tick 才剛由 EnergyNet 供電，跳過單機直充
                    if (point.getLastServedEnergyNetTick() == sfTickCounter) {
                        continue;
                    }
                    List<AdjacentTarget> adjTargets = scanAdjacentDirectChargeTargets(loc.getBlock());
                    long totalDeficit = 0L;
                    for (AdjacentTarget t : adjTargets) {
                        totalDeficit += t.deficit();
                    }
                    int demand = (int) Math.min(effLimit, Math.max(0L, totalDeficit));
                    point.setDirectChargeMode(true);
                    if (demand > 0) {
                        pointDemands.add(new NodeRequest(point.getBlockKey(), point.getPriority(), demand, effLimit));
                    } else {
                        point.recordTickTransfer(0, sfTicksPerSec);
                        updateBulbLitState(loc.getBlock(), false);
                    }
                    loadedPointMap.put(point.getBlockKey(), new LoadedPointContext(point, loc, true, adjTargets));
                } else {
                    point.setDirectChargeMode(false);
                    point.recordTickTransfer(0, sfTicksPerSec);
                    updateBulbLitState(loc.getBlock(), false);
                }
            }

            Map<String, Integer> pointGrants = FluxAllocationEngine.allocateByPriority(pointDemands, net.getBufferEnergy());
            long directOutputTotal = 0L;

            for (LoadedPointContext ctx : loadedPointMap.values()) {
                int grant = pointGrants.getOrDefault(ctx.node().getBlockKey(), 0);
                if (grant <= 0) {
                    if (ctx.directMode()) {
                        ctx.node().recordTickTransfer(0, sfTicksPerSec);
                        updateBulbLitState(ctx.location().getBlock(), false);
                    }
                    continue;
                }
                if (ctx.directMode()) {
                    int remaining = (int) Math.min(grant, net.getBufferEnergy());
                    int sent = 0;
                    for (AdjacentTarget target : ctx.adjacentTargets()) {
                        if (remaining <= 0) {
                            break;
                        }
                        int liveDeficit = Math.max(0, target.component().getCapacity() - target.component().getCharge(target.location()));
                        int give = Math.min(remaining, liveDeficit);
                        if (give > 0) {
                            target.component().addCharge(target.location(), give);
                            remaining -= give;
                            sent += give;
                        }
                    }
                    if (sent > 0) {
                        net.setBufferEnergy(Math.max(0L, net.getBufferEnergy() - sent));
                        directOutputTotal += sent;
                    }
                    ctx.node().recordTickTransfer(sent, sfTicksPerSec);
                    updateBulbLitState(ctx.location().getBlock(), sent > 0);
                } else {
                    // EnergyNet 模式：暫存本 tick 預配額，待 EnergyNet 呼叫 getGeneratedOutput 時原子扣池
                    pendingEnergyNetGrants.put(ctx.node().getBlockKey(), grant);
                }
            }

            net.recordTickFlow(tickInputTotal, directOutputTotal + enOutputCarried, sfTicksPerSec);
        }
    }

    /**
     * 供 {@link FluxSlimefunRegistry} 之 {@code FluxPointBlock#getGeneratedOutput} 呼叫：
     * 原子領取本 tick 預配額並扣減網路緩衝池。
     */
    int consumeEnergyNetOutput(Location loc) {
        if (!enabled || loc == null || loc.getWorld() == null) {
            return 0;
        }
        String key = FluxModels.makeBlockKey(loc);
        FluxNode node = nodesByKey.get(key);
        if (node == null || node.getNodeType() != FluxNodeType.POINT || !node.isEnabled() || node.getNetworkId() == null) {
            return 0;
        }
        FluxNetwork net = networksById.get(node.getNetworkId());
        if (net == null || !evaluateRuntimeState(net).isOperational()) {
            node.recordTickTransfer(0, resolveSfTicksPerSecond());
            updateBulbLitState(loc.getBlock(), false);
            return 0;
        }
        node.setLastServedEnergyNetTick(sfTickCounter);
        node.setDirectChargeMode(false);

        Integer preAllocated = pendingEnergyNetGrants.remove(key);
        if (preAllocated == null || preAllocated <= 0) {
            node.recordTickTransfer(0, resolveSfTicksPerSecond());
            updateBulbLitState(loc.getBlock(), false);
            return 0;
        }
        int grant = (int) Math.min(preAllocated, net.getBufferEnergy());
        if (grant <= 0) {
            node.recordTickTransfer(0, resolveSfTicksPerSecond());
            updateBulbLitState(loc.getBlock(), false);
            return 0;
        }
        net.setBufferEnergy(Math.max(0L, net.getBufferEnergy() - grant));
        energyNetOutputAccum.computeIfAbsent(net.getNetworkId(), k -> new AtomicLong()).addAndGet(grant);
        node.recordTickTransfer(grant, resolveSfTicksPerSecond());
        updateBulbLitState(loc.getBlock(), true);
        return grant;
    }

    /**
     * 計算目標 Slimefun {@link EnergyNet} 的真實用電缺口，並強制排除所有 {@code SFU_FLUX_PLUG} 防迴路。
     */
    private long computeSafeEnergyNetDemand(EnergyNet eNet) {
        long demand = 0L;
        for (Map.Entry<Location, EnergyNetComponent> entry : eNet.getConsumers().entrySet()) {
            Location cLoc = entry.getKey();
            EnergyNetComponent comp = entry.getValue();
            if (cLoc == null || comp == null) {
                continue;
            }
            // 強制排除所有通量輸入點（防止跨網或同網 Plug 被算進需求造成空轉）
            SlimefunItem sf = BlockStorage.check(cLoc);
            if (sf != null && FluxModels.PLUG_ID.equals(sf.getId())) {
                continue;
            }
            int cap = comp.getCapacity();
            if (cap <= 0) {
                continue;
            }
            int charge = comp.getCharge(cLoc);
            if (charge < cap) {
                demand += (cap - charge);
            }
        }
        for (Map.Entry<Location, EnergyNetComponent> entry : eNet.getCapacitors().entrySet()) {
            Location cLoc = entry.getKey();
            EnergyNetComponent comp = entry.getValue();
            if (cLoc == null || comp == null) {
                continue;
            }
            int cap = comp.getCapacity();
            if (cap <= 0) {
                continue;
            }
            int charge = comp.getCharge(cLoc);
            if (charge < cap) {
                demand += (cap - charge);
            }
        }
        return demand;
    }

    /**
     * 通量輸入點（Plug）無能源調節器時之 6 面鄰接直抽邏輯：
     * <ul>
     *     <li>支援本服風車／水車（{@code SFU_WINDMILL_CORE} / {@code SFU_WATERWHEEL_CORE}）、EcoPower、InfinityExpansion 等所有 {@link EnergyNetProvider} 發電機與獨立電容。</li>
     *     <li>嚴格防刷電：僅於目標發電機本身無能源網（{@code EnergyNet == null}）且尚未於本 tick 被輪詢過（{@code polledStandaloneGenerators}）時呼叫 {@code getGeneratedOutput}，絕不雙倍發電。</li>
     *     <li>嚴格防空燒燃料：僅於外層確認無線網路緩衝尚有餘量（{@code maxTake > 0}）時才進入直抽，超出本 tick 上限之餘電回存至發電機自身電容。</li>
     * </ul>
     */
    private int pullFromAdjacentGenerators(
            Block plugBlock,
            int maxTake,
            Set<String> polledStandaloneGenerators,
            Set<EnergyNet> plugEnergyNets,
            Map<EnergyNet, List<FluxNode>> sameNetPlugsInEnergyNet,
            FluxNode plugNode
    ) {
        int remaining = maxTake;
        int totalPulled = 0;
        for (BlockFace face : SIX_FACES) {
            if (remaining <= 0) {
                break;
            }
            Block adj = plugBlock.getRelative(face);
            SlimefunItem sf = BlockStorage.check(adj);
            if (sf == null) {
                continue;
            }
            String id = sf.getId();
            if (FluxModels.PLUG_ID.equals(id) || FluxModels.POINT_ID.equals(id) || FluxModels.CONTROLLER_ID.equals(id)) {
                continue;
            }
            Location adjLoc = adj.getLocation();
            EnergyNet adjNet = EnergyNet.getNetworkFromLocation(adjLoc);
            if (adjNet != null) {
                // 若相鄰發電機／電容隸屬於某個 Slimefun 能源網，納入迴路檢查集合防跨一格回流
                plugEnergyNets.add(adjNet);
                sameNetPlugsInEnergyNet.computeIfAbsent(adjNet, k -> new ArrayList<>()).add(plugNode);
            }

            if (sf instanceof EnergyNetProvider provider) {
                // 1. 先抽取發電機自身快取電量
                if (provider.getCapacity() > 0) {
                    int stored = Math.max(0, provider.getCharge(adjLoc));
                    int takeStored = Math.min(remaining, stored);
                    if (takeStored > 0) {
                        provider.removeCharge(adjLoc, takeStored);
                        remaining -= takeStored;
                        totalPulled += takeStored;
                    }
                }
                // 2. 若該發電機未接能源調節器，且本 tick 尚未被其他 Plug 輪詢，安全直抽其即時發電輸出
                if (remaining > 0 && adjNet == null) {
                    String adjKey = FluxModels.makeBlockKey(adjLoc);
                    if (polledStandaloneGenerators.add(adjKey)) {
                        try {
                            me.mrCookieSlime.CSCoreLibPlugin.Configuration.Config data = BlockStorage.getLocationInfo(adjLoc);
                            if (data != null) {
                                int generated = Math.max(0, provider.getGeneratedOutput(adjLoc, data));
                                if (generated > 0) {
                                    int takeGen = Math.min(remaining, generated);
                                    remaining -= takeGen;
                                    totalPulled += takeGen;
                                    int leftover = generated - takeGen;
                                    if (leftover > 0 && provider.getCapacity() > 0) {
                                        provider.addCharge(adjLoc, leftover);
                                    }
                                }
                            }
                        } catch (Throwable ignored) {
                            // 防呆：個別擴充發電機若於獨立模式拋例外不中斷整體排程
                        }
                    }
                }
            } else if (sf instanceof EnergyNetComponent comp
                    && comp.getEnergyComponentType() == EnergyNetComponentType.CAPACITOR
                    && comp.getCapacity() > 0) {
                int stored = Math.max(0, comp.getCharge(adjLoc));
                int takeStored = Math.min(remaining, stored);
                if (takeStored > 0) {
                    comp.removeCharge(adjLoc, takeStored);
                    remaining -= takeStored;
                    totalPulled += takeStored;
                }
            }
        }
        return totalPulled;
    }

    private List<AdjacentTarget> scanAdjacentDirectChargeTargets(Block pointBlock) {
        List<AdjacentTarget> list = new ArrayList<>();
        for (BlockFace face : SIX_FACES) {
            Block adj = pointBlock.getRelative(face);
            SlimefunItem sf = BlockStorage.check(adj);
            if (sf == null) {
                continue;
            }
            String id = sf.getId();
            if (FluxModels.PLUG_ID.equals(id) || FluxModels.POINT_ID.equals(id) || FluxModels.CONTROLLER_ID.equals(id)) {
                continue;
            }
            if (!(sf instanceof EnergyNetComponent comp) || sf instanceof EnergyNetProvider) {
                continue;
            }
            EnergyNetComponentType type = comp.getEnergyComponentType();
            if (type == EnergyNetComponentType.NONE || type == EnergyNetComponentType.GENERATOR) {
                continue;
            }
            int cap = comp.getCapacity();
            if (cap <= 0) {
                continue;
            }
            Location adjLoc = adj.getLocation();
            int deficit = Math.max(0, cap - comp.getCharge(adjLoc));
            if (deficit > 0) {
                list.add(new AdjacentTarget(adjLoc, comp, deficit));
            }
        }
        return list;
    }

    private Location toLoadedLocation(FluxNode node) {
        World w = Bukkit.getWorld(node.getWorldName());
        if (w == null || !w.isChunkLoaded(node.getX() >> 4, node.getZ() >> 4)) {
            return null;
        }
        return new Location(w, node.getX(), node.getY(), node.getZ());
    }

    private void updateLoadedNodeBulb(FluxNode node, boolean lit) {
        Location loc = toLoadedLocation(node);
        if (loc != null) {
            updateBulbLitState(loc.getBlock(), lit);
        }
    }

    private static void updateBulbLitState(Block block, boolean lit) {
        if (block == null) {
            return;
        }
        BlockData data = block.getBlockData();
        if (data instanceof Lightable lightable && lightable.isLit() != lit) {
            lightable.setLit(lit);
            block.setBlockData(lightable, false);
        }
    }

    // ==================== 介面導流 ====================

    public void openBlockUi(Player player, Block block) {
        if (!canUseFluxBlock(player, block)) {
            return;
        }
        String key = FluxModels.makeBlockKey(block.getLocation());
        FluxNode node = nodesByKey.get(key);
        if (node == null) {
            // 若為舊資料或意外遺失登錄，自動依 Slimefun ID 補建節點記錄
            SlimefunItem sf = BlockStorage.check(block);
            if (sf == null) {
                return;
            }
            FluxNodeType type = switch (sf.getId()) {
                case FluxModels.CONTROLLER_ID -> FluxNodeType.CONTROLLER;
                case FluxModels.PLUG_ID -> FluxNodeType.PLUG;
                case FluxModels.POINT_ID -> FluxNodeType.POINT;
                default -> null;
            };
            if (type == null) {
                return;
            }
            node = registerPlacedNode(player, block, type);
        }

        if (InputValidator.isBedrockPlayer(player) && plugin.getBedrockFormManager() != null) {
            boolean opened = (node.getNodeType() == FluxNodeType.CONTROLLER)
                    ? plugin.getBedrockFormManager().openFluxControllerForm(player, node.getBlockKey())
                    : plugin.getBedrockFormManager().openFluxNodeForm(player, node.getBlockKey());
            if (opened) {
                return;
            }
        }

        if (node.getNodeType() == FluxNodeType.CONTROLLER) {
            new FluxControllerMenu(plugin, player, node.getBlockKey(), FluxControllerMenu.Tab.OVERVIEW, 0).open();
        } else {
            new FluxNodeMenu(plugin, player, node.getBlockKey()).open();
        }
    }

    public void openRemoteOverview(Player player) {
        if (!enabled) {
            BaseMenu.sendConfigMessage(plugin, player, "messages.feature-not-enabled", "&e通量無線電力網路目前已停用。");
            return;
        }
        if (InputValidator.isBedrockPlayer(player) && plugin.getBedrockFormManager() != null) {
            if (plugin.getBedrockFormManager().openFluxRemoteOverviewForm(player)) {
                return;
            }
        }
        new FluxRemoteMenu(plugin, player, null, 0).open();
    }

    // ==================== 爆炸與活塞保護監聽 ====================

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPistonExtend(BlockPistonExtendEvent event) {
        for (Block block : event.getBlocks()) {
            if (nodesByKey.containsKey(FluxModels.makeBlockKey(block.getLocation()))) {
                event.setCancelled(true);
                return;
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPistonRetract(BlockPistonRetractEvent event) {
        for (Block block : event.getBlocks()) {
            if (nodesByKey.containsKey(FluxModels.makeBlockKey(block.getLocation()))) {
                event.setCancelled(true);
                return;
            }
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onEntityExplode(EntityExplodeEvent event) {
        for (Block block : event.blockList()) {
            if (nodesByKey.containsKey(FluxModels.makeBlockKey(block.getLocation()))) {
                unregisterBrokenNode(block, null);
            }
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBlockExplode(BlockExplodeEvent event) {
        for (Block block : event.blockList()) {
            if (nodesByKey.containsKey(FluxModels.makeBlockKey(block.getLocation()))) {
                unregisterBrokenNode(block, null);
            }
        }
    }

    // ==================== 內部 Context Record ====================

    private record LoadedPlugContext(
            FluxNode node,
            Location location,
            EnergyNetComponent component,
            boolean directMode,
            int effectiveLimit
    ) {
    }

    private record AdjacentTarget(Location location, EnergyNetComponent component, int deficit) {
    }

    private record LoadedPointContext(
            FluxNode node,
            Location location,
            boolean directMode,
            List<AdjacentTarget> adjacentTargets
    ) {
    }
}
