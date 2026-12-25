package com.kubryan.sfutilitybridge.anvil;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 鐵砧純改名免懲罰與安全彩色文字（鐵砧／告示牌）離線單元測試。
 */
class AnvilColorAndRenameTest {

    @Test
    void sanitizesDisallowedMagicCodeWhileKeepingSafeColors() {
        assertEquals("&b&l鑽石鎬", AnvilPenaltyManager.stripDisallowedColorCodes("&b&k&l鑽石鎬"));
        assertEquals("一般文字", AnvilPenaltyManager.stripDisallowedColorCodes("&K§k一般文字"));
        assertTrue(AnvilPenaltyManager.containsDisallowedMagicCode("測試&k文字"));
        assertFalse(AnvilPenaltyManager.containsDisallowedMagicCode("&a安全文字"));

        assertTrue(AnvilPenaltyManager.containsAllowedColorCode("&a&l綠色粗體"));
        assertFalse(AnvilPenaltyManager.containsAllowedColorCode("Tom & Jerry"));
        assertFalse(AnvilPenaltyManager.containsAllowedColorCode("&k只有亂碼"));
        assertFalse(AnvilPenaltyManager.containsAllowedColorCode("&z無效色碼"));
    }

    @Test
    void parsesSafeColoredComponentWithoutDefaultItalic() {
        Component comp = AnvilPenaltyManager.parseSafeColoredComponent("&b&k&l星辰鎬");
        assertEquals("星辰鎬", PlainTextComponentSerializer.plainText().serialize(comp));
        assertEquals(TextDecoration.State.FALSE, comp.decoration(TextDecoration.ITALIC));
        assertEquals(NamedTextColor.AQUA, comp.color());
    }

    @Test
    void pureRenameCostAndPenaltyCalculations() {
        assertTrue(AnvilPenaltyManager.isPureRenameSlots(true, false));
        assertFalse(AnvilPenaltyManager.isPureRenameSlots(true, true));
        assertFalse(AnvilPenaltyManager.isPureRenameSlots(false, false));

        // Pure rename with renameNoPenalty -> fixed 1 level regardless of prior 35-level cost
        assertEquals(1, AnvilPenaltyManager.computeEffectiveRepairCost(35, true, true, 1, 0));
        // Pure rename disabled -> keeps vanilla cost
        assertEquals(35, AnvilPenaltyManager.computeEffectiveRepairCost(35, true, false, 1, 0));
        // Combine respects capActualCost
        assertEquals(39, AnvilPenaltyManager.computeEffectiveRepairCost(52, false, true, 1, 39));
        assertEquals(52, AnvilPenaltyManager.computeEffectiveRepairCost(52, false, true, 1, 0));

        assertEquals(0, AnvilPenaltyManager.estimateWorkCount(0));
        assertEquals(3, AnvilPenaltyManager.estimateWorkCount(7));
        assertEquals(15, AnvilPenaltyManager.nextRepairCost(7));
    }
}
