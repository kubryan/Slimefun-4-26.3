package com.kubryan.sfutilitybridge.furniture.boardgame;

import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * 客廳桌遊純 Java 不可變資料模型（嚴禁引用 Bukkit / Paper Registry）。
 */
public final class BoardGameModels {

    private BoardGameModels() {
    }

    /** 盤面座標（0-based，row 為由北向南 / 局部 +Z，col 為由西向東 / 局部 +X）。 */
    public record GridCoord(int row, int col) {
        public String label() {
            char colChar = (char) ('A' + Math.max(0, Math.min(25, col)));
            return colChar + String.valueOf(row + 1);
        }
    }

    /** 單格狀態。 */
    public enum CellState {
        EMPTY,
        BLACK,
        WHITE,
        CARD_HIDDEN,
        CARD_REVEALED,
        CARD_MATCHED
    }

    /** 牌桌階段狀態。 */
    public enum TablePhase {
        IDLE,
        WAITING_OPPONENT,
        PLAYING,
        FINISHED
    }

    /** 對局結果。 */
    public enum GameOutcome {
        ONGOING,
        SEAT_0_WIN,
        SEAT_1_WIN,
        DRAW,
        SOLO_COMPLETE;

        public boolean isFinished() {
            return this != ONGOING;
        }
    }

    /** 落子確認模式（Java 預設單擊，基岩預設雙擊同格確認）。 */
    public enum ConfirmMode {
        SINGLE_CLICK("單擊直接落子"),
        DOUBLE_CLICK_CONFIRM("雙擊同格確認");

        private final String displayName;

        ConfirmMode(String displayName) {
            this.displayName = displayName;
        }

        public String displayName() {
            return displayName;
        }

        public ConfirmMode toggled() {
            return this == SINGLE_CLICK ? DOUBLE_CLICK_CONFIRM : SINGLE_CLICK;
        }
    }

    /** 單次落子／翻牌執行結果。 */
    public record MoveResult(
            boolean accepted,
            String message,
            GridCoord placedAt,
            List<GridCoord> flippedCoords,
            boolean turnPassed,
            boolean matchedPair,
            boolean pendingHide,
            GameOutcome outcome
    ) {
        public static MoveResult rejected(String message) {
            return new MoveResult(false, message, null, List.of(), false, false, false, GameOutcome.ONGOING);
        }

        public static MoveResult ok(
                GridCoord placedAt,
                List<GridCoord> flippedCoords,
                boolean turnPassed,
                boolean matchedPair,
                boolean pendingHide,
                GameOutcome outcome,
                String message
        ) {
            return new MoveResult(
                    true,
                    message,
                    placedAt,
                    flippedCoords == null ? List.of() : List.copyOf(flippedCoords),
                    turnPassed,
                    matchedPair,
                    pendingHide,
                    outcome == null ? GameOutcome.ONGOING : outcome
            );
        }
    }

    /** 引擎唯讀快照（供渲染層、投影資訊列與單元測試使用）。 */
    public record BoardGameSnapshot(
            BoardGameType type,
            int rows,
            int cols,
            CellState[][] cells,
            String[][] cardKeys,
            int currentTurnSeat,
            int moveCount,
            int seat0Score,
            int seat1Score,
            GridCoord lastMove,
            Set<GridCoord> legalMoves,
            boolean pendingHide,
            boolean soloMode,
            boolean vsAi,
            GameOutcome outcome
    ) {
        public CellState cellAt(int r, int c) {
            if (r < 0 || r >= rows || c < 0 || c >= cols) {
                return CellState.EMPTY;
            }
            return cells[r][c];
        }

        public String cardKeyAt(int r, int c) {
            if (cardKeys == null || r < 0 || r >= rows || c < 0 || c >= cols) {
                return null;
            }
            return cardKeys[r][c];
        }
    }

    /** 本桌單一遊戲的連勝王與歷史最高紀錄（持久化於 furniture_board_streaks）。 */
    public record TableStreakRecord(
            UUID instanceId,
            BoardGameType gameType,
            UUID currentKingUuid,
            String currentKingName,
            int currentStreak,
            UUID bestKingUuid,
            String bestKingName,
            int bestStreak,
            long updatedAt
    ) {
        public static TableStreakRecord empty(UUID instanceId, BoardGameType gameType) {
            return new TableStreakRecord(instanceId, gameType, null, "", 0, null, "", 0, 0L);
        }

        public boolean hasCurrentKing() {
            return currentKingUuid != null && currentStreak > 0;
        }

        public boolean hasBestRecord() {
            return bestKingUuid != null && bestStreak > 0;
        }
    }

    /** 玩家個人單一遊戲趣味統計（持久化於 furniture_board_player_stats）。 */
    public record PlayerGameStats(
            UUID playerUuid,
            String playerName,
            BoardGameType gameType,
            int wins,
            int losses,
            int draws,
            int currentStreak,
            int bestStreak,
            int soloBestMoves,
            int matchesPlayed,
            long updatedAt
    ) {
        public static PlayerGameStats empty(UUID playerUuid, String playerName, BoardGameType gameType) {
            return new PlayerGameStats(
                    playerUuid,
                    playerName == null ? "" : playerName,
                    gameType,
                    0, 0, 0, 0, 0, 0, 0, 0L
            );
        }
    }

    /** PvP 結算後的牌坊與個人統計更新結果。 */
    public record StreakUpdateResult(
            boolean countedForStreak,
            TableStreakRecord tableStreak,
            PlayerGameStats winnerStats,
            PlayerGameStats loserStats,
            boolean becameNewTableKing,
            boolean brokeTableRecord
    ) {
    }
}
