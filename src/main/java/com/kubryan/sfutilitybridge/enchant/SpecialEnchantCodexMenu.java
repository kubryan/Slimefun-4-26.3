package com.kubryan.sfutilitybridge.enchant;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import com.kubryan.sfutilitybridge.gui.ConvenienceGuideMenu;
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
 * SFU 特殊附魔圖鑑 GUI（Java 54 格；基岩版自動分流至原生表單）：
 * <ul>
 *     <li>頂列 5 大篩選：全部／戰鬥／移動探索／實用工具／紅字詛咒，並支援手持物品相容高亮。</li>
 *     <li>每張卡片完整標註等級上限、適用部位、詳細效果、原版／特殊互斥、取得與移除方式。</li>
 * </ul>
 */
public final class SpecialEnchantCodexMenu extends BaseMenu {

    private static final int[] GRID_SLOTS = {
            10, 11, 12, 13, 14, 15, 16,
            19, 20, 21, 22, 23, 24, 25,
            28, 29, 30, 31, 32, 33, 34,
            37, 38, 39, 40, 41, 42, 43
    };
    private static final int PAGE_SIZE = GRID_SLOTS.length;

    private static final int TAB_ALL_SLOT = 2;
    private static final int TAB_COMBAT_SLOT = 3;
    private static final int TAB_MOBILITY_SLOT = 4;
    private static final int TAB_UTILITY_SLOT = 5;
    private static final int TAB_CURSE_SLOT = 6;
    private static final int HAND_FILTER_SLOT = 8;

    private static final int PREV_SLOT = 45;
    private static final int GUIDE_SLOT = 48;
    private static final int INFO_SLOT = 49;
    private static final int CLOSE_SLOT = 50;
    private static final int NEXT_SLOT = 53;

    private SpecialEnchantment.CodexCategory category;
    private int page;
    private boolean onlyCompatible;

    public SpecialEnchantCodexMenu(SFUtilityBridge plugin, Player viewer) {
        this(plugin, viewer, SpecialEnchantment.CodexCategory.ALL, 0, false);
    }

    public SpecialEnchantCodexMenu(
            SFUtilityBridge plugin,
            Player viewer,
            SpecialEnchantment.CodexCategory category,
            int page,
            boolean onlyCompatible
    ) {
        super(plugin, viewer, "gui.special-enchant-codex", "&d&l✦ 特殊附魔圖鑑（共 " + SpecialEnchantment.values().length + " 種）", 54);
        this.category = category != null ? category : SpecialEnchantment.CodexCategory.ALL;
        this.page = Math.max(0, page);
        this.onlyCompatible = onlyCompatible;
    }

    @Override
    public void open() {
        var bedrock = plugin.getBedrockFormManager();
        if (bedrock != null && bedrock.isAvailableFor(viewer) && bedrock.openSpecialEnchantCodexForm(viewer)) {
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

        ItemStack mainHand = viewer.getInventory().getItemInMainHand();
        boolean holdingItem = mainHand != null && !mainHand.getType().isAir();
        if (!holdingItem) {
            onlyCompatible = false;
        }

        // 頂列分類篩選按鈕
        inventory.setItem(TAB_ALL_SLOT, makeTab(Material.BOOK, SpecialEnchantment.CodexCategory.ALL));
        inventory.setItem(TAB_COMBAT_SLOT, makeTab(Material.DIAMOND_SWORD, SpecialEnchantment.CodexCategory.COMBAT));
        inventory.setItem(TAB_MOBILITY_SLOT, makeTab(Material.FEATHER, SpecialEnchantment.CodexCategory.MOBILITY));
        inventory.setItem(TAB_UTILITY_SLOT, makeTab(Material.NETHERITE_PICKAXE, SpecialEnchantment.CodexCategory.UTILITY));
        inventory.setItem(TAB_CURSE_SLOT, makeTab(Material.WITHER_ROSE, SpecialEnchantment.CodexCategory.CURSE));

        if (holdingItem) {
            long matchCount = Arrays.stream(SpecialEnchantment.values())
                    .filter(e -> e.canApplyTo(mainHand))
                    .count();
            inventory.setItem(HAND_FILTER_SLOT, makeItem(
                    onlyCompatible ? Material.LIME_DYE : Material.SPYGLASS,
                    (onlyCompatible ? "&a&l✔ 僅顯示手持可用：" : "&e&l手持相容篩選：") + mainHand.getType().name(),
                    List.of(
                            "&7符合目前手持物品的附魔：&f" + matchCount + " 種",
                            onlyCompatible ? "&e▸ 點擊取消篩選，顯示全部" : "&e▸ 點擊切換為僅顯示可套用的附魔"
                    ),
                    onlyCompatible
            ));
        } else {
            inventory.setItem(HAND_FILTER_SLOT, makeItem(
                    Material.GRAY_DYE,
                    "&7手持相容高亮（目前空手）",
                    List.of("&8拿著裝備或工具再開啟圖鑑，即可自動高亮可套用項目"),
                    false
            ));
        }

        List<SpecialEnchantment> list = filterEnchants(category, holdingItem && onlyCompatible ? mainHand : null);
        int totalPages = Math.max(1, (list.size() + PAGE_SIZE - 1) / PAGE_SIZE);
        this.page = Math.clamp(this.page, 0, totalPages - 1);

        int start = page * PAGE_SIZE;
        int end = Math.min(list.size(), start + PAGE_SIZE);
        if (list.isEmpty()) {
            inventory.setItem(22, makeItem(
                    Material.PAPER,
                    "&7沒有符合條件的特殊附魔",
                    List.of("&8可切換上方分類或關閉手持相容篩選"),
                    false
            ));
        } else {
            for (int i = start; i < end; i++) {
                SpecialEnchantment ench = list.get(i);
                boolean compatible = holdingItem && ench.canApplyTo(mainHand);
                inventory.setItem(GRID_SLOTS[i - start], buildEnchantCard(ench, compatible, holdingItem));
            }
        }

        // 底列導覽
        if (page > 0) {
            inventory.setItem(PREV_SLOT, makeItem(Material.ARROW, "&e◀ 上一頁", List.of("&7前往第 " + page + " 頁"), false));
        }
        inventory.setItem(GUIDE_SLOT, makeItem(Material.COMPASS, "&b◀ 世界便利功能指南", List.of("&7返回便利功能總覽"), false));
        inventory.setItem(INFO_SLOT, makeItem(
                Material.LECTERN,
                "&6&l取得與使用方式 &8（第 " + (page + 1) + "/" + totalPages + " 頁）",
                List.of(
                        "&f▪ 初階／高階附魔卷軸 &7：黏液指南「裝備與強化」魔法工作台合成",
                        "&f▪ 玩法掉落與共鳴 &7：附魔台(力量≥30)、地牢寶箱、★2+菁英與釣魚秘寶",
                        "&f▪ 套用與升等 &7：鐵砧敲上裝備，兩本同級可合成 +1 級",
                        "&f▪ 剝離與解咒 &7：一般附魔可用砂輪；紅字詛咒僅能用&b「SFU 祛魔機」",
                        "&8▸ 提示：共 " + list.size() + " 條符合目前篩選條件"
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
        int slot = event.getRawSlot();
        switch (slot) {
            case TAB_ALL_SLOT -> switchCategory(SpecialEnchantment.CodexCategory.ALL);
            case TAB_COMBAT_SLOT -> switchCategory(SpecialEnchantment.CodexCategory.COMBAT);
            case TAB_MOBILITY_SLOT -> switchCategory(SpecialEnchantment.CodexCategory.MOBILITY);
            case TAB_UTILITY_SLOT -> switchCategory(SpecialEnchantment.CodexCategory.UTILITY);
            case TAB_CURSE_SLOT -> switchCategory(SpecialEnchantment.CodexCategory.CURSE);
            case HAND_FILTER_SLOT -> {
                ItemStack mainHand = viewer.getInventory().getItemInMainHand();
                if (mainHand != null && !mainHand.getType().isAir()) {
                    playClickSound(viewer);
                    onlyCompatible = !onlyCompatible;
                    page = 0;
                    refresh();
                }
            }
            case PREV_SLOT -> {
                if (page > 0) {
                    playClickSound(viewer);
                    page--;
                    refresh();
                }
            }
            case NEXT_SLOT -> {
                playClickSound(viewer);
                page++;
                refresh();
            }
            case GUIDE_SLOT -> {
                playClickSound(viewer);
                new ConvenienceGuideMenu(plugin, viewer).open();
            }
            case CLOSE_SLOT -> {
                playClickSound(viewer);
                viewer.closeInventory();
            }
            default -> {
            }
        }
    }

    private void switchCategory(SpecialEnchantment.CodexCategory target) {
        playClickSound(viewer);
        this.category = target;
        this.page = 0;
        refresh();
    }

    private ItemStack makeTab(Material mat, SpecialEnchantment.CodexCategory target) {
        boolean active = this.category == target;
        long count = (target == SpecialEnchantment.CodexCategory.ALL)
                ? SpecialEnchantment.values().length
                : Arrays.stream(SpecialEnchantment.values()).filter(e -> e.getCodexCategory() == target).count();
        String color = (target == SpecialEnchantment.CodexCategory.CURSE) ? "&c" : (active ? "&a" : "&f");
        return makeItem(
                mat,
                color + (active ? "&l▸ " : "") + target.getLabel() + " &8(" + count + ")",
                List.of(active ? "&a目前檢視此分類" : "&e▸ 點擊切換分類"),
                active
        );
    }

    private static ItemStack buildEnchantCard(SpecialEnchantment ench, boolean compatible, boolean holdingItem) {
        Material icon = ench.isCurse()
                ? Material.WITHER_ROSE
                : (compatible ? Material.ENCHANTED_BOOK : Material.BOOK);
        String nameColor = ench.isCurse() ? "&c&l" : (compatible ? "&a&l" : "&d&l");
        String maxRoman = SpecialEnchantment.toRoman(ench.getMaxLevel());

        List<String> lore = new ArrayList<>();
        lore.add("&7分類：&f" + ench.getCodexCategory().getLabel() + " &8| &7最高等級：&e" + maxRoman);
        lore.add("&7適用部位：&f" + ench.getTargetGroup().getLabel());
        lore.add("&8&m────────────────────");
        lore.add("&f" + ench.getDescription());

        List<String> vanillaConflicts = ench.getVanillaConflictLabels();
        List<String> specialConflicts = ench.getSpecialConflictNames();
        if (!vanillaConflicts.isEmpty() || !specialConflicts.isEmpty()) {
            List<String> all = new ArrayList<>(vanillaConflicts);
            all.addAll(specialConflicts);
            lore.add("&c互斥附魔：&7" + String.join("、", all));
        } else {
            lore.add("&a互斥附魔：&7無");
        }

        lore.add("&8&m────────────────────");
        if (ench.isCurse()) {
            lore.add("&7取得：&f初階／高階卷軸（小機率）或低穩定附魔台");
            lore.add("&c移除：砂輪無法移除！請用「SFU 祛魔機」花 15 級安全提取");
        } else {
            lore.add("&7取得：&f初階／高階附魔卷軸、附魔台（力量 ≥ 30）");
            lore.add("&7移除：&f砂輪洗除，或「SFU 祛魔機」花 6 級無損抽出");
        }

        if (holdingItem) {
            lore.add(compatible ? "&a✔ 可套用於目前手持物品" : "&8✖ 與目前手持物品部位不符");
        }

        return makeItem(icon, nameColor + ench.getDisplayName() + (ench.getMaxLevel() > 1 ? " I～" + maxRoman : ""), lore, compatible || !ench.isCurse());
    }

    public static List<SpecialEnchantment> filterEnchants(SpecialEnchantment.CodexCategory category, ItemStack mustMatch) {
        return Arrays.stream(SpecialEnchantment.values())
                .filter(e -> category == SpecialEnchantment.CodexCategory.ALL || e.getCodexCategory() == category)
                .filter(e -> mustMatch == null || e.canApplyTo(mustMatch))
                .toList();
    }

    private void refresh() {
        setupItems();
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
