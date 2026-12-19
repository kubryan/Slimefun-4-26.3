package com.kubryan.sfutilitybridge.enchant;

import java.util.List;

/**
 * 祛魔機經驗等級消耗純邏輯計算器（零 Paper Registry 依賴，便於 JUnit 5 測試）：
 * <ul>
 *     <li>一般原版附魔：3 級（突破上限時每超 1 級額外 +3 級）</li>
 *     <li>特殊附魔（{@code SpecialEnchantment}）：6 級</li>
 *     <li>負面詛咒（原版或特殊詛咒）：15 級</li>
 *     <li>每剝離 1 條附魔額外消耗 1 本普通書</li>
 * </ul>
 */
public final class DisenchanterCalculator {

    public static final int VANILLA_BASE_COST = 3;
    public static final int VANILLA_OVER_CAP_EXTRA_PER_LEVEL = 3;
    public static final int SPECIAL_BASE_COST = 6;
    public static final int CURSE_COST = 15;

    private DisenchanterCalculator() {
    }

    public static int vanillaExtractCost(int level, int vanillaMaxLevel, boolean isCurse) {
        if (isCurse) {
            return CURSE_COST;
        }
        int overLevels = Math.max(0, level - Math.max(1, vanillaMaxLevel));
        return VANILLA_BASE_COST + overLevels * VANILLA_OVER_CAP_EXTRA_PER_LEVEL;
    }

    public static int specialExtractCost(boolean isCurse) {
        return isCurse ? CURSE_COST : SPECIAL_BASE_COST;
    }

    public static int totalBatchCost(List<Integer> costs) {
        if (costs == null || costs.isEmpty()) {
            return 0;
        }
        int sum = 0;
        for (Integer c : costs) {
            if (c != null && c > 0) {
                sum += c;
            }
        }
        return sum;
    }
}
