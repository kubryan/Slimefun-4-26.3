package com.kubryan.sfutilitybridge.gui;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.input.InputValidator;
import com.kubryan.sfutilitybridge.service.ServiceResult;
import com.kubryan.sfutilitybridge.service.TeleportService;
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

        String currentTarget = plugin.getMenuSessionManager().getSelectedTarget(viewer.getUniqueId());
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
        TeleportService teleportService = plugin.getServiceManager().getTeleportService();

        switch (action) {
            case "input-player" -> requestTargetPlayerName(player);
            case "send-tpa" -> handleSendTpa(player, teleportService);
            case "accept-tpa" -> executeServiceAction(player, teleportService.acceptTpa(player), true);
            case "deny-tpa" -> executeServiceAction(player, teleportService.denyTpa(player), true);
            case "back-main" -> new MainMenu(plugin, player).open();
            default -> {
            }
        }
    }

    private void requestTargetPlayerName(Player player) {
        plugin.getChatInputManager().requestInput(
                player,
                "messages.chat-input-prompt",
                "&e請直接在聊天室輸入目標玩家名稱（輸入 &fcancel &e或 &f取消 &e以中止）：",
                input -> {
                    if (!InputValidator.isValidPlayerName(input)) {
                        sendConfigMessage(
                                plugin,
                                player,
                                "messages.chat-input-invalid",
                                "&c玩家名稱格式無效（限 3~16 字元，僅支援英數字、底線與基岩版前綴）。"
                        );
                        new TeleportMenu(plugin, player).open();
                        return;
                    }

                    plugin.getMenuSessionManager().setSelectedTarget(player.getUniqueId(), input);
                    sendConfigMessage(
                            plugin,
                            player,
                            "messages.chat-input-recorded",
                            "&a已設定目標玩家名稱：&f%target%",
                            text -> text.replace("%target%", input)
                    );
                    new TeleportMenu(plugin, player).open();
                },
                () -> new TeleportMenu(plugin, player).open()
        );
    }

    private void handleSendTpa(Player player, TeleportService teleportService) {
        if (!teleportService.isEnabled()) {
            sendResult(plugin, player, ServiceResult.notEnabled());
            return;
        }

        String target = plugin.getMenuSessionManager().getSelectedTarget(player.getUniqueId());
        if (target == null || target.isBlank()) {
            sendConfigMessage(
                    plugin,
                    player,
                    "messages.tpa-no-target",
                    "&c尚未設定目標玩家，請先點擊「輸入玩家名稱」。"
            );
            return;
        }

        executeServiceAction(player, teleportService.sendTpa(player, target), true);
    }
}