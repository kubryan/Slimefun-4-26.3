package com.kubryan.sfutilitybridge.chunkdestroyer;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.chunkdestroyer.ChunkDestroyerModels.DestroyerMachine;
import com.kubryan.sfutilitybridge.chunkdestroyer.ChunkDestroyerModels.MachineStatus;
import com.kubryan.sfutilitybridge.chunkdestroyer.ChunkDestroyerModels.MiningMode;
import com.kubryan.sfutilitybridge.chunkdestroyer.ChunkDestroyerModels.ScanCursor;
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
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.BlockState;
import org.bukkit.block.Container;
import org.bukkit.block.data.BlockData;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.scheduler.BukkitTask;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;

/**
 * 區塊破壞器（Chunk Destroyer）核心管理器（{@link BridgeModule} id = {@code "chunk-destroyer"}）：
 * <ul>
 *     <li>全階固定 1×1 區塊（16×16），單一共享排程器每 10 ticks（0.5 秒）輪巡，受全服每批最大破壞格數預算保護防掉 TPS。</li>
 *     <li>零掉落物實體：記憶體計算掉落物後直接虛空過濾／推入相鄰箱子與簡易儲物網路／存入 27 格內建輸出槽。</li>
 *     <li>4 顆朝上活塞 1 秒慢速重工交替律動（32 格內無玩家自動暫停與收回），24 格內有玩家才播放節流碎裂粒子與龍門雷射光束。</li>
 *     <li>T5 內建單區塊自動加載（僅鎖定本機所在 1 塊，停機／斷電／滿槽／拆機／關服立即歸還票據）。</li>
 * </ul>
 */
public final class ChunkDestroyerManager implements Listener, BridgeModule {

    private static final long TICK_INTERVAL_TICKS = 10L;      // 0.5 秒 / 批
    private static final double PISTON_VIEW_RADIUS_SQ = 32.0 * 32.0;
    private static final double EFFECT_VIEW_RADIUS_SQ = 24.0 * 24.0;
    private static final int MAX_EMPTY_SCAN_STEPS_PER_BATCH = 512;
    private static final BlockFace[] HORIZONTAL_FACES = {
            BlockFace.NORTH, BlockFace.SOUTH, BlockFace.WEST, BlockFace.EAST
    };

    private final SFUtilityBridge plugin;
    private final ChunkDestroyerRepository repository;
    private final ChunkDestroyerSlimefunRegistry slimefunRegistry;
    private final Map<String, DestroyerMachine> machines = new ConcurrentHashMap<>();

    private final ItemStack normalPickaxe;
    private final ItemStack silkPickaxe;

    private final Map<ChunkDestroyerTier, Integer> tierBlocksPerBatch = new EnumMap<>(ChunkDestroyerTier.class);
    private final Map<ChunkDestroyerTier, Integer> tierEnergyPerBlock = new EnumMap<>(ChunkDestroyerTier.class);
    private final Map<ChunkDestroyerTier, Integer> tierCapacity = new EnumMap<>(ChunkDestroyerTier.class);

    private volatile boolean enabled = true;
    private volatile int maxRunningPerPlayer = 2;
    private volatile int globalMaxBlocksPerBatch = 64;
    private volatile Set<String> disabledWorlds = Set.of();

    private BukkitTask tickTask;
    private long batchCounter = 0L;

    public ChunkDestroyerManager(SFUtilityBridge plugin) {
        this.plugin = plugin;
        this.repository = new ChunkDestroyerRepository(plugin, plugin.getDatabaseManager());
        this.slimefunRegistry = new ChunkDestroyerSlimefunRegistry(plugin, this);
        this.normalPickaxe = new ItemStack(Material.NETHERITE_PICKAXE);
        this.silkPickaxe = new ItemStack(Material.NETHERITE_PICKAXE);
        this.silkPickaxe.addUnsafeEnchantment(Enchantment.SILK_TOUCH, 1);
        reload();
    }

    @Override
    public String id() {
        return "chunk-destroyer";
    }

    @Override
    public String displayName() {
        return "區塊破壞器（T1～T5）";
    }

    public void initializeDatabase() {
        repository.initialize();
        List<DestroyerMachine> loaded = repository.loadAllSync();
        machines.clear();
        for (DestroyerMachine m : loaded) {
            machines.put(m.blockKey(), m);
        }
        plugin.getLogger().info("[ChunkDestroyer] 已載入 " + machines.size() + " 台區塊破壞器資料。");
    }

    public void registerSlimefunItems() {
        slimefunRegistry.register();
    }

    @Override
    public void reload() {
        var cfg = plugin.getConfig();
        boolean wasEnabled = this.enabled;
        this.enabled = cfg.getBoolean("chunk-destroyer.enabled", true);
        this.maxRunningPerPlayer = Math.max(1, cfg.getInt("chunk-destroyer.max-running-per-player", 2));
        this.globalMaxBlocksPerBatch = Math.clamp(cfg.getInt("chunk-destroyer.global-max-blocks-per-batch", 64), 8, 256);

        List<String> rawDisabled = cfg.getStringList("chunk-destroyer.disabled-worlds");
        this.disabledWorlds = Set.copyOf(rawDisabled);

        for (ChunkDestroyerTier tier : ChunkDestroyerTier.values()) {
            String base = "chunk-destroyer.tiers.t" + tier.level() + ".";
            tierBlocksPerBatch.put(tier, Math.clamp(
                    cfg.getInt(base + "blocks-per-batch", tier.defaultBlocksPerBatch()), 1, 32));
            tierEnergyPerBlock.put(tier, Math.max(1,
                    cfg.getInt(base + "energy-per-block", tier.defaultEnergyPerBlock())));
            tierCapacity.put(tier, Math.max(4096,
                    cfg.getInt(base + "capacity", tier.defaultCapacity())));
        }

        if (!this.enabled) {
            stop();
            for (DestroyerMachine m : machines.values()) {
                World w = Bukkit.getWorld(m.worldName());
                if (w != null) {
                    if (w.isChunkLoaded(m.chunkX(), m.chunkZ())) {
                        ChunkDestroyerStructure.retractAllPistons(w.getBlockAt(m.x(), m.y(), m.z()));
                    }
                    releaseChunkTicket(m, w);
                }
            }
        } else if (!wasEnabled || (this.tickTask == null && plugin.isEnabled() && !machines.isEmpty())) {
            start();
        }
    }

    public void start() {
        stop();
        if (!enabled) {
            return;
        }
        this.tickTask = Bukkit.getScheduler().runTaskTimer(plugin, this::tickAllMachines, 40L, TICK_INTERVAL_TICKS);
    }

    public void stop() {
        if (this.tickTask != null) {
            this.tickTask.cancel();
            this.tickTask = null;
        }
    }

    public void shutdown() {
        stop();
        // 關服前安全收回所有載入中之活塞並釋放 T5 單區塊票據
        for (DestroyerMachine m : machines.values()) {
            World w = Bukkit.getWorld(m.worldName());
            if (w != null) {
                if (w.isChunkLoaded(m.chunkX(), m.chunkZ())) {
                    ChunkDestroyerStructure.retractAllPistons(w.getBlockAt(m.x(), m.y(), m.z()));
                }
                releaseChunkTicket(m, w);
            }
        }
        repository.saveAllSync(machines.values());
    }

    public boolean isFeatureEnabled() { return enabled; }
    public int getMaxRunningPerPlayer() { return maxRunningPerPlayer; }
    public int getBlocksPerBatch(ChunkDestroyerTier tier) {
        return tierBlocksPerBatch.getOrDefault(tier, tier.defaultBlocksPerBatch());
    }
    public int getEnergyPerBlock(ChunkDestroyerTier tier) {
        return tierEnergyPerBlock.getOrDefault(tier, tier.defaultEnergyPerBlock());
    }
    public int getCapacity(ChunkDestroyerTier tier) {
        return tierCapacity.getOrDefault(tier, tier.defaultCapacity());
    }

    public @Nullable DestroyerMachine getMachine(String blockKey) {
        return machines.get(blockKey);
    }

    public @Nullable DestroyerMachine getMachineAt(Block block) {
        if (block == null) return null;
        return machines.get(ChunkDestroyerModels.toBlockKey(block.getWorld().getName(), block.getX(), block.getY(), block.getZ()));
    }

    public Collection<DestroyerMachine> getAllMachines() {
        return machines.values();
    }

    public int countRunningMachines(UUID ownerUuid) {
        int count = 0;
        for (DestroyerMachine m : machines.values()) {
            if (m.ownerUuid().equals(ownerUuid) && m.isRunning() && !m.isCompleted()) {
                count++;
            }
        }
        return count;
    }

    // =========================================================================
    // 核心放置、互動、權限與拆機無損掉落
    // =========================================================================

    public boolean canPlaceCore(Player player, Block block) {
        if (!enabled) {
            player.sendMessage(BaseMenu.colorizeItemText("&e[區塊破壞器] 此功能目前尚未啟用。"));
            return false;
        }
        if (disabledWorlds.contains(block.getWorld().getName())) {
            player.sendMessage(BaseMenu.colorizeItemText("&c[區塊破壞器] 此世界禁止放置區塊破壞器。"));
            return false;
        }
        ClaimManager cm = plugin.getClaimManager();
        if (cm != null && cm.settings().isEnabled()) {
            Claim claim = cm.getClaimAt(block.getLocation());
            if (claim != null && !cm.flagResolver().isAllowed(player, claim, LandFlag.PLACE)) {
                player.sendMessage(BaseMenu.colorizeItemText("&c[區塊破壞器] 你沒有權限在此領地放置機器。"));
                return false;
            }
        }
        return true;
    }

    public void handleCorePlaced(Player player, Block block, ChunkDestroyerTier tier) {
        DestroyerMachine m = new DestroyerMachine(
                block.getWorld().getName(),
                block.getX(), block.getY(), block.getZ(),
                tier,
                player.getUniqueId(),
                block.getWorld().getMinHeight()
        );
        machines.put(m.blockKey(), m);
        saveDirtyAsync();
        player.sendMessage(BaseMenu.colorizeItemText(
                "&b[區塊破壞器] &a已放置 " + tier.coreDisplayName()
                        + "&a！請依 Ponder（/ponder）組裝 5×5×4 龍門鑽井架後右鍵核心開啟控制台。"
        ));
    }

    public boolean canOperateMachine(Player player, DestroyerMachine m) {
        if (player.isOp() || player.hasPermission("sfutilitybridge.admin")) {
            return true;
        }
        if (m.ownerUuid().equals(player.getUniqueId())) {
            return true;
        }
        World w = Bukkit.getWorld(m.worldName());
        if (w != null && plugin.getClaimManager() != null && plugin.getClaimManager().settings().isEnabled()) {
            Claim claim = plugin.getClaimManager().getClaimAt(new Location(w, m.x(), m.y(), m.z()));
            if (claim != null) {
                return plugin.getClaimManager().flagResolver().isAllowed(player, claim, LandFlag.SF_MACHINE_USE);
            }
        }
        return false;
    }

    public boolean canBreakCore(Player player, Block block) {
        DestroyerMachine m = getMachineAt(block);
        if (m == null) {
            return true;
        }
        if (player.isOp() || player.hasPermission("sfutilitybridge.admin") || m.ownerUuid().equals(player.getUniqueId())) {
            return true;
        }
        ClaimManager cm = plugin.getClaimManager();
        if (cm != null && cm.settings().isEnabled()) {
            Claim claim = cm.getClaimAt(block.getLocation());
            if (claim != null
                    && cm.flagResolver().isAllowed(player, claim, LandFlag.DESTROY)
                    && cm.flagResolver().isAllowed(player, claim, LandFlag.SF_MACHINE_BREAK)) {
                return true;
            }
        }
        player.sendMessage(BaseMenu.colorizeItemText("&c[區塊破壞器] 只有擁有者、具破壞權限之領地成員或管理員可拆除這台機器。"));
        return false;
    }

    public void handleCoreBroken(Block block, @Nullable Player breaker) {
        DestroyerMachine m = getMachineAt(block);
        if (m == null) {
            return;
        }
        machines.remove(m.blockKey());
        ChunkDestroyerStructure.retractAllPistons(block);
        releaseChunkTicket(m, block.getWorld());

        // 無損掉落 27 格輸出槽內所有剩餘物品
        Location dropLoc = block.getLocation().add(0.5, 0.5, 0.5);
        ItemStack[] slots = m.outputSlots();
        int droppedStacks = 0;
        for (int i = 0; i < slots.length; i++) {
            ItemStack st = slots[i];
            if (st != null && !st.getType().isAir() && st.getAmount() > 0) {
                block.getWorld().dropItemNaturally(dropLoc, st.clone());
                slots[i] = null;
                droppedStacks++;
            }
        }
        repository.saveAllAsync(machines.values());
        if (breaker != null && droppedStacks > 0) {
            breaker.sendMessage(BaseMenu.colorizeItemText(
                    "&e[區塊破壞器] 已安全停機並無損掉出輸出槽內 &f" + droppedStacks + " &e組物品。"
            ));
        }
    }

    public void handleCoreInteract(Player player, Block block) {
        if (!enabled) {
            player.sendMessage(BaseMenu.colorizeItemText("&e[區塊破壞器] 此功能目前尚未啟用。"));
            return;
        }
        DestroyerMachine m = getMachineAt(block);
        if (m == null) {
            // 若是舊殘留核心方塊，自動依 Slimefun ID 補建資料
            SlimefunItem sf = BlockStorage.check(block);
            ChunkDestroyerTier tier = (sf != null) ? ChunkDestroyerTier.fromCoreItemId(sf.getId()) : null;
            if (tier == null) {
                return;
            }
            m = new DestroyerMachine(
                    block.getWorld().getName(),
                    block.getX(), block.getY(), block.getZ(),
                    tier,
                    player.getUniqueId(),
                    block.getWorld().getMinHeight()
            );
            machines.put(m.blockKey(), m);
            saveDirtyAsync();
        }
        if (!canOperateMachine(player, m)) {
            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.7f, 1.0f);
            player.sendMessage(BaseMenu.colorizeItemText("&c[區塊破壞器] 你沒有權限操作這台機器。"));
            return;
        }

        // 先檢驗 5×5×4 結構是否完整（不完整時仍允許開啟看輸出槽，但醒目提示缺失處）
        String rigErr = ChunkDestroyerStructure.validateLiveRig(block, m.tier());
        if (rigErr != null) {
            m.setStatus(MachineStatus.PAUSED_INVALID_RIG);
            player.sendMessage(BaseMenu.colorizeItemText(
                    "&c[區塊破壞器] 5×5×4 龍門結構尚未完整：&e" + rigErr + " &7（輸入 &f/ponder &7可開 3D 組裝投影）"
            ));
        }
        openControlPanel(player, m);
    }

    public void openControlPanel(Player player, DestroyerMachine m) {
        var bfm = plugin.getBedrockFormManager();
        if (bfm != null && bfm.isAvailableFor(player) && bfm.openChunkDestroyerForm(player, m.blockKey())) {
            return;
        }
        new ChunkDestroyerMenu(plugin, this, player, m.blockKey()).open();
    }

    /**
     * 切換啟停狀態（含結構驗證、世界禁令與每人同時運行上限檢查）。
     */
    public boolean toggleRunning(Player actor, DestroyerMachine m) {
        if (!m.isRunning()) {
            World w = Bukkit.getWorld(m.worldName());
            if (w == null || disabledWorlds.contains(w.getName())) {
                actor.sendMessage(BaseMenu.colorizeItemText("&c[區塊破壞器] 目前世界不允許啟動區塊破壞器。"));
                return false;
            }
            Block coreBlock = w.getBlockAt(m.x(), m.y(), m.z());
            String rigErr = ChunkDestroyerStructure.validateLiveRig(coreBlock, m.tier());
            if (rigErr != null) {
                m.setStatus(MachineStatus.PAUSED_INVALID_RIG);
                actor.playSound(actor.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 0.9f);
                actor.sendMessage(BaseMenu.colorizeItemText("&c[區塊破壞器] 無法啟動，結構不完整：&e" + rigErr));
                return false;
            }
            boolean bypassLimit = actor.isOp() || actor.hasPermission("sfutilitybridge.admin");
            if (!bypassLimit && countRunningMachines(m.ownerUuid()) >= maxRunningPerPlayer) {
                m.setStatus(MachineStatus.PAUSED_LIMIT);
                actor.playSound(actor.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 0.9f);
                actor.sendMessage(BaseMenu.colorizeItemText(
                        "&e[區塊破壞器] 已達每人同時運行上限（最多 &f" + maxRunningPerPlayer + " &e台），請先暫停其他機器。"
                ));
                return false;
            }
            if (m.isCompleted()) {
                m.resetCursor();
            }
            m.setRunning(true);
            m.setStatus(MachineStatus.RUNNING);
            if (m.tier().supportsSelfChunkLoading()) {
                acquireChunkTicket(m, w);
            }
            actor.playSound(actor.getLocation(), Sound.BLOCK_BEACON_ACTIVATE, 0.7f, 1.3f);
            saveDirtyAsync();
            return true;
        } else {
            m.setRunning(false);
            m.setStatus(MachineStatus.IDLE);
            World w = Bukkit.getWorld(m.worldName());
            if (w != null) {
                if (w.isChunkLoaded(m.chunkX(), m.chunkZ())) {
                    ChunkDestroyerStructure.retractAllPistons(w.getBlockAt(m.x(), m.y(), m.z()));
                }
                releaseChunkTicket(m, w);
            }
            actor.playSound(actor.getLocation(), Sound.BLOCK_BEACON_DEACTIVATE, 0.7f, 1.1f);
            saveDirtyAsync();
            return true;
        }
    }

    /**
     * 將輸出槽全部物品一鍵領取至玩家背包（滿包部分留在輸出槽不丟失）。
     */
    public int collectAllOutputToPlayer(Player player, DestroyerMachine m) {
        ItemStack[] slots = m.outputSlots();
        int movedItems = 0;
        for (int i = 0; i < slots.length; i++) {
            ItemStack st = slots[i];
            if (st == null || st.getType().isAir() || st.getAmount() <= 0) {
                continue;
            }
            int before = st.getAmount();
            Map<Integer, ItemStack> overflow = player.getInventory().addItem(st.clone());
            if (overflow.isEmpty()) {
                slots[i] = null;
                movedItems += before;
            } else {
                ItemStack rem = overflow.values().iterator().next();
                int moved = before - rem.getAmount();
                if (moved > 0) {
                    slots[i] = rem;
                    movedItems += moved;
                }
            }
        }
        if (movedItems > 0) {
            m.markDirty();
            saveDirtyAsync();
        }
        return movedItems;
    }

    public int getCurrentEnergy(DestroyerMachine m) {
        World w = Bukkit.getWorld(m.worldName());
        if (w == null || !w.isChunkLoaded(m.chunkX(), m.chunkZ())) {
            return 0;
        }
        Location loc = new Location(w, m.x(), m.y(), m.z());
        SlimefunItem sf = BlockStorage.check(loc);
        if (sf instanceof EnergyNetComponent comp && m.tier().coreItemId().equals(sf.getId())) {
            return comp.getCharge(loc);
        }
        return 0;
    }

    public void saveDirtyAsync() {
        boolean anyDirty = false;
        for (DestroyerMachine m : machines.values()) {
            if (m.isDirty()) {
                anyDirty = true;
                m.clearDirty();
            }
        }
        if (anyDirty) {
            repository.saveAllAsync(machines.values());
        }
    }

    // =========================================================================
    // 核心排程循環（每 10 ticks = 0.5 秒，全服預算控制不掉 TPS）
    // =========================================================================

    private void tickAllMachines() {
        if (!enabled || machines.isEmpty()) {
            return;
        }
        batchCounter++;
        boolean pistonStepTick = (batchCounter % 2 == 0); // 每 20 ticks = 1 秒切換活塞相位
        int remainingGlobalBudget = globalMaxBlocksPerBatch;

        for (DestroyerMachine m : new ArrayList<>(machines.values())) {
            if (!m.isRunning()) {
                continue;
            }
            World w = Bukkit.getWorld(m.worldName());
            if (w == null || disabledWorlds.contains(w.getName())) {
                continue;
            }

            // T5 自帶單區塊加載（僅載入本機所在 1 塊）
            if (m.tier().supportsSelfChunkLoading() && !m.isCompleted()) {
                acquireChunkTicket(m, w);
            }

            if (!w.isChunkLoaded(m.chunkX(), m.chunkZ())) {
                continue;
            }

            Block coreBlock = w.getBlockAt(m.x(), m.y(), m.z());
            SlimefunItem sf = BlockStorage.check(coreBlock);
            if (!(sf instanceof EnergyNetComponent energyComp) || !m.tier().coreItemId().equals(sf.getId())) {
                // 核心已被異常移除
                machines.remove(m.blockKey());
                ChunkDestroyerStructure.retractAllPistons(coreBlock);
                releaseChunkTicket(m, w);
                continue;
            }

            // 每 2 秒複查一次 5×5×4 結構完整度
            if (batchCounter % 4 == 0) {
                String rigErr = ChunkDestroyerStructure.validateLiveRig(coreBlock, m.tier());
                if (rigErr != null) {
                    m.setRunning(false);
                    m.setStatus(MachineStatus.PAUSED_INVALID_RIG);
                    ChunkDestroyerStructure.retractAllPistons(coreBlock);
                    releaseChunkTicket(m, w);
                    continue;
                }
            }

            if (m.isCompleted()) {
                m.setRunning(false);
                m.setStatus(MachineStatus.COMPLETED);
                ChunkDestroyerStructure.retractAllPistons(coreBlock);
                releaseChunkTicket(m, w);
                notifyOwner(m, "&b[區塊破壞器] &a位於 &f(" + m.x() + "," + m.y() + "," + m.z() + ") &a的 "
                        + m.tier().coreDisplayName() + " &a已挖掘完畢（共開採 " + m.totalMined() + " 格）！");
                continue;
            }

            if (remainingGlobalBudget <= 0) {
                continue;
            }

            int energyPerBlock = getEnergyPerBlock(m.tier());
            Location coreLoc = coreBlock.getLocation();
            if (energyComp.getCharge(coreLoc) < energyPerBlock) {
                m.setStatus(MachineStatus.PAUSED_LOW_POWER);
                ChunkDestroyerStructure.retractAllPistons(coreBlock);
                releaseChunkTicket(m, w);
                continue;
            }

            int machineQuota = Math.min(getBlocksPerBatch(m.tier()), remainingGlobalBudget);
            int minedThisBatch = processMachineBatch(m, w, coreBlock, coreLoc, energyComp, energyPerBlock, machineQuota);
            remainingGlobalBudget -= minedThisBatch;

            // 1 秒慢速活塞律動（32 格內有玩家才動，無人自動收回省效能）
            if (pistonStepTick) {
                if (m.status() == MachineStatus.RUNNING && hasNearbyPlayer(coreLoc, PISTON_VIEW_RADIUS_SQ)) {
                    boolean nextPhase = !m.isPistonsExtendedPhase();
                    m.setPistonsExtendedPhase(nextPhase);
                    ChunkDestroyerStructure.applyAlternatingPistonAnimation(coreBlock, nextPhase);
                } else {
                    ChunkDestroyerStructure.retractAllPistons(coreBlock);
                }
            }
        }

        // 每 60 秒定期非同步落盤所有髒資料（減少 SQLite WAL 寫入放大，拆機／關服仍即時落盤）
        if (batchCounter % 120 == 0) {
            saveDirtyAsync();
        }
    }

    private int processMachineBatch(
            DestroyerMachine m,
            World w,
            Block coreBlock,
            Location coreLoc,
            EnergyNetComponent energyComp,
            int energyPerBlock,
            int quota
    ) {
        int mined = 0;
        int scannedEmpty = 0;
        OfflinePlayer ownerOffline = Bukkit.getOfflinePlayer(m.ownerUuid());
        boolean showEffects = m.isEffectsEnabled() && hasNearbyPlayer(coreLoc, EFFECT_VIEW_RADIUS_SQ);
        int particlesBudget = showEffects ? 2 : 0;
        boolean playedSound = false;
        Block lastMinedBlock = null;

        ScanCursor cursor = m.cursor();
        while (mined < quota && scannedEmpty < MAX_EMPTY_SCAN_STEPS_PER_BATCH && !cursor.finished()) {
            int tx = cursor.worldX(m.chunkX());
            int ty = cursor.y();
            int tz = cursor.worldZ(m.chunkZ());

            // 1. 永遠不自毀機座 5×5×4 與下方安全平台
            if (ChunkDestroyerModels.isInsideProtectedSelfFootprint(m.x(), m.y(), m.z(), tx, ty, tz)) {
                cursor = cursor.next(m.yMin());
                scannedEmpty++;
                continue;
            }

            Block target = w.getBlockAt(tx, ty, tz);
            Material mat = target.getType();

            // 2. 空氣與原版不可破壞黑名單
            if (ChunkDestroyerModels.isUnbreakableVanilla(mat)) {
                cursor = cursor.next(m.yMin());
                scannedEmpty++;
                continue;
            }

            // 3. 領地保護檢查（任何領地內必須有擁有者的 DESTROY 權限）
            if (!canMineInClaim(ownerOffline, target)) {
                cursor = cursor.next(m.yMin());
                scannedEmpty++;
                continue;
            }

            // 4. 保護所有 Slimefun 方塊、所有容器與展示玻璃封裝
            if (isProtectedBlockEntity(target)) {
                cursor = cursor.next(m.yMin());
                scannedEmpty++;
                continue;
            }

            // 5. 流體處理（僅整地挖空模式 + T2+ 抽液開啟時處理）
            if (ChunkDestroyerModels.isLiquid(mat)) {
                if (m.mode() == MiningMode.CLEAR && m.isDrainLiquids()) {
                    if (energyComp.getCharge(coreLoc) < energyPerBlock) {
                        m.setStatus(MachineStatus.PAUSED_LOW_POWER);
                        break;
                    }
                    energyComp.removeCharge(coreLoc, energyPerBlock);
                    if (m.isSealLiquidWalls() && needsEdgeGlassSeal(target)) {
                        target.setType(Material.GLASS, false);
                    } else {
                        target.setType(Material.AIR, false);
                    }
                    mined++;
                    m.addMined(1);
                    lastMinedBlock = target;
                }
                cursor = cursor.next(m.yMin());
                continue;
            }

            // 6. 精準採礦模式篩選
            if (m.mode() == MiningMode.ORE_ONLY
                    && !ChunkDestroyerModels.isOreModeTarget(mat, m.tier(), m.filterMode(), m.customFilterMaterials())) {
                cursor = cursor.next(m.yMin());
                scannedEmpty++;
                continue;
            }

            // 7. 電力檢查
            if (energyComp.getCharge(coreLoc) < energyPerBlock) {
                m.setStatus(MachineStatus.PAUSED_LOW_POWER);
                break;
            }

            // 8. 計算記憶體掉落物與雜物過濾
            ItemStack tool = m.isSilkTouch() ? silkPickaxe : normalPickaxe;
            Collection<ItemStack> rawDrops = target.getDrops(tool);
            List<ItemStack> keptDrops = new ArrayList<>(rawDrops.size());
            for (ItemStack drop : rawDrops) {
                if (drop == null || drop.getType().isAir() || drop.getAmount() <= 0) {
                    continue;
                }
                if (!ChunkDestroyerModels.shouldVoidDrop(
                        drop.getType(),
                        m.isVoidDefaultTrash(),
                        m.tier(),
                        m.filterMode(),
                        m.customFilterMaterials())) {
                    keptDrops.add(drop);
                }
            }

            // 9. 先檢查（或嘗試外推）確保不滿槽再真正破壞方塊，保證 0 掉落物遺失
            if (!keptDrops.isEmpty() && !canAcceptDrops(m, coreBlock, keptDrops)) {
                m.setStatus(MachineStatus.PAUSED_OUTPUT_FULL);
                ChunkDestroyerStructure.retractAllPistons(coreBlock);
                releaseChunkTicket(m, w);
                break;
            }

            // 10. 扣電、破壞／原地替換母岩、寫入輸出槽與播放節流特效
            BlockData oldData = target.getBlockData();
            energyComp.removeCharge(coreLoc, energyPerBlock);

            if (m.mode() == MiningMode.ORE_ONLY) {
                target.setType(ChunkDestroyerModels.replacementStoneFor(w.getEnvironment(), ty), false);
            } else if (m.isDrainLiquids() && m.isSealLiquidWalls() && needsEdgeGlassSeal(target)) {
                target.setType(Material.GLASS, false);
            } else {
                target.setType(Material.AIR, false);
            }

            for (ItemStack drop : keptDrops) {
                routeDrop(m, coreBlock, drop);
            }

            mined++;
            m.addMined(1);
            m.setStatus(MachineStatus.RUNNING);
            lastMinedBlock = target;

            if (particlesBudget > 0) {
                particlesBudget--;
                spawnThrottledBreakEffect(w, target, oldData, m.mode() == MiningMode.ORE_ONLY);
            }
            if (showEffects && !playedSound) {
                playedSound = true;
                Sound snd = (m.mode() == MiningMode.ORE_ONLY)
                        ? Sound.ENTITY_EXPERIENCE_ORB_PICKUP
                        : Sound.BLOCK_STONE_BREAK;
                w.playSound(target.getLocation().add(0.5, 0.5, 0.5), snd, 0.22f,
                        m.mode() == MiningMode.ORE_ONLY ? 1.45f : 0.9f);
            }

            cursor = cursor.next(m.yMin());
        }

        m.setCursor(cursor);
        if (cursor.finished()) {
            m.setRunning(false);
            m.setStatus(MachineStatus.COMPLETED);
            ChunkDestroyerStructure.retractAllPistons(coreBlock);
            releaseChunkTicket(m, w);
        }

        if (showEffects && lastMinedBlock != null) {
            spawnGantryLaserBeam(w, coreBlock, lastMinedBlock, m.tier());
        }
        return mined;
    }

    private boolean canMineInClaim(OfflinePlayer ownerOffline, Block target) {
        ClaimManager cm = plugin.getClaimManager();
        if (cm == null || !cm.settings().isEnabled()) {
            return true;
        }
        Claim claim = cm.getClaimAt(target.getLocation());
        if (claim == null) {
            return true;
        }
        return cm.flagResolver().isAllowed(ownerOffline, claim, LandFlag.DESTROY);
    }

    private boolean isProtectedBlockEntity(Block target) {
        try {
            if (BlockStorage.hasBlockInfo(target)) {
                return true;
            }
        } catch (Throwable ignored) {
        }
        if (plugin.getGlassDisplayManager() != null && plugin.getGlassDisplayManager().isEncased(target)) {
            return true;
        }
        if (plugin.getCardboardBoxModule() != null && plugin.getCardboardBoxModule().isWrappedBlock(target)) {
            return true;
        }
        BlockState state = target.getState();
        return state instanceof InventoryHolder;
    }

    private boolean needsEdgeGlassSeal(Block target) {
        if (!ChunkDestroyerModels.isChunkOuterEdge(target.getX(), target.getZ())) {
            return false;
        }
        int cx = target.getX() >> 4;
        int cz = target.getZ() >> 4;
        for (BlockFace face : HORIZONTAL_FACES) {
            Block adj = target.getRelative(face);
            if ((adj.getX() >> 4) != cx || (adj.getZ() >> 4) != cz) {
                if (ChunkDestroyerModels.isLiquid(adj.getType())) {
                    return true;
                }
            }
        }
        return false;
    }

    private boolean canAccessExternalContainer(UUID ownerUuid, Location targetLoc) {
        ClaimManager cm = plugin.getClaimManager();
        if (cm == null || !cm.settings().isEnabled()) {
            return true;
        }
        Claim claim = cm.getClaimAt(targetLoc);
        if (claim == null) {
            return true;
        }
        OfflinePlayer ownerOffline = Bukkit.getOfflinePlayer(ownerUuid);
        return cm.flagResolver().isAllowed(ownerOffline, claim, LandFlag.CONTAINER);
    }

    private boolean canAcceptDrops(DestroyerMachine m, Block coreBlock, List<ItemStack> drops) {
        // 模擬檢查內建 27 格輸出槽是否放得下，或 T3+ 外接原版容器／黏液大桶／儲物網路有空位
        if (canFitAllInSlots(m.outputSlots(), drops)) {
            return true;
        }
        if (m.tier().supportsExternalPush()) {
            StorageNetworkManager storageMgr = plugin.getStorageNetworkManager();
            for (Block neighbor : ChunkDestroyerStructure.getExternalNeighborBlocks(coreBlock)) {
                if (!canAccessExternalContainer(m.ownerUuid(), neighbor.getLocation())) {
                    continue;
                }
                if (storageMgr != null && storageMgr.isEnabled() && isStorageNetworkConductor(neighbor)) {
                    StorageNetworkManager.StorageNetwork net = storageMgr.scanNetwork(neighbor);
                    if (net != null && (net.usedSlots() < net.totalSlots()
                            || com.kubryan.sfutilitybridge.storage.AdjacentStorageBridge.canAnyEndpointAccept(net.endpoints(), drops, true))) {
                        return true;
                    }
                }
                if (com.kubryan.sfutilitybridge.storage.AdjacentStorageBridge.canBlockAcceptAny(plugin, neighbor, drops, true)) {
                    return true;
                }
            }
        }
        return false;
    }

    private void routeDrop(DestroyerMachine m, Block coreBlock, ItemStack drop) {
        ItemStack remaining = drop.clone();

        // T3+ 優先推入緊鄰之簡易儲物網路，其次四階段安全寫入原版箱／蓬鬆大木桶／無盡儲存／Networks 量子儲存／黏液多格箱
        if (m.tier().supportsExternalPush()) {
            StorageNetworkManager storageMgr = plugin.getStorageNetworkManager();
            List<Block> directStorageBlocks = new ArrayList<>();
            for (Block neighbor : ChunkDestroyerStructure.getExternalNeighborBlocks(coreBlock)) {
                if (remaining == null || remaining.getType().isAir() || remaining.getAmount() <= 0) {
                    return;
                }
                if (!canAccessExternalContainer(m.ownerUuid(), neighbor.getLocation())) {
                    continue;
                }
                if (storageMgr != null && storageMgr.isEnabled() && isStorageNetworkConductor(neighbor)) {
                    StorageNetworkManager.StorageNetwork net = storageMgr.scanNetwork(neighbor);
                    if (net != null) {
                        remaining = storageMgr.insertItem(net, remaining);
                    }
                } else {
                    directStorageBlocks.add(neighbor);
                }
            }
            if (remaining != null && !remaining.getType().isAir() && remaining.getAmount() > 0 && !directStorageBlocks.isEmpty()) {
                remaining = com.kubryan.sfutilitybridge.storage.AdjacentStorageBridge.pushToBlocks(
                        plugin, directStorageBlocks, remaining, null, true
                );
            }
        }

        if (remaining != null && !remaining.getType().isAir() && remaining.getAmount() > 0) {
            mergeIntoSlots(m.outputSlots(), remaining);
            m.markDirty();
        }
    }

    private boolean isStorageNetworkConductor(Block block) {
        try {
            SlimefunItem sf = BlockStorage.check(block);
            return sf != null && StorageNodeType.isNetworkConductor(sf.getId());
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static boolean isPushableVanillaChest(Block block) {
        Material t = block.getType();
        if (t != Material.CHEST && t != Material.TRAPPED_CHEST && t != Material.BARREL) {
            return false;
        }
        try {
            return !BlockStorage.hasBlockInfo(block) && block.getState() instanceof Container;
        } catch (Throwable ignored) {
            return block.getState() instanceof Container;
        }
    }

    private static boolean canFitAllInSlots(ItemStack[] slots, List<ItemStack> drops) {
        ItemStack[] sim = new ItemStack[slots.length];
        for (int i = 0; i < slots.length; i++) {
            sim[i] = (slots[i] != null) ? slots[i].clone() : null;
        }
        for (ItemStack d : drops) {
            if (mergeIntoSlots(sim, d.clone()) > 0) {
                return false;
            }
        }
        return true;
    }

    private static int mergeIntoSlots(ItemStack[] slots, ItemStack toInsert) {
        int remaining = toInsert.getAmount();
        int maxStack = Math.max(1, toInsert.getMaxStackSize());
        for (ItemStack slot : slots) {
            if (remaining <= 0) return 0;
            if (slot != null && !slot.getType().isAir() && slot.isSimilar(toInsert) && slot.getAmount() < maxStack) {
                int space = maxStack - slot.getAmount();
                int add = Math.min(space, remaining);
                slot.setAmount(slot.getAmount() + add);
                remaining -= add;
            }
        }
        for (int i = 0; i < slots.length; i++) {
            if (remaining <= 0) return 0;
            if (slots[i] == null || slots[i].getType().isAir()) {
                int add = Math.min(maxStack, remaining);
                ItemStack placed = toInsert.clone();
                placed.setAmount(add);
                slots[i] = placed;
                remaining -= add;
            }
        }
        return remaining;
    }

    private void spawnThrottledBreakEffect(World w, Block target, BlockData oldData, boolean oreMode) {
        Location center = target.getLocation().add(0.5, 0.5, 0.5);
        if (oreMode) {
            w.spawnParticle(Particle.END_ROD, center, 6, 0.25, 0.25, 0.25, 0.03);
        } else {
            w.spawnParticle(Particle.BLOCK, center, 6, 0.25, 0.25, 0.25, 0.05, oldData);
        }
    }

    private void spawnGantryLaserBeam(World w, Block coreBlock, Block target, ChunkDestroyerTier tier) {
        Particle.DustOptions dust = new Particle.DustOptions(tier.beamColor(), 1.1f);
        Location start = coreBlock.getLocation().add(0.5, 3.0, 0.5);
        Location end = target.getLocation().add(0.5, 0.5, 0.5);
        int steps = 14;
        double dx = (end.getX() - start.getX()) / steps;
        double dy = (end.getY() - start.getY()) / steps;
        double dz = (end.getZ() - start.getZ()) / steps;
        for (int i = 0; i <= steps; i++) {
            w.spawnParticle(Particle.DUST,
                    start.getX() + dx * i,
                    start.getY() + dy * i,
                    start.getZ() + dz * i,
                    1, 0, 0, 0, 0, dust);
        }
    }

    private static boolean hasNearbyPlayer(Location loc, double radiusSq) {
        World w = loc.getWorld();
        if (w == null) return false;
        for (Player p : w.getPlayers()) {
            if (p.getLocation().distanceSquared(loc) <= radiusSq) {
                return true;
            }
        }
        return false;
    }

    private void acquireChunkTicket(DestroyerMachine m, World w) {
        if (!m.isChunkTicketHeld()) {
            try {
                var registry = plugin.getChunkTicketRegistry();
                if (registry != null) {
                    registry.acquire(w.getName(), m.chunkX(), m.chunkZ(), "chunkdestroyer:" + m.blockKey());
                } else {
                    w.addPluginChunkTicket(m.chunkX(), m.chunkZ(), plugin);
                }
                m.setChunkTicketHeld(true);
            } catch (Throwable ex) {
                plugin.getLogger().log(Level.WARNING, "[ChunkDestroyer] 申請單區塊加載票據失敗", ex);
            }
        }
    }

    private void releaseChunkTicket(DestroyerMachine m, World w) {
        if (m.isChunkTicketHeld()) {
            try {
                var registry = plugin.getChunkTicketRegistry();
                if (registry != null) {
                    registry.release(w.getName(), m.chunkX(), m.chunkZ(), "chunkdestroyer:" + m.blockKey());
                } else {
                    w.removePluginChunkTicket(m.chunkX(), m.chunkZ(), plugin);
                }
            } catch (Throwable ignored) {
            }
            m.setChunkTicketHeld(false);
        }
    }

    private void notifyOwner(DestroyerMachine m, String msg) {
        Player p = Bukkit.getPlayer(m.ownerUuid());
        if (p != null && p.isOnline()) {
            p.sendMessage(BaseMenu.colorizeItemText(msg));
        }
    }

    // 防苦力怕／TNT 炸毀核心方塊
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onEntityExplode(EntityExplodeEvent event) {
        event.blockList().removeIf(b -> getMachineAt(b) != null);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBlockExplode(BlockExplodeEvent event) {
        event.blockList().removeIf(b -> getMachineAt(b) != null);
    }
}
