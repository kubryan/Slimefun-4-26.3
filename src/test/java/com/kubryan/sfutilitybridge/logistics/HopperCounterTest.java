package com.kubryan.sfutilitybridge.logistics;

import com.kubryan.sfutilitybridge.logistics.HopperCounterData.TopSummary;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 漏斗計數器純邏輯單元測試（活躍／暫停時間累加、每小時產量公式、歸零狀態、前 27 格合併與文字格式化）。
 */
class HopperCounterTest {

    @Test
    void elapsedTimeExcludesPausedIntervalsAndResumesCleanly() {
        HopperCounterData data = new HopperCounterData();
        assertFalse(data.isEverStarted());
        assertFalse(data.isActive());
        assertEquals(0L, data.elapsedMs(10_000L));

        // Start at t = 10_000
        data.start(10_000L);
        assertTrue(data.isEverStarted());
        assertTrue(data.isActive());
        assertEquals(5_000L, data.elapsedMs(15_000L));

        // Pause at t = 20_000 (10s elapsed)
        data.pause(20_000L);
        assertFalse(data.isActive());
        assertEquals(10_000L, data.elapsedMs(20_000L));
        // Paused for 60s -> elapsed stays 10s
        assertEquals(10_000L, data.elapsedMs(80_000L));

        // Resume at t = 80_000 -> after 15s (t = 95_000), total active elapsed = 25s
        data.start(80_000L);
        assertTrue(data.isActive());
        assertEquals(25_000L, data.elapsedMs(95_000L));

        // Reset while active at t = 100_000 -> starts fresh from 0
        data.reset(100_000L);
        assertTrue(data.isActive());
        assertEquals(0L, data.totalCount());
        assertEquals(0L, data.elapsedMs(100_000L));
        assertEquals(3_000L, data.elapsedMs(103_000L));
    }

    @Test
    void ratePerHourAndFormattingAreAccurate() {
        // 300 items in 30 minutes (1,800,000 ms) = 600 items/hour
        assertEquals(600.0D, HopperCounterData.computeRatePerHour(300L, 1_800_000L), 0.0001D);
        assertEquals(0.0D, HopperCounterData.computeRatePerHour(0L, 1_800_000L));
        assertEquals(0.0D, HopperCounterData.computeRatePerHour(100L, 0L));

        assertEquals("1,234,567", HopperCounterData.formatCount(1_234_567L));
        assertEquals("0 個/時", HopperCounterData.formatRatePerHour(0.0D));
        assertEquals("1,250.5 個/時", HopperCounterData.formatRatePerHour(1250.5D));

        assertEquals("0 秒", HopperCounterData.formatDuration(0L));
        assertEquals("45 秒", HopperCounterData.formatDuration(45_000L));
        assertEquals("12 分 34 秒", HopperCounterData.formatDuration((12 * 60 + 34) * 1000L));
        assertEquals("2 時 5 分 8 秒", HopperCounterData.formatDuration((2 * 3600 + 5 * 60 + 8) * 1000L));
    }

    @Test
    void top27SummaryMergesExcessInto27thSlot() {
        // Exact 27 types, no overflow -> all 27 displayed individually
        List<Long> exact27 = new ArrayList<>();
        for (int i = 27; i >= 1; i--) {
            exact27.add((long) i * 10L);
        }
        TopSummary s27 = HopperCounterData.summarizeTop27(exact27, 0, 0L);
        assertFalse(s27.hasMergedOverflow());
        assertEquals(27, s27.displayedCounts().size());
        assertEquals(0, s27.mergedTypeCount());
        assertEquals(0L, s27.mergedItemCount());

        // 30 types + 2 extra overflow types with 50 items -> top 26 individual + slot 27 merges 4+2=6 types
        List<Long> thirty = new ArrayList<>();
        for (int i = 30; i >= 1; i--) {
            thirty.add((long) i);
        }
        TopSummary s30 = HopperCounterData.summarizeTop27(thirty, 2, 50L);
        assertTrue(s30.hasMergedOverflow());
        assertEquals(26, s30.displayedCounts().size());
        assertEquals(6, s30.mergedTypeCount()); // (30 - 26) + 2 = 6
        assertEquals(4L + 3L + 2L + 1L + 50L, s30.mergedItemCount());
    }
}
