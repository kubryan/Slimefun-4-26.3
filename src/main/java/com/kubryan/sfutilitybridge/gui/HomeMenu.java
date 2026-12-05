package com.kubryan.sfutilitybridge.gui;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.input.InputValidator;
import com.kubryan.sfutilitybridge.service.HomeService;
import com.kubryan.sfutilitybridge.service.ServiceResult;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryClickEvent;

import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;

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
        HomeService homeService = plugin.getServiceManager().getHomeService();

        switch (action) {
            case "view-homes" -> executeServiceAction(player, homeService.viewHomes(player), true);
            case "set-home" -> handleHomeNameAction(
                    player,
                    homeService,
                    "messages.home-input-set",
                    "&e請輸入要設定的家園名稱（輸入 &fcancel &e或 &f取消 &e以中止）：",
                    homeName -> homeService.setHome(player, homeName),
                    false
            );
            case "delete-home" -> handleHomeNameAction(
                    player,
                    homeService,
                    "messages.home-input-delete",
                    "&e請輸入要刪除的家園名稱（輸入 &fcancel &e或 &f取消 &e以中止）：",
                    homeName -> homeService.deleteHome(player, homeName),
                    false
            );
            case "teleport-home" -> handleHomeNameAction(
                    player,
                    homeService,
                    "messages.home-input-teleport",
                    "&e請輸入要傳送的家園名稱（輸入 &fcancel &e或 &f取消 &e以中止）：",
                    homeName -> homeService.teleportHome(player, homeName),
                    true
            );
            case "back-main" -> new MainMenu(plugin, player).open();
            default -> {
            }
        }
    }

    private void handleHomeNameAction(
            Player player,
            HomeService homeService,
            String promptPath,
            String defaultPrompt,
            Function<String, CompletableFuture<ServiceResult>> serviceCall,
            boolean closeOnSuccess
    ) {
        if (!homeService.isEnabled()) {
            sendResult(plugin, player, ServiceResult.notEnabled());
            return;
        }

        plugin.getChatInputManager().requestInput(
                player,
                promptPath,
                defaultPrompt,
                input -> {
                    if (!InputValidator.isValidHomeName(input)) {
                        sendConfigMessage(
                                plugin,
                                player,
                                "messages.home-input-invalid",
                                "&c家園名稱格式無效（限 1~16 字元，僅支援中英文、數字、底線與連字號）。"
                        );
                        new HomeMenu(plugin, player).open();
                        return;
                    }
                    executeServiceAction(player, serviceCall.apply(input), closeOnSuccess);
                },
                () -> new HomeMenu(plugin, player).open()
        );
    }
}