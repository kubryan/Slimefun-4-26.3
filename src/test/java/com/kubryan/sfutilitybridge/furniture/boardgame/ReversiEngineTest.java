package com.kubryan.sfutilitybridge.furniture.boardgame;

import com.kubryan.sfutilitybridge.furniture.boardgame.BoardGameModels.BoardGameSnapshot;
import com.kubryan.sfutilitybridge.furniture.boardgame.BoardGameModels.CellState;
import com.kubryan.sfutilitybridge.furniture.boardgame.BoardGameModels.GridCoord;
import com.kubryan.sfutilitybridge.furniture.boardgame.BoardGameModels.MoveResult;
import org.junit.jupiter.api.Test;

import java.util.Optional;
import java.util.Random;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class ReversiEngineTest {

    @Test
    void initialStateHasFourCenterStonesAndFourLegalBlackMoves() {
        ReversiEngine engine = new ReversiEngine(false, new Random(11));
        BoardGameSnapshot snap = engine.snapshot();
        assertEquals(2, snap.seat0Score());
        assertEquals(2, snap.seat1Score());
        assertEquals(CellState.WHITE, snap.cellAt(3, 3));
        assertEquals(CellState.BLACK, snap.cellAt(3, 4));
        assertEquals(CellState.BLACK, snap.cellAt(4, 3));
        assertEquals(CellState.WHITE, snap.cellAt(4, 4));
        assertEquals(
                Set.of(new GridCoord(2, 3), new GridCoord(3, 2), new GridCoord(4, 5), new GridCoord(5, 4)),
                snap.legalMoves()
        );
    }

    @Test
    void legalMoveFlipsFlankedStonesAndRejectsNonFlankingCell() {
        ReversiEngine engine = new ReversiEngine(false, new Random(12));
        assertFalse(engine.applyMove(0, 0, 0).accepted(), "非夾擊落點應被拒絕");

        MoveResult res = engine.applyMove(0, 2, 3);
        assertTrue(res.accepted());
        assertEquals(1, res.flippedCoords().size());
        assertEquals(new GridCoord(3, 3), res.flippedCoords().get(0));

        BoardGameSnapshot snap = engine.snapshot();
        assertEquals(4, snap.seat0Score());
        assertEquals(1, snap.seat1Score());
        assertEquals(1, snap.currentTurnSeat());
    }

    @Test
    void aiAlwaysSelectsLegalMoveThroughFullSimulatedMatch() {
        ReversiEngine engine = new ReversiEngine(true, new Random(99));
        int safety = 0;
        while (!engine.snapshot().outcome().isFinished() && safety < 100) {
            int seat = engine.currentTurnSeat();
            Optional<GridCoord> move = engine.computeAiMove(seat);
            assertTrue(move.isPresent(), "對局尚未結束且輪到座位 " + seat + " 時必須有合法步");
            MoveResult res = engine.applyMove(seat, move.get().row(), move.get().col());
            assertTrue(res.accepted());
            safety++;
        }
        assertTrue(engine.snapshot().outcome().isFinished(), "雙方對弈應在 64 步內正常結束");
        assertFalse(engine.isStreakEligible(10), "AI 局不得計入連勝");
    }
}
