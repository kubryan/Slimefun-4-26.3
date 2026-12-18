package com.kubryan.sfutilitybridge.system;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.discord.DiscordBridgeManager;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import com.kubryan.sfutilitybridge.listener.GUIListener;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;

import java.awt.Color;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 伺服器定時自動重啟管理器：
 * 伺服器成功啟動後開始計時，達到設定運行時間（預設 4 小時 = 240 分鐘）前依設定分鐘／秒數提醒全服玩家，
 * 時間到時自動存檔並執行重啟指令，同時提供管理員延後、取消與立即倒數重啟控制。
 */
public final class AutoRestartManager {

    private static final Color DISCORD_WARN_COLOR = new Color(0xF39C12);
    private static final Color DISCORD_RESTART_COLOR = new Color(0xE74C3C);

    private final SFUtilityBridge plugin;
    private final Set<Long> announcedSeconds = ConcurrentHashMap.newKeySet();

    private long serverStartedAtMillis;
    private long scheduledRestartAtMillis;
    private boolean started;
    private boolean cancelledByAdmin;
    private boolean restarting;
    private BukkitTask tickerTask;

    // 可配置參數
    private boolean enabled;
    private boolean notifyOnly;
    private String scheduleMode = "FIXED_TIMES";
    private ZoneId timezone = ZoneId.of("UTC");
    private List<LocalTime> fixedTimes = List.of(
            LocalTime.of(0, 0), LocalTime.of(6, 0), LocalTime.of(12, 0), LocalTime.of(18, 0)
    );
    private int intervalMinutes;
    private List<Integer> warningMinutes = List.of(10, 5, 3, 2, 1);
    private List<Integer> warningSeconds = List.of(30, 10, 5, 4, 3, 2, 1);
    private boolean showTitle;
    private boolean showActionBar;
    private boolean playSound;
    private boolean notifyDiscord;
    private boolean saveBeforeRestart;
    private boolean kickPlayersBeforeRestart;
    private String restartCommand;

    public AutoRestartManager(SFUtilityBridge plugin) {
        this.plugin = Objects.requireNonNull(plugin, "plugin");
        loadConfig();
    }

    /**
     * 排程於伺服器完全啟動完成後的第一個 tick 開始計時。
     */
    public void start() {
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (!plugin.isEnabled()) {
                return;
            }
            this.serverStartedAtMillis = System.currentTimeMillis();
            this.started = true;
            this.cancelledByAdmin = false;
            this.restarting = false;
            rescheduleFromStart();
            if (enabled) {
                if ("FIXED_TIMES".equalsIgnoreCase(scheduleMode)) {
                    ZonedDateTime nextDt = Instant.ofEpochMilli(scheduledRestartAtMillis).atZone(timezone);
                    String nextStr = nextDt.format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss z"));
                    plugin.getLogger().info("伺服器定時重啟提醒已啟動（"
                            + (notifyOnly ? "面板純提醒模式" : "自動重啟模式")
                            + "）：下次預計時間 " + nextStr + "。");
                } else {
                    plugin.getLogger().info("伺服器定時重啟計時已啟動：預計運行 " + intervalMinutes + " 分鐘後"
                            + (notifyOnly ? "發出重啟提醒。" : "重啟。"));
                }
            }
        });
    }

    public void reload() {
        loadConfig();
        if (!started || restarting) {
            return;
        }
        if (!enabled) {
            stopTicker();
            plugin.getLogger().info("伺服器定時重啟功能已透過設定停用。");
            return;
        }
        // 保留管理員手動執行 /sfbridge restart cancel 的暫停狀態，避免 reload 意外強制重啟
        if (cancelledByAdmin) {
            stopTicker();
            return;
        }
        rescheduleFromStart();
    }

    public void shutdown() {
        stopTicker();
    }

    private void loadConfig() {
        var cfg = plugin.getConfig();
        this.enabled = cfg.getBoolean("auto-restart.enabled", true);
        this.notifyOnly = cfg.getBoolean("auto-restart.notify-only", true);
        this.scheduleMode = cfg.getString("auto-restart.schedule-mode", "FIXED_TIMES");
        String tzRaw = cfg.getString("auto-restart.timezone", "UTC");
        try {
            this.timezone = (tzRaw == null || tzRaw.isBlank()) ? ZoneId.of("UTC") : ZoneId.of(tzRaw.trim());
        } catch (Throwable ex) {
            plugin.getLogger().warning("[AutoRestart] 無效的時區設定 '" + tzRaw + "'，已改用 UTC。");
            this.timezone = ZoneId.of("UTC");
        }
        List<String> rawTimes = cfg.getStringList("auto-restart.fixed-times");
        List<LocalTime> parsedTimes = new ArrayList<>();
        for (String t : rawTimes) {
            if (t == null || t.isBlank()) continue;
            try {
                String[] parts = t.trim().split(":");
                int h = Integer.parseInt(parts[0].trim());
                int m = parts.length > 1 ? Integer.parseInt(parts[1].trim()) : 0;
                parsedTimes.add(LocalTime.of(h, m));
            } catch (Throwable ignored) {
                plugin.getLogger().warning("[AutoRestart] 忽略格式錯誤的排程時間: " + t);
            }
        }
        if (parsedTimes.isEmpty()) {
            parsedTimes = List.of(LocalTime.of(0, 0), LocalTime.of(6, 0), LocalTime.of(12, 0), LocalTime.of(18, 0));
        }
        this.fixedTimes = parsedTimes.stream().distinct().sorted().toList();
        this.intervalMinutes = Math.clamp(cfg.getInt("auto-restart.interval-minutes", 360), 5, 10080);

        List<Integer> rawMinutes = cfg.getIntegerList("auto-restart.warning-minutes");
        if (rawMinutes.isEmpty()) {
            rawMinutes = List.of(10, 5, 3, 2, 1);
        }
        this.warningMinutes = rawMinutes.stream()
                .filter(m -> m != null && m > 0)
                .distinct()
                .sorted(Comparator.reverseOrder())
                .toList();

        List<Integer> rawSeconds = cfg.getIntegerList("auto-restart.warning-seconds");
        if (rawSeconds.isEmpty()) {
            rawSeconds = List.of(30, 10, 5, 4, 3, 2, 1);
        }
        this.warningSeconds = rawSeconds.stream()
                .filter(s -> s != null && s > 0 && s < 60)
                .distinct()
                .sorted(Comparator.reverseOrder())
                .toList();

        this.showTitle = cfg.getBoolean("auto-restart.show-title", true);
        this.showActionBar = cfg.getBoolean("auto-restart.show-actionbar", true);
        this.playSound = cfg.getBoolean("auto-restart.play-sound", true);
        this.notifyDiscord = cfg.getBoolean("auto-restart.notify-discord", true);
        this.saveBeforeRestart = cfg.getBoolean("auto-restart.save-before-restart", true);
        this.kickPlayersBeforeRestart = cfg.getBoolean("auto-restart.kick-players-before-restart", true);
        String cmd = cfg.getString("auto-restart.restart-command", "restart");
        this.restartCommand = (cmd == null || cmd.isBlank()) ? "restart" : cmd.trim();
    }

    private void rescheduleFromStart() {
        stopTicker();
        announcedSeconds.clear();
        if (!enabled || cancelledByAdmin) {
            return;
        }
        long now = System.currentTimeMillis();
        long target;
        if ("FIXED_TIMES".equalsIgnoreCase(scheduleMode) && !fixedTimes.isEmpty()) {
            target = computeNextFixedTimeMillis(now);
        } else {
            long baseStart = (serverStartedAtMillis > 0L) ? serverStartedAtMillis : now;
            target = baseStart + (intervalMinutes * 60_000L);
            // 若管理員 reload 將 interval 調短至已超過目前運行時間，給予至少 60 秒緩衝提醒玩家
            if (target <= now + 60_000L) {
                target = now + 60_000L;
            }
        }
        this.scheduledRestartAtMillis = target;
        startTicker();
    }

    private long computeNextFixedTimeMillis(long nowMillis) {
        // 預留 30 秒緩衝，避免剛開服剛好踩在整點時立刻重複觸發
        ZonedDateTime threshold = Instant.ofEpochMilli(nowMillis + 30_000L).atZone(timezone);
        LocalDate today = threshold.toLocalDate();
        ZonedDateTime best = null;
        for (int dayOffset = 0; dayOffset <= 1; dayOffset++) {
            LocalDate date = today.plusDays(dayOffset);
            for (LocalTime lt : fixedTimes) {
                ZonedDateTime candidate = ZonedDateTime.of(date, lt, timezone);
                if (candidate.isAfter(threshold)) {
                    if (best == null || candidate.isBefore(best)) {
                        best = candidate;
                    }
                }
            }
            if (best != null) {
                break;
            }
        }
        return (best != null) ? best.toInstant().toEpochMilli() : (nowMillis + 360 * 60_000L);
    }

    private void startTicker() {
        stopTicker();
        this.tickerTask = Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 20L, 20L);
    }

    private void stopTicker() {
        if (tickerTask != null) {
            tickerTask.cancel();
            tickerTask = null;
        }
    }

    private void tick() {
        if (!enabled || cancelledByAdmin || restarting) {
            stopTicker();
            return;
        }

        long remainingMs = scheduledRestartAtMillis - System.currentTimeMillis();
        long remainingSec = (remainingMs + 999L) / 1000L;

        if (remainingSec <= 0L) {
            executeRestartSequence();
            return;
        }

        // 檢查分鐘提醒點（若因短暫延遲錯過剛好整秒，仍會以 <= threshold 且尚未播報觸發一次）
        for (int min : warningMinutes) {
            long thresholdSec = min * 60L;
            if (remainingSec <= thresholdSec && remainingSec > thresholdSec - 30L) {
                if (announcedSeconds.add(thresholdSec)) {
                    broadcastMinuteWarning(min);
                }
            }
        }

        // 最後 60 秒於 ActionBar 持續倒數提示
        if (showActionBar && remainingSec <= 60L) {
            String rawBar = (plugin.getConfigManager() != null)
                    ? plugin.getConfigManager().getMessage(
                            "auto-restart-actionbar",
                            "&c⚠ 伺服器將於 &e%seconds% &c秒後定時重啟，請盡快停止危險操作！"
                    )
                    : "&c⚠ 伺服器將於 &e%seconds% &c秒後定時重啟，請盡快停止危險操作！";
            Component barComp = BaseMenu.colorizeItemText(rawBar.replace("%seconds%", String.valueOf(remainingSec)));
            for (Player player : Bukkit.getOnlinePlayers()) {
                player.sendActionBar(barComp);
            }
        }

        // 檢查秒數提醒點：因 warningSeconds 為降冪排列（如 30, 10, 5, 4, 3, 2, 1），
        // 需找出「不小於 remainingSec 的最小提醒門檻」，避免命中 30 後提前 break 導致 10/5/4/3/2/1 全失效
        int matchedSec = -1;
        for (int sec : warningSeconds) {
            if (remainingSec <= sec) {
                matchedSec = sec;
            } else {
                break;
            }
        }
        if (matchedSec > 0 && (matchedSec - remainingSec) <= 2L && announcedSeconds.add((long) matchedSec)) {
            broadcastSecondWarning(matchedSec);
        }
    }

    private void broadcastMinuteWarning(int minutes) {
        String minStr = String.valueOf(minutes);
        broadcastConfigMessage(
                "messages.auto-restart-warning-minutes",
                "&c&l[定時重啟] &e伺服器已穩定運行將滿排程時長，將於 &f%minutes% &e分鐘後重啟維護，請提前做好準備！",
                minStr,
                "%minutes%"
        );

        if (showTitle) {
            Title title = Title.title(
                    BaseMenu.colorizeItemText("&c&l伺服器定時重啟提醒"),
                    BaseMenu.colorizeItemText("&e將於 &f" + minStr + " 分鐘 &e後重啟，請注意存檔與安全"),
                    Title.Times.times(Duration.ofMillis(300), Duration.ofMillis(2600), Duration.ofMillis(500))
            );
            for (Player p : Bukkit.getOnlinePlayers()) {
                p.showTitle(title);
            }
        }

        if (playSound) {
            for (Player p : Bukkit.getOnlinePlayers()) {
                p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_BELL, 0.7f, 1.1f);
            }
        }

        if (notifyDiscord && minutes <= 5) {
            DiscordBridgeManager discord = plugin.getDiscordBridgeManager();
            if (discord != null && discord.isConnected()) {
                discord.sendSystemNotice(
                        "伺服器定時重啟提醒",
                        "伺服器將於 **" + minStr + " 分鐘**後進行定時重啟維護，請線上玩家提前做好準備。",
                        DISCORD_WARN_COLOR
                );
            }
        }
    }

    private void broadcastSecondWarning(int seconds) {
        String secStr = String.valueOf(seconds);
        broadcastConfigMessage(
                "messages.auto-restart-warning-seconds",
                "&c&l[定時重啟] &e伺服器將於 &c&l%seconds% &e秒後重啟，請立即停止交易與危險操作！",
                secStr,
                "%seconds%"
        );

        if (showTitle) {
            Title title = Title.title(
                    BaseMenu.colorizeItemText("&c&l即將重啟：&e&l" + secStr),
                    BaseMenu.colorizeItemText("&7正在準備存檔並重新啟動伺服器"),
                    Title.Times.times(Duration.ZERO, Duration.ofMillis(1100), Duration.ofMillis(200))
            );
            for (Player p : Bukkit.getOnlinePlayers()) {
                p.showTitle(title);
            }
        }

        if (playSound) {
            float pitch = (seconds <= 5) ? (1.0f + (6 - seconds) * 0.14f) : 1.0f;
            for (Player p : Bukkit.getOnlinePlayers()) {
                p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 0.75f, Math.min(2.0f, pitch));
            }
        }
    }

    private void executeRestartSequence() {
        if (restarting) {
            return;
        }
        restarting = true;
        stopTicker();

        broadcastConfigMessage(
                "messages.auto-restart-now",
                "&c&l[定時重啟] &f伺服器正在存檔並重新啟動，請於 1～2 分鐘後重新連線！",
                "",
                ""
        );

        if (notifyDiscord) {
            DiscordBridgeManager discord = plugin.getDiscordBridgeManager();
            if (discord != null && discord.isConnected()) {
                discord.sendSystemNotice(
                        "伺服器正在定時重啟",
                        "伺服器已達排程運行時間，正在保存世界資料並重新啟動，請稍候重新連線。",
                        DISCORD_RESTART_COLOR
                );
            }
        }

        // 先還原所有處於無縫傳送動畫或靈魂出竅的玩家狀態並關閉介面，
        // 確保後續 savePlayers() 寫入的是正常的生存模式與真身位置
        try {
            if (plugin.getHomeTeleportAnimationManager() != null) {
                plugin.getHomeTeleportAnimationManager().shutdown();
            }
        } catch (Throwable ex) {
            plugin.getLogger().warning("[AutoRestart] 還原傳送動畫狀態時發生例外: " + ex.getMessage());
        }
        try {
            if (plugin.getSoulProjectionManager() != null) {
                plugin.getSoulProjectionManager().shutdown();
            }
        } catch (Throwable ex) {
            plugin.getLogger().warning("[AutoRestart] 還原靈魂出竅狀態時發生例外: " + ex.getMessage());
        }
        try {
            GUIListener.closeAllMenus();
        } catch (Throwable ex) {
            plugin.getLogger().warning("[AutoRestart] 關閉選單介面時發生例外: " + ex.getMessage());
        }

        if (saveBeforeRestart) {
            plugin.getLogger().info("[AutoRestart] 正在保存所有玩家與世界資料...");
            Bukkit.savePlayers();
            for (World world : Bukkit.getWorlds()) {
                world.save();
            }
            Bukkit.dispatchCommand(Bukkit.getConsoleSender(), "save-all");
        }

        // 純提醒模式（交由外部面板排程如 Crafty Controller 執行實際重啟）：不踢人、不呼叫 restart 指令
        if (notifyOnly) {
            plugin.getLogger().info("[AutoRestart] 已完成面板排程重啟前提醒與存檔，等待外部面板執行重啟。");
            // 若 90 秒後伺服器仍未重啟（例如面板計劃暫停），自動排程至下一個整點時間
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (plugin.isEnabled() && restarting) {
                    restarting = false;
                    rescheduleFromStart();
                }
            }, 90L * 20L);
            return;
        }

        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (kickPlayersBeforeRestart) {
                String kickRaw = (plugin.getConfigManager() != null)
                        ? plugin.getConfigManager().getMessage(
                                "auto-restart-kick",
                                "&e伺服器正在進行定時重啟維護，請於 1～2 分鐘後重新連線！"
                        )
                        : "&e伺服器正在進行定時重啟維護，請於 1～2 分鐘後重新連線！";
                Component kickComp = BaseMenu.colorizeItemText(kickRaw);
                for (Player p : new ArrayList<>(Bukkit.getOnlinePlayers())) {
                    p.kick(kickComp);
                }
            }

            plugin.getLogger().info("[AutoRestart] 執行重啟指令：/" + restartCommand);
            boolean ok = Bukkit.dispatchCommand(Bukkit.getConsoleSender(), restartCommand);
            if (!ok) {
                plugin.getLogger().warning("[AutoRestart] 執行指令 /" + restartCommand + " 失敗，將改用 Bukkit.shutdown()。");
                Bukkit.shutdown();
            }
        }, 20L);
    }

    // =========================================================================
    // 狀態查詢與管理員控制
    // =========================================================================

    public boolean isFeatureEnabled() {
        return enabled;
    }

    public boolean isScheduled() {
        return enabled && started && !cancelledByAdmin && !restarting && tickerTask != null;
    }

    public int getIntervalMinutes() {
        return intervalMinutes;
    }

    public long getUptimeSeconds() {
        if (serverStartedAtMillis <= 0L) {
            return 0L;
        }
        return Math.max(0L, (System.currentTimeMillis() - serverStartedAtMillis) / 1000L);
    }

    public long getRemainingSeconds() {
        if (!isScheduled()) {
            return 0L;
        }
        long remainMs = scheduledRestartAtMillis - System.currentTimeMillis();
        return Math.max(0L, (remainMs + 999L) / 1000L);
    }

    public void delayMinutes(int extraMinutes) {
        int clamped = Math.clamp(extraMinutes, 1, 720);
        long now = System.currentTimeMillis();
        long base = isScheduled() ? Math.max(now, scheduledRestartAtMillis) : now;
        this.scheduledRestartAtMillis = base + (clamped * 60_000L);
        this.cancelledByAdmin = false;
        this.restarting = false;
        this.enabled = true;
        pruneAnnouncedAbove(getRemainingSeconds());
        startTicker();

        broadcastConfigMessage(
                "messages.auto-restart-delayed",
                "&a&l[定時重啟] &e管理員已將本次重啟延後 &f%minutes% &e分鐘。",
                String.valueOf(clamped),
                "%minutes%"
        );
    }

    public void cancelSchedule() {
        this.cancelledByAdmin = true;
        this.restarting = false;
        stopTicker();
        broadcastConfigMessage(
                "messages.auto-restart-cancelled",
                "&a&l[定時重啟] &e管理員已暫停本次定時重啟排程。",
                "",
                ""
        );
    }

    public void triggerRestartInSeconds(int seconds) {
        int clamped = Math.clamp(seconds, 5, 300);
        this.scheduledRestartAtMillis = System.currentTimeMillis() + (clamped * 1000L);
        this.cancelledByAdmin = false;
        this.restarting = false;
        this.enabled = true;
        announcedSeconds.clear();
        // 預先標記所有 >= clamped 的提醒點，避免下個 tick 誤報大於目前剩餘秒數的提醒
        for (int sec : warningSeconds) {
            if (sec >= clamped) {
                announcedSeconds.add((long) sec);
            }
        }
        for (int min : warningMinutes) {
            long thresholdSec = min * 60L;
            if (thresholdSec >= clamped) {
                announcedSeconds.add(thresholdSec);
            }
        }
        startTicker();

        broadcastConfigMessage(
                "messages.auto-restart-warning-seconds",
                "&c&l[定時重啟] &e管理員已啟動重啟倒數，伺服器將於 &c&l%seconds% &e秒後重啟！",
                String.valueOf(clamped),
                "%seconds%"
        );
    }

    private void pruneAnnouncedAbove(long remainingSeconds) {
        Set<Long> toRemove = new HashSet<>();
        for (Long sec : announcedSeconds) {
            if (sec <= remainingSeconds) {
                toRemove.add(sec);
            }
        }
        announcedSeconds.removeAll(toRemove);
    }

    private void broadcastConfigMessage(String key, String defaultMsg, String value, String placeholder) {
        for (Player p : Bukkit.getOnlinePlayers()) {
            BaseMenu.sendConfigMessage(
                    plugin,
                    p,
                    key,
                    defaultMsg,
                    text -> (placeholder.isEmpty() ? text : text.replace(placeholder, value))
            );
        }
        BaseMenu.sendConfigMessage(
                plugin,
                Bukkit.getConsoleSender(),
                key,
                defaultMsg,
                text -> (placeholder.isEmpty() ? text : text.replace(placeholder, value))
        );
    }

    public static String formatDuration(long totalSeconds) {
        long hours = totalSeconds / 3600L;
        long minutes = (totalSeconds % 3600L) / 60L;
        long seconds = totalSeconds % 60L;
        if (hours > 0) {
            return hours + " 小時 " + minutes + " 分 " + seconds + " 秒";
        }
        if (minutes > 0) {
            return minutes + " 分 " + seconds + " 秒";
        }
        return seconds + " 秒";
    }
}
