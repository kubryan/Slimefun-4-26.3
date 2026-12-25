package com.kubryan.sfutilitybridge.discord;

import com.kubryan.sfutilitybridge.discord.DiscordHealthMonitor.HealthTransition;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.LocalTime;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Discord 伺服器健康告警與每日摘要純邏輯離線單元測試。
 */
class DiscordHealthMonitorTest {

    @Test
    void healthAlertRequiresConsecutiveBreachesRespectsCooldownAndRecovers() {
        long t0 = 1_000_000L;
        long cooldown = 900_000L;

        // Single breach does not alert (requires 2)
        assertEquals(HealthTransition.NONE,
                DiscordHealthMonitor.evaluateHealthAlert(false, 15.0, 16.0, 17.5, true, 1, 2, t0, 0L, cooldown));

        // Second consecutive breach alerts
        assertEquals(HealthTransition.ALERT,
                DiscordHealthMonitor.evaluateHealthAlert(false, 14.5, 16.0, 17.5, true, 2, 2, t0, 0L, cooldown));

        // Within cooldown does not re-alert
        assertEquals(HealthTransition.NONE,
                DiscordHealthMonitor.evaluateHealthAlert(true, 14.0, 16.0, 17.5, true, 3, 2, t0 + 60_000L, t0, cooldown));

        // Between threshold and recovery does not recover yet
        assertEquals(HealthTransition.NONE,
                DiscordHealthMonitor.evaluateHealthAlert(true, 16.8, 16.0, 17.5, true, 0, 2, t0 + 120_000L, t0, cooldown));

        // Past recovery threshold fires RECOVERED
        assertEquals(HealthTransition.RECOVERED,
                DiscordHealthMonitor.evaluateHealthAlert(true, 19.2, 16.0, 17.5, true, 0, 2, t0 + 180_000L, t0, cooldown));

        // High memory (higher is bad)
        assertEquals(HealthTransition.ALERT,
                DiscordHealthMonitor.evaluateHealthAlert(false, 91, 88, 78, false, 2, 2, t0, 0L, cooldown));
        assertEquals(HealthTransition.RECOVERED,
                DiscordHealthMonitor.evaluateHealthAlert(true, 72, 88, 78, false, 0, 2, t0 + 60_000L, t0, cooldown));
    }

    @Test
    void dailySummaryTriggersOncePerDayAtOrAfterScheduledTime() {
        LocalDate today = LocalDate.of(2026, 12, 25);
        LocalDate yesterday = LocalDate.of(2026, 12, 24);
        LocalTime sched = LocalTime.of(23, 55);

        assertFalse(DiscordHealthMonitor.shouldSendDailySummary(today, LocalTime.of(23, 54), sched, yesterday));
        assertTrue(DiscordHealthMonitor.shouldSendDailySummary(today, LocalTime.of(23, 55), sched, yesterday));
        assertTrue(DiscordHealthMonitor.shouldSendDailySummary(today, LocalTime.of(23, 58), sched, null));
        assertFalse(DiscordHealthMonitor.shouldSendDailySummary(today, LocalTime.of(23, 59), sched, today));
    }

    @Test
    void helpersParseTimeAndComputeHeapSafely() {
        LocalTime fb = LocalTime.of(23, 55);
        assertEquals(LocalTime.of(8, 30), DiscordHealthMonitor.parseScheduleTime("08:30", fb));
        assertEquals(fb, DiscordHealthMonitor.parseScheduleTime("25:99", fb));
        assertEquals(fb, DiscordHealthMonitor.parseScheduleTime("invalid", fb));

        assertEquals(0, DiscordHealthMonitor.computeHeapPercent(100L, 0L));
        assertEquals(75, DiscordHealthMonitor.computeHeapPercent(750L, 1000L));
        assertEquals(100, DiscordHealthMonitor.computeHeapPercent(1500L, 1000L));
    }
}
