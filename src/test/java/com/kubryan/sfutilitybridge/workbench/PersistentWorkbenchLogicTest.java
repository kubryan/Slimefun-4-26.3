package com.kubryan.sfutilitybridge.workbench;

import com.kubryan.sfutilitybridge.workbench.PersistentWorkbenchManager.BlockKey;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class PersistentWorkbenchLogicTest {

    @Test
    void blockKeyEncodeDecodeRoundTripAndMalformedRejection() {
        BlockKey key = new BlockKey("world_nether", -128, 64, 512);
        String encoded = key.encode();
        assertEquals("world_nether,-128,64,512", encoded);

        BlockKey decoded = BlockKey.decode(encoded);
        assertEquals(key, decoded);
        assertEquals(-8, decoded.chunkX());
        assertEquals(32, decoded.chunkZ());

        // 世界名稱含逗號也能正確反向解析
        BlockKey tricky = new BlockKey("my,world,1", 0, -64, 999);
        assertEquals(tricky, BlockKey.decode(tricky.encode()));

        assertNull(BlockKey.decode(null));
        assertNull(BlockKey.decode(""));
        assertNull(BlockKey.decode("world,1,2"));
        assertNull(BlockKey.decode("world,a,2,3"));
        assertNull(BlockKey.decode(",1,2,3"));
    }

    @Test
    void matrixHelpersHandleNullAndEmptyGracefully() {
        assertTrue(PersistentWorkbenchManager.isEmptyStack(null));
        assertFalse(PersistentWorkbenchManager.hasAnyItem(null));
        assertFalse(PersistentWorkbenchManager.hasAnyItem(new org.bukkit.inventory.ItemStack[9]));
        assertEquals(0, PersistentWorkbenchManager.countOccupiedSlots(null));
        assertEquals(0, PersistentWorkbenchManager.countTotalItems(null));

        org.bukkit.inventory.ItemStack[] normalized = PersistentWorkbenchManager.normalizeMatrix(null);
        assertEquals(PersistentWorkbenchManager.MATRIX_SIZE, normalized.length);
        assertFalse(PersistentWorkbenchManager.hasAnyItem(normalized));
    }

    @Test
    void slotGridOffsetsMapNineDistinctCenteredPositions() {
        for (int slot = 0; slot < PersistentWorkbenchManager.MATRIX_SIZE; slot++) {
            double[] offset = PersistentWorkbenchManager.slotGridOffset(slot);
            assertEquals(2, offset.length);
            assertTrue(offset[0] > 0.2 && offset[0] < 0.8, "x offset out of bounds for slot " + slot);
            assertTrue(offset[1] > 0.2 && offset[1] < 0.8, "z offset out of bounds for slot " + slot);
        }
        double[] center = PersistentWorkbenchManager.slotGridOffset(4);
        assertEquals(0.50, center[0], 1e-6);
        assertEquals(0.50, center[1], 1e-6);
    }

    @Test
    void emptyMatrixEncodingUsesNineSemicolonSlots() {
        String encoded = PersistentWorkbenchRepository.encodeMatrix(new org.bukkit.inventory.ItemStack[9]);
        assertEquals(";;;;;;;;", encoded);
        org.bukkit.inventory.ItemStack[] decoded = PersistentWorkbenchRepository.decodeMatrix(encoded);
        assertEquals(9, decoded.length);
        assertFalse(PersistentWorkbenchManager.hasAnyItem(decoded));
    }
}
