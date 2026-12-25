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
