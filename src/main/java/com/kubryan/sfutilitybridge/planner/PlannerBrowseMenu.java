package com.kubryan.sfutilitybridge.planner;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.List;

/**
 * 製作材料規劃器瀏覽選單（支援 Slimefun 分類瀏覽、分類內物品、搜尋結果與搜尋歷史）。
 */
public class PlannerBrowseMenu extends BaseMenu {

    private static final int PAGE_SIZE = 45;

    private enum ViewType {
        CATEGORIES,
        CATEGORY_ITEMS,
        SEARCH_RESULTS,
        SEARCH_HISTORY
    }

    private final MaterialPlannerManager planner;
    private final ViewType viewType;
    private final String titleContext;
    private final int page;
    private final List<MaterialPlannerManager.CategoryEntry> categories;
    private final List<MaterialPlannerManager.IndexedItem> items;
    private final List<String> history;
    private final Runnable backAction;

    private PlannerBrowseMenu(
            SFUtilityBridge plugin,
            Player viewer,
            ViewType viewType,
            String headerTitle,
            String titleContext,
            int page,
            List<MaterialPlannerManager.CategoryEntry> categories,
            List<MaterialPlannerManager.IndexedItem> items,
            List<String> history,
            Runnable backAction
    ) {
        super(plugin, viewer, "gui.material-planner-browse", headerTitle, 54);
        this.planner = plugin.getMaterialPlannerManager();
        this.viewType = viewType;
        this.titleContext = titleContext;
        this.page = Math.max(0, page);
        this.categories = categories;
        this.items = items;
        this.history = history;
        this.backAction = backAction;
    }

    public static void openCategories(SFUtilityBridge plugin, Player viewer, int page) {
        MaterialPlannerManager planner = plugin.getMaterialPlannerManager();
        new PlannerBrowseMenu(
                plugin, viewer, ViewType.CATEGORIES,
                "&8&lSFU 終端 &7| &a&lSlimefun 分類",
                "", page, planner.getCategories(), List.of(), List.of(),
                () -> new PlannerHomeMenu(plugin, viewer).open()
        ).open();
    }

    public static void openCategoryItems(
            SFUtilityBridge plugin,
            Player viewer,
            MaterialPlannerManager.CategoryEntry category,
            int categoryPage,
            int itemPage
    ) {
        new PlannerBrowseMenu(
                plugin, viewer, ViewType.CATEGORY_ITEMS,
                "&8&lSFU 終端 &7| &a&l分類 &7· &f&l" + category.resolveDisplayNameFor(viewer),
                category.key(), itemPage, List.of(), category.items(), List.of(),
                () -> openCategories(plugin, viewer, categoryPage)
        ).open();
    }

    public static void openSearchResults(SFUtilityBridge plugin, Player viewer, String query, int page) {
        MaterialPlannerManager planner = plugin.getMaterialPlannerManager();
        List<MaterialPlannerManager.IndexedItem> matched = planner.searchItems(query);
        new PlannerBrowseMenu(
                plugin, viewer, ViewType.SEARCH_RESULTS,
                "&8&lSFU 終端 &7| &b&l搜尋 &7· &f&l" + query,
                query, page, List.of(), matched, List.of(),
                () -> new PlannerHomeMenu(plugin, viewer).open()
        ).open();
    }

    public static void openSearchHistory(SFUtilityBridge plugin, Player viewer) {
        MaterialPlannerManager planner = plugin.getMaterialPlannerManager();
        new PlannerBrowseMenu(
                plugin, viewer, ViewType.SEARCH_HISTORY,
                "&8&lSFU 終端 &7| &e&l搜尋歷史",
                "", 0, List.of(), List.of(), planner.getSearchHistory(viewer),
                () -> new PlannerHomeMenu(plugin, viewer).open()
        ).open();
    }

    @Override
    protected void setupItems() {
        int totalCount = switch (viewType) {
            case CATEGORIES -> categories.size();
            case CATEGORY_ITEMS, SEARCH_RESULTS -> items.size();
            case SEARCH_HISTORY -> history.size();
        };
        int totalPages = Math.max(1, (int) Math.ceil(totalCount / (double) PAGE_SIZE));
        int safePage = Math.min(page, totalPages - 1);
        int start = safePage * PAGE_SIZE;
        int end = Math.min(start + PAGE_SIZE, totalCount);

        if (totalCount == 0) {
            registerButton(
                    null, "empty", 22, Material.BARRIER,
                    viewType == ViewType.SEARCH_HISTORY ? "&7目前沒有搜尋歷史紀錄" : "&7找不到符合條件的物品",
                    List.of("&7請嘗試更換關鍵字或返回上一頁")
            );
        } else {
            for (int i = start; i < end; i++) {
                int slot = i - start;
                switch (viewType) {
                    case CATEGORIES -> renderCategoryIcon(slot, i, categories.get(i));
                    case CATEGORY_ITEMS, SEARCH_RESULTS -> renderItemIcon(slot, i, items.get(i));
                    case SEARCH_HISTORY -> renderHistoryIcon(slot, i, history.get(i));
                }
            }
        }

        if (safePage > 0) {
            registerButton(null, "prev", 45, Material.ARROW, "&e◀ 上一頁",
                    List.of("&7第 &f" + (safePage + 1) + " &7/ &f" + totalPages + " &7頁"));
        }
        registerButton(null, "back", 49, Material.ARROW, "&7&l返回上一頁", List.of());

        if (viewType == ViewType.SEARCH_HISTORY && !history.isEmpty()) {
            registerButton(null, "clear-history", 51, Material.RED_DYE, "&c&l清空全部搜尋歷史", List.of());
        }
        if (safePage + 1 < totalPages) {
            registerButton(null, "next", 53, Material.ARROW, "&e下一頁 ▶",
                    List.of("&7第 &f" + (safePage + 1) + " &7/ &f" + totalPages + " &7頁"));
        }

        fillBackground();
    }

    private void renderCategoryIcon(int slot, int index, MaterialPlannerManager.CategoryEntry cat) {
        ItemStack icon = cat.resolveIconFor(viewer);
        icon.setAmount(1);
        String catName = cat.resolveDisplayNameFor(viewer);
        ItemMeta meta = icon.getItemMeta();
        if (meta != null) {
            meta.displayName(colorizeItemText("&a&l" + catName));
            meta.lore(List.of(
                    colorizeItemText("&7包含物品數：&f" + cat.items().size() + " &7項"),
                    Component.empty(),
                    colorizeItemText("&e▸ 點擊瀏覽此分類物品")
            ));
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
            icon.setItemMeta(meta);
        }
        inventory.setItem(slot, icon);
        slotActions.put(slot, "cat:" + index);
    }

    private void renderItemIcon(int slot, int index, MaterialPlannerManager.IndexedItem entry) {
        ItemStack icon = entry.item().getItem().clone();
        icon.setAmount(1);
        ItemMeta meta = icon.getItemMeta();
        if (meta != null) {
            PlannerModels.ResearchStatus rs = planner.resolveResearchStatus(viewer, entry.item());
            meta.displayName(colorizeItemText("&6&l" + entry.displayName()));
            meta.lore(List.of(
                    colorizeItemText("&7Slimefun ID：&f" + entry.id()),
                    colorizeItemText("&7研究狀態：" + rs.javaBadge()),
                    Component.empty(),
                    colorizeItemText("&e▸ 點擊開始計算製作材料")
            ));
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
            icon.setItemMeta(meta);
        }
        inventory.setItem(slot, icon);
        slotActions.put(slot, "item:" + index);
    }

    private void renderHistoryIcon(int slot, int index, String keyword) {
        ItemStack icon = new ItemStack(Material.PAPER);
        ItemMeta meta = icon.getItemMeta();
        if (meta != null) {
            meta.displayName(colorizeItemText("&b&l" + keyword));
            meta.lore(List.of(
                    colorizeItemText("&e▸ 點擊重新搜尋此關鍵字")
            ));
            icon.setItemMeta(meta);
        }
        inventory.setItem(slot, icon);
        slotActions.put(slot, "hist:" + index);
    }

    @Override
    public void handleClick(InventoryClickEvent event) {
        String action = slotActions.get(event.getSlot());
        if (action == null) {
            return;
        }

        if (action.startsWith("cat:")) {
            int idx = Integer.parseInt(action.substring(4));
            if (idx >= 0 && idx < categories.size()) {
                playClickSound(viewer);
                openCategoryItems(plugin, viewer, categories.get(idx), page, 0);
            }
            return;
        }
        if (action.startsWith("item:")) {
            int idx = Integer.parseInt(action.substring(5));
            if (idx >= 0 && idx < items.size()) {
                MaterialPlannerManager.IndexedItem chosen = items.get(idx);
                playClickSound(viewer);
                Runnable returnHere = () -> new PlannerBrowseMenu(
                        plugin, viewer, viewType,
                        viewType == ViewType.SEARCH_RESULTS ? "&8&l搜尋 &7| &b" + titleContext : "&8&l分類物品",
                        titleContext, page, categories, items, history, backAction
                ).open();
                new PlannerResultMenu(plugin, viewer, chosen.item(), 1, PlannerModels.PlanMode.BASE, returnHere).open();
            }
            return;
        }
        if (action.startsWith("hist:")) {
            int idx = Integer.parseInt(action.substring(5));
            if (idx >= 0 && idx < history.size()) {
                String kw = history.get(idx);
                planner.recordSearchHistory(viewer, kw);
                playClickSound(viewer);
                openSearchResults(plugin, viewer, kw, 0);
            }
            return;
        }

        switch (action) {
            case "prev" -> {
                playClickSound(viewer);
                reopenAtPage(Math.max(0, page - 1));
            }
            case "next" -> {
                playClickSound(viewer);
                reopenAtPage(page + 1);
            }
            case "clear-history" -> {
                planner.clearSearchHistory(viewer);
                playClickSound(viewer);
                openSearchHistory(plugin, viewer);
            }
            case "back" -> {
                playClickSound(viewer);
                if (backAction != null) {
                    backAction.run();
                } else {
                    new PlannerHomeMenu(plugin, viewer).open();
                }
            }
            default -> {
            }
        }
    }

    private void reopenAtPage(int nextPage) {
        new PlannerBrowseMenu(
                plugin, viewer, viewType,
                switch (viewType) {
                    case CATEGORIES -> "&8&l材料規劃器 &7| &aSlimefun 分類";
                    case SEARCH_RESULTS -> "&8&l搜尋 &7| &b" + titleContext;
                    case SEARCH_HISTORY -> "&8&l材料規劃器 &7| &e搜尋歷史";
                    case CATEGORY_ITEMS -> "&8&l分類物品";
                },
                titleContext, nextPage, categories, items, history, backAction
        ).open();
    }
}
