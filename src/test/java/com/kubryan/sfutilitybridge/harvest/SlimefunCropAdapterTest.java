package com.kubryan.sfutilitybridge.harvest;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class SlimefunCropAdapterTest {

    @Test
    void recognizesGastronomiconAndAllSupportedCropAddons() {
        assertTrue(SlimefunCropAdapter.isSupportedCropAddonName("Gastronomicon"));
        assertTrue(SlimefunCropAdapter.isSupportedCropAddonName("ExoticGarden"));
        assertTrue(SlimefunCropAdapter.isSupportedCropAddonName("AlchimiaVitae"));
        assertTrue(SlimefunCropAdapter.isSupportedCropAddonName("FlowerPower"));

        assertFalse(SlimefunCropAdapter.isSupportedCropAddonName("SlimefunWarfare"));
        assertFalse(SlimefunCropAdapter.isSupportedCropAddonName(""));
        assertFalse(SlimefunCropAdapter.isSupportedCropAddonName(null));
    }

    @Test
    void buildsSeedAndProduceCandidateIdsForGastronomiconAndExoticGarden() {
        assertEquals("GN_TOMATO", SlimefunCropAdapter.deriveProduceCandidateId("GN_TOMATO_SEEDS"));
        assertEquals("CORN", SlimefunCropAdapter.deriveProduceCandidateId("CORN_CROP"));
        assertEquals("STRAWBERRY", SlimefunCropAdapter.deriveProduceCandidateId("STRAWBERRY_PLANT"));
        assertNull(SlimefunCropAdapter.deriveProduceCandidateId("WHEAT"));

        List<String> gnSeeds = SlimefunCropAdapter.buildSeedCandidateIds("GN_RICE_SEEDS");
        assertTrue(gnSeeds.contains("GN_RICE_SEEDS"));
        assertTrue(gnSeeds.contains("GN_RICE_SEED"));
        assertTrue(gnSeeds.contains("GN_RICE"));

        List<String> egSeeds = SlimefunCropAdapter.buildSeedCandidateIds("TOMATO_PLANT");
        assertTrue(egSeeds.contains("TOMATO_SEEDS"));
        assertTrue(egSeeds.contains("TOMATO_SEED"));
        assertTrue(egSeeds.contains("TOMATO"));
    }
}
