package com.kubryan.sfutilitybridge.furniture.boardgame;

import com.kubryan.sfutilitybridge.furniture.boardgame.BoardGameModels.BoardGameSnapshot;
import com.kubryan.sfutilitybridge.furniture.boardgame.BoardGameModels.CellState;
import com.kubryan.sfutilitybridge.furniture.boardgame.BoardGameModels.GameOutcome;
import com.kubryan.sfutilitybridge.furniture.boardgame.BoardGameModels.GridCoord;
import com.kubryan.sfutilitybridge.furniture.boardgame.BoardGameModels.MoveResult;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Random;
import java.util.Set;

/**
 * 9×9 九路五子棋引擎（純 Java，內建毫秒級啟發式桌靈 AI）。
 */
public final class GomokuEngine implements BoardGameEngine {

    public static final int SIZE = 9;
    public static final int WIN_LENGTH = 5;

    private static final int[][] DIRECTIONS = {
            {0, 1},
            {1, 0},
            {1, 1},
            {1, -1}
    };

    private final CellState[][] board = new CellState[SIZE][SIZE];
    private final boolean vsAi;
    private final Random random;

    private int currentTurnSeat = 0; // 0 = BLACK, 1 = WHITE
    private int moveCount = 0;
    private int blackCount = 0;
    private int whiteCount = 0;
    private GridCoord lastMove = null;
    private GameOutcome outcome = GameOutcome.ONGOING;

    public GomokuEngine(boolean vsAi) {
        this(vsAi, new Random());
    }

    public GomokuEngine(boolean vsAi, Random random) {
        this.vsAi = vsAi;
        this.random = random != null ? random : new Random();
        for (int r = 0; r < SIZE; r++) {
            for (int c = 0; c < SIZE; c++) {
                board[r][c] = CellState.EMPTY;
            }
        }
    }

    @Override
    public BoardGameType type() {
        return BoardGameType.GOMOKU;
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
            return MoveResult.rejected("落點超出 9×9 棋盤範圍");
        }
        if (board[row][col] != CellState.EMPTY) {
            return MoveResult.rejected("此格已有棋子");
        }

        CellState stone = (seatIndex == 0) ? CellState.BLACK : CellState.WHITE;
        board[row][col] = stone;
        moveCount++;
        if (seatIndex == 0) {
            blackCount++;
        } else {
            whiteCount++;
        }
        GridCoord coord = new GridCoord(row, col);
        lastMove = coord;

        if (isWinningMove(row, col, stone)) {
            outcome = (seatIndex == 0) ? GameOutcome.SEAT_0_WIN : GameOutcome.SEAT_1_WIN;
            return MoveResult.ok(coord, List.of(), false, false, false, outcome, "五子連線獲勝！");
        }

        if (moveCount >= SIZE * SIZE) {
            outcome = GameOutcome.DRAW;
            return MoveResult.ok(coord, List.of(), false, false, false, outcome, "棋盤已滿，雙方和局！");
        }

        currentTurnSeat = 1 - currentTurnSeat;
        return MoveResult.ok(coord, List.of(), false, false, false, GameOutcome.ONGOING, "落子成功");
    }

    @Override
    public Optional<GridCoord> computeAiMove(int aiSeatIndex) {
        if (outcome.isFinished() || aiSeatIndex != currentTurnSeat) {
            return Optional.empty();
        }
        CellState aiStone = (aiSeatIndex == 0) ? CellState.BLACK : CellState.WHITE;
        CellState humanStone = (aiSeatIndex == 0) ? CellState.WHITE : CellState.BLACK;

        if (moveCount == 0) {
            return Optional.of(new GridCoord(SIZE / 2, SIZE / 2));
        }

        List<GridCoord> candidates = collectCandidateCells();
        if (candidates.isEmpty()) {
            return Optional.empty();
        }

        // 1. 優先檢查一步必勝
        for (GridCoord cand : candidates) {
            board[cand.row()][cand.col()] = aiStone;
            boolean wins = isWinningMove(cand.row(), cand.col(), aiStone);
            board[cand.row()][cand.col()] = CellState.EMPTY;
            if (wins) {
                return Optional.of(cand);
            }
        }

        // 2. 次優先堵死對手一步必勝
        for (GridCoord cand : candidates) {
            board[cand.row()][cand.col()] = humanStone;
            boolean oppWins = isWinningMove(cand.row(), cand.col(), humanStone);
            board[cand.row()][cand.col()] = CellState.EMPTY;
            if (oppWins) {
                return Optional.of(cand);
            }
        }

        // 3. 啟發式權重評分（攻守平衡 + 中心偏置）
        double bestScore = Double.NEGATIVE_INFINITY;
        List<GridCoord> bestList = new ArrayList<>();
        double center = (SIZE - 1) / 2.0;

        for (GridCoord cand : candidates) {
            double attack = evaluatePoint(cand.row(), cand.col(), aiStone);
            double defend = evaluatePoint(cand.row(), cand.col(), humanStone);
            double centerBonus = 12.0 - (Math.abs(cand.row() - center) + Math.abs(cand.col() - center)) * 2.0;
            double total = attack * 1.12 + defend * 1.0 + centerBonus;
            if (total > bestScore + 1e-6) {
                bestScore = total;
                bestList.clear();
                bestList.add(cand);
            } else if (Math.abs(total - bestScore) <= 1e-6) {
                bestList.add(cand);
            }
        }

        return Optional.of(bestList.get(random.nextInt(bestList.size())));
    }

    @Override
    public boolean isStreakEligible(int minMovesThreshold) {
        if (vsAi) {
            return false;
        }
        int threshold = Math.max(1, minMovesThreshold);
        return moveCount >= threshold;
    }

    @Override
    public BoardGameSnapshot snapshot() {
        CellState[][] copy = new CellState[SIZE][SIZE];
        Set<GridCoord> legal = new LinkedHashSet<>();
        for (int r = 0; r < SIZE; r++) {
            for (int c = 0; c < SIZE; c++) {
                copy[r][c] = board[r][c];
                if (!outcome.isFinished() && board[r][c] == CellState.EMPTY) {
                    legal.add(new GridCoord(r, c));
                }
            }
        }
        return new BoardGameSnapshot(
                BoardGameType.GOMOKU,
                SIZE,
                SIZE,
                copy,
                null,
                currentTurnSeat,
                moveCount,
                blackCount,
                whiteCount,
                lastMove,
                Collections.unmodifiableSet(legal),
                false,
                false,
                vsAi,
                outcome
        );
    }

    private List<GridCoord> collectCandidateCells() {
        boolean[][] marked = new boolean[SIZE][SIZE];
        List<GridCoord> list = new ArrayList<>();
        for (int r = 0; r < SIZE; r++) {
            for (int c = 0; c < SIZE; c++) {
                if (board[r][c] == CellState.EMPTY) {
                    continue;
                }
                for (int dr = -2; dr <= 2; dr++) {
                    for (int dc = -2; dc <= 2; dc++) {
                        int nr = r + dr;
                        int nc = c + dc;
                        if (inBounds(nr, nc) && board[nr][nc] == CellState.EMPTY && !marked[nr][nc]) {
                            marked[nr][nc] = true;
                            list.add(new GridCoord(nr, nc));
                        }
                    }
                }
            }
        }
        if (list.isEmpty()) {
            for (int r = 0; r < SIZE; r++) {
                for (int c = 0; c < SIZE; c++) {
                    if (board[r][c] == CellState.EMPTY) {
                        list.add(new GridCoord(r, c));
                    }
                }
            }
        }
        return list;
    }

    private double evaluatePoint(int row, int col, CellState stone) {
        double score = 0.0;
        for (int[] dir : DIRECTIONS) {
            int count = 1;
            int openEnds = 0;

            int r = row + dir[0];
            int c = col + dir[1];
            while (inBounds(r, c) && board[r][c] == stone) {
                count++;
                r += dir[0];
                c += dir[1];
            }
            if (inBounds(r, c) && board[r][c] == CellState.EMPTY) {
                openEnds++;
            }

            r = row - dir[0];
            c = col - dir[1];
            while (inBounds(r, c) && board[r][c] == stone) {
                count++;
                r -= dir[0];
                c -= dir[1];
            }
            if (inBounds(r, c) && board[r][c] == CellState.EMPTY) {
                openEnds++;
            }

            score += patternScore(count, openEnds);
        }
        return score;
    }

    private static double patternScore(int count, int openEnds) {
        if (count >= 5) {
            return 100_000.0;
        }
        if (openEnds == 0) {
            return 0.0;
        }
        return switch (count) {
            case 4 -> (openEnds == 2) ? 12_000.0 : 2_200.0;
            case 3 -> (openEnds == 2) ? 1_600.0 : 260.0;
            case 2 -> (openEnds == 2) ? 180.0 : 35.0;
            default -> (openEnds == 2) ? 14.0 : 4.0;
        };
    }

    private boolean isWinningMove(int row, int col, CellState stone) {
        for (int[] dir : DIRECTIONS) {
            int count = 1;
            count += countDirection(row, col, dir[0], dir[1], stone);
            count += countDirection(row, col, -dir[0], -dir[1], stone);
            if (count >= WIN_LENGTH) {
                return true;
            }
        }
        return false;
    }

    private int countDirection(int row, int col, int dr, int dc, CellState stone) {
        int count = 0;
        int r = row + dr;
        int c = col + dc;
        while (inBounds(r, c) && board[r][c] == stone) {
            count++;
            r += dr;
            c += dc;
        }
        return count;
    }

    private static boolean inBounds(int r, int c) {
        return r >= 0 && r < SIZE && c >= 0 && c < SIZE;
    }
}
