package com.kubryan.sfutilitybridge.decor;

import com.kubryan.sfutilitybridge.decor.PaintingSwitchSupport.BlockPos3;
import com.kubryan.sfutilitybridge.decor.PaintingSwitchSupport.FootprintBounds;
import com.kubryan.sfutilitybridge.decor.PaintingSwitchSupport.SizeFilter;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 畫作切換純邏輯單元測試（驗證各朝向／正負座標／奇偶尺寸錨點反推、牆面落點、尺寸篩選與排版置中）。
 */
class PaintingSwitchTest {

    private static final String[] FACINGS = {"NORTH", "SOUTH", "EAST", "WEST"};
    private static final int[][] SIZES = {
            {1, 1}, {1, 2}, {2, 1}, {2, 2},
            {3, 3}, {3, 4}, {4, 2}, {4, 3}, {4, 4}
    };

    @Test
    void anchorRecoveryRoundTripsAcrossAllFacingsSizesAndNegativeCoords() {
        BlockPos3[] anchors = {
                new BlockPos3(10, 64, 20),
                new BlockPos3(-5, 70, -12),
                new BlockPos3(0, -16, 0)
        };

        for (BlockPos3 expectedAnchor : anchors) {
            for (String facing : FACINGS) {
                for (int[] size : SIZES) {
                    int w = size[0];
                    int h = size[1];
                    FootprintBounds bounds = PaintingSwitchSupport.computeCandidateBounds(expectedAnchor, facing, w, h, 0.0D);
                    assertNotNull(bounds);

                    double cx = (bounds.minX() + bounds.maxX()) / 2.0D;
                    double cy = (bounds.minY() + bounds.maxY()) / 2.0D;
                    double cz = (bounds.minZ() + bounds.maxZ()) / 2.0D;

                    BlockPos3 recovered = PaintingSwitchSupport.recoverAnchorBlock(cx, cy, cz, facing, w, h);
                    assertEquals(
                            expectedAnchor,
                            recovered,
                            () -> "Anchor mismatch for facing=" + facing + " size=" + w + "x" + h + " anchor=" + expectedAnchor
                    );
                }
            }
        }
    }

    @Test
    void frontBlocksAndBackingBlocksMatchBoundsAndWallAlignment() {
        BlockPos3 anchor = new BlockPos3(-5, 70, -12);

        for (String facing : FACINGS) {
            int[] f = PaintingSwitchSupport.facingOffset(facing);
            assertNotNull(f);

            for (int[] size : SIZES) {
                int w = size[0];
                int h = size[1];

                List<BlockPos3> front = PaintingSwitchSupport.computeFrontBlocks(anchor, facing, w, h);
                List<BlockPos3> backing = PaintingSwitchSupport.computeBackingBlocks(anchor, facing, w, h);
                assertEquals(w * h, front.size());
                assertEquals(w * h, backing.size());
                assertEquals(w * h, new HashSet<>(front).size(), "Front blocks must be unique");

                FootprintBounds bounds = PaintingSwitchSupport.computeCandidateBounds(anchor, facing, w, h, 0.001D);
                assertNotNull(bounds);

                // Every front block must overlap the candidate AABB, and backing block must be 1 block behind (-facing)
                for (int i = 0; i < front.size(); i++) {
                    BlockPos3 fp = front.get(i);
                    BlockPos3 bp = backing.get(i);
                    assertEquals(fp.x() - f[0], bp.x());
                    assertEquals(fp.y(), bp.y());
                    assertEquals(fp.z() - f[1], bp.z());

                    boolean overlapsBlock =
                            fp.x() < bounds.maxX() && (fp.x() + 1.0D) > bounds.minX()
                                    && fp.y() < bounds.maxY() && (fp.y() + 1.0D) > bounds.minY()
                                    && fp.z() < bounds.maxZ() && (fp.z() + 1.0D) > bounds.minZ();
                    assertTrue(overlapsBlock, () -> "Front block " + fp + " should overlap bounds " + bounds);
                }
            }
        }
    }

    @Test
    void sizeSwapFrom1x1To2x2ShiftsAlongCcwAndUpWithoutDriftingIntoWall() {
        BlockPos3 anchor = new BlockPos3(10, 64, 20);
        // Facing SOUTH (+Z): wall is at z=19, ccw is EAST (+X)
        List<BlockPos3> blocks2x2 = PaintingSwitchSupport.computeFrontBlocks(anchor, "SOUTH", 2, 2);
        Set<BlockPos3> expected = Set.of(
                new BlockPos3(10, 64, 20),
                new BlockPos3(11, 64, 20),
                new BlockPos3(10, 65, 20),
                new BlockPos3(11, 65, 20)
        );
        assertEquals(expected, new HashSet<>(blocks2x2));

        List<BlockPos3> wall2x2 = PaintingSwitchSupport.computeBackingBlocks(anchor, "SOUTH", 2, 2);
        for (BlockPos3 wallPos : wall2x2) {
            assertEquals(19, wallPos.z(), "All backing blocks must stay on wall plane z=19");
        }
    }

    @Test
    void sizeFiltersCoverEveryVanillaAndFuturePaintingSize() {
        int[][] testSizes = {
                {1, 1}, {1, 2}, {2, 1}, {2, 2},
                {3, 3}, {3, 4}, {4, 2}, {4, 3}, {4, 4},
                {5, 3}, {5, 5}
        };
        for (int[] size : testSizes) {
            int w = size[0];
            int h = size[1];
            assertTrue(SizeFilter.ALL.matches(w, h));
            long specificMatches = java.util.Arrays.stream(SizeFilter.values())
                    .filter(f -> f != SizeFilter.ALL && f.matches(w, h))
                    .count();
            assertEquals(1L, specificMatches, () -> "Size " + w + "x" + h + " should match exactly one specific filter");
        }
    }

    @Test
    void displayNameSupportsKnownChineseAndFutureSnakeCaseFallback() {
        assertEquals("烤肉串", PaintingSwitchSupport.formatDisplayName("kebab"));
        assertEquals("燃燒的頭顱", PaintingSwitchSupport.formatDisplayName("minecraft:burning_skull"));
        assertEquals("Golden Horizon", PaintingSwitchSupport.formatDisplayName("custom:golden_horizon"));
        assertEquals("My Art", PaintingSwitchSupport.formatDisplayName("my-art"));
    }

    @Test
    void centeredRowSlotsAreSymmetricInside7ColumnCanvas() {
        assertArrayEquals(new int[]{22}, PaintingSwitchSupport.computeCenteredRowSlots(19, 1, 7));
        assertArrayEquals(new int[]{21, 22}, PaintingSwitchSupport.computeCenteredRowSlots(19, 2, 7));
        assertArrayEquals(new int[]{21, 22, 23}, PaintingSwitchSupport.computeCenteredRowSlots(19, 3, 7));
        assertArrayEquals(new int[]{20, 21, 22, 23, 24}, PaintingSwitchSupport.computeCenteredRowSlots(19, 5, 7));
        assertArrayEquals(new int[]{19, 20, 21, 22, 23, 24, 25}, PaintingSwitchSupport.computeCenteredRowSlots(19, 7, 7));
    }
}
