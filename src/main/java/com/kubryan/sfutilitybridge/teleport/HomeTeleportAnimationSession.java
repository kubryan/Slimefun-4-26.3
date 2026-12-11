package com.kubryan.sfutilitybridge.teleport;

import com.kubryan.sfutilitybridge.service.ServiceResult;
import org.bukkit.Chunk;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.entity.ArmorStand;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * 單次 Home 無縫傳送動畫的狀態快照與生命週期資料。
 */
public final class HomeTeleportAnimationSession {

    public enum Phase {
        WAITING,
        ASCENDING,
        FADING_OUT,
        SWITCHING,
        FADING_IN,
        DESCENDING
    }

    private final UUID playerUuid;
    private final String homeDisplayName;
    private final Location originLocation;
    private final Location destinationLocation;
    private final boolean bedrockPlayer;
    private final double originApexY;
    private final double destinationApexY;
    private final CompletableFuture<ServiceResult> resultFuture;
    private final Runnable onArrivalRecorder;
    private final CompletableFuture<Chunk> destinationChunkFuture;

    // 玩家起飛前狀態快照（進入升空階段時記錄）
    private boolean stateCaptured;
    private GameMode originalGameMode;
    private boolean originalAllowFlight;
    private boolean originalFlying;
    private float originalFlySpeed;
    private float originalWalkSpeed;
    private boolean originalInvulnerable;

    // 動畫執行狀態
    private Phase phase = Phase.WAITING;
    private int phaseTick = 0;
    private boolean switchedToDestination = false;
    private boolean finished = false;
    private @Nullable ArmorStand cameraEntity;
    private float startAscentPitch;

    public HomeTeleportAnimationSession(
            UUID playerUuid,
            String homeDisplayName,
            Location originLocation,
            Location destinationLocation,
            boolean bedrockPlayer,
            double originApexY,
            double destinationApexY,
            CompletableFuture<ServiceResult> resultFuture,
            @Nullable Runnable onArrivalRecorder,
            @Nullable CompletableFuture<Chunk> destinationChunkFuture
    ) {
        this.playerUuid = playerUuid;
        this.homeDisplayName = homeDisplayName;
        this.originLocation = originLocation.clone();
        this.destinationLocation = destinationLocation.clone();
        this.bedrockPlayer = bedrockPlayer;
        this.originApexY = originApexY;
        this.destinationApexY = destinationApexY;
        this.resultFuture = resultFuture;
        this.onArrivalRecorder = onArrivalRecorder;
        this.destinationChunkFuture = destinationChunkFuture;
        this.startAscentPitch = originLocation.getPitch();
    }

    public UUID playerUuid() { return playerUuid; }
    public String homeDisplayName() { return homeDisplayName; }
    public Location originLocation() { return originLocation.clone(); }
    public Location destinationLocation() { return destinationLocation.clone(); }
    public boolean isBedrockPlayer() { return bedrockPlayer; }
    public double originApexY() { return originApexY; }
    public double destinationApexY() { return destinationApexY; }
    public CompletableFuture<ServiceResult> resultFuture() { return resultFuture; }
    public @Nullable Runnable onArrivalRecorder() { return onArrivalRecorder; }
    public @Nullable CompletableFuture<Chunk> destinationChunkFuture() { return destinationChunkFuture; }

    public boolean isStateCaptured() { return stateCaptured; }
    public GameMode originalGameMode() { return originalGameMode; }
    public boolean originalAllowFlight() { return originalAllowFlight; }
    public boolean originalFlying() { return originalFlying; }
    public float originalFlySpeed() { return originalFlySpeed; }
    public float originalWalkSpeed() { return originalWalkSpeed; }
    public boolean originalInvulnerable() { return originalInvulnerable; }

    public void capturePlayerState(
            GameMode gameMode,
            boolean allowFlight,
            boolean flying,
            float flySpeed,
            float walkSpeed,
            boolean invulnerable,
            float currentPitch
    ) {
        this.originalGameMode = gameMode;
        this.originalAllowFlight = allowFlight;
        this.originalFlying = flying;
        this.originalFlySpeed = flySpeed;
        this.originalWalkSpeed = walkSpeed;
        this.originalInvulnerable = invulnerable;
        this.startAscentPitch = currentPitch;
        this.stateCaptured = true;
    }

    public float startAscentPitch() { return startAscentPitch; }

    public Phase phase() { return phase; }
    public int phaseTick() { return phaseTick; }

    public void transitionTo(Phase nextPhase) {
        this.phase = nextPhase;
        this.phaseTick = 0;
    }

    public void incrementPhaseTick() {
        this.phaseTick++;
    }

    public boolean hasSwitchedToDestination() { return switchedToDestination; }
    public void markSwitchedToDestination() { this.switchedToDestination = true; }

    public boolean isFinished() { return finished; }
    public void markFinished() { this.finished = true; }

    public @Nullable ArmorStand cameraEntity() { return cameraEntity; }
    public void setCameraEntity(@Nullable ArmorStand cameraEntity) { this.cameraEntity = cameraEntity; }

    public boolean isInFlight() {
        return phase != Phase.WAITING;
    }

    public void completeFuture(ServiceResult result) {
        if (!resultFuture.isDone()) {
            resultFuture.complete(result);
        }
    }
}