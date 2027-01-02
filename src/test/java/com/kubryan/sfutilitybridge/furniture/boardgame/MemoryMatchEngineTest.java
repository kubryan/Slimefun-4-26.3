package com.kubryan.sfutilitybridge.furniture.boardgame;

import com.kubryan.sfutilitybridge.furniture.boardgame.BoardGameModels.BoardGameSnapshot;
import com.kubryan.sfutilitybridge.furniture.boardgame.BoardGameModels.CellState;
import com.kubryan.sfutilitybridge.furniture.boardgame.BoardGameModels.GameOutcome;
import com.kubryan.sfutilitybridge.furniture.boardgame.BoardGameModels.MoveResult;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class MemoryMatchEngineTest {

    private static String[][] fixedDeck() {
        return new String[][]{
                {"DIAMOND", "DIAMOND", "EMERALD", "EMERALD"},
                {"SLIME_BALL", "SLIME_BALL", "NETHER_STAR", "NETHER_STAR"},
                {"GOLD_INGOT", "GOLD_INGOT", "COPPER_INGOT", "COPPER_INGOT"},
                {"HONEYCOMB", "HONEYCOMB", "ECHO_SHARD", "ECHO_SHARD"}
        };
    }

    @Test
    void hiddenCardsDoNotLeakKeysInSnapshot() {
        MemoryMatchEngine engine = new MemoryMatchEngine(false, fixedDeck());
        BoardGameSnapshot snap = engine.snapshot();
        for (int r = 0; r < 4; r++) {
            for (int c = 0; c < 4; c++) {
                assertEquals(CellState.CARD_HIDDEN, snap.cellAt(r, c));
                assertNull(snap.cardKeyAt(r, c), "未翻開卡牌不應於快照暴露圖案 Key");
            }
        }
    }

    @Test
    void pvpMatchKeepsTurnAndMismatchLocksUntilResolve() {
        MemoryMatchEngine engine = new MemoryMatchEngine(false, fixedDeck());

        // Seat 0 配對 (0,0) & (0,1) → 成功且保留回合
        assertTrue(engine.applyMove(0, 0, 0).accepted());
        MoveResult match = engine.applyMove(0, 0, 1);
        assertTrue(match.accepted());
        assertTrue(match.matchedPair());
        assertFalse(match.pendingHide());
        assertEquals(0, engine.currentTurnSeat(), "翻中應可連續翻牌");
        assertEquals(1, engine.snapshot().seat0Score());

        // Seat 0 翻錯 (0,2)=EMERALD & (1,0)=SLIME_BALL → 進入 pendingHide
        assertTrue(engine.applyMove(0, 0, 2).accepted());
        MoveResult miss = engine.applyMove(0, 1, 0);
        assertTrue(miss.accepted());
        assertFalse(miss.matchedPair());
        assertTrue(miss.pendingHide());

        // 蓋回前鎖定不允許再翻
        assertFalse(engine.applyMove(0, 1, 1).accepted());
        assertFalse(engine.applyMove(1, 1, 1).accepted());

        assertTrue(engine.resolvePendingHide());
        assertEquals(1, engine.currentTurnSeat(), "翻錯蓋回後應輪換至對手");
        assertEquals(CellState.CARD_HIDDEN, engine.snapshot().cellAt(0, 2));
        assertEquals(CellState.CARD_HIDDEN, engine.snapshot().cellAt(1, 0));
    }

    @Test
    void soloCompleteCountsMovesAndExcludesPvpStreak() {
        MemoryMatchEngine solo = new MemoryMatchEngine(true, fixedDeck());
        for (int r = 0; r < 4; r++) {
            assertTrue(solo.applyMove(0, r, 0).accepted());
            assertTrue(solo.applyMove(0, r, 1).accepted());
            assertTrue(solo.applyMove(0, r, 2).accepted());
            MoveResult last = solo.applyMove(0, r, 3);
            assertTrue(last.accepted());
            if (r == 3) {
                assertEquals(GameOutcome.SOLO_COMPLETE, last.outcome());
            }
        }
        assertEquals(8, solo.moveCount());
        assertFalse(solo.isStreakEligible(4), "單人挑戰不得計入 PvP 連勝");
    }
}
