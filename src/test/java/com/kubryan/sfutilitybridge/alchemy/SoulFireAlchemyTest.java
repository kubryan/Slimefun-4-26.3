package com.kubryan.sfutilitybridge.alchemy;

import org.bukkit.Material;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class SoulFireAlchemyTest {

    @Test
    void resolvesAllSixSoulFireRecipes() {
        assertEquals(6, SoulFireAlchemyManager.getRecipes().size());
        assertEquals(Material.SOUL_SAND, SoulFireAlchemyManager.resolveResult(Material.SAND));
        assertEquals(Material.SOUL_SAND, SoulFireAlchemyManager.resolveResult(Material.RED_SAND));
        assertEquals(Material.SOUL_SOIL, SoulFireAlchemyManager.resolveResult(Material.DIRT));
        assertEquals(Material.SOUL_TORCH, SoulFireAlchemyManager.resolveResult(Material.TORCH));
        assertEquals(Material.SOUL_LANTERN, SoulFireAlchemyManager.resolveResult(Material.LANTERN));
        assertEquals(Material.SOUL_CAMPFIRE, SoulFireAlchemyManager.resolveResult(Material.CAMPFIRE));

        assertNull(SoulFireAlchemyManager.resolveResult(Material.SOUL_SAND));
        assertNull(SoulFireAlchemyManager.resolveResult(Material.COBBLESTONE));
        assertNull(SoulFireAlchemyManager.resolveResult(null));
    }

    @Test
    void computesBatchTakeCorrectly() {
        assertEquals(8, SoulFireAlchemyManager.computeBatchTake(64, 8));
        assertEquals(5, SoulFireAlchemyManager.computeBatchTake(5, 8));
        assertEquals(1, SoulFireAlchemyManager.computeBatchTake(1, 8));
        assertEquals(0, SoulFireAlchemyManager.computeBatchTake(0, 8));
        assertEquals(0, SoulFireAlchemyManager.computeBatchTake(10, 0));
    }

    @Test
    void matchesItemsRestingSunkOnSoulSandBelowSoulFire() {
        // 靈魂沙 (y=64) 碰撞頂面為 64.875，靈魂火焰在其正上方 (y=65)
        assertTrue(SoulFireAlchemyManager.isWithinSoulFireReach(0.5, 64.875, 0.5, 0, 65, 0));
        // 掉落於靈魂土 (y=65.0) 或剛彈起
        assertTrue(SoulFireAlchemyManager.isWithinSoulFireReach(0.5, 65.0, 0.5, 0, 65, 0));
        assertTrue(SoulFireAlchemyManager.isWithinSoulFireReach(0.5, 65.9, 0.5, 0, 65, 0));
        // 邊緣接觸
        assertTrue(SoulFireAlchemyManager.isWithinSoulFireReach(1.2, 64.875, 0.5, 0, 65, 0));
        // 明顯遠離火焰則不應誤判防火
        assertFalse(SoulFireAlchemyManager.isWithinSoulFireReach(3.0, 65.0, 0.5, 0, 65, 0));
    }
}
