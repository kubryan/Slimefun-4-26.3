package com.kubryan.sfutilitybridge.gui;

import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class MainMenuLayoutTest {

    @Test
    void definesSevenUniqueCategoriesOccupyingTopSlotsOneThroughSeven() {
        MainMenu.Category[] categories = MainMenu.Category.values();
        assertEquals(7, categories.length);

        Set<Integer> tabSlots = new HashSet<>();
        for (MainMenu.Category cat : categories) {
            assertTrue(cat.tabSlot() >= 1 && cat.tabSlot() <= 7, "Tab slot out of 1..7: " + cat);
            assertTrue(tabSlots.add(cat.tabSlot()), "Duplicate tab slot: " + cat.tabSlot());
            assertEquals(4, cat.leftGradient().length, "Gradient must have 4 rows for: " + cat);
            assertFalse(cat.title().isBlank());
            assertFalse(cat.description().isBlank());
            assertTrue(cat.dimmedTitle().startsWith("&7"));
        }
        assertEquals(4, MainMenu.Category.LIFESTYLE.tabSlot());
        assertTrue(MainMenu.Category.LIFESTYLE.title().contains("生活與裝潢"));
        assertTrue(MainMenu.Category.COLLECTION.title().contains("進度與排行"));
    }

    @Test
    void ensuresNoOverlapBetweenShortcutsAndFixedSlots() {
        Set<Integer> fixed = Set.of(0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 18, 27, 36, 45, 52, 53);
        for (int slot : TerminalShortcut.SHORTCUT_GUI_SLOTS) {
            assertFalse(fixed.contains(slot), "Shortcut slot collides with fixed slot: " + slot);
        }
        assertEquals(TerminalShortcut.SHULKER_OPEN, TerminalShortcut.fromId("shulker_open"));
    }

    @Test
    void convenienceGuideSymmetricalSlotsAreBalancedInside7x3Canvas() {
        assertArrayEquals(new int[]{31}, ConvenienceGuideMenu.computeSymmetricalSlots(1));
        assertArrayEquals(new int[]{29, 30, 32, 33}, ConvenienceGuideMenu.computeSymmetricalSlots(4));
        assertArrayEquals(new int[]{29, 30, 31, 32, 33}, ConvenienceGuideMenu.computeSymmetricalSlots(5));
        assertArrayEquals(new int[]{21, 22, 23, 30, 31, 32}, ConvenienceGuideMenu.computeSymmetricalSlots(6));
        assertArrayEquals(new int[]{20, 21, 22, 23, 24, 29, 30, 31, 32, 33}, ConvenienceGuideMenu.computeSymmetricalSlots(10));
        assertEquals(5, ConvenienceGuideMenu.GuideTab.values().length);
    }
}
