package com.kubryan.sfutilitybridge.apotheosis;

/**
 * 原版附魔突破上限的純邏輯計算器（零 Paper Registry 依賴，便於 JUnit 5 直接測試）：
 * <ul>
 *     <li>僅限 {@code vanillaMaxLevel >= 2} 的附魔可突破（排除經驗修補、絲綢之觸、無限、詛咒等單級附魔）。</li>
 *     <li>全域硬上限 {@code hardMaxLevel}（預設 8），且絕不低於原版上限。</li>
 *     <li>附魔台最多僅能突破原版 {@code +1} 級；想升至 {@code +2} 需再於鐵砧合成兩本同階書或裝備。</li>
 * </ul>
 */
public final class OverCapEnchantCalculator {

    private OverCapEnchantCalculator() {
    }

    public static int effectiveMaxLevel(int vanillaMaxLevel, int extraLevels, int hardMaxLevel) {
        if (vanillaMaxLevel < 2 || extraLevels <= 0) {
            return vanillaMaxLevel;
        }
        int target = vanillaMaxLevel + extraLevels;
        return Math.max(vanillaMaxLevel, Math.min(hardMaxLevel, target));
    }

    public static int tableBreakCapMaxLevel(int vanillaMaxLevel, int effectiveMaxLevel) {
        if (vanillaMaxLevel < 2) {
            return vanillaMaxLevel;
        }
        return Math.min(effectiveMaxLevel, vanillaMaxLevel + 1);
    }

    public static double computeTableOverCapChance(
            int power,
            int cost,
            double arcana,
            int minPower,
            int minCost,
            double baseChance,
            double maxChance
    ) {
        if (power < minPower || cost < minCost) {
            return 0.0;
        }
        double clampedBase = Math.clamp(baseChance, 0.0, 1.0);
        double clampedMax = Math.clamp(maxChance, clampedBase, 1.0);
        double factor = Math.clamp(arcana / 100.0, 0.0, 1.0);
        return clampedBase + (clampedMax - clampedBase) * factor;
    }

    public static int mergedLevel(int leftLevel, int rightLevel, int vanillaMaxLevel, int effectiveMaxLevel) {
        if (leftLevel <= 0) {
            return rightLevel;
        }
        if (rightLevel <= 0) {
            return leftLevel;
        }
        int cap = Math.max(Math.max(leftLevel, rightLevel), effectiveMaxLevel);
        if (leftLevel == rightLevel && leftLevel < effectiveMaxLevel) {
            return Math.min(cap, leftLevel + 1);
        }
        return Math.max(leftLevel, rightLevel);
    }

    public static int computeOverLevelSurcharge(int mergedLevel, int vanillaMaxLevel, int costPerOverLevel) {
        if (vanillaMaxLevel < 2 || mergedLevel <= vanillaMaxLevel || costPerOverLevel <= 0) {
            return 0;
        }
        return (mergedLevel - vanillaMaxLevel) * costPerOverLevel;
    }
}
