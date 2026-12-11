package com.kubryan.sfutilitybridge.gui;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.sort.AutoSortManager;
import com.kubryan.sfutilitybridge.sort.SortCategory;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryClickEvent;

import java.util.List;

public class AutoSortMenu extends BaseMenu {

    private static final String MENU_PATH = "gui.auto-sort-menu";
    private static final int[] CATEGORY_SLOTS = {19, 20, 21, 22, 23, 28, 29, 30, 31, 32};

    public AutoSortMenu(SFUtilityBridge plugin, Player viewer) {
        super(plugin, viewer, MENU_PATH, "&8&lSFUtilityBridge &7| &e自動整理設定", 54);
    }

    @Override
    public void open() {
        if (plugin.getBedrockFormManager() != null && plugin.getBedrockFormManager().openAutoSortForm(viewer)) {
            return;
        }
        super.open();
    }

    @Override
    protected void setupItems() {
        ConfigurationSection itemsSection = getItemsSection(MENU_PATH);
        AutoSortManager sortManager = plugin.getAutoSortManager();

        if (sortManager == null || !sortManager.isFeatureEnabled()) {
            registerButton(
                    null,
                    "back-main",
                    49,
                    Material.ARROW,
                    "&7&l返回主選單",
                    List.of("&c（自動整理功能目前已停用）")
            );
            fillBackground();
            return;
        }

        AutoSortManager.PlayerSortSettings settings = sortManager.getSettings(viewer);

        // Slot 11: 背包自動整理開關
        registerButton(
                itemsSection,
                "toggle-inv",
                11,
                settings.inventoryAutoSort() ? Material.CHEST : Material.GRAY_DYE,
                "&a&l背包自動整理",
                List.of(
                        "&7開啟介面時自動合併並整理&f主背包（第 9～35 格）",
                        "&8（永遠不動快捷欄、裝備欄與副手，預設關閉）",
                        "",
                        "&7目前狀態：" + (settings.inventoryAutoSort() ? "&a&l已開啟" : "&c&l已關閉"),
                        settings.inventoryAutoSort() ? "&e▸ 點擊關閉背包自動整理" : "&e▸ 點擊開啟背包自動整理"
                )
        );

        // Slot 13: 容器自動整理開關
        registerButton(
                itemsSection,
                "toggle-container",
                13,
                settings.containerAutoSort() ? Material.BARREL : Material.GRAY_DYE,
                "&6&l容器自動整理",
                List.of(
                        "&7開啟箱子、木桶、界伏盒、終界箱等儲存容器時",
                        "&7自動合併相同物品並依大分類排序（預設關閉）",
                        "&8（自動排除熔爐、漏斗、工作台與 Slimefun 機器）",
                        "",
                        "&7目前狀態：" + (settings.containerAutoSort() ? "&a&l已開啟" : "&c&l已關閉"),
                        settings.containerAutoSort() ? "&e▸ 點擊關閉容器自動整理" : "&e▸ 點擊開啟容器自動整理"
                )
        );

        // Slot 15: Shift + 右鍵空格快捷操作開關
        registerButton(
                itemsSection,
                "toggle-quick",
                15,
                settings.quickSort() ? Material.FEATHER : Material.GRAY_DYE,
                "&b&l快捷整理（Shift + 右鍵空格）",
                List.of(
                        "&7在主背包或儲存型容器的&f空格&7上按住 &eShift + 右鍵",
                        "&7立即整理該區域物品（游標需未持有物品）",
                        "",
                        "&7目前狀態：" + (settings.quickSort() ? "&a&l已開啟" : "&c&l已關閉"),
                        settings.quickSort() ? "&e▸ 點擊關閉快捷整理" : "&e▸ 點擊開啟快捷整理"
                )
        );

        // 中間兩排（Slots 19..23, 28..32）：大分類排序優先順序調整
        List<SortCategory> order = settings.categoryOrder();
        int count = Math.min(order.size(), CATEGORY_SLOTS.length);
        for (int i = 0; i < count; i++) {
            SortCategory category = order.get(i);
            int rank = i + 1;
            registerButton(
                    null,
                    "cat:" + i,
                    CATEGORY_SLOTS[i],
                    category.icon(),
                    "&e&l#" + rank + " &f&l" + category.displayName(),
                    List.of(
                            "&7包含：&f" + category.description(),
                            "&8同分類內再依物品名稱穩定排序",
                            "",
                            rank > 1 ? "&a▸ 左鍵點擊：&7優先順序往前移一位" : "&8（目前已是第 1 順位）",
                            rank < count ? "&b▸ 右鍵點擊：&7優先順序往後移一位" : "&8（目前已是最後順位）"
                    )
            );
        }

        // Slot 47: 恢復預設分類順序
        registerButton(
                itemsSection,
                "reset-order",
                47,
                Material.MILK_BUCKET,
                "&e&l恢復預設分類順序",
                List.of(
                        "&7將 10 大分類排列順序重設為系統預設值",
                        "&e▸ 點擊立即恢復預設順序"
                )
        );

        // Slot 49: 返回主選單
        registerButton(
                itemsSection,
                "back-main",
                49,
                Material.ARROW,
                "&7&l返回主選單",
                List.of("&7回到 SFUtilityBridge 主選單")
        );

        // Slot 51: 立即整理主背包
        registerButton(
                itemsSection,
                "sort-now",
                51,
                Material.HOPPER,
                "&a&l立即整理主背包",
                List.of(
                        "&7手動整理你目前的主背包（第 9～35 格）",
                        "&8（不動快捷欄、裝備欄與副手）",
                        "&e▸ 點擊立即執行整理"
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
        AutoSortManager sortManager = plugin.getAutoSortManager();

        if (action.startsWith("cat:")) {
            if (sortManager == null || !sortManager.isFeatureEnabled()) {
                return;
            }
            int index;
            try {
                index = Integer.parseInt(action.substring("cat:".length()));
            } catch (NumberFormatException ignored) {
                return;
            }
            int delta = event.isRightClick() ? 1 : -1;
            if (sortManager.moveCategory(player, index, delta)) {
                playClickSound(player);
                new AutoSortMenu(plugin, player).open();
            } else {
                playErrorSound(player);
            }
            return;
        }

        switch (action) {
            case "toggle-inv" -> {
                boolean next = sortManager.toggleInventoryAutoSort(player);
                playToggleSound(player, next);
                sendConfigMessage(
                        plugin,
                        player,
                        next ? "messages.auto-sort-inv-enabled" : "messages.auto-sort-inv-disabled",
                        next ? "&a已開啟背包自動整理（僅整理主背包，不動快捷欄）。" : "&e已關閉背包自動整理。"
                );
                new AutoSortMenu(plugin, player).open();
            }
            case "toggle-container" -> {
                boolean next = sortManager.toggleContainerAutoSort(player);
                playToggleSound(player, next);
                sendConfigMessage(
                        plugin,
                        player,
                        next ? "messages.auto-sort-container-enabled" : "messages.auto-sort-container-disabled",
                        next ? "&a已開啟儲存型容器自動整理。" : "&e已關閉儲存型容器自動整理。"
                );
                new AutoSortMenu(plugin, player).open();
            }
            case "toggle-quick" -> {
                boolean next = sortManager.toggleQuickSort(player);
                playToggleSound(player, next);
                sendConfigMessage(
                        plugin,
                        player,
                        next ? "messages.auto-sort-quick-enabled" : "messages.auto-sort-quick-disabled",
                        next ? "&a已開啟快捷整理（Shift + 右鍵點擊空格）。" : "&e已關閉快捷整理。"
                );
                new AutoSortMenu(plugin, player).open();
            }
            case "reset-order" -> {
                sortManager.resetCategoryOrder(player);
                playSuccessSound(player);
                sendConfigMessage(
                        plugin,
                        player,
                        "messages.auto-sort-order-reset",
                        "&a已將自動整理大分類順序恢復為預設值。"
                );
                new AutoSortMenu(plugin, player).open();
            }
            case "sort-now" -> {
                boolean changed = sortManager.sortPlayerMainInventory(player);
                if (changed) {
                    playSuccessSound(player);
                } else {
                    playClickSound(player);
                }
                sendConfigMessage(
                        plugin,
                        player,
                        changed ? "messages.auto-sort-manual-done" : "messages.auto-sort-manual-unchanged",
                        changed ? "&a已完成主背包整理！" : "&7你的主背包目前已經是整齊狀態。"
                );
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