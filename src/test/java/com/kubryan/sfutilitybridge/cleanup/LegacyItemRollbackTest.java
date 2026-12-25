package com.kubryan.sfutilitybridge.cleanup;

import com.kubryan.sfutilitybridge.lore.LoreSectionCoordinator;
import net.kyori.adventure.text.Component;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class LegacyItemRollbackTest {

    @Test
    void detectsLegacyModifierPrefixes() {
        assertTrue(LegacyItemRollbackService.isLegacyItemModifierKey("sfu_affix_head_vitality"));
        assertTrue(LegacyItemRollbackService.isLegacyItemModifierKey("sfu_affix_sharp"));
        assertFalse(LegacyItemRollbackService.isLegacyItemModifierKey("sfu_custom_other"));

        assertTrue(LegacyItemRollbackService.isLegacyPlayerModifierKey("sfu_accessory_slot1_hp"));
        assertTrue(LegacyItemRollbackService.isLegacyPlayerModifierKey("special_curse_heavy"));
        assertFalse(LegacyItemRollbackService.isLegacyPlayerModifierKey("generic.movement_speed"));

        assertTrue(LegacyItemRollbackService.isLegacyEntityModifierKey("sfu_elite_health"));
        assertFalse(LegacyItemRollbackService.isLegacyEntityModifierKey("minecraft:base"));
    }

    @Test
    void coversAllLegacyItemAndEntityPdcKeys() {
        assertTrue(LegacyItemRollbackService.LEGACY_ITEM_PDC_KEYS.contains("sfu_affix_rarity"));
        assertTrue(LegacyItemRollbackService.LEGACY_ITEM_PDC_KEYS.contains("sfu_affix_gems"));
        assertTrue(LegacyItemRollbackService.LEGACY_ITEM_PDC_KEYS.contains("sfu_gem_type"));
        assertTrue(LegacyItemRollbackService.LEGACY_ITEM_PDC_KEYS.contains("sfu_affix_essence"));
        assertTrue(LegacyItemRollbackService.LEGACY_ITEM_PDC_KEYS.contains("special_enchants"));
        assertTrue(LegacyItemRollbackService.LEGACY_ITEM_PDC_KEYS.contains("special_enchant_book"));
        assertTrue(LegacyItemRollbackService.LEGACY_ITEM_PDC_KEYS.contains("special_insured_broken"));
        assertTrue(LegacyItemRollbackService.LEGACY_ITEM_PDC_KEYS.contains("sfu_charm_effect"));

        assertTrue(LegacyItemRollbackService.LEGACY_ENTITY_PDC_KEYS.contains("sfu_elite_stars"));
        assertTrue(LegacyItemRollbackService.LEGACY_ENTITY_PDC_KEYS.contains("sfu_elite_affixes"));
        assertTrue(LegacyItemRollbackService.LEGACY_ENTITY_PDC_KEYS.contains("sfu_elite_minion"));
    }

    @Test
    void clampsOnlyLegacyApotheosisOverCapLevelsAndPreservesLuckyBlockEnchants() {
        // 舊 Apotheosis 突破區間（vanillaMax+1 ~ min(8, vanillaMax+2)）-> 降回原版上限
        assertEquals(4, LegacyItemRollbackService.clampEnchantLevel(5, 4));
        assertEquals(4, LegacyItemRollbackService.clampEnchantLevel(6, 4));
        assertEquals(5, LegacyItemRollbackService.clampEnchantLevel(6, 5));
        assertEquals(5, LegacyItemRollbackService.clampEnchantLevel(7, 5));
        assertEquals(3, LegacyItemRollbackService.clampEnchantLevel(4, 3));
        assertEquals(3, LegacyItemRollbackService.clampEnchantLevel(5, 3));

        // 超過舊 Apotheosis 區間（如 LuckyBlocks 時運 X / 鋒利 X / 保護 X）-> 保留不動
        assertEquals(10, LegacyItemRollbackService.clampEnchantLevel(10, 3));
        assertEquals(10, LegacyItemRollbackService.clampEnchantLevel(10, 5));
        assertEquals(7, LegacyItemRollbackService.clampEnchantLevel(7, 4));

        // 單級附魔與正常等級 -> 保留不動
        assertEquals(5, LegacyItemRollbackService.clampEnchantLevel(5, 5));
        assertEquals(3, LegacyItemRollbackService.clampEnchantLevel(3, 5));
        assertEquals(1, LegacyItemRollbackService.clampEnchantLevel(1, 1));
        assertEquals(2, LegacyItemRollbackService.clampEnchantLevel(2, 1));
    }

    @Test
    void stripsAffixAndSpecialEnchantLoreWhilePreservingNativeLines() {
        List<Component> original = List.of(
                Component.text("✦ 熔岩行者").insertion(LoreSectionCoordinator.SPECIAL_ENCHANT_INSERTION),
                Component.text("原版或 Slimefun 說明行"),
                Component.text("✦ 詞綴品質：史詩").insertion(LoreSectionCoordinator.AFFIX_INSERTION),
                Component.text("• 致命一擊 +12%").insertion(LoreSectionCoordinator.AFFIX_INSERTION),
                Component.text("飽食度：4 / 飽和度：2.4").insertion(LoreSectionCoordinator.FOOD_INSERTION)
        );
        List<Component> afterAffix = LoreSectionCoordinator.rebuildLoreList(
                original, LoreSectionCoordinator.Section.AFFIX, List.of());
        List<Component> afterBoth = LoreSectionCoordinator.rebuildLoreList(
                afterAffix, LoreSectionCoordinator.Section.SPECIAL_ENCHANT, List.of());

        assertEquals(2, afterBoth.size());
        assertEquals("原版或 Slimefun 說明行",
                net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer.plainText().serialize(afterBoth.get(0)));
        assertEquals("飽食度：4 / 飽和度：2.4",
                net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer.plainText().serialize(afterBoth.get(1)));
    }

    @Test
    void identifiesObsoleteGemModelsPdcAndUnmarkedLoreLines() {
        assertTrue(LegacyItemRollbackService.isLegacyGemItemModel("sfutilitybridge", "gem/gem_ruby"));
        assertTrue(LegacyItemRollbackService.isLegacyGemItemModel("sfutilitybridge", "gem/gem_dust"));
        assertFalse(LegacyItemRollbackService.isLegacyGemItemModel("minecraft", "gem/gem_ruby"));
        assertFalse(LegacyItemRollbackService.isLegacyGemItemModel("sfutilitybridge", "fish/carp"));

        assertTrue(LegacyItemRollbackService.isObsoleteStandalonePdcKey("sfu_gem_type"));
        assertTrue(LegacyItemRollbackService.isObsoleteStandalonePdcKey("sfu_gem_dust"));
        assertTrue(LegacyItemRollbackService.isObsoleteStandalonePdcKey("sfu_affix_essence"));
        assertTrue(LegacyItemRollbackService.isObsoleteStandalonePdcKey("special_enchant_book"));
        assertFalse(LegacyItemRollbackService.isObsoleteStandalonePdcKey("sfu_charm_effect")); // 護符保留 Slimefun 本體

        assertTrue(LegacyItemRollbackService.isUnmarkedAffixLoreLine("寶石槽：[◦空槽]"));
        assertTrue(LegacyItemRollbackService.isUnmarkedAffixLoreLine("寶石槽：[◇空槽]"));
        assertTrue(LegacyItemRollbackService.isUnmarkedAffixLoreLine("✦ 詞綴品質：精良"));
        assertFalse(LegacyItemRollbackService.isUnmarkedAffixLoreLine("普通說明文字"));

        List<Component> unmarkedBowLore = List.of(
                Component.text("普通說明文字"),
                Component.text("✦ 詞綴品質：精良"),
                Component.text("▪ 致命一擊 +3.9% 爆擊機率"),
                Component.text("寶石槽：[◇空槽]"),
                Component.text("▪ 保留非詞綴區塊的條列")
        );
        List<Component> stripped = LegacyItemRollbackService.stripUnmarkedAffixLoreLines(unmarkedBowLore);
        assertNotNull(stripped);
        assertEquals(2, stripped.size());
        var plain = net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer.plainText();
        assertEquals("普通說明文字", plain.serialize(stripped.get(0)));
        assertEquals("▪ 保留非詞綴區塊的條列", plain.serialize(stripped.get(1)));
        assertNull(LegacyItemRollbackService.stripUnmarkedAffixLoreLines(List.of(Component.text("▪ 普通條列"))));
    }
}
