package com.kubryan.sfutilitybridge.gui;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryClickEvent;

import java.util.List;
import java.util.function.UnaryOperator;

public class TeleportMenu extends BaseMenu {

    private static final String MENU_PATH = "gui.teleport-menu";

    public TeleportMenu(SFUtilityBridge plugin, Player viewer) {
        super(plugin, viewer, MENU_PATH, "&8&lSFUtilityBridge &7| &b傳送系統", 27);
    }

    @Override
    protected void setupItems() {
        ConfigurationSection itemsSection = plugin.getConfig().getConfigurationSection(MENU_PATH + ".items");

        String currentTarget = plugin.getGuiListener().getSelectedTarget(viewer.getUniqueId());
        String displayTarget = (currentTarget != null && !currentTarget.isBlank()) ? currentTarget : "尚未設定";
        UnaryOperator<String> placeholderMapper = text -> text.replace("%target%", displayTarget);

        registerButton(
                itemsSection,
                "input-player",
                10,
                Material.NAME_TAG,
                "&e&l輸入玩家名稱",
                List.of(
                        "&7目前目標玩家：&f%target%",
                        "&e點擊後於聊天室輸入目標玩家名稱"
                ),
                placeholderMapper
        );

        registerButton(
                itemsSection,
                "send-tpa",
                12,
                Material.ENDER_PEARL,
                "&b&l發送 TPA 請求",
                List.of(
                        "&7目標玩家：&f%target%",
                        "&c（功能尚未啟用）"
                ),
                placeholderMapper
        );

        registerButton(
                itemsSection,
                "accept-tpa",
                14,
                Material.LIME_WOOL,
                "&a&l接受傳送請求",
                List.of("&7接受其他玩家的傳送請求", "&c（功能尚未啟用）")
        );

        registerButton(
                itemsSection,
                "deny-tpa",
                16,
                Material.RED_WOOL,
                "&c&l拒絕傳送請求",
                List.of("&7拒絕其他玩家的傳送請求", "&c（功能尚未啟用）")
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
            case "input-player" -> plugin.getGuiListener().beginTargetInput(player);
            case "send-tpa", "accept-tpa", "deny-tpa" -> sendFeatureNotEnabled(player);
            case "back-main" -> new MainMenu(plugin, player).open();
            default -> {
            }
        }
    }
}