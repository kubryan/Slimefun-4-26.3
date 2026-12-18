package com.kubryan.sfutilitybridge.apotheosis;

import com.kubryan.sfutilitybridge.affix.GemPurity;
import org.bukkit.entity.EntityType;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class ApotheosisMechanicsTest {

    @Test
    void spawnerModDataRespectsUpgradeLimitsAndSerializationRoundTrip() {
        ApotheosisConfig cfg = new ApotheosisConfig();
        SpawnerModData data = SpawnerModData.createDefault(EntityType.SKELETON, cfg.getSpawnerMaxNearbyEntities());
        assertFalse(data.isModified());

        // 加速上限 8 次
        for (int i = 0; i < cfg.getSpawnerMaxSpeedUp(); i++) {
            data = data.applySpeedUp(cfg);
            assertNotNull(data);
        }
        assertNull(data.applySpeedUp(cfg));
        assertTrue(data.minDelay() >= SpawnerModData.MIN_DELAY_FLOOR);

        // 增量上限 4 次且不超過 maxNearbyEntities
        for (int i = 0; i < cfg.getSpawnerMaxCountUp(); i++) {
            data = data.applyCountUp(cfg);
            assertNotNull(data);
        }
        assertNull(data.applyCountUp(cfg));
        assertTrue(data.maxNearbyEntities() <= cfg.getSpawnerMaxNearbyEntities());

        data = data.withSilent(true).withRedstoneControlled(true).withNoDespawn(true);
        assertTrue(data.isModified());

        String serialized = data.serialize();
        SpawnerModData restored = SpawnerModData.deserialize(serialized, cfg.getSpawnerMaxNearbyEntities());
        assertEquals(data, restored);
    }

    @Test
    void gemDustYieldScalesByPurityAndStackSize() {
        ApotheosisConfig cfg = new ApotheosisConfig();
        assertEquals(10, GemDustCodec.computeTotalYield(GemPurity.CRACKED, 10, cfg));
        assertEquals(20, GemDustCodec.computeTotalYield(GemPurity.FLAWED, 10, cfg));
        assertEquals(40, GemDustCodec.computeTotalYield(GemPurity.NORMAL, 10, cfg));
        assertEquals(80, GemDustCodec.computeTotalYield(GemPurity.FLAWLESS, 10, cfg));
        assertEquals(160, GemDustCodec.computeTotalYield(GemPurity.PERFECT, 10, cfg));
    }

    @Test
    void enchantingTableStatsComputesCapsSpecialUnlockAndCurseMitigation() {
        EnchantingTableStats low = EnchantingTableStats.fromRawTotals(20, 10, 0, 10, 2, 0, 50);
        assertEquals(30, low.effectiveLevelCap());
        assertFalse(low.unlocksSpecialEnchants(30));
        assertEquals(0.0, low.specialEnchantBonusChance(30), 1e-6);
        assertEquals(1.0, low.curseSurvivalFactor(), 1e-6);

        EnchantingTableStats high = EnchantingTableStats.fromRawTotals(60, 80, 100, 25, 15, 10, 50);
        assertEquals(50, high.effectiveLevelCap());
        assertTrue(high.unlocksSpecialEnchants(30));
        assertTrue(high.specialEnchantBonusChance(30) > 0.30);
        assertEquals(0.0, high.curseSurvivalFactor(), 1e-6);
    }

    @Test
    void instancedLootCanonicalKeysNormalizeDoubleChestAndMinecartUuid() {
        UUID worldId = UUID.randomUUID();
        String keyA = InstancedLootService.canonicalDoubleChestKey(worldId, 10, 64, 20, 11, 64, 20);
        String keyB = InstancedLootService.canonicalDoubleChestKey(worldId, 11, 64, 20, 10, 64, 20);
        assertEquals(keyA, keyB);
        assertEquals("block:" + worldId + ":10:64:20", keyA);

        String cartUuid = UUID.randomUUID().toString();
        assertEquals("minecart:" + cartUuid, InstancedLootService.canonicalMinecartKey(cartUuid));
    }
}
