package com.kubryan.sfutilitybridge.gui;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class TerminalShortcutTest {

    @Test
    void mapsEditableGuiSlotsCorrectlyAndKeepsEdgesLocked() {
        assertEquals(6, TerminalShortcut.SLOT_COUNT);
        assertEquals(-1, TerminalShortcut.guiSlotToIndex(45)); // 捷徑編輯入口
        assertEquals(0, TerminalShortcut.guiSlotToIndex(46));
        assertEquals(3, TerminalShortcut.guiSlotToIndex(49));
        assertEquals(5, TerminalShortcut.guiSlotToIndex(51));
        assertEquals(-1, TerminalShortcut.guiSlotToIndex(52)); // 防誤觸分隔
        assertEquals(-1, TerminalShortcut.guiSlotToIndex(53)); // 固定關閉鈕
        assertEquals(-1, TerminalShortcut.guiSlotToIndex(0));
    }

    @Test
    void autoSwapsWhenAssigningExistingShortcutToPreventDuplicates() {
        TerminalShortcut[] layout = TerminalShortcut.copyDefaultLayout();
        // Default: [HOME, BACK, SOUL_PROJECTION, LAND, QUICK_SORT, PREFERENCES]
        int swappedFrom = TerminalShortcut.assignWithSwap(layout, 0, TerminalShortcut.PREFERENCES);
        assertEquals(5, swappedFrom);
        assertEquals(TerminalShortcut.PREFERENCES, layout[0]);
        assertEquals(TerminalShortcut.HOME, layout[5]);

        // Assign brand-new shortcut (no swap)
        int noSwap = TerminalShortcut.assignWithSwap(layout, 1, TerminalShortcut.PONDER);
        assertEquals(-1, noSwap);
        assertEquals(TerminalShortcut.PONDER, layout[1]);

        // Clear slot to EMPTY
        assertEquals(-1, TerminalShortcut.assignWithSwap(layout, 2, TerminalShortcut.EMPTY));
        assertTrue(layout[2].isEmpty());
    }

    @Test
    void encodesAndDecodesLayoutRoundTripAndLegacyEightTokenStringsSafely() {
        TerminalShortcut[] layout = TerminalShortcut.copyDefaultLayout();
        TerminalShortcut.assignWithSwap(layout, 0, TerminalShortcut.LAND);
        TerminalShortcut.assignWithSwap(layout, 3, TerminalShortcut.EMPTY);

        String encoded = TerminalShortcut.encode(layout);
        TerminalShortcut[] decoded = TerminalShortcut.decode(encoded);
        assertArrayEquals(layout, decoded);

        // Blank/null falls back to default
        assertArrayEquals(TerminalShortcut.DEFAULT_LAYOUT, TerminalShortcut.decode(""));
        assertArrayEquals(TerminalShortcut.DEFAULT_LAYOUT, TerminalShortcut.decode(null));

        // Legacy 8-token saved string safely reads first 6 tokens
        TerminalShortcut[] legacy = TerminalShortcut.decode("home,back,soul,waypoints,land,sf_guide,quick_sort,prefs");
        assertEquals(6, legacy.length);
        assertEquals(TerminalShortcut.HOME, legacy[0]);
        assertEquals(TerminalShortcut.WAYPOINTS, legacy[3]);
        assertEquals(TerminalShortcut.SF_GUIDE, legacy[5]);

        // Unknown token keeps default value safely
        TerminalShortcut[] partial = TerminalShortcut.decode("music,unknown_xyz,empty");
        assertEquals(TerminalShortcut.MUSIC, partial[0]);
        assertEquals(TerminalShortcut.DEFAULT_LAYOUT[1], partial[1]);
        assertEquals(TerminalShortcut.EMPTY, partial[2]);
    }
}
