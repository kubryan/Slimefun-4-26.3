package com.kubryan.sfutilitybridge.affix;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class AffixSalvageTest {

    @Test
    void mapsRaritiesToSimplifiedThreeTierEssencesAndYields() {
        assertEquals(AffixEssenceTier.LOW, AffixEssenceTier.forRarity(AffixRarity.COMMON));
        assertEquals(AffixEssenceTier.LOW, AffixEssenceTier.forRarity(AffixRarity.UNCOMMON));
        assertEquals(AffixEssenceTier.MID, AffixEssenceTier.forRarity(AffixRarity.RARE));
        assertEquals(AffixEssenceTier.MID, AffixEssenceTier.forRarity(AffixRarity.EPIC));
        assertEquals(AffixEssenceTier.HIGH, AffixEssenceTier.forRarity(AffixRarity.MYTHIC));

        assertEquals(1, AffixEssenceTier.defaultYieldForRarity(AffixRarity.COMMON));
        assertEquals(2, AffixEssenceTier.defaultYieldForRarity(AffixRarity.UNCOMMON));
        assertEquals(1, AffixEssenceTier.defaultYieldForRarity(AffixRarity.RARE));
        assertEquals(2, AffixEssenceTier.defaultYieldForRarity(AffixRarity.EPIC));
        assertEquals(1, AffixEssenceTier.defaultYieldForRarity(AffixRarity.MYTHIC));

        assertEquals(AffixEssenceTier.MID, AffixEssenceTier.LOW.nextTier());
        assertEquals(AffixEssenceTier.HIGH, AffixEssenceTier.MID.nextTier());
        assertNull(AffixEssenceTier.HIGH.nextTier());
        assertEquals(4, AffixEssenceTier.UPGRADE_RATIO);
    }

    @Test
    void defaultAffixConfigUsesApproachableReforgeCurve() {
        AffixConfig cfg = new AffixConfig();
        assertTrue(cfg.isSalvageEnabled());

        // 檔位 1 保留純青金石＋經驗讓原版裝可直接起步
        assertNull(cfg.getReforgeEssenceTier(0));
        assertEquals(0, cfg.getReforgeEssenceCost(0));

        // 檔位 2 需 2 凡品碎屑，檔位 3 需 2 秘法結晶
        assertEquals(AffixEssenceTier.LOW, cfg.getReforgeEssenceTier(1));
        assertEquals(2, cfg.getReforgeEssenceCost(1));
        assertEquals(AffixEssenceTier.MID, cfg.getReforgeEssenceTier(2));
        assertEquals(2, cfg.getReforgeEssenceCost(2));

        assertNull(AffixEssenceTier.fromId("none"));
        assertEquals(AffixEssenceTier.MID, AffixEssenceTier.fromId("mid"));
    }

    @Test
    void computesAffixSourceChancesAndCraftWhitelistCorrectly() {
        assertEquals(0.20, AffixSourceListener.computeEnchantAwakenChance(15, 0.0, 0.20, 0.50), 1e-6);
        assertEquals(0.50, AffixSourceListener.computeEnchantAwakenChance(50, 100.0, 0.20, 0.50), 1e-6);
        assertEquals(0.35, AffixSourceListener.computeEnchantAwakenChance(50, 0.0, 0.20, 0.50), 1e-6);

        assertEquals(0.05, AffixSourceListener.computeMobEssenceDropChance(0.05, 0), 1e-6);
        assertEquals(0.08, AffixSourceListener.computeMobEssenceDropChance(0.05, 3), 1e-6);
        assertEquals(0.25, AffixSourceListener.computeMobEssenceDropChance(0.20, 10), 1e-6);

        assertTrue(AffixSourceListener.isCraftAwakenMaterial("IRON_SWORD"));
        assertTrue(AffixSourceListener.isCraftAwakenMaterial("DIAMOND_CHESTPLATE"));
        assertTrue(AffixSourceListener.isCraftAwakenMaterial("NETHERITE_PICKAXE"));
        assertTrue(AffixSourceListener.isCraftAwakenMaterial("BOW"));
        assertTrue(AffixSourceListener.isCraftAwakenMaterial("SHIELD"));
        assertFalse(AffixSourceListener.isCraftAwakenMaterial("WOODEN_SWORD"));
        assertFalse(AffixSourceListener.isCraftAwakenMaterial("STONE_PICKAXE"));
        assertFalse(AffixSourceListener.isCraftAwakenMaterial("OAK_PLANKS"));
    }

    @Test
    void mapsRarityVisualColorsAndLootBeams() {
        assertFalse(AffixRarity.COMMON.hasLootBeam());
        assertFalse(AffixRarity.UNCOMMON.hasLootBeam());
        assertTrue(AffixRarity.RARE.hasLootBeam());
        assertTrue(AffixRarity.EPIC.hasLootBeam());
        assertTrue(AffixRarity.MYTHIC.hasLootBeam());

        assertTrue(AffixRarity.MYTHIC.getBeamHeight() > AffixRarity.EPIC.getBeamHeight());
        assertTrue(AffixRarity.EPIC.getBeamHeight() > AffixRarity.RARE.getBeamHeight());
        assertEquals(net.kyori.adventure.text.format.NamedTextColor.GOLD, AffixRarity.MYTHIC.toAdventureColor());
        assertEquals(net.kyori.adventure.text.format.NamedTextColor.DARK_PURPLE, AffixRarity.EPIC.toAdventureColor());
    }

    @Test
    void usesUniqueSlotScopedModifierKeysAndDetectsLegacyKeys() {
        String headKey = AffixAttributeManager.buildModifierKeyName(org.bukkit.inventory.EquipmentSlotGroup.HEAD, AffixType.VITALITY);
        String chestKey = AffixAttributeManager.buildModifierKeyName(org.bukkit.inventory.EquipmentSlotGroup.CHEST, AffixType.VITALITY);
        String legsKey = AffixAttributeManager.buildModifierKeyName(org.bukkit.inventory.EquipmentSlotGroup.LEGS, AffixType.VITALITY);
        String feetKey = AffixAttributeManager.buildModifierKeyName(org.bukkit.inventory.EquipmentSlotGroup.FEET, AffixType.VITALITY);

        assertNotEquals(headKey, chestKey);
        assertNotEquals(chestKey, legsKey);
        assertNotEquals(legsKey, feetKey);
        assertTrue(headKey.startsWith("sfu_affix_head_"));
        assertTrue(feetKey.startsWith("sfu_affix_feet_"));

        assertTrue(AffixAttributeManager.isLegacyUnslottedKey("sfu_affix_vitality"));
        assertTrue(AffixAttributeManager.isLegacyUnslottedKey("sfu_affix_ironclad"));
        assertFalse(AffixAttributeManager.isLegacyUnslottedKey(headKey));
        assertFalse(AffixAttributeManager.isLegacyUnslottedKey(feetKey));
        assertFalse(AffixAttributeManager.isLegacyUnslottedKey("vanilla_something"));
    }
}
