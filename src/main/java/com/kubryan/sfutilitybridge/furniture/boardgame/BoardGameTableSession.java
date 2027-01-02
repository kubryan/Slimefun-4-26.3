package com.kubryan.sfutilitybridge.furniture.boardgame;

import com.kubryan.sfutilitybridge.furniture.boardgame.BoardGameModels.GridCoord;
import com.kubryan.sfutilitybridge.furniture.boardgame.BoardGameModels.TablePhase;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 單張胡桃木棋盤桌的執行期會話狀態機（主執行緒維護）。
 */
public final class BoardGameTableSession {

    public record PendingCellConfirm(GridCoord coord, long expiresAtMs) {
    }

    private final UUID instanceId;

    private BoardGameType selectedGame = BoardGameType.GOMOKU;
    private TablePhase phase = TablePhase.IDLE;
    private @Nullable BoardGameEngine engine;

    private @Nullable UUID seat0Uuid;
    private String seat0Name = "";
    private @Nullable UUID seat1Uuid;
    private String seat1Name = "";
    private boolean vsAi = false;
    private boolean soloMode = false;

    private long phaseEnteredAtMs = System.currentTimeMillis();
    private long turnStartedAtMs = System.currentTimeMillis();
    private int lastTurnWarnSecond = Integer.MAX_VALUE;
    private long seat0AwaySinceMs = 0L;
    private long seat1AwaySinceMs = 0L;
    private int lastSeat0AwayWarnSec = Integer.MAX_VALUE;
    private int lastSeat1AwayWarnSec = Integer.MAX_VALUE;
    private long pendingHideReadyAtMs = 0L;
    private long aiMoveReadyAtMs = 0L;

    private BoardGameType plaqueDisplayGame = BoardGameType.GOMOKU;
    private long lastPlaqueRotateMs = System.currentTimeMillis();
    private String finishSummary = "";

    private final Map<UUID, PendingCellConfirm> pendingConfirms = new ConcurrentHashMap<>();
    private final Map<UUID, Long> resignConfirmUntilMs = new ConcurrentHashMap<>();
    private @Nullable GridCoord hoveredCell;
    private @Nullable String hoveredHoloButtonId;

    public BoardGameTableSession(UUID instanceId) {
        this.instanceId = instanceId;
    }

    public UUID instanceId() {
        return instanceId;
    }

    public BoardGameType selectedGame() {
        return selectedGame;
    }

    public void setSelectedGame(BoardGameType selectedGame) {
        if (selectedGame != null) {
            this.selectedGame = selectedGame;
            this.plaqueDisplayGame = selectedGame;
            this.lastPlaqueRotateMs = System.currentTimeMillis();
        }
    }

    public TablePhase phase() {
        return phase;
    }

    public @Nullable BoardGameEngine engine() {
        return engine;
    }

    public @Nullable UUID seat0Uuid() {
        return seat0Uuid;
    }

    public String seat0Name() {
        return seat0Name;
    }

    public @Nullable UUID seat1Uuid() {
        return seat1Uuid;
    }

    public String seat1Name() {
        return seat1Name;
    }

    public boolean vsAi() {
        return vsAi;
    }

    public boolean soloMode() {
        return soloMode;
    }

    public long phaseEnteredAtMs() {
        return phaseEnteredAtMs;
    }

    public long turnStartedAtMs() {
        return turnStartedAtMs;
    }

    public int lastTurnWarnSecond() {
        return lastTurnWarnSecond;
    }

    public void setLastTurnWarnSecond(int lastTurnWarnSecond) {
        this.lastTurnWarnSecond = lastTurnWarnSecond;
    }

    public long seat0AwaySinceMs() {
        return seat0AwaySinceMs;
    }

    public void setSeat0AwaySinceMs(long seat0AwaySinceMs) {
        this.seat0AwaySinceMs = seat0AwaySinceMs;
        if (seat0AwaySinceMs == 0L) {
            this.lastSeat0AwayWarnSec = Integer.MAX_VALUE;
        }
    }

    public long seat1AwaySinceMs() {
        return seat1AwaySinceMs;
    }

    public void setSeat1AwaySinceMs(long seat1AwaySinceMs) {
        this.seat1AwaySinceMs = seat1AwaySinceMs;
        if (seat1AwaySinceMs == 0L) {
            this.lastSeat1AwayWarnSec = Integer.MAX_VALUE;
        }
    }

    public int lastSeat0AwayWarnSec() {
        return lastSeat0AwayWarnSec;
    }

    public void setLastSeat0AwayWarnSec(int lastSeat0AwayWarnSec) {
        this.lastSeat0AwayWarnSec = lastSeat0AwayWarnSec;
    }

    public int lastSeat1AwayWarnSec() {
        return lastSeat1AwayWarnSec;
    }

    public void setLastSeat1AwayWarnSec(int lastSeat1AwayWarnSec) {
        this.lastSeat1AwayWarnSec = lastSeat1AwayWarnSec;
    }

    public long pendingHideReadyAtMs() {
        return pendingHideReadyAtMs;
    }

    public void setPendingHideReadyAtMs(long pendingHideReadyAtMs) {
        this.pendingHideReadyAtMs = pendingHideReadyAtMs;
    }

    public long aiMoveReadyAtMs() {
        return aiMoveReadyAtMs;
    }

    public void setAiMoveReadyAtMs(long aiMoveReadyAtMs) {
        this.aiMoveReadyAtMs = aiMoveReadyAtMs;
    }

    public BoardGameType plaqueDisplayGame() {
        return plaqueDisplayGame;
    }

    public void setPlaqueDisplayGame(BoardGameType plaqueDisplayGame, long nowMs) {
        this.plaqueDisplayGame = plaqueDisplayGame;
        this.lastPlaqueRotateMs = nowMs;
    }

    public long lastPlaqueRotateMs() {
        return lastPlaqueRotateMs;
    }

    public String finishSummary() {
        return finishSummary;
    }

    public @Nullable GridCoord hoveredCell() {
        return hoveredCell;
    }

    public void setHoveredCell(@Nullable GridCoord hoveredCell) {
        this.hoveredCell = hoveredCell;
    }

    public @Nullable String hoveredHoloButtonId() {
        return hoveredHoloButtonId;
    }

    public void setHoveredHoloButtonId(@Nullable String hoveredHoloButtonId) {
        this.hoveredHoloButtonId = hoveredHoloButtonId;
    }

    public boolean isParticipant(@Nullable UUID playerUuid) {
        if (playerUuid == null) {
            return false;
        }
        return playerUuid.equals(seat0Uuid) || playerUuid.equals(seat1Uuid);
    }

    /** 回傳玩家座位索引（0 或 1），非參賽者回傳 -1。 */
    public int seatOf(@Nullable UUID playerUuid) {
        if (playerUuid == null) {
            return -1;
        }
        if (playerUuid.equals(seat0Uuid)) {
            return 0;
        }
        if (playerUuid.equals(seat1Uuid)) {
            return 1;
        }
        return -1;
    }

    public String seatName(int seatIndex) {
        if (seatIndex == 0) {
            return seat0Name;
        }
        if (vsAi) {
            return "桌靈 AI";
        }
        return seat1Name;
    }

    public void enterWaiting(UUID hostUuid, String hostName, long nowMs) {
        this.phase = TablePhase.WAITING_OPPONENT;
        this.engine = null;
        this.seat0Uuid = hostUuid;
        this.seat0Name = hostName;
        this.seat1Uuid = null;
        this.seat1Name = "";
        this.vsAi = false;
        this.soloMode = false;
        this.phaseEnteredAtMs = nowMs;
        this.finishSummary = "";
        clearTransientBuffers();
    }

    public void startPlaying(
            BoardGameEngine newEngine,
            UUID p0Uuid,
            String p0Name,
            @Nullable UUID p1Uuid,
            String p1Name,
            boolean isVsAi,
            boolean isSolo,
            long nowMs
    ) {
        this.phase = TablePhase.PLAYING;
        this.engine = newEngine;
        this.selectedGame = newEngine.type();
        this.plaqueDisplayGame = newEngine.type();
        this.seat0Uuid = p0Uuid;
        this.seat0Name = p0Name;
        this.seat1Uuid = p1Uuid;
        this.seat1Name = p1Name;
        this.vsAi = isVsAi;
        this.soloMode = isSolo;
        this.phaseEnteredAtMs = nowMs;
        this.turnStartedAtMs = nowMs;
        this.lastTurnWarnSecond = Integer.MAX_VALUE;
        this.seat0AwaySinceMs = 0L;
        this.seat1AwaySinceMs = 0L;
        this.pendingHideReadyAtMs = 0L;
        this.aiMoveReadyAtMs = 0L;
        this.finishSummary = "";
        clearTransientBuffers();
    }

    public void markTurnStarted(long nowMs) {
        this.turnStartedAtMs = nowMs;
        this.lastTurnWarnSecond = Integer.MAX_VALUE;
        this.pendingConfirms.clear();
    }

    public void enterFinished(String summary, long nowMs) {
        this.phase = TablePhase.FINISHED;
        this.finishSummary = summary == null ? "" : summary;
        this.phaseEnteredAtMs = nowMs;
        this.pendingHideReadyAtMs = 0L;
        this.aiMoveReadyAtMs = 0L;
        clearTransientBuffers();
    }

    public void resetToIdle(long nowMs) {
        this.phase = TablePhase.IDLE;
        this.engine = null;
        this.seat0Uuid = null;
        this.seat0Name = "";
        this.seat1Uuid = null;
        this.seat1Name = "";
        this.vsAi = false;
        this.soloMode = false;
        this.phaseEnteredAtMs = nowMs;
        this.seat0AwaySinceMs = 0L;
        this.seat1AwaySinceMs = 0L;
        this.pendingHideReadyAtMs = 0L;
        this.aiMoveReadyAtMs = 0L;
        this.finishSummary = "";
        clearTransientBuffers();
    }

    public @Nullable PendingCellConfirm getPendingConfirm(UUID playerUuid, long nowMs) {
        PendingCellConfirm confirm = pendingConfirms.get(playerUuid);
        if (confirm == null) {
            return null;
        }
        if (nowMs > confirm.expiresAtMs()) {
            pendingConfirms.remove(playerUuid);
            return null;
        }
        return confirm;
    }

    public void setPendingConfirm(UUID playerUuid, GridCoord coord, long expiresAtMs) {
        pendingConfirms.put(playerUuid, new PendingCellConfirm(coord, expiresAtMs));
    }

    public void clearPendingConfirm(UUID playerUuid) {
        pendingConfirms.remove(playerUuid);
    }

    public boolean consumeOrArmResignConfirm(UUID playerUuid, long nowMs, long windowMs) {
        Long until = resignConfirmUntilMs.get(playerUuid);
        if (until != null && nowMs <= until) {
            resignConfirmUntilMs.remove(playerUuid);
            return true;
        }
        resignConfirmUntilMs.put(playerUuid, nowMs + windowMs);
        return false;
    }

    public void clearTransientBuffers() {
        pendingConfirms.clear();
        resignConfirmUntilMs.clear();
        hoveredCell = null;
        hoveredHoloButtonId = null;
    }
}
