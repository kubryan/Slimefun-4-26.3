package com.kubryan.sfutilitybridge.decor;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.decor.PaintingSwitchSupport.FitFailure;
import com.kubryan.sfutilitybridge.decor.PaintingSwitchSupport.SizeFilter;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import com.kubryan.sfutilitybridge.gui.GuiTheme;
import net.kyori.adventure.text.Component;
import org.bukkit.Art;
import org.bukkit.Material;
import org.bukkit.entity.Painting;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 畫作切換器 GUI（54 格雙色鑲框畫廊排版：頂部尺寸篩選頁籤 + 高亮指示條 + 置中 7×3 畫作區）。
 */
public final class PaintingSwitchMenu extends BaseMenu {

    private static final int PAGE_SIZE = 21;
    private static final int[] INNER_ROW_STARTS = {19, 28, 37};
    private static final int INNER_COLS = 7;

    private final Painting painting;
    private SizeFilter activeFilter = SizeFilter.ALL;
    private boolean fitOnly = false;
    private int page = 0;

    private final Map<Integer, Art> slotArtMap = new HashMap<>();
    private final Map<Integer, FitFailure> slotFitMap = new HashMap<>();

    public PaintingSwitchMenu(SFUtilityBridge plugin, Player viewer, Painting painting) {
        super(
                plugin,
                viewer,
                "gui.painting-switch-menu",
                "&8&lSFU 終端 &7| &6&l畫作切換器 &7· &7&l" + PaintingSwitchSupport.formatFacingZh(painting != null ? painting.getFacing() : null),
                54
        );
        this.painting = painting;
    }

    @Override
    protected void setupItems() {
        slotArtMap.clear();
        slotFitMap.clear();

        if (!isPaintingAlive()) {
            notifyPaintingGoneAndClose();
            return;
        }

        drawTwoToneFrame();

        List<Art> allArts = PaintingSwitchSupport.loadAllArtsSorted();
        Map<Art, FitFailure> fitCache = new HashMap<>(allArts.size());
        int totalFitCount = 0;
        for (Art art : allArts) {
            FitFailure fit = PaintingSwitchSupport.evaluateFit(plugin, viewer, painting, art);
            fitCache.put(art, fit);
            if (fit.isFit()) {
                totalFitCount++;
            }
        }

        renderTopFilterTabs(allArts, fitCache);

        List<Art> filtered = new ArrayList<>();
        for (Art art : allArts) {
            if (!activeFilter.matches(art.getBlockWidth(), art.getBlockHeight())) {
                continue;
            }
            if (fitOnly && !fitCache.getOrDefault(art, FitFailure.UNSUPPORTED_FACING).isFit()) {
                continue;
            }
            filtered.add(art);
        }

        int totalPages = Math.max(1, (int) Math.ceil(filtered.size() / (double) PAGE_SIZE));
        if (page >= totalPages) {
            page = totalPages - 1;
        }
        if (page < 0) {
            page = 0;
        }

        int startIdx = page * PAGE_SIZE;
        int endIdx = Math.min(filtered.size(), startIdx + PAGE_SIZE);
        List<Art> pageItems = filtered.subList(startIdx, endIdx);

        renderPaintingGrid(pageItems, fitCache);
        renderBottomBar(allArts.size(), totalFitCount, totalPages);
    }

    private void drawTwoToneFrame() {
        GuiTheme theme = GuiTheme.readFor(plugin, viewer);
        ItemStack bezel = theme.createBezelPane();
        ItemStack topDiv = theme.createTopDividerPane(Material.YELLOW_STAINED_GLASS_PANE);
        ItemStack canvas = theme.createCanvasItem();

        for (int i = 0; i < 54; i++) {
            inventory.setItem(i, bezel);
        }
        for (int i = 9; i <= 17; i++) {
            inventory.setItem(i, topDiv);
        }
        for (int rowStart : INNER_ROW_STARTS) {
            for (int col = 0; col < INNER_COLS; col++) {
                inventory.setItem(rowStart + col, canvas);
            }
        }
    }

    private void renderTopFilterTabs(List<Art> allArts, Map<Art, FitFailure> fitCache) {
        for (SizeFilter filter : SizeFilter.values()) {
            int matchCount = 0;
            int fitCount = 0;
            for (Art art : allArts) {
                if (filter.matches(art.getBlockWidth(), art.getBlockHeight())) {
                    matchCount++;
                    if (fitCache.getOrDefault(art, FitFailure.UNSUPPORTED_FACING).isFit()) {
                        fitCount++;
                    }
                }
            }

            boolean selected = (filter == activeFilter);
            String title = (selected ? "&e&l✦ " : "&f") + filter.displayName();
            List<String> lore = new ArrayList<>();
            lore.add("&7" + filter.description());
            lore.add("&7此類畫作：&f" + matchCount + " 幅 &8| &7可放入：&a" + fitCount + " 幅");
            lore.add("");
            lore.add(selected ? "&a✔ 目前檢視中" : "&e▸ 點擊切換分類");

            ItemStack icon = buildIcon(tabMaterial(filter), title, lore, selected);
            inventory.setItem(filter.tabSlot(), icon);
            slotActions.put(filter.tabSlot(), "tab:" + filter.name());

            if (selected) {
                GuiTheme theme = GuiTheme.readFor(plugin, viewer);
                ItemStack indicator = theme.createIndicatorPane("&f▲ 目前篩選：" + filter.displayName());
                inventory.setItem(filter.tabSlot() + 9, indicator);
            }
        }
    }

    private void renderPaintingGrid(List<Art> pageItems, Map<Art, FitFailure> fitCache) {
        if (pageItems.isEmpty()) {
            ItemStack empty = buildIcon(
                    Material.LIGHT_GRAY_STAINED_GLASS_PANE,
                    "&7此分類沒有符合條件的畫作",
                    List.of("&7可嘗試切換上方尺寸分類", "&7或點擊下方「顯示全部」檢視所有畫作"),
                    false
            );
            inventory.setItem(31, empty);
            return;
        }

        Art currentArt = painting.getArt();
        int idx = 0;
        for (int rowIdx = 0; rowIdx < INNER_ROW_STARTS.length && idx < pageItems.size(); rowIdx++) {
            int remaining = pageItems.size() - idx;
            int rowCount = Math.min(INNER_COLS, remaining);
            int[] slots = (rowCount == INNER_COLS)
                    ? sequentialRowSlots(INNER_ROW_STARTS[rowIdx], INNER_COLS)
                    : PaintingSwitchSupport.computeCenteredRowSlots(INNER_ROW_STARTS[rowIdx], rowCount, INNER_COLS);

            for (int slot : slots) {
                Art art = pageItems.get(idx++);
                boolean isCurrent = art.equals(currentArt);
                FitFailure fit = fitCache.getOrDefault(art, FitFailure.UNSUPPORTED_FACING);
                inventory.setItem(slot, buildPaintingCard(art, isCurrent, fit));
                slotActions.put(slot, "art");
                slotArtMap.put(slot, art);
                slotFitMap.put(slot, fit);
            }
        }
    }

    private void renderBottomBar(int totalCount, int totalFitCount, int totalPages) {
        Art current = painting.getArt();
        String currentName = PaintingSwitchSupport.formatDisplayName(PaintingSwitchSupport.resolveKeyValue(current));
        String currentSize = PaintingSwitchSupport.formatSizeLabel(current.getBlockWidth(), current.getBlockHeight());

        ItemStack statusBadge = buildIcon(
                Material.PAINTING,
                "&6&l目前畫作：&f" + currentName,
                List.of(
                        "&7目前尺寸：&e" + currentSize,
                        "&7牆面朝向：&f" + PaintingSwitchSupport.formatFacingZh(painting.getFacing()),
                        "&7可放入此牆面：&a" + totalFitCount + " &7/ &f" + totalCount + " 幅"
                ),
                true
        );
        inventory.setItem(46, statusBadge);

        if (page > 0) {
            inventory.setItem(48, buildIcon(
                    Material.ARROW,
                    "&e« 上一頁",
                    List.of("&7前往第 &f" + page + " &7/ &f" + totalPages + " &7頁"),
                    false
            ));
            slotActions.put(48, "prev_page");
        }

        inventory.setItem(49, buildIcon(
                fitOnly ? Material.LIME_DYE : Material.SPYGLASS,
                "&b&l第 " + (page + 1) + " / " + totalPages + " 頁",
                List.of(
                        "&7顯示模式：" + (fitOnly ? "&a僅顯示可放入畫作" : "&f顯示全部畫作（含空間不足）"),
                        "",
                        "&e▸ 點擊切換「全部／僅可放入」"
                ),
                fitOnly
        ));
        slotActions.put(49, "toggle_fit_only");

        if (page + 1 < totalPages) {
            inventory.setItem(50, buildIcon(
                    Material.ARROW,
                    "&e下一頁 »",
                    List.of("&7前往第 &f" + (page + 2) + " &7/ &f" + totalPages + " &7頁"),
                    false
            ));
            slotActions.put(50, "next_page");
        }

        inventory.setItem(53, buildIcon(
                Material.BARRIER,
                "&c&l關閉選單",
                List.of("&7點擊結束畫作切換"),
                false
        ));
        slotActions.put(53, "close");
    }

    private ItemStack buildPaintingCard(Art art, boolean isCurrent, FitFailure fit) {
        String displayName = PaintingSwitchSupport.formatDisplayName(PaintingSwitchSupport.resolveKeyValue(art));
        String sizeLabel = PaintingSwitchSupport.formatSizeLabel(art.getBlockWidth(), art.getBlockHeight());
        String keyStr = PaintingSwitchSupport.resolveKeyString(art);

        if (isCurrent) {
            return buildIcon(
                    Material.GLOW_ITEM_FRAME,
                    "&a&l★ " + displayName,
                    List.of(
                            "&7尺寸：&e" + sizeLabel + " &8(寬 " + art.getBlockWidth() + " × 高 " + art.getBlockHeight() + ")",
                            "&8ID：" + keyStr,
                            "",
                            "&a✔ 目前使用中"
                    ),
                    true
            );
        }

        if (fit.isFit()) {
            return buildIcon(
                    Material.PAINTING,
                    "&f&l" + displayName,
                    List.of(
                            "&7尺寸：&b" + sizeLabel + " &8(寬 " + art.getBlockWidth() + " × 高 " + art.getBlockHeight() + ")",
                            "&8ID：" + keyStr,
                            "",
                            "&e▸ 點擊立即套用此畫作"
                    ),
                    false
            );
        }

        return buildIcon(
                Material.GRAY_DYE,
                "&8" + displayName + " &7(空間不足)",
                List.of(
                        "&7尺寸：&c" + sizeLabel + " &8(寬 " + art.getBlockWidth() + " × 高 " + art.getBlockHeight() + ")",
                        "&8ID：" + keyStr,
                        "",
                        "&c✘ 尺寸不合，無法放入目前牆面空位",
                        "&8原因：" + fit.reason()
                ),
                false
        );
    }

    @Override
    public void handleClick(InventoryClickEvent event) {
        int rawSlot = event.getRawSlot();
        String action = slotActions.get(rawSlot);
        if (action == null) {
            return;
        }
        if ("close".equals(action)) {
            playClickSound(viewer);
            viewer.closeInventory();
            return;
        }
        if (!isPaintingAlive()) {
            notifyPaintingGoneAndClose();
            return;
        }

        if (action.startsWith("tab:")) {
            SizeFilter clicked = SizeFilter.fromTabSlot(rawSlot);
            if (clicked != null && clicked != activeFilter) {
                activeFilter = clicked;
                page = 0;
                playClickSound(viewer);
                refresh();
            }
            return;
        }

        if ("prev_page".equals(action)) {
            if (page > 0) {
                page--;
                playClickSound(viewer);
                refresh();
            }
            return;
        }

        if ("next_page".equals(action)) {
            page++;
            playClickSound(viewer);
            refresh();
            return;
        }

        if ("toggle_fit_only".equals(action)) {
            fitOnly = !fitOnly;
            page = 0;
            playToggleSound(viewer, fitOnly);
            refresh();
            return;
        }

        if ("art".equals(action)) {
            Art chosen = slotArtMap.get(rawSlot);
            if (chosen == null) {
                return;
            }
            if (chosen.equals(painting.getArt())) {
                playClickSound(viewer);
                viewer.sendActionBar(colorizeItemText("&7此畫作已經是目前顯示的畫作。"));
                return;
            }
            FitFailure cachedFit = slotFitMap.getOrDefault(rawSlot, FitFailure.NONE);
            if (!cachedFit.isFit()) {
                playErrorSound(viewer);
                viewer.sendActionBar(colorizeItemText("&c✘ 尺寸不合：" + cachedFit.reason()));
                return;
            }
            PaintingSwitchSupport.applyArt(plugin, viewer, painting, chosen);
            if (isPaintingAlive()) {
                refresh();
            } else {
                notifyPaintingGoneAndClose();
            }
        }
    }

    private boolean isPaintingAlive() {
        return painting != null && painting.isValid() && !painting.isDead();
    }

    private void notifyPaintingGoneAndClose() {
        playErrorSound(viewer);
        BaseMenu.sendConfigMessage(plugin, viewer, "messages.painting-gone",
                "&c目標畫作已消失或被拆除，已關閉畫作切換器。");
        viewer.closeInventory();
    }

    private void refresh() {
        inventory.clear();
        slotActions.clear();
        setupItems();
    }

    private static int[] sequentialRowSlots(int start, int count) {
        int[] slots = new int[count];
        for (int i = 0; i < count; i++) {
            slots[i] = start + i;
        }
        return slots;
    }

    private static Material tabMaterial(SizeFilter filter) {
        return switch (filter) {
            case ALL -> Material.BOOK;
            case SIZE_1X1 -> Material.SMALL_AMETHYST_BUD;
            case SIZE_RECT_SMALL -> Material.OAK_HANGING_SIGN;
            case SIZE_2X2 -> Material.MEDIUM_AMETHYST_BUD;
            case SIZE_3X -> Material.LARGE_AMETHYST_BUD;
            case SIZE_4X_WIDE -> Material.MAP;
            case SIZE_4X4 -> Material.AMETHYST_CLUSTER;
        };
    }

    private static ItemStack buildStaticPane(Material material, String name) {
        ItemStack pane = new ItemStack(material);
        ItemMeta meta = pane.getItemMeta();
        if (meta != null) {
            meta.displayName(colorizeItemText(name));
            pane.setItemMeta(meta);
        }
        return pane;
    }

    private static ItemStack buildIcon(Material material, String name, List<String> loreLines, boolean glint) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.displayName(colorizeItemText(name));
            if (loreLines != null && !loreLines.isEmpty()) {
                List<Component> lore = new ArrayList<>(loreLines.size());
                for (String line : loreLines) {
                    lore.add(colorizeItemText(line));
                }
                meta.lore(lore);
            }
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_ENCHANTS);
            if (glint) {
                meta.setEnchantmentGlintOverride(true);
            }
            item.setItemMeta(meta);
        }
        return item;
    }
}
