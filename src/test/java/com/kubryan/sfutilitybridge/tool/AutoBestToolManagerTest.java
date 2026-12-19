package com.kubryan.sfutilitybridge.tool;

import org.bukkit.Material;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class AutoBestToolManagerTest {

    @Test
    void excludesWrongToolsLikeSwordsAndShearsOnDirtStoneWood() {
        assertTrue(AutoBestToolManager.isWrongToolForBlock(Material.DIAMOND_SWORD, Material.DIRT));
        assertTrue(AutoBestToolManager.isWrongToolForBlock(Material.NETHERITE_SWORD, Material.STONE));
        assertTrue(AutoBestToolManager.isWrongToolForBlock(Material.SHEARS, Material.DIRT));
        assertTrue(AutoBestToolManager.isWrongToolForBlock(Material.SHEARS, Material.OAK_LOG));

        assertFalse(AutoBestToolManager.isWrongToolForBlock(Material.IRON_SWORD, Material.COBWEB));
        assertFalse(AutoBestToolManager.isWrongToolForBlock(Material.IRON_SWORD, Material.BAMBOO));
        assertFalse(AutoBestToolManager.isWrongToolForBlock(Material.SHEARS, Material.OAK_LEAVES));
        assertFalse(AutoBestToolManager.isWrongToolForBlock(Material.SHEARS, Material.WHITE_WOOL));
        assertFalse(AutoBestToolManager.isWrongToolForBlock(Material.SHEARS, Material.COBWEB));
        assertFalse(AutoBestToolManager.isWrongToolForBlock(Material.DIAMOND_SHOVEL, Material.DIRT));
    }

    @Test
    void prefersDropSafetyAndFasterSpeedWithoutJitter() {
        // 能取得掉落物的工具優先於不能取得掉落物的工具
        assertTrue(AutoBestToolManager.isCandidateBetter(true, true, 4.0f, false, false, 12.0f));
        assertFalse(AutoBestToolManager.isCandidateBetter(false, false, 12.0f, true, true, 4.0f));

        // 同為可掉落時，速度必須明顯更快（> 0.05）才切換
        assertFalse(AutoBestToolManager.isCandidateBetter(true, false, 8.03f, true, false, 8.00f));
        assertTrue(AutoBestToolManager.isCandidateBetter(true, false, 9.50f, true, false, 8.00f));

        // 速度接近時，優先符合 MINEABLE_* 標籤的工具
        assertTrue(AutoBestToolManager.isCandidateBetter(true, true, 8.00f, true, false, 8.02f));
        assertFalse(AutoBestToolManager.isCandidateBetter(true, false, 8.02f, true, true, 8.00f));
    }
}
