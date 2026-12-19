package com.kubryan.sfutilitybridge.soul;

import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.entity.ArmorStand;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;

/**
 * 單次靈魂出竅狀態快照：保存真身位置、原本遊戲模式與飛行狀態，以及假身體實體參照。
 */
public final class SoulProjectionSession {

    private final UUID playerUuid;
    private final Location bodyLocation;
    private final GameMode originalGameMode;
    private final boolean originalAllowFlight;
    private final boolean originalFlying;
    private final float originalFlySpeed;
    private final float originalFallDistance;
    private final long startedAtMillis;

    private @Nullable ArmorStand bodyEntity;
    private long lastBoundaryWarnMillis = 0L;
    private long lastSneakPressMillis = 0L;
    private boolean ending = false;

    public SoulProjectionSession(
            UUID playerUuid,
            Location bodyLocation,
            GameMode originalGameMode,
            boolean originalAllowFlight,
            boolean originalFlying,
            float originalFlySpeed,
            float originalFallDistance,
            @Nullable ArmorStand bodyEntity
    ) {
        this.playerUuid = playerUuid;
        this.bodyLocation = bodyLocation.clone();
        this.originalGameMode = originalGameMode;
        this.originalAllowFlight = originalAllowFlight;
        this.originalFlying = originalFlying;
        this.originalFlySpeed = originalFlySpeed;
        this.originalFallDistance = originalFallDistance;
        this.startedAtMillis = System.currentTimeMillis();
        this.bodyEntity = bodyEntity;
    }

    public UUID playerUuid() { return playerUuid; }
    public Location bodyLocation() { return bodyLocation.clone(); }
    public GameMode originalGameMode() { return originalGameMode; }
    public boolean originalAllowFlight() { return originalAllowFlight; }
    public boolean originalFlying() { return originalFlying; }
    public float originalFlySpeed() { return originalFlySpeed; }
    public float originalFallDistance() { return originalFallDistance; }
    public long startedAtMillis() { return startedAtMillis; }

    public @Nullable ArmorStand bodyEntity() { return bodyEntity; }
    public void setBodyEntity(@Nullable ArmorStand bodyEntity) { this.bodyEntity = bodyEntity; }

    public boolean canWarnBoundary(long nowMillis, long cooldownMillis) {
        if (nowMillis - lastBoundaryWarnMillis >= cooldownMillis) {
            lastBoundaryWarnMillis = nowMillis;
            return true;
        }
        return false;
    }

    public boolean isBoundaryWarnActive(long nowMillis, long holdMillis) {
        return lastBoundaryWarnMillis > 0L && (nowMillis - lastBoundaryWarnMillis) < holdMillis;
    }

    public boolean isEnding() { return ending; }
    public void markEnding() { this.ending = true; }

    /**
     * 偵測「連按兩下蹲下」回魂手勢（純邏輯，便於 JUnit 5 單元測試）。
     * <p>
     * 啟動出竅後的 {@code startupGraceMillis} 毫秒內忽略蹲鍵，避免玩家原本蹲著開技能時誤觸立刻回魂。
     */
    public boolean registerSneakPress(long nowMillis, long windowMillis, long startupGraceMillis) {
        if (nowMillis - startedAtMillis < Math.max(0L, startupGraceMillis)) {
            lastSneakPressMillis = 0L;
            return false;
        }
        long clampedWindow = Math.clamp(windowMillis, 150L, 1000L);
        if (lastSneakPressMillis > 0L && (nowMillis - lastSneakPressMillis) <= clampedWindow) {
            lastSneakPressMillis = 0L;
            return true;
        }
        lastSneakPressMillis = nowMillis;
        return false;
    }
}
