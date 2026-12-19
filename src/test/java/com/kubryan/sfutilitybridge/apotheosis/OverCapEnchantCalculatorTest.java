package com.kubryan.sfutilitybridge.apotheosis;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class OverCapEnchantCalculatorTest {

    @Test
    void excludesSingleLevelVanillaEnchantsAndRespectsHardCap() {
        // 經驗修補／絲綢之觸等原版上限 1 的附魔一律不突破
        assertEquals(1, OverCapEnchantCalculator.effectiveMaxLevel(1, 2, 8));
        assertEquals(1, OverCapEnchantCalculator.effectiveMaxLevel(1, 5, 10));

        // 保護 IV (+2 → VI)、鋒利 V (+2 → VII)
        assertEquals(6, OverCapEnchantCalculator.effectiveMaxLevel(4, 2, 8));
        assertEquals(7, OverCapEnchantCalculator.effectiveMaxLevel(5, 2, 8));

        // 硬上限 8 生效（即使 extraLevels 調到 6）
        assertEquals(8, OverCapEnchantCalculator.effectiveMaxLevel(5, 6, 8));
        assertEquals(8, OverCapEnchantCalculator.effectiveMaxLevel(4, 6, 8));

        // extraLevels = 0 時維持原版上限
        assertEquals(4, OverCapEnchantCalculator.effectiveMaxLevel(4, 0, 8));
    }

    @Test
    void enchantingTableOnlyBreaksCapByOneLevelWhenThresholdsMet() {
        assertEquals(5, OverCapEnchantCalculator.tableBreakCapMaxLevel(4, 6));
        assertEquals(6, OverCapEnchantCalculator.tableBreakCapMaxLevel(5, 7));
        assertEquals(1, OverCapEnchantCalculator.tableBreakCapMaxLevel(1, 1));
        assertEquals(4, OverCapEnchantCalculator.tableBreakCapMaxLevel(4, 4));

        assertEquals(0.0, OverCapEnchantCalculator.computeTableOverCapChance(39, 35, 100.0, 40, 35, 0.10, 0.35));
        assertEquals(0.0, OverCapEnchantCalculator.computeTableOverCapChance(50, 34, 100.0, 40, 35, 0.10, 0.35));
        assertEquals(0.10, OverCapEnchantCalculator.computeTableOverCapChance(40, 35, 0.0, 40, 35, 0.10, 0.35), 1e-6);
        assertEquals(0.225, OverCapEnchantCalculator.computeTableOverCapChance(45, 40, 50.0, 40, 35, 0.10, 0.35), 1e-6);
        assertEquals(0.35, OverCapEnchantCalculator.computeTableOverCapChance(50, 50, 100.0, 40, 35, 0.10, 0.35), 1e-6);
    }

    @Test
    void anvilMergingAndSurchargeWorkCleanly() {
        // 保護 IV + IV → V (有效上限 6)，額外花費 +10
        assertEquals(5, OverCapEnchantCalculator.mergedLevel(4, 4, 4, 6));
        assertEquals(10, OverCapEnchantCalculator.computeOverLevelSurcharge(5, 4, 10));

        // 保護 V + V → VI (達上限)，額外花費 +20
        assertEquals(6, OverCapEnchantCalculator.mergedLevel(5, 5, 4, 6));
        assertEquals(20, OverCapEnchantCalculator.computeOverLevelSurcharge(6, 4, 10));

        // 保護 VI + VI → 維持 VI（不超過上限）
        assertEquals(6, OverCapEnchantCalculator.mergedLevel(6, 6, 4, 6));

        // 經驗修補 I + I → 維持 I，無額外花費
        assertEquals(1, OverCapEnchantCalculator.mergedLevel(1, 1, 1, 1));
        assertEquals(0, OverCapEnchantCalculator.computeOverLevelSurcharge(1, 1, 10));

        // 既有低階 + 超上限書 → 保留超上限
        assertEquals(6, OverCapEnchantCalculator.mergedLevel(2, 6, 4, 6));
        assertEquals(6, OverCapEnchantCalculator.mergedLevel(6, 2, 4, 6));
    }
}
