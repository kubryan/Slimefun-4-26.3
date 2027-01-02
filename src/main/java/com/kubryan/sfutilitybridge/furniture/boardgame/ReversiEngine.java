package com.kubryan.sfutilitybridge.furniture.boardgame;

import com.kubryan.sfutilitybridge.furniture.boardgame.BoardGameModels.BoardGameSnapshot;
import com.kubryan.sfutilitybridge.furniture.boardgame.BoardGameModels.CellState;
import com.kubryan.sfutilitybridge.furniture.boardgame.BoardGameModels.GameOutcome;
import com.kubryan.sfutilitybridge.furniture.boardgame.BoardGameModels.GridCoord;
import com.kubryan.sfutilitybridge.furniture.boardgame.BoardGameModels.MoveResult;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Random;
import java.util.Set;

/**
 * 8×8 標準黑白棋（Reversi / Othello）引擎（純 Java，回傳依距離排序之骨牌翻轉鏈並內建輕量 Alpha-Beta 桌靈 AI）。
 */
public final class ReversiEngine implements BoardGameEngine {

    public static final int SIZE = 8;

    private static final int[][] DIRECTIONS = {
            {-1, -1}, {-1, 0}, {-1, 1},
            {0, -1},           {0, 1},
            {1, -1},  {1, 0},  {1, 1}
    };

    private static final int[][] POSITION_WEIGHTS = {
            {120, -25,  20,   5,   5,  20, -25, 120},
            {-25, -45,  -5,  -5,  -5,  -5, -45, -25},
            { 20,  -5,  15,   3,   3,  15,  -5,  20},
            {  5,  -5,   3,   3,   3,   3,  -5,   5},
            {  5,  -5,   3,   3,   3,   3,  -5,   5},
            { 20,  -5,  15,   3,   3,  15,  -5,  20},
            {-25, -45,  -5,  -5,  -5,  -5, -45, -25},
            {120, -25,  20,   5,   5,  20, -25, 120}
    };

    private final CellState[][] board = new CellState[SIZE][SIZE];
    private final boolean vsAi;
    private final Random random;

    private int currentTurnSeat = 0; // 0 = BLACK, 1 = WHITE
    private int moveCount = 0;
    private GridCoord lastMove = null;
    private GameOutcome outcome = GameOutcome.ONGOING;

    public ReversiEngine(boolean vsAi) {
        this(vsAi, new Random());
    }

    public ReversiEngine(boolean vsAi, Random random) {
        this.vsAi = vsAi;
        this.random = random != null ? random : new Random();
        for (int r = 0; r < SIZE; r++) {
            for (int c = 0; c < SIZE; c++) {
                board[r][c] = CellState.EMPTY;
            }
        }
        // 標準黑白棋開局中央 4 子
        board[3][3] = CellState.WHITE;
        board[3][4] = CellState.BLACK;
        board[4][3] = CellState.BLACK;
        board[4][4] = CellState.WHITE;
    }

    @Override
    public BoardGameType type() {
        return BoardGameType.REVERSI;
    }

    @Override
    public int rows() {
        return SIZE;
    }

    @Override
    public int cols() {
        return SIZE;
    }

    @Override
    public boolean isSoloMode() {
        return false;
    }

    @Override
    public boolean isVsAi() {
        return vsAi;
    }

    @Override
    public int currentTurnSeat() {
        return currentTurnSeat;
    }

    @Override
    public int moveCount() {
        return moveCount;
    }

    @Override
    public MoveResult applyMove(int seatIndex, int row, int col) {
        if (outcome.isFinished()) {
            return MoveResult.rejected("本局已經結束");
        }
        if (seatIndex != currentTurnSeat) {
            return MoveResult.rejected("還沒輪到你落子");
        }
        if (!inBounds(row, col)) {
            return MoveResult.rejected("落點超出 8×8 棋盤範圍");
        }
        if (board[row][col] != CellState.EMPTY) {
            return MoveResult.rejected("此格已有棋子");
        }

        CellState myStone = stoneOf(seatIndex);
        List<GridCoord> flips = collectFlips(board, row, col, myStone);
        if (flips.isEmpty()) {
            return MoveResult.rejected("此格無法夾擊任何對手棋子，請點選有微光提示的合法格");
        }

        // 依距離落子點由近到遠排序，供渲染層做骨牌式延遲翻轉
        flips.sort(Comparator.comparingInt(c -> Math.max(Math.abs(c.row() - row), Math.abs(c.col() - col))));

        board[row][col] = myStone;
        for (GridCoord f : flips) {
            board[f.row()][f.col()] = myStone;
        }
        moveCount++;
        GridCoord placed = new GridCoord(row, col);
        lastMove = placed;

        int opponentSeat = 1 - seatIndex;
        Set<GridCoord> oppMoves = findLegalMoves(board, stoneOf(opponentSeat));
        if (!oppMoves.isEmpty()) {
            currentTurnSeat = opponentSeat;
            return MoveResult.ok(placed, flips, false, false, false, GameOutcome.ONGOING,
                    "翻轉 " + flips.size() + " 顆棋子");
        }

        // 對手無合法步，檢查己方是否還有步可走
        Set<GridCoord> myNextMoves = findLegalMoves(board, myStone);
        if (!myNextMoves.isEmpty()) {
            currentTurnSeat = seatIndex;
            return MoveResult.ok(placed, flips, true, false, false, GameOutcome.ONGOING,
                    "對手無合法落點，自動讓步繼續由你行動！");
        }

        // 雙方皆無合法步，依棋子數結算
        int blacks = countStones(board, CellState.BLACK);
        int whites = countStones(board, CellState.WHITE);
        if (blacks > whites) {
            outcome = GameOutcome.SEAT_0_WIN;
        } else if (whites > blacks) {
            outcome = GameOutcome.SEAT_1_WIN;
        } else {
            outcome = GameOutcome.DRAW;
        }
        return MoveResult.ok(placed, flips, false, false, false, outcome,
                "終局結算：黑 " + blacks + " vs 白 " + whites);
    }

    @Override
    public Optional<GridCoord> computeAiMove(int aiSeatIndex) {
        if (outcome.isFinished() || aiSeatIndex != currentTurnSeat) {
            return Optional.empty();
        }
        CellState aiStone = stoneOf(aiSeatIndex);
        Set<GridCoord> legal = findLegalMoves(board, aiStone);
        if (legal.isEmpty()) {
            return Optional.empty();
        }

        int bestScore = Integer.MIN_VALUE;
        List<GridCoord> bestMoves = new ArrayList<>();
        for (GridCoord move : legal) {
            CellState[][] sim = copyBoard(board);
            applyToBoard(sim, move.row(), move.col(), aiStone);
            int score = minimax(sim, 2, Integer.MIN_VALUE, Integer.MAX_VALUE, false, aiStone);
            if (score > bestScore) {
                bestScore = score;
                bestMoves.clear();
                bestMoves.add(move);
            } else if (score == bestScore) {
                bestMoves.add(move);
            }
        }
        return Optional.of(bestMoves.get(random.nextInt(bestMoves.size())));
    }

    @Override
    public boolean isStreakEligible(int minMovesThreshold) {
        if (vsAi) {
            return false;
        }
        return moveCount >= Math.max(1, minMovesThreshold);
    }

    @Override
    public BoardGameSnapshot snapshot() {
        CellState[][] copy = copyBoard(board);
        int blacks = countStones(board, CellState.BLACK);
        int whites = countStones(board, CellState.WHITE);
        Set<GridCoord> legal = outcome.isFinished()
                ? Set.of()
                : Collections.unmodifiableSet(findLegalMoves(board, stoneOf(currentTurnSeat)));
        return new BoardGameSnapshot(
                BoardGameType.REVERSI,
                SIZE,
                SIZE,
                copy,
                null,
                currentTurnSeat,
                moveCount,
                blacks,
                whites,
                lastMove,
                legal,
                false,
                false,
                vsAi,
                outcome
        );
    }

    private int minimax(
            CellState[][] state,
            int depth,
            int alpha,
            int beta,
            boolean maximizing,
            CellState aiStone
    ) {
        CellState oppStone = opposite(aiStone);
        Set<GridCoord> aiMoves = findLegalMoves(state, aiStone);
        Set<GridCoord> oppMoves = findLegalMoves(state, oppStone);
        if (depth == 0 || (aiMoves.isEmpty() && oppMoves.isEmpty())) {
            return evaluateBoard(state, aiStone, aiMoves.size(), oppMoves.size());
        }

        if (maximizing) {
            if (aiMoves.isEmpty()) {
                return minimax(state, depth - 1, alpha, beta, false, aiStone);
            }
            int value = Integer.MIN_VALUE;
            for (GridCoord move : aiMoves) {
                CellState[][] next = copyBoard(state);
                applyToBoard(next, move.row(), move.col(), aiStone);
                value = Math.max(value, minimax(next, depth - 1, alpha, beta, false, aiStone));
                alpha = Math.max(alpha, value);
                if (beta <= alpha) {
                    break;
                }
            }
            return value;
        } else {
            if (oppMoves.isEmpty()) {
                return minimax(state, depth - 1, alpha, beta, true, aiStone);
            }
            int value = Integer.MAX_VALUE;
            for (GridCoord move : oppMoves) {
                CellState[][] next = copyBoard(state);
                applyToBoard(next, move.row(), move.col(), oppStone);
                value = Math.min(value, minimax(next, depth - 1, alpha, beta, true, aiStone));
                beta = Math.min(beta, value);
                if (beta <= alpha) {
                    break;
                }
            }
            return value;
        }
    }

    private static int evaluateBoard(CellState[][] state, CellState aiStone, int aiMobility, int oppMobility) {
        CellState oppStone = opposite(aiStone);
        int posScore = 0;
        int aiCount = 0;
        int oppCount = 0;
        for (int r = 0; r < SIZE; r++) {
            for (int c = 0; c < SIZE; c++) {
                if (state[r][c] == aiStone) {
                    posScore += POSITION_WEIGHTS[r][c];
                    aiCount++;
                } else if (state[r][c] == oppStone) {
                    posScore -= POSITION_WEIGHTS[r][c];
                    oppCount++;
                }
            }
        }
        int totalPieces = aiCount + oppCount;
        if (aiMobility == 0 && oppMobility == 0) {
            return (aiCount - oppCount) * 1000;
        }
        // 後盤（>= 50 子）加重子數差，前中盤重位置與行動力
        int pieceWeight = totalPieces >= 50 ? 12 : 2;
        return posScore + (aiMobility - oppMobility) * 14 + (aiCount - oppCount) * pieceWeight;
    }

    private static void applyToBoard(CellState[][] state, int row, int col, CellState stone) {
        List<GridCoord> flips = collectFlips(state, row, col, stone);
        state[row][col] = stone;
        for (GridCoord f : flips) {
            state[f.row()][f.col()] = stone;
        }
    }

    private static Set<GridCoord> findLegalMoves(CellState[][] state, CellState stone) {
        Set<GridCoord> result = new LinkedHashSet<>();
        for (int r = 0; r < SIZE; r++) {
            for (int c = 0; c < SIZE; c++) {
                if (state[r][c] == CellState.EMPTY && !collectFlips(state, r, c, stone).isEmpty()) {
                    result.add(new GridCoord(r, c));
                }
            }
        }
        return result;
    }

    private static List<GridCoord> collectFlips(CellState[][] state, int row, int col, CellState stone) {
        CellState opp = opposite(stone);
        List<GridCoord> total = new ArrayList<>();
        for (int[] dir : DIRECTIONS) {
            List<GridCoord> line = new ArrayList<>();
            int r = row + dir[0];
            int c = col + dir[1];
            while (inBounds(r, c) && state[r][c] == opp) {
                line.add(new GridCoord(r, c));
                r += dir[0];
                c += dir[1];
            }
            if (!line.isEmpty() && inBounds(r, c) && state[r][c] == stone) {
                total.addAll(line);
            }
        }
        return total;
    }

    private static int countStones(CellState[][] state, CellState target) {
        int count = 0;
        for (int r = 0; r < SIZE; r++) {
            for (int c = 0; c < SIZE; c++) {
                if (state[r][c] == target) {
                    count++;
                }
            }
        }
        return count;
    }

    private static CellState[][] copyBoard(CellState[][] src) {
        CellState[][] dst = new CellState[SIZE][SIZE];
        for (int r = 0; r < SIZE; r++) {
            System.arraycopy(src[r], 0, dst[r], 0, SIZE);
        }
        return dst;
    }

    private static CellState stoneOf(int seatIndex) {
        return seatIndex == 0 ? CellState.BLACK : CellState.WHITE;
    }

    private static CellState opposite(CellState stone) {
        return stone == CellState.BLACK ? CellState.WHITE : CellState.BLACK;
    }

    private static boolean inBounds(int r, int c) {
        return r >= 0 && r < SIZE && c >= 0 && c < SIZE;
    }
}
