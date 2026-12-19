package com.kubryan.sfutilitybridge.leafdecay;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class FastLeafDecayTest {

    @Test
    void recognizesDecayableAndSaplingTaggedSlimefunLeaves() {
        assertTrue(FastLeafDecayManager.isDecayableSlimefunLeafId("APPLE_SAPLING", false));
        assertTrue(FastLeafDecayManager.isDecayableSlimefunLeafId("magical_leaves", false));
        assertTrue(FastLeafDecayManager.isDecayableSlimefunLeafId("OAK_LEAF", false));
        assertTrue(FastLeafDecayManager.isDecayableSlimefunLeafId("GRAPE_BUSH", false));
        assertTrue(FastLeafDecayManager.isDecayableSlimefunLeafId("LEMON_TREE", false));
        assertTrue(FastLeafDecayManager.isDecayableSlimefunLeafId("CUSTOM_FRUIT", true));
        assertFalse(FastLeafDecayManager.isDecayableSlimefunLeafId("CARGO_MOTOR", false));
        assertFalse(FastLeafDecayManager.isDecayableSlimefunLeafId("", false));

        assertTrue(FastLeafDecayManager.isSaplingTaggedSlimefunLeafId("CHERRY_SAPLING", false));
        assertTrue(FastLeafDecayManager.isSaplingTaggedSlimefunLeafId("CUSTOM_FRUIT", true));
        assertFalse(FastLeafDecayManager.isSaplingTaggedSlimefunLeafId("DECOR_LEAVES", false));
        assertFalse(FastLeafDecayManager.isSaplingTaggedSlimefunLeafId("GRAPE_BUSH", false));
    }

    @Test
    void retriesDistancePropagationUntilMaxRetries() {
        assertTrue(FastLeafDecayManager.shouldRetryDistance(3, 0, 5));
        assertTrue(FastLeafDecayManager.shouldRetryDistance(6, 4, 5));
        assertFalse(FastLeafDecayManager.shouldRetryDistance(6, 5, 5));
        assertFalse(FastLeafDecayManager.shouldRetryDistance(7, 0, 5));
    }

    @Test
    void fullNeighborOffsetsContainsAll26NonZeroDirections() {
        int[][] offsets = FastLeafDecayManager.getFullNeighborOffsets();
        assertEquals(26, offsets.length);
        for (int[] o : offsets) {
            assertFalse(o[0] == 0 && o[1] == 0 && o[2] == 0);
            assertTrue(Math.abs(o[0]) <= 1 && Math.abs(o[1]) <= 1 && Math.abs(o[2]) <= 1);
        }
    }

    @Test
    void capsSlimefunSaplingDropsPerTree() {
        assertTrue(FastLeafDecayManager.canDropAnotherSapling(0, 4));
        assertTrue(FastLeafDecayManager.canDropAnotherSapling(3, 4));
        assertFalse(FastLeafDecayManager.canDropAnotherSapling(4, 4));
        assertFalse(FastLeafDecayManager.canDropAnotherSapling(0, 0));
    }
}
