package com.kubryan.sfutilitybridge.fishing;

import org.bukkit.World;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class FishingEcologyTest {

    @Test
    void speciesRosterMatchesSpecificationCounts() {
        assertEquals(36, FishSpecies.values().length);
        List<FishSpecies> active = FishSpecies.getActiveSpecies();
        assertEquals(31, active.size());
        long legendaries = active.stream().filter(s -> s.getRarity() == FishRarity.LEGENDARY).count();
        assertEquals(3, legendaries);
    }

    @Test
    void rodSlotLadderMatchesExact11223Specification() {
        assertEquals(1, FishingRodModule.slotsForRodTier(1));
        assertEquals(1, FishingRodModule.slotsForRodTier(2));
        assertEquals(2, FishingRodModule.slotsForRodTier(3));
        assertEquals(2, FishingRodModule.slotsForRodTier(4));
        assertEquals(3, FishingRodModule.slotsForRodTier(5));
    }

    @Test
    void biomePoolResolutionHandlesEndNetherCaveAndOverworldBiomes() {
        assertEquals(FishBiomePool.END, FishBiomePool.resolve(World.Environment.THE_END, "the_end", 64, 15));
        assertEquals(FishBiomePool.NETHER, FishBiomePool.resolve(World.Environment.NETHER, "nether_wastes", 32, 0));
        assertEquals(FishBiomePool.CAVE, FishBiomePool.resolve(World.Environment.NORMAL, "plains", 20, 0));
        assertEquals(FishBiomePool.SWAMP, FishBiomePool.resolve(World.Environment.NORMAL, "mangrove_swamp", 63, 15));
        assertEquals(FishBiomePool.SNOW, FishBiomePool.resolve(World.Environment.NORMAL, "frozen_ocean", 63, 15));
        assertEquals(FishBiomePool.OCEAN, FishBiomePool.resolve(World.Environment.NORMAL, "deep_ocean", 63, 15));
        assertEquals(FishBiomePool.RIVER, FishBiomePool.resolve(World.Environment.NORMAL, "river", 63, 15));
    }

    @Test
    void afkLegendaryDecayDropsCorrectlyWithFloor() {
        FishingConfig cfg = new FishingConfig();
        assertEquals(1.0, cfg.computeAfkLegendaryFactor(100, false), 1e-6);
        assertEquals(0.75, cfg.computeAfkLegendaryFactor(150, false), 1e-6);
        assertEquals(0.50, cfg.computeAfkLegendaryFactor(200, false), 1e-6);
        assertEquals(0.10, cfg.computeAfkLegendaryFactor(500, false), 1e-6);
        assertEquals(0.25, cfg.computeAfkLegendaryFactor(10, true), 1e-6);
    }

    @Test
    void titleThresholdsScaleDynamicallyToActiveSpeciesCount() {
        int activeTotal = FishSpecies.getActiveSpecies().size(); // 31
        assertEquals(activeTotal, FishingTitleManager.FishingTitle.OCEAN_SOVEREIGN.requiredSpecies(activeTotal));
        assertTrue(FishingTitleManager.FishingTitle.ANGLER_APPRENTICE.requiredSpecies(activeTotal) < 10);
    }
}
