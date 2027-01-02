package com.kubryan.sfutilitybridge.cableway;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.cableway.CablewayModels.AccessPolicy;
import com.kubryan.sfutilitybridge.cableway.CablewayModels.CablewayLine;
import com.kubryan.sfutilitybridge.cableway.CablewayModels.CablewayNode;
import com.kubryan.sfutilitybridge.cableway.CablewayModels.CargoPhase;
import com.kubryan.sfutilitybridge.cableway.CablewayModels.CargoRuntime;
import com.kubryan.sfutilitybridge.cableway.CablewayModels.DispatchMode;
import com.kubryan.sfutilitybridge.cableway.CablewayModels.NodeType;
import com.kubryan.sfutilitybridge.cableway.CablewayModels.PassengerCarPhase;
import com.kubryan.sfutilitybridge.cableway.CablewayModels.PassengerRuntime;
import com.kubryan.sfutilitybridge.cableway.CablewayModels.PendingSafeReturn;
import com.kubryan.sfutilitybridge.cableway.CablewaySplineMath.SplineSample;
import com.kubryan.sfutilitybridge.cableway.CablewaySplineMath.TravelPlan;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import com.kubryan.sfutilitybridge.land.Claim;
import com.kubryan.sfutilitybridge.land.ClaimManager;
import com.kubryan.sfutilitybridge.land.LandFlag;
import com.kubryan.sfutilitybridge.module.BridgeModule;
import com.kubryan.sfutilitybridge.storage.StorageNetworkManager;
import com.kubryan.sfutilitybridge.storage.StorageNodeType;
import io.github.thebusybiscuit.slimefun4.api.items.SlimefunItem;
import io.github.thebusybiscuit.slimefun4.core.attributes.EnergyNetComponent;
import me.mrCookieSlime.Slimefun.api.BlockStorage;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.Container;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDismountEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerArmorStandManipulateEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerInteractAtEntityEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitTask;
import org.jetbrains.annotations.Nullable;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 空中纜車與觀光交通網（Aerial Cableway）核心管理器（{@link BridgeModule} id = {@code "cableway"}）：
 * <ul>
 *     <li>1～4 人觀光纜車共乘（4 套外觀、按需叫車／循環班車、免電基礎＋接電 2× 超頻、MusicModule 路線 BGM、Title/ActionBar 報站）。</li>
 *     <li>27 格貨運吊籃虛擬軌道推進（中途 0 區塊加載、起飛預扣單趟電費、端點區塊載入才裝卸並自動對接箱子與簡易儲物網路）。</li>
 *     <li>防誤跳安全網（連按兩次 Shift 下車附贈 12 秒緩降；半空斷線自動記錄並於下次登入送回出發月台）。</li>
 *     <li>全非持久化展示實體（{@code setPersistent(false)} + 無人自動回收），零孤兒幽靈實體。</li>
 * </ul>
 */
public final class CablewayManager implements Listener, BridgeModule {

    private static final double PASSENGER_ACTIVE_RADIUS_SQ = 64.0 * 64.0;
    private static final double CARGO_RENDER_RADIUS_SQ = 48.0 * 48.0;
    private static final int BOARDING_COUNTDOWN_TICKS = 60;     // 3 秒發車倒數
    private static final int SHUTTLE_STOP_WAIT_TICKS = 160;     // 循環班車進站停靠 8 秒
    private static final long DISMOUNT_CONFIRM_WINDOW_MS = 2500L;
    private static final BlockFace[] ALL_FACES = {
            BlockFace.NORTH, BlockFace.SOUTH, BlockFace.EAST, BlockFace.WEST, BlockFace.UP, BlockFace.DOWN
    };

    private final SFUtilityBridge plugin;
    private final CablewayRepository repository;
    private final CablewaySlimefunRegistry slimefunRegistry;
    private final CablewayWireRenderer wireRenderer;
    private final CablewayGondolaRenderer gondolaRenderer;

    private final Map<UUID, CablewayLine> lines = new ConcurrentHashMap<>();
    private final Map<String, UUID> nodeToLineIndex = new ConcurrentHashMap<>();
    private final Map<String, UUID> panelToLineIndex = new ConcurrentHashMap<>();
    private final Map<UUID, PendingSafeReturn> pendingSafeReturns = new ConcurrentHashMap<>();

    /** 玩家目前正在搭乘的路線 UUID（供 MusicModule 觀光 BGM 與防誤跳查詢） */
    private final Map<UUID, UUID> ridingPlayerToLine = new ConcurrentHashMap<>();
    /** 玩家半空首按 Shift 的確認時限（ms） */
    private final Map<UUID, Long> dismountConfirmUntil = new ConcurrentHashMap<>();
    /** 程式化主動下客／換主題／傳送期間的防誤跳旁路名單 */
    private final java.util.Set<UUID> programmaticEjects = ConcurrentHashMap.newKeySet();
    /** 玩家手持連接器正在規劃的草稿節點清單 */
    private final Map<UUID, List<CablewayNode>> linkerDrafts = new ConcurrentHashMap<>();

    private volatile boolean enabled = true;
    private volatile int maxSpanBlocks = 96;
    private volatile int maxNodesPerLine = 20;
    private volatile int maxLinesPerPlayer = 6;
    private volatile double baseSpeedBlocksPerSec = 8.0;
    private volatile double overclockMultiplier = 2.0;
    private volatile int passengerOverclockEnergyPerSec = 40;

    private BukkitTask mainTickTask;
    private long tickCounter = 0L;

    public CablewayManager(SFUtilityBridge plugin) {
        this.plugin = plugin;
        NamespacedKey entityTagKey = new NamespacedKey(plugin, "sfu_cableway_entity");
        NamespacedKey seatLineKey = new NamespacedKey(plugin, "sfu_cableway_seat_line");
        NamespacedKey cargoLineKey = new NamespacedKey(plugin, "sfu_cableway_cargo_line");
        this.repository = new CablewayRepository(plugin, plugin.getDatabaseManager());
        this.slimefunRegistry = new CablewaySlimefunRegistry(plugin, this);
        this.wireRenderer = new CablewayWireRenderer(plugin, entityTagKey);
        this.gondolaRenderer = new CablewayGondolaRenderer(plugin, entityTagKey, seatLineKey, cargoLineKey);
        this.gondolaRenderer.setProgrammaticEjectHooks(programmaticEjects::add, programmaticEjects::remove);
        reload();
    }

    @Override
    public String id() { return "cableway"; }

    @Override
    public String displayName() { return "空中纜車與觀光交通網"; }

    public void initializeDatabase() {
        repository.initialize();
        var loaded = repository.loadAllSync();
        lines.clear();
        nodeToLineIndex.clear();
        panelToLineIndex.clear();
        pendingSafeReturns.clear();

        for (CablewayLine l : loaded.lines()) {
            registerLineIndexes(l);
        }
        pendingSafeReturns.putAll(loaded.pendingReturns());
        plugin.getLogger().info("[Cableway] 已載入 " + lines.size() + " 條空中纜車路線。");
    }

    public void registerSlimefunItems() {
        slimefunRegistry.register();
    }

    @Override
    public void reload() {
        var cfg = plugin.getConfig();
        boolean wasEnabled = this.enabled;
        this.enabled = cfg.getBoolean("cableway.enabled", true);
        this.maxSpanBlocks = Math.clamp(cfg.getInt("cableway.max-span-blocks", 96), 16, 160);
        this.maxNodesPerLine = Math.clamp(cfg.getInt("cableway.max-nodes-per-line", 20), 2, 40);
        this.maxLinesPerPlayer = Math.clamp(cfg.getInt("cableway.max-lines-per-player", 6), 1, 30);
        this.baseSpeedBlocksPerSec = Math.clamp(cfg.getDouble("cableway.base-speed-blocks-per-sec", 8.0), 2.0, 20.0);
        this.overclockMultiplier = Math.clamp(cfg.getDouble("cableway.overclock-multiplier", 2.0), 1.2, 3.0);
        this.passengerOverclockEnergyPerSec = Math.max(0, cfg.getInt("cableway.passenger-overclock-energy-per-sec", 40));

        if (!this.enabled) {
            stop();
            for (CablewayLine l : lines.values()) {
                ejectAllPassengersSafely(l);
            }
            gondolaRenderer.despawnAll();
            wireRenderer.clearAll();
        } else if (!wasEnabled || (mainTickTask == null && plugin.isEnabled() && !lines.isEmpty())) {
            start();
        }
    }

    public void start() {
        stop();
        if (!enabled) return;
        wireRenderer.sweepTaggedEntitiesInAllWorlds();
        for (CablewayLine l : lines.values()) {
            wireRenderer.ensureWiresForLoadedChunks(l);
        }
        this.mainTickTask = Bukkit.getScheduler().runTaskTimer(plugin, this::tickAll, 10L, 1L);
    }

    public void stop() {
        if (this.mainTickTask != null) {
            this.mainTickTask.cancel();
            this.mainTickTask = null;
        }
    }

    public void shutdown() {
        stop();
        // 關服前先安全將所有仍在乘車的玩家放回出發月台
        for (Map.Entry<UUID, UUID> e : new ArrayList<>(ridingPlayerToLine.entrySet())) {
            Player p = Bukkit.getPlayer(e.getKey());
            CablewayLine line = lines.get(e.getValue());
            if (p != null && p.isOnline() && line != null) {
                Location safe = resolveSafeLandingLocation(line, line.passengerRuntime().currentStationNodeIndex());
                gondolaRenderer.ejectPlayer(line.lineId(), p);
                if (safe != null) {
                    p.teleport(safe);
                }
            }
        }
        ridingPlayerToLine.clear();
        gondolaRenderer.despawnAll();
        wireRenderer.clearAll();
        repository.saveAllSync(lines.values(), pendingSafeReturns);
    }

    public boolean isFeatureEnabled() { return enabled; }
    public int getMaxSpanBlocks() { return maxSpanBlocks; }
    public int getMaxNodesPerLine() { return maxNodesPerLine; }
    public double getBaseSpeed() { return baseSpeedBlocksPerSec; }
    public double getOverclockSpeed() { return baseSpeedBlocksPerSec * overclockMultiplier; }
    public CablewaySlimefunRegistry slimefunRegistry() { return slimefunRegistry; }

    public Collection<CablewayLine> getAllLines() { return lines.values(); }
    public @Nullable CablewayLine getLine(UUID id) { return lines.get(id); }

    public @Nullable CablewayLine getLineByBlock(Block block) {
        if (block == null) return null;
        String key = CablewayModels.toBlockKey(block.getWorld().getName(), block.getX(), block.getY(), block.getZ());
        UUID id = nodeToLineIndex.get(key);
        if (id == null) {
            id = panelToLineIndex.get(key);
        }
        return (id != null) ? lines.get(id) : null;
    }

    public int resolveStationNodeIndexForBlock(CablewayLine line, Block block) {
        String key = CablewayModels.toBlockKey(block.getWorld().getName(), block.getX(), block.getY(), block.getZ());
        int idx = line.indexOfBlockKey(key);
        if (idx >= 0) return idx;
        Integer linked = line.linkedCallPanels().get(key);
        return (linked != null) ? linked : line.firstStationIndex();
    }

    public @Nullable CablewayLine getRidingLine(Player player) {
        if (player == null) return null;
        UUID id = ridingPlayerToLine.get(player.getUniqueId());
        return (id != null) ? lines.get(id) : null;
    }

    public boolean isCablewayEntity(@Nullable Entity entity) {
        return gondolaRenderer.isCablewayEntity(entity);
    }

    /**
     * 領地保護放行判定：公開／小隊路線的車站核心與月台候車終端允許具搭乘權限訪客直接右鍵叫車／登車。
     * （蹲下右鍵或手持連接器／車廂掛載仍維持原本領地權限保護）
     */
    public boolean shouldBypassLandUseProtection(Block block, Player player) {
        if (!enabled || block == null || player == null || player.isSneaking()) {
            return false;
        }
        SlimefunItem heldSf = SlimefunItem.getByItem(player.getInventory().getItemInMainHand());
        if (heldSf != null) {
            String hid = heldSf.getId();
            if (CablewayModels.LINKER_ID.equals(hid)
                    || CablewayModels.GONDOLA_ITEM_ID.equals(hid)
                    || CablewayModels.CARGO_BASKET_ITEM_ID.equals(hid)) {
                return false;
            }
        }
        CablewayLine line = getLineByBlock(block);
        if (line == null) {
            return false;
        }
        SlimefunItem blockSf = BlockStorage.check(block);
        if (blockSf == null) {
            return false;
        }
        String bid = blockSf.getId();
        if (!CablewayModels.STATION_ID.equals(bid) && !CablewayModels.CALL_PANEL_ID.equals(bid)) {
            return false;
        }
        return canRideLine(player, line);
    }

    /**
     * 破壞權限防護：防止非站主或非管理員在野外挖掉別人的纜車站或中繼纜柱並盜領退還的車廂與鋼索。
     */
    public boolean canBreakCablewayBlock(Player player, Block block) {
        if (player == null || block == null) return true;
        CablewayLine line = getLineByBlock(block);
        if (line == null) {
            return true;
        }
        if (canManageLine(player, line)) {
            return true;
        }
        player.sendMessage(BaseMenu.colorizeItemText("&c[空中纜車] 只有此路線的建立者或管理員可以拆除路線節點或候車終端。"));
        return false;
    }

    private boolean canBuildAt(Player player, Block block) {
        if (player == null || block == null) return false;
        if (player.isOp() || player.hasPermission("sfutilitybridge.admin")) return true;
        ClaimManager cm = plugin.getClaimManager();
        if (cm != null && cm.settings().isEnabled()) {
            Claim claim = cm.getClaimAt(block.getLocation());
            if (claim != null && !cm.flagResolver().isAllowed(player, claim, LandFlag.BUILD)) {
                player.sendMessage(BaseMenu.colorizeItemText("&c[空中纜車] 你在此領地沒有建築權限，無法串聯或綁定此處的纜車設備。"));
                return false;
            }
        }
        return true;
    }

    public int cleanupOrphanEntities() {
        gondolaRenderer.despawnAll();
        wireRenderer.clearAll();
        int swept = wireRenderer.sweepTaggedEntitiesInAllWorlds();
        for (CablewayLine l : lines.values()) {
            wireRenderer.ensureWiresForLoadedChunks(l);
        }
        return swept;
    }

    // =========================================================================
    // 連接器架設路線、綁定候車終端與掛載車廂
    // =========================================================================

    public void handleLinkerClear(Player player) {
        if (linkerDrafts.remove(player.getUniqueId()) != null) {
            player.playSound(player.getLocation(), Sound.BLOCK_STONE_BUTTON_CLICK_OFF, 0.7f, 1.0f);
            player.sendMessage(BaseMenu.colorizeItemText("&e[空中纜車] 已清空目前連接器的架設選取草稿。"));
        } else {
            player.sendMessage(BaseMenu.colorizeItemText(
                    "&b[空中纜車連接器] &7依序右鍵「車站核心 → 中繼纜柱 → 終點車站」，最後對終點站&f蹲下+右鍵&7完成架線；"
                            + "若要綁定「月台候車終端」，先右鍵頭頂車站核心，再右鍵月台上的候車終端即可！"
            ));
        }
    }

    public void handleLinkerClickNode(Player player, Block block, NodeType type) {
        if (!enabled) {
            player.sendMessage(BaseMenu.colorizeItemText("&e[空中纜車] 此功能目前尚未啟用。"));
            return;
        }
        if (!canBuildAt(player, block)) {
            return;
        }
        String blockKey = CablewayModels.toBlockKey(block.getWorld().getName(), block.getX(), block.getY(), block.getZ());
        if (nodeToLineIndex.containsKey(blockKey)) {
            CablewayLine existing = lines.get(nodeToLineIndex.get(blockKey));
            // 允許從單一已建路線車站開始綁定月台候車終端
            if (type == NodeType.STATION && existing != null && canManageLine(player, existing)) {
                int idx = existing.indexOfBlockKey(blockKey);
                if (idx >= 0) {
                    List<CablewayNode> single = new ArrayList<>();
                    single.add(existing.nodes().get(idx));
                    linkerDrafts.put(player.getUniqueId(), single);
                    player.playSound(block.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 0.8f, 1.4f);
                    player.sendMessage(BaseMenu.colorizeItemText(
                            "&b[空中纜車] &a已選取車站「&f" + existing.nodes().get(idx).stationName()
                                    + "&a」— 現在去右鍵月台上的「&e月台候車終端&a」即可完成綁定！"
                    ));
                    return;
                }
            }
            player.sendMessage(BaseMenu.colorizeItemText("&e[空中纜車] 此節點已屬於既有路線，如需重建請先於車站控制台拆除原路線。"));
            return;
        }

        List<CablewayNode> draft = linkerDrafts.computeIfAbsent(player.getUniqueId(), k -> new ArrayList<>());

        // 若草稿第一個是既有路線的車站（剛用來綁面板），重新開新草稿
        if (!draft.isEmpty() && nodeToLineIndex.containsKey(draft.get(0).blockKey())) {
            draft.clear();
        }

        if (draft.isEmpty()) {
            if (type != NodeType.STATION) {
                player.sendMessage(BaseMenu.colorizeItemText("&e[空中纜車] 架設新路線請先右鍵第 1 座「纜車車站驅動核心」作為起點！"));
                return;
            }
            draft.add(new CablewayNode(block.getWorld().getName(), block.getX(), block.getY(), block.getZ(), NodeType.STATION, "起點站"));
            player.playSound(block.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 0.8f, 1.2f);
            player.sendMessage(BaseMenu.colorizeItemText(
                    "&b[空中纜車] &a已標記起點車站！&7接著依序右鍵中繼纜柱與車站，最後對終點站&f蹲下+右鍵&7完成架設。"
            ));
            return;
        }

        // 檢查跨世界、重複點與環線閉合
        CablewayNode first = draft.get(0);
        if (!first.worldName().equals(block.getWorld().getName())) {
            player.sendMessage(BaseMenu.colorizeItemText("&c[空中纜車] 所有車站與纜柱必須位於同一個世界！"));
            return;
        }

        boolean closingLoop = (first.blockKey().equals(blockKey) && draft.size() >= 3);
        CablewayNode last = draft.get(draft.size() - 1);
        CablewayNode nextNode = closingLoop
                ? first
                : new CablewayNode(
                        block.getWorld().getName(), block.getX(), block.getY(), block.getZ(),
                        type, type == NodeType.STATION ? ("車站 #" + (draft.size() + 1)) : "纜柱"
                );

        double span = CablewaySplineMath.straightDistance(last, nextNode);
        if (span < 3.0) {
            player.sendMessage(BaseMenu.colorizeItemText("&e[空中纜車] 兩個節點距離過近（至少需相距 3 格）。"));
            return;
        }
        if (span > maxSpanBlocks) {
            player.sendMessage(BaseMenu.colorizeItemText(
                    "&c[空中纜車] 單段跨距過長（" + Math.round(span) + " 格 > 上限 " + maxSpanBlocks + " 格），請在中間增設「空中纜柱節點」！"
            ));
            return;
        }

        boolean addedNextNode = false;
        if (!closingLoop) {
            for (CablewayNode existing : draft) {
                if (existing.blockKey().equals(blockKey)) {
                    player.sendMessage(BaseMenu.colorizeItemText("&e[空中纜車] 這個節點已在選取清單中。"));
                    return;
                }
            }
            if (draft.size() >= maxNodesPerLine) {
                player.sendMessage(BaseMenu.colorizeItemText("&c[空中纜車] 單條路線最多 " + maxNodesPerLine + " 個節點。"));
                return;
            }
            draft.add(nextNode);
            addedNextNode = true;
        }

        if (player.isSneaking() || closingLoop) {
            if (!finalizeDraftLine(player, draft, closingLoop) && addedNextNode && !draft.isEmpty()) {
                draft.remove(draft.size() - 1);
            }
        } else {
            player.playSound(block.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 0.8f, 1.35f);
            double totalLen = CablewaySplineMath.computeTotalArcLength(draft, false, CablewayModels.CableStyle.CATENARY);
            int coils = CablewaySplineMath.computeRequiredCoils(totalLen, CablewayModels.BLOCKS_PER_COIL);
            player.sendMessage(BaseMenu.colorizeItemText(
                    "&b[空中纜車] &a已串接第 &f" + draft.size() + " &a個節點（" + type.label()
                            + "，本段 " + Math.round(span) + "m，目前總長 " + Math.round(totalLen)
                            + "m，需鋼索捲軸 &e" + coils + " 捲&a）"
                            + (type == NodeType.STATION ? " &8｜ 蹲下+右鍵下一站或此站即可完成建線" : "")
            ));
        }
    }

    public void handleLinkerBindCallPanel(Player player, Block panelBlock) {
        if (!canBuildAt(player, panelBlock)) {
            return;
        }
        List<CablewayNode> draft = linkerDrafts.get(player.getUniqueId());
        if (draft == null || draft.isEmpty()) {
            player.sendMessage(BaseMenu.colorizeItemText("&e[空中纜車] 請先手持連接器右鍵頭頂的「車站核心」，再回來右鍵這座月台候車終端進行綁定！"));
            return;
        }
        CablewayNode stationNode = draft.get(0);
        UUID lineId = nodeToLineIndex.get(stationNode.blockKey());
        if (lineId == null) {
            player.sendMessage(BaseMenu.colorizeItemText("&e[空中纜車] 請先將車站與另一端站點完成架線，再綁定月台候車終端。"));
            return;
        }
        CablewayLine line = lines.get(lineId);
        if (line == null || !canManageLine(player, line)) {
            player.sendMessage(BaseMenu.colorizeItemText("&c[空中纜車] 你沒有權限綁定這條路線的候車終端。"));
            return;
        }
        int nodeIdx = line.indexOfBlockKey(stationNode.blockKey());
        if (nodeIdx < 0 || line.nodes().get(nodeIdx).type() != NodeType.STATION) {
            player.sendMessage(BaseMenu.colorizeItemText("&e[空中纜車] 候車終端只能綁定至「停靠車站」，無法綁定至中繼纜柱。"));
            return;
        }
        double dist = Math.sqrt(
                Math.pow(panelBlock.getX() - stationNode.x(), 2)
                        + Math.pow(panelBlock.getY() - stationNode.y(), 2)
                        + Math.pow(panelBlock.getZ() - stationNode.z(), 2)
        );
        if (dist > 24.0) {
            player.sendMessage(BaseMenu.colorizeItemText("&c[空中纜車] 月台候車終端距離車站核心不可超過 24 格（目前 " + Math.round(dist) + " 格）。"));
            return;
        }

        String panelKey = CablewayModels.toBlockKey(panelBlock.getWorld().getName(), panelBlock.getX(), panelBlock.getY(), panelBlock.getZ());
        // 若先前已綁定別條線，先解除舊索引
        UUID oldLineId = panelToLineIndex.remove(panelKey);
        if (oldLineId != null && lines.containsKey(oldLineId)) {
            lines.get(oldLineId).linkedCallPanels().remove(panelKey);
            lines.get(oldLineId).markDirty();
        }
        line.linkedCallPanels().put(panelKey, nodeIdx);
        line.markDirty();
        panelToLineIndex.put(panelKey, line.lineId());
        linkerDrafts.remove(player.getUniqueId());
        saveAllAsync();

        player.playSound(panelBlock.getLocation(), Sound.BLOCK_AMETHYST_BLOCK_CHIME, 0.9f, 1.3f);
        player.sendMessage(BaseMenu.colorizeItemText(
                "&b[空中纜車] &a已將此月台候車終端綁定至「&f" + line.name() + " · " + line.nodes().get(nodeIdx).stationName()
                        + "&a」！站上月台右鍵此終端即可叫車、上車與開啟控制台。"
        ));
    }

    private boolean finalizeDraftLine(Player player, List<CablewayNode> draft, boolean loop) {
        long stationCount = draft.stream().filter(n -> n.type() == NodeType.STATION).count();
        if (stationCount < 2) {
            player.sendMessage(BaseMenu.colorizeItemText("&c[空中纜車] 一條路線至少需要 2 座停靠車站！"));
            return false;
        }
        if (!loop && draft.get(draft.size() - 1).type() != NodeType.STATION) {
            player.sendMessage(BaseMenu.colorizeItemText("&c[空中纜車] 非環狀路線的終點必須是「纜車車站核心」！"));
            return false;
        }

        boolean bypassLimits = player.isOp() || player.hasPermission("sfutilitybridge.admin");
        if (!bypassLimits && countOwnedLines(player.getUniqueId()) >= maxLinesPerPlayer) {
            player.sendMessage(BaseMenu.colorizeItemText("&c[空中纜車] 你已達個人路線建立上限（最多 " + maxLinesPerPlayer + " 條）。"));
            return false;
        }

        double totalLen = CablewaySplineMath.computeTotalArcLength(draft, loop, CablewayModels.CableStyle.CATENARY);
        int requiredCoils = CablewaySplineMath.computeRequiredCoils(totalLen, CablewayModels.BLOCKS_PER_COIL);
        boolean consumeItems = player.getGameMode() != GameMode.CREATIVE;
        if (consumeItems && countSlimefunItem(player, CablewayModels.CABLE_COIL_ID) < requiredCoils) {
            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
            player.sendMessage(BaseMenu.colorizeItemText(
                    "&c[空中纜車] 高張力鋼索捲軸不足！本路線總長 &f" + Math.round(totalLen)
                            + "m&c，需要 &e" + requiredCoils + " 捲&c（目前背包僅 "
                            + countSlimefunItem(player, CablewayModels.CABLE_COIL_ID) + " 捲）。"
            ));
            return false;
        }

        if (consumeItems) {
            consumeSlimefunItem(player, CablewayModels.CABLE_COIL_ID, requiredCoils);
        }

        String defaultName = player.getName() + " 的觀光纜車線";
        CablewayLine line = new CablewayLine(
                UUID.randomUUID(),
                defaultName,
                player.getUniqueId(),
                draft.get(0).worldName(),
                draft
        );
        line.setLoop(loop);
        line.setCoilsSpent(consumeItems ? requiredCoils : 0);
        registerLineIndexes(line);
        linkerDrafts.remove(player.getUniqueId());
        wireRenderer.rebuildWire(line);
        saveAllAsync();

        player.playSound(player.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.7f, 1.2f);
        player.sendMessage(BaseMenu.colorizeItemText(
                "&b&l[空中纜車] &a成功架設路線「&f" + line.name() + "&a」（"
                        + (loop ? "閉合環線" : "雙向往返") + "｜總長 " + Math.round(totalLen)
                        + "m｜消耗鋼索 " + requiredCoils + " 捲）！"
        ));
        player.sendMessage(BaseMenu.colorizeItemText(
                "&7提示：手持「&b觀光纜車車廂&7」或「&6貨運吊籃車廂&7」右鍵車站即可掛載發車！"
        ));
        return true;
    }

    public void handleStationOrPanelInteract(Player player, Block block) {
        if (!enabled) {
            player.sendMessage(BaseMenu.colorizeItemText("&e[空中纜車] 此功能目前尚未啟用。"));
            return;
        }
        ItemStack held = player.getInventory().getItemInMainHand();
        SlimefunItem heldSf = SlimefunItem.getByItem(held);

        // 1. 手持纜線連接器 → 進入串聯／綁定流程
        if (heldSf != null && CablewayModels.LINKER_ID.equals(heldSf.getId())) {
            SlimefunItem clickedSf = BlockStorage.check(block);
            if (clickedSf != null) {
                if (CablewayModels.STATION_ID.equals(clickedSf.getId())) {
                    handleLinkerClickNode(player, block, NodeType.STATION);
                } else if (CablewayModels.PYLON_ID.equals(clickedSf.getId())) {
                    handleLinkerClickNode(player, block, NodeType.PYLON);
                } else if (CablewayModels.CALL_PANEL_ID.equals(clickedSf.getId())) {
                    handleLinkerBindCallPanel(player, block);
                }
            }
            return;
        }

        CablewayLine line = getLineByBlock(block);
        if (line == null) {
            player.sendMessage(BaseMenu.colorizeItemText(
                    "&e[空中纜車] 此方塊尚未加入任何路線，請手持「&b纜線架設連接器&e」串聯車站與纜柱（或將候車終端綁定至上方車站）。"
            ));
            return;
        }

        // 2. 手持「觀光車廂」或「貨運吊籃」右鍵直接一鍵掛載
        if (heldSf != null && CablewayModels.GONDOLA_ITEM_ID.equals(heldSf.getId())) {
            mountPassengerCarFromHand(player, line, true);
            return;
        }
        if (heldSf != null && CablewayModels.CARGO_BASKET_ITEM_ID.equals(heldSf.getId())) {
            mountCargoBasketFromHand(player, line, true);
            return;
        }

        // 3. 一般右鍵開啟控制台（Java 54 格 / 基岩原生表單）
        int stationIdx = resolveStationNodeIndexForBlock(line, block);
        openStationConsole(player, line, stationIdx);
    }

    public void openStationConsole(Player player, CablewayLine line, int stationIdx) {
        var bfm = plugin.getBedrockFormManager();
        if (bfm != null && bfm.isAvailableFor(player) && bfm.openCablewayForm(player, line.lineId(), stationIdx)) {
            return;
        }
        new CablewayMenu(plugin, this, player, line.lineId(), stationIdx, false).open();
    }

    public boolean mountPassengerCarFromHand(Player player, CablewayLine line, boolean fromMainHand) {
        if (!canManageLine(player, line)) {
            player.sendMessage(BaseMenu.colorizeItemText("&c[空中纜車] 只有路線建立者或管理員可掛載車廂。"));
            return false;
        }
        if (line.isPassengerCarMounted()) {
            player.sendMessage(BaseMenu.colorizeItemText("&e[空中纜車] 這條路線已經掛載了觀光纜車車廂。"));
            return false;
        }
        if (player.getGameMode() != GameMode.CREATIVE) {
            if (fromMainHand) {
                ItemStack hand = player.getInventory().getItemInMainHand();
                hand.setAmount(hand.getAmount() - 1);
            } else if (!consumeSlimefunItem(player, CablewayModels.GONDOLA_ITEM_ID, 1)) {
                player.sendMessage(BaseMenu.colorizeItemText("&c[空中纜車] 背包內缺少「觀光纜車車廂」！請於黏液指南「空中交通工坊」合成。"));
                return false;
            }
        }
        line.setPassengerCarMounted(true);
        int firstStation = line.firstStationIndex();
        line.passengerRuntime().setCurrentStationNodeIndex(firstStation);
        line.passengerRuntime().setDistance(line.distanceOfNode(firstStation));
        line.passengerRuntime().setPhase(PassengerCarPhase.DOCKED_IDLE);
        saveAllAsync();
        player.playSound(player.getLocation(), Sound.BLOCK_ANVIL_USE, 0.7f, 1.35f);
        player.sendMessage(BaseMenu.colorizeItemText("&b[空中纜車] &a已成功掛載「觀光纜車車廂」至路線「&f" + line.name() + "&a」！"));
        return true;
    }

    public boolean unmountPassengerCar(Player player, CablewayLine line) {
        if (line == null || lines.get(line.lineId()) != line || !canManageLine(player, line) || !line.isPassengerCarMounted()) {
            return false;
        }
        ejectAllPassengersSafely(line);
        gondolaRenderer.despawnPassengerCar(line.lineId());
        line.setPassengerCarMounted(false);
        if (player.getGameMode() != GameMode.CREATIVE) {
            giveOrDrop(player, slimefunRegistry.createGondolaItem(), player.getLocation());
        }
        saveAllAsync();
        player.sendMessage(BaseMenu.colorizeItemText("&e[空中纜車] 已卸下「觀光纜車車廂」並無損退回背包。"));
        return true;
    }

    public boolean mountCargoBasketFromHand(Player player, CablewayLine line, boolean fromMainHand) {
        if (!canManageLine(player, line)) {
            player.sendMessage(BaseMenu.colorizeItemText("&c[空中纜車] 只有路線建立者或管理員可掛載貨運吊籃。"));
            return false;
        }
        if (line.isCargoBasketMounted()) {
            player.sendMessage(BaseMenu.colorizeItemText("&e[空中纜車] 這條路線已經掛載了貨運吊籃車廂。"));
            return false;
        }
        if (player.getGameMode() != GameMode.CREATIVE) {
            if (fromMainHand) {
                ItemStack hand = player.getInventory().getItemInMainHand();
                hand.setAmount(hand.getAmount() - 1);
            } else if (!consumeSlimefunItem(player, CablewayModels.CARGO_BASKET_ITEM_ID, 1)) {
                player.sendMessage(BaseMenu.colorizeItemText("&c[空中纜車] 背包內缺少「貨運吊籃車廂」！請於黏液指南「空中交通工坊」合成。"));
                return false;
            }
        }
        line.setCargoBasketMounted(true);
        line.cargoRuntime().setPhase(CargoPhase.IDLE_EMPTY);
        line.cargoRuntime().setDistance(0.0);
        line.cargoRuntime().setDirection(1);
        saveAllAsync();
        player.playSound(player.getLocation(), Sound.BLOCK_ANVIL_USE, 0.7f, 1.2f);
        player.sendMessage(BaseMenu.colorizeItemText("&6[空中纜車] &a已掛載「貨運吊籃車廂」！發車站接電並緊鄰箱子／簡易儲物網路即可自動跨山谷運送。"));
        return true;
    }

    public boolean unmountCargoBasket(Player player, CablewayLine line) {
        if (line == null || lines.get(line.lineId()) != line || !canManageLine(player, line) || !line.isCargoBasketMounted()) {
            return false;
        }
        refundCargoContents(line, player.getLocation());
        gondolaRenderer.despawnCargoBasket(line.lineId());
        line.setCargoBasketMounted(false);
        line.cargoRuntime().setPhase(CargoPhase.IDLE_EMPTY);
        if (player.getGameMode() != GameMode.CREATIVE) {
            giveOrDrop(player, slimefunRegistry.createCargoBasketItem(), player.getLocation());
        }
        saveAllAsync();
        player.sendMessage(BaseMenu.colorizeItemText("&e[空中纜車] 已卸下「貨運吊籃車廂」並退還吊籃與所有貨物。"));
        return true;
    }

    public void dismantleLine(Player actor, CablewayLine line, Location dropLocation) {
        if (line == null || lines.remove(line.lineId()) == null) {
            return; // 原子鎖定：已被拆過的路線嚴禁二次退還（杜絕基岩表單／並發雙重拆線刷物！）
        }
        boolean refundPassenger = line.isPassengerCarMounted();
        boolean refundCargo = line.isCargoBasketMounted();
        int coilsToRefund = line.coilsSpent();
        line.setPassengerCarMounted(false);
        line.setCargoBasketMounted(false);
        line.setCoilsSpent(0);

        ejectAllPassengersSafely(line);
        refundCargoContents(line, dropLocation);
        gondolaRenderer.despawnAllForLine(line.lineId());
        wireRenderer.clearWire(line.lineId());
        unregisterLineIndexes(line);

        boolean creativeActor = actor != null && actor.getGameMode() == GameMode.CREATIVE;
        if (refundPassenger && !creativeActor) {
            giveOrDrop(actor, slimefunRegistry.createGondolaItem(), dropLocation);
        }
        if (refundCargo && !creativeActor) {
            giveOrDrop(actor, slimefunRegistry.createCargoBasketItem(), dropLocation);
        }
        if (coilsToRefund > 0) {
            ItemStack coils = slimefunRegistry.createCableCoilItem(coilsToRefund);
            giveOrDrop(actor, coils, dropLocation);
        }

        saveAllAsync();
        if (actor != null) {
            actor.sendMessage(BaseMenu.colorizeItemText(
                    "&e[空中纜車] 已拆除路線「&f" + line.name() + "&e」，所有掛載車廂、貨物與 &f"
                            + coilsToRefund + " &e捲鋼索已全額無損退還。"
            ));
        }
    }

    public void handleBlockBroken(Block block, @Nullable Player breaker) {
        String key = CablewayModels.toBlockKey(block.getWorld().getName(), block.getX(), block.getY(), block.getZ());
        // 1. 若為候車終端：僅解除綁定，不拆整條線
        UUID panelLineId = panelToLineIndex.remove(key);
        if (panelLineId != null) {
            CablewayLine l = lines.get(panelLineId);
            if (l != null) {
                l.linkedCallPanels().remove(key);
                l.markDirty();
                saveAllAsync();
            }
            return;
        }
        // 2. 若為路線核心車站或中繼纜柱：安全拆除整條線並無損退還所有車廂、貨物與鋼索
        UUID nodeLineId = nodeToLineIndex.get(key);
        if (nodeLineId != null) {
            CablewayLine l = lines.get(nodeLineId);
            if (l != null) {
                dismantleLine(breaker, l, block.getLocation().add(0.5, 0.5, 0.5));
            }
        }
    }

    // =========================================================================
    // 客運叫車、上車、共乘與防誤跳
    // =========================================================================

    public boolean canRideLine(Player player, CablewayLine line) {
        if (player == null || line == null) return false;
        if (player.isOp() || player.hasPermission("sfutilitybridge.admin") || line.ownerUuid().equals(player.getUniqueId())) {
            return true;
        }
        if (line.accessPolicy() == AccessPolicy.PUBLIC) {
            return true;
        }
        if (line.accessPolicy() == AccessPolicy.PRIVATE) {
            return false;
        }
        // SQUAD：同小隊或該車站領地信任成員
        var squadMod = plugin.getSquadModule();
        if (squadMod != null && squadMod.getManager().isEnabled()
                && squadMod.getManager().isSameSquad(line.ownerUuid(), player.getUniqueId())) {
            return true;
        }
        World w = Bukkit.getWorld(line.worldName());
        if (w != null && plugin.getClaimManager() != null && plugin.getClaimManager().settings().isEnabled()) {
            CablewayNode n0 = line.nodes().get(line.firstStationIndex());
            Claim c = plugin.getClaimManager().getClaimAt(new Location(w, n0.x(), n0.y(), n0.z()));
            if (c != null && plugin.getClaimManager().flagResolver().isAllowed(player, c, LandFlag.USE)) {
                return true;
            }
        }
        return false;
    }

    public boolean canManageLine(Player player, CablewayLine line) {
        return player != null && line != null
                && (line.ownerUuid().equals(player.getUniqueId())
                || player.isOp()
                || player.hasPermission("sfutilitybridge.admin"));
    }

    public void requestBoardOrCall(Player player, CablewayLine line, int stationIndex, int desiredTargetStationIdx) {
        if (!line.isPassengerCarMounted()) {
            player.sendMessage(BaseMenu.colorizeItemText("&e[空中纜車] 這條路線尚未掛載「觀光纜車車廂」，請先掛載車廂。"));
            return;
        }
        if (!canRideLine(player, line)) {
            player.sendMessage(BaseMenu.colorizeItemText("&c[空中纜車] 此路線設為「" + line.accessPolicy().displayName() + "」，你沒有搭乘權限。"));
            return;
        }
        PassengerRuntime rt = line.passengerRuntime();
        double stationDist = line.distanceOfNode(stationIndex);
        double distToStation = CablewaySplineMath.computeTravelPlan(
                rt.distance(), stationDist, line.totalArcLength(), line.isLoop(), 0).travelDistance();

        // 若車廂不在本站：協助呼叫車廂進站（支援環線取餘距離）
        if (distToStation > 2.5 || rt.phase() == PassengerCarPhase.MOVING) {
            if (!rt.riderUuids().isEmpty()) {
                player.sendMessage(BaseMenu.colorizeItemText("&e[空中纜車] 車廂目前正載客行駛中，請稍候進站再搭乘！"));
                return;
            }
            TravelPlan callPlan = CablewaySplineMath.computeTravelPlan(
                    rt.distance(), stationDist, line.totalArcLength(), line.isLoop(), 0);
            rt.setDirection(callPlan.direction());
            rt.setTargetStationNodeIndex(stationIndex);
            rt.setPhase(PassengerCarPhase.MOVING);
            int eta = CablewaySplineMath.estimateTripSeconds(callPlan.travelDistance(), getBaseSpeed());
            player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_BELL, 0.8f, 1.3f);
            player.sendMessage(BaseMenu.colorizeItemText("&b[空中纜車] &a已呼叫車廂前往本站，預計 &e" + eta + " 秒 &a後進站！"));
            return;
        }

        // 車廂已在本站：安排入座
        if (!rt.hasRoom()) {
            player.sendMessage(BaseMenu.colorizeItemText("&e[空中纜車] 車廂已滿載（4/4 人），請等候下一班！"));
            return;
        }
        if (ridingPlayerToLine.containsKey(player.getUniqueId())) {
            player.sendMessage(BaseMenu.colorizeItemText("&e[空中纜車] 你已經在纜車車廂內了。"));
            return;
        }

        SplineSample sample = CablewaySplineMath.sampleAlongLine(
                line.nodes(), line.isLoop(), line.cableStyle(), rt.distance(), rt.direction());
        if (!gondolaRenderer.seatPlayer(line, player, sample)) {
            player.sendMessage(BaseMenu.colorizeItemText("&c[空中纜車] 無法入座，請稍後再試。"));
            return;
        }
        boolean alreadyCountingDown = (rt.phase() == PassengerCarPhase.BOARDING_COUNTDOWN && !rt.riderUuids().isEmpty());
        rt.riderUuids().add(player.getUniqueId());
        ridingPlayerToLine.put(player.getUniqueId(), line.lineId());
        if (plugin.getLivingAtlasManager() != null) {
            plugin.getLivingAtlasManager().recordCablewayRide(line, player);
        }

        // 若已在發車倒數且有第一位乘客，第 2~4 位共乘者沿用既有目的地與方向，避免搶改路線
        int targetIdx;
        if (alreadyCountingDown
                && rt.targetStationNodeIndex() >= 0
                && rt.targetStationNodeIndex() < line.nodes().size()) {
            targetIdx = rt.targetStationNodeIndex();
        } else {
            targetIdx = (desiredTargetStationIdx >= 0 && desiredTargetStationIdx != stationIndex)
                    ? desiredTargetStationIdx
                    : findNextStationIndex(line, stationIndex, rt.direction());
            rt.setCurrentStationNodeIndex(stationIndex);
            rt.setTargetStationNodeIndex(targetIdx);
            double targetDist = line.distanceOfNode(targetIdx);
            int prefDir = (desiredTargetStationIdx >= 0) ? 0 : rt.direction();
            TravelPlan tripPlan = CablewaySplineMath.computeTravelPlan(
                    rt.distance(), targetDist, line.totalArcLength(), line.isLoop(), prefDir);
            rt.setDirection(tripPlan.direction());
            rt.setPhase(PassengerCarPhase.BOARDING_COUNTDOWN);
            rt.setCountdownTicks(BOARDING_COUNTDOWN_TICKS);
        }

        String destName = line.nodes().get(targetIdx).stationName();
        player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_CHIME, 0.8f, 1.3f);
        player.sendMessage(BaseMenu.colorizeItemText(
                "&b[空中纜車] &a已登車（&f" + rt.riderUuids().size() + "/4 人&a）▸ 目的地：&e" + destName
                        + " &7（3 秒後發車，好友可於期間加入共乘！）"
        ));
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onInteractEntity(PlayerInteractAtEntityEvent event) {
        if (!enabled || event.getHand() != EquipmentSlot.HAND) return;
        Player player = event.getPlayer();

        // 直接右鍵停靠中的觀光車廂座位 → 立即上車
        UUID seatLineId = gondolaRenderer.getSeatLineId(event.getRightClicked());
        if (seatLineId != null) {
            event.setCancelled(true);
            CablewayLine line = lines.get(seatLineId);
            if (line == null) return;
            PassengerRuntime rt = line.passengerRuntime();
            if (rt.phase() == PassengerCarPhase.MOVING) {
                player.sendMessage(BaseMenu.colorizeItemText("&e[空中纜車] 車廂行駛中，請於停靠車站上車！"));
                return;
            }
            requestBoardOrCall(player, line, rt.currentStationNodeIndex(), -1);
            return;
        }

        // 右鍵貨運吊籃 → 開啟 27 格檢視／手動存取
        UUID cargoLineId = gondolaRenderer.getCargoLineId(event.getRightClicked());
        if (cargoLineId != null) {
            event.setCancelled(true);
            CablewayLine line = lines.get(cargoLineId);
            if (line != null && canManageLine(player, line)) {
                new CablewayMenu(plugin, this, player, line.lineId(), line.firstStationIndex(), true).open();
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onArmorStandManipulate(PlayerArmorStandManipulateEvent event) {
        if (gondolaRenderer.isCablewayEntity(event.getRightClicked())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onCablewayEntityDamage(EntityDamageEvent event) {
        if (gondolaRenderer.isCablewayEntity(event.getEntity())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onEntityExplode(EntityExplodeEvent event) {
        event.blockList().removeIf(b -> getLineByBlock(b) != null);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBlockExplode(BlockExplodeEvent event) {
        event.blockList().removeIf(b -> getLineByBlock(b) != null);
    }

    @EventHandler
    public void onPlayerDeath(PlayerDeathEvent event) {
        Player player = event.getEntity();
        UUID pid = player.getUniqueId();
        dismountConfirmUntil.remove(pid);
        UUID lineId = ridingPlayerToLine.remove(pid);
        if (lineId != null) {
            CablewayLine line = lines.get(lineId);
            if (line != null) {
                line.passengerRuntime().riderUuids().remove(pid);
            }
            gondolaRenderer.ejectPlayer(lineId, player);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlayerTeleport(PlayerTeleportEvent event) {
        Player player = event.getPlayer();
        UUID pid = player.getUniqueId();
        UUID lineId = ridingPlayerToLine.get(pid);
        if (lineId == null) return;
        // 忽略極近距離移動（車廂移動），僅處理真正傳送（/home, /spawn, /tp 等）
        if (event.getTo() != null && event.getFrom().getWorld() == event.getTo().getWorld()
                && event.getFrom().distanceSquared(event.getTo()) < 25.0) {
            return;
        }
        dismountConfirmUntil.remove(pid);
        ridingPlayerToLine.remove(pid);
        CablewayLine line = lines.get(lineId);
        if (line != null) {
            line.passengerRuntime().riderUuids().remove(pid);
        }
        gondolaRenderer.ejectPlayer(lineId, player);
    }

    @EventHandler
    public void onPlayerChangedWorld(PlayerChangedWorldEvent event) {
        Player player = event.getPlayer();
        UUID pid = player.getUniqueId();
        UUID lineId = ridingPlayerToLine.remove(pid);
        if (lineId != null) {
            dismountConfirmUntil.remove(pid);
            CablewayLine line = lines.get(lineId);
            if (line != null) {
                line.passengerRuntime().riderUuids().remove(pid);
            }
            gondolaRenderer.ejectPlayer(lineId, player);
        }
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (player.isOnline()) {
                wireRenderer.hideWiresFromBedrockPlayer(player);
                gondolaRenderer.syncVisibilityForPlayer(player);
            }
        }, 5L);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onEntityDismount(EntityDismountEvent event) {
        if (!enabled || !(event.getEntity() instanceof Player player)) return;
        if (programmaticEjects.contains(player.getUniqueId())) {
            return; // 程式化下客／主題切換重建／關服撤客：一律放行，不誤觸發防跳車
        }
        UUID lineId = ridingPlayerToLine.get(player.getUniqueId());
        if (lineId == null) return;
        if (!gondolaRenderer.isSeatOfLine(event.getDismounted(), lineId)) {
            return;
        }
        CablewayLine line = lines.get(lineId);
        if (line == null) {
            ridingPlayerToLine.remove(player.getUniqueId());
            return;
        }
        PassengerRuntime rt = line.passengerRuntime();
        if (player.isDead() || !player.isOnline()) {
            rt.riderUuids().remove(player.getUniqueId());
            ridingPlayerToLine.remove(player.getUniqueId());
            dismountConfirmUntil.remove(player.getUniqueId());
            return;
        }
        if (rt.phase() == PassengerCarPhase.MOVING) {
            long now = System.currentTimeMillis();
            Long until = dismountConfirmUntil.get(player.getUniqueId());
            if (until == null || now > until) {
                // 首按 Shift 防誤跳攔截
                event.setCancelled(true);
                dismountConfirmUntil.put(player.getUniqueId(), now + DISMOUNT_CONFIRM_WINDOW_MS);
                player.sendActionBar(BaseMenu.colorizeItemText(
                        "&e⚠ 高空行駛中！2 秒內再按一次 &fShift &e確認跳車（將附贈 12 秒緩降）"
                ));
                player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.7f, 0.8f);
                return;
            }
            // 二次確認跳車：附贈 12 秒緩降保護零摔死
            dismountConfirmUntil.remove(player.getUniqueId());
            player.addPotionEffect(new PotionEffect(PotionEffectType.SLOW_FALLING, 240, 0, false, true, true));
            player.sendMessage(BaseMenu.colorizeItemText("&b[空中纜車] &7你已高空跳車，系統已套用 &a12 秒緩降保護&7！"));
        }
        rt.riderUuids().remove(player.getUniqueId());
        ridingPlayerToLine.remove(player.getUniqueId());
    }

    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent event) {
        Player player = event.getPlayer();
        UUID pid = player.getUniqueId();
        linkerDrafts.remove(pid);
        dismountConfirmUntil.remove(pid);

        UUID lineId = ridingPlayerToLine.remove(pid);
        if (lineId != null) {
            CablewayLine line = lines.get(lineId);
            if (line != null) {
                line.passengerRuntime().riderUuids().remove(pid);
                gondolaRenderer.ejectPlayer(lineId, player);
                Location safe = resolveSafeLandingLocation(line, line.passengerRuntime().currentStationNodeIndex());
                if (safe != null && safe.getWorld() != null) {
                    pendingSafeReturns.put(pid, new PendingSafeReturn(
                            pid, safe.getWorld().getName(), safe.getX(), safe.getY(), safe.getZ()
                    ));
                    saveAllAsync();
                }
            }
        }
    }

    @EventHandler
    public void onPlayerJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        PendingSafeReturn pending = pendingSafeReturns.get(player.getUniqueId());
        if (pending != null) {
            World w = Bukkit.getWorld(pending.worldName());
            if (w != null) {
                pendingSafeReturns.remove(player.getUniqueId());
                Location safe = new Location(w, pending.x(), pending.y(), pending.z());
                Bukkit.getScheduler().runTaskLater(plugin, () -> {
                    if (player.isOnline()) {
                        player.setFallDistance(0.0f);
                        player.teleport(safe);
                        player.sendMessage(BaseMenu.colorizeItemText("&b[空中纜車] &a偵測到你上次於高空離線，已將你安全送回出發車站月台！"));
                    }
                }, 5L);
                saveAllAsync();
            }
        }
        // 對剛登入的基岩玩家隱藏超細 Display 鋼索，並同步客貨運車廂雙端視覺可見性
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (player.isOnline()) {
                wireRenderer.hideWiresFromBedrockPlayer(player);
                gondolaRenderer.syncVisibilityForPlayer(player);
            }
        }, 10L);
    }

    /** 玩家載入或卸載附加材質包時同步切換 3D 纜車建模／降級外殼可見性。 */
    public void syncGondolaVisibilityForPlayer(@Nullable Player player) {
        if (enabled && player != null && player.isOnline()) {
            gondolaRenderer.syncVisibilityForPlayer(player);
        }
    }

    // =========================================================================
    // 主循環（每 tick 絲滑推進客運；每 5 ticks 推進貨運虛擬軌道；每 15 ticks 補基岩鋼索粒子）
    // =========================================================================

    private void tickAll() {
        if (!enabled || lines.isEmpty()) return;
        tickCounter++;
        boolean cargoStep = (tickCounter % 5L == 0L);
        boolean bedrockWireStep = (tickCounter % 15L == 0L);
        boolean wireEnsureStep = (tickCounter % 40L == 0L);
        boolean announceStep = (tickCounter % 20L == 0L);
        boolean particleStep = (tickCounter % 4L == 0L);

        for (CablewayLine line : new ArrayList<>(lines.values())) {
            if (wireEnsureStep) {
                wireRenderer.ensureWiresForLoadedChunks(line);
            }
            if (bedrockWireStep) {
                wireRenderer.renderBedrockWireParticles(line);
            }
            if (line.isPassengerCarMounted()) {
                tickPassengerCar(line, announceStep, particleStep);
            }
            if (cargoStep && line.isCargoBasketMounted()) {
                tickCargoVirtual(line);
            }
        }

        if (tickCounter % 200L == 0L) {
            saveDirtyAsync();
        }
    }

    private void tickPassengerCar(CablewayLine line, boolean announceStep, boolean particleStep) {
        World world = Bukkit.getWorld(line.worldName());
        if (world == null) return;
        PassengerRuntime rt = line.passengerRuntime();

        // 清理離線或已透過傳送指令離開座位的乘客（防止 /home /spawn 後殘留乘車狀態）
        rt.riderUuids().removeIf(uid -> {
            Player p = Bukkit.getPlayer(uid);
            if (p == null || !p.isOnline() || p.isDead()) {
                ridingPlayerToLine.remove(uid);
                return true;
            }
            if (!gondolaRenderer.isPlayerSeatedOnLine(line.lineId(), p)) {
                ridingPlayerToLine.remove(uid);
                return true;
            }
            return false;
        });

        SplineSample currentSample = CablewaySplineMath.sampleAlongLine(
                line.nodes(), line.isLoop(), line.cableStyle(), rt.distance(), rt.direction());

        // 無乘客且 64 格內無人觀看 → 休眠回收實體歸 0
        if (rt.riderUuids().isEmpty()
                && !hasNearbyPlayer(world, currentSample.x(), currentSample.y(), currentSample.z(), PASSENGER_ACTIVE_RADIUS_SQ)) {
            if (rt.phase() == PassengerCarPhase.DOCKED_IDLE || rt.phase() == PassengerCarPhase.DOCKED_SHUTTLE_WAIT) {
                gondolaRenderer.despawnPassengerCar(line.lineId());
                return;
            }
        }

        switch (rt.phase()) {
            case DOCKED_IDLE -> {
                gondolaRenderer.updatePassengerCar(line, currentSample, false);
                if (line.dispatchMode() == DispatchMode.SHUTTLE_LOOP) {
                    rt.setPhase(PassengerCarPhase.DOCKED_SHUTTLE_WAIT);
                    rt.setCountdownTicks(SHUTTLE_STOP_WAIT_TICKS);
                }
            }
            case BOARDING_COUNTDOWN -> {
                gondolaRenderer.updatePassengerCar(line, currentSample, false);
                if (rt.riderUuids().isEmpty()) {
                    rt.setPhase(PassengerCarPhase.DOCKED_IDLE);
                    return;
                }
                int rem = rt.countdownTicks() - 1;
                rt.setCountdownTicks(rem);
                if (rem > 0 && rem % 20 == 0) {
                    int sec = rem / 20;
                    for (UUID uid : rt.riderUuids()) {
                        Player p = Bukkit.getPlayer(uid);
                        if (p != null) {
                            p.sendActionBar(BaseMenu.colorizeItemText("&b🚡 纜車將於 &e" + sec + " 秒 &b後發車...（共 " + rt.riderUuids().size() + "/4 人）"));
                            p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_HAT, 0.5f, 1.2f);
                        }
                    }
                }
                if (rem <= 0) {
                    rt.setPhase(PassengerCarPhase.MOVING);
                    for (UUID uid : rt.riderUuids()) {
                        Player p = Bukkit.getPlayer(uid);
                        if (p != null) {
                            p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_BELL, 0.8f, 1.0f);
                        }
                    }
                }
            }
            case DOCKED_SHUTTLE_WAIT -> {
                gondolaRenderer.updatePassengerCar(line, currentSample, false);
                int rem = rt.countdownTicks() - 1;
                rt.setCountdownTicks(rem);
                if (rem <= 0) {
                    int nextStation = findNextStationIndex(line, rt.currentStationNodeIndex(), rt.direction());
                    rt.setTargetStationNodeIndex(nextStation);
                    double targetDist = line.distanceOfNode(nextStation);
                    TravelPlan plan = CablewaySplineMath.computeTravelPlan(
                            rt.distance(), targetDist, line.totalArcLength(), line.isLoop(),
                            line.isLoop() ? rt.direction() : 0);
                    rt.setDirection(plan.direction());
                    rt.setPhase(PassengerCarPhase.MOVING);
                }
            }
            case MOVING -> {
                // 每秒檢查一次是否可維持 2× 超頻供電
                if (announceStep) {
                    boolean canOverclock = line.isOverclockEnabled() && consumeLineStationEnergy(line, passengerOverclockEnergyPerSec);
                    rt.setOverclockActive(canOverclock);
                }
                double speed = rt.isOverclockActive() ? getOverclockSpeed() : getBaseSpeed();
                double step = speed / 20.0;
                double total = line.totalArcLength();

                int targetIdx = rt.targetStationNodeIndex();
                if (targetIdx < 0 || targetIdx >= line.nodes().size()) {
                    targetIdx = findNextStationIndex(line, rt.currentStationNodeIndex(), rt.direction());
                    rt.setTargetStationNodeIndex(targetIdx);
                }
                double targetDist = line.distanceOfNode(targetIdx);

                TravelPlan remainPlan = CablewaySplineMath.computeTravelPlan(
                        rt.distance(), targetDist, total, line.isLoop(), rt.direction());
                double remBeforeStep = remainPlan.travelDistance();
                boolean arrived = remBeforeStep <= step + 1e-6;

                if (arrived) {
                    rt.setDistance(Math.clamp(targetDist, 0.0, total));
                    rt.setCurrentStationNodeIndex(targetIdx);
                    SplineSample arrivedSample = CablewaySplineMath.sampleAlongLine(
                            line.nodes(), line.isLoop(), line.cableStyle(), rt.distance(), rt.direction());
                    gondolaRenderer.updatePassengerCar(line, arrivedSample, false);
                    arriveAtStation(line, targetIdx);
                } else {
                    double nextDist;
                    if (line.isLoop() && total > 1e-6) {
                        nextDist = (rt.distance() + rt.direction() * step) % total;
                        if (nextDist < 0.0) nextDist += total;
                    } else {
                        nextDist = Math.clamp(rt.distance() + rt.direction() * step, 0.0, total);
                    }
                    SplineSample moved = CablewaySplineMath.sampleAlongLine(
                            line.nodes(), line.isLoop(), line.cableStyle(), nextDist, rt.direction());
                    // 有乘客時若下一格區塊尚未完成載入，暫停 1 tick 等區塊載入再推進，避免車廂與距離脫節
                    if (!rt.riderUuids().isEmpty()) {
                        int ncx = ((int) Math.floor(moved.x())) >> 4;
                        int ncz = ((int) Math.floor(moved.z())) >> 4;
                        if (!world.isChunkLoaded(ncx, ncz)) {
                            return;
                        }
                    }
                    rt.setDistance(nextDist);
                    gondolaRenderer.updatePassengerCar(line, moved, particleStep);

                    if (announceStep && !rt.riderUuids().isEmpty()) {
                        double remDist = Math.max(0.0, remBeforeStep - step);
                        int eta = CablewaySplineMath.estimateTripSeconds(remDist, speed);
                        String destName = line.nodes().get(targetIdx).stationName();
                        String ocBadge = rt.isOverclockActive() ? " &e⚡2×" : "";
                        for (UUID uid : rt.riderUuids()) {
                            Player p = Bukkit.getPlayer(uid);
                            if (p != null) {
                                p.sendActionBar(BaseMenu.colorizeItemText(
                                        "&b🚡 前往：&f" + destName + ocBadge + " &8▸ &7餘 &e" + Math.round(remDist) + "m &8▸ &7約 &a" + eta + " 秒"
                                ));
                            }
                        }
                    }
                }
            }
        }
    }

    private void arriveAtStation(CablewayLine line, int stationIdx) {
        PassengerRuntime rt = line.passengerRuntime();
        String stationName = line.nodes().get(stationIdx).stationName();
        Location landing = resolveSafeLandingLocation(line, stationIdx);

        for (UUID uid : new ArrayList<>(rt.riderUuids())) {
            Player p = Bukkit.getPlayer(uid);
            ridingPlayerToLine.remove(uid);
            dismountConfirmUntil.remove(uid);
            if (p != null && p.isOnline()) {
                gondolaRenderer.ejectPlayer(line.lineId(), p);
                if (landing != null) {
                    p.setFallDistance(0.0f);
                    p.teleport(landing);
                }
                p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_CHIME, 0.9f, 1.4f);
                p.showTitle(Title.title(
                        BaseMenu.colorizeItemText("&b&l" + stationName),
                        BaseMenu.colorizeItemText("&7已安全抵達目的地 · 歡迎再度搭乘"),
                        Title.Times.times(Duration.ofMillis(200), Duration.ofMillis(1600), Duration.ofMillis(400))
                ));
            }
        }
        rt.riderUuids().clear();

        // 若到達非環線端點，自動翻轉方向供下一趟發車
        int first = line.firstStationIndex();
        int last = line.lastStationIndex();
        if (!line.isLoop()) {
            if (stationIdx <= first) rt.setDirection(1);
            else if (stationIdx >= last) rt.setDirection(-1);
        }

        if (line.dispatchMode() == DispatchMode.SHUTTLE_LOOP) {
            rt.setPhase(PassengerCarPhase.DOCKED_SHUTTLE_WAIT);
            rt.setCountdownTicks(SHUTTLE_STOP_WAIT_TICKS);
        } else {
            rt.setPhase(PassengerCarPhase.DOCKED_IDLE);
        }
    }

    // =========================================================================
    // 貨運吊籃虛擬軌道引擎（每 5 ticks = 0.25s 推進；中途 0 區塊加載；端點載入才裝卸）
    // =========================================================================

    private void tickCargoVirtual(CablewayLine line) {
        World world = Bukkit.getWorld(line.worldName());
        if (world == null) return;
        CargoRuntime cr = line.cargoRuntime();
        double total = line.totalArcLength();
        if (total <= 1.0) return;

        int firstIdx = line.firstStationIndex();
        int lastIdx = line.lastStationIndex();
        double firstDist = line.distanceOfNode(firstIdx);
        double lastDist = line.distanceOfNode(lastIdx);
        double routeLen = Math.max(1.0, lastDist - firstDist);

        int originIdx = (cr.direction() >= 0) ? firstIdx : lastIdx;
        int destIdx = (cr.direction() >= 0) ? lastIdx : firstIdx;
        CablewayNode originNode = line.nodes().get(originIdx);
        CablewayNode destNode = line.nodes().get(destIdx);

        switch (cr.phase()) {
            case IDLE_EMPTY, WAITING_POWER -> {
                if (!line.isCargoAutoEnabled()) {
                    cr.setPhase(CargoPhase.IDLE_EMPTY);
                    break;
                }
                if (cr.waitCooldownTicks() > 0) {
                    cr.setWaitCooldownTicks(cr.waitCooldownTicks() - 5);
                    break;
                }
                cr.setWaitCooldownTicks(100); // 每 5 秒輕量檢查一次起點貨物與電量

                // 僅在發車站區塊已載入時執行裝貨（方案 A：0 強制加載，與區塊加載器完美連動）
                if (!world.isChunkLoaded(originNode.x() >> 4, originNode.z() >> 4)) {
                    break;
                }
                Block originBlock = world.getBlockAt(originNode.x(), originNode.y(), originNode.z());
                if (cr.isEmpty()) {
                    pullCargoFromStation(line, originBlock, cr);
                }
                if (cr.isEmpty()) {
                    cr.setPhase(CargoPhase.IDLE_EMPTY);
                    break;
                }
                // 起飛預扣單趟電費（防半空斷電卡死）
                int costBase = CablewaySplineMath.computeCargoTripEnergy(routeLen, false);
                int costOc = CablewaySplineMath.computeCargoTripEnergy(routeLen, true);
                boolean oc = false;
                if (line.isOverclockEnabled() && consumeStationEnergyAt(originBlock, costOc)) {
                    oc = true;
                } else if (!consumeStationEnergyAt(originBlock, costBase)) {
                    cr.setPhase(CargoPhase.WAITING_POWER);
                    line.markDirty();
                    break;
                }
                cr.setActiveSpeed(oc ? getOverclockSpeed() : getBaseSpeed());
                cr.setDistance(cr.direction() >= 0 ? firstDist : lastDist);
                cr.setPhase(CargoPhase.IN_TRANSIT);
                line.markDirty();
            }
            case IN_TRANSIT -> {
                double step = cr.activeSpeed() * 0.25; // 5 ticks = 0.25s
                double next = cr.distance() + cr.direction() * step;
                boolean arrived = (cr.direction() >= 0 && next >= lastDist) || (cr.direction() < 0 && next <= firstDist);
                if (arrived) {
                    cr.setDistance(cr.direction() >= 0 ? lastDist : firstDist);
                    attemptCargoUnload(line, world, destNode);
                } else {
                    cr.setDistance(Math.clamp(next, firstDist, lastDist));
                }
            }
            case WAITING_DEST_UNLOADED, WAITING_DEST_FULL -> {
                if (cr.waitCooldownTicks() > 0) {
                    cr.setWaitCooldownTicks(cr.waitCooldownTicks() - 5);
                    break;
                }
                cr.setWaitCooldownTicks(100);
                attemptCargoUnload(line, world, destNode);
            }
        }

        // 懶渲染：僅在吊籃所在區塊已載入且 48 格內有玩家時呈現實體吊籃
        SplineSample sample = CablewaySplineMath.sampleAlongLine(
                line.nodes(), line.isLoop(), line.cableStyle(), cr.distance(), cr.direction());
        if (hasNearbyPlayer(world, sample.x(), sample.y(), sample.z(), CARGO_RENDER_RADIUS_SQ)) {
            gondolaRenderer.updateCargoBasket(line, sample, !cr.isEmpty());
        } else {
            gondolaRenderer.despawnCargoBasket(line.lineId());
        }
    }

    private void attemptCargoUnload(CablewayLine line, World world, CablewayNode destNode) {
        CargoRuntime cr = line.cargoRuntime();
        if (!world.isChunkLoaded(destNode.x() >> 4, destNode.z() >> 4)) {
            cr.setPhase(CargoPhase.WAITING_DEST_UNLOADED);
            cr.setWaitCooldownTicks(60);
            line.markDirty();
            return;
        }
        Block destBlock = world.getBlockAt(destNode.x(), destNode.y(), destNode.z());
        pushCargoToStation(line, destBlock, cr);
        if (!cr.isEmpty()) {
            cr.setPhase(CargoPhase.WAITING_DEST_FULL);
            cr.setWaitCooldownTicks(100);
            line.markDirty();
            return;
        }
        // 卸完貨物：決定返航或切換方向
        if (line.isCargoBidirectional()) {
            cr.setDirection(-cr.direction());
            cr.setPhase(CargoPhase.IDLE_EMPTY);
            cr.setWaitCooldownTicks(60);
        } else {
            if (cr.direction() >= 0) {
                // 單向運送：空籃返航起點（免額外電費，原速返程）
                cr.setDirection(-1);
                cr.setActiveSpeed(getBaseSpeed());
                cr.setPhase(CargoPhase.IN_TRANSIT);
            } else {
                // 已返抵起點，準備下一輪裝貨
                cr.setDirection(1);
                cr.setPhase(CargoPhase.IDLE_EMPTY);
                cr.setWaitCooldownTicks(60);
            }
        }
        line.markDirty();
    }

    private boolean canOwnerAccessContainer(UUID ownerUuid, Location targetLoc) {
        ClaimManager cm = plugin.getClaimManager();
        if (cm == null || !cm.settings().isEnabled()) {
            return true;
        }
        Claim claim = cm.getClaimAt(targetLoc);
        if (claim == null) {
            return true;
        }
        org.bukkit.OfflinePlayer owner = Bukkit.getOfflinePlayer(ownerUuid);
        return cm.flagResolver().isAllowed(owner, claim, LandFlag.CONTAINER);
    }

    private void pullCargoFromStation(CablewayLine line, Block stationBlock, CargoRuntime cr) {
        // 從緊鄰的原版箱／木桶／蓬鬆大木桶／無盡儲存單元／Networks 量子儲存／黏液多格箱無損裝貨至 27 格吊籃（驗證領地 CONTAINER 權限）
        for (BlockFace face : ALL_FACES) {
            if (!hasCargoFreeCapacity(cr.slots())) {
                return;
            }
            Block adj = stationBlock.getRelative(face);
            if (!canOwnerAccessContainer(line.ownerUuid(), adj.getLocation())) continue;
            com.kubryan.sfutilitybridge.storage.AdjacentStorageBridge.pullFromBlock(
                    plugin,
                    adj,
                    template -> computeCargoCapacityFor(cr.slots(), template),
                    pulled -> {
                        int left = mergeIntoCargoSlots(cr.slots(), pulled.clone());
                        if (left <= 0) return null;
                        ItemStack rem = pulled.clone();
                        rem.setAmount(left);
                        return rem;
                    }
            );
        }
    }

    private static boolean hasCargoFreeCapacity(ItemStack[] slots) {
        for (ItemStack s : slots) {
            if (s == null || s.getType().isAir() || s.getAmount() < Math.max(1, s.getMaxStackSize())) {
                return true;
            }
        }
        return false;
    }

    private static int computeCargoCapacityFor(ItemStack[] slots, ItemStack template) {
        int maxStack = Math.max(1, template.getMaxStackSize());
        int cap = 0;
        for (ItemStack s : slots) {
            if (s == null || s.getType().isAir()) {
                cap += maxStack;
            } else if (s.isSimilar(template) && s.getAmount() < maxStack) {
                cap += (maxStack - s.getAmount());
            }
        }
        return cap;
    }

    private void pushCargoToStation(CablewayLine line, Block stationBlock, CargoRuntime cr) {
        StorageNetworkManager storageMgr = plugin.getStorageNetworkManager();
        List<Block> directStorageBlocks = new ArrayList<>(ALL_FACES.length);
        List<Block> networkConductors = new ArrayList<>(2);
        for (BlockFace face : ALL_FACES) {
            Block adj = stationBlock.getRelative(face);
            if (!canOwnerAccessContainer(line.ownerUuid(), adj.getLocation())) continue;
            if (storageMgr != null && storageMgr.isEnabled() && isStorageConductor(adj)) {
                networkConductors.add(adj);
            } else {
                directStorageBlocks.add(adj);
            }
        }

        ItemStack[] slots = cr.slots();
        for (int i = 0; i < slots.length; i++) {
            ItemStack st = slots[i];
            if (st == null || st.getType().isAir() || st.getAmount() <= 0) continue;
            ItemStack remaining = st.clone();

            // 1. 優先推入緊鄰之簡易儲物網路
            for (Block cond : networkConductors) {
                if (remaining == null || remaining.getType().isAir() || remaining.getAmount() <= 0) break;
                var net = storageMgr.scanNetwork(cond);
                if (net != null) {
                    remaining = storageMgr.insertItem(net, remaining);
                }
            }
            // 2. 其次四階段安全推入原版箱／蓬鬆大木桶／無盡儲存／Networks 量子儲存／黏液多格箱
            if (remaining != null && !remaining.getType().isAir() && remaining.getAmount() > 0 && !directStorageBlocks.isEmpty()) {
                remaining = com.kubryan.sfutilitybridge.storage.AdjacentStorageBridge.pushToBlocks(
                        plugin, directStorageBlocks, remaining, null, true
                );
            }
            slots[i] = (remaining != null && !remaining.getType().isAir() && remaining.getAmount() > 0) ? remaining : null;
        }
    }

    // =========================================================================
    // 工具輔助：安全著陸月台、電量扣除、退款與索引
    // =========================================================================

    public @Nullable Location resolveSafeLandingLocation(CablewayLine line, int stationNodeIndex) {
        World world = Bukkit.getWorld(line.worldName());
        if (world == null) return null;
        // 優先找綁定到該站的「月台候車終端」正上方安全月台位置（確認頭頂 2 格不窒息）
        for (Map.Entry<String, Integer> e : line.linkedCallPanels().entrySet()) {
            if (e.getValue() == stationNodeIndex) {
                String[] parts = e.getKey().split(":");
                if (parts.length == 4) {
                    try {
                        int px = Integer.parseInt(parts[1]);
                        int py = Integer.parseInt(parts[2]);
                        int pz = Integer.parseInt(parts[3]);
                        Block feet = world.getBlockAt(px, py + 1, pz);
                        Block head = world.getBlockAt(px, py + 2, pz);
                        if (!feet.getType().isSolid() && !head.getType().isSolid()) {
                            return new Location(world, px + 0.5, py + 1.0, pz + 0.5);
                        }
                    } catch (NumberFormatException ignored) {
                    }
                }
            }
        }
        // 沒有綁定候車終端時，往下找第一個實心月台地板（擴大至 24 格防高架站落空）
        if (stationNodeIndex < 0 || stationNodeIndex >= line.nodes().size()) {
            stationNodeIndex = line.firstStationIndex();
        }
        CablewayNode n = line.nodes().get(stationNodeIndex);
        for (int dy = 1; dy <= 24; dy++) {
            Block floor = world.getBlockAt(n.x(), n.y() - dy, n.z());
            Block feet = world.getBlockAt(n.x(), n.y() - dy + 1, n.z());
            Block head = world.getBlockAt(n.x(), n.y() - dy + 2, n.z());
            if (floor.getType().isSolid() && !feet.getType().isSolid() && !head.getType().isSolid()) {
                return new Location(world, n.x() + 0.5, n.y() - dy + 1.0, n.z() + 0.5);
            }
        }
        return new Location(world, n.x() + 0.5, n.y() + 1.0, n.z() + 0.5);
    }

    public int getLineTotalStationCharge(CablewayLine line) {
        World w = Bukkit.getWorld(line.worldName());
        if (w == null) return 0;
        int sum = 0;
        for (CablewayNode n : line.nodes()) {
            if (n.type() != NodeType.STATION) continue;
            if (!w.isChunkLoaded(n.x() >> 4, n.z() >> 4)) continue;
            Location loc = new Location(w, n.x(), n.y(), n.z());
            SlimefunItem sf = BlockStorage.check(loc);
            if (sf instanceof EnergyNetComponent comp && CablewayModels.STATION_ID.equals(sf.getId())) {
                sum += comp.getCharge(loc);
            }
        }
        return sum;
    }

    private boolean consumeLineStationEnergy(CablewayLine line, int amount) {
        if (amount <= 0) return true;
        World w = Bukkit.getWorld(line.worldName());
        if (w == null) return false;
        for (CablewayNode n : line.nodes()) {
            if (n.type() != NodeType.STATION) continue;
            if (!w.isChunkLoaded(n.x() >> 4, n.z() >> 4)) continue;
            if (consumeStationEnergyAt(w.getBlockAt(n.x(), n.y(), n.z()), amount)) {
                return true;
            }
        }
        return false;
    }

    private boolean consumeStationEnergyAt(Block stationBlock, int amount) {
        if (amount <= 0) return true;
        Location loc = stationBlock.getLocation();
        SlimefunItem sf = BlockStorage.check(loc);
        if (sf instanceof EnergyNetComponent comp && CablewayModels.STATION_ID.equals(sf.getId())) {
            if (comp.getCharge(loc) >= amount) {
                comp.removeCharge(loc, amount);
                return true;
            }
        }
        return false;
    }

    private void ejectAllPassengersSafely(CablewayLine line) {
        PassengerRuntime rt = line.passengerRuntime();
        Location safe = resolveSafeLandingLocation(line, rt.currentStationNodeIndex());
        for (UUID uid : new ArrayList<>(rt.riderUuids())) {
            Player p = Bukkit.getPlayer(uid);
            ridingPlayerToLine.remove(uid);
            if (p != null && p.isOnline()) {
                gondolaRenderer.ejectPlayer(line.lineId(), p);
                if (safe != null) {
                    p.setFallDistance(0.0f);
                    p.teleport(safe);
                }
            }
        }
        rt.riderUuids().clear();
    }

    private void refundCargoContents(CablewayLine line, Location fallbackDropLoc) {
        ItemStack[] slots = line.cargoRuntime().slots();
        for (int i = 0; i < slots.length; i++) {
            ItemStack st = slots[i];
            if (st != null && !st.getType().isAir() && st.getAmount() > 0) {
                if (fallbackDropLoc.getWorld() != null) {
                    fallbackDropLoc.getWorld().dropItemNaturally(fallbackDropLoc, st.clone());
                }
                slots[i] = null;
            }
        }
    }

    public void rebuildWireForLine(CablewayLine line) {
        wireRenderer.rebuildWire(line);
    }

    public void saveAllAsync() {
        for (CablewayLine l : lines.values()) l.clearDirty();
        repository.saveAllAsync(lines.values(), pendingSafeReturns);
    }

    public void saveDirtyAsync() {
        boolean any = false;
        for (CablewayLine l : lines.values()) {
            if (l.isDirty()) {
                any = true;
                l.clearDirty();
            }
        }
        if (any) {
            repository.saveAllAsync(lines.values(), pendingSafeReturns);
        }
    }

    private void registerLineIndexes(CablewayLine line) {
        lines.put(line.lineId(), line);
        for (CablewayNode n : line.nodes()) {
            nodeToLineIndex.put(n.blockKey(), line.lineId());
        }
        for (String pk : line.linkedCallPanels().keySet()) {
            panelToLineIndex.put(pk, line.lineId());
        }
    }

    private void unregisterLineIndexes(CablewayLine line) {
        lines.remove(line.lineId());
        for (CablewayNode n : line.nodes()) {
            nodeToLineIndex.remove(n.blockKey());
        }
        for (String pk : line.linkedCallPanels().keySet()) {
            panelToLineIndex.remove(pk);
        }
    }

    private int countOwnedLines(UUID ownerUuid) {
        int c = 0;
        for (CablewayLine l : lines.values()) {
            if (l.ownerUuid().equals(ownerUuid)) c++;
        }
        return c;
    }

    private static int findNextStationIndex(CablewayLine line, int currentIdx, int direction) {
        List<Integer> stations = line.getStationIndices();
        if (stations.size() <= 1) return currentIdx;
        int pos = stations.indexOf(currentIdx);
        if (pos < 0) pos = 0;
        if (line.isLoop()) {
            int nextPos = Math.floorMod(pos + (direction >= 0 ? 1 : -1), stations.size());
            return stations.get(nextPos);
        }
        if (direction >= 0) {
            return (pos + 1 < stations.size()) ? stations.get(pos + 1) : stations.get(Math.max(0, pos - 1));
        } else {
            return (pos - 1 >= 0) ? stations.get(pos - 1) : stations.get(Math.min(stations.size() - 1, pos + 1));
        }
    }

    private static boolean hasNearbyPlayer(World world, double x, double y, double z, double radiusSq) {
        for (Player p : world.getPlayers()) {
            Location l = p.getLocation();
            double dx = l.getX() - x;
            double dy = l.getY() - y;
            double dz = l.getZ() - z;
            if (dx * dx + dy * dy + dz * dz <= radiusSq) {
                return true;
            }
        }
        return false;
    }

    private static boolean isStorageConductor(Block block) {
        try {
            SlimefunItem sf = BlockStorage.check(block);
            return sf != null && StorageNodeType.isNetworkConductor(sf.getId());
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static boolean isVanillaCargoContainer(Block block) {
        Material t = block.getType();
        if (t != Material.CHEST && t != Material.TRAPPED_CHEST && t != Material.BARREL) return false;
        try {
            return !BlockStorage.hasBlockInfo(block) && block.getState() instanceof Container;
        } catch (Throwable ignored) {
            return block.getState() instanceof Container;
        }
    }

    public static int mergeIntoCargoSlots(ItemStack[] slots, ItemStack toInsert) {
        int rem = toInsert.getAmount();
        int max = Math.max(1, toInsert.getMaxStackSize());
        for (ItemStack slot : slots) {
            if (rem <= 0) return 0;
            if (slot != null && !slot.getType().isAir() && slot.isSimilar(toInsert) && slot.getAmount() < max) {
                int add = Math.min(max - slot.getAmount(), rem);
                slot.setAmount(slot.getAmount() + add);
                rem -= add;
            }
        }
        for (int i = 0; i < slots.length; i++) {
            if (rem <= 0) return 0;
            if (slots[i] == null || slots[i].getType().isAir()) {
                int add = Math.min(max, rem);
                ItemStack placed = toInsert.clone();
                placed.setAmount(add);
                slots[i] = placed;
                rem -= add;
            }
        }
        return rem;
    }

    private static int countSlimefunItem(Player player, String sfId) {
        int total = 0;
        for (ItemStack item : player.getInventory().getContents()) {
            if (item == null || item.getType().isAir()) continue;
            SlimefunItem sf = SlimefunItem.getByItem(item);
            if (sf != null && sfId.equals(sf.getId())) {
                total += item.getAmount();
            }
        }
        return total;
    }

    private static boolean consumeSlimefunItem(Player player, String sfId, int amount) {
        if (countSlimefunItem(player, sfId) < amount) return false;
        int left = amount;
        Inventory inv = player.getInventory();
        for (int i = 0; i < inv.getSize() && left > 0; i++) {
            ItemStack item = inv.getItem(i);
            if (item == null || item.getType().isAir()) continue;
            SlimefunItem sf = SlimefunItem.getByItem(item);
            if (sf != null && sfId.equals(sf.getId())) {
                int take = Math.min(left, item.getAmount());
                if (take >= item.getAmount()) {
                    inv.setItem(i, null);
                } else {
                    item.setAmount(item.getAmount() - take);
                    inv.setItem(i, item);
                }
                left -= take;
            }
        }
        return left == 0;
    }

    private static void giveOrDrop(@Nullable Player player, ItemStack item, @Nullable Location fallbackDropLoc) {
        if (item == null || item.getType().isAir()) return;
        if (player == null || !player.isOnline()) {
            if (fallbackDropLoc != null && fallbackDropLoc.getWorld() != null) {
                fallbackDropLoc.getWorld().dropItemNaturally(fallbackDropLoc, item);
            }
            return;
        }
        Map<Integer, ItemStack> overflow = player.getInventory().addItem(item);
        for (ItemStack extra : overflow.values()) {
            player.getWorld().dropItemNaturally(player.getLocation(), extra);
        }
    }
}
