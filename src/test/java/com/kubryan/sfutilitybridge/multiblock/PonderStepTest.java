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
        assertEquals(13, entries.size());
        Set<String> ids = new HashSet<>();
        for (PonderStep.PonderEntry e : entries) {
            assertTrue(ids.add(e.id()), "Duplicate ponder entry: " + e.id());
            assertFalse(PonderStep.buildOrderedSteps(e.structure()).isEmpty());
        }
    }

    @Test
    void builtinSlimefunMultiblocksMatchOfficialSlimefun4Recipes() {
        // 碎礦機：底層 鐵欄杆-發射器(朝上)-鐵欄杆，頂層 地獄磚柵欄
        PonderStep.PonderEntry crusher = findBuiltin("sf_ore_crusher");
        assertEquals(3, crusher.structure().getWidth());
        assertEquals(2, crusher.structure().getHeight());
        assertEquals(Material.NETHER_BRICK_FENCE, crusher.structure().getTriggerMatcher().previewBlockMaterial());
        assertEquals(Material.IRON_BARS, crusher.structure().getKeyMap().get('I').previewBlockMaterial());
        assertEquals(org.bukkit.block.BlockFace.UP, crusher.structure().getKeyMap().get('D').previewBlockFacing());

        // 壓縮機：底層 活塞-發射器(朝上)-活塞，頂層 地獄磚柵欄
        PonderStep.PonderEntry compressor = findBuiltin("sf_compressor");
        assertEquals(Material.PISTON, compressor.structure().getKeyMap().get('P').previewBlockMaterial());
        assertEquals(Material.NETHER_BRICK_FENCE, compressor.structure().getTriggerMatcher().previewBlockMaterial());

        // 冶煉廠：3 層（底層火焰、中層地獄磚-發射器-地獄磚、頂層地獄磚柵欄）
        PonderStep.PonderEntry smeltery = findBuiltin("sf_smeltery");
        assertEquals(3, smeltery.structure().getHeight());
        assertEquals(1, smeltery.structure().getDepth());
        assertEquals(Material.FIRE, smeltery.structure().getKeyMap().get('F').previewBlockMaterial());
        assertEquals(Material.NETHER_BRICK_FENCE, smeltery.structure().getTriggerMatcher().previewBlockMaterial());

        // 洗礦機：底層鍋釜 → 中層木柵欄（觸發）→ 頂層發射器
        PonderStep.PonderEntry washer = findBuiltin("sf_ore_washer");
        List<MultiblockStructure.Cell> washerSteps = PonderStep.buildOrderedSteps(washer.structure());
        assertEquals(3, washerSteps.size());
        assertEquals(Material.CAULDRON, washerSteps.get(0).matcher().previewBlockMaterial());
        assertEquals(Material.OAK_FENCE, washerSteps.get(1).matcher().previewBlockMaterial());
        assertEquals(Material.DISPENSER, washerSteps.get(2).matcher().previewBlockMaterial());

        // 高壓艙：3×3×1 直立（底層 活塞-鍋釜-活塞，中層 活塞-玻璃-活塞，頂層 平滑石半磚-朝下發射器-平滑石半磚）
        PonderStep.PonderEntry chamber = findBuiltin("sf_pressure_chamber");
        assertEquals(3, chamber.structure().getWidth());
        assertEquals(3, chamber.structure().getHeight());
        assertEquals(1, chamber.structure().getDepth());
        assertEquals(Material.CAULDRON, chamber.structure().getTriggerMatcher().previewBlockMaterial());
        assertEquals(Material.SMOOTH_STONE_SLAB, chamber.structure().getKeyMap().get('S').previewBlockMaterial());
        assertEquals(org.bukkit.block.BlockFace.DOWN, chamber.structure().getKeyMap().get('D').previewBlockFacing());

        // 自動淘金機：鍋釜＋木質活板門（非鐵活板門）
        PonderStep.PonderEntry pan = findBuiltin("sf_automated_panning_machine");
        assertEquals(Material.OAK_TRAPDOOR, pan.structure().getTriggerMatcher().previewBlockMaterial());
    }

    private static PonderStep.PonderEntry findBuiltin(String id) {
        return PonderCatalog.builtinSlimefunEntries().stream()
                .filter(e -> e.id().equals(id))
                .findFirst()
                .orElseThrow(() -> new AssertionError("Missing builtin ponder entry: " + id));
    }

    @Test
    void ponderAnchorElevationKeepsLowestLayerFlushAboveGround() {
        for (PonderStep.PonderEntry e : PonderCatalog.builtinSlimefunEntries()) {
            int minRelY = MultiblockHologramManager.computeMinRelY(e.structure());
            int baseAirY = 64;
            int anchorY = MultiblockHologramManager.computePonderAnchorY(baseAirY, minRelY);
            // 最底層實際世界高度 anchorY + minRelY 必須嚴格等於地面上方空氣格 baseAirY（絕不埋進土裡）
            assertEquals(baseAirY, anchorY + minRelY,
                    () -> "Bottom layer buried underground for ponder entry: " + e.id());
        }
    }

    @Test
    void dynamicSlimefunMultiBlockConverterHandlesAllTriggerFacesAndDuplicateMaterials() {
        // 1. 模擬擴充多方塊：頂層平滑石半磚+朝下發射器、中層鐵磚+工作台、底層重複鐵磚（觸發字元不衝突）
        Material[] addonBlocks = {
                Material.SMOOTH_STONE_SLAB, Material.DISPENSER, Material.SMOOTH_STONE_SLAB,
                Material.IRON_BLOCK, Material.CRAFTING_TABLE, Material.IRON_BLOCK,
                null, Material.IRON_BLOCK, null
        };
        MultiblockStructure stUp = PonderCatalog.convertSlimefunMultiBlock(addonBlocks, org.bukkit.block.BlockFace.UP);
        assertNotNull(stUp);
        assertEquals(3, stUp.getWidth());
        assertEquals(3, stUp.getHeight());
        assertEquals(1, stUp.getDepth());
        assertEquals(Material.IRON_BLOCK, stUp.getTriggerMatcher().previewBlockMaterial());
        assertEquals(7, PonderStep.buildOrderedSteps(stUp).size());

        // 2. 模擬單欄直立（自動裁切左右空欄 -> width=1）與 DOWN 觸發
        Material[] colBlocks = {
                null, Material.NETHER_BRICK_FENCE, null,
                null, Material.DISPENSER, null,
                null, Material.FIRE, null
        };
        MultiblockStructure stDown = PonderCatalog.convertSlimefunMultiBlock(colBlocks, org.bukkit.block.BlockFace.DOWN);
        assertNotNull(stDown);
        assertEquals(1, stDown.getWidth());
        assertEquals(3, stDown.getHeight());
        assertEquals(Material.NETHER_BRICK_FENCE, stDown.getTriggerMatcher().previewBlockMaterial());
        List<MultiblockStructure.Cell> ordered = PonderStep.buildOrderedSteps(stDown);
        assertEquals(Material.FIRE, ordered.get(0).matcher().previewBlockMaterial());
        assertEquals(Material.DISPENSER, ordered.get(1).matcher().previewBlockMaterial());
        assertEquals(org.bukkit.block.BlockFace.UP, ordered.get(1).matcher().previewBlockFacing());

        // 3. 空陣列與核心去重
        assertNull(PonderCatalog.convertSlimefunMultiBlock(new Material[9], org.bukkit.block.BlockFace.SELF));
        assertTrue(PonderCatalog.isCoveredByBuiltinCore("ENHANCED_CRAFTING_TABLE"));
        assertTrue(PonderCatalog.isCoveredByBuiltinCore("pressure_chamber"));
        assertFalse(PonderCatalog.isCoveredByBuiltinCore("EXOTIC_KITCHEN"));
    }
}
