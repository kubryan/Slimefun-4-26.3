package com.kubryan.sfutilitybridge.leafdecay;

import com.kubryan.sfutilitybridge.farm.AgroMachineRecord;
import com.kubryan.sfutilitybridge.farm.AgroMachineType;
import org.bukkit.Material;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class FastLeafDecayTest {

    @Test
    void recognizesDecayableAndSaplingTaggedSlimefunLeaves() {
        assertTrue(FastLeafDecayManager.isDecayableSlimefunLeafId("APPLE_SAPLING", false));
        assertTrue(FastLeafDecayManager.isDecayableSlimefunLeafId("magical_leaves", false));
        assertTrue(FastLeafDecayManager.isDecayableSlimefunLeafId("OAK_LEAF", false));
        assertTrue(FastLeafDecayManager.isDecayableSlimefunLeafId("GRAPE_BUSH", false));
        assertTrue(FastLeafDecayManager.isDecayableSlimefunLeafId("LEMON_TREE", false));
        assertTrue(FastLeafDecayManager.isDecayableSlimefunLeafId("CUSTOM_FRUIT", true));
        assertFalse(FastLeafDecayManager.isDecayableSlimefunLeafId("CARGO_MOTOR", false));
        assertFalse(FastLeafDecayManager.isDecayableSlimefunLeafId("", false));

        assertTrue(FastLeafDecayManager.isSaplingTaggedSlimefunLeafId("CHERRY_SAPLING", false));
        assertTrue(FastLeafDecayManager.isSaplingTaggedSlimefunLeafId("CUSTOM_FRUIT", true));
        assertFalse(FastLeafDecayManager.isSaplingTaggedSlimefunLeafId("DECOR_LEAVES", false));
        assertFalse(FastLeafDecayManager.isSaplingTaggedSlimefunLeafId("GRAPE_BUSH", false));
    }

    @Test
    void retriesDistancePropagationUntilMaxRetries() {
        assertTrue(FastLeafDecayManager.shouldRetryDistance(3, 0, 5));
        assertTrue(FastLeafDecayManager.shouldRetryDistance(6, 4, 5));
        assertFalse(FastLeafDecayManager.shouldRetryDistance(6, 5, 5));
        assertFalse(FastLeafDecayManager.shouldRetryDistance(7, 0, 5));
    }

    @Test
    void fullNeighborOffsetsContainsAll26NonZeroDirections() {
        int[][] offsets = FastLeafDecayManager.getFullNeighborOffsets();
        assertEquals(26, offsets.length);
        for (int[] o : offsets) {
            assertFalse(o[0] == 0 && o[1] == 0 && o[2] == 0);
            assertTrue(Math.abs(o[0]) <= 1 && Math.abs(o[1]) <= 1 && Math.abs(o[2]) <= 1);
        }
    }

    @Test
    void capsSlimefunSaplingDropsPerTree() {
        assertTrue(FastLeafDecayManager.canDropAnotherSapling(0, 4));
        assertTrue(FastLeafDecayManager.canDropAnotherSapling(3, 4));
        assertFalse(FastLeafDecayManager.canDropAnotherSapling(4, 4));
        assertFalse(FastLeafDecayManager.canDropAnotherSapling(0, 0));
    }

    @Test
    void recognizesHangingSlimefunFruitSkullMaterials() {
        assertTrue(FastLeafDecayManager.isHangingSlimefunFruitMaterial(Material.PLAYER_HEAD));
        assertTrue(FastLeafDecayManager.isHangingSlimefunFruitMaterial(Material.PLAYER_WALL_HEAD));
        assertFalse(FastLeafDecayManager.isHangingSlimefunFruitMaterial(Material.OAK_LEAVES));
        assertFalse(FastLeafDecayManager.isHangingSlimefunFruitMaterial(Material.AIR));
    }

    @Test
    void agroMachineRecordExtraFlagsToggleDestroyFilterSafely() {
        AgroMachineRecord rec = new AgroMachineRecord(
                "world:0,64,0", AgroMachineType.TREE_FORESTER, "world", 0, 64, 0,
                UUID.randomUUID(), "Tester", true, false, 0
        );
        assertFalse(rec.isOptionFlag());
        assertFalse(rec.isDestroyFilterEnabled());

        rec.setDestroyFilterEnabled(true);
        assertTrue(rec.isDestroyFilterEnabled());
        assertEquals(AgroMachineRecord.FLAG_DESTROY_FILTER, rec.getExtraFlags());
        assertTrue(rec.deepCopy().isDestroyFilterEnabled());

        rec.setDestroyFilterEnabled(false);
        assertFalse(rec.isDestroyFilterEnabled());
        assertEquals(0, rec.getExtraFlags());
    }

    @Test
    void harvestableFruitDescriptorRejectsSlimefunHeadMachines() {
        // ExoticGarden 果實（無 BlockInventory、非 EnergyNetComponent）應放行
        assertTrue(FastLeafDecayManager.isHarvestableFruitDescriptor(
                "ExoticGarden", "io.github.thebusybiscuit.exoticgarden.items.ExoticGardenFruit",
                "APPLE_FRUIT", false, false));

        // Slimefun 能源電容／發電機（EnergyNetComponent）嚴禁破壞
        assertFalse(FastLeafDecayManager.isHarvestableFruitDescriptor(
                "ExoticGarden", "io.github.thebusybiscuit.slimefun4.implementation.items.electric.Capacitor",
                "SMALL_CAPACITOR", false, true));

        // 具有 BlockInventory 的貨運節點／垃圾桶嚴禁破壞
        assertFalse(FastLeafDecayManager.isHarvestableFruitDescriptor(
                "ExoticGarden", "io.github.thebusybiscuit.slimefun4.implementation.items.cargo.CargoNode",
                "CARGO_INPUT_NODE", true, false));

        // Slimefun 核心與 SFU 自訂頭顱機器（如通量收發器、區塊加載器）一律嚴禁破壞
        assertFalse(FastLeafDecayManager.isHarvestableFruitDescriptor(
                "Slimefun", "io.github.thebusybiscuit.slimefun4.api.items.SlimefunItem",
                "ENERGY_CONNECTOR", false, false));
        assertFalse(FastLeafDecayManager.isHarvestableFruitDescriptor(
                "SFUtilityBridge", "com.kubryan.sfutilitybridge.flux.FluxTransceiverItem",
                "SFU_FLUX_PLUG", false, false));
    }
}
