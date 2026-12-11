package com.kubryan.sfutilitybridge.listener;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.gui.MainMenu;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class MenuShortcutListener implements Listener {

    private final SFUtilityBridge plugin;
    private final Map<UUID, Long> cooldowns = new ConcurrentHashMap<>();
    private static final long COOLDOWN_MS = 400L;

    public MenuShortcutListener(SFUtilityBridge plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onSwapHand(PlayerSwapHandItemsEvent event) {
        Player player = event.getPlayer();

        // 僅在蹲下時觸發 Shift + F
        if (!player.isSneaking()) {
            return;
        }

        // 檢查設定檔是否啟用與權限
        if (!plugin.getConfig().getBoolean("shortcut.shift-f-menu.enabled", true)) {
            return;
        }
        if (!player.hasPermission("sfutilitybridge.menu")) {
            return;
        }

        // 防連點冷卻
        long now = System.currentTimeMillis();
        Long last = cooldowns.get(player.getUniqueId());
        if (last != null && (now - last) < COOLDOWN_MS) {
            event.setCancelled(true);
            return;
        }
        cooldowns.put(player.getUniqueId(), now);

        event.setCancelled(true);
        new MainMenu(plugin, player).open();
    }
}