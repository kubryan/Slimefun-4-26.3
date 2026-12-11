package com.kubryan.sfutilitybridge.gui;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.service.ServiceResult;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryClickEvent;

import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.logging.Level;

public class ConfirmDeleteMenu extends BaseMenu {

    public enum TargetType {
        HOME("家園"),
        WARP("公開地標");

        private final String displayLabel;

        TargetType(String displayLabel) {
            this.displayLabel = displayLabel;
        }

        public String getDisplayLabel() {
            return displayLabel;
        }
    }

    private static final String MENU_PATH = "gui.confirm-delete-menu";

    private boolean submitting = false;
    private final TargetType targetType;
    private final String targetName;
    private final int returnPage;
    private final boolean returnDeleteMode;

    public ConfirmDeleteMenu(
            SFUtilityBridge plugin,
            Player viewer,
            TargetType targetType,
            String targetName,
            int returnPage,
            boolean returnDeleteMode
    ) {
        super(plugin, viewer, MENU_PATH, "&8&l確認刪除 &7| &c" + targetName, 27);
        this.targetType = targetType;
        this.targetName = targetName;
        this.returnPage = Math.max(0, returnPage);
        this.returnDeleteMode = returnDeleteMode;
    }

    @Override
    protected void setupItems() {
        ConfigurationSection itemsSection = plugin.getConfig().getConfigurationSection(MENU_PATH + ".items");

        registerButton(
                itemsSection,
                "confirm",
                11,
                Material.LIME_CONCRETE,
                "&a&l[確認] 確認刪除",
                List.of(
                        "&7點擊立即永久刪除 &f" + targetName,
                        "&c[警告] 刪除後將無法復原"
                )
        );

        registerButton(
                null,
                "target-preview",
                13,
                Material.TNT,
                "&c&l確定要刪除此" + targetType.getDisplayLabel() + "嗎？",
                List.of(
                        "&7目標名稱：&f" + targetName,
                        "&7項目類型：&e" + targetType.getDisplayLabel(),
                        "",
                        "&8請點擊左側綠色按鈕確認，或右側紅色按鈕取消"
                )
        );

        registerButton(
                itemsSection,
                "cancel",
                15,
                Material.RED_CONCRETE,
                "&c&l[取消] 取消返回",
                List.of("&7保留此" + targetType.getDisplayLabel() + "並返回上一頁")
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
            case "confirm" -> executeDelete(player);
            case "cancel" -> {
                playClickSound(player);
                reopenParentMenu(player);
            }
            default -> {
            }
        }
    }

    private void executeDelete(Player player) {
        if (submitting) {
            return;
        }
        submitting = true;

        CompletableFuture<ServiceResult> deleteFuture = (targetType == TargetType.HOME)
                ? plugin.getServiceManager().getHomeService().deleteHome(player, targetName)
                : plugin.getServiceManager().getWarpService().deleteWarp(player, targetName);

        deleteFuture.whenComplete((result, throwable) ->
                plugin.getServer().getScheduler().runTask(plugin, () -> {
                    if (!player.isOnline()) {
                        return;
                    }
                    if (throwable != null) {
                        plugin.getLogger().log(Level.SEVERE, "刪除目標時發生非預期錯誤: " + targetName, throwable);
                        playErrorSound(player);
                        sendConfigMessage(
                                plugin,
                                player,
                                "messages.internal-error",
                                "&c執行功能時發生內部錯誤，請聯繫管理員。"
                        );
                        reopenParentMenu(player);
                        return;
                    }

                    if (result != null) {
                        playResultSound(player, result.status());
                        sendResult(plugin, player, result);
                    }
                    reopenParentMenu(player);
                })
        );
    }

    private void reopenParentMenu(Player player) {
        if (targetType == TargetType.HOME) {
            new HomeMenu(plugin, player, returnPage, returnDeleteMode).open();
        } else {
            new WarpMenu(plugin, player, returnPage, returnDeleteMode).open();
        }
    }
}