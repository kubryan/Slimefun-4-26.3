package com.kubryan.sfutilitybridge.gui;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.service.ServiceManager;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryClickEvent;

import java.util.List;

public class MainMenu extends BaseMenu {

    private static final String MENU_PATH = "gui.main-menu";

    public MainMenu(SFUtilityBridge plugin, Player viewer) {
        super(plugin, viewer, MENU_PATH, "&8&lSFUtilityBridge &7| &f主選單", 54);
    }

    @Override
    protected void setupItems() {
        ConfigurationSection itemsSection = plugin.getConfig().getConfigurationSection(MENU_PATH + ".items");

        registerButton(
                itemsSection,
                "home",
                11,
                Material.RED_BED,
                "&a&l家園系統",
                List.of("&7管理與傳送至個人家園", "&e點擊開啟家園管理選單")
        );

        registerButton(
                itemsSection,
                "teleport",
                13,
                Material.ENDER_PEARL,
                "&b&l傳送系統",
                List.of("&7向其他玩家發送或回應傳送請求", "&e點擊開啟玩家傳送選單")
        );

        registerButton(
                itemsSection,
                "warp",
                15,
                Material.COMPASS,
                "&e&l地點管理",
                List.of("&7瀏覽與管理伺服器傳送地點", "&c（功能尚未啟用）")
        );

        registerButton(
                itemsSection,
                "back",
                29,
                Material.RECOVERY_COMPASS,
                "&d&l返回系統",
                List.of("&7返回上一次傳送或死亡位置", "&c（功能尚未啟用）")
        );

        registerButton(
                itemsSection,
                "rtp",
                31,
                Material.FIREWORK_ROCKET,
                "&6&l隨機傳送",
                List.of("&7隨機傳送至世界中的安全地點", "&c（功能尚未啟用）")
        );

        registerButton(
                itemsSection,
                "player-info",
                33,
                Material.PLAYER_HEAD,
                "&3&l玩家資訊",
                List.of("&7檢視個人狀態與統計資訊", "&c（功能尚未啟用）")
        );

        registerButton(
                itemsSection,
                "close",
                49,
                Material.BARRIER,
                "&c&l關閉選單",
                List.of("&7點擊關閉介面")
        );

        fillBackground();
    }

    @Override
    public void handleClick(InventoryClickEvent event) {
        String action = slotActions.get(event.getSlot());
        if (action == null) {
            return;
        }

        Player player = (Player) event.getWhoClicked();
        ServiceManager services = plugin.getServiceManager();

        switch (action) {
            case "home" -> new HomeMenu(plugin, player).open();
            case "teleport" -> new TeleportMenu(plugin, player).open();
            case "warp" -> executeServiceAction(player, services.getWarpService().viewWarps(player), true);
            case "back" -> executeServiceAction(player, services.getBackService().teleportBack(player), true);
            case "rtp" -> executeServiceAction(player, services.getRtpService().randomTeleport(player), true);
            case "player-info" -> executeServiceAction(player, services.getPlayerInfoService().showPlayerInfo(player), false);
            case "close" -> player.closeInventory();
            default -> {
            }
        }
    }
}