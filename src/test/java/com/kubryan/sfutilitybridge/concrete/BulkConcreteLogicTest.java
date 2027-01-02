package com.kubryan.sfutilitybridge.concrete;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BulkConcreteLogicTest {

    private static final List<String> ALL_16_COLORS = List.of(
            "WHITE", "ORANGE", "MAGENTA", "LIGHT_BLUE",
            "YELLOW", "LIME", "PINK", "GRAY",
            "LIGHT_GRAY", "CYAN", "PURPLE", "BLUE",
            "BROWN", "GREEN", "RED", "BLACK"
    );

    @Test
    void mapsAllSixteenConcretePowdersAndRejectsNonPowders() {
        for (String color : ALL_16_COLORS) {
            String powder = color + "_CONCRETE_POWDER";
            String expectedConcrete = color + "_CONCRETE";
            assertEquals(expectedConcrete, BulkConcreteLogic.resolveConcreteMaterialName(powder));
            assertEquals(expectedConcrete, BulkConcreteLogic.resolveConcreteMaterialName(powder.toLowerCase()));
            assertTrue(BulkConcreteLogic.isConcretePowderMaterialName(powder));
        }

        assertNull(BulkConcreteLogic.resolveConcreteMaterialName("WHITE_CONCRETE"));
        assertNull(BulkConcreteLogic.resolveConcreteMaterialName("SAND"));
        assertNull(BulkConcreteLogic.resolveConcreteMaterialName("GRAVEL"));
        assertNull(BulkConcreteLogic.resolveConcreteMaterialName("SFU_CUSTOM_POWDER"));
        assertNull(BulkConcreteLogic.resolveConcreteMaterialName(""));
        assertNull(BulkConcreteLogic.resolveConcreteMaterialName(null));
    }

    @Test
    void fullWaterCauldronRequiresWaterCauldronAtMaximumLevel() {
        assertTrue(BulkConcreteLogic.isFullWaterCauldron("WATER_CAULDRON", 3, 3));
        assertTrue(BulkConcreteLogic.isFullWaterCauldron("water_cauldron", 3, 3));

        assertFalse(BulkConcreteLogic.isFullWaterCauldron("WATER_CAULDRON", 2, 3));
        assertFalse(BulkConcreteLogic.isFullWaterCauldron("WATER_CAULDRON", 1, 3));
        assertFalse(BulkConcreteLogic.isFullWaterCauldron("WATER_CAULDRON", 0, 3));
        assertFalse(BulkConcreteLogic.isFullWaterCauldron("CAULDRON", 3, 3));
        assertFalse(BulkConcreteLogic.isFullWaterCauldron("LAVA_CAULDRON", 3, 3));
        assertFalse(BulkConcreteLogic.isFullWaterCauldron("POWDER_SNOW_CAULDRON", 3, 3));
        assertFalse(BulkConcreteLogic.isFullWaterCauldron(null, 3, 3));
    }

    @Test
    void eligibilityExcludesSlimefunCustomMetaAndDisabledStates() {
        assertTrue(BulkConcreteLogic.isEligibleDropForConversion(
                true, true, false, false, "CYAN_CONCRETE_POWDER", 64));

        // 排除 Slimefun 物品與自訂 Meta
        assertFalse(BulkConcreteLogic.isEligibleDropForConversion(
                true, true, true, false, "CYAN_CONCRETE_POWDER", 64));
        assertFalse(BulkConcreteLogic.isEligibleDropForConversion(
                true, true, false, true, "CYAN_CONCRETE_POWDER", 64));

        // 模組停用／個人偏好關閉／數量無效／非混凝土粉末
        assertFalse(BulkConcreteLogic.isEligibleDropForConversion(
                false, true, false, false, "CYAN_CONCRETE_POWDER", 64));
        assertFalse(BulkConcreteLogic.isEligibleDropForConversion(
                true, false, false, false, "CYAN_CONCRETE_POWDER", 64));
        assertFalse(BulkConcreteLogic.isEligibleDropForConversion(
                true, true, false, false, "CYAN_CONCRETE_POWDER", 0));
        assertFalse(BulkConcreteLogic.isEligibleDropForConversion(
                true, true, false, false, "CYAN_CONCRETE", 64));
    }

    @Test
    void waterLevelAndDelayClampingBehavePredictably() {
        assertEquals(3, BulkConcreteLogic.computeNextWaterLevel(3, false));
        assertEquals(2, BulkConcreteLogic.computeNextWaterLevel(3, true));
        assertEquals(0, BulkConcreteLogic.computeNextWaterLevel(1, true));
        assertEquals(0, BulkConcreteLogic.computeNextWaterLevel(0, true));

        assertEquals(1, BulkConcreteLogic.clampConvertDelayTicks(0));
        assertEquals(10, BulkConcreteLogic.clampConvertDelayTicks(10));
        assertEquals(200, BulkConcreteLogic.clampConvertDelayTicks(999));
    }
}
