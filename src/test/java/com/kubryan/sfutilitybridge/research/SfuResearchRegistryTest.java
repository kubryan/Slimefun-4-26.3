package com.kubryan.sfutilitybridge.research;

import com.kubryan.sfutilitybridge.accessory.AccessoryType;
import com.kubryan.sfutilitybridge.fishing.FishingSlimefunRegistry;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class SfuResearchRegistryTest {

    @Test
    void defaultSpecsHaveUniqueIdsKeysAndLightweightCostRange() {
        List<SfuResearchRegistry.ResearchSpec> specs = SfuResearchRegistry.defaultSpecs();
        assertEquals(15, specs.size());

        Set<Integer> seenIds = new HashSet<>();
        Set<String> seenKeys = new HashSet<>();
        Set<String> seenItems = new HashSet<>();

        for (SfuResearchRegistry.ResearchSpec spec : specs) {
            assertTrue(seenIds.add(spec.researchId()), "重複研究 ID: " + spec.researchId());
            assertTrue(spec.researchId() >= 850001 && spec.researchId() <= 850099,
                    "研究 ID 應落在 SFU 專屬區段: " + spec.researchId());
            assertTrue(seenKeys.add(spec.configKey()), "重複設定鍵: " + spec.configKey());
            assertTrue(spec.defaultCost() >= 10 && spec.defaultCost() <= 35,
                    "輕量體驗向消耗應介於 10..35 級: " + spec.configKey());
            assertFalse(spec.itemIds().isEmpty(), "研究至少應涵蓋 1 件物品: " + spec.configKey());
            for (String itemId : spec.itemIds()) {
                assertTrue(seenItems.add(itemId), "同一物品不應重複綁定多個研究: " + itemId);
            }
        }

        // 確認不可合成探索寶物與基礎魚鱗／魚油／稀有魚餌皆維持免研究
        for (AccessoryType relic : AccessoryType.explorationRelics()) {
            assertFalse(seenItems.contains(relic.getSlimefunId()), "探索寶物應免研究: " + relic.getSlimefunId());
        }
        assertFalse(seenItems.contains(FishingSlimefunRegistry.FISH_SCALES_ID));
        assertFalse(seenItems.contains(FishingSlimefunRegistry.FISH_OIL_ID));
        assertFalse(seenItems.contains(FishingSlimefunRegistry.BAIT_RARE_ID));
    }
}
