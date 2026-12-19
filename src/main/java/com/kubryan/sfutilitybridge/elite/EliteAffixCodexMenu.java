package com.kubryan.sfutilitybridge.elite;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import com.kubryan.sfutilitybridge.gui.ConvenienceGuideMenu;
import com.kubryan.sfutilitybridge.gui.WorldTierMenu;
import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * 菁英怪詞條圖鑑 GUI（Java 54 格；基岩版自動分流至原生表單）：
 * <ul>
 *     <li>頂列 5 大分類：全部／進攻壓制／防禦反制／領域機動／死亡與光環。</li>
 *     <li>每張卡片完整顯示效果、冷卻、反制技巧與互斥詞條。</li>
 * </ul>
 */
public final class EliteAffixCodexMenu extends BaseMenu {

    private static final int[] GRID_SLOTS = {
            10, 11, 12, 13, 14, 15, 16,
            19, 20, 21, 22, 23, 24, 25,
            28, 29, 30, 31, 32, 33, 34,
            37, 38, 39, 40, 41, 42, 43
    };
    private static final int PAGE_SIZE = GRID_SLOTS.length;

    private static final int TAB_ALL_SLOT = 2;
    private static final int TAB_OFFENSE_SLOT = 3;
    private static final int TAB_DEFENSE_SLOT = 4;
    private static final int TAB_MOBILITY_SLOT = 5;
    private static final int TAB_MECHANIC_SLOT = 6;

    private static final int PREV_SLOT = 45;
    private static final int GUIDE_SLOT = 47;
    private static final int TIER_SLOT = 48;
    private static final int INFO_SLOT = 49;
    private static final int CLOSE_SLOT = 51;
    private static final int NEXT_SLOT = 53;

    private EliteAffix.CodexCategory category;
    private int page;

    public EliteAffixCodexMenu(SFUtilityBridge plugin, Player viewer) {
        this(plugin, viewer, EliteAffix.CodexCategory.ALL, 0);
    }

    public EliteAffixCodexMenu(SFUtilityBridge plugin, Player viewer, EliteAffix.CodexCategory category, int page) {
        super(plugin, viewer, "gui.elite-affix-codex", "&c&l✦ 菁英怪詞條圖鑑（共 " + EliteAffix.values().length + " 種）", 54);
        this.category = category != null ? category : EliteAffix.CodexCategory.ALL;
        this.page = Math.max(0, page);
    }

    @Override
    public void open() {
        var bedrock = plugin.getBedrockFormManager();
        if (bedrock != null && bedrock.isAvailableFor(viewer) && bedrock.openEliteAffixCodexForm(viewer)) {
            return;
        }
        super.open();
    }

    @Override
    protected void setupItems() {
        ItemStack bg = makeItem(Material.BLACK_STAINED_GLASS_PANE, " ", List.of(), false);
        for (int i = 0; i < inventory.getSize(); i++) {
            inventory.setItem(i, bg);
        }

        inventory.setItem(TAB_ALL_SLOT, makeTab(Material.BOOK, EliteAffix.CodexCategory.ALL));
        inventory.setItem(TAB_OFFENSE_SLOT, makeTab(Material.IRON_SWORD, EliteAffix.CodexCategory.OFFENSE));
        inventory.setItem(TAB_DEFENSE_SLOT, makeTab(Material.SHIELD, EliteAffix.CodexCategory.DEFENSE));
        inventory.setItem(TAB_MOBILITY_SLOT, makeTab(Material.ENDER_PEARL, EliteAffix.CodexCategory.MOBILITY));
        inventory.setItem(TAB_MECHANIC_SLOT, makeTab(Material.LIGHTNING_ROD, EliteAffix.CodexCategory.MECHANIC));

        List<EliteAffix> list = filterAffixes(category);
        int totalPages = Math.max(1, (list.size() + PAGE_SIZE - 1) / PAGE_SIZE);
        this.page = Math.clamp(this.page, 0, totalPages - 1);

        int start = page * PAGE_SIZE;
        int end = Math.min(list.size(), start + PAGE_SIZE);
        for (int i = start; i < end; i++) {
            inventory.setItem(GRID_SLOTS[i - start], buildAffixCard(list.get(i)));
        }

        if (page > 0) {
            inventory.setItem(PREV_SLOT, makeItem(Material.ARROW, "&e◀ 上一頁", List.of("&7前往第 " + page + " 頁"), false));
        }
        inventory.setItem(GUIDE_SLOT, makeItem(Material.COMPASS, "&b◀ 世界便利功能指南", List.of(), false));
        inventory.setItem(TIER_SLOT, makeItem(Material.NETHER_STAR, "&6個人世界階級", List.of("&7切換難度與查看掉落加成"), false));
        inventory.setItem(INFO_SLOT, makeItem(
                Material.LECTERN,
                "&6&l菁英規則總覽 &8（第 " + (page + 1) + "/" + totalPages + " 頁）",
                List.of(
                        "&f▪ 星級與詞條數 &7：★1(1) / ★2(2) / ★3(2) / ★4(3)",
                        "&f▪ 安全保護 &7：領地內&a不會&7自然生成菁英怪",
                        "&f▪ 滿血防秒殺 &7：血量 ≥ 90% 受致命怪傷保留半顆心 (60s)",
                        "&f▪ 僕從與分裂體 &7：0 掉落、0 經驗、0 mcMMO（防刷）",
                        "&f▪ 掉落歸屬 &7：需玩家合計傷害達門檻才觸發共享掉落池"
                ),
                false
        ));
        inventory.setItem(CLOSE_SLOT, makeItem(Material.BARRIER, "&c關閉圖鑑", List.of(), false));
        if (page + 1 < totalPages) {
            inventory.setItem(NEXT_SLOT, makeItem(Material.ARROW, "&e下一頁 ▶", List.of("&7前往第 " + (page + 2) + " 頁"), false));
        }
    }

    @Override
    public void handleClick(InventoryClickEvent event) {
        switch (event.getRawSlot()) {
            case TAB_ALL_SLOT -> switchCategory(EliteAffix.CodexCategory.ALL);
            case TAB_OFFENSE_SLOT -> switchCategory(EliteAffix.CodexCategory.OFFENSE);
            case TAB_DEFENSE_SLOT -> switchCategory(EliteAffix.CodexCategory.DEFENSE);
            case TAB_MOBILITY_SLOT -> switchCategory(EliteAffix.CodexCategory.MOBILITY);
            case TAB_MECHANIC_SLOT -> switchCategory(EliteAffix.CodexCategory.MECHANIC);
            case PREV_SLOT -> {
                if (page > 0) {
                    playClickSound(viewer);
                    page--;
                    setupItems();
                }
            }
            case NEXT_SLOT -> {
                playClickSound(viewer);
                page++;
                setupItems();
            }
            case GUIDE_SLOT -> {
                playClickSound(viewer);
                new ConvenienceGuideMenu(plugin, viewer).open();
            }
            case TIER_SLOT -> {
                playClickSound(viewer);
                new WorldTierMenu(plugin, viewer).open();
            }
            case CLOSE_SLOT -> {
                playClickSound(viewer);
                viewer.closeInventory();
            }
            default -> {
            }
        }
    }

    private void switchCategory(EliteAffix.CodexCategory target) {
        playClickSound(viewer);
        this.category = target;
        this.page = 0;
        setupItems();
    }

    private ItemStack makeTab(Material mat, EliteAffix.CodexCategory target) {
        boolean active = this.category == target;
        long count = filterAffixes(target).size();
        return makeItem(
                mat,
                (active ? "&a&l▸ " : "&f") + target.getLabel() + " &8(" + count + ")",
                List.of(active ? "&a目前檢視此分類" : "&e▸ 點擊切換分類"),
                active
        );
    }

    private static ItemStack buildAffixCard(EliteAffix affix) {
        Material icon = switch (affix.getCategory()) {
            case OFFENSE -> Material.RED_DYE;
            case DEFENSE -> Material.IRON_CHESTPLATE;
            case MOBILITY -> Material.FEATHER;
            case MECHANIC -> Material.NETHER_STAR;
            default -> Material.NAME_TAG;
        };
        List<String> lore = new ArrayList<>();
        lore.add("&7分類：&f" + affix.getCategory().getLabel() + " &8| ID：" + affix.getId());
        lore.add("&8&m────────────────────");
        lore.add("&f效果：&e" + affix.getDescription());
        lore.add("&a反制：&7" + affix.getCounterHint());
        List<String> conflicts = affix.getConflictNames();
        lore.add(conflicts.isEmpty()
                ? "&8互斥詞條：無"
                : "&c互斥詞條：&7" + String.join("、", conflicts));
        return makeItem(icon, affix.getColorCode() + "&l[" + affix.getDisplayName() + "]", lore, false);
    }

    public static List<EliteAffix> filterAffixes(EliteAffix.CodexCategory category) {
        return Arrays.stream(EliteAffix.values())
                .filter(a -> category == EliteAffix.CodexCategory.ALL || a.getCategory() == category)
                .toList();
    }

    private static ItemStack makeItem(Material mat, String name, List<String> loreLines, boolean glint) {
        ItemStack s = new ItemStack(mat, 1);
        ItemMeta meta = s.getItemMeta();
        if (meta != null) {
            meta.displayName(colorizeItemText(name));
            if (loreLines != null && !loreLines.isEmpty()) {
                List<Component> lore = new ArrayList<>(loreLines.size());
                for (String l : loreLines) {
                    lore.add(colorizeItemText(l));
                }
                meta.lore(lore);
            }
            if (glint) {
                meta.setEnchantmentGlintOverride(true);
            }
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_ENCHANTS);
            s.setItemMeta(meta);
        }
        return s;
    }
}
