package com.kubryan.sfutilitybridge.anvil;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class AnvilPenaltyMathTest {

    @Test
    void estimatesWorkCountAndNextRepairCostAccurately() {
        assertEquals(0, AnvilPenaltyManager.estimateWorkCount(0));
        assertEquals(1, AnvilPenaltyManager.estimateWorkCount(1));
        assertEquals(2, AnvilPenaltyManager.estimateWorkCount(3));
        assertEquals(3, AnvilPenaltyManager.estimateWorkCount(7));
        assertEquals(4, AnvilPenaltyManager.estimateWorkCount(15));
        assertEquals(5, AnvilPenaltyManager.estimateWorkCount(31));
        assertEquals(6, AnvilPenaltyManager.estimateWorkCount(63));

        assertEquals(1, AnvilPenaltyManager.nextRepairCost(0));
        assertEquals(3, AnvilPenaltyManager.nextRepairCost(1));
        assertEquals(7, AnvilPenaltyManager.nextRepairCost(3));
        assertEquals(63, AnvilPenaltyManager.nextRepairCost(31));
    }

    @Test
    void blocksTooExpensiveCapRelaxationWhenCombiningOverMaxEnchantments() {
        // 一般原版附魔裝備：正常解除 40 級上限
        assertTrue(AnvilPenaltyManager.shouldRelaxAnvilCap(true, true, false, false));
        // 含超原版上限附魔（如幸運方塊時運 X）且非純改名：維持原版 40 級上限，須用黏液自動鐵砧
        assertFalse(AnvilPenaltyManager.shouldRelaxAnvilCap(true, true, false, true));
        // 含超原版上限附魔但僅純改名（右格為空）：仍放行
        assertTrue(AnvilPenaltyManager.shouldRelaxAnvilCap(true, true, true, true));
        // 關閉阻擋開關時：全數放寬
        assertTrue(AnvilPenaltyManager.shouldRelaxAnvilCap(true, false, false, true));
        // 關閉解除上限總開關時：全數維持原版
        assertFalse(AnvilPenaltyManager.shouldRelaxAnvilCap(false, true, false, false));
    }
}
