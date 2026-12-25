package com.kubryan.sfutilitybridge.door;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class DoubleDoorSyncTest {

    @Test
    void identifiesWoodenDoorsAndExcludesIronAndCopperDoors() {
        assertTrue(DoubleDoorSyncManager.isWoodenDoorMaterialName("OAK_DOOR"));
        assertTrue(DoubleDoorSyncManager.isWoodenDoorMaterialName("SPRUCE_DOOR"));
        assertTrue(DoubleDoorSyncManager.isWoodenDoorMaterialName("CRIMSON_DOOR"));
        assertTrue(DoubleDoorSyncManager.isWoodenDoorMaterialName("WARPED_DOOR"));
        assertTrue(DoubleDoorSyncManager.isWoodenDoorMaterialName("BAMBOO_DOOR"));
        assertTrue(DoubleDoorSyncManager.isWoodenDoorMaterialName("CHERRY_DOOR"));
        assertTrue(DoubleDoorSyncManager.isWoodenDoorMaterialName("PALE_OAK_DOOR"));

        assertFalse(DoubleDoorSyncManager.isWoodenDoorMaterialName("IRON_DOOR"));
        assertFalse(DoubleDoorSyncManager.isWoodenDoorMaterialName("COPPER_DOOR"));
        assertFalse(DoubleDoorSyncManager.isWoodenDoorMaterialName("EXPOSED_COPPER_DOOR"));
        assertFalse(DoubleDoorSyncManager.isWoodenDoorMaterialName("WAXED_OXIDIZED_COPPER_DOOR"));
        assertFalse(DoubleDoorSyncManager.isWoodenDoorMaterialName("OAK_TRAPDOOR"));
        assertFalse(DoubleDoorSyncManager.isWoodenDoorMaterialName("OAK_FENCE_GATE"));
        assertFalse(DoubleDoorSyncManager.isWoodenDoorMaterialName(""));
        assertFalse(DoubleDoorSyncManager.isWoodenDoorMaterialName(null));
    }

    @Test
    void computesSymmetricPartnerOffsetsForAllFourDirections() {
        assertEquals(new DoubleDoorSyncManager.Offset(1, 0), DoubleDoorSyncManager.computePartnerOffset("NORTH", "LEFT"));
        assertEquals(new DoubleDoorSyncManager.Offset(-1, 0), DoubleDoorSyncManager.computePartnerOffset("NORTH", "RIGHT"));

        assertEquals(new DoubleDoorSyncManager.Offset(-1, 0), DoubleDoorSyncManager.computePartnerOffset("SOUTH", "LEFT"));
        assertEquals(new DoubleDoorSyncManager.Offset(1, 0), DoubleDoorSyncManager.computePartnerOffset("SOUTH", "RIGHT"));

        assertEquals(new DoubleDoorSyncManager.Offset(0, 1), DoubleDoorSyncManager.computePartnerOffset("EAST", "LEFT"));
        assertEquals(new DoubleDoorSyncManager.Offset(0, -1), DoubleDoorSyncManager.computePartnerOffset("EAST", "RIGHT"));

        assertEquals(new DoubleDoorSyncManager.Offset(0, -1), DoubleDoorSyncManager.computePartnerOffset("WEST", "LEFT"));
        assertEquals(new DoubleDoorSyncManager.Offset(0, 1), DoubleDoorSyncManager.computePartnerOffset("WEST", "RIGHT"));

        assertNull(DoubleDoorSyncManager.computePartnerOffset("UP", "LEFT"));
        assertNull(DoubleDoorSyncManager.computePartnerOffset("NORTH", "UNKNOWN"));
    }

    @Test
    void matchesOnlySameMaterialSameFacingAndOppositeHinges() {
        assertTrue(DoubleDoorSyncManager.isMatchingPartner(
                "OAK_DOOR", "NORTH", "LEFT",
                "OAK_DOOR", "NORTH", "RIGHT"
        ));
        assertTrue(DoubleDoorSyncManager.isMatchingPartner(
                "CRIMSON_DOOR", "EAST", "RIGHT",
                "CRIMSON_DOOR", "EAST", "LEFT"
        ));

        // 不同材質混搭不配對
        assertFalse(DoubleDoorSyncManager.isMatchingPartner(
                "OAK_DOOR", "NORTH", "LEFT",
                "BIRCH_DOOR", "NORTH", "RIGHT"
        ));
        // 同側鉸鏈不配對
        assertFalse(DoubleDoorSyncManager.isMatchingPartner(
                "OAK_DOOR", "NORTH", "LEFT",
                "OAK_DOOR", "NORTH", "LEFT"
        ));
        // 不同朝向不配對
        assertFalse(DoubleDoorSyncManager.isMatchingPartner(
                "OAK_DOOR", "NORTH", "LEFT",
                "OAK_DOOR", "SOUTH", "RIGHT"
        ));
        // 鐵門與銅門不配對
        assertFalse(DoubleDoorSyncManager.isMatchingPartner(
                "IRON_DOOR", "NORTH", "LEFT",
                "IRON_DOOR", "NORTH", "RIGHT"
        ));
        assertFalse(DoubleDoorSyncManager.isMatchingPartner(
                "COPPER_DOOR", "NORTH", "LEFT",
                "COPPER_DOOR", "NORTH", "RIGHT"
        ));
    }
}
