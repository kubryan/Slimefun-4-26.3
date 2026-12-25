package com.kubryan.sfutilitybridge.tool;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ToolTransformGuardTest {

    @Test
    void detectsAxeStripDewaxAndScrapeWhileAllowingContainersAndStrippedWood() {
        assertEquals(
                ToolTransformGuardManager.TransformAction.STRIP_WOOD,
                ToolTransformGuardManager.detectTransformAction("NETHERITE_AXE", "OAK_LOG", false, false, true)
        );
        assertEquals(
                ToolTransformGuardManager.TransformAction.STRIP_WOOD,
                ToolTransformGuardManager.detectTransformAction("DIAMOND_AXE", "PALE_OAK_WOOD", false, false, true)
        );
        assertEquals(
                ToolTransformGuardManager.TransformAction.STRIP_WOOD,
                ToolTransformGuardManager.detectTransformAction("IRON_AXE", "CRIMSON_STEM", false, false, true)
        );
        assertEquals(
                ToolTransformGuardManager.TransformAction.STRIP_WOOD,
                ToolTransformGuardManager.detectTransformAction("GOLDEN_AXE", "BAMBOO_BLOCK", false, false, true)
        );
        assertNull(ToolTransformGuardManager.detectTransformAction("DIAMOND_AXE", "STRIPPED_OAK_LOG", false, false, true));

        assertEquals(
                ToolTransformGuardManager.TransformAction.DEWAX_COPPER,
                ToolTransformGuardManager.detectTransformAction("DIAMOND_AXE", "WAXED_COPPER_BLOCK", false, false, true)
        );
        assertEquals(
                ToolTransformGuardManager.TransformAction.SCRAPE_COPPER,
                ToolTransformGuardManager.detectTransformAction("DIAMOND_AXE", "OXIDIZED_CUT_COPPER", false, false, true)
        );
        // 未氧化銅塊本身不可刮除
        assertNull(ToolTransformGuardManager.detectTransformAction("DIAMOND_AXE", "COPPER_BLOCK", false, false, true));
        // 互動方塊（箱子／銅門／活板門）不可誤擋
        assertNull(ToolTransformGuardManager.detectTransformAction("DIAMOND_AXE", "CHEST", true, false, true));
        assertNull(ToolTransformGuardManager.detectTransformAction("DIAMOND_AXE", "WAXED_COPPER_DOOR", true, false, true));
    }

    @Test
    void detectsShovelPathAndHoeTillWithVanillaFaceAndAirChecks() {
        assertEquals(
                ToolTransformGuardManager.TransformAction.FLATTEN_PATH,
                ToolTransformGuardManager.detectTransformAction("IRON_SHOVEL", "GRASS_BLOCK", false, false, true)
        );
        assertNull(ToolTransformGuardManager.detectTransformAction("IRON_SHOVEL", "GRASS_BLOCK", false, true, true));
        assertNull(ToolTransformGuardManager.detectTransformAction("IRON_SHOVEL", "GRASS_BLOCK", false, false, false));

        assertEquals(
                ToolTransformGuardManager.TransformAction.TILL_FARMLAND,
                ToolTransformGuardManager.detectTransformAction("DIAMOND_HOE", "DIRT", false, false, true)
        );
        assertEquals(
                ToolTransformGuardManager.TransformAction.TILL_FARMLAND,
                ToolTransformGuardManager.detectTransformAction("DIAMOND_HOE", "DIRT_PATH", false, false, true)
        );
        // 纏根泥土即使上方有方塊亦可被原版鋤頭耕地
        assertEquals(
                ToolTransformGuardManager.TransformAction.TILL_FARMLAND,
                ToolTransformGuardManager.detectTransformAction("DIAMOND_HOE", "ROOTED_DIRT", false, false, false)
        );
        assertNull(ToolTransformGuardManager.detectTransformAction("DIAMOND_HOE", "STONE", false, false, true));
        assertNull(ToolTransformGuardManager.detectTransformAction("DIAMOND_PICKAXE", "OAK_LOG", false, false, true));
    }
}
