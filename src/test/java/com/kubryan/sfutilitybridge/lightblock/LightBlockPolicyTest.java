package com.kubryan.sfutilitybridge.lightblock;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.OptionalInt;

import static org.junit.jupiter.api.Assertions.*;

class LightBlockPolicyTest {

    @Test
    void clampLevelBoundsToZeroThroughFifteen() {
        assertEquals(0, LightBlockPolicy.clampLevel(-10));
        assertEquals(0, LightBlockPolicy.clampLevel(0));
        assertEquals(8, LightBlockPolicy.clampLevel(8));
        assertEquals(15, LightBlockPolicy.clampLevel(15));
        assertEquals(15, LightBlockPolicy.clampLevel(99));
    }

    @Test
    void parseLevelAcceptsValidZeroToFifteenAndRejectsInvalid() {
        assertEquals(OptionalInt.of(0), LightBlockPolicy.parseLevel("0"));
        assertEquals(OptionalInt.of(10), LightBlockPolicy.parseLevel(" 10 "));
        assertEquals(OptionalInt.of(15), LightBlockPolicy.parseLevel("15"));

        assertTrue(LightBlockPolicy.parseLevel(null).isEmpty());
        assertTrue(LightBlockPolicy.parseLevel("").isEmpty());
        assertTrue(LightBlockPolicy.parseLevel("-1").isEmpty());
        assertTrue(LightBlockPolicy.parseLevel("16").isEmpty());
        assertTrue(LightBlockPolicy.parseLevel("abc").isEmpty());
        assertTrue(LightBlockPolicy.parseLevel("12.5").isEmpty());
    }

    @Test
    void configClampsRespectSafeLimits() {
        assertEquals(LightBlockPolicy.MIN_VISION_RADIUS, LightBlockPolicy.clampVisionRadius(1));
        assertEquals(16, LightBlockPolicy.clampVisionRadius(16));
        assertEquals(LightBlockPolicy.MAX_VISION_RADIUS, LightBlockPolicy.clampVisionRadius(100));

        assertEquals(LightBlockPolicy.MIN_VISION_VERTICAL_RADIUS, LightBlockPolicy.clampVisionVerticalRadius(0));
        assertEquals(LightBlockPolicy.MAX_VISION_VERTICAL_RADIUS, LightBlockPolicy.clampVisionVerticalRadius(80));

        assertEquals(LightBlockPolicy.MIN_VISION_INTERVAL_TICKS, LightBlockPolicy.clampVisionIntervalTicks(1L));
        assertEquals(LightBlockPolicy.MAX_VISION_INTERVAL_TICKS, LightBlockPolicy.clampVisionIntervalTicks(500L));

        assertEquals(LightBlockPolicy.MIN_MAX_MARKERS_PER_TICK, LightBlockPolicy.clampMaxMarkersPerTick(5));
        assertEquals(LightBlockPolicy.MAX_MAX_MARKERS_PER_TICK, LightBlockPolicy.clampMaxMarkersPerTick(9999));

        assertEquals(50L, LightBlockPolicy.clampInteractCooldownMs(0L));
        assertEquals(2000L, LightBlockPolicy.clampInteractCooldownMs(99999L));
    }

    @Test
    void bedrockRgbGradientValidForAllLevels() {
        for (int level = 0; level <= 15; level++) {
            int[] rgb = LightBlockPolicy.bedrockRgbForLevel(level);
            assertEquals(3, rgb.length);
            for (int c : rgb) {
                assertTrue(c >= 0 && c <= 255, "RGB channel out of range for level " + level);
            }
        }
        assertArrayEquals(LightBlockPolicy.bedrockRgbForLevel(0), LightBlockPolicy.bedrockRgbForLevel(-5));
        assertArrayEquals(LightBlockPolicy.bedrockRgbForLevel(15), LightBlockPolicy.bedrockRgbForLevel(25));
    }

    @Test
    void displayNameAndLoreReflectRequestedLevel() {
        String name = LightBlockPolicy.formatDisplayName(10);
        assertTrue(name.contains("光源方塊"));
        assertTrue(name.contains("10"));

        List<String> lore = LightBlockPolicy.buildLoreLines(7);
        assertFalse(lore.isEmpty());
        assertTrue(lore.stream().anyMatch(line -> line.contains("7")));
        assertTrue(lore.stream().anyMatch(line -> line.contains("/sfu light")));
    }

    @Test
    void overwriteReturnRuleMatchesOnlyNonLightSolidOverwrites() {
        assertTrue(LightBlockPolicy.shouldReturnOnOverwrite("LIGHT", "STONE"));
        assertTrue(LightBlockPolicy.shouldReturnOnOverwrite("light", "oak_planks"));
        assertFalse(LightBlockPolicy.shouldReturnOnOverwrite("LIGHT", "LIGHT"));
        assertFalse(LightBlockPolicy.shouldReturnOnOverwrite("LIGHT", "AIR"));
        assertFalse(LightBlockPolicy.shouldReturnOnOverwrite("LIGHT", "CAVE_AIR"));
        assertFalse(LightBlockPolicy.shouldReturnOnOverwrite("AIR", "STONE"));
        assertFalse(LightBlockPolicy.shouldReturnOnOverwrite(null, "STONE"));
    }

    @Test
    void targetAndFluidRulesHandleWaterAndLavaSafely() {
        assertTrue(LightBlockPolicy.isAllowedTargetMaterialName("AIR", true));
        assertTrue(LightBlockPolicy.isAllowedTargetMaterialName("WATER", true));
        assertTrue(LightBlockPolicy.isAllowedTargetMaterialName("SHORT_GRASS", true));
        assertFalse(LightBlockPolicy.isAllowedTargetMaterialName("STONE", false));
        assertFalse(LightBlockPolicy.isAllowedTargetMaterialName("LAVA", true));
        assertFalse(LightBlockPolicy.isAllowedTargetMaterialName("LIGHT", true));
        assertFalse(LightBlockPolicy.isAllowedTargetMaterialName("NETHER_PORTAL", true));

        assertTrue(LightBlockPolicy.isFluidDestroyerMaterialName("LAVA"));
        assertFalse(LightBlockPolicy.isFluidDestroyerMaterialName("WATER"));
        assertFalse(LightBlockPolicy.isFluidDestroyerMaterialName(null));
    }
}
