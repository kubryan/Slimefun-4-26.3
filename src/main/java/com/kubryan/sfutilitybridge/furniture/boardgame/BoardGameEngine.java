package com.kubryan.sfutilitybridge.furniture.boardgame;

import com.kubryan.sfutilitybridge.furniture.boardgame.BoardGameModels.BoardGameSnapshot;
import com.kubryan.sfutilitybridge.furniture.boardgame.BoardGameModels.GridCoord;
import com.kubryan.sfutilitybridge.furniture.boardgame.BoardGameModels.MoveResult;

import java.util.Optional;

/**
 * 雙端共用純 Java 桌遊邏輯引擎介面。
 * 所有實作嚴禁依賴 Bukkit／Paper Registry API，供 JUnit 5 直接離線測試。
 */
public interface BoardGameEngine {

    BoardGameType type();

    int rows();

    int cols();

    boolean isSoloMode();

    boolean isVsAi();

    int currentTurnSeat();

    int moveCount();

    /** 套用指定座位玩家在 (row, col) 的落子或翻牌。 */
    MoveResult applyMove(int seatIndex, int row, int col);

    /** 處理記憶翻牌配對失敗後的自動蓋回（其他遊戲無動作）。 */
    default boolean resolvePendingHide() {
        return false;
    }

    /** 計算桌靈 AI 下一步落點（僅支援 AI 的遊戲回傳非空）。 */
    default Optional<GridCoord> computeAiMove(int aiSeatIndex) {
        return Optional.empty();
    }

    /** 檢查目前對局是否已達該遊戲反洗榜有效門檻（AI／單人局一律為 false）。 */
    boolean isStreakEligible(int minMovesThreshold);

    /** 產出不可變盤面快照。 */
    BoardGameSnapshot snapshot();
}
