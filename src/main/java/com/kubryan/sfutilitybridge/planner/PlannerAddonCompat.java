package com.kubryan.sfutilitybridge.planner;

import io.github.thebusybiscuit.slimefun4.api.items.SlimefunItem;
import org.bukkit.Material;
import org.jetbrains.annotations.Nullable;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

/**
 * 材料規劃器 51 插件深度適配純邏輯輔助（零 Bukkit Registry 靜態依賴，支援離線 JUnit 5 測試）：
 * <ul>
 *     <li>過濾各擴充之非合成 {@code RecipeType}（ExoticGarden／Gastronomicon／SlimeTinker／SoulJars／SpiritsUnchained／SlimyTreeTaps／InfinityExpansion 採礦類）</li>
 *     <li>過濾擴充教學佔位物（說明紙張／玻璃板／屏障，不誤濾真正的原版紙張／書本原料）</li>
 *     <li>反射解析 {@code InfinityExpansion} 奇點（Singularity）真實需求數量（256～3000+，不再誤報成 1 個）</li>
 *     <li>等價材料單次扣庫存演算法（原版銅錠自動折抵黏液銅錠，絕不重複計算同一份庫存）</li>
 * </ul>
 */
public final class PlannerAddonCompat {

    private static final Set<String> EXACT_NON_CRAFTABLE_KEYS = Set.of(
            "null",
            "mob_drop",
            "geo_miner",
            "gold_pan",
            "multiblock",
            "barter_drop",
            "ore_washer",
            "ancient_altar_drop",
            "loot",
            "world_gen",
            "exotic_garden",
            "harvest",
            "tree",
            "bush",
            "plant",
            "trap",
            "fishing",
            "soul_jar",
            "spirit",
            "capture",
            "tree_tap",
            "rubber_tap",
            "sap",
            "tinker",
            "part_builder",
            "smeltery",
            "casting",
            "quarry",
            "void_harvester",
            "mob_simulation",
            "resource_synthesizer",
            "lucky_block",
            "planet",
            "atmospheric_harvester"
    );

    private static final Set<String> NON_CRAFTABLE_TOKENS = Set.of(
            "drop",
            "loot",
            "harvest",
            "info",
            "guide",
            "wiki",
            "dummy",
            "obtain",
            "mob_sim",
            "tree_tap",
            "smeltery",
            "casting"
    );

    private static final Set<String> INSTRUCTION_NAME_HINTS = Set.of(
            "info", "guide", "how to", "click", "obtain", "drop", "place", "build", "use ",
            "說明", "教學", "取得", "獲取", "提示", "注意", "資訊", "信息", "來源", "放置", "右鍵"
    );

    private PlannerAddonCompat() {
    }

    /**
     * 判斷 Slimefun {@code RecipeType} 鍵是否屬於非靜態合成來源（掉落／採集／鍛造熔爐／說明等）。
     */
    public static boolean isNonCraftableRecipeTypeKey(@Nullable String namespace, @Nullable String key) {
        if (key == null || key.isBlank()) {
            return true;
        }
        String k = key.trim().toLowerCase(Locale.ROOT);
        if (EXACT_NON_CRAFTABLE_KEYS.contains(k)) {
            return true;
        }
        // InfinityExpansion 的奇點壓縮機與無盡工作台屬於可計算合成，顯式放行
        if (k.contains("singularity") || k.contains("infinity_workbench") || k.contains("infinity_forge")) {
            return false;
        }
        // SlimeTinker 的非靜態冶煉／部件台一律視為無法靜態拆解
        if (namespace != null && namespace.trim().equalsIgnoreCase("slimetinker")) {
            if (k.contains("smeltery") || k.contains("cast") || k.contains("part") || k.contains("tinker") || k.contains("repair")) {
                return true;
            }
        }
        for (String token : NON_CRAFTABLE_TOKENS) {
            if (k.contains(token)) {
                return true;
            }
        }
        return false;
    }

    /**
     * 判斷配方格中的非 Slimefun 物品是否為擴充作者塞入的「教學佔位說明物」（例如改名紙張／說明玻璃板／屏障）。
     * 絕不誤濾無自訂名稱的真實原版紙張、書本或玻璃原料。
     */
    public static boolean isDummyInstructionItem(
            @Nullable Material material,
            @Nullable String customDisplayName,
            boolean isSlimefunItem
    ) {
        if (material == null || isSlimefunItem) {
            return false;
        }
        if (material == Material.BARRIER || material == Material.STRUCTURE_VOID || material == Material.COMMAND_BLOCK) {
            return true;
        }
        if (customDisplayName == null || customDisplayName.isBlank()) {
            return false;
        }
        String name = material.name();
        boolean candidateHolder = material == Material.PAPER
                || material == Material.BOOK
                || material == Material.KNOWLEDGE_BOOK
                || material == Material.WRITABLE_BOOK
                || material == Material.WRITTEN_BOOK
                || material == Material.NAME_TAG
                || name.endsWith("_STAINED_GLASS_PANE");
        if (!candidateHolder) {
            return false;
        }
        String lower = customDisplayName.trim().toLowerCase(Locale.ROOT);
        for (String hint : INSTRUCTION_NAME_HINTS) {
            if (lower.contains(hint)) {
                return true;
            }
        }
        return false;
    }

    /**
     * 安全反射讀取 {@code InfinityExpansion} 奇點（Singularity）之真實原料消耗數量（例如 256／1000／3000）。
     * 若非奇點或讀取失敗則回傳 {@code -1}。
     */
    public static int resolveSingularityRequiredAmount(@Nullable SlimefunItem item) {
        if (item == null) {
            return -1;
        }
        String clsName = item.getClass().getName().toLowerCase(Locale.ROOT);
        String id = item.getId() != null ? item.getId().toUpperCase(Locale.ROOT) : "";
        if (!clsName.contains("singularity") && !id.endsWith("_SINGULARITY")) {
            return -1;
        }
        // 1. 優先嘗試公開 getter（getAmount / getTotalAmount / getRequiredAmount）
        for (String methodName : List.of("getAmount", "getRequiredAmount", "getTotalAmount")) {
            try {
                Method m = item.getClass().getMethod(methodName);
                Object val = m.invoke(item);
                if (val instanceof Number n && n.intValue() > 1) {
                    return n.intValue();
                }
            } catch (Throwable ignored) {
            }
        }
        // 2. 掃描類別繼承鏈中的 amount / total 欄位（InfinityExpansion Singularity.amount）
        Class<?> cls = item.getClass();
        while (cls != null && cls != Object.class) {
            for (String fieldName : List.of("amount", "total", "requiredAmount")) {
                try {
                    Field f = cls.getDeclaredField(fieldName);
                    f.setAccessible(true);
                    Object val = f.get(item);
                    if (val instanceof Number n && n.intValue() > 1) {
                        return n.intValue();
                    }
                } catch (Throwable ignored) {
                }
            }
            cls = cls.getSuperclass();
        }
        return -1;
    }

    /**
     * 若奇點成功解析出真實消耗量且配方僅含單一原料（例如 1 個鐵錠佔位），以真實消耗量覆寫之。
     */
    public static void applySingularityOverride(Map<MaterialKey, Long> merged, int reflectedAmount) {
        if (merged == null || reflectedAmount <= 1 || merged.size() != 1) {
            return;
        }
        Map.Entry<MaterialKey, Long> only = merged.entrySet().iterator().next();
        if (only.getValue() != null && only.getValue() < reflectedAmount) {
            merged.put(only.getKey(), (long) reflectedAmount);
        }
    }

    /**
     * 支援原版↔黏液等價群組的單次庫存扣除演算法：
     * 先從精確鍵扣除，不足時再依序從同群組等價鍵扣除並同步減去剩餘庫存，保證同一份物品絕不被重複計算兩次。
     *
     * @return 實際成功扣除（已有）之數量
     */
    public static long deductAvailableWithEquivalence(
            MaterialKey requiredKey,
            long maxNeed,
            Map<MaterialKey, Long> remainingInventory,
            @Nullable Function<MaterialKey, List<MaterialKey>> equivalentsResolver
    ) {
        if (requiredKey == null || maxNeed <= 0L || remainingInventory == null || remainingInventory.isEmpty()) {
            return 0L;
        }
        long deducted = 0L;
        long exactAvail = remainingInventory.getOrDefault(requiredKey, 0L);
        if (exactAvail > 0L) {
            long take = Math.min(maxNeed, exactAvail);
            remainingInventory.put(requiredKey, exactAvail - take);
            deducted += take;
        }
        if (deducted >= maxNeed || equivalentsResolver == null) {
            return deducted;
        }
        List<MaterialKey> equivalents = equivalentsResolver.apply(requiredKey);
        if (equivalents == null || equivalents.isEmpty()) {
            return deducted;
        }
        for (MaterialKey alt : equivalents) {
            if (deducted >= maxNeed) break;
            if (alt == null || alt.equals(requiredKey)) continue;
            long altAvail = remainingInventory.getOrDefault(alt, 0L);
            if (altAvail > 0L) {
                long take = Math.min(maxNeed - deducted, altAvail);
                remainingInventory.put(alt, altAvail - take);
                deducted += take;
            }
        }
        return deducted;
    }

    /**
     * 查詢指定鍵與其所有等價鍵目前合計剩餘庫存（唯讀，供結果清單顯示「已有總數」使用）。
     */
    public static long peekAvailableWithEquivalence(
            MaterialKey requiredKey,
            Map<MaterialKey, Long> remainingInventory,
            @Nullable Function<MaterialKey, List<MaterialKey>> equivalentsResolver
    ) {
        if (requiredKey == null || remainingInventory == null || remainingInventory.isEmpty()) {
            return 0L;
        }
        long total = remainingInventory.getOrDefault(requiredKey, 0L);
        if (equivalentsResolver != null) {
            List<MaterialKey> equivalents = equivalentsResolver.apply(requiredKey);
            if (equivalents != null) {
                for (MaterialKey alt : equivalents) {
                    if (alt != null && !alt.equals(requiredKey)) {
                        total += remainingInventory.getOrDefault(alt, 0L);
                    }
                }
            }
        }
        return total;
    }
}
