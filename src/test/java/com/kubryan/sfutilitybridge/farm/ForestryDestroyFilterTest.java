package com.kubryan.sfutilitybridge.farm;

import org.bukkit.Material;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ForestryDestroyFilterTest {

    @Test
    void matchesVanillaAndSlimefunFilterKeysStrictlyWithoutCrossLeak() {
        // 原版比對原版材質
        assertTrue(AgroMachineRecord.matchesDestroyFilterKey(null, Material.OAK_SAPLING, null, Material.OAK_SAPLING));
        assertFalse(AgroMachineRecord.matchesDestroyFilterKey(null, Material.BIRCH_SAPLING, null, Material.OAK_SAPLING));

        // 黏液物品比對黏液 ID（不誤殺同底材的原版樹苗，也不讓原版樹苗誤殺黏液果樹苗）
        assertTrue(AgroMachineRecord.matchesDestroyFilterKey("APPLE_SAPLING", Material.OAK_SAPLING, "apple_sapling", Material.OAK_SAPLING));
        assertFalse(AgroMachineRecord.matchesDestroyFilterKey("APPLE_SAPLING", Material.OAK_SAPLING, null, Material.OAK_SAPLING));
        assertFalse(AgroMachineRecord.matchesDestroyFilterKey(null, Material.OAK_SAPLING, "APPLE_SAPLING", Material.OAK_SAPLING));
        assertFalse(AgroMachineRecord.matchesDestroyFilterKey("CHERRY_SAPLING", Material.OAK_SAPLING, "APPLE_SAPLING", Material.OAK_SAPLING));
    }
}
