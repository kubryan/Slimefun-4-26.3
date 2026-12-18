package com.kubryan.sfutilitybridge.hud;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ClearLagCountdownTrackerTest {

    private static final int INTERVAL = 460; // 7:40

    @Test
    void ignoresMidCycleManualClearAndDoesNotResetFrom711To740() {
        long t0 = 1_000_000L;
        ClearLagCountdownTracker tracker = new ClearLagCountdownTracker(INTERVAL, t0);

        // 首次事件先完成對時
        assertTrue(tracker.onRemoveEvent(t0));
        assertTrue(tracker.isSynced());

        // 倒數 29 秒（7:40 -> 7:11 = 431 秒）時收到非定時事件（如 /lagg clear）
        long t29 = t0 + 29_000L;
        assertFalse(tracker.onRemoveEvent(t29));
        assertEquals(431L, tracker.remainingSeconds(t29));
    }

    @Test
    void acceptsEventsNearExpiryAndResetsCountdown() {
        long t0 = 1_000_000L;
        ClearLagCountdownTracker tracker = new ClearLagCountdownTracker(INTERVAL, t0);
        assertTrue(tracker.onRemoveEvent(t0));

        // 第 455 秒（接近 460 秒，落在最後 10 秒時間窗內）應採用
        long t455 = t0 + 455_000L;
        assertTrue(tracker.onRemoveEvent(t455));
        assertEquals(INTERVAL, tracker.remainingSeconds(t455));

        // 下一輪超過 1 秒（第 461 秒）也應採用
        long tNext461 = t455 + 461_000L;
        assertTrue(tracker.onRemoveEvent(tNext461));
        assertEquals(INTERVAL, tracker.remainingSeconds(tNext461));
    }

    @Test
    void deduplicatesMultipleWorldEventsInSameSweep() {
        long t0 = 1_000_000L;
        ClearLagCountdownTracker tracker = new ClearLagCountdownTracker(INTERVAL, t0);

        // 同一毫秒連續收到 3 個世界的 EntityRemoveEvent（主世界／地獄／終界）
        assertTrue(tracker.onRemoveEvent(t0));
        assertFalse(tracker.onRemoveEvent(t0));
        assertFalse(tracker.onRemoveEvent(t0 + 50L));
    }

    @Test
    void firstEventAlwaysSyncsRegardlessOfElapsedTime() {
        long t0 = 1_000_000L;
        ClearLagCountdownTracker tracker = new ClearLagCountdownTracker(INTERVAL, t0);

        long t120 = t0 + 120_000L;
        assertTrue(tracker.onRemoveEvent(t120));
        assertEquals(INTERVAL, tracker.remainingSeconds(t120));
    }

    @Test
    void selfCorrectsOnNextScheduledSweepIfFirstEventWasManual() {
        long t0 = 1_000_000L;
        ClearLagCountdownTracker tracker = new ClearLagCountdownTracker(INTERVAL, t0);

        // 假設開服後第 10 秒玩家手動 /lagg clear 造成首次對時偏差
        long manualT = t0 + 10_000L;
        assertTrue(tracker.onRemoveEvent(manualT));

        // 下一輪真正定時掃地發生在 manualT + 458 秒（落在 >= 450 秒時間窗內）-> 自動校正
        long scheduledT = manualT + 458_000L;
        assertTrue(tracker.onRemoveEvent(scheduledT));
        assertEquals(INTERVAL, tracker.remainingSeconds(scheduledT));
    }

    @Test
    void reloadUpdatingIntervalPreservesPhaseWithoutResetting() {
        long t0 = 1_000_000L;
        ClearLagCountdownTracker tracker = new ClearLagCountdownTracker(INTERVAL, t0);
        assertTrue(tracker.onRemoveEvent(t0));

        // 過了 100 秒後 reload 把間隔改為 300 秒，剩餘應為 200 秒而非重置回 300 秒
        long t100 = t0 + 100_000L;
        tracker.setInterval(300);
        assertEquals(200L, tracker.remainingSeconds(t100));
    }
}
