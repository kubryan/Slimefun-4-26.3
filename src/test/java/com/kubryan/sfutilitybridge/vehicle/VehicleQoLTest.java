package com.kubryan.sfutilitybridge.vehicle;

import com.kubryan.sfutilitybridge.vehicle.VehicleQoLManager.BoostTier;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 載具回包與銅／金塊高速鐵軌純邏輯離線單元測試。
 */
class VehicleQoLTest {

    @Test
    void resolvesSurvivalVehicleDropMaterialsAndRejectsCommandMinecart() {
        assertEquals("OAK_BOAT", VehicleQoLManager.resolveVehicleDropMaterialName("OAK_BOAT"));
        assertEquals("PALE_OAK_BOAT", VehicleQoLManager.resolveVehicleDropMaterialName("PALE_OAK_BOAT"));
        assertEquals("BAMBOO_RAFT", VehicleQoLManager.resolveVehicleDropMaterialName("BAMBOO_RAFT"));
        assertEquals("OAK_CHEST_BOAT", VehicleQoLManager.resolveVehicleDropMaterialName("OAK_CHEST_BOAT"));
        assertEquals("MINECART", VehicleQoLManager.resolveVehicleDropMaterialName("MINECART"));
        assertEquals("HOPPER_MINECART", VehicleQoLManager.resolveVehicleDropMaterialName("HOPPER_MINECART"));

        assertNull(VehicleQoLManager.resolveVehicleDropMaterialName("COMMAND_BLOCK_MINECART"));
        assertNull(VehicleQoLManager.resolveVehicleDropMaterialName("SPAWNER_MINECART"));
        assertNull(VehicleQoLManager.resolveVehicleDropMaterialName("HORSE"));
    }

    @Test
    void detectsCopperAndGoldBoostTiersIncludingOxidizedAndWaxedCopper() {
        assertEquals(BoostTier.GOLD, VehicleQoLManager.resolveBoostTierByBlockName("GOLD_BLOCK"));
        assertEquals(BoostTier.COPPER, VehicleQoLManager.resolveBoostTierByBlockName("COPPER_BLOCK"));
        assertEquals(BoostTier.COPPER, VehicleQoLManager.resolveBoostTierByBlockName("WAXED_OXIDIZED_COPPER"));
        assertEquals(BoostTier.COPPER, VehicleQoLManager.resolveBoostTierByBlockName("WEATHERED_COPPER"));
        assertEquals(BoostTier.NONE, VehicleQoLManager.resolveBoostTierByBlockName("STONE"));
    }

    @Test
    void highSpeedRailBoostsOnStraightAndBrakesBeforeCurvesOrUnpoweredRails() {
        double v = VehicleQoLManager.VANILLA_MINECART_MAX_SPEED;

        // Gold powered rail on flat clear straight -> 2.0x (0.8)
        assertEquals(0.8D, VehicleQoLManager.computeTargetMaxSpeed(v, BoostTier.GOLD, true, true, true, true, 1.5, 2.0), 1e-6);

        // Copper powered rail on flat clear straight -> 1.5x (0.6)
        assertEquals(0.6D, VehicleQoLManager.computeTargetMaxSpeed(v, BoostTier.COPPER, true, true, true, true, 1.5, 2.0), 1e-6);

        // Normal straight rail sustains existing 0.8 cruise speed when look-ahead is clear
        assertEquals(0.8D, VehicleQoLManager.computeTargetMaxSpeed(0.8D, BoostTier.NONE, false, false, true, true, 1.5, 2.0), 1e-6);

        // Curve or slope ahead -> immediately drops back to vanilla 0.4
        assertEquals(v, VehicleQoLManager.computeTargetMaxSpeed(0.8D, BoostTier.GOLD, true, true, true, false, 1.5, 2.0), 1e-6);
        assertEquals(v, VehicleQoLManager.computeTargetMaxSpeed(0.8D, BoostTier.NONE, false, false, false, false, 1.5, 2.0), 1e-6);

        // Unpowered brake rail -> immediately drops to vanilla 0.4
        assertEquals(v, VehicleQoLManager.computeTargetMaxSpeed(0.8D, BoostTier.GOLD, true, false, true, true, 1.5, 2.0), 1e-6);

        // Normal powered rail (no boost block) -> speed-limit gate back to 0.4
        assertEquals(v, VehicleQoLManager.computeTargetMaxSpeed(0.8D, BoostTier.NONE, true, true, true, true, 1.5, 2.0), 1e-6);
    }
}
