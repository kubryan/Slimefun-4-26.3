package com.kubryan.sfutilitybridge.compass;

import com.kubryan.sfutilitybridge.waypoint.WaypointManager;
import org.bukkit.World;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class BiomeCompassCatalogTest {

    @Test
    void containsNoDuplicateTargetIds() {
        Set<String> seen = new HashSet<>();
        for (BiomeCompassCatalog.TargetSpec spec : BiomeCompassCatalog.allSpecs()) {
            assertTrue(seen.add(spec.tempTrackId()), "Duplicate target ID: " + spec.tempTrackId());
            assertTrue(WaypointManager.isTemporaryTrackId(spec.tempTrackId()));
        }
        assertFalse(WaypointManager.isTemporaryTrackId("sq:abc"));
        assertFalse(WaypointManager.isTemporaryTrackId("normal-wp-id"));
    }

    @Test
    void filtersByDimensionKindAndDisabledKeys() {
        var all = BiomeCompassCatalog.allSpecs();

        var overworldBiomes = BiomeCompassCatalog.filterSpecs(
                all, BiomeCompassCatalog.TargetKind.BIOME, World.Environment.NORMAL, Set.of("pale_garden"));
        assertTrue(overworldBiomes.stream().anyMatch(s -> s.key().equals("cherry_grove")));
        assertFalse(overworldBiomes.stream().anyMatch(s -> s.key().equals("pale_garden")));
        assertFalse(overworldBiomes.stream().anyMatch(s -> s.key().equals("crimson_forest")));

        var netherStructs = BiomeCompassCatalog.filterSpecs(
                all, BiomeCompassCatalog.TargetKind.STRUCTURE, World.Environment.NETHER, Set.of());
        assertEquals(2, netherStructs.size());
        assertTrue(netherStructs.stream().anyMatch(s -> s.key().equals("fortress")));
        assertTrue(netherStructs.stream().anyMatch(s -> s.key().equals("bastion_remnant")));
    }

    @Test
    void quantizesCacheKeysAndComputesCooldown() {
        var cherry = BiomeCompassCatalog.allSpecs().stream()
                .filter(s -> s.key().equals("cherry_grove")).findFirst().orElseThrow();
        String k1 = BiomeCompassCatalog.buildCacheKey("world", cherry, 10, 20);
        String k2 = BiomeCompassCatalog.buildCacheKey("world", cherry, 120, 100);
        String k3 = BiomeCompassCatalog.buildCacheKey("world", cherry, 200, 100);
        assertEquals(k1, k2);
        assertNotEquals(k1, k3);

        assertEquals(0, BiomeCompassCatalog.remainingCooldownSeconds(null, 10_000L, 10_000L));
        assertEquals(6, BiomeCompassCatalog.remainingCooldownSeconds(5_000L, 9_500L, 10_000L));
        assertEquals(0, BiomeCompassCatalog.remainingCooldownSeconds(5_000L, 15_000L, 10_000L));
    }
}
