package com.kubryan.sfutilitybridge.decor;

import com.kubryan.sfutilitybridge.decor.DecorToolManager.ToolMode;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 裝飾調整工具純邏輯單元測試（模式解析、循環切換、Lore 同步、空隱形框提示條件與設定值範圍）。
 */
class DecorToolTest {

    @Test
    void toolModeParsingAndCycling() {
        assertEquals(ToolMode.LOCK, ToolMode.fromKey(null));
        assertEquals(ToolMode.LOCK, ToolMode.fromKey(""));
        assertEquals(ToolMode.LOCK, ToolMode.fromKey("unknown"));
        assertEquals(ToolMode.LOCK, ToolMode.fromKey("lock"));
        assertEquals(ToolMode.INVISIBLE, ToolMode.fromKey("invisible"));
        assertEquals(ToolMode.INVISIBLE, ToolMode.fromKey(" INVISIBLE "));
        assertEquals(ToolMode.ARMOR_STAND_ARMS, ToolMode.fromKey("armor_stand_arms"));
        assertEquals(ToolMode.ARMOR_STAND_BASE, ToolMode.fromKey("ARMOR_STAND_BASE"));

        assertEquals(ToolMode.INVISIBLE, ToolMode.LOCK.next());
        assertEquals(ToolMode.ARMOR_STAND_ARMS, ToolMode.INVISIBLE.next());
        assertEquals(ToolMode.ARMOR_STAND_BASE, ToolMode.ARMOR_STAND_ARMS.next());
        assertEquals(ToolMode.LOCK, ToolMode.ARMOR_STAND_BASE.next());

        assertTrue(ToolMode.LOCK.supportsItemFrame());
        assertTrue(ToolMode.LOCK.supportsArmorStand());
        assertTrue(ToolMode.LOCK.supportsSign());
        assertTrue(ToolMode.INVISIBLE.supportsItemFrame());
        assertTrue(ToolMode.INVISIBLE.supportsArmorStand());
        assertFalse(ToolMode.INVISIBLE.supportsSign());
        assertFalse(ToolMode.ARMOR_STAND_ARMS.supportsItemFrame());
        assertTrue(ToolMode.ARMOR_STAND_ARMS.supportsArmorStand());
        assertFalse(ToolMode.ARMOR_STAND_ARMS.supportsSign());
        assertFalse(ToolMode.ARMOR_STAND_BASE.supportsItemFrame());
        assertTrue(ToolMode.ARMOR_STAND_BASE.supportsArmorStand());
        assertFalse(ToolMode.ARMOR_STAND_BASE.supportsSign());
    }

    @Test
    void loreLinesReflectActiveMode() {
        List<String> lockLore = DecorToolManager.buildLoreLines(ToolMode.LOCK);
        List<String> invisibleLore = DecorToolManager.buildLoreLines(ToolMode.INVISIBLE);

        assertTrue(lockLore.stream().anyMatch(line -> line.contains(ToolMode.LOCK.plainLabel())));
        assertTrue(invisibleLore.stream().anyMatch(line -> line.contains(ToolMode.INVISIBLE.plainLabel())));
        assertNotEquals(lockLore, invisibleLore);
    }

    @Test
    void emptyInvisibleHintOnlyTriggersWhenInvisibleAndEmpty() {
        assertTrue(DecorToolManager.shouldShowEmptyInvisibleHint(false, true));
        assertFalse(DecorToolManager.shouldShowEmptyInvisibleHint(false, false));
        assertFalse(DecorToolManager.shouldShowEmptyInvisibleHint(true, true));
        assertFalse(DecorToolManager.shouldShowEmptyInvisibleHint(true, false));
    }

    @Test
    void hintConfigValuesAreSafelyClamped() {
        assertEquals(8.0D, DecorToolManager.clampHintRadius(Double.NaN));
        assertEquals(8.0D, DecorToolManager.clampHintRadius(Double.POSITIVE_INFINITY));
        assertEquals(2.0D, DecorToolManager.clampHintRadius(0.5D));
        assertEquals(24.0D, DecorToolManager.clampHintRadius(99.0D));
        assertEquals(8.0D, DecorToolManager.clampHintRadius(8.0D));

        assertEquals(10L, DecorToolManager.clampHintIntervalTicks(1L));
        assertEquals(200L, DecorToolManager.clampHintIntervalTicks(999L));
        assertEquals(20L, DecorToolManager.clampHintIntervalTicks(20L));
    }
}
