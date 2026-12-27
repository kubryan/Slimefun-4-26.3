package com.kubryan.sfutilitybridge.workbench;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import com.kubryan.sfutilitybridge.land.Claim;
import com.kubryan.sfutilitybridge.land.ClaimManager;
import com.kubryan.sfutilitybridge.land.LandFlag;
import com.kubryan.sfutilitybridge.module.BridgeModule;
import me.mrCookieSlime.Slimefun.api.BlockStorage;
import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.Display;
import org.bukkit.entity.HumanEntity;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockBurnEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.block.BlockPistonExtendEvent;
import org.bukkit.event.block.BlockPistonRetractEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.world.ChunkLoadEvent;
import org.bukkit.event.world.ChunkUnloadEvent;
import org.bukkit.inventory.CraftingInventory;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.Transformation;
import org.jetbrains.annotations.Nullable;
import org.joml.AxisAngle4f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 原版工作檯物品留存系統（模組 Crafting Station 手感）：
 * <ul>
 *     <li>關閉原版 {@link Material#CRAFTING_TABLE} 介面時，3×3 合成格內材料將安全留存在該工作檯中，不再彈回玩家背包。</li>
 *     <li>可選擇於桌面即時渲染 3×3 迷你留存物品預覽（{@link ItemDisplay}、{@code setPersistent(false)}，無鬼實體風險）。</li>
 *     <li>單一所有權防複製設計：開啟期間物品僅存於開啟者 {@link CraftingInventory} 並鎖定同方塊單人使用；
 *         破壞、爆炸、燒毀或關服皆原子結算一次掉落／落盤，絕不重複生成或吞物。</li>
 *     <li>完整排除隨身工作檯（如 {@code /craft}）、黏液科技方塊（如合成終端）與黏液科技多方塊結構，並於留存材料時尊重領地 {@link LandFlag#CONTAINER} 權限。</li>
 * </ul>
 */
public final class PersistentWorkbenchManager implements BridgeModule, Listener {

    public static final int MATRIX_SIZE = 9;
    private static final double[] GRID_OFFSETS = {0.28, 0.50, 0.72};

    private static final Transformation FLAT_ITEM_TRANSFORM = new Transformation(
            new Vector3f(0f, 0f, 0f),
            new AxisAngle4f((float) Math.toRadians(90.0), 1f, 0f, 0f),
            new Vector3f(0.20f, 0.20f, 0.20f),
            new AxisAngle4f()
    );

    private static final Transformation BLOCK_ITEM_TRANSFORM = new Transformation(
            new Vector3f(0f, 0f, 0f),
            new AxisAngle4f(),
            new Vector3f(0.17f, 0.17f, 0.17f),
            new AxisAngle4f()
    );

    public record BlockKey(String world, int x, int y, int z) {
        public String encode() {
            return world + "," + x + "," + y + "," + z;
        }

        public static @Nullable BlockKey decode(@Nullable String raw) {
            if (raw == null || raw.isBlank()) return null;
            int c3 = raw.lastIndexOf(',');
            if (c3 <= 0) return null;
            int c2 = raw.lastIndexOf(',', c3 - 1);
            if (c2 <= 0) return null;
            int c1 = raw.lastIndexOf(',', c2 - 1);
            if (c1 <= 0) return null;
            try {
                String world = raw.substring(0, c1);
                if (world.isBlank()) return null;
                int x = Integer.parseInt(raw.substring(c1 + 1, c2));
                int y = Integer.parseInt(raw.substring(c2 + 1, c3));
                int z = Integer.parseInt(raw.substring(c3 + 1));
                return new BlockKey(world, x, y, z);
            } catch (NumberFormatException ignored) {
                return null;
            }
        }

        public static @Nullable BlockKey of(@Nullable Block block) {
            if (block == null || block.getWorld() == null) return null;
            return new BlockKey(block.getWorld().getName(), block.getX(), block.getY(), block.getZ());
        }

        public static @Nullable BlockKey of(@Nullable Location loc) {
            if (loc == null || loc.getWorld() == null) return null;
            return new BlockKey(loc.getWorld().getName(), loc.getBlockX(), loc.getBlockY(), loc.getBlockZ());
        }

        public int chunkX() {
            return x >> 4;
        }

        public int chunkZ() {
            return z >> 4;
        }
    }

    /** 供 Jade HUD 讀取的工作檯留存摘要。 */
    public record HudSummary(int occupiedSlots, int totalItems, @Nullable String activeUserName) {
    }

    private record PendingOpen(BlockKey key, int tick) {
    }

    private record ActiveSession(
            UUID playerUuid,
            String playerName,
            BlockKey key,
            CraftingInventory inventory
    ) {
    }

    private final SFUtilityBridge plugin;
    private final PersistentWorkbenchRepository repository;
    private final Map<BlockKey, ItemStack[]> storedTables = new ConcurrentHashMap<>();
    private final Map<UUID, PendingOpen> pendingOpens = new ConcurrentHashMap<>();
    private final Map<UUID, ActiveSession> activeSessionsByPlayer = new ConcurrentHashMap<>();
    private final Map<BlockKey, ActiveSession> activeSessionsByBlock = new ConcurrentHashMap<>();
    private final Map<BlockKey, List<ItemDisplay>> spawnedDisplays = new ConcurrentHashMap<>();

    private volatile boolean enabled = true;
    private volatile boolean showTabletopItems = true;
    private volatile boolean slimefunPresent = false;
    private boolean initialized = false;

    public PersistentWorkbenchManager(SFUtilityBridge plugin) {
        this.plugin = plugin;
        this.repository = new PersistentWorkbenchRepository(plugin, plugin.getDatabaseManager());
        reload();
    }

    public void initializeDatabase() {
        this.slimefunPresent = Bukkit.getPluginManager().isPluginEnabled("Slimefun");
        this.repository.initialize();
        Map<BlockKey, ItemStack[]> loaded = this.repository.loadAllSync();
        storedTables.clear();
        storedTables.putAll(loaded);
        this.initialized = true;
        if (enabled && showTabletopItems) {
            respawnAllLoadedDisplays();
        }
    }

    @Override
    public String id() {
        return "persistent-workbench";
    }

    @Override
    public String displayName() {
        return "工作檯物品留存";
    }

    public boolean isFeatureEnabled() {
        return enabled;
    }

    @Override
    public void reload() {
        boolean prevDisplay = this.showTabletopItems;
        this.enabled = plugin.getConfig().getBoolean("persistent-workbench.enabled", true);
        this.showTabletopItems = plugin.getConfig().getBoolean("persistent-workbench.show-tabletop-items", true);
        this.slimefunPresent = Bukkit.getPluginManager().isPluginEnabled("Slimefun");

        if (!enabled) {
            flushAllSessions(false);
            despawnAllDisplays();
            return;
        }
        if (initialized) {
            if (showTabletopItems) {
                respawnAllLoadedDisplays();
            } else if (prevDisplay) {
                despawnAllDisplays();
            }
        }
    }

    public void shutdown() {
        flushAllSessions(true);
        despawnAllDisplays();
        if (initialized) {
            repository.saveAllSync(new HashMap<>(storedTables));
        }
        pendingOpens.clear();
    }

    /** 供 Jade HUD 查詢指定工作檯目前是否留存材料或有人使用中。 */
    public @Nullable HudSummary inspectTable(@Nullable Block block) {
        if (!enabled || block == null || block.getType() != Material.CRAFTING_TABLE) {
            return null;
        }
        BlockKey key = BlockKey.of(block);
        if (key == null) return null;

        ActiveSession session = activeSessionsByBlock.get(key);
        if (session != null) {
            ItemStack[] matrix = session.inventory().getMatrix();
            return new HudSummary(countOccupiedSlots(matrix), countTotalItems(matrix), session.playerName());
        }
        ItemStack[] stored = storedTables.get(key);
        if (stored == null || !hasAnyItem(stored)) {
            return null;
        }
        return new HudSummary(countOccupiedSlots(stored), countTotalItems(stored), null);
    }

    // ==================== 事件處理 ====================

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onPlayerInteract(PlayerInteractEvent event) {
        if (!enabled) return;
        if (event.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        if (event.getHand() != EquipmentSlot.HAND) return;
        if (event.useInteractedBlock() == Event.Result.DENY) return;

        Block block = event.getClickedBlock();
        if (block == null || block.getType() != Material.CRAFTING_TABLE) return;

        Player player = event.getPlayer();
        // 潛行且手持物品時原版會直接放置方塊而非開啟工作檯
        if (player.isSneaking()
                && (!isEmptyStack(player.getInventory().getItemInMainHand())
                || !isEmptyStack(player.getInventory().getItemInOffHand()))) {
            return;
        }
        if (isSlimefunCustomBlock(block)) return;

        BlockKey key = BlockKey.of(block);
        if (key == null) return;

        // 領地容器保護：工作檯目前留存物品（或有人使用中）時，非容器權限訪客不可開啟拿取
        boolean hasStoredOrActive = storedTables.containsKey(key) || activeSessionsByBlock.containsKey(key);
        if (hasStoredOrActive && !canAccessContainer(player, block)) {
            event.setUseInteractedBlock(Event.Result.DENY);
            event.setCancelled(true);
            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.7f, 1.0f);
            player.sendActionBar(BaseMenu.colorizeItemText("&c[留存工作檯] &f此工作檯內留有材料，您在此領地沒有容器權限。"));
            return;
        }

        // 多人防複製鎖：同一張工作檯一次僅限一位玩家操作
        ActiveSession occupant = activeSessionsByBlock.get(key);
        if (occupant != null && !occupant.playerUuid().equals(player.getUniqueId())) {
            Player other = Bukkit.getPlayer(occupant.playerUuid());
            if (other != null && other.isOnline()
                    && other.getOpenInventory().getTopInventory() == occupant.inventory()) {
                event.setUseInteractedBlock(Event.Result.DENY);
                event.setCancelled(true);
                player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.7f, 1.1f);
                player.sendActionBar(BaseMenu.colorizeItemText(
                        "&e[留存工作檯] &f此工作檯正由 &b" + occupant.playerName() + " &f使用中，請稍候。"));
                return;
            }
            // 若前一位使用者的介面已異常失效，主動清掉殘留鎖定
            cleanupStaleSession(occupant);
        }

        pendingOpens.put(player.getUniqueId(), new PendingOpen(key, Bukkit.getCurrentTick()));
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onInventoryOpen(InventoryOpenEvent event) {
        if (!enabled) return;
        if (event.getInventory().getType() != InventoryType.WORKBENCH) return;
        if (!(event.getInventory() instanceof CraftingInventory craftingInv)) return;
        if (!(event.getPlayer() instanceof Player player)) return;

        BlockKey key = resolvePhysicalWorkbenchKey(player, craftingInv);
        if (key == null) {
            return;
        }

        // 防止併發競態：若極短時間內被他人搶先開啟，直接取消以守住單一所有權
        ActiveSession existing = activeSessionsByBlock.get(key);
        if (existing != null && !existing.playerUuid().equals(player.getUniqueId())) {
            Player other = Bukkit.getPlayer(existing.playerUuid());
            if (other != null && other.isOnline()
                    && other.getOpenInventory().getTopInventory() == existing.inventory()) {
                Bukkit.getScheduler().runTask(plugin, () -> player.closeInventory());
                return;
            }
            cleanupStaleSession(existing);
        }

        ActiveSession session = new ActiveSession(player.getUniqueId(), player.getName(), key, craftingInv);
        activeSessionsByPlayer.put(player.getUniqueId(), session);
        activeSessionsByBlock.put(key, session);
        despawnDisplay(key);

        // Checkout 語意：從儲存表取出，確保運行時物品只存在於單一位置（零複製）
        ItemStack[] saved = storedTables.remove(key);
        if (saved != null && hasAnyItem(saved)) {
            craftingInv.setMatrix(cloneMatrix(saved));
            // 下一個 tick 保底同步一次配方產物與客戶端畫面（相容 Java 與 Geyser 基岩版）
            Bukkit.getScheduler().runTask(plugin, () -> {
                ActiveSession current = activeSessionsByPlayer.get(player.getUniqueId());
                if (current == null || current != session || !player.isOnline()) return;
                if (player.getOpenInventory().getTopInventory() != craftingInv) return;
                if (isEmptyStack(craftingInv.getResult()) && hasAnyItem(craftingInv.getMatrix())) {
                    craftingInv.setMatrix(craftingInv.getMatrix());
                }
                player.updateInventory();
            });
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onInventoryClose(InventoryCloseEvent event) {
        HumanEntity human = event.getPlayer();
        ActiveSession session = activeSessionsByPlayer.remove(human.getUniqueId());
        if (session == null) return;
        if (session.inventory() != event.getInventory()) {
            activeSessionsByPlayer.put(human.getUniqueId(), session);
            return;
        }
        activeSessionsByBlock.remove(session.key(), session);

        if (!enabled) {
            return;
        }

        // 確認方塊仍為原版工作檯；若方塊已意外消失則不清空矩陣，交由原版將物品退還給玩家
        Block block = resolveBlock(session.key());
        if (block == null || block.getType() != Material.CRAFTING_TABLE || isSlimefunCustomBlock(block)) {
            repository.deleteAsync(session.key());
            despawnDisplay(session.key());
            return;
        }

        ItemStack[] snapshot = normalizeMatrix(session.inventory().getMatrix());
        // 在原版 CraftingMenu.removed() 執行前清空 3×3 矩陣，使原版不再將材料彈回背包（游標上手持物仍會安全退還）
        session.inventory().setMatrix(new ItemStack[MATRIX_SIZE]);
        session.inventory().setResult(null);

        if (hasAnyItem(snapshot)) {
            storedTables.put(session.key(), snapshot);
            repository.upsertAsync(session.key(), snapshot);
            if (showTabletopItems) {
                spawnDisplay(block, session.key(), snapshot);
            }
        } else {
            storedTables.remove(session.key());
            repository.deleteAsync(session.key());
            despawnDisplay(session.key());
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerQuit(PlayerQuitEvent event) {
        UUID uuid = event.getPlayer().getUniqueId();
        pendingOpens.remove(uuid);
        ActiveSession session = activeSessionsByPlayer.remove(uuid);
        if (session != null) {
            activeSessionsByBlock.remove(session.key(), session);
            flushSingleSession(session, false);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBlockBreak(BlockBreakEvent event) {
        Block block = event.getBlock();
        if (block.getType() != Material.CRAFTING_TABLE) return;
        releaseAndDropTable(block);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBlockExplode(BlockExplodeEvent event) {
        for (Block block : event.blockList()) {
            if (block.getType() == Material.CRAFTING_TABLE) {
                releaseAndDropTable(block);
            }
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onEntityExplode(EntityExplodeEvent event) {
        for (Block block : event.blockList()) {
            if (block.getType() == Material.CRAFTING_TABLE) {
                releaseAndDropTable(block);
            }
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBlockBurn(BlockBurnEvent event) {
        Block block = event.getBlock();
        if (block.getType() == Material.CRAFTING_TABLE) {
            releaseAndDropTable(block);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPistonExtend(BlockPistonExtendEvent event) {
        for (Block block : event.getBlocks()) {
            if (isTrackedWorkbench(block)) {
                event.setCancelled(true);
                return;
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPistonRetract(BlockPistonRetractEvent event) {
        for (Block block : event.getBlocks()) {
            if (isTrackedWorkbench(block)) {
                event.setCancelled(true);
                return;
            }
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onChunkLoad(ChunkLoadEvent event) {
        if (!enabled || !showTabletopItems) return;
        Chunk chunk = event.getChunk();
        String worldName = chunk.getWorld().getName();
        int cx = chunk.getX();
        int cz = chunk.getZ();
        for (Map.Entry<BlockKey, ItemStack[]> entry : storedTables.entrySet()) {
            BlockKey key = entry.getKey();
            if (key.chunkX() == cx && key.chunkZ() == cz && key.world().equals(worldName)) {
                if (activeSessionsByBlock.containsKey(key)) continue;
                Block block = chunk.getWorld().getBlockAt(key.x(), key.y(), key.z());
                if (block.getType() == Material.CRAFTING_TABLE && !isSlimefunCustomBlock(block)) {
                    spawnDisplay(block, key, entry.getValue());
                }
            }
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onChunkUnload(ChunkUnloadEvent event) {
        Chunk chunk = event.getChunk();
        String worldName = chunk.getWorld().getName();
        int cx = chunk.getX();
        int cz = chunk.getZ();
        for (BlockKey key : List.copyOf(spawnedDisplays.keySet())) {
            if (key.chunkX() == cx && key.chunkZ() == cz && key.world().equals(worldName)) {
                despawnDisplay(key);
            }
        }
    }

    // ==================== 核心輔助與防複製邏輯 ====================

    private @Nullable BlockKey resolvePhysicalWorkbenchKey(Player player, CraftingInventory craftingInv) {
        PendingOpen pending = pendingOpens.remove(player.getUniqueId());
        if (pending != null && Math.abs(Bukkit.getCurrentTick() - pending.tick()) <= 2) {
            Block pendingBlock = resolveBlock(pending.key());
            if (pendingBlock != null
                    && pendingBlock.getType() == Material.CRAFTING_TABLE
                    && !isSlimefunCustomBlock(pendingBlock)) {
                return pending.key();
            }
        }

        // 備援檢查 CraftingInventory 自身座標（可排除 Essentials /craft 等虛擬工作檯）
        Location invLoc = craftingInv.getLocation();
        if (invLoc == null || invLoc.getWorld() == null) {
            return null;
        }
        Block block = invLoc.getBlock();
        if (block.getType() != Material.CRAFTING_TABLE || isSlimefunCustomBlock(block)) {
            return null;
        }
        return BlockKey.of(block);
    }

    private void releaseAndDropTable(Block block) {
        BlockKey key = BlockKey.of(block);
        if (key == null) return;

        ItemStack[] toDrop = null;
        ActiveSession session = activeSessionsByBlock.remove(key);
        if (session != null) {
            activeSessionsByPlayer.remove(session.playerUuid(), session);
            toDrop = normalizeMatrix(session.inventory().getMatrix());
            // 先清空再關閉介面，確保原版不會把物品再退給玩家一次（零複製）
            session.inventory().setMatrix(new ItemStack[MATRIX_SIZE]);
            session.inventory().setResult(null);
            Player occupant = Bukkit.getPlayer(session.playerUuid());
            if (occupant != null && occupant.isOnline()
                    && occupant.getOpenInventory().getTopInventory() == session.inventory()) {
                occupant.closeInventory();
            }
        } else {
            toDrop = storedTables.remove(key);
        }

        despawnDisplay(key);
        repository.deleteAsync(key);

        if (toDrop == null || !hasAnyItem(toDrop)) {
            return;
        }
        Location dropLoc = block.getLocation().add(0.5, 0.5, 0.5);
        World world = block.getWorld();
        for (ItemStack item : toDrop) {
            if (!isEmptyStack(item)) {
                world.dropItemNaturally(dropLoc, item.clone());
            }
        }
    }

    private void flushAllSessions(boolean synchronousShutdown) {
        List<ActiveSession> sessions = new ArrayList<>(activeSessionsByPlayer.values());
        activeSessionsByPlayer.clear();
        activeSessionsByBlock.clear();
        for (ActiveSession session : sessions) {
            flushSingleSession(session, synchronousShutdown);
        }
    }

    private void flushSingleSession(ActiveSession session, boolean synchronousShutdown) {
        ItemStack[] snapshot = normalizeMatrix(session.inventory().getMatrix());
        session.inventory().setMatrix(new ItemStack[MATRIX_SIZE]);
        session.inventory().setResult(null);

        Player player = Bukkit.getPlayer(session.playerUuid());
        if (player != null && player.isOnline()
                && player.getOpenInventory().getTopInventory() == session.inventory()) {
            player.closeInventory();
        }

        if (hasAnyItem(snapshot)) {
            storedTables.put(session.key(), snapshot);
            if (!synchronousShutdown) {
                repository.upsertAsync(session.key(), snapshot);
            }
        } else {
            storedTables.remove(session.key());
            if (!synchronousShutdown) {
                repository.deleteAsync(session.key());
            }
        }
    }

    private void cleanupStaleSession(ActiveSession stale) {
        activeSessionsByBlock.remove(stale.key(), stale);
        activeSessionsByPlayer.remove(stale.playerUuid(), stale);
        ItemStack[] snapshot = normalizeMatrix(stale.inventory().getMatrix());
        stale.inventory().setMatrix(new ItemStack[MATRIX_SIZE]);
        stale.inventory().setResult(null);
        if (hasAnyItem(snapshot)) {
            storedTables.put(stale.key(), snapshot);
            repository.upsertAsync(stale.key(), snapshot);
        }
    }

    private boolean isTrackedWorkbench(@Nullable Block block) {
        if (block == null || block.getType() != Material.CRAFTING_TABLE) {
            return false;
        }
        BlockKey key = BlockKey.of(block);
        if (key == null) return false;
        return activeSessionsByBlock.containsKey(key) || storedTables.containsKey(key);
    }

    private boolean isSlimefunCustomBlock(Block block) {
        if (!slimefunPresent) return false;
        try {
            return BlockStorage.hasBlockInfo(block);
        } catch (Throwable ignored) {
            return false;
        }
    }

    private boolean canAccessContainer(Player player, Block block) {
        ClaimManager cm = plugin.getClaimManager();
        if (cm == null || !cm.settings().isEnabled()) {
            return true;
        }
        Claim claim = cm.getClaimAt(block.getLocation());
        if (claim == null) {
            return true;
        }
        return cm.flagResolver().isAllowed(player, claim, LandFlag.CONTAINER);
    }

    private @Nullable Block resolveBlock(BlockKey key) {
        World world = Bukkit.getWorld(key.world());
        if (world == null) return null;
        if (!world.isChunkLoaded(key.chunkX(), key.chunkZ())) return null;
        return world.getBlockAt(key.x(), key.y(), key.z());
    }

    // ==================== 桌面 3D 留存物品預覽 ====================

    private void respawnAllLoadedDisplays() {
        despawnAllDisplays();
        if (!enabled || !showTabletopItems) return;
        for (Map.Entry<BlockKey, ItemStack[]> entry : storedTables.entrySet()) {
            BlockKey key = entry.getKey();
            if (activeSessionsByBlock.containsKey(key)) continue;
            Block block = resolveBlock(key);
            if (block != null && block.getType() == Material.CRAFTING_TABLE && !isSlimefunCustomBlock(block)) {
                spawnDisplay(block, key, entry.getValue());
            }
        }
    }

    private void spawnDisplay(Block block, BlockKey key, ItemStack[] matrix) {
        despawnDisplay(key);
        if (!enabled || !showTabletopItems || !hasAnyItem(matrix)) return;
        if (block.getRelative(BlockFace.UP).getType().isOccluding()) {
            return;
        }

        World world = block.getWorld();
        List<ItemDisplay> displays = new ArrayList<>();
        for (int slot = 0; slot < MATRIX_SIZE; slot++) {
            ItemStack item = matrix[slot];
            if (isEmptyStack(item)) continue;
            double[] offset = slotGridOffset(slot);
            boolean isBlockItem = item.getType().isBlock();
            double yOffset = isBlockItem ? 1.075 : 1.015;
            Location loc = new Location(world, key.x() + offset[0], key.y() + yOffset, key.z() + offset[1]);
            ItemStack displayStack = item.asOne();
            ItemDisplay entity = world.spawn(loc, ItemDisplay.class, d -> {
                d.setPersistent(false);
                d.setItemStack(displayStack);
                d.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.FIXED);
                d.setBillboard(Display.Billboard.FIXED);
                d.setViewRange(0.35f);
                d.setTransformation(isBlockItem ? BLOCK_ITEM_TRANSFORM : FLAT_ITEM_TRANSFORM);
            });
            displays.add(entity);
        }
        if (!displays.isEmpty()) {
            spawnedDisplays.put(key, displays);
        }
    }

    private void despawnDisplay(BlockKey key) {
        List<ItemDisplay> list = spawnedDisplays.remove(key);
        if (list == null) return;
        for (ItemDisplay display : list) {
            if (display != null && display.isValid()) {
                display.remove();
            }
        }
    }

    private void despawnAllDisplays() {
        for (BlockKey key : List.copyOf(spawnedDisplays.keySet())) {
            despawnDisplay(key);
        }
    }

    // ==================== 純邏輯工具（可離線單元測試） ====================

    public static boolean isEmptyStack(@Nullable ItemStack item) {
        if (item == null || item.getAmount() <= 0) {
            return true;
        }
        Material mat = item.getType();
        return mat == Material.AIR || mat == Material.CAVE_AIR || mat == Material.VOID_AIR;
    }

    public static ItemStack[] normalizeMatrix(@Nullable ItemStack[] raw) {
        ItemStack[] out = new ItemStack[MATRIX_SIZE];
        if (raw == null) return out;
        int len = Math.min(raw.length, MATRIX_SIZE);
        for (int i = 0; i < len; i++) {
            ItemStack item = raw[i];
            if (!isEmptyStack(item)) {
                out[i] = item.clone();
            }
        }
        return out;
    }

    public static ItemStack[] cloneMatrix(@Nullable ItemStack[] raw) {
        return normalizeMatrix(raw);
    }

    public static boolean hasAnyItem(@Nullable ItemStack[] matrix) {
        if (matrix == null) return false;
        for (ItemStack item : matrix) {
            if (!isEmptyStack(item)) {
                return true;
            }
        }
        return false;
    }

    public static int countOccupiedSlots(@Nullable ItemStack[] matrix) {
        if (matrix == null) return 0;
        int count = 0;
        int len = Math.min(matrix.length, MATRIX_SIZE);
        for (int i = 0; i < len; i++) {
            if (!isEmptyStack(matrix[i])) {
                count++;
            }
        }
        return count;
    }

    public static int countTotalItems(@Nullable ItemStack[] matrix) {
        if (matrix == null) return 0;
        int total = 0;
        int len = Math.min(matrix.length, MATRIX_SIZE);
        for (int i = 0; i < len; i++) {
            if (!isEmptyStack(matrix[i])) {
                total += matrix[i].getAmount();
            }
        }
        return total;
    }

    /** 將 0..8 合成格索引轉為方塊頂面的 (xOffset, zOffset)。 */
    public static double[] slotGridOffset(int slot) {
        int clamped = Math.max(0, Math.min(MATRIX_SIZE - 1, slot));
        int row = clamped / 3;
        int col = clamped % 3;
        return new double[]{GRID_OFFSETS[col], GRID_OFFSETS[row]};
    }
}
