package com.kubryan.sfutilitybridge.gui;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class TerminalShortcutTest {

    @Test
    void mapsEditableGuiSlotsCorrectlyAndKeepsSlot49Locked() {
        assertEquals(8, TerminalShortcut.SLOT_COUNT);
        assertEquals(0, TerminalShortcut.guiSlotToIndex(45));
        assertEquals(3, TerminalShortcut.guiSlotToIndex(48));
        assertEquals(-1, TerminalShortcut.guiSlotToIndex(49));
        assertEquals(4, TerminalShortcut.guiSlotToIndex(50));
        assertEquals(7, TerminalShortcut.guiSlotToIndex(53));
        assertEquals(-1, TerminalShortcut.guiSlotToIndex(0));
    }

    @Test
    void autoSwapsWhenAssigningExistingShortcutToPreventDuplicates() {
        TerminalShortcut[] layout = TerminalShortcut.copyDefaultLayout();
        // Default: [HOME, BACK, SOUL, STATS, TIER, SF_GUIDE, QUICK_SORT, ENCHANT_CODEX]
        int swappedFrom = TerminalShortcut.assignWithSwap(layout, 0, TerminalShortcut.ENCHANT_CODEX);
        assertEquals(7, swappedFrom);
        assertEquals(TerminalShortcut.ENCHANT_CODEX, layout[0]);
        assertEquals(TerminalShortcut.HOME, layout[7]);

        // Assign brand-new shortcut (no swap)
        int noSwap = TerminalShortcut.assignWithSwap(layout, 1, TerminalShortcut.ELITE_CODEX);
        assertEquals(-1, noSwap);
        assertEquals(TerminalShortcut.ELITE_CODEX, layout[1]);

        // Clear slot to EMPTY
        assertEquals(-1, TerminalShortcut.assignWithSwap(layout, 2, TerminalShortcut.EMPTY));
        assertTrue(layout[2].isEmpty());
    }

    @Test
    void encodesAndDecodesLayoutRoundTripSafely() {
        TerminalShortcut[] layout = TerminalShortcut.copyDefaultLayout();
        TerminalShortcut.assignWithSwap(layout, 0, TerminalShortcut.LAND);
        TerminalShortcut.assignWithSwap(layout, 3, TerminalShortcut.EMPTY);

        String encoded = TerminalShortcut.encode(layout);
        TerminalShortcut[] decoded = TerminalShortcut.decode(encoded);
        assertArrayEquals(layout, decoded);

        // Blank/null falls back to default
        assertArrayEquals(TerminalShortcut.DEFAULT_LAYOUT, TerminalShortcut.decode(""));
        assertArrayEquals(TerminalShortcut.DEFAULT_LAYOUT, TerminalShortcut.decode(null));

        // Unknown token keeps default value safely
        TerminalShortcut[] partial = TerminalShortcut.decode("land,unknown_xyz,empty");
        assertEquals(TerminalShortcut.LAND, partial[0]);
        assertEquals(TerminalShortcut.DEFAULT_LAYOUT[1], partial[1]);
        assertEquals(TerminalShortcut.EMPTY, partial[2]);
    }
}
