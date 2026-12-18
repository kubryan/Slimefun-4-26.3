package com.kubryan.sfutilitybridge.affix;

import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 鏡像鎖格會話（Mirror-Locked Slot）管理器：
 * 開啟重鑄台／寶石台時，目標裝備留在玩家原背包槽位並加上鎖定，GUI 內僅顯示預覽副本，
 * 徹底杜絕斷線／崩潰吃裝與滑鼠拖曳刷裝漏洞；並提供 {@link #isLocked(UUID, int)} 供自動補貨／切工具／整理避讓。
 */
public final class LockedSlotSession implements Listener {

    private final Map<UUID, Integer> lockedSlots = new ConcurrentHashMap<>();

    public void lock(UUID playerId, int inventorySlot) {
        if (playerId != null && inventorySlot >= 0) {
            lockedSlots.put(playerId, inventorySlot);
        }
    }

    public void unlock(UUID playerId) {
        if (playerId != null) {
            lockedSlots.remove(playerId);
        }
    }

    public Integer getLockedSlot(UUID playerId) {
        return playerId == null ? null : lockedSlots.get(playerId);
    }

    public boolean isLocked(UUID playerId, int inventorySlot) {
        if (playerId == null) {
            return false;
        }
        Integer slot = lockedSlots.get(playerId);
        return slot != null && slot == inventorySlot;
    }

    public boolean hasActiveLock(UUID playerId) {
        return playerId != null && lockedSlots.containsKey(playerId);
    }

    public void clearAll() {
        lockedSlots.clear();
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onInventoryClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) {
            return;
        }
        Integer locked = lockedSlots.get(player.getUniqueId());
        if (locked == null) {
            return;
        }
        if (event.getClickedInventory() == player.getInventory() && event.getSlot() == locked) {
            event.setCancelled(true);
            return;
        }
        if (event.getHotbarButton() >= 0 && event.getHotbarButton() == locked) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onInventoryDrag(InventoryDragEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) {
            return;
        }
        if (lockedSlots.containsKey(player.getUniqueId())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onDrop(PlayerDropItemEvent event) {
        if (lockedSlots.containsKey(event.getPlayer().getUniqueId())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onSwapHand(PlayerSwapHandItemsEvent event) {
        if (lockedSlots.containsKey(event.getPlayer().getUniqueId())) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        unlock(event.getPlayer().getUniqueId());
    }

    @EventHandler
    public void onDeath(PlayerDeathEvent event) {
        unlock(event.getEntity().getUniqueId());
    }
}
