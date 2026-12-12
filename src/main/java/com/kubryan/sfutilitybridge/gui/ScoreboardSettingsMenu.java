package com.kubryan.sfutilitybridge.gui;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.hud.ScoreboardModule;
import com.kubryan.sfutilitybridge.hud.SidebarInfoManager;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryClickEvent;

import java.util.List;

/**
 * 右側計分板模組化設定介面（Java 版箱子選單，基岩版自動轉導至原生表單）。
 */
public class ScoreboardSettingsMenu extends BaseMenu {

    private static final String MENU_PATH = "gui.scoreboard-settings-menu";
    private static final int[] MODULE_SLOTS = {
            10, 11, 12, 13, 14, 15, 16,
            19, 20, 21, 22, 23, 24, 25
    };

    public ScoreboardSettingsMenu(SFUtilityBridge plugin, Player viewer) {
        super(plugin, viewer, MENU_PATH, "&8&lSFUtilityBridge &7| &3計分板設定", 54);
    }

    @Override
    public void open() {
        if (plugin.getBedrockFormManager() != null
                && plugin.getBedrockFormManager().openScoreboardSettingsForm(viewer)) {
            return;
        }
        super.open();
    }

    @Override
    protected void setupItems() {
        ConfigurationSection itemsSection = getItemsSection(MENU_PATH);
        SidebarInfoManager sidebarManager = plugin.getSidebarInfoManager();

        if (sidebarManager == null || !sidebarManager.isFeatureEnabled()) {
            registerButton(
                    null,
                    "back-main",
                    49,
                    Material.ARROW,
                    "&7&l返回主選單",
                    List.of("&c（探索資訊計分板目前已停用）")
            );
            fillBackground();
            return;
        }

        ScoreboardModule[] modules = ScoreboardModule.values();
        int count = Math.min(modules.length, MODULE_SLOTS.length);
        for (int i = 0; i < count; i++) {
            ScoreboardModule module = modules[i];
            int slot = MODULE_SLOTS[i];
            boolean adminEnabled = sidebarManager.isModuleAdminEnabled(module);

            if (!adminEnabled) {
                registerButton(
                        null,
                        "mod:" + module.id(),
                        slot,
                        Material.BARRIER,
                        "&8&l[管理員已停用] &7" + module.displayName(),
                        List.of(
                                "&7" + module.description(),
                                "",
                                "&c此模組目前已被伺服器管理員停用"
                        )
                );
                continue;
            }

            boolean enabled = sidebarManager.isModuleEnabledFor(viewer, module);
            registerButton(
                    null,
                    "mod:" + module.id(),
                    slot,
                    enabled ? module.icon() : Material.GRAY_DYE,
                    (enabled ? "&a&l[開啟] &f&l" : "&7&l[關閉] &f") + module.displayName(),
                    List.of(
                            "&7" + module.description(),
                            "",
                            "&7目前狀態：" + (enabled ? "&a&l已開啟" : "&c&l已關閉"),
                            enabled ? "&e▸ 點擊關閉此模組" : "&e▸ 點擊開啟此模組"
                    )
            );
        }

        boolean masterEnabled = sidebarManager.isSidebarEnabledFor(viewer);
        int enabledCount = sidebarManager.getEnabledModuleCount(viewer);
        int availableCount = sidebarManager.getAdminEnabledModuleCount();

        registerButton(
                itemsSection,
                "toggle-master",
                47,
                masterEnabled ? Material.LIME_DYE : Material.RED_DYE,
                "&3&l計分板總開關：" + (masterEnabled ? "&a&l已開啟" : "&c&l已關閉"),
                List.of(
                        "&7已選擇顯示模組：&e" + enabledCount + " &7/ &f" + availableCount + " &7項",
                        "&8（關閉總開關時會保留你原本挑選的模組）",
                        "",
                        masterEnabled ? "&e▸ 點擊隱藏整個計分板" : "&e▸ 點擊顯示計分板"
                )
        );

        registerButton(
                itemsSection,
                "back-main",
                49,
                Material.ARROW,
                "&7&l返回主選單",
                List.of("&7回到 SFUtilityBridge 主選單")
        );

        registerButton(
                itemsSection,
                "reset-default",
                51,
                Material.MILK_BUCKET,
                "&e&l恢復預設設定",
                List.of(
                        "&7將計分板總開關與所有模組狀態",
                        "&7恢復為伺服器預設配置（5 項預設模組）",
                        "",
                        "&e▸ 點擊立即恢復預設"
                )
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
        SidebarInfoManager sidebarManager = plugin.getSidebarInfoManager();

        if (action.startsWith("mod:")) {
            if (sidebarManager == null || !sidebarManager.isFeatureEnabled()) {
                return;
            }
            ScoreboardModule module = ScoreboardModule.fromKey(action.substring("mod:".length()));
            if (module == null) {
                return;
            }
            if (!sidebarManager.isModuleAdminEnabled(module)) {
                playErrorSound(player);
                sendConfigMessage(
                        plugin,
                        player,
                        "messages.sidebar-module-admin-disabled",
                        "&c此計分板模組已被管理員停用。"
                );
                return;
            }
            boolean nowEnabled = sidebarManager.toggleModule(player, module);
            playToggleSound(player, nowEnabled);
            sendConfigMessage(
                    plugin,
                    player,
                    nowEnabled ? "messages.sidebar-module-enabled" : "messages.sidebar-module-disabled",
                    nowEnabled ? "&a已開啟計分板模組：&f%module%" : "&e已關閉計分板模組：&f%module%",
                    text -> text.replace("%module%", module.displayName())
            );
            new ScoreboardSettingsMenu(plugin, player).open();
            return;
        }

        switch (action) {
            case "toggle-master" -> {
                if (sidebarManager == null || !sidebarManager.isFeatureEnabled()) {
                    return;
                }
                boolean nowEnabled = sidebarManager.toggleSidebar(player);
                playToggleSound(player, nowEnabled);
                sendConfigMessage(
                        plugin,
                        player,
                        nowEnabled ? "messages.sidebar-info-enabled" : "messages.sidebar-info-disabled",
                        nowEnabled ? "&a已開啟右側探索資訊記分板。" : "&e已關閉右側探索資訊記分板。"
                );
                new ScoreboardSettingsMenu(plugin, player).open();
            }
            case "reset-default" -> {
                if (sidebarManager == null || !sidebarManager.isFeatureEnabled()) {
                    return;
                }
                sidebarManager.resetPlayerSettings(player);
                playSuccessSound(player);
                sendConfigMessage(
                        plugin,
                        player,
                        "messages.sidebar-settings-reset",
                        "&a已將右側探索資訊記分板恢復為預設設定。"
                );
                new ScoreboardSettingsMenu(plugin, player).open();
            }
            case "back-main" -> {
                playClickSound(player);
                new MainMenu(plugin, player).open();
            }
            default -> {
            }
        }
    }
}