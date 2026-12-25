package com.kubryan.sfutilitybridge.gourmet;

import org.bukkit.Material;
import org.junit.jupiter.api.Test;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class GourmetCodexTest {

    private GourmetCodexConfig sampleConfig(Set<String> excludes, List<GourmetCodexConfig.IncludeSpec> includes) {
        Map<GourmetSource, Boolean> sources = new EnumMap<>(GourmetSource.class);
        for (GourmetSource s : GourmetSource.values()) {
            sources.put(s, true);
        }
        return new GourmetCodexConfig(
                true, true, true, true, true,
                sources,
                excludes,
                includes,
                GourmetCodexConfig.defaultMilestones()
        );
    }

    @Test
    void deduplicatesByPriorityAndHidesUninstalledPlugins() {
        var candidates = List.of(
                new GourmetExternalBridge.Candidate(GourmetSource.SLIMEFUN, "FISH_SOUP", "舊分類魚湯", Material.MUSHROOM_STEW),
                new GourmetExternalBridge.Candidate(GourmetSource.FISHING, "FISH_SOUP", "鮮魚湯", Material.COOKED_SALMON),
                new GourmetExternalBridge.Candidate(GourmetSource.EXOTIC_GARDEN, "APPLE_PIE", "蘋果派", Material.PUMPKIN_PIE),
                new GourmetExternalBridge.Candidate(GourmetSource.GASTRONOMICON, "SUSHI_ROLL", "壽司捲", Material.DRIED_KELP),
                new GourmetExternalBridge.Candidate(GourmetSource.SLIMEFUN, "BEEF_JERKY", "牛肉乾", Material.COOKED_BEEF)
        );
        // 僅安裝 ExoticGarden，未安裝 Gastronomicon
        var catalog = GourmetExternalBridge.buildCatalog(
                candidates,
                sampleConfig(Set.of(), List.of()),
                Set.of("ExoticGarden")
        );

        assertEquals(3, catalog.size());
        assertTrue(catalog.containsKey("FISHING:FISH_SOUP"));
        assertFalse(catalog.containsKey("SLIMEFUN:FISH_SOUP"));
        assertTrue(catalog.containsKey("EXOTIC_GARDEN:APPLE_PIE"));
        assertFalse(catalog.containsKey("GASTRONOMICON:SUSHI_ROLL"));
        assertTrue(catalog.containsKey("SLIMEFUN:BEEF_JERKY"));
    }

    @Test
    void appliesExcludeIdsAndIncludeEntries() {
        var candidates = List.of(
                new GourmetExternalBridge.Candidate(GourmetSource.SLIMEFUN, "BEEF_JERKY", "牛肉乾", Material.COOKED_BEEF),
                new GourmetExternalBridge.Candidate(GourmetSource.SLIMEFUN, "SKIP_ME", "排除物", Material.COOKIE)
        );
        var includes = List.of(
                new GourmetCodexConfig.IncludeSpec("OOLONG_TEA", GourmetSource.BREWERY_MENU, "手工烏龍茶", Material.POTION),
                new GourmetCodexConfig.IncludeSpec("CUSTOM_FISH", GourmetSource.FISHING, "特製魚料理", Material.COOKED_COD)
        );
        var catalog = GourmetExternalBridge.buildCatalog(
                candidates,
                sampleConfig(Set.of("SKIP_ME"), includes),
                Set.of("BreweryMenu")
        );

        assertEquals(3, catalog.size());
        assertTrue(catalog.containsKey("SLIMEFUN:BEEF_JERKY"));
        assertFalse(catalog.containsKey("SLIMEFUN:SKIP_ME"));
        assertTrue(catalog.containsKey("BREWERY_MENU:OOLONG_TEA"));
        assertTrue(catalog.containsKey("FISHING:CUSTOM_FISH"));
    }

    @Test
    void unlocksMilestoneTitlesWithoutRevokingExistingOnes() {
        var milestones = GourmetCodexConfig.defaultMilestones();
        // 10 道中吃 5 道 = 50% -> 應同時解鎖 taster(10%), foodie(25%), connoisseur(50%)
        var first = GourmetExternalBridge.computeNewlyUnlockedTitles(Set.of(), 5, 10, milestones);
        assertEquals(List.of("taster", "foodie", "connoisseur"),
                first.stream().map(GourmetCodexConfig.MilestoneTitle::id).toList());

        // 已解鎖 connoisseur 後即使比例降回 20%，不重複解鎖也不影響已存在清單
        var second = GourmetExternalBridge.computeNewlyUnlockedTitles(
                Set.of("taster", "foodie", "connoisseur"), 2, 10, milestones);
        assertTrue(second.isEmpty());

        // 100% -> 解鎖 critic(75%) 與 legend_gourmet(100%)
        var full = GourmetExternalBridge.computeNewlyUnlockedTitles(
                Set.of("taster", "foodie", "connoisseur"), 10, 10, milestones);
        assertEquals(List.of("critic", "legend_gourmet"),
                full.stream().map(GourmetCodexConfig.MilestoneTitle::id).toList());
    }
}
