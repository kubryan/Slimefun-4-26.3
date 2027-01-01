package com.kubryan.sfutilitybridge.storage;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import org.bukkit.Location;
import org.bukkit.block.DoubleChest;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.inventory.InventoryMoveItemEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.server.PluginDisableEvent;
import org.bukkit.event.world.ChunkUnloadEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.jetbrains.annotations.Nullable;

/**
 * Paper 事件驅動容器標髒監聽器（對標 AE2 外部容器變更通知）：
 * <ul>
 *     <li>無活躍共享快取時僅做一次 {@code hasActiveSharedCaches()} 檢查即刻返回，零額外負擔。</li>
 *     <li>僅將實際被玩家手動操作或漏斗／投擲器搬運的<b>單一容器座標（含雙箱左右兩格）</b>標記 {@code dirty}，
 *         避免連帶重掃網路內其餘上百個未變動箱子。</li>
 *     <li>方塊破壞／放置或區塊卸載時即時標記所屬網路 {@code topologyDirty}，關服時清空所有快取。</li>
 * </ul>
 */
final class StorageDirtyEventListener implements Listener {

    private final SFUtilityBridge plugin;
    private final StorageNetworkManager manager;

    StorageDirtyEventListener(SFUtilityBridge plugin, StorageNetworkManager manager) {
        this.plugin = plugin;
        this.manager = manager;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onInventoryClick(InventoryClickEvent event) {
        if (!manager.hasActiveSharedCaches()) return;
        Inventory top = event.getView().getTopInventory();
        if (top.getHolder() instanceof BaseMenu) return;
        markInventoryDirty(top);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onInventoryDrag(InventoryDragEvent event) {
        if (!manager.hasActiveSharedCaches()) return;
        Inventory top = event.getView().getTopInventory();
        if (top.getHolder() instanceof BaseMenu) return;
        markInventoryDirty(top);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onInventoryClose(InventoryCloseEvent event) {
        if (!manager.hasActiveSharedCaches()) return;
        Inventory top = event.getView().getTopInventory();
        if (top.getHolder() instanceof BaseMenu) return;
        markInventoryDirty(top);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onInventoryMoveItem(InventoryMoveItemEvent event) {
        if (!manager.hasActiveSharedCaches()) return;
        markInventoryDirty(event.getSource());
        markInventoryDirty(event.getDestination());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBlockBreak(BlockBreakEvent event) {
        if (!manager.hasActiveSharedCaches()) return;
        manager.onWorldBlockChanged(event.getBlock(), false);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBlockPlace(BlockPlaceEvent event) {
        if (!manager.hasActiveSharedCaches()) return;
        manager.onWorldBlockChanged(event.getBlock(), true);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onChunkUnload(ChunkUnloadEvent event) {
        if (!manager.hasActiveSharedCaches()) return;
        manager.onChunkUnloaded(event.getWorld().getName(), event.getChunk().getX(), event.getChunk().getZ());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerQuit(PlayerQuitEvent event) {
        manager.onPlayerQuit(event.getPlayer().getUniqueId());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPluginDisable(PluginDisableEvent event) {
        if (event.getPlugin() == plugin) {
            manager.clearSharedCaches();
        }
    }

    private void markInventoryDirty(@Nullable Inventory inv) {
        if (inv == null) return;
        InventoryHolder holder = inv.getHolder();
        if (holder instanceof DoubleChest dc) {
            Location left = (dc.getLeftSide() != null && dc.getLeftSide().getInventory() != null)
                    ? dc.getLeftSide().getInventory().getLocation() : null;
            Location right = (dc.getRightSide() != null && dc.getRightSide().getInventory() != null)
                    ? dc.getRightSide().getInventory().getLocation() : null;
            if (left != null) manager.markContainerBlockDirty(left);
            if (right != null) manager.markContainerBlockDirty(right);
            return;
        }
        Location loc = inv.getLocation();
        if (loc != null) {
            manager.markContainerBlockDirty(loc);
        }
    }
}
