package com.kubryan.sfutilitybridge.affix;

import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class AffixCalculationTest {

    @Test
    void everyEquipCategoryHasAtLeastFiveEligibleAffixes() {
        assertTrue(AffixType.getEligibleTypes(EquipCategory.MELEE, Material.DIAMOND_SWORD).size() >= 5);
        assertTrue(AffixType.getEligibleTypes(EquipCategory.RANGED, Material.BOW).size() >= 5);
        assertTrue(AffixType.getEligibleTypes(EquipCategory.ARMOR, Material.DIAMOND_BOOTS).size() >= 5);
        assertTrue(AffixType.getEligibleTypes(EquipCategory.TOOL, Material.DIAMOND_PICKAXE).size() >= 5);
        assertTrue(AffixType.getEligibleTypes(EquipCategory.SHIELD, Material.SHIELD).size() >= 5);
    }

    @Test
    void strideAffixIsRestrictedToBootsOnly() {
        assertTrue(AffixType.STRIDE.supports(EquipCategory.ARMOR, Material.NETHERITE_BOOTS));
        assertFalse(AffixType.STRIDE.supports(EquipCategory.ARMOR, Material.NETHERITE_HELMET));
        assertFalse(AffixType.STRIDE.supports(EquipCategory.ARMOR, Material.NETHERITE_CHESTPLATE));
    }

    @Test
    void deterministicSeedProducesIdenticalPreviewAndRespectsCaps() {
        AffixConfig config = new AffixConfig();
        long seed = 123456789L;
        AffixData first = AffixItemCodec.rollDeterministic(
                seed, EquipCategory.MELEE, Material.DIAMOND_SWORD, config, 1.8, 1
        );
        AffixData second = AffixItemCodec.rollDeterministic(
                seed, EquipCategory.MELEE, Material.DIAMOND_SWORD, config, 1.8, 1
        );
        assertEquals(first, second);
        assertFalse(first.rolls().isEmpty());
        for (AffixRoll r : first.rolls()) {
            assertTrue(r.value() <= config.getCap(r.type().getCapKey(), Double.MAX_VALUE));
        }
    }

    @Test
    void affixLoreLinesStayWithinSixLinesEvenAtMythicWithThreeSockets() {
        AffixData data = new AffixData(
                AffixRarity.MYTHIC,
                List.of(
                        new AffixRoll(AffixType.SHARP, 3.5),
                        new AffixRoll(AffixType.CRIT_CHANCE, 12.0),
                        new AffixRoll(AffixType.LIFESTEAL, 6.0)
                ),
                3,
                List.of(
                        new AffixData.SocketedGem(GemType.RUBY, GemPurity.PERFECT),
                        new AffixData.SocketedGem(GemType.SAPPHIRE, GemPurity.FLAWLESS)
                )
        );
        List<Component> lines = AffixItemCodec.renderAffixLoreLines(data, EquipCategory.MELEE, 0.45);
        assertTrue(lines.size() <= 6, "詞綴 Lore 不得超過 6 行，實際：" + lines.size());
        assertEquals(5, lines.size());
    }

    @Test
    void gemPurityUpgradeChainAndFixedValuesAreDeterministic() {
        assertEquals(GemPurity.FLAWED, GemPurity.CRACKED.nextTier());
        assertEquals(GemPurity.NORMAL, GemPurity.FLAWED.nextTier());
        assertEquals(GemPurity.FLAWLESS, GemPurity.NORMAL.nextTier());
        assertEquals(GemPurity.PERFECT, GemPurity.FLAWLESS.nextTier());
        assertNull(GemPurity.PERFECT.nextTier());

        double v1 = GemType.RUBY.computeValue(EquipCategory.MELEE, GemPurity.NORMAL, 0.45);
        double v2 = GemType.RUBY.computeValue(EquipCategory.MELEE, GemPurity.NORMAL, 0.45);
        assertEquals(v1, v2);
        assertTrue(v1 > 0.0);
    }
}
