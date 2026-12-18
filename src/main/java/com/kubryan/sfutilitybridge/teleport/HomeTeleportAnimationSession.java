package com.kubryan.sfutilitybridge.teleport;

import com.kubryan.sfutilitybridge.service.ServiceResult;
import org.bukkit.Chunk;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.potion.PotionEffect;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * 單次 Home 無縫傳送動畫的狀態快照與生命週期資料。
 */
public final class HomeTeleportAnimationSession {

    public enum TeleportKind {
        HOME(
                "%home%",
                "messages.home-teleport-protocol-countdown",
                "&b歸航協議啟動&7，&f正在與 %home% 錨點建立聯繫&7…… &e%seconds%",
                "messages.home-teleport-protocol-linked",
                "&a聯繫成功，航道已開啟。",
                "messages.home-teleport-arrived",
                "&a已抵達家園：&f%home%",
                "&8[ &b航道躍遷中 &8]",
                "&8[ &b航道躍遷完成 &8]"
        ),
        WARP(
                "%warp%",
                "messages.warp-teleport-protocol-countdown",
                "&b座標躍遷協議啟動&7，&f正在鎖定地標 %warp% 空間信標&7…… &e%seconds%",
                "messages.warp-teleport-protocol-linked",
                "&a信標鎖定完成，躍遷通道已開啟。",
                "messages.warp-teleport-arrived",
                "&a已抵達公開地標：&f%warp%",
                "&8[ &b地標躍遷中 &8]",
                "&8[ &b地標躍遷完成 &8]"
        ),
        LAND(
                "%land%",
                "messages.land-teleport-protocol-countdown",
                "&b領地傳送協議啟動&7，&f正在同步領地 %land% 防護核心&7…… &e%seconds%",
                "messages.land-teleport-protocol-linked",
                "&a防護核心同步完成，傳送通道已開啟。",
                "messages.land-teleport-arrived",
                "&a已抵達領地：&f%land%",
                "&8[ &b領地躍遷中 &8]",
                "&8[ &b領地躍遷完成 &8]"
        ),
        RTP(
                "%coords%",
                "messages.rtp-teleport-protocol-countdown",
                "&b荒野躍遷協議啟動&7，&f正在校準未知座標 &e(%coords%) &f安全落點&7…… &e%seconds%",
                "messages.rtp-teleport-protocol-linked",
                "&a座標校準完成，隨機躍遷通道已開啟。",
                "messages.rtp-teleport-arrived",
                "&a已降落至隨機安全座標：&f(%coords%)",
                "&8[ &b荒野躍遷中 &8]",
                "&8[ &b荒野躍遷完成 &8]"
        ),
        BACK(
                "%world%",
                "messages.back-teleport-protocol-countdown",
                "&b時空回溯協議啟動&7，&f正在定位先前座標（%world%）&7…… &e%seconds%",
                "messages.back-teleport-protocol-linked",
                "&a時空座標鎖定完成，回溯通道已開啟。",
                "messages.back-teleport-arrived",
                "&a已成功返回先前的座標位置（&f%world%&a）。",
                "&8[ &b時空回溯中 &8]",
                "&8[ &b時空回溯完成 &8]"
        ),
        SPAWN(
                "%spawn%",
                "messages.spawn-teleport-protocol-countdown",
                "&b主城歸航協議啟動&7，&f正在鎖定 %spawn% 重生信標&7…… &e%seconds%",
                "messages.spawn-teleport-protocol-linked",
                "&a主城信標鎖定完成，傳送通道已開啟。",
                "messages.spawn-teleport-arrived",
                "&a已抵達重生點：&f%spawn%",
                "&8[ &b主城躍遷中 &8]",
                "&8[ &b主城躍遷完成 &8]"
        ),
        TPA(
                "%target%",
                "messages.tpa-teleport-protocol-countdown",
                "&b玩家空間同步啟動&7，&f正在連結至 %target% 座標&7…… &e%seconds%",
                "messages.tpa-teleport-protocol-linked",
                "&a座標同步完成，傳送通道已開啟。",
                "messages.tpa-teleport-arrived",
                "&a已成功傳送至玩家：&f%target%",
                "&8[ &b空間同步中 &8]",
                "&8[ &b空間同步完成 &8]"
        );

        private final String targetPlaceholder;
        private final String countdownKey;
        private final String countdownDefault;
        private final String linkedKey;
        private final String linkedDefault;
        private final String arrivedKey;
        private final String arrivedDefault;
        private final String fadeHoldSubtitle;
        private final String fadeDoneSubtitle;

        TeleportKind(
                String targetPlaceholder,
                String countdownKey,
                String countdownDefault,
                String linkedKey,
                String linkedDefault,
                String arrivedKey,
                String arrivedDefault,
                String fadeHoldSubtitle,
                String fadeDoneSubtitle
        ) {
            this.targetPlaceholder = targetPlaceholder;
            this.countdownKey = countdownKey;
            this.countdownDefault = countdownDefault;
            this.linkedKey = linkedKey;
            this.linkedDefault = linkedDefault;
            this.arrivedKey = arrivedKey;
            this.arrivedDefault = arrivedDefault;
            this.fadeHoldSubtitle = fadeHoldSubtitle;
            this.fadeDoneSubtitle = fadeDoneSubtitle;
        }

        public String targetPlaceholder() { return targetPlaceholder; }
        public String countdownKey() { return countdownKey; }
        public String countdownDefault() { return countdownDefault; }
        public String linkedKey() { return linkedKey; }
        public String linkedDefault() { return linkedDefault; }
        public String arrivedKey() { return arrivedKey; }
        public String arrivedDefault() { return arrivedDefault; }
        public String fadeHoldSubtitle() { return fadeHoldSubtitle; }
        public String fadeDoneSubtitle() { return fadeDoneSubtitle; }
    }

    public enum Phase {
        WAITING,
        ASCENDING,
        FADING_OUT,
        SWITCHING,
        FADING_IN,
        DESCENDING
    }

    private final UUID playerUuid;
    private final TeleportKind kind;
    private final String homeDisplayName;
    private final Location originLocation;
    private final Location destinationLocation;
    private final boolean bedrockPlayer;
    private double destinationApexY;
    private final CompletableFuture<ServiceResult> resultFuture;
    private final Runnable onArrivalRecorder;
    private final CompletableFuture<Chunk> destinationChunkFuture;

    // 實際起飛位置與最高點（倒數 3 秒結束瞬間鎖定，避免等待期間玩家轉頭導致第 1 幀視角跳回）
    private Location takeoffLocation;
    private double originApexY;

    // 玩家起飛前狀態快照（進入升空階段時記錄）
    private boolean stateCaptured;
    private GameMode originalGameMode;
    private boolean originalAllowFlight;
    private boolean originalFlying;
    private float originalFlySpeed;
    private float originalWalkSpeed;
    private boolean originalInvulnerable;
    private int originalRemainingAir;
    private @Nullable PotionEffect originalBlindness;
    private @Nullable PotionEffect originalDarkness;

    // 動畫執行狀態
    private Phase phase = Phase.WAITING;
    private int phaseTick = 0;
    private boolean switchedToDestination = false;
    private boolean finished = false;
    private @Nullable ItemDisplay cameraEntity;
    private float startAscentPitch;

    public HomeTeleportAnimationSession(
            UUID playerUuid,
            TeleportKind kind,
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
        this.kind = (kind != null) ? kind : TeleportKind.HOME;
        this.homeDisplayName = homeDisplayName;
        this.originLocation = originLocation.clone();
        this.takeoffLocation = originLocation.clone();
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
    public TeleportKind kind() { return kind; }
    public String homeDisplayName() { return homeDisplayName; }
    public Location originLocation() { return originLocation.clone(); }
    public Location takeoffLocation() { return takeoffLocation.clone(); }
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
    public int originalRemainingAir() { return originalRemainingAir; }
    public @Nullable PotionEffect originalBlindness() { return originalBlindness; }
    public @Nullable PotionEffect originalDarkness() { return originalDarkness; }

    public void capturePlayerState(
            Location liveTakeoffLocation,
            double liveOriginApexY,
            GameMode gameMode,
            boolean allowFlight,
            boolean flying,
            float flySpeed,
            float walkSpeed,
            boolean invulnerable,
            int remainingAir,
            @Nullable PotionEffect existingBlindness,
            @Nullable PotionEffect existingDarkness
    ) {
        this.takeoffLocation = liveTakeoffLocation.clone();
        this.originApexY = liveOriginApexY;
        this.originalGameMode = gameMode;
        this.originalAllowFlight = allowFlight;
        this.originalFlying = flying;
        this.originalFlySpeed = flySpeed;
        this.originalWalkSpeed = walkSpeed;
        this.originalInvulnerable = invulnerable;
        this.originalRemainingAir = remainingAir;
        this.originalBlindness = existingBlindness;
        this.originalDarkness = existingDarkness;
        this.startAscentPitch = liveTakeoffLocation.getPitch();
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
    public void setDestinationApexY(double destinationApexY) { this.destinationApexY = destinationApexY; }

    public boolean isFinished() { return finished; }
    public void markFinished() { this.finished = true; }

    public @Nullable ItemDisplay cameraEntity() { return cameraEntity; }
    public void setCameraEntity(@Nullable ItemDisplay cameraEntity) { this.cameraEntity = cameraEntity; }

    public boolean isInFlight() {
        return phase != Phase.WAITING;
    }

    public void completeFuture(ServiceResult result) {
        if (!resultFuture.isDone()) {
            resultFuture.complete(result);
        }
    }
}
