package com.kubryan.sfutilitybridge.shulker;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ShulkerOpenInHandTest {

    @Test
    void detectsPlainAndDyedShulkerBoxesOnly() {
        assertTrue(ShulkerOpenInHandManager.isShulkerBoxMaterialName("SHULKER_BOX"));
        assertTrue(ShulkerOpenInHandManager.isShulkerBoxMaterialName("RED_SHULKER_BOX"));
        assertTrue(ShulkerOpenInHandManager.isShulkerBoxMaterialName("LIGHT_BLUE_SHULKER_BOX"));
        assertTrue(ShulkerOpenInHandManager.isShulkerBoxMaterialName("black_shulker_box"));

        assertFalse(ShulkerOpenInHandManager.isShulkerBoxMaterialName("CHEST"));
        assertFalse(ShulkerOpenInHandManager.isShulkerBoxMaterialName("BUNDLE"));
        assertFalse(ShulkerOpenInHandManager.isShulkerBoxMaterialName("SHULKER_SHELL"));
        assertFalse(ShulkerOpenInHandManager.isShulkerBoxMaterialName(""));
        assertFalse(ShulkerOpenInHandManager.isShulkerBoxMaterialName(null));
    }

    @Test
    void validatesWriteBackTargetStrictly() {
        assertTrue(ShulkerOpenInHandManager.isValidWriteBackTarget("PURPLE_SHULKER_BOX", "PURPLE_SHULKER_BOX", 1));
        assertFalse(ShulkerOpenInHandManager.isValidWriteBackTarget("PURPLE_SHULKER_BOX", "RED_SHULKER_BOX", 1));
        assertFalse(ShulkerOpenInHandManager.isValidWriteBackTarget("PURPLE_SHULKER_BOX", "PURPLE_SHULKER_BOX", 2));
        assertFalse(ShulkerOpenInHandManager.isValidWriteBackTarget("PURPLE_SHULKER_BOX", "AIR", 1));
        assertFalse(ShulkerOpenInHandManager.isValidWriteBackTarget("PURPLE_SHULKER_BOX", null, 1));
    }
}
