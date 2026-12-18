package com.kubryan.sfutilitybridge.teleport;

import com.kubryan.sfutilitybridge.service.ServiceResult;
import org.bukkit.Chunk;
import org.bukkit.Location;
import org.bukkit.scheduler.BukkitTask;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * 非 TECH_ANCHOR 主題（次元裂隙／櫻花暗影瞬身／星艦量子分解）與 3 秒原地預覽的統一狀態容器。
 */
final class CustomTeleportSession {

    private final UUID playerUuid;
    private final HomeTeleportAnimationSession.TeleportKind kind;
    private final String targetDisplayName;
    private final TeleportAnimationTheme theme;
    private final RiftColorPreset riftColor;
    private final StepStylePreset stepStyle;
    private final Location origin;
    private final @Nullable Location destination;
    private final boolean previewOnly;
    private final @Nullable CompletableFuture<Chunk> chunkFuture;
    private final @Nullable CompletableFuture<ServiceResult> resultFuture;
    private final @Nullable Runnable onArrivalRecorder;

    private BukkitTask task;
    private boolean finished;
    private boolean teleported;
    private boolean invisibilityApplied;

    CustomTeleportSession(
            UUID playerUuid,
            HomeTeleportAnimationSession.TeleportKind kind,
            String targetDisplayName,
            TeleportAnimationTheme theme,
            RiftColorPreset riftColor,
            StepStylePreset stepStyle,
            Location origin,
            @Nullable Location destination,
            boolean previewOnly,
            @Nullable CompletableFuture<Chunk> chunkFuture,
            @Nullable CompletableFuture<ServiceResult> resultFuture,
            @Nullable Runnable onArrivalRecorder
    ) {
        this.playerUuid = playerUuid;
        this.kind = kind;
        this.targetDisplayName = targetDisplayName;
        this.theme = theme;
        this.riftColor = riftColor;
        this.stepStyle = stepStyle;
        this.origin = origin;
        this.destination = destination;
        this.previewOnly = previewOnly;
        this.chunkFuture = chunkFuture;
        this.resultFuture = resultFuture;
        this.onArrivalRecorder = onArrivalRecorder;
    }

    UUID playerUuid() { return playerUuid; }
    HomeTeleportAnimationSession.TeleportKind kind() { return kind; }
    String targetDisplayName() { return targetDisplayName; }
    TeleportAnimationTheme theme() { return theme; }
    RiftColorPreset riftColor() { return riftColor; }
    StepStylePreset stepStyle() { return stepStyle; }
    Location origin() { return origin; }
    @Nullable Location destination() { return destination; }
    boolean isPreviewOnly() { return previewOnly; }
    @Nullable CompletableFuture<Chunk> chunkFuture() { return chunkFuture; }
    @Nullable CompletableFuture<ServiceResult> resultFuture() { return resultFuture; }
    @Nullable Runnable onArrivalRecorder() { return onArrivalRecorder; }

    void setTask(@Nullable BukkitTask task) { this.task = task; }
    @Nullable BukkitTask task() { return task; }

    boolean isFinished() { return finished; }
    void markFinished() { this.finished = true; }

    boolean isTeleported() { return teleported; }
    void markTeleported() { this.teleported = true; }

    boolean isInvisibilityApplied() { return invisibilityApplied; }
    void setInvisibilityApplied(boolean applied) { this.invisibilityApplied = applied; }

    void cancelTask() {
        if (task != null && !task.isCancelled()) {
            task.cancel();
        }
        task = null;
    }
}
