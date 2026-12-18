package com.kubryan.sfutilitybridge.elite;

import com.kubryan.sfutilitybridge.combat.CombatRecursionGuard;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

class EliteMechanicsTest {

    @Test
    void chunkGroupKeyUsesFloorDivForNegativeCoordinates() {
        UUID worldId = UUID.randomUUID();
        EliteMobService.ChunkGroupKey neg1 = EliteMobService.ChunkGroupKey.fromChunk(worldId, -1, -1);
        EliteMobService.ChunkGroupKey neg3 = EliteMobService.ChunkGroupKey.fromChunk(worldId, -3, -3);
        EliteMobService.ChunkGroupKey zero = EliteMobService.ChunkGroupKey.fromChunk(worldId, 0, 0);

        assertEquals(-1, neg1.groupX());
        assertEquals(-1, neg1.groupZ());
        assertEquals(neg1, neg3);
        assertNotEquals(neg1, zero);
    }

    @Test
    void entityDamageScaleFormulaMatchesSpecification() {
        EliteConfig config = new EliteConfig(); // default scale = 0.65
        assertEquals(1.0 + (2.0 - 1.0) * 0.65, config.scaleDamageMultiplier(2.0), 1e-6);
        assertEquals(1.0, config.scaleDamageMultiplier(0.5), 1e-6);
    }

    @Test
    void worldTierResolverPrioritizesManualOverGalactifunFallback() {
        EliteConfig config = new EliteConfig();
        WorldTierResolver resolver = new WorldTierResolver(config, w -> null);

        // 手動設定 world_nether=1 優先於 fallback=4
        assertEquals(1, resolver.resolveByName("world_nether", () -> 4));
        // 未手動設定的世界使用 Galactifun fallback
        assertEquals(3, resolver.resolveByName("world_galactifun_europa", () -> 3));
        // 皆無時退回 0
        assertEquals(0, resolver.resolveByName("unknown_world", () -> null));
    }

    @Test
    void galactifunDistanceBucketsUseKilometers() {
        EliteConfig config = new EliteConfig();
        assertEquals(0, config.resolveDistanceTierKm(384_400.0));
        assertEquals(1, config.resolveDistanceTierKm(54_600_000.0));
        assertEquals(2, config.resolveDistanceTierKm(628_000_000.0));
        assertEquals(3, config.resolveDistanceTierKm(1_400_000_000.0));
    }

    @Test
    void coopAndIndividualLootAttributionThresholdsWork() {
        UUID p1 = UUID.randomUUID();
        UUID p2 = UUID.randomUUID();

        // 合計 60 / 100 >= 0.50 -> COOP_TOTAL 兩人皆達標
        Set<UUID> coopOk = EliteMobService.evaluateLootContributors(
                Map.of(p1, 30.0, p2, 30.0), 100.0, EliteConfig.LootMode.COOP_TOTAL, 0.35, 0.50
        );
        assertEquals(Set.of(p1, p2), coopOk);

        // 合計 40 / 100 < 0.50 -> COOP_TOTAL 皆不達標
        Set<UUID> coopFail = EliteMobService.evaluateLootContributors(
                Map.of(p1, 20.0, p2, 20.0), 100.0, EliteConfig.LootMode.COOP_TOTAL, 0.35, 0.50
        );
        assertTrue(coopFail.isEmpty());

        // INDIVIDUAL 門檻 0.35 -> 僅 p1(40) 達標，p2(20) 不達標
        Set<UUID> indiv = EliteMobService.evaluateLootContributors(
                Map.of(p1, 40.0, p2, 20.0), 100.0, EliteConfig.LootMode.INDIVIDUAL, 0.35, 0.50
        );
        assertEquals(Set.of(p1), indiv);
    }

    @Test
    void combatRecursionGuardBlocksReentrantCallsAndCleansUpDepth() {
        assertFalse(CombatRecursionGuard.isInGuardedDamage());
        AtomicInteger innerExecutions = new AtomicInteger();

        boolean outerRan = CombatRecursionGuard.runOnce(() -> {
            assertTrue(CombatRecursionGuard.isInGuardedDamage());
            boolean innerRan = CombatRecursionGuard.runOnce(innerExecutions::incrementAndGet);
            assertFalse(innerRan);
        });

        assertTrue(outerRan);
        assertEquals(0, innerExecutions.get());
        assertFalse(CombatRecursionGuard.isInGuardedDamage());
        assertEquals(0, CombatRecursionGuard.currentDepth());
    }
}
