package com.kubryan.sfutilitybridge.mining;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class SlimefunToolCompatPolicyTest {

    @Test
    void excludesCoreAndAddonSpecialPickaxesFromVeinMiner() {
        // Slimefun 原生特殊鎬
        assertTrue(SlimefunToolCompatPolicy.shouldExcludePickaxeFromVeinMiner("PICKAXE_OF_VEIN_MINING", "Slimefun", "io.github.PickaxeOfVeinMining", false));
        assertTrue(SlimefunToolCompatPolicy.shouldExcludePickaxeFromVeinMiner("EXPLOSIVE_PICKAXE", "Slimefun", "io.github.ExplosivePickaxe", true));
        assertTrue(SlimefunToolCompatPolicy.shouldExcludePickaxeFromVeinMiner("SMELTERS_PICKAXE", "Slimefun", "io.github.SmeltersPickaxe", false));

        // FluffyMachines / ExtraTools / InfinityExpansion / SlimeTinker 擴充神鎬
        assertTrue(SlimefunToolCompatPolicy.shouldExcludePickaxeFromVeinMiner("PAXEL", "FluffyMachines", "io.ncbpfluffybear.fluffymachines.items.tools.Paxel", false));
        assertTrue(SlimefunToolCompatPolicy.shouldExcludePickaxeFromVeinMiner("UPGRADED_EXPLOSIVE_PICKAXE", "FluffyMachines", "io.ncbpfluffybear.fluffymachines.items.tools.UpgradedExplosivePickaxe", true));
        assertTrue(SlimefunToolCompatPolicy.shouldExcludePickaxeFromVeinMiner("HAMMER", "ExtraTools", "me.sfiguz7.extratools.implementation.tools.Hammer", false));
        assertTrue(SlimefunToolCompatPolicy.shouldExcludePickaxeFromVeinMiner("INFINITY_PICKAXE", "InfinityExpansion", "io.github.mooy1.infinityexpansion.items.gear.InfinityTool", false));
        assertTrue(SlimefunToolCompatPolicy.shouldExcludePickaxeFromVeinMiner("WORLD_BREAKER", "InfinityExpansion", "io.github.mooy1.infinityexpansion.items.gear.WorldBreaker", false));
        assertTrue(SlimefunToolCompatPolicy.shouldExcludePickaxeFromVeinMiner("TINKER_PICKAXE", "SlimeTinker", "io.github.sefiraat.slimetinker.items.workstations.Pickaxe", false));

        // 一般原版或單純數值型 Slimefun 鎬仍允許連鎖挖礦
        assertFalse(SlimefunToolCompatPolicy.shouldExcludePickaxeFromVeinMiner(null, null, null, false));
        assertFalse(SlimefunToolCompatPolicy.shouldExcludePickaxeFromVeinMiner("DAMASCUS_PICKAXE", "ExtraGear", "com.example.SimplePickaxe", false));
    }

    @Test
    void excludesCoreAndAddonSpecialAxesFromTreeChop() {
        assertTrue(SlimefunToolCompatPolicy.shouldExcludeAxeFromTreeChop("LUMBER_AXE", "Slimefun", "io.github.LumberAxe", false));
        assertTrue(SlimefunToolCompatPolicy.shouldExcludeAxeFromTreeChop("UPGRADED_LUMBER_AXE", "FluffyMachines", "io.ncbpfluffybear.fluffymachines.items.tools.UpgradedLumberAxe", false));
        assertTrue(SlimefunToolCompatPolicy.shouldExcludeAxeFromTreeChop("PAXEL", "FluffyMachines", "io.ncbpfluffybear.fluffymachines.items.tools.Paxel", false));
        assertTrue(SlimefunToolCompatPolicy.shouldExcludeAxeFromTreeChop("INFINITY_AXE", "InfinityExpansion", "io.github.mooy1.infinityexpansion.items.gear.InfinityTool", false));
        assertTrue(SlimefunToolCompatPolicy.shouldExcludeAxeFromTreeChop("TINKER_AXE", "SlimeTinker", "io.github.sefiraat.slimetinker.items.Axe", false));

        assertFalse(SlimefunToolCompatPolicy.shouldExcludeAxeFromTreeChop(null, null, null, false));
        assertFalse(SlimefunToolCompatPolicy.shouldExcludeAxeFromTreeChop("BRONZE_AXE", "ExtraGear", "com.example.SimpleAxe", false));
    }

    @Test
    void detectsSlimyTreeTapsBlocksAccurately() {
        assertTrue(SlimefunToolCompatPolicy.isTreeTapBlock("RUBBER_TREE_TAP", "SlimyTreeTaps", "io.github.thebusybiscuit.slimytreetaps.TreeTap"));
        assertTrue(SlimefunToolCompatPolicy.isTreeTapBlock("TREE_TAP", "SomeAddon", "com.example.Tap"));
        assertTrue(SlimefunToolCompatPolicy.isTreeTapBlock("ELECTRIC_RESIN_EXTRACTOR", "SlimyTreeTaps", "io.github.slimytreetaps.ElectricExtractor"));
        assertFalse(SlimefunToolCompatPolicy.isTreeTapBlock("ELECTRIC_FURNACE", "Slimefun", "io.github.ElectricFurnace"));
        assertFalse(SlimefunToolCompatPolicy.isTreeTapBlock(null, null, null));
    }
}
