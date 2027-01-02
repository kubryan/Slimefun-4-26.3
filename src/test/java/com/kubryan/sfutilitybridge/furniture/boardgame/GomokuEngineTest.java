package com.kubryan.sfutilitybridge.furniture.boardgame;

import com.kubryan.sfutilitybridge.furniture.boardgame.BoardGameModels.GameOutcome;
import com.kubryan.sfutilitybridge.furniture.boardgame.BoardGameModels.GridCoord;
import com.kubryan.sfutilitybridge.furniture.boardgame.BoardGameModels.MoveResult;
import org.junit.jupiter.api.Test;

import java.util.Optional;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

class GomokuEngineTest {

    @Test
    void detectsDiagonalFiveInARowAndRejectsFurtherMoves() {
        GomokuEngine engine = new GomokuEngine(false, new Random(42));
        // 黑子走 (0,0),(1,1),(2,2),(3,3),(4,4)；白子走 (0,8),(1,8),(2,8),(3,8)
        for (int i = 0; i < 4; i++) {
            assertTrue(engine.applyMove(0, i, i).accepted());
            assertTrue(engine.applyMove(1, i, 8).accepted());
        }
        MoveResult win = engine.applyMove(0, 4, 4);
        assertTrue(win.accepted());
        assertEquals(GameOutcome.SEAT_0_WIN, win.outcome());
        assertEquals(new GridCoord(4, 4), engine.snapshot().lastMove());

        // 終局後不可再落子
        assertFalse(engine.applyMove(1, 5, 8).accepted());
    }

    @Test
    void rejectsWrongTurnOccupiedAndOutOfBounds() {
        GomokuEngine engine = new GomokuEngine(false, new Random(7));
        assertFalse(engine.applyMove(1, 4, 4).accepted(), "黑子先手，白子不應可下");
        assertFalse(engine.applyMove(0, -1, 0).accepted());
        assertFalse(engine.applyMove(0, 9, 0).accepted());

        assertTrue(engine.applyMove(0, 4, 4).accepted());
        assertFalse(engine.applyMove(1, 4, 4).accepted(), "不可覆蓋已有棋子");
    }

    @Test
    void aiBlocksImmediateFourInARowThreat() {
        GomokuEngine engine = new GomokuEngine(true, new Random(1));
        // 黑子（玩家）在 row=4 連成 4 顆：(4,1),(4,2),(4,3),(4,4)，且 (4,0) 被白子堵住 → 白子 AI 必須堵 (4,5)
        assertTrue(engine.applyMove(0, 4, 1).accepted());
        assertTrue(engine.applyMove(1, 4, 0).accepted());
        assertTrue(engine.applyMove(0, 4, 2).accepted());
        assertTrue(engine.applyMove(1, 0, 0).accepted());
        assertTrue(engine.applyMove(0, 4, 3).accepted());
        assertTrue(engine.applyMove(1, 0, 1).accepted());
        assertTrue(engine.applyMove(0, 4, 4).accepted());

        Optional<GridCoord> aiMove = engine.computeAiMove(1);
        assertTrue(aiMove.isPresent());
        assertEquals(new GridCoord(4, 5), aiMove.get(), "桌靈 AI 必須立即堵死對手衝四成五點");
    }

    @Test
    void streakEligibilityRespectsThresholdAndExcludesAi() {
        GomokuEngine pvp = new GomokuEngine(false, new Random(3));
        GomokuEngine vsAi = new GomokuEngine(true, new Random(3));

        for (int i = 0; i < 9; i++) {
            int seat = i % 2;
            int r = i / 9;
            int c = i % 9;
            assertTrue(pvp.applyMove(seat, r, c).accepted());
            assertTrue(vsAi.applyMove(seat, r, c).accepted());
        }
        assertFalse(pvp.isStreakEligible(10), "滿 9 手尚未達 10 手門檻");
        assertTrue(pvp.applyMove(1, 1, 0).accepted());
        assertTrue(pvp.isStreakEligible(10), "PvP 滿 10 手應可計入連勝");

        assertTrue(vsAi.applyMove(1, 1, 0).accepted());
        assertFalse(vsAi.isStreakEligible(10), "AI 陪玩局永遠不計入 PvP 連勝");
    }
}
