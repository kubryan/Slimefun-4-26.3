package com.kubryan.sfutilitybridge.durability;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class DurabilityGuardPolicyTest {

    @Test
    void computesSafeMultiBlockThresholdsForExplosiveAndAddonTools() {
        // 原版單格工具：維持 1 點門檻
        assertEquals(1, DurabilityGuardPolicy.computeSafeBlockThreshold(null, null, false, false));

        // Slimefun 爆炸鎬／爆炸鏟 & FluffyMachines 升級爆炸鎬：3×3×3 最多一次扣 27 點
        assertEquals(27, DurabilityGuardPolicy.computeSafeBlockThreshold(
                "EXPLOSIVE_PICKAXE",
                "io.github.thebusybiscuit.slimefun4.implementation.items.tools.ExplosivePickaxe",
                true,
                true
        ));
        assertEquals(27, DurabilityGuardPolicy.computeSafeBlockThreshold(
                "UPGRADED_EXPLOSIVE_PICKAXE",
                "io.ncbpfluffybear.fluffymachines.items.tools.UpgradedExplosivePickaxe",
                true,
                false
        ));
        // 即使第三方擴充自訂 ID 與類別名，只要繼承 ExplosiveTool 亦必得 27 點門檻
        assertEquals(27, DurabilityGuardPolicy.computeSafeBlockThreshold(
                "CUSTOM_MINER",
                "com.addon.CustomMiner",
                true,
                true
        ));

        // 伐木斧／礦脈鎬：16 點安全門檻
        assertEquals(16, DurabilityGuardPolicy.computeSafeBlockThreshold(
                "LUMBER_AXE",
                "io.github.thebusybiscuit.slimefun4.implementation.items.tools.LumberAxe",
                true,
                false
        ));
        assertEquals(16, DurabilityGuardPolicy.computeSafeBlockThreshold(
                "PICKAXE_OF_VEIN_MINING",
                "io.github.thebusybiscuit.slimefun4.implementation.items.tools.PickaxeOfVeinMining",
                true,
                false
        ));

        // 3×3 槌／萬用工具：10 點安全門檻
        assertEquals(10, DurabilityGuardPolicy.computeSafeBlockThreshold("HAMMER", "com.example.Hammer", true, false));
        assertEquals(10, DurabilityGuardPolicy.computeSafeBlockThreshold("PAXEL", "com.example.Paxel", true, false));

        // 其他 Slimefun DamageableItem 工具：至少 2 點防雙重扣耐
        assertEquals(2, DurabilityGuardPolicy.computeSafeBlockThreshold("SMELTERS_PICKAXE", "com.example.SmeltersPickaxe", true, false));
    }

    @Test
    void blocksExplosiveEventWheneverRemainingCannotSurviveAdditionalBlocks() {
        // 剩 27 點但本次炸 1 + 26 = 27 格 -> 剛好會爆裝 -> 必須攔截！
        assertTrue(DurabilityGuardPolicy.shouldBlockExplosion(27, 26));
        // 剩 28 點炸 27 格 -> 至少留 1 點 -> 安全放行
        assertFalse(DurabilityGuardPolicy.shouldBlockExplosion(28, 26));
        // 5×5×5 擴充大爆炸（124 額外格），即使剩 100 點耐久也必須攔截！
        assertTrue(DurabilityGuardPolicy.shouldBlockExplosion(100, 124));
    }

    @Test
    void warnsWhenRemainingHitsSafeThresholdOrPercent() {
        // 爆炸鎬總耐 1561、10% = 156、安全門檻 27
        assertTrue(DurabilityGuardPolicy.shouldWarnLowDurability(27, 1561, 10, 27));
        assertTrue(DurabilityGuardPolicy.shouldWarnLowDurability(150, 1561, 10, 27));
        assertFalse(DurabilityGuardPolicy.shouldWarnLowDurability(300, 1561, 10, 27));
        // 即使低總耐工具（250），掉到 27 以下也立即觸發警告
        assertTrue(DurabilityGuardPolicy.shouldWarnLowDurability(25, 250, 5, 27));
    }
}
