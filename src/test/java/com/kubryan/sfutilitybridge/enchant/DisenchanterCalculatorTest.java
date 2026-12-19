package com.kubryan.sfutilitybridge.enchant;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class DisenchanterCalculatorTest {

    @Test
    void computesVanillaSpecialAndCurseExtractionCosts() {
        // 一般原版附魔
        assertEquals(3, DisenchanterCalculator.vanillaExtractCost(4, 4, false));
        // 突破原版上限：保護 VI (6 vs 4 = 超 2 級 → 3 + 6 = 9)
        assertEquals(9, DisenchanterCalculator.vanillaExtractCost(6, 4, false));
        // 鋒利 VI (6 vs 5 = 超 1 級 → 3 + 3 = 6)
        assertEquals(6, DisenchanterCalculator.vanillaExtractCost(6, 5, false));
        // 負面詛咒固定 15 級
        assertEquals(15, DisenchanterCalculator.vanillaExtractCost(1, 1, true));

        // 特殊附魔
        assertEquals(6, DisenchanterCalculator.specialExtractCost(false));
        assertEquals(15, DisenchanterCalculator.specialExtractCost(true));

        // 一鍵全抽加總
        assertEquals(30, DisenchanterCalculator.totalBatchCost(List.of(9, 6, 15)));
        assertEquals(0, DisenchanterCalculator.totalBatchCost(List.of()));
    }
}
