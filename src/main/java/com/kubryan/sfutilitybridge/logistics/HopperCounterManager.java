package com.kubryan.sfutilitybridge.logistics;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import com.kubryan.sfutilitybridge.land.Claim;
import com.kubryan.sfutilitybridge.land.ClaimManager;
import com.kubryan.sfutilitybridge.land.LandFlag;
import com.kubryan.sfutilitybridge.land.LandProtectionListener;
import com.kubryan.sfutilitybridge.logistics.HopperCounterData.PdcKeys;
import com.kubryan.sfutilitybridge.logistics.HopperFilterManager.BlockCoordKey;
import com.kubryan.sfutilitybridge.module.BridgeModule;
import com.kubryan.sfutilitybridge.slimefun.SfuGuideCategoryRegistry;
import io.github.thebusybiscuit.slimefun4.api.items.ItemGroup;
import io.github.thebusybiscuit.slimefun4.api.items.SlimefunItem;
import io.github.thebusybiscuit.slimefun4.api.items.SlimefunItemStack;
import io.github.thebusybiscuit.slimefun4.api.recipes.RecipeType;
import me.mrCookieSlime.Slimefun.api.BlockStorage;
import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.block.Hopper;
import org.bukkit.block.TileState;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.inventory.InventoryMoveItemEvent;
import org.bukkit.event.inventory.InventoryPickupItemEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.server.ServerLoadEvent;
import org.bukkit.event.world.ChunkLoadEvent;
import org.bukkit.event.world.ChunkUnloadEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.scheduler.BukkitTask;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;

/**
 * 漏斗計數器核心管理器（#7）：
 * <ul>
 *     <li>Slimefun LOGISTICS 分類註冊「漏斗計數器」（{@code SFU_HOPPER_COUNTER}），僅認主手操作。</li>
 *     <li>手持計數器蹲下右鍵漏斗開啟 54 格統計 GUI（不影響空手蹲下右鍵開啟 #6 漏斗過濾設定）。</li>
 *     <li>事件監聽嚴格掛於 {@link EventPriority#MONITOR} ＋ {@code ignoreCancelled = true}，永不取消事件，並接收 #6 主動跳格搬運回呼，確保只累計實際進入漏斗的物品。</li>
 *     <li>所有資料存於漏斗 {@link TileState} PDC，平時純記憶體高速累加，定期與關鍵操作即時寫回 PDC。</li>
 * </ul>
 */
public final class HopperCounterManager implements Listener, BridgeModule {

    public static final String COUNTER_ITEM_ID = "SFU_HOPPER_COUNTER";
    private static final long FLUSH_INTERVAL_TICKS = 600L; // 每 30 秒批次寫回異動的 PDC（減少頻繁標記區塊 dirty）

    private final SFUtilityBridge plugin;
    private final PdcKeys pdcKeys;
    /** 所有已載入且曾啟動過的漏斗計數器（包含計數中與已暫停） */
    private final Map<BlockCoordKey, HopperCounterData> loadedCounters = new ConcurrentHashMap<>();
    /** 僅收錄目前 active == true 的漏斗，讓 MONITOR 事件走極速快路徑 */
    private final Map<BlockCoordKey, HopperCounterData> activeCounters = new ConcurrentHashMap<>();
    private final Map<BlockCoordKey, Long> blockEpochs = new ConcurrentHashMap<>();
    private final BiConsumer<Inventory, ItemStack> activeTransferHook;

    private volatile boolean enabled;
    private volatile boolean slimefunPresent;
    private BukkitTask flushTask;

    public HopperCounterManager(SFUtilityBridge plugin) {
        this.plugin = plugin;
        this.pdcKeys = new PdcKeys(plugin);
        this.activeTransferHook = this::onActiveTransferToDestination;
        LogisticsTransferHelper.registerActiveTransferListener(activeTransferHook);
        reload();
    }

    @Override
    public String id() {
        return "hopper-counter";
    }

    @Override
    public String displayName() {
        return "漏斗計數器";
    }

    @Override
    public void reload() {
        flushAllDirty();
        this.enabled = plugin.getConfig().getBoolean("hopper-counter.enabled", true);
        this.slimefunPresent = Bukkit.getPluginManager().isPluginEnabled("Slimefun");
        rebuildLoadedCache();
        restartFlushTask();
        if (this.enabled) {
            HopperMoveEventGuardCheck.checkAndWarnOnce(plugin, displayName());
        }
    }

    @Override
    public void disable() {
        shutdown();
    }

    public void shutdown() {
        stopFlushTask();
        flushAllDirty();
        LogisticsTransferHelper.unregisterActiveTransferListener(activeTransferHook);
        loadedCounters.clear();
        activeCounters.clear();
        blockEpochs.clear();
    }

    public boolean isFeatureEnabled() {
        return enabled;
    }

    public long getBlockEpoch(Location loc) {
        BlockCoordKey key = BlockCoordKey.of(loc);
        return key == null ? 0L : blockEpochs.getOrDefault(key, 0L);
    }

    private void bumpBlockEpoch(BlockCoordKey key) {
        if (key != null) {
            blockEpochs.merge(key, 1L, Long::sum);
        }
    }

    // =========================================================================
    // Slimefun 物品註冊（LOGISTICS 分類）
    // =========================================================================

    public void registerSlimefunItems() {
        ItemGroup group = SfuGuideCategoryRegistry.getSubGroup(plugin, SfuGuideCategoryRegistry.SfuSubCategory.LOGISTICS);

        SlimefunItemStack counterItem = new SlimefunItemStack(
                COUNTER_ITEM_ID,
                Material.CLOCK,
                "&6&l漏斗計數器",
                "&7統計任意原版漏斗的物品總數、分種類與每小時產量",
                "&7支援暫停續計、歸零重計與伺服器重啟保留資料",
                "",
                "&e▸ 主手蹲下右鍵漏斗：&f開啟計數統計介面",
                "&8※ 僅主手有效，與空手蹲下開啟漏斗過濾互不衝突"
        );
        ItemMeta meta = counterItem.getItemMeta();
        if (meta != null) {
            meta.setEnchantmentGlintOverride(true);
            meta.addItemFlags(ItemFlag.HIDE_ENCHANTS, ItemFlag.HIDE_ATTRIBUTES);
            counterItem.setItemMeta(meta);
        }

        ItemStack[] recipe = {
                null, new ItemStack(Material.IRON_INGOT), null,
                new ItemStack(Material.REDSTONE), new ItemStack(Material.HOPPER), new ItemStack(Material.REDSTONE),
                null, new ItemStack(Material.CLOCK), null
        };
        new SlimefunItem(group, counterItem, RecipeType.ENHANCED_CRAFTING_TABLE, recipe).register(plugin);
    }

    public static boolean isCounterTool(ItemStack item) {
        if (item == null || item.getType().isAir()) {
            return false;
        }
        try {
            SlimefunItem sf = SlimefunItem.getByItem(item);
            return sf != null && COUNTER_ITEM_ID.equalsIgnoreCase(sf.getId());
        } catch (Throwable ignored) {
            return false;
        }
    }

    // =========================================================================
    // 快取、PDC 讀寫與定期寫回
    // =========================================================================

    public void rebuildLoadedCache() {
        loadedCounters.clear();
        activeCounters.clear();
        for (World world : Bukkit.getWorlds()) {
            for (Chunk chunk : world.getLoadedChunks()) {
                scanChunkTileEntities(chunk);
            }
        }
    }

    private void scanChunkTileEntities(Chunk chunk) {
        if (chunk == null || !chunk.isLoaded()) {
            return;
        }
        for (BlockState state : chunk.getTileEntities(false)) {
            if (!(state instanceof Hopper)) {
                continue;
            }
            TileState tile = (TileState) state;
            HopperCounterData data = HopperCounterData.readFromTilePdc(tile.getPersistentDataContainer(), pdcKeys);
            if (data != null && data.isEverStarted()) {
                BlockCoordKey key = BlockCoordKey.of(state.getLocation());
                if (key != null) {
                    loadedCounters.put(key, data);
                    if (data.isActive()) {
                        activeCounters.put(key, data);
                    }
                }
            }
        }
    }

    private void restartFlushTask() {
        stopFlushTask();
        if (!enabled) {
            return;
        }
        this.flushTask = Bukkit.getScheduler().runTaskTimer(plugin, this::flushAllDirty, FLUSH_INTERVAL_TICKS, FLUSH_INTERVAL_TICKS);
    }

    private void stopFlushTask() {
        if (flushTask != null) {
            flushTask.cancel();
            flushTask = null;
        }
    }

    public void flushAllDirty() {
        for (Map.Entry<BlockCoordKey, HopperCounterData> entry : loadedCounters.entrySet()) {
            HopperCounterData data = entry.getValue();
            if (data.isDirty()) {
                writeCounterToBlockIfLoaded(entry.getKey(), data);
            }
        }
    }

    private void writeCounterToBlockIfLoaded(BlockCoordKey key, HopperCounterData data) {
        World world = Bukkit.getWorld(key.worldId());
        if (world == null || !world.isChunkLoaded(key.x() >> 4, key.z() >> 4)) {
            return;
        }
        Block block = world.getBlockAt(key.x(), key.y(), key.z());
        if (block.getType() != Material.HOPPER) {
            return;
        }
        if (block.getState() instanceof TileState tile) {
            data.writeToTilePdc(tile.getPersistentDataContainer(), pdcKeys);
            tile.update(true, false);
        }
    }

    public HopperCounterData getCachedCounter(Location loc) {
        BlockCoordKey key = BlockCoordKey.of(loc);
        return key == null ? null : loadedCounters.get(key);
    }

    public HopperCounterData getOrEmptyForMenu(Block hopperBlock) {
        BlockCoordKey key = BlockCoordKey.of(hopperBlock);
        if (key == null) {
            return new HopperCounterData();
        }
        HopperCounterData existing = loadedCounters.get(key);
        if (existing != null) {
            return existing;
        }
        if (hopperBlock.getState() instanceof TileState tile) {
            HopperCounterData fromPdc = HopperCounterData.readFromTilePdc(tile.getPersistentDataContainer(), pdcKeys);
            if (fromPdc != null && fromPdc.isEverStarted()) {
                loadedCounters.put(key, fromPdc);
                if (fromPdc.isActive()) {
                    activeCounters.put(key, fromPdc);
                }
                return fromPdc;
            }
        }
        return new HopperCounterData();
    }

    public boolean toggleCounter(Block hopperBlock) {
        BlockCoordKey key = BlockCoordKey.of(hopperBlock);
        if (key == null) {
            return false;
        }
        HopperCounterData data = loadedCounters.computeIfAbsent(key, k -> getOrEmptyForMenu(hopperBlock));
        long now = System.currentTimeMillis();
        if (data.isActive()) {
            data.pause(now);
            activeCounters.remove(key);
        } else {
            data.start(now);
            activeCounters.put(key, data);
        }
        writeCounterToBlockIfLoaded(key, data);
        return data.isActive();
    }

    public void resetCounter(Block hopperBlock) {
        BlockCoordKey key = BlockCoordKey.of(hopperBlock);
        if (key == null) {
            return;
        }
        HopperCounterData data = loadedCounters.get(key);
        if (data == null) {
            return;
        }
        data.reset(System.currentTimeMillis());
        writeCounterToBlockIfLoaded(key, data);
    }

    // =========================================================================
    // 玩家互動：主手手持計數器蹲下右鍵漏斗開啟 GUI
    // =========================================================================

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPlayerInteract(PlayerInteractEvent event) {
        if (!enabled || event.getHand() != EquipmentSlot.HAND) {
            return;
        }
        if (event.getAction() != Action.RIGHT_CLICK_BLOCK) {
            return;
        }
        Block block = event.getClickedBlock();
        if (block == null || block.getType() != Material.HOPPER) {
            return;
        }
        Player player = event.getPlayer();
        if (!player.isSneaking()) {
            return;
        }
        if (plugin.getSoulProjectionManager() != null && plugin.getSoulProjectionManager().isProjecting(player)) {
            return;
        }
        ItemStack mainHand = player.getInventory().getItemInMainHand();
        if (!isCounterTool(mainHand)) {
            return;
        }
        if (isSlimefunBlock(block)) {
            return;
        }

        event.setCancelled(true);
        player.playSound(block.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 1.25f);
        new HopperCounterMenu(plugin, this, player, block).open();
    }

    public boolean canControlCounterQuiet(Player player, Block block) {
        if (player == null || block == null) {
            return false;
        }
        GameMode mode = player.getGameMode();
        if (mode == GameMode.ADVENTURE || mode == GameMode.SPECTATOR) {
            return false;
        }
        if (plugin.getSoulProjectionManager() != null && plugin.getSoulProjectionManager().isProjecting(player)) {
            return false;
        }
        ClaimManager cm = plugin.getClaimManager();
        if (cm != null && cm.settings().isEnabled()) {
            Claim claim = cm.getClaimAt(block.getLocation());
            if (claim != null && !LandProtectionListener.canBreakOrPlace(cm, player, claim, LandFlag.PLACE)) {
                return false;
            }
        }
        return true;
    }

    public boolean canControlCounterWithNotice(Player player, Block block) {
        if (player == null || block == null) {
            return false;
        }
        GameMode mode = player.getGameMode();
        if (mode == GameMode.ADVENTURE || mode == GameMode.SPECTATOR) {
            player.sendActionBar(BaseMenu.colorizeItemText("&c冒險或旁觀模式無法操控計數器（僅供查看）。"));
            return false;
        }
        if (plugin.getSoulProjectionManager() != null && plugin.getSoulProjectionManager().isProjecting(player)) {
            player.sendActionBar(BaseMenu.colorizeItemText("&c靈魂出竅狀態下無法操控計數器（僅供查看）。"));
            return false;
        }
        ClaimManager cm = plugin.getClaimManager();
        if (cm != null && cm.settings().isEnabled()) {
            Claim claim = cm.getClaimAt(block.getLocation());
            if (claim != null && !LandProtectionListener.canBreakOrPlace(cm, player, claim, LandFlag.PLACE)) {
                BaseMenu.sendConfigMessage(plugin, player, "messages.hopper-counter-no-land-permission",
                        "&c你在此領地沒有建築權限，只能查看統計，無法啟動、暫停或歸零。");
                return false;
            }
        }
        return true;
    }

    private boolean isSlimefunBlock(Block block) {
        if (!slimefunPresent || block == null) {
            return false;
        }
        try {
            return BlockStorage.hasBlockInfo(block);
        } catch (Throwable ignored) {
            return false;
        }
    }

    // =========================================================================
    // 計數事件（EventPriority.MONITOR + ignoreCancelled = true，永不取消事件）
    // =========================================================================

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onInventoryPickup(InventoryPickupItemEvent event) {
        if (!enabled || activeCounters.isEmpty()) {
            return;
        }
        BlockCoordKey key = BlockCoordKey.of(event.getInventory().getLocation());
        if (key == null) {
            return;
        }
        HopperCounterData counter = activeCounters.get(key);
        if (counter == null || !counter.isActive()) {
            return;
        }
        ItemStack stack = event.getItem().getItemStack();
        counter.recordItem(stack, stack.getAmount());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onInventoryMove(InventoryMoveItemEvent event) {
        if (!enabled || activeCounters.isEmpty()) {
            return;
        }
        BlockCoordKey destKey = BlockCoordKey.of(event.getDestination().getLocation());
        if (destKey == null) {
            return;
        }
        HopperCounterData counter = activeCounters.get(destKey);
        if (counter == null || !counter.isActive()) {
            return;
        }
        ItemStack item = event.getItem();
        counter.recordItem(item, item.getAmount());
    }

    /**
     * 接收來自 #6 漏斗過濾智慧跳格主動搬運的實際移入通知，確保跳格搬進漏斗的物品也被精準統計（絕不重算）。
     */
    private void onActiveTransferToDestination(Inventory destination, ItemStack movedItem) {
        if (!enabled || activeCounters.isEmpty() || destination == null || movedItem == null) {
            return;
        }
        BlockCoordKey destKey = BlockCoordKey.of(destination.getLocation());
        if (destKey == null) {
            return;
        }
        HopperCounterData counter = activeCounters.get(destKey);
        if (counter == null || !counter.isActive()) {
            return;
        }
        counter.recordItem(movedItem, movedItem.getAmount());
    }

    // =========================================================================
    // 區塊與方塊生命週期同步
    // =========================================================================

    @EventHandler
    public void onServerLoad(ServerLoadEvent event) {
        this.slimefunPresent = Bukkit.getPluginManager().isPluginEnabled("Slimefun");
        rebuildLoadedCache();
        if (this.enabled) {
            HopperMoveEventGuardCheck.checkAndWarnOnce(plugin, displayName());
        }
    }

    @EventHandler
    public void onChunkLoad(ChunkLoadEvent event) {
        scanChunkTileEntities(event.getChunk());
    }

    @EventHandler
    public void onChunkUnload(ChunkUnloadEvent event) {
        Chunk chunk = event.getChunk();
        UUID worldId = chunk.getWorld().getUID();
        int cx = chunk.getX();
        int cz = chunk.getZ();

        loadedCounters.entrySet().removeIf(entry -> {
            BlockCoordKey k = entry.getKey();
            if (k.worldId().equals(worldId) && (k.x() >> 4) == cx && (k.z() >> 4) == cz) {
                if (entry.getValue().isDirty()) {
                    writeCounterToBlockIfLoaded(k, entry.getValue());
                }
                activeCounters.remove(k);
                return true;
            }
            return false;
        });
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBlockBreak(BlockBreakEvent event) {
        if (event.getBlock().getType() == Material.HOPPER) {
            evictBlock(event.getBlock());
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBlockExplode(BlockExplodeEvent event) {
        for (Block block : event.blockList()) {
            if (block.getType() == Material.HOPPER) {
                evictBlock(block);
            }
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onEntityExplode(EntityExplodeEvent event) {
        for (Block block : event.blockList()) {
            if (block.getType() == Material.HOPPER) {
                evictBlock(block);
            }
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBlockPlace(BlockPlaceEvent event) {
        if (event.getBlockPlaced().getType() == Material.HOPPER) {
            evictBlock(event.getBlockPlaced());
        }
    }

    private void evictBlock(Block block) {
        BlockCoordKey key = BlockCoordKey.of(block);
        if (key != null) {
            loadedCounters.remove(key);
            activeCounters.remove(key);
            bumpBlockEpoch(key);
        }
    }
}
