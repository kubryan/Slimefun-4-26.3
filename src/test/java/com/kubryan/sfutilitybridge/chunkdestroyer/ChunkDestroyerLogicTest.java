package com.kubryan.sfutilitybridge.chunkdestroyer;

import com.kubryan.sfutilitybridge.chunkdestroyer.ChunkDestroyerModels.FilterMode;
import com.kubryan.sfutilitybridge.chunkdestroyer.ChunkDestroyerModels.ScanCursor;
import com.kubryan.sfutilitybridge.multiblock.MultiblockStructure;
import org.bukkit.Material;
import org.bukkit.World;
import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ChunkDestroyerLogicTest {

    @Test
    void tierFeatureUnlocksProgressMonotonically() {
        assertFalse(ChunkDestroyerTier.T1.supportsOreOnlyMode());
        assertFalse(ChunkDestroyerTier.T1.supportsLiquidDrain());
        assertFalse(ChunkDestroyerTier.T1.supportsSilkTouch());
        assertFalse(ChunkDestroyerTier.T1.supportsCustomFilter());
        assertFalse(ChunkDestroyerTier.T1.supportsSelfChunkLoading());

        assertTrue(ChunkDestroyerTier.T2.supportsOreOnlyMode());
        assertTrue(ChunkDestroyerTier.T2.supportsLiquidDrain());
        assertFalse(ChunkDestroyerTier.T2.supportsSilkTouch());

        assertTrue(ChunkDestroyerTier.T3.supportsCustomYRange());
        assertTrue(ChunkDestroyerTier.T3.supportsSilkTouch());
        assertTrue(ChunkDestroyerTier.T3.supportsExternalPush());
        assertFalse(ChunkDestroyerTier.T3.supportsCustomFilter());

        assertTrue(ChunkDestroyerTier.T4.supportsCustomFilter());
        assertFalse(ChunkDestroyerTier.T4.supportsSelfChunkLoading());

        assertTrue(ChunkDestroyerTier.T5.supportsSelfChunkLoading());

        int prevSpeed = 0;
        for (ChunkDestroyerTier t : ChunkDestroyerTier.values()) {
            assertTrue(t.defaultBlocksPerSecond() > prevSpeed, "Speed should increase strictly at " + t);
            prevSpeed = t.defaultBlocksPerSecond();
        }
    }

    @Test
    void multiblockStructureIs5x5x4ForAllFiveTiers() {
        for (ChunkDestroyerTier tier : ChunkDestroyerTier.values()) {
            MultiblockStructure s = ChunkDestroyerStructure.buildMultiblockStructure(tier);
            assertEquals(5, s.getWidth(), "Width for " + tier);
            assertEquals(4, s.getHeight(), "Height for " + tier);
            assertEquals(5, s.getDepth(), "Depth for " + tier);
            int totalBlocks = s.computeMaterialSummary().stream().mapToInt(MultiblockStructure.MaterialSummary::count).sum();
            assertEquals(ChunkDestroyerStructure.expectedTotalBlockCount(), totalBlocks, "Block count for " + tier);
        }
    }

    @Test
    void scanCursorCoversExactly256BlocksPerLayerAndNegativeChunks() {
        ScanCursor c = ScanCursor.start(10, 9);
        int count = 0;
        while (!c.finished()) {
            assertTrue(c.worldX(-2) >= -32 && c.worldX(-2) <= -17);
            assertTrue(c.worldZ(-1) >= -16 && c.worldZ(-1) <= -1);
            c = c.next(9);
            count++;
        }
        assertEquals(512, count);
        assertTrue(c.finished());
    }

    @Test
    void selfFootprintProtects5x5x4RigAndPlatformBelow() {
        int cx = 100, cy = 64, cz = -200;
        // 核心本身與 5×5×4 結構及 Y-1 安全承重平台皆受保護
        assertTrue(ChunkDestroyerModels.isInsideProtectedSelfFootprint(cx, cy, cz, cx, cy, cz));
        assertTrue(ChunkDestroyerModels.isInsideProtectedSelfFootprint(cx, cy, cz, cx - 2, cy - 1, cz + 2));
        assertTrue(ChunkDestroyerModels.isInsideProtectedSelfFootprint(cx, cy, cz, cx + 2, cy + 3, cz - 2));

        // 承重平台再往下一格（Y-2）與外圈 3 格以外可正常挖掘
        assertFalse(ChunkDestroyerModels.isInsideProtectedSelfFootprint(cx, cy, cz, cx, cy - 2, cz));
        assertFalse(ChunkDestroyerModels.isInsideProtectedSelfFootprint(cx, cy, cz, cx + 3, cy, cz));
    }

    @Test
    void outerEdgeDetectionWorksForPositiveAndNegativeCoords() {
        assertTrue(ChunkDestroyerModels.isChunkOuterEdge(0, 5));
        assertTrue(ChunkDestroyerModels.isChunkOuterEdge(15, 8));
        assertTrue(ChunkDestroyerModels.isChunkOuterEdge(-16, 4));
        assertTrue(ChunkDestroyerModels.isChunkOuterEdge(-1, -8));
        assertFalse(ChunkDestroyerModels.isChunkOuterEdge(7, 8));
        assertFalse(ChunkDestroyerModels.isChunkOuterEdge(-5, -10));
    }

    @Test
    void oreModeTargetsAndDimensionReplacementStoneWorkCorrectly() {
        assertTrue(ChunkDestroyerModels.isOreModeTarget(Material.DEEPSLATE_DIAMOND_ORE, ChunkDestroyerTier.T2, FilterMode.VOID_LIST, Set.of()));
        assertTrue(ChunkDestroyerModels.isOreModeTarget(Material.ANCIENT_DEBRIS, ChunkDestroyerTier.T2, FilterMode.VOID_LIST, Set.of()));
        assertFalse(ChunkDestroyerModels.isOreModeTarget(Material.OBSIDIAN, ChunkDestroyerTier.T2, FilterMode.KEEP_ONLY, Set.of(Material.OBSIDIAN)));
        // T4+ 白名單保留模式：自訂清單方塊視為額外採集目標
        assertTrue(ChunkDestroyerModels.isOreModeTarget(Material.OBSIDIAN, ChunkDestroyerTier.T4, FilterMode.KEEP_ONLY, Set.of(Material.OBSIDIAN)));
        // T4+ 黑名單虛空銷毀模式：絕不可將欲銷毀的黑名單方塊當作額外目標去挖（避免挖完立刻銷毀白耗電）
        assertFalse(ChunkDestroyerModels.isOreModeTarget(Material.COBBLESTONE, ChunkDestroyerTier.T4, FilterMode.VOID_LIST, Set.of(Material.COBBLESTONE)));
        assertFalse(ChunkDestroyerModels.isOreModeTarget(Material.OBSIDIAN, ChunkDestroyerTier.T5, FilterMode.VOID_LIST, Set.of(Material.OBSIDIAN)));
        assertFalse(ChunkDestroyerModels.isOreModeTarget(Material.BEDROCK, ChunkDestroyerTier.T5, FilterMode.KEEP_ONLY, Set.of(Material.BEDROCK)));

        assertEquals(Material.STONE, ChunkDestroyerModels.replacementStoneFor(World.Environment.NORMAL, 12));
        assertEquals(Material.DEEPSLATE, ChunkDestroyerModels.replacementStoneFor(World.Environment.NORMAL, -1));
        assertEquals(Material.NETHERRACK, ChunkDestroyerModels.replacementStoneFor(World.Environment.NETHER, 15));
        assertEquals(Material.END_STONE, ChunkDestroyerModels.replacementStoneFor(World.Environment.THE_END, 40));
    }

    @Test
    void voidDropRespectsDefaultTrashAndT4WhitelistBlacklist() {
        assertTrue(ChunkDestroyerModels.shouldVoidDrop(
                Material.COBBLESTONE, true, ChunkDestroyerTier.T1, FilterMode.VOID_LIST, Set.of()));
        assertFalse(ChunkDestroyerModels.shouldVoidDrop(
                Material.DIAMOND, true, ChunkDestroyerTier.T1, FilterMode.VOID_LIST, Set.of()));

        // T4 白名單保留模式：僅保留 DIAMOND，連 GOLD_INGOT 也會銷毀
        assertFalse(ChunkDestroyerModels.shouldVoidDrop(
                Material.DIAMOND, true, ChunkDestroyerTier.T4, FilterMode.KEEP_ONLY, Set.of(Material.DIAMOND)));
        assertTrue(ChunkDestroyerModels.shouldVoidDrop(
                Material.GOLD_INGOT, false, ChunkDestroyerTier.T4, FilterMode.KEEP_ONLY, Set.of(Material.DIAMOND)));

        // T4 黑名單虛空模式：自訂額外銷毀 FLINT
        assertTrue(ChunkDestroyerModels.shouldVoidDrop(
                Material.FLINT, false, ChunkDestroyerTier.T4, FilterMode.VOID_LIST, Set.of(Material.FLINT)));
    }
}
