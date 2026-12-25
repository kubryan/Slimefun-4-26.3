package com.kubryan.sfutilitybridge.listener;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.command.MainCommand;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import com.kubryan.sfutilitybridge.gui.MainMenu;
import com.kubryan.sfutilitybridge.input.InputValidator;
import org.bukkit.GameMode;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.inventory.Inventory;

import java.util.Objects;

/**
 * Java 版玩家「蹲下 + 副手交換鍵 (預設 F)」快速開啟 SFUtilityBridge 主選單監聽器。
 */
public class MenuShortcutListener implements Listener {

    private final SFUtilityBridge plugin;

    public MenuShortcutListener(SFUtilityBridge plugin) {
        this.plugin = Objects.requireNonNull(plugin, "plugin");
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPlayerSwapHandItems(PlayerSwapHandItemsEvent event) {
        Player player = event.getPlayer();

        // 1. 未蹲下時不介入，維持原版主副手交換
        if (!player.isSneaking()) {
            return;
        }

        // 2. 僅限 Java 版玩家觸發，基岩版維持現有選單／表單入口
        if (InputValidator.isBedrockPlayer(player)) {
            return;
        }

        // 3. 檢查主選單使用權限；無權限時不開啟選單，亦不取消副手交換
        if (!player.hasPermission(MainCommand.PERMISSION_USE)) {
            return;
        }

        // 4. 動畫進行期間（含 3 秒歸航等待）禁止以快捷鍵開啟選單並攔截副手交換
        if (plugin.getHomeTeleportAnimationManager() != null
                && plugin.getHomeTeleportAnimationManager().isAnimating(player)) {
            event.setCancelled(true);
            BaseMenu.sendConfigMessage(
                    plugin,
                    player,
                    "messages.home-teleport-in-progress",
                    "&e你目前正在進行家園傳送，請稍候。"
            );
            return;
        }

        // 5. 排除死亡、睡覺、乘坐載具、旁觀模式或已開啟其他介面的狀態
        if (!canOpenShortcutMenu(player)) {
            return;
        }

        event.setCancelled(true);
        new MainMenu(plugin, player).open();
    }

    private boolean canOpenShortcutMenu(Player player) {
        if (!player.isOnline()
                || player.isDead()
                || player.isSleeping()
                || player.isInsideVehicle()
                || player.getGameMode() == GameMode.SPECTATOR) {
            return false;
        }

        Inventory topInventory = player.getOpenInventory().getTopInventory();
        if (topInventory.getHolder() instanceof BaseMenu
                || (plugin.getShulkerOpenInHandManager() != null && plugin.getShulkerOpenInHandManager().hasOpenSession(player))) {
            return false;
        }

        InventoryType topType = topInventory.getType();
        return topType == InventoryType.CRAFTING || topType == InventoryType.CREATIVE;
    }
}