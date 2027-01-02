package com.kubryan.sfutilitybridge.gourmet;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.jetbrains.annotations.Nullable;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 跨插件「美食料理圖鑑」Java 箱子 GUI：
 * 支援來源動態分頁（自動隱藏未安裝插件）、已解鎖／未解鎖篩選、分頁瀏覽與純外觀稱號配戴子頁面。
 */
public final class GourmetCodexMenu extends BaseMenu {

    private static final int SIZE = 54;
    private static final int PAGE_SIZE = 28;
    private static final int[] CONTENT_SLOTS = {
            10, 11, 12, 13, 14, 15, 16,
            19, 20, 21, 22, 23, 24, 25,
            28, 29, 30, 31, 32, 33, 34,
            37, 38, 39, 40, 41, 42, 43
    };

    private enum ViewMode {
        ALL("全部"),
        UNLOCKED("已品嚐"),
        LOCKED("未品嚐");

        final String label;

        ViewMode(String label) {
            this.label = label;
        }

        ViewMode next() {
            return switch (this) {
                case ALL -> UNLOCKED;
                case UNLOCKED -> LOCKED;
                case LOCKED -> ALL;
            };
        }
    }

    private final GourmetCodexManager manager;
    private @Nullable GourmetSource selectedSource = null;
    private ViewMode viewMode = ViewMode.ALL;
    private boolean titleSubView = false;
    private int page = 0;
    private final Map<Integer, Runnable> slotActions = new HashMap<>();

    public GourmetCodexMenu(SFUtilityBridge plugin, Player viewer, GourmetCodexManager manager) {
        super(plugin, viewer, "gui.gourmet-codex", "&8&lSFU 終端 &7| &6&l美食料理圖鑑", SIZE);
        this.manager = manager;
    }

    @Override
    protected void setupItems() {
        render();
    }

    private void render() {
        inventory.clear();
        slotActions.clear();
        fillBorder();

        if (titleSubView) {
            renderTitleView();
            return;
        }

        int unlockedTotal = manager.getUnlockedCount(viewer.getUniqueId());
        int totalAll = manager.getTotalCount();
        double pct = totalAll > 0 ? (unlockedTotal * 100.0 / totalAll) : 0.0;

        // 頂排 slot 0：總進度
        placeItem(0, Material.BOOK, "&6&l美食收集總覽", List.of(
                "&7已品嚐：&e" + unlockedTotal + " &7/ &f" + totalAll + " &8(" + String.format(Locale.ROOT, "%.1f%%", pct) + ")",
                "&7收錄來源：&fExoticGarden / Gastronomicon /",
                "&fBreweryMenu / 生態魚料理 / Slimefun 食物",
                "&8※ 嚴格不包含原版食物"
        ), false, null);

        // 頂排 slot 1..6：全部 + 已安裝可用來源頁籤
        placeItem(1, Material.NETHER_STAR, (selectedSource == null ? "&e&l▶ " : "&7") + "全部來源",
                List.of("&7點擊顯示所有已啟用來源的料理"), selectedSource == null, () -> {
                    selectedSource = null;
                    page = 0;
                    playClick();
                    render();
                });

        List<GourmetSource> sources = manager.getAvailableSources();
        for (int i = 0; i < sources.size() && i < 5; i++) {
            GourmetSource src = sources.get(i);
            boolean active = (selectedSource == src);
            int srcTotal = manager.getEntriesForSource(src).size();
            int srcUnlocked = countUnlocked(src);
            placeItem(2 + i, src.icon(), (active ? "&e&l▶ " : "&f") + src.displayName(),
                    List.of("&7進度：&a" + srcUnlocked + " &7/ &f" + srcTotal), active, () -> {
                        selectedSource = src;
                        page = 0;
                        playClick();
                        render();
                    });
        }

        // 頂排 slot 8：篩選切換
        placeItem(8, Material.HOPPER, "&b篩選：" + viewMode.label,
                List.of("&7點擊切換：全部 / 已品嚐 / 未品嚐"), false, () -> {
                    viewMode = viewMode.next();
                    page = 0;
                    playClick();
                    render();
                });

        // 內容區
        List<GourmetEntry> filtered = buildFilteredEntries();
        int maxPage = Math.max(0, (filtered.size() - 1) / PAGE_SIZE);
        if (page > maxPage) {
            page = maxPage;
        }
        int start = page * PAGE_SIZE;
        SimpleDateFormat fmt = new SimpleDateFormat("yyyy-MM-dd");
        for (int i = 0; i < PAGE_SIZE && (start + i) < filtered.size(); i++) {
            GourmetEntry entry = filtered.get(start + i);
            GourmetCodexRepository.DishRecord rec = manager.getRepository().getDishRecord(viewer.getUniqueId(), entry.entryKey());
            if (rec != null) {
                placeItem(CONTENT_SLOTS[i], entry.iconMaterial(), "&a✓ &f" + entry.displayName(), List.of(
                        "&7來源：&e" + entry.source().displayName(),
                        "&7首次品嚐：&f" + fmt.format(new Date(rec.firstEatenAt())),
                        "&7累積品嚐：&b" + rec.eatCount() + " &7次"
                ), false, null);
            } else {
                placeItem(CONTENT_SLOTS[i], Material.GRAY_DYE, "&8？ " + entry.displayName(), List.of(
                        "&7來源：&8" + entry.source().displayName(),
                        "&8尚未品嚐，吃下一次即可收錄"
                ), false, null);
            }
        }

        if (filtered.isEmpty()) {
            placeItem(22, Material.PAPER, "&7目前沒有符合條件的料理",
                    List.of("&8可切換來源頁籤或篩選條件"), false, null);
        }

        // 底部導覽
        if (page > 0) {
            placeItem(45, Material.ARROW, "&e◀ 上一頁", List.of("&7第 " + page + " / " + (maxPage + 1) + " 頁"), false, () -> {
                page--;
                playClick();
                render();
            });
        }
        placeItem(49, Material.BARRIER, "&c關閉", List.of(), false, viewer::closeInventory);
        if (page < maxPage) {
            placeItem(53, Material.ARROW, "&e下一頁 ▶", List.of("&7第 " + (page + 2) + " / " + (maxPage + 1) + " 頁"), false, () -> {
                page++;
                playClick();
                render();
            });
        }
        placeItem(51, Material.NAME_TAG, "&d&l美食稱號", List.of(
                "&7查看與切換配戴里程碑純外觀稱號",
                "&7目前配戴：" + formatCurrentTitle()
        ), false, () -> {
            titleSubView = true;
            playClick();
            render();
        });
    }

    private void renderTitleView() {
        Set<String> unlocked = manager.getRepository().getUnlockedTitles(viewer.getUniqueId());
        String equipped = manager.getRepository().getEquippedTitleId(viewer.getUniqueId());
        int unlockedDishes = manager.getUnlockedCount(viewer.getUniqueId());
        int totalDishes = manager.getTotalCount();
        double pct = totalDishes > 0 ? (unlockedDishes * 100.0 / totalDishes) : 0.0;

        placeItem(4, Material.BOOK, "&d&l美食里程碑稱號", List.of(
                "&7目前進度：&e" + unlockedDishes + "/" + totalDishes + " &8(" + String.format(Locale.ROOT, "%.1f%%", pct) + ")",
                "&7純外觀稱號，無任何數值或戰鬥加成"
        ), false, null);

        List<GourmetCodexConfig.MilestoneTitle> milestones = manager.config().milestones();
        int[] slots = {19, 20, 21, 22, 23, 24, 25};
        for (int i = 0; i < milestones.size() && i < slots.length; i++) {
            GourmetCodexConfig.MilestoneTitle m = milestones.get(i);
            boolean has = unlocked.contains(m.id());
            boolean active = has && m.id().equalsIgnoreCase(equipped);
            Material mat = active ? Material.NETHER_STAR : (has ? Material.NAME_TAG : Material.GRAY_DYE);
            List<String> lore = new ArrayList<>();
            lore.add("&7解鎖條件：收集滿 &e" + m.percent() + "%");
            if (active) {
                lore.add("&a✔ 目前配戴中 &8（點擊卸下）");
            } else if (has) {
                lore.add("&e▸ 點擊配戴此稱號");
            } else {
                lore.add("&8尚未解鎖");
            }
            placeItem(slots[i], mat, (has ? m.formattedBadge() : "&8[" + m.title() + "]"), lore, active, has ? () -> {
                if (active) {
                    manager.equipTitle(viewer, null);
                } else {
                    manager.equipTitle(viewer, m.id());
                }
                playClick();
                render();
            } : null);
        }

        placeItem(49, Material.ARROW, "&e◀ 返回料理圖鑑", List.of(), false, () -> {
            titleSubView = false;
            playClick();
            render();
        });
    }

    private List<GourmetEntry> buildFilteredEntries() {
        List<GourmetEntry> base = manager.getEntriesForSource(selectedSource);
        Map<String, GourmetCodexRepository.DishRecord> mine = manager.getRepository().getPlayerEntries(viewer.getUniqueId());
        List<GourmetEntry> result = new ArrayList<>();
        for (GourmetEntry e : base) {
            boolean has = mine.containsKey(e.entryKey());
            if (viewMode == ViewMode.ALL
                    || (viewMode == ViewMode.UNLOCKED && has)
                    || (viewMode == ViewMode.LOCKED && !has)) {
                result.add(e);
            }
        }
        return result;
    }

    private int countUnlocked(GourmetSource source) {
        Map<String, GourmetCodexRepository.DishRecord> mine = manager.getRepository().getPlayerEntries(viewer.getUniqueId());
        int c = 0;
        for (GourmetEntry e : manager.getEntriesForSource(source)) {
            if (mine.containsKey(e.entryKey())) {
                c++;
            }
        }
        return c;
    }

    private String formatCurrentTitle() {
        var title = manager.getEquippedTitle(viewer.getUniqueId());
        return title != null ? title.formattedBadge() : "&7未配戴";
    }

    private void fillBorder() {
        ItemStack pane = new ItemStack(Material.GRAY_STAINED_GLASS_PANE);
        ItemMeta meta = pane.getItemMeta();
        if (meta != null) {
            meta.displayName(Component.empty());
            pane.setItemMeta(meta);
        }
        for (int i = 0; i < SIZE; i++) {
            int row = i / 9;
            int col = i % 9;
            if (row == 0 || row == 5 || col == 0 || col == 8) {
                inventory.setItem(i, pane);
            }
        }
    }

    private void placeItem(int slot, Material mat, String name, List<String> loreLines, boolean glint, @Nullable Runnable action) {
        ItemStack item = new ItemStack(mat);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.displayName(colorizeItemText(name));
            List<Component> lore = new ArrayList<>(loreLines.size());
            for (String line : loreLines) {
                lore.add(colorizeItemText(line));
            }
            meta.lore(lore);
            if (glint) {
                meta.setEnchantmentGlintOverride(true);
            }
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_ADDITIONAL_TOOLTIP);
            item.setItemMeta(meta);
        }
        inventory.setItem(slot, item);
        if (action != null) {
            slotActions.put(slot, action);
        }
    }

    private void playClick() {
        viewer.playSound(viewer.getLocation(), Sound.UI_BUTTON_CLICK, 0.5f, 1.1f);
    }

    @Override
    public void handleClick(InventoryClickEvent event) {
        event.setCancelled(true);
        Runnable action = slotActions.get(event.getRawSlot());
        if (action != null) {
            action.run();
        }
    }
}
