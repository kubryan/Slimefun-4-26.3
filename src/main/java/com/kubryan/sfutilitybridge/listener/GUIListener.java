package com.kubryan.sfutilitybridge.listener;

import com.kubryan.sfutilitybridge.gui.BaseMenu;
import com.kubryan.sfutilitybridge.gui.MenuSessionManager;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public class GUIListener implements Listener {

    private static final long CLICK_COOLDOWN_MS = 150L;

    // 僅在 Bukkit 主執行緒存取，使用 HashMap 即可
    private final Map<UUID, Long> lastClickTime = new HashMap<>();

    public GUIListener() {
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onInventoryClick(InventoryClickEvent event) {
        Inventory top = event.getView().getTopInventory();
        if (!(top.getHolder() instanceof BaseMenu menu)) {
            return;
        }

        // 無條件取消所有操作（含 Shift+Click、數字鍵交換、F鍵副手、雙擊聚合）
        event.setCancelled(true);

        if (!(event.getWhoClicked() instanceof Player player) || event.getClickedInventory() == null) {
            return;
        }

        // 防連點（Debounce）
        long now = System.currentTimeMillis();
        Long last = lastClickTime.get(player.getUniqueId());
        if (last != null && (now - last) < CLICK_COOLDOWN_MS) {
            return;
        }
        lastClickTime.put(player.getUniqueId(), now);

        if (event.getClickedInventory() != top) {
            menu.handleBottomClick(event);
            return;
        }

        menu.handleClick(event);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onInventoryDrag(InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder() instanceof BaseMenu) {
            // 開啟自訂 GUI 時直接禁止所有拖曳，最徹底防堵邊界槽位滲漏
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onInventoryClose(InventoryCloseEvent event) {
        if (event.getView().getTopInventory().getHolder() instanceof BaseMenu menu) {
            menu.handleClose(event);
        }
    }

    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent event) {
        lastClickTime.remove(event.getPlayer().getUniqueId());
    }

    /** 在主類 onDisable() 呼叫，防止關服／重載時物品殘留游標 */
    public static void closeAllMenus() {
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (player.getOpenInventory().getTopInventory().getHolder() instanceof BaseMenu) {
                player.closeInventory();
            }
        }
    }
}