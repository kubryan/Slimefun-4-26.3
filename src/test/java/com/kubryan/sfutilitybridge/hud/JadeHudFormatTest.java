package com.kubryan.sfutilitybridge.hud;

import com.kubryan.sfutilitybridge.chunkloader.ChunkLoaderManager.RuntimeState;
import com.kubryan.sfutilitybridge.logistics.HopperFilterData.FilterMode;
import com.kubryan.sfutilitybridge.logistics.HopperFilterData.MatchMode;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Jade HUD 深度串接（過濾漏斗、漏斗計數器、區塊加載器）格式化離線單元測試。
 */
class JadeHudFormatTest {

    @Test
    void formatsHopperFilterSummaryCompactly() {
        String exactWhitelist = JadeHudManager.formatHopperFilterHudSuffix(
                FilterMode.WHITELIST, MatchMode.EXACT, 4, 9, true);
        assertTrue(exactWhitelist.contains("白名單"));
        assertFalse(exactWhitelist.contains("模糊"));
        assertTrue(exactWhitelist.contains("4&7/9"));
        assertFalse(exactWhitelist.contains("放推入"));

        String fuzzyBlacklist = JadeHudManager.formatHopperFilterHudSuffix(
                FilterMode.BLACKLIST, MatchMode.MATERIAL_ONLY, 12, 27, false);
        assertTrue(fuzzyBlacklist.contains("黑名單"));
        assertTrue(fuzzyBlacklist.contains("模糊"));
        assertTrue(fuzzyBlacklist.contains("12&7/27"));
        assertTrue(fuzzyBlacklist.contains("放推入"));
    }

    @Test
    void formatsHopperCounterSummaryWithStateAndRate() {
        String active = JadeHudManager.formatHopperCounterHudSuffix(true, 12480L, 3240.4);
        assertTrue(active.contains("▶"));
        assertTrue(active.contains("12,480"));
        assertTrue(active.contains("3,240/hr"));

        String paused = JadeHudManager.formatHopperCounterHudSuffix(false, 500L, 0.0);
        assertTrue(paused.contains("⏸"));
        assertTrue(paused.contains("500"));
        assertTrue(paused.contains("0/hr"));
    }

    @Test
    void formatsChunkLoaderSummaryForActiveAndEmptyStates() {
        String active = JadeHudManager.formatChunkLoaderHudSuffix(RuntimeState.ACTIVE, "3×3", 3725.0);
        assertTrue(active.contains("運作中"));
        assertTrue(active.contains("3×3"));
        assertTrue(active.contains("1時 2分 5秒"));

        String empty = JadeHudManager.formatChunkLoaderHudSuffix(RuntimeState.OUT_OF_FUEL, "1×1", 0.0);
        assertTrue(empty.contains("無燃料"));
        assertTrue(empty.contains("0秒"));
    }
}
