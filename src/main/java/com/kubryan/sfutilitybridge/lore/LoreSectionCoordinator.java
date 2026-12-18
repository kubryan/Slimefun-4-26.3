package com.kubryan.sfutilitybridge.lore;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/**
 * 統一管理物品 Lore 區段排序與冪等覆寫的協調器，確保各模組絕不互蓋或重複疊加。
 * <p>
 * 固定區段順序：
 * <ol>
 *     <li>{@link Section#SPECIAL_ENCHANT}（特殊附魔與耐久保險提示）</li>
 *     <li>原生／Slimefun／其他插件既有 Lore（原樣保留）</li>
 *     <li>{@link Section#AFFIX}（裝備詞綴與單行寶石槽位摘要，壓縮至 6 行內）</li>
 *     <li>{@link Section#FOOD_TOOLTIP}（Slimefun 食物飽食度／飽和度標示）</li>
 * </ol>
 */
public final class LoreSectionCoordinator {

    public enum Section {
        SPECIAL_ENCHANT,
        AFFIX,
        FOOD_TOOLTIP
    }

    /** 詞綴區段隱形前綴標記（零寬字元，Java／基岩版皆不可見且可精準識別） */
    public static final String AFFIX_MARKER = "\u200B\u200C";
    /** 食物飽食度區段隱形前綴標記 */
    public static final String FOOD_MARKER = "\u200B\u200D";
    /** 特殊附魔區段隱形前綴標記 */
    public static final String SPECIAL_ENCHANT_MARKER = "\u200B\u200E";

    private static final PlainTextComponentSerializer PLAIN = PlainTextComponentSerializer.plainText();
    private static final String FOOD_DETECT_TEXT = "飽食度：";
    private static final String GLYPH_HUNGER_FULL = "\uE001";
    private static final String GLYPH_HUNGER_HALF = "\uE002";

    private static volatile Predicate<Component> specialEnchantDetector = LoreSectionCoordinator::defaultIsSpecialEnchantLine;

    private LoreSectionCoordinator() {
    }

    /**
     * 註冊特殊附魔行的辨識器（讓既有舊裝備不靠隱形前綴也能正確歸類至 SPECIAL_ENCHANT 區段）。
     */
    public static void registerSpecialEnchantDetector(Predicate<Component> detector) {
        if (detector != null) {
            specialEnchantDetector = detector;
        }
    }

    /**
     * 替換指定物品中某個區段的 Lore，並依固定順序重新組裝。
     *
     * @return 若 Lore 內容有實際變更回傳 {@code true}
     */
    public static boolean replaceSection(ItemStack item, Section targetSection, List<Component> newSectionLines) {
        if (item == null || item.getType().isAir()) {
            return false;
        }
        ItemMeta meta = item.getItemMeta();
        if (meta == null) {
            return false;
        }
        List<Component> current = meta.lore();
        List<Component> rebuilt = rebuildLoreList(current, targetSection, newSectionLines);
        if (areEqualPlainAndSize(current, rebuilt)) {
            return false;
        }
        meta.lore(rebuilt.isEmpty() ? null : rebuilt);
        item.setItemMeta(meta);
        return true;
    }

    /**
     * 純集合版本的區段重組邏輯（便於 JUnit 5 單元測試）。
     */
    public static List<Component> rebuildLoreList(
            List<Component> existingLore,
            Section targetSection,
            List<Component> replacementLines
    ) {
        List<Component> specialLines = new ArrayList<>();
        List<Component> baseLines = new ArrayList<>();
        List<Component> affixLines = new ArrayList<>();
        List<Component> foodLines = new ArrayList<>();

        if (existingLore != null) {
            for (Component line : existingLore) {
                if (line == null) {
                    continue;
                }
                Section detected = classify(line);
                if (detected == Section.SPECIAL_ENCHANT) {
                    specialLines.add(line);
                } else if (detected == Section.AFFIX) {
                    affixLines.add(line);
                } else if (detected == Section.FOOD_TOOLTIP) {
                    foodLines.add(line);
                } else {
                    baseLines.add(line);
                }
            }
        }

        List<Component> markedReplacement = markLines(targetSection, replacementLines);
        switch (targetSection) {
            case SPECIAL_ENCHANT -> specialLines = markedReplacement;
            case AFFIX -> affixLines = markedReplacement;
            case FOOD_TOOLTIP -> foodLines = markedReplacement;
        }

        List<Component> merged = new ArrayList<>(
                specialLines.size() + baseLines.size() + affixLines.size() + foodLines.size()
        );
        merged.addAll(specialLines);
        merged.addAll(baseLines);
        merged.addAll(affixLines);
        merged.addAll(foodLines);
        return merged;
    }

    /**
     * 幫指定區段的每一行加上對應隱形前綴（若尚未包含）。
     */
    public static List<Component> markLines(Section section, List<Component> lines) {
        List<Component> out = new ArrayList<>();
        if (lines == null || lines.isEmpty()) {
            return out;
        }
        String marker = switch (section) {
            case SPECIAL_ENCHANT -> SPECIAL_ENCHANT_MARKER;
            case AFFIX -> AFFIX_MARKER;
            case FOOD_TOOLTIP -> FOOD_MARKER;
        };
        for (Component line : lines) {
            if (line == null) {
                continue;
            }
            String plain = PLAIN.serialize(line);
            if (plain.startsWith(marker)) {
                out.add(line);
            } else {
                out.add(Component.text(marker).append(line));
            }
        }
        return out;
    }

    public static Section classify(Component line) {
        if (line == null) {
            return null;
        }
        String plain = PLAIN.serialize(line);
        if (plain.startsWith(AFFIX_MARKER)) {
            return Section.AFFIX;
        }
        if (plain.startsWith(FOOD_MARKER)
                || plain.contains(FOOD_DETECT_TEXT)
                || plain.contains(GLYPH_HUNGER_FULL)
                || plain.contains(GLYPH_HUNGER_HALF)) {
            return Section.FOOD_TOOLTIP;
        }
        if (plain.startsWith(SPECIAL_ENCHANT_MARKER) || specialEnchantDetector.test(line)) {
            return Section.SPECIAL_ENCHANT;
        }
        return null;
    }

    private static boolean defaultIsSpecialEnchantLine(Component line) {
        String plain = PLAIN.serialize(line).trim();
        return plain.startsWith("[保險觸發・待修復]")
                || plain.startsWith("▸ 適用部位：")
                || plain.startsWith("▸ 鐵砧可敲上對應裝備");
    }

    private static boolean areEqualPlainAndSize(List<Component> a, List<Component> b) {
        int sizeA = (a == null) ? 0 : a.size();
        int sizeB = (b == null) ? 0 : b.size();
        if (sizeA != sizeB) {
            return false;
        }
        for (int i = 0; i < sizeA; i++) {
            String pa = PLAIN.serialize(a.get(i));
            String pb = PLAIN.serialize(b.get(i));
            if (!pa.equals(pb)) {
                return false;
            }
        }
        return true;
    }
}
