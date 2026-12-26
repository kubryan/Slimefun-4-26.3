package com.kubryan.sfutilitybridge.slimefun;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RecipeEquivalenceTest {

    @Test
    void defaultGroupsOnlyAllowTrulyEquivalentCopperIngotAndBlockSyntheticBypass() {
        Map<String, Set<String>> lookup = RecipeEquivalenceManager.buildLookup(RecipeEquivalenceManager.defaultGroups());

        // 雙向相容：原版銅錠 ↔ 黏液銅錠
        assertTrue(RecipeEquivalenceManager.areTokensEquivalent("VANILLA:COPPER_INGOT", "SF:COPPER_INGOT", lookup));
        assertTrue(RecipeEquivalenceManager.areTokensEquivalent("SF:COPPER_INGOT", "VANILLA:COPPER_INGOT", lookup));

        // 人造鑽石／人造綠寶石／人造界伏殼前置產線與 Lore 用途不等價，預設嚴格禁止互通
        assertFalse(RecipeEquivalenceManager.areTokensEquivalent("VANILLA:DIAMOND", "SF:SYNTHETIC_DIAMOND", lookup));
        assertFalse(RecipeEquivalenceManager.areTokensEquivalent("VANILLA:EMERALD", "SF:SYNTHETIC_EMERALD", lookup));
        assertFalse(RecipeEquivalenceManager.areTokensEquivalent("VANILLA:SHULKER_SHELL", "SF:SYNTHETIC_SHULKER_SHELL", lookup));

        // 其他跨材料絕不誤配
        assertFalse(RecipeEquivalenceManager.areTokensEquivalent("VANILLA:COPPER_INGOT", "VANILLA:IRON_INGOT", lookup));
        assertFalse(RecipeEquivalenceManager.areTokensEquivalent("VANILLA:GOLD_INGOT", "SF:GOLD_24K", lookup));
        assertFalse(RecipeEquivalenceManager.areTokensEquivalent(null, "SF:COPPER_INGOT", lookup));

        // ExoticGarden ↔ Gastronomicon ↔ Slimefun 共通基礎食材等價（可由 include-culinary-defaults 切換）
        assertTrue(RecipeEquivalenceManager.areTokensEquivalent("SF:SALT", "SF:GN_SALT", lookup));
        assertTrue(RecipeEquivalenceManager.areTokensEquivalent("SF:WHEAT_FLOUR", "SF:GN_FLOUR", lookup));
        assertTrue(RecipeEquivalenceManager.areTokensEquivalent("SF:CHEESE", "SF:GN_CHEESE", lookup));
        assertTrue(RecipeEquivalenceManager.areTokensEquivalent("SF:TOMATO", "SF:GN_TOMATO", lookup));
        assertFalse(RecipeEquivalenceManager.areTokensEquivalent("SF:TOMATO", "SF:ONION", lookup));

        // 關閉美食預設時僅剩銅錠等價
        Map<String, Set<String>> minimal = RecipeEquivalenceManager.buildLookup(RecipeEquivalenceManager.defaultGroups(false));
        assertTrue(RecipeEquivalenceManager.areTokensEquivalent("VANILLA:COPPER_INGOT", "SF:COPPER_INGOT", minimal));
        assertFalse(RecipeEquivalenceManager.areTokensEquivalent("SF:TOMATO", "SF:GN_TOMATO", minimal));
    }

    @Test
    void identifiesAddonShapedMultiblockMachinesAccurately() {
        // 擴充有形多方塊機器（ExoticGarden 廚房、Gastronomicon 料理工作台、無盡工作台）
        assertTrue(RecipeEquivalenceManager.isShapedMachineDescriptor("KITCHEN", "io.github.thebusybiscuit.exoticgarden.items.Kitchen", false));
        assertTrue(RecipeEquivalenceManager.isShapedMachineDescriptor("GN_CULINARY_WORKBENCH", "io.github.schntgaispock.gastronomicon.CulinaryWorkbench", false));
        assertTrue(RecipeEquivalenceManager.isShapedMachineDescriptor("INFINITY_FORGE", "io.github.mooy1.infinityexpansion.InfinityForge", false));

        // 無形／單格多方塊（冶煉爐、壓縮機、研磨機、榨汁機）維持無形
        assertFalse(RecipeEquivalenceManager.isShapedMachineDescriptor("SMELTERY", "io.github.thebusybiscuit.slimefun4.implementation.items.multiblocks.Smeltery", false));
        assertFalse(RecipeEquivalenceManager.isShapedMachineDescriptor("COMPRESSOR", "io.github.thebusybiscuit.slimefun4.implementation.items.multiblocks.Compressor", false));
        assertFalse(RecipeEquivalenceManager.isShapedMachineDescriptor("JUICER", "io.github.thebusybiscuit.slimefun4.implementation.items.multiblocks.Juicer", false));
    }

    @Test
    void tokenNormalizationValidatesPrefixStrictly() {
        assertEquals("VANILLA:COPPER_INGOT", RecipeEquivalenceManager.normalizeToken("  vanilla:copper_ingot "));
        assertEquals("SF:COPPER_INGOT", RecipeEquivalenceManager.normalizeToken("sf:copper_ingot"));
        assertNull(RecipeEquivalenceManager.normalizeToken("COPPER_INGOT"));
        assertNull(RecipeEquivalenceManager.normalizeToken(""));
        assertNull(RecipeEquivalenceManager.normalizeToken(null));
    }
}
