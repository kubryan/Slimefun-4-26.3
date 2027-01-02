package com.kubryan.sfutilitybridge.enchanting;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.enchanting.PersistentEnchantingLogic.BlockKey;
import com.kubryan.sfutilitybridge.enchanting.PersistentEnchantingLogic.HudSummary;
import com.kubryan.sfutilitybridge.enchanting.PersistentEnchantingLogic.SessionLockTracker;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import com.kubryan.sfutilitybridge.land.Claim;
import com.kubryan.sfutilitybridge.land.ClaimManager;
import com.kubryan.sfutilitybridge.land.LandFlag;
import com.kubryan.sfutilitybridge.module.BridgeModule;
import io.github.thebusybiscuit.slimefun4.api.items.SlimefunItem;
import me.mrCookieSlime.Slimefun.api.BlockStorage;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.HumanEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EnchantingInventory;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 附魔台「青金石常駐留存」（方案 A）管理器：
 * <ul>
 *     <li>完全對齊 {@code PersistentWorkbenchManager} 的 Checkout 單一所有權架構，僅持久化槽位 1 的純原版青金石（1..64），槽位 0 裝備／書本照原版退回。</li>
 *     <li>同一座附魔台同時僅限 1 位玩家開啟，第二位玩家點擊時阻止並提示「正由 &lt;玩家&gt; 使用中，請稍候」。</li>
 *     <li>當附魔台內有留存青金石或有人使用中時，若開啟 {@code check-land-container-permission}，領地內無 {@link LandFlag#CONTAINER} 權限之訪客不可開啟。</li>
 *     <li>附魔台被破壞／爆炸時自動掉落留存青金石並清除紀錄；熱重載與關服前強制結算並同步落盤，杜絕複製與掉物。</li>
 *     <li>提供 {@link #inspectTable(Block)} 供 Jade HUD 顯示目前留存青金石數與使用中狀態。</li>
 * </ul>
 */
public final class PersistentEnchantingManager implements BridgeModule, Listener {

    private record PendingOpen(BlockKey key, int tick) {
    }

    private record ActiveSession(
            UUID playerUuid,
            String playerName,
            BlockKey key,
            EnchantingInventory inventory
    ) {
    }

    private final SFUtilityBridge plugin;
    private final PersistentEnchantingRepository repository;
    private final Map<BlockKey, Integer> storedTables = new ConcurrentHashMap<>();
    private final Map<UUID, PendingOpen> pendingOpens = new ConcurrentHashMap<>();
    private final Map<UUID, ActiveSession> activeSessionsByPlayer = new ConcurrentHashMap<>();
    private final Map<BlockKey, ActiveSession> activeSessionsByBlock = new ConcurrentHashMap<>();
    private final SessionLockTracker lockTracker = new SessionLockTracker();

    private volatile boolean enabled = true;
    private volatile int maxStoredLapis = PersistentEnchantingLogic.DEFAULT_MAX_STORED_LAPIS;
    private volatile boolean checkLandContainerPermission = true;
    private volatile boolean dropOnBreak = true;
    private volatile boolean slimefunPresent = false;
    private boolean initialized = false;

    public PersistentEnchantingManager(SFUtilityBridge plugin) {
        this.plugin = plugin;
        this.repository = new PersistentEnchantingRepository(plugin, plugin.getDatabaseManager());
        reload();
    }

    public void initializeDatabase() {
        this.slimefunPresent = Bukkit.getPluginManager().isPluginEnabled("Slimefun");
        this.repository.initialize();
        Map<BlockKey, Integer> loaded = this.repository.loadAllSync();
        storedTables.clear();
        for (Map.Entry<BlockKey, Integer> entry : loaded.entrySet()) {
            int clamped = Math.min(entry.getValue(), maxStoredLapis);
            if (clamped > 0) {
                storedTables.put(entry.getKey(), clamped);
            }
        }
        this.initialized = true;
    }

    @Override
    public String id() {
        return "enchanting-lapis";
    }

    @Override
    public String displayName() {
        return "附魔台青金石留存";
    }

    public boolean isFeatureEnabled() {
        return enabled;
    }

    @Override
    public void reload() {
        var cfg = plugin.getConfig();
        this.enabled = cfg.getBoolean("enchanting-lapis.enabled", true);
        this.maxStoredLapis = PersistentEnchantingLogic.clampMaxStoredLapis(
                cfg.getInt("enchanting-lapis.max-stored-lapis", PersistentEnchantingLogic.DEFAULT_MAX_STORED_LAPIS));
        this.checkLandContainerPermission = cfg.getBoolean("enchanting-lapis.check-land-container-permission", true);
        this.dropOnBreak = cfg.getBoolean("enchanting-lapis.drop-on-break", true);
        this.slimefunPresent = Bukkit.getPluginManager().isPluginEnabled("Slimefun");

        if (!enabled) {
            flushAllSessions(false);
            pendingOpens.clear();
        }
    }

    public void shutdown() {
        flushAllSessions(true);
        if (initialized) {
            repository.saveAllSync(new HashMap<>(storedTables));
        }
        pendingOpens.clear();
        lockTracker.clear();
    }

    /**
     * 供 Jade HUD 查詢指定附魔台目前留存青金石數量或使用中狀態；空閒且無留存時回傳 {@code null}。
     */
    public @Nullable HudSummary inspectTable(@Nullable Block block) {
        if (!enabled || block == null || block.getType() != Material.ENCHANTING_TABLE) {
            return null;
        }
        BlockKey key = blockKeyOf(block);
        if (key == null) {
            return null;
        }
        ActiveSession session = activeSessionsByBlock.get(key);
        if (session != null) {
            int liveAmount = extractEligibleLapisAmount(session.inventory().getSecondary());
            return new HudSummary(liveAmount, maxStoredLapis, session.playerName());
        }
        Integer stored = storedTables.get(key);
        if (stored == null || stored <= 0) {
            return null;
        }
        return new HudSummary(Math.min(stored, maxStoredLapis), maxStoredLapis, null);
    }

    // ==================== 事件監聽 ====================

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onPlayerInteract(PlayerInteractEvent event) {
        if (!enabled) return;
        if (event.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        if (event.getHand() != EquipmentSlot.HAND) return;
        if (event.useInteractedBlock() == Event.Result.DENY) return;

        Block block = event.getClickedBlock();
        if (block == null || block.getType() != Material.ENCHANTING_TABLE) return;

        Player player = event.getPlayer();
        if (player.getGameMode() == GameMode.SPECTATOR || isSoulProjecting(player)) {
            return;
        }
        // 潛行且手持物品時原版會直接貼附魔台放置方塊
        if (player.isSneaking()
                && (!isEmptyStack(player.getInventory().getItemInMainHand())
                || !isEmptyStack(player.getInventory().getItemInOffHand()))) {
            return;
        }
        if (isSlimefunCustomBlock(block)) return;

        BlockKey key = blockKeyOf(block);
        if (key == null) return;

        boolean hasStoredOrActive = storedTables.containsKey(key) || activeSessionsByBlock.containsKey(key);
        if (checkLandContainerPermission && hasStoredOrActive && !canAccessContainer(player, block)) {
            event.setUseInteractedBlock(Event.Result.DENY);
            event.setCancelled(true);
            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.7f, 1.0f);
            player.sendActionBar(BaseMenu.colorizeItemText("&c[附魔台留存] &f此附魔台內留有青金石，您在此領地沒有容器權限。"));
            return;
        }

        // 單人獨占防複製鎖
        ActiveSession occupant = activeSessionsByBlock.get(key);
        if (occupant != null && !occupant.playerUuid().equals(player.getUniqueId())) {
            Player other = Bukkit.getPlayer(occupant.playerUuid());
            if (other != null && other.isOnline()
                    && other.getOpenInventory().getTopInventory() == occupant.inventory()) {
                event.setUseInteractedBlock(Event.Result.DENY);
                event.setCancelled(true);
                player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.7f, 1.1f);
                player.sendActionBar(BaseMenu.colorizeItemText(
                        "&e[附魔台留存] &f此附魔台正由 &b" + occupant.playerName() + " &f使用中，請稍候。"));
                return;
            }
            cleanupStaleSession(occupant);
        }

        pendingOpens.put(player.getUniqueId(), new PendingOpen(key, Bukkit.getCurrentTick()));
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onInventoryOpen(InventoryOpenEvent event) {
        if (!enabled) return;
        if (event.getInventory().getType() != InventoryType.ENCHANTING) return;
        if (!(event.getInventory() instanceof EnchantingInventory enchInv)) return;
        if (!(event.getPlayer() instanceof Player player)) return;
        if (player.getGameMode() == GameMode.SPECTATOR || isSoulProjecting(player)) return;

        BlockKey key = resolvePhysicalTableKey(player, enchInv);
        if (key == null) {
            return;
        }

        // 防併發競態：若極短時間內被他人搶先開啟，直接關閉並守住單一所有權
        var acquire = lockTracker.tryAcquire(key, player.getUniqueId());
        if (!acquire.acquired()) {
            ActiveSession existing = activeSessionsByBlock.get(key);
            if (existing != null) {
                Player other = Bukkit.getPlayer(existing.playerUuid());
                if (other != null && other.isOnline()
                        && other.getOpenInventory().getTopInventory() == existing.inventory()) {
                    Bukkit.getScheduler().runTask(plugin, () -> {
                        if (player.isOnline()) {
                            player.closeInventory();
                        }
                    });
                    return;
                }
                cleanupStaleSession(existing);
                if (!lockTracker.tryAcquire(key, player.getUniqueId()).acquired()) {
                    return;
                }
            } else {
                lockTracker.releaseByBlock(key);
                if (!lockTracker.tryAcquire(key, player.getUniqueId()).acquired()) {
                    return;
                }
            }
        }

        ActiveSession session = new ActiveSession(player.getUniqueId(), player.getName(), key, enchInv);
        activeSessionsByPlayer.put(player.getUniqueId(), session);
        activeSessionsByBlock.put(key, session);

        // Checkout 語意：自記憶體表取出，確保執行期青金石僅存於單一位置（零複製）
        Integer saved = storedTables.remove(key);
        if (saved != null && saved > 0) {
            int injectAmount = Math.min(saved, maxStoredLapis);
            enchInv.setSecondary(new ItemStack(Material.LAPIS_LAZULI, injectAmount));
            Bukkit.getScheduler().runTask(plugin, () -> {
                ActiveSession current = activeSessionsByPlayer.get(player.getUniqueId());
                if (current == null || current != session || !player.isOnline()) return;
                if (player.getOpenInventory().getTopInventory() != enchInv) return;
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
        lockTracker.releaseByPlayer(human.getUniqueId());

        if (!enabled) {
            return;
        }

        // 若附魔台方塊已不存在，不清空槽位 1，交由原版將青金石安全退回玩家背包
        Block block = resolveBlock(session.key());
        if (block == null || block.getType() != Material.ENCHANTING_TABLE || isSlimefunCustomBlock(block)) {
            repository.deleteAsync(session.key());
            return;
        }

        persistSecondaryFromSession(session, false);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerQuit(PlayerQuitEvent event) {
        UUID uuid = event.getPlayer().getUniqueId();
        pendingOpens.remove(uuid);
        ActiveSession session = activeSessionsByPlayer.remove(uuid);
        if (session != null) {
            activeSessionsByBlock.remove(session.key(), session);
            lockTracker.releaseByPlayer(uuid);
            flushSingleSession(session, false);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBlockBreak(BlockBreakEvent event) {
        Block block = event.getBlock();
        if (block.getType() != Material.ENCHANTING_TABLE) return;
        releaseAndDropTable(block);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBlockExplode(BlockExplodeEvent event) {
        for (Block block : event.blockList()) {
            if (block.getType() == Material.ENCHANTING_TABLE) {
                releaseAndDropTable(block);
            }
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onEntityExplode(EntityExplodeEvent event) {
        for (Block block : event.blockList()) {
            if (block.getType() == Material.ENCHANTING_TABLE) {
                releaseAndDropTable(block);
            }
        }
    }

    // ==================== 內部結算與輔助 ====================

    private void persistSecondaryFromSession(ActiveSession session, boolean sync) {
        EnchantingInventory inv = session.inventory();
        ItemStack secondary = inv.getSecondary();
        int storable = extractEligibleLapisAmount(secondary);

        if (storable > 0 && secondary != null) {
            int excess = secondary.getAmount() - storable;
            if (excess > 0) {
                inv.setSecondary(new ItemStack(Material.LAPIS_LAZULI, excess));
            } else {
                inv.setSecondary(null);
            }
            storedTables.put(session.key(), storable);
            if (!sync) {
                repository.upsertAsync(session.key(), storable);
            }
        } else {
            storedTables.remove(session.key());
            if (!sync) {
                repository.deleteAsync(session.key());
            }
        }
    }

    private void flushSingleSession(ActiveSession session, boolean sync) {
        Block block = resolveBlock(session.key());
        if (block != null && block.getType() == Material.ENCHANTING_TABLE && !isSlimefunCustomBlock(block)) {
            persistSecondaryFromSession(session, sync);
        } else {
            storedTables.remove(session.key());
            if (!sync) {
                repository.deleteAsync(session.key());
            }
        }
    }

    private void flushAllSessions(boolean sync) {
        List<ActiveSession> sessions = new ArrayList<>(activeSessionsByPlayer.values());
        activeSessionsByPlayer.clear();
        activeSessionsByBlock.clear();
        lockTracker.clear();

        for (ActiveSession session : sessions) {
            flushSingleSession(session, sync);
            Player online = Bukkit.getPlayer(session.playerUuid());
            if (online != null && online.isOnline()
                    && online.getOpenInventory().getTopInventory() == session.inventory()) {
                online.closeInventory();
            }
        }
    }

    private void cleanupStaleSession(ActiveSession stale) {
        activeSessionsByPlayer.remove(stale.playerUuid(), stale);
        activeSessionsByBlock.remove(stale.key(), stale);
        lockTracker.releaseByPlayer(stale.playerUuid());
        flushSingleSession(stale, false);
    }

    private void releaseAndDropTable(Block block) {
        BlockKey key = blockKeyOf(block);
        if (key == null) return;

        int dropAmount = 0;

        // 1. 先原子結算正在開啟中的會話
        ActiveSession active = activeSessionsByBlock.remove(key);
        if (active != null) {
            activeSessionsByPlayer.remove(active.playerUuid(), active);
            lockTracker.releaseByPlayer(active.playerUuid());
            ItemStack secondary = active.inventory().getSecondary();
            int storable = extractEligibleLapisAmount(secondary);
            if (storable > 0 && secondary != null) {
                int excess = secondary.getAmount() - storable;
                active.inventory().setSecondary(excess > 0 ? new ItemStack(Material.LAPIS_LAZULI, excess) : null);
                dropAmount += storable;
            }
            Player online = Bukkit.getPlayer(active.playerUuid());
            if (online != null && online.isOnline()
                    && online.getOpenInventory().getTopInventory() == active.inventory()) {
                Bukkit.getScheduler().runTask(plugin, () -> {
                    if (online.isOnline() && online.getOpenInventory().getTopInventory() == active.inventory()) {
                        online.closeInventory();
                    }
                });
            }
        }

        // 2. 取出並移除已儲存的青金石數量
        Integer stored = storedTables.remove(key);
        if (stored != null && stored > 0) {
            dropAmount += stored;
        }
        repository.deleteAsync(key);

        if (dropOnBreak && dropAmount > 0) {
            Location dropLoc = block.getLocation().add(0.5, 0.5, 0.5);
            int remaining = dropAmount;
            while (remaining > 0) {
                int stackSize = Math.min(64, remaining);
                block.getWorld().dropItemNaturally(dropLoc, new ItemStack(Material.LAPIS_LAZULI, stackSize));
                remaining -= stackSize;
            }
        }
    }

    private @Nullable BlockKey resolvePhysicalTableKey(Player player, EnchantingInventory inv) {
        PendingOpen pending = pendingOpens.remove(player.getUniqueId());
        if (pending != null && Math.abs(Bukkit.getCurrentTick() - pending.tick()) <= 2) {
            Block b = resolveBlock(pending.key());
            if (b != null && b.getType() == Material.ENCHANTING_TABLE && !isSlimefunCustomBlock(b)) {
                return pending.key();
            }
        }
        Location loc = inv.getLocation();
        if (loc == null || loc.getWorld() == null) {
            return null;
        }
        Block block = loc.getBlock();
        if (block.getType() != Material.ENCHANTING_TABLE || isSlimefunCustomBlock(block)) {
            return null;
        }
        return blockKeyOf(block);
    }

    private int extractEligibleLapisAmount(@Nullable ItemStack stack) {
        if (isEmptyStack(stack)) {
            return 0;
        }
        boolean isSf = isSlimefunItem(stack);
        boolean hasMeta = stack.hasItemMeta();
        return PersistentEnchantingLogic.normalizeLapisAmount(
                stack.getType().name(), isSf, hasMeta, stack.getAmount(), maxStoredLapis);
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

    private boolean isSlimefunCustomBlock(Block block) {
        if (!slimefunPresent) {
            return false;
        }
        try {
            return BlockStorage.hasBlockInfo(block);
        } catch (Throwable ignored) {
            return false;
        }
    }

    private boolean isSlimefunItem(ItemStack stack) {
        if (!slimefunPresent) {
            return false;
        }
        try {
            return SlimefunItem.getByItem(stack) != null;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private boolean isSoulProjecting(Player player) {
        return plugin.getSoulProjectionManager() != null
                && plugin.getSoulProjectionManager().isProjecting(player);
    }

    private static @Nullable BlockKey blockKeyOf(@Nullable Block block) {
        if (block == null || block.getWorld() == null) {
            return null;
        }
        return new BlockKey(block.getWorld().getName(), block.getX(), block.getY(), block.getZ());
    }

    private static @Nullable Block resolveBlock(@Nullable BlockKey key) {
        if (key == null) return null;
        World world = Bukkit.getWorld(key.world());
        if (world == null) return null;
        return world.getBlockAt(key.x(), key.y(), key.z());
    }

    private static boolean isEmptyStack(@Nullable ItemStack item) {
        return item == null || item.getType() == Material.AIR || item.getAmount() <= 0;
    }
}
