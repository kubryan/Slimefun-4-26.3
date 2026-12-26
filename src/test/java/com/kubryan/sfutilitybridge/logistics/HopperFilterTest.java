package com.kubryan.sfutilitybridge.logistics;

import com.kubryan.sfutilitybridge.logistics.HopperFilterData.FilterBlockKind;
import com.kubryan.sfutilitybridge.logistics.HopperFilterData.FilterMode;
import com.kubryan.sfutilitybridge.logistics.HopperFilterData.MatchMode;
import com.kubryan.sfutilitybridge.logistics.HopperFilterData.PasteCheckResult;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 漏斗／發射器／投擲器過濾純邏輯單元測試（規則真值表、推入切換、升級容量、黏貼板種類與容量檢查、Lore 縮寫）。
 */
class HopperFilterTest {

    @Test
    void whitelistAndBlacklistRulesHandleEmptyAndMatchedCases() {
        // Whitelist: only matched passes; empty list matches nothing -> blocks all
        assertTrue(HopperFilterData.evaluateRule(FilterMode.WHITELIST, true));
        assertFalse(HopperFilterData.evaluateRule(FilterMode.WHITELIST, false));

        // Blacklist: matched blocked; empty list matches nothing -> allows all
        assertFalse(HopperFilterData.evaluateRule(FilterMode.BLACKLIST, true));
        assertTrue(HopperFilterData.evaluateRule(FilterMode.BLACKLIST, false));

        assertEquals(FilterMode.BLACKLIST, FilterMode.WHITELIST.toggle());
        assertEquals(FilterMode.WHITELIST, FilterMode.BLACKLIST.toggle());
        assertEquals(FilterMode.BLACKLIST, HopperFilterData.createDefault().mode());
        assertEquals(FilterMode.WHITELIST, FilterMode.fromKey("WHITELIST"));
        assertEquals(FilterMode.BLACKLIST, FilterMode.fromKey("BLACKLIST"));
        assertEquals(FilterMode.BLACKLIST, FilterMode.fromKey(null));
    }

    @Test
    void moveFilteringRespectsInitiatorAndBlockPushToggle() {
        // Self pull (initiator == destination): ALWAYS filtered regardless of blockPush
        assertTrue(HopperFilterData.shouldFilterMove(true, true));
        assertTrue(HopperFilterData.shouldFilterMove(true, false));

        // Upstream push (initiator != destination): filtered only when blockPush == true
        assertTrue(HopperFilterData.shouldFilterMove(false, true));
        assertFalse(HopperFilterData.shouldFilterMove(false, false));
    }

    @Test
    void upgradeLevelsUnlock9To27SlotsAndCapAtLevel2() {
        assertEquals(9, HopperFilterData.unlockedSlotsForLevel(0));
        assertEquals(18, HopperFilterData.unlockedSlotsForLevel(1));
        assertEquals(27, HopperFilterData.unlockedSlotsForLevel(2));
        assertEquals(27, HopperFilterData.unlockedSlotsForLevel(99));
        assertEquals(9, HopperFilterData.unlockedSlotsForLevel(-3));

        assertTrue(HopperFilterData.canUpgrade(0));
        assertTrue(HopperFilterData.canUpgrade(1));
        assertFalse(HopperFilterData.canUpgrade(2));
    }

    @Test
    void clipboardEnforcesBlockKindAndCapacityLimit() {
        assertEquals(FilterBlockKind.HOPPER, FilterBlockKind.fromMaterialName("HOPPER"));
        assertEquals(FilterBlockKind.DISPENSER_DROPPER, FilterBlockKind.fromMaterialName("DISPENSER"));
        assertEquals(FilterBlockKind.DISPENSER_DROPPER, FilterBlockKind.fromMaterialName("DROPPER"));
        assertNull(FilterBlockKind.fromMaterialName("CHEST"));

        // Empty clipboard
        assertEquals(PasteCheckResult.EMPTY_CLIPBOARD,
                HopperFilterData.checkClipboardPaste(null, FilterBlockKind.HOPPER, 0, 9));

        // Cross-kind rejected
        assertEquals(PasteCheckResult.KIND_MISMATCH,
                HopperFilterData.checkClipboardPaste(FilterBlockKind.HOPPER, FilterBlockKind.DISPENSER_DROPPER, 3, 27));
        assertEquals(PasteCheckResult.KIND_MISMATCH,
                HopperFilterData.checkClipboardPaste(FilterBlockKind.DISPENSER_DROPPER, FilterBlockKind.HOPPER, 3, 27));

        // Insufficient slots rejected
        assertEquals(PasteCheckResult.INSUFFICIENT_SLOTS,
                HopperFilterData.checkClipboardPaste(FilterBlockKind.HOPPER, FilterBlockKind.HOPPER, 12, 9));

        // Exact fit or upgraded target allowed
        assertEquals(PasteCheckResult.OK,
                HopperFilterData.checkClipboardPaste(FilterBlockKind.HOPPER, FilterBlockKind.HOPPER, 9, 9));
        assertEquals(PasteCheckResult.OK,
                HopperFilterData.checkClipboardPaste(FilterBlockKind.DISPENSER_DROPPER, FilterBlockKind.DISPENSER_DROPPER, 18, 27));
    }

    @Test
    void clipboardLoreTruncatesAfterTenItems() {
        List<String> emptyLore = HopperFilterData.buildClipboardLore(null, null, true, List.of());
        assertTrue(emptyLore.stream().anyMatch(l -> l.contains("未複製任何設定")));

        List<String> twelveItems = List.of("A1", "A2", "A3", "A4", "A5", "A6", "A7", "A8", "A9", "A10", "A11", "A12");
        List<String> filledLore = HopperFilterData.buildClipboardLore(
                FilterBlockKind.HOPPER, FilterMode.BLACKLIST, MatchMode.MATERIAL_ONLY, false, twelveItems);
        assertTrue(filledLore.stream().anyMatch(l -> l.contains("漏斗")));
        assertTrue(filledLore.stream().anyMatch(l -> l.contains("黑名單")));
        assertTrue(filledLore.stream().anyMatch(l -> l.contains("僅比對材質")));
        assertTrue(filledLore.stream().anyMatch(l -> l.contains("放行")));
        assertTrue(filledLore.stream().anyMatch(l -> l.contains("A10")));
        assertFalse(filledLore.stream().anyMatch(l -> l.contains("A11")));
        assertTrue(filledLore.stream().anyMatch(l -> l.contains("…等共 12 項")));
    }

    @Test
    void materialOnlyMatchModeIgnoresVanillaNbtButProtectsSlimefunItems() {
        assertEquals(MatchMode.EXACT, MatchMode.fromKey(null));
        assertEquals(MatchMode.MATERIAL_ONLY, MatchMode.fromKey("material_only"));
        assertEquals(MatchMode.SLIMEFUN_ID, MatchMode.fromKey("slimefun_id"));
        assertEquals(MatchMode.MATERIAL_ONLY, MatchMode.EXACT.toggle());
        assertEquals(MatchMode.SLIMEFUN_ID, MatchMode.MATERIAL_ONLY.toggle());
        assertEquals(MatchMode.EXACT, MatchMode.SLIMEFUN_ID.toggle());

        // EXACT mode requires exactSimilar
        assertFalse(HopperFilterData.evaluateMatch(MatchMode.EXACT, false, true, false, false));
        assertTrue(HopperFilterData.evaluateMatch(MatchMode.EXACT, true, true, false, false));

        // MATERIAL_ONLY matches two vanilla items of same material with different durability/enchants
        assertTrue(HopperFilterData.evaluateMatch(MatchMode.MATERIAL_ONLY, false, true, false, false));
        assertFalse(HopperFilterData.evaluateMatch(MatchMode.MATERIAL_ONLY, false, false, false, false));

        // Slimefun items NEVER fuzzy-match vanilla or other Slimefun items in MATERIAL_ONLY
        assertFalse(HopperFilterData.evaluateMatch(MatchMode.MATERIAL_ONLY, false, true, true, false));
        assertFalse(HopperFilterData.evaluateMatch(MatchMode.MATERIAL_ONLY, false, true, false, true));
        assertFalse(HopperFilterData.evaluateMatch(MatchMode.MATERIAL_ONLY, false, true, true, true));
        assertTrue(HopperFilterData.evaluateMatch(MatchMode.MATERIAL_ONLY, true, true, true, true));

        // SLIMEFUN_ID mode: same Slimefun ID matches even when charge / durability / quality Lore differs!
        assertTrue(HopperFilterData.evaluateMatch(MatchMode.SLIMEFUN_ID, false, true, "FILLED_SOUL_JAR", "FILLED_SOUL_JAR"));
        assertTrue(HopperFilterData.evaluateMatch(MatchMode.SLIMEFUN_ID, false, true, "GN_RAMEN", "gn_ramen"));
        assertFalse(HopperFilterData.evaluateMatch(MatchMode.SLIMEFUN_ID, false, true, "SMALL_CAPACITOR", "LARGE_CAPACITOR"));
        // Never cross-matches vanilla vs Slimefun
        assertFalse(HopperFilterData.evaluateMatch(MatchMode.SLIMEFUN_ID, false, true, "COPPER_INGOT", null));
        assertFalse(HopperFilterData.evaluateMatch(MatchMode.SLIMEFUN_ID, false, true, null, "COPPER_INGOT"));
        // Two vanilla items fall back to exactSimilar
        assertTrue(HopperFilterData.evaluateMatch(MatchMode.SLIMEFUN_ID, true, true, null, null));
        assertFalse(HopperFilterData.evaluateMatch(MatchMode.SLIMEFUN_ID, false, true, null, null));
    }
}
