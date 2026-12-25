package com.kubryan.sfutilitybridge.discord;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;
import org.jetbrains.annotations.Nullable;

import java.awt.Color;
import java.lang.management.ManagementFactory;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Discord 伺服器健康告警（低 TPS／高記憶體佔用＋恢復通知）與每日運行摘要排程器。
 */
public final class DiscordHealthMonitor {

    private static final Color COLOR_WARN = new Color(0xE67E22);
    private static final Color COLOR_CRITICAL = new Color(0xE74C3C);
    private static final Color COLOR_RECOVERED = new Color(0x2ECC71);
    private static final Color COLOR_SUMMARY = new Color(0x3498DB);

    private static final int REQUIRED_CONSECUTIVE_BREACHES = 2;

    public enum HealthTransition {
        NONE,
        ALERT,
        RECOVERED
    }

    private final SFUtilityBridge plugin;
    private final DiscordBridgeManager manager;

    private BukkitTask monitorTask;

    // 告警狀態機（防洗頻與自動恢復通知）
    private boolean tpsAlertActive = false;
    private int consecutiveLowTps = 0;
    private long lastTpsAlertMs = 0L;

    private boolean memoryAlertActive = false;
    private int consecutiveHighMemory = 0;
    private long lastMemoryAlertMs = 0L;

    // 每日統計（記憶體輕量追蹤，發送後自動重置）
    private final Set<UUID> uniquePlayersToday = ConcurrentHashMap.newKeySet();
    private final AtomicInteger peakOnlineToday = new AtomicInteger(0);
    private final AtomicInteger deathsToday = new AtomicInteger(0);
    private final AtomicInteger advancementsToday = new AtomicInteger(0);
    private final AtomicInteger researchesToday = new AtomicInteger(0);
    private volatile double minTpsToday = 20.0;
    private volatile @Nullable LocalDate lastSummarySentDate = null;

    public DiscordHealthMonitor(SFUtilityBridge plugin, DiscordBridgeManager manager) {
        this.plugin = Objects.requireNonNull(plugin, "plugin");
        this.manager = Objects.requireNonNull(manager, "manager");
    }

    public void start() {
        stop();
        DiscordConfig cfg = manager.getConfig();
        if (cfg == null || (!cfg.healthAlertsEnabled() && !cfg.dailySummaryEnabled())) {
            return;
        }
        seedCurrentOnlinePlayers();
        long intervalTicks = Math.max(20L, cfg.healthCheckIntervalSeconds() * 20L);
        this.monitorTask = Bukkit.getScheduler().runTaskTimer(plugin, this::tickMonitor, intervalTicks, intervalTicks);
    }

    public void stop() {
        if (monitorTask != null) {
            monitorTask.cancel();
            monitorTask = null;
        }
        resetAlertStates();
    }

    private void resetAlertStates() {
        tpsAlertActive = false;
        consecutiveLowTps = 0;
        lastTpsAlertMs = 0L;
        memoryAlertActive = false;
        consecutiveHighMemory = 0;
        lastMemoryAlertMs = 0L;
    }

    private void seedCurrentOnlinePlayers() {
        int count = 0;
        for (Player p : Bukkit.getOnlinePlayers()) {
            uniquePlayersToday.add(p.getUniqueId());
            count++;
        }
        int finalCount = count;
        peakOnlineToday.accumulateAndGet(finalCount, Math::max);
    }

    public void recordPlayerJoin(UUID playerUuid, int currentOnline) {
        if (playerUuid != null) {
            uniquePlayersToday.add(playerUuid);
        }
        peakOnlineToday.accumulateAndGet(Math.max(0, currentOnline), Math::max);
    }

    public void recordDeath() {
        deathsToday.incrementAndGet();
    }

    public void recordAdvancement() {
        advancementsToday.incrementAndGet();
    }

    public void recordResearchUnlock() {
        researchesToday.incrementAndGet();
    }

    private void tickMonitor() {
        DiscordConfig cfg = manager.getConfig();
        if (cfg == null || !manager.isConnected() || !cfg.hasEventChannel()) {
            return;
        }

        double[] tpsArr = Bukkit.getTPS();
        double tps1m = (tpsArr != null && tpsArr.length > 0) ? Math.min(20.0, tpsArr[0]) : 20.0;
        double tps5m = (tpsArr != null && tpsArr.length > 1) ? Math.min(20.0, tpsArr[1]) : tps1m;
        double mspt = Bukkit.getAverageTickTime();
        minTpsToday = Math.min(minTpsToday, tps1m);

        int online = Bukkit.getOnlinePlayers().size();
        peakOnlineToday.accumulateAndGet(online, Math::max);

        Runtime rt = Runtime.getRuntime();
        long maxMem = Math.max(1L, rt.maxMemory());
        long usedMem = Math.max(0L, rt.totalMemory() - rt.freeMemory());
        int heapPct = computeHeapPercent(usedMem, maxMem);
        long usedMb = usedMem / (1024L * 1024L);
        long maxMb = maxMem / (1024L * 1024L);

        long nowMs = System.currentTimeMillis();
        long cooldownMs = cfg.healthAlertCooldownMinutes() * 60_000L;

        if (cfg.healthAlertsEnabled()) {
            evaluateTpsAlert(cfg, tps1m, tps5m, mspt, online, nowMs, cooldownMs);
            evaluateMemoryAlert(cfg, heapPct, usedMb, maxMb, online, nowMs, cooldownMs);
        }

        if (cfg.dailySummaryEnabled()) {
            evaluateDailySummary(cfg, tps1m, heapPct, usedMb, maxMb);
        }
    }

    private void evaluateTpsAlert(
            DiscordConfig cfg,
            double tps1m,
            double tps5m,
            double mspt,
            int online,
            long nowMs,
            long cooldownMs
    ) {
        double threshold = cfg.healthTpsThreshold();
        double recovery = Math.min(19.5, threshold + 1.5);
        if (tps1m < threshold) {
            consecutiveLowTps++;
        } else {
            consecutiveLowTps = 0;
        }

        HealthTransition transition = evaluateHealthAlert(
                tpsAlertActive, tps1m, threshold, recovery, true,
                consecutiveLowTps, REQUIRED_CONSECUTIVE_BREACHES, nowMs, lastTpsAlertMs, cooldownMs
        );
        if (transition == HealthTransition.ALERT) {
            tpsAlertActive = true;
            lastTpsAlertMs = nowMs;
            String desc = String.format(Locale.ROOT,
                    "伺服器 TPS 連續偏低，請留意是否有卡頓農場或異常實體。\n"
                            + "• **1 分鐘 TPS**：`%.2f`（門檻 `%.1f`）\n"
                            + "• **5 分鐘 TPS**：`%.2f` ｜ **平均 MSPT**：`%.1f ms`\n"
                            + "• **目前在線**：`%d` 人",
                    tps1m, threshold, tps5m, mspt, online);
            manager.sendSystemNotice("⚠ 伺服器效能告警（TPS 偏低）", desc,
                    tps1m < threshold - 2.5 ? COLOR_CRITICAL : COLOR_WARN);
        } else if (transition == HealthTransition.RECOVERED) {
            tpsAlertActive = false;
            String desc = String.format(Locale.ROOT,
                    "伺服器效能已恢復穩定。\n• **目前 1 分鐘 TPS**：`%.2f` ｜ **MSPT**：`%.1f ms`",
                    tps1m, mspt);
            manager.sendSystemNotice("✔ 伺服器 TPS 已恢復正常", desc, COLOR_RECOVERED);
        }
    }

    private void evaluateMemoryAlert(
            DiscordConfig cfg,
            int heapPct,
            long usedMb,
            long maxMb,
            int online,
            long nowMs,
            long cooldownMs
    ) {
        int threshold = cfg.healthMemoryPercentThreshold();
        int recovery = Math.max(50, threshold - 10);
        if (heapPct >= threshold) {
            consecutiveHighMemory++;
        } else {
            consecutiveHighMemory = 0;
        }

        HealthTransition transition = evaluateHealthAlert(
                memoryAlertActive, heapPct, threshold, recovery, false,
                consecutiveHighMemory, REQUIRED_CONSECUTIVE_BREACHES, nowMs, lastMemoryAlertMs, cooldownMs
        );
        if (transition == HealthTransition.ALERT) {
            memoryAlertActive = true;
            lastMemoryAlertMs = nowMs;
            String desc = String.format(Locale.ROOT,
                    "JVM 記憶體使用率持續偏高。\n"
                            + "• **已用記憶體**：`%d MB / %d MB`（`%d%%`，門檻 `%d%%`）\n"
                            + "• **目前在線**：`%d` 人",
                    usedMb, maxMb, heapPct, threshold, online);
            manager.sendSystemNotice("⚠ 伺服器記憶體告警（使用率偏高）", desc,
                    heapPct >= 95 ? COLOR_CRITICAL : COLOR_WARN);
        } else if (transition == HealthTransition.RECOVERED) {
            memoryAlertActive = false;
            String desc = String.format(Locale.ROOT,
                    "JVM 記憶體使用率已回落至安全水位。\n• **目前記憶體**：`%d MB / %d MB`（`%d%%`）",
                    usedMb, maxMb, heapPct);
            manager.sendSystemNotice("✔ 伺服器記憶體已恢復正常", desc, COLOR_RECOVERED);
        }
    }

    private void evaluateDailySummary(
            DiscordConfig cfg,
            double currentTps,
            int heapPct,
            long usedMb,
            long maxMb
    ) {
        ZoneId zone = resolveZoneId(cfg.dailySummaryTimezone());
        ZonedDateTime now = ZonedDateTime.now(zone);
        LocalDate today = now.toLocalDate();
        LocalTime scheduled = parseScheduleTime(cfg.dailySummaryTime(), LocalTime.of(23, 55));

        if (!shouldSendDailySummary(today, now.toLocalTime(), scheduled, lastSummarySentDate)) {
            return;
        }
        lastSummarySentDate = today;

        int uniqueCount = uniquePlayersToday.size();
        int peak = peakOnlineToday.get();
        int deaths = deathsToday.get();
        int advs = advancementsToday.get();
        int researches = researchesToday.get();
        double lowestTps = minTpsToday;
        String uptime = formatUptime(ManagementFactory.getRuntimeMXBean().getUptime());

        String desc = String.format(Locale.ROOT,
                "• **不重複登入玩家**：`%d` 人 ｜ **最高同時在線**：`%d` 人\n"
                        + "• **玩家陣亡**：`%d` 次 ｜ **達成進度**：`%d` 項 ｜ **黏液研究解鎖**：`%d` 項\n"
                        + "• **今日最低 TPS**：`%.2f` ｜ **目前 TPS**：`%.2f`\n"
                        + "• **記憶體使用**：`%d MB / %d MB`（`%d%%`）\n"
                        + "• **連續運行時間**：`%s`",
                uniqueCount, peak, deaths, advs, researches,
                lowestTps, currentTps, usedMb, maxMb, heapPct, uptime
        );
        manager.sendSystemNotice("📊 今日伺服器運行摘要（" + today + "）", desc, COLOR_SUMMARY);

        // 重置明日統計，並回填當前在線玩家
        uniquePlayersToday.clear();
        peakOnlineToday.set(0);
        deathsToday.set(0);
        advancementsToday.set(0);
        researchesToday.set(0);
        minTpsToday = currentTps;
        seedCurrentOnlinePlayers();
    }

    // =========================================================================
    // 純邏輯靜態方法（供 JUnit 5 離線測試）
    // =========================================================================

    public static HealthTransition evaluateHealthAlert(
            boolean currentlyAlerting,
            double currentValue,
            double threshold,
            double recoveryThreshold,
            boolean lowerIsBad,
            int consecutiveBreaches,
            int requiredBreaches,
            long nowMs,
            long lastAlertMs,
            long cooldownMs
    ) {
        boolean breached = lowerIsBad ? (currentValue < threshold) : (currentValue >= threshold);
        if (breached) {
            if (consecutiveBreaches >= Math.max(1, requiredBreaches)) {
                boolean cooldownElapsed = (lastAlertMs <= 0L) || ((nowMs - lastAlertMs) >= Math.max(0L, cooldownMs));
                if (!currentlyAlerting || cooldownElapsed) {
                    return HealthTransition.ALERT;
                }
            }
            return HealthTransition.NONE;
        }
        boolean recovered = lowerIsBad ? (currentValue >= recoveryThreshold) : (currentValue <= recoveryThreshold);
        if (currentlyAlerting && recovered) {
            return HealthTransition.RECOVERED;
        }
        return HealthTransition.NONE;
    }

    public static boolean shouldSendDailySummary(
            LocalDate currentDate,
            LocalTime currentTime,
            LocalTime scheduledTime,
            @Nullable LocalDate lastSentDate
    ) {
        if (currentDate == null || currentTime == null || scheduledTime == null) {
            return false;
        }
        if (currentDate.equals(lastSentDate)) {
            return false;
        }
        return !currentTime.isBefore(scheduledTime);
    }

    public static LocalTime parseScheduleTime(@Nullable String raw, LocalTime fallback) {
        if (raw == null || raw.isBlank()) {
            return fallback;
        }
        String[] parts = raw.trim().split(":");
        if (parts.length != 2) {
            return fallback;
        }
        try {
            int hour = Integer.parseInt(parts[0].trim());
            int minute = Integer.parseInt(parts[1].trim());
            if (hour >= 0 && hour <= 23 && minute >= 0 && minute <= 59) {
                return LocalTime.of(hour, minute);
            }
        } catch (NumberFormatException ignored) {
        }
        return fallback;
    }

    public static ZoneId resolveZoneId(@Nullable String raw) {
        if (raw == null || raw.isBlank()) {
            return ZoneId.systemDefault();
        }
        try {
            return ZoneId.of(raw.trim());
        } catch (Exception ignored) {
            return ZoneId.systemDefault();
        }
    }

    public static int computeHeapPercent(long usedBytes, long maxBytes) {
        if (maxBytes <= 0L) {
            return 0;
        }
        long pct = Math.round((Math.max(0L, usedBytes) * 100.0) / maxBytes);
        return (int) Math.clamp(pct, 0L, 100L);
    }

    public static String formatUptime(long uptimeMs) {
        long totalSec = Math.max(0L, uptimeMs / 1000L);
        long days = totalSec / 86400L;
        long hours = (totalSec % 86400L) / 3600L;
        long mins = (totalSec % 3600L) / 60L;
        if (days > 0) {
            return days + "天 " + hours + "時 " + mins + "分";
        }
        if (hours > 0) {
            return hours + "時 " + mins + "分";
        }
        return mins + "分";
    }
}
