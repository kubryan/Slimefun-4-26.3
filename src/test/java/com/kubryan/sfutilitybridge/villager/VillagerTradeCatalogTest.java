package com.kubryan.sfutilitybridge.villager;

import org.bukkit.Material;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class VillagerTradeCatalogTest {

    @Test
    void resolveEnchantKeySupportsTraditionalChineseAliasesAndMinecraftPrefix() {
        assertEquals("mending", VillagerTradeCatalog.resolveEnchantKey("經驗修補"));
        assertEquals("mending", VillagerTradeCatalog.resolveEnchantKey("修補"));
        assertEquals("mending", VillagerTradeCatalog.resolveEnchantKey("minecraft:mending"));
        assertEquals("silk_touch", VillagerTradeCatalog.resolveEnchantKey("絲綢之觸"));
        assertEquals("silk_touch", VillagerTradeCatalog.resolveEnchantKey("精準採集"));
        assertEquals("silk_touch", VillagerTradeCatalog.resolveEnchantKey("silktouch"));
        assertEquals("feather_falling", VillagerTradeCatalog.resolveEnchantKey("feather-falling"));
        assertEquals("feather_falling", VillagerTradeCatalog.resolveEnchantKey("摔落保護"));
        assertNull(VillagerTradeCatalog.resolveEnchantKey("不存在的附魔"));
        assertNull(VillagerTradeCatalog.resolveEnchantKey("   "));
    }

    @Test
    void parseProtectedRulesHandlesMinLevelsAndDeduplication() {
        List<VillagerTradeCatalog.ProtectedRule> rules = VillagerTradeCatalog.parseProtectedRules(List.of(
                "mending",
                "unbreaking:3",
                "efficiency:5",
                "經驗修補", // duplicate of mending:1
                "unknown_enchant:2",
                "fortune:abc" // invalid level defaults to 1
        ));

        assertEquals(4, rules.size());
        assertEquals(new VillagerTradeCatalog.ProtectedRule("mending", 1), rules.get(0));
        assertEquals(new VillagerTradeCatalog.ProtectedRule("unbreaking", 3), rules.get(1));
        assertEquals(new VillagerTradeCatalog.ProtectedRule("efficiency", 5), rules.get(2));
        assertEquals(new VillagerTradeCatalog.ProtectedRule("fortune", 1), rules.get(3));

        assertTrue(rules.get(1).matches("unbreaking", 3));
        assertFalse(rules.get(1).matches("unbreaking", 2));
        assertEquals("耐久 III+", rules.get(1).displayLabel());
        assertEquals("經驗修補", rules.get(0).displayLabel());
    }

    @Test
    void matchOffersRawRespectsBuiltinThresholdsAndPersonalTargetsWithoutPriceCap() {
        List<VillagerTradeCatalog.ProtectedRule> builtins =
                VillagerTradeCatalog.parseProtectedRules(VillagerTradeCatalog.defaultProtectedRuleStrings());
        Set<String> personal = Set.of("feather_falling", "lure");

        List<Map.Entry<Map<String, Integer>, Integer>> offers = List.of(
                // 耐久 II 不應觸發內建（門檻 III）
                Map.entry(Map.of("unbreaking", 2), 18),
                // 耐久 III 應觸發內建珍稀
                Map.entry(Map.of("unbreaking", 3), 32),
                // 經驗修補 64 綠寶石（高價也必須命中，因無價格上限）
                Map.entry(Map.of("mending", 1), 64),
                // 個人關注：摔落保護 I（任意等級、任意價格皆須命中）
                Map.entry(Map.of("feather_falling", 1), 45)
        );

        List<VillagerTradeCatalog.MatchedOffer> hits =
                VillagerTradeCatalog.matchOffersRaw(offers, builtins, personal);

        assertEquals(3, hits.size());
        assertEquals("unbreaking", hits.get(0).enchantKey());
        assertEquals(3, hits.get(0).level());
        assertFalse(hits.get(0).personalTarget());
        assertEquals("耐久 III (32 綠寶石)", hits.get(0).detailLabel());

        assertEquals("mending", hits.get(1).enchantKey());
        assertEquals("經驗修補", hits.get(1).shortLabel());
        assertEquals("經驗修補 (64 綠寶石)", hits.get(1).detailLabel());

        assertEquals("feather_falling", hits.get(2).enchantKey());
        assertEquals(1, hits.get(2).level());
        assertTrue(hits.get(2).personalTarget());
        assertEquals("摔落保護 I (45 綠寶石)", hits.get(2).detailLabel());
    }

    @Test
    void personalTargetsSerializationCapsAndDeduplicates() {
        String raw = "經驗修補, mending, unbreaking, efficiency, fortune, silk_touch, sharpness";
        List<String> list = VillagerTradeCatalog.deserializePersonalTargets(raw, 5);
        assertEquals(List.of("mending", "unbreaking", "efficiency", "fortune", "silk_touch"), list);

        String serialized = VillagerTradeCatalog.serializePersonalTargets(list);
        assertEquals("mending,unbreaking,efficiency,fortune,silk_touch", serialized);
    }

    @Test
    void professionFormattingAndExpectedJobSitesCoverKeyProfessions() {
        assertEquals("圖書管理員", VillagerTradeCatalog.formatProfessionKey("librarian"));
        assertEquals("圖書管理員", VillagerTradeCatalog.formatProfessionKey("minecraft:librarian"));
        assertEquals(Set.of(Material.LECTERN), VillagerTradeCatalog.expectedJobSitesByKey("librarian"));

        assertEquals("皮匠", VillagerTradeCatalog.formatProfessionKey("leatherworker"));
        assertTrue(VillagerTradeCatalog.expectedJobSitesByKey("leatherworker")
                .containsAll(Set.of(Material.CAULDRON, Material.WATER_CAULDRON)));

        assertEquals("盔甲匠", VillagerTradeCatalog.formatProfessionKey("armorer"));
        assertEquals(Set.of(Material.BLAST_FURNACE), VillagerTradeCatalog.expectedJobSitesByKey("armorer"));

        assertTrue(VillagerTradeCatalog.expectedJobSitesByKey("none").isEmpty());
        assertTrue(VillagerTradeCatalog.expectedJobSitesByKey("nitwit").isEmpty());
    }
}
