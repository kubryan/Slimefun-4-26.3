package com.kubryan.sfutilitybridge.gui;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryClickEvent;

import java.util.List;

public class HomeMenu extends BaseMenu {

    private static final String MENU_PATH = "gui.home-menu";

    public HomeMenu(SFUtilityBridge plugin, Player viewer) {
        super(plugin, viewer, MENU_PATH, "&8&lSFUtilityBridge &7| &a家園系統", 27);
    }

    @Override
    protected void setupItems() {
        ConfigurationSection itemsSection = plugin.getConfig().getConfigurationSection(MENU_PATH + ".items");

        registerButton(
                itemsSection,
                "view-homes",
                10,
                Material.BOOK,
                "&a&l查看家園",
                List.of("&7檢視目前已設定的家園清單", "&c（功能尚未啟用）")
        );

        registerButton(
                itemsSection,
                "set-home",
                12,
                Material.LIME_BED,
                "&2&l設定家園",
                List.of("&7將目前位置設為家園點", "&c（功能尚未啟用）")
        );

        registerButton(
                itemsSection,
                "delete-home",
                14,
                Material.TNT,
                "&c&l刪除家園",
                List.of("&7移除指定的家園位置", "&c（功能尚未啟用）")
        );

        registerButton(
                itemsSection,
                "teleport-home",
                16,
                Material.ENDER_EYE,
                "&b&l傳送至家園",
                List.of("&7傳送至已儲存的家園位置", "&c（功能尚未啟用）")
        );

        registerButton(
                itemsSection,
                "back-main",
                22,
                Material.ARROW,
                "&7&l返回主選單",
                List.of("&7回到 SFUtilityBridge 主選單")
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
        switch (action) {
            case "view-homes", "set-home", "delete-home", "teleport-home" -> sendFeatureNotEnabled(player);
            case "back-main" -> new MainMenu(plugin, player).open();
            default -> {
            }
        }
    }
}