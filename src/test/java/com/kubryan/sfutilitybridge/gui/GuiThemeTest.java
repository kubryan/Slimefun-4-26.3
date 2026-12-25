package com.kubryan.sfutilitybridge.gui;

import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 個人選單外觀主題純邏輯單元測試（預設值、循環切換、ID 容錯、動態頂條與極簡留白判定）。
 */
class GuiThemeTest {

    @Test
    void definesFiveUniqueThemesWithSafeFallbackAndCycling() {
        GuiTheme[] all = GuiTheme.values();
        assertEquals(5, all.length);

        Set<String> ids = new HashSet<>();
        for (GuiTheme theme : all) {
            assertTrue(ids.add(theme.id()), "Duplicate theme id: " + theme.id());
            assertFalse(theme.plainName().isBlank());
            assertFalse(theme.description().isBlank());
            assertEquals(theme, GuiTheme.fromId(theme.id()));
            assertEquals(theme, GuiTheme.fromId(theme.name()));
        }

        assertEquals(GuiTheme.PRISM, GuiTheme.fromId(null));
        assertEquals(GuiTheme.PRISM, GuiTheme.fromId(""));
        assertEquals(GuiTheme.PRISM, GuiTheme.fromId("nonexistent_theme"));

        GuiTheme cursor = GuiTheme.PRISM;
        for (int i = 0; i < all.length; i++) {
            cursor = cursor.next();
        }
        assertEquals(GuiTheme.PRISM, cursor, "Cycling all themes must wrap back to PRISM");
    }

    @Test
    void minimalAirUsesEmptyCanvasAndPrismUsesDynamicTopDivider() {
        assertTrue(GuiTheme.MINIMAL_AIR.isEmptyCanvas());
        assertFalse(GuiTheme.PRISM.isEmptyCanvas());
        assertFalse(GuiTheme.OBSIDIAN.isEmptyCanvas());
        assertFalse(GuiTheme.FROST_CYAN.isEmptyCanvas());
        assertFalse(GuiTheme.IVORY_DARK.isEmptyCanvas());

        assertTrue(GuiTheme.PRISM.isDynamicTopDivider());
        assertFalse(GuiTheme.OBSIDIAN.isDynamicTopDivider());
        assertFalse(GuiTheme.MINIMAL_AIR.isDynamicTopDivider());
    }
}
