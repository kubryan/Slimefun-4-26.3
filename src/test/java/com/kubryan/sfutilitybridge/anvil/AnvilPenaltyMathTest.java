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
}
