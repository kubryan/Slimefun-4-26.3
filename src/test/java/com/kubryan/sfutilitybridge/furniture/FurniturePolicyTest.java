package com.kubryan.sfutilitybridge.furniture;

import com.kubryan.sfutilitybridge.furniture.FurnitureDefinition.GridOffset;
import com.kubryan.sfutilitybridge.furniture.FurnitureDefinition.LocalVec3;
import com.kubryan.sfutilitybridge.furniture.FurnitureInstance.BlockKey;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class FurniturePolicyTest {

    @Test
    void normalizeAndRotateYaw() {
        assertEquals(0f, FurniturePolicy.normalizeYaw(360f), 1e-4f);
        assertEquals(345f, FurniturePolicy.normalizeYaw(-15f), 1e-4f);
        assertEquals(0f, FurniturePolicy.normalizeYaw(Float.NaN), 1e-4f);

        assertEquals(15f, FurniturePolicy.rotateBy(0f, 15f, 15f), 1e-4f);
        assertEquals(345f, FurniturePolicy.rotateBy(0f, -15f, 15f), 1e-4f);
        assertEquals(90f, FurniturePolicy.rotateBy(0f, 90f, 15f), 1e-4f);
        assertEquals(180f, FurniturePolicy.snapPlacementYawFacingPlayer(0f), 1e-4f);
        assertEquals(270f, FurniturePolicy.snapPlacementYawFacingPlayer(90f), 1e-4f);
    }

    @Test
    void clampOffsetRespectsSafeBounds() {
        assertEquals(0.375f, FurniturePolicy.clampOffset(1.5f, 0.375f), 1e-4f);
        assertEquals(-0.375f, FurniturePolicy.clampOffset(-2.0f, 0.375f), 1e-4f);
        assertEquals(0.125f, FurniturePolicy.clampOffset(0.125f, 0.375f), 1e-4f);
        assertEquals(0f, FurniturePolicy.clampOffset(Float.POSITIVE_INFINITY, 0.375f), 1e-4f);
    }

    @Test
    void rotateFootprintCellsAcrossAllFourCardinals() {
        BlockKey anchor = new BlockKey("world", 10, 64, 20);
        List<GridOffset> twoByOne = List.of(new GridOffset(0, 0, 0), new GridOffset(1, 0, 0));

        // 0°: (0,0,0), (1,0,0)
        assertEquals(
                List.of(new BlockKey("world", 10, 64, 20), new BlockKey("world", 11, 64, 20)),
                FurniturePolicy.computeOccupiedCells(anchor, twoByOne, 0f)
        );
        // 90°: (1,0,0) -> (0,0,1)
        assertEquals(
                List.of(new BlockKey("world", 10, 64, 20), new BlockKey("world", 10, 64, 21)),
                FurniturePolicy.computeOccupiedCells(anchor, twoByOne, 90f)
        );
        // 180°: (1,0,0) -> (-1,0,0)
        assertEquals(
                List.of(new BlockKey("world", 10, 64, 20), new BlockKey("world", 9, 64, 20)),
                FurniturePolicy.computeOccupiedCells(anchor, twoByOne, 180f)
        );
        // 270°: (1,0,0) -> (0,0,-1)
        assertEquals(
                List.of(new BlockKey("world", 10, 64, 20), new BlockKey("world", 10, 64, 19)),
                FurniturePolicy.computeOccupiedCells(anchor, twoByOne, 270f)
        );
    }

    @Test
    void transformLocalPointMatchesMinecraftYaw() {
        // 正面 (0, 0.5, 1) 旋轉 90° 應轉向西 (-1, 0.5, 0)
        LocalVec3 p90 = FurniturePolicy.transformLocalPoint(0f, 0.5f, 1f, 90f, 0.1f, 0f, -0.1f);
        assertEquals(-0.9f, p90.x(), 1e-4f);
        assertEquals(0.5f, p90.y(), 1e-4f);
        assertEquals(-0.1f, p90.z(), 1e-4f);

        // 旋轉 270° 應轉向東 (+1, 0.5, 0)
        LocalVec3 p270 = FurniturePolicy.transformLocalPoint(0f, 0.5f, 1f, 270f, 0f, 0f, 0f);
        assertEquals(1f, p270.x(), 1e-4f);
        assertEquals(0f, p270.z(), 1e-4f);
    }

    @Test
    void flowerPotPlantWhitelistAndTimeFormat() {
        assertTrue(FurniturePolicy.isValidFlowerPotPlant("POPPY"));
        assertTrue(FurniturePolicy.isValidFlowerPotPlant("cherry_sapling"));
        assertTrue(FurniturePolicy.isValidFlowerPotPlant("FERN"));
        assertFalse(FurniturePolicy.isValidFlowerPotPlant("DIAMOND_SWORD"));
        assertFalse(FurniturePolicy.isValidFlowerPotPlant(""));
        assertFalse(FurniturePolicy.isValidFlowerPotPlant(null));

        assertEquals("06:00（清晨日出）", FurniturePolicy.formatMinecraftTime(0L));
        assertEquals("12:00（午後）", FurniturePolicy.formatMinecraftTime(6000L));
        assertEquals("00:00（夜晚）", FurniturePolicy.formatMinecraftTime(18000L));

        assertFalse(FurniturePolicy.exceedsChunkLimit(23, 24));
        assertTrue(FurniturePolicy.exceedsChunkLimit(24, 24));
    }
}
