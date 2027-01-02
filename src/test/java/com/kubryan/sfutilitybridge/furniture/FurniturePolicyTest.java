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

    @Test
    void seatSpawnHeightClearsBarrierTopForAllBuiltinSeats() {
        int anchorY = 64;
        double barrierTopY = anchorY + 1.0;

        // 檢驗內建所有可入座傢俱在預設偏移與最大向下微調時，玩家眼高皆嚴格高於 BARRIER 頂面（不窒息）
        int seatFurnitureCount = 0;
        for (FurnitureDefinition def : FurnitureBuiltinDefinitions.createAllCatalogDefinitions()) {
            if (!def.isSeat()) {
                continue;
            }
            seatFurnitureCount++;
            boolean usesBarrier = def.placementType().usesBarrier();
            for (LocalVec3 seat : def.seatOffsets()) {
                double defaultSpawnY = FurniturePolicy.computeSeatSpawnY(anchorY, seat.y(), usesBarrier);
                double defaultEyeY = FurniturePolicy.estimateSeatedEyeY(defaultSpawnY);
                assertTrue(defaultEyeY > barrierTopY + 0.30,
                        def.id() + " 預設入座眼高應高於 BARRIER 頂面，實際=" + defaultEyeY);

                float nudgedDownOffsetY = seat.y() - FurniturePolicy.DEFAULT_MAX_OFFSET;
                double nudgedSpawnY = FurniturePolicy.computeSeatSpawnY(anchorY, nudgedDownOffsetY, usesBarrier);
                double nudgedEyeY = FurniturePolicy.estimateSeatedEyeY(nudgedSpawnY);
                assertTrue(nudgedEyeY >= barrierTopY + 0.08,
                        def.id() + " 向下微調後眼高仍應高於 BARRIER 頂面，實際=" + nudgedEyeY);
            }
        }
        assertTrue(seatFurnitureCount >= 7, "應至少檢驗 7 款內建座椅傢俱");

        // 極低自訂 BARRIER 座椅會被安全下限托高至不窒息高度；非 BARRIER 座椅則保留原偏移
        double clampedBarrierY = FurniturePolicy.computeSeatSpawnY(anchorY, -0.30f, true);
        assertEquals(anchorY + FurniturePolicy.MIN_BARRIER_SAFE_SEAT_LOCAL_Y, clampedBarrierY, 1e-6);
        assertTrue(FurniturePolicy.estimateSeatedEyeY(clampedBarrierY) >= barrierTopY + 0.10);

        double nonBarrierY = FurniturePolicy.computeSeatSpawnY(anchorY, -0.10f, false);
        assertEquals(anchorY - 0.10, nonBarrierY, 1e-6);
    }

    @Test
    void seatSelectionPrefersClickedSeatOverPlayerProximity() {
        // 模擬雙人沙發 [1 2]：玩家站在 2 號位旁，但右鍵點擊 1 號位
        // 座位 1 距點擊點較近（0.20），距玩家較遠（2.50）
        // 座位 2 距點擊點較遠（0.95），距玩家較近（0.30）
        assertTrue(FurniturePolicy.isBetterSeatCandidate(0.20, 2.50, 0.95, 0.30));
        assertFalse(FurniturePolicy.isBetterSeatCandidate(0.95, 0.30, 0.20, 2.50));

        // 若兩座位距點擊點幾乎等距（例如點擊野餐桌正中線），則改採距離玩家本人較近者決勝
        assertTrue(FurniturePolicy.isBetterSeatCandidate(0.5002, 0.40, 0.5000, 1.80));
        assertFalse(FurniturePolicy.isBetterSeatCandidate(0.5000, 1.80, 0.5002, 0.40));
    }
}
