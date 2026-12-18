package com.kubryan.sfutilitybridge.hud;

/**
 * ClearLag 掃地倒數純邏輯追蹤器（不依賴 Bukkit，便於單元測試）。
 * <p>
 * ClearLag 的 {@code EntityRemoveEvent} 沒有來源欄位，除定時掃地外也會被 {@code /lagg clear}、
 * {@code /lagg area}、killmobs 等路徑觸發，且同一輪掃地會逐世界各觸發一次。
 * 因此採「首次無條件校準＋時間窗把關」策略：
 * <ul>
 *     <li>開機後第一個事件無條件採用並進入已同步狀態。</li>
 *     <li>已同步後僅接受已過時間 {@code >= intervalSec - SYNC_WINDOW_SEC} 的事件，其餘一律忽略。</li>
 *     <li>同一次掃地在多世界連續觸發時，第一個事件重置後已過時間歸零，後續世界事件自然被忽略。</li>
 * </ul>
 */
final class ClearLagCountdownTracker {

    static final int SYNC_WINDOW_SEC = 10;

    private int intervalSec;
    private long lastResetMs;
    private boolean synced;

    ClearLagCountdownTracker(int intervalSec, long nowMs) {
        setInterval(intervalSec);
        this.lastResetMs = nowMs;
        this.synced = false;
    }

    synchronized void setInterval(int sec) {
        this.intervalSec = Math.max(1, sec);
    }

    synchronized int getIntervalSec() {
        return intervalSec;
    }

    synchronized boolean isSynced() {
        return synced;
    }

    synchronized long elapsedSeconds(long nowMs) {
        return Math.max(0L, (nowMs - lastResetMs) / 1000L);
    }

    /**
     * 處理一次 ClearLag {@code EntityRemoveEvent}。
     *
     * @return {@code true} 表示事件被採用並重置倒數基準；{@code false} 表示被時間窗忽略。
     */
    synchronized boolean onRemoveEvent(long nowMs) {
        long elapsedSec = (nowMs - lastResetMs) / 1000L;
        int acceptThreshold = Math.max(1, intervalSec - SYNC_WINDOW_SEC);
        if (!synced || elapsedSec >= acceptThreshold) {
            lastResetMs = nowMs;
            synced = true;
            return true;
        }
        return false;
    }

    synchronized long remainingSeconds(long nowMs) {
        long elapsed = Math.max(0L, (nowMs - lastResetMs) / 1000L);
        long remain = intervalSec - (elapsed % intervalSec);
        return (remain == intervalSec && elapsed > 0) ? 0L : remain;
    }
}
