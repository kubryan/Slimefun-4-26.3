package com.kubryan.sfutilitybridge.multiblock;

import org.bukkit.Material;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class PonderStepTest {

    @Test
    void ordersCellsBottomToTopAndSkipsAirRules() {
        MultiblockStructure st = MultiblockStructure.builder()
                .layer("AA", "B_")
                .layer(" C", "  ")
                .key('A', BlockMatcher.material(Material.STONE, "石頭"))
                .key('B', BlockMatcher.material(Material.IRON_BLOCK, "鐵磚"))
                .key('C', BlockMatcher.material(Material.GOLD_BLOCK, "金磚"))
                .trigger('C')
                .build();

        List<MultiblockStructure.Cell> steps = PonderStep.buildOrderedSteps(st);
        assertEquals(4, steps.size());
        // 底層 layerY=0 先出現，頂層 layerY=1 最後出現
        assertEquals(0, steps.get(0).layerY());
        assertEquals(0, steps.get(1).layerY());
        assertEquals(0, steps.get(2).layerY());
        assertEquals(1, steps.get(3).layerY());
        assertEquals('C', steps.get(3).symbol());
    }

    @Test
    void enforcesMax125CellsCap() {
        // 6×6×4 = 144 > 125
        String[] row = {"SSSSSS", "SSSSSS", "SSSSSS", "SSSSSS", "SSSSSS", "SSSSSS"};
        String[] topRow = {"TSSSSS", "SSSSSS", "SSSSSS", "SSSSSS", "SSSSSS", "SSSSSS"};
        MultiblockStructure big = MultiblockStructure.builder()
                .layer(row).layer(row).layer(row).layer(topRow)
                .key('S', BlockMatcher.material(Material.STONE, "石頭"))
                .key('T', BlockMatcher.material(Material.GOLD_BLOCK, "觸發金磚"))
                .trigger('T')
                .build();
        List<MultiblockStructure.Cell> steps = PonderStep.buildOrderedSteps(big);
        assertEquals(PonderStep.MAX_PONDER_CELLS, steps.size());
    }

    @Test
    void evaluatesVisibilityAcrossModes() {
        assertTrue(PonderStep.isCellVisible(2, 0, 2, 0, PonderStep.DisplayMode.SINGLE_BLOCK));
        assertFalse(PonderStep.isCellVisible(3, 0, 2, 0, PonderStep.DisplayMode.SINGLE_BLOCK));

        assertTrue(PonderStep.isCellVisible(8, 0, 2, 0, PonderStep.DisplayMode.LAYER));
        assertFalse(PonderStep.isCellVisible(8, 1, 2, 0, PonderStep.DisplayMode.LAYER));

        assertTrue(PonderStep.isCellVisible(99, 5, 0, 0, PonderStep.DisplayMode.ALL));
    }

    @Test
    void builtinSlimefunCatalogHasUniqueValidEntries() {
        List<PonderStep.PonderEntry> entries = PonderCatalog.builtinSlimefunEntries();
        assertTrue(entries.size() >= 10);
        Set<String> ids = new HashSet<>();
        for (PonderStep.PonderEntry e : entries) {
            assertTrue(ids.add(e.id()), "Duplicate ponder entry: " + e.id());
            assertFalse(PonderStep.buildOrderedSteps(e.structure()).isEmpty());
        }
    }
}
