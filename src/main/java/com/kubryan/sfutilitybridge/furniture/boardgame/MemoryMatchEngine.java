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
import java.util.Random;
import java.util.Set;

/**
 * 4×4 記憶翻牌引擎（16 張牌／8 對 Slimefun 與原版精選圖示，支援單人計步挑戰與雙人輪流搶對數）。
 */
public final class MemoryMatchEngine implements BoardGameEngine {

    public static final int SIZE = 4;
    public static final int TOTAL_PAIRS = 8;

    /** 高辨識度純字串材質／Slimefun 圖示卡池（不觸發 Paper Registry）。 */
    public static final List<String> DEFAULT_CARD_POOL = List.of(
            "SLIME_BALL",
            "DIAMOND",
            "EMERALD",
            "AMETHYST_SHARD",
            "GOLDEN_APPLE",
            "BLAZE_POWDER",
            "ENDER_PEARL",
            "MAGMA_CREAM",
            "NETHER_STAR",
            "HEART_OF_THE_SEA",
            "HONEYCOMB",
            "PRISMARINE_CRYSTALS",
            "COPPER_INGOT",
            "ECHO_SHARD",
            "GLOWSTONE_DUST",
            "REDSTONE",
            "LAPIS_LAZULI",
            "GOLD_INGOT"
    );

    private final String[][] cards = new String[SIZE][SIZE];
    private final CellState[][] states = new CellState[SIZE][SIZE];
    private final boolean soloMode;

    private int currentTurnSeat = 0;
    private int moveCount = 0;       // 已完成的翻牌回合數（每翻開兩張計為 1 步）
    private int matchedPairsTotal = 0;
    private int seat0Pairs = 0;
    private int seat1Pairs = 0;
    private GridCoord firstPick = null;
    private GridCoord secondPick = null;
    private boolean pendingHide = false;
    private GridCoord lastMove = null;
    private GameOutcome outcome = GameOutcome.ONGOING;

    public MemoryMatchEngine(boolean soloMode) {
        this(soloMode, new Random());
    }

    public MemoryMatchEngine(boolean soloMode, Random random) {
        this.soloMode = soloMode;
        Random rng = random != null ? random : new Random();
        List<String> pool = new ArrayList<>(DEFAULT_CARD_POOL);
        Collections.shuffle(pool, rng);
        List<String> deck = new ArrayList<>(SIZE * SIZE);
        for (int i = 0; i < TOTAL_PAIRS; i++) {
            String key = pool.get(i);
            deck.add(key);
            deck.add(key);
        }
        Collections.shuffle(deck, rng);
        int idx = 0;
        for (int r = 0; r < SIZE; r++) {
            for (int c = 0; c < SIZE; c++) {
                cards[r][c] = deck.get(idx++);
                states[r][c] = CellState.CARD_HIDDEN;
            }
        }
    }

    /** 供單元測試使用：注入固定 4×4 牌面驗證配對／連翻／和局等邊界案例。 */
    public MemoryMatchEngine(boolean soloMode, String[][] fixedDeck) {
        this.soloMode = soloMode;
        if (fixedDeck == null || fixedDeck.length != SIZE) {
            throw new IllegalArgumentException("fixedDeck must be 4x4");
        }
        for (int r = 0; r < SIZE; r++) {
            if (fixedDeck[r] == null || fixedDeck[r].length != SIZE) {
                throw new IllegalArgumentException("fixedDeck row " + r + " must have length 4");
            }
            for (int c = 0; c < SIZE; c++) {
                cards[r][c] = fixedDeck[r][c];
                states[r][c] = CellState.CARD_HIDDEN;
            }
        }
    }

    @Override
    public BoardGameType type() {
        return BoardGameType.MEMORY_MATCH;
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
        return soloMode;
    }

    @Override
    public boolean isVsAi() {
        return false;
    }

    @Override
    public int currentTurnSeat() {
        return currentTurnSeat;
    }

    @Override
    public int moveCount() {
        return moveCount;
    }

    public int matchedPairsTotal() {
        return matchedPairsTotal;
    }

    @Override
    public MoveResult applyMove(int seatIndex, int row, int col) {
        if (outcome.isFinished()) {
            return MoveResult.rejected("本局已經結束");
        }
        if (pendingHide) {
            return MoveResult.rejected("請稍候，未配對的卡牌即將蓋回");
        }
        if (seatIndex != currentTurnSeat) {
            return MoveResult.rejected("還沒輪到你翻牌");
        }
        if (!inBounds(row, col)) {
            return MoveResult.rejected("座標超出 4×4 牌面範圍");
        }
        if (states[row][col] != CellState.CARD_HIDDEN) {
            return MoveResult.rejected("這張牌已經翻開了");
        }

        GridCoord pick = new GridCoord(row, col);
        states[row][col] = CellState.CARD_REVEALED;
        lastMove = pick;

        // 本回合第一張牌
        if (firstPick == null) {
            firstPick = pick;
            return MoveResult.ok(pick, List.of(), false, false, false, GameOutcome.ONGOING, "翻開第一張牌");
        }

        // 本回合第二張牌
        secondPick = pick;
        moveCount++;
        String firstKey = cards[firstPick.row()][firstPick.col()];
        String secondKey = cards[secondPick.row()][secondPick.col()];

        if (firstKey.equals(secondKey)) {
            states[firstPick.row()][firstPick.col()] = CellState.CARD_MATCHED;
            states[secondPick.row()][secondPick.col()] = CellState.CARD_MATCHED;
            List<GridCoord> pair = List.of(firstPick, secondPick);
            firstPick = null;
            secondPick = null;
            matchedPairsTotal++;
            if (seatIndex == 0) {
                seat0Pairs++;
            } else {
                seat1Pairs++;
            }

            if (matchedPairsTotal >= TOTAL_PAIRS) {
                if (soloMode) {
                    outcome = GameOutcome.SOLO_COMPLETE;
                    return MoveResult.ok(pick, pair, false, true, false, outcome,
                            "全數配對完成！共使用 " + moveCount + " 步");
                }
                if (seat0Pairs > seat1Pairs) {
                    outcome = GameOutcome.SEAT_0_WIN;
                } else if (seat1Pairs > seat0Pairs) {
                    outcome = GameOutcome.SEAT_1_WIN;
                } else {
                    outcome = GameOutcome.DRAW;
                }
                return MoveResult.ok(pick, pair, false, true, false, outcome,
                        "全數配對完成！" + seat0Pairs + " : " + seat1Pairs);
            }

            // 翻中可連翻，回合不切換
            return MoveResult.ok(pick, pair, false, true, false, GameOutcome.ONGOING,
                    soloMode ? "配對成功！" : "配對成功！可連續翻牌");
        }

        // 配對失敗，鎖定等待 1.2 秒蓋回
        pendingHide = true;
        return MoveResult.ok(pick, List.of(firstPick, secondPick), false, false, true, GameOutcome.ONGOING,
                "圖案不同，即將蓋回");
    }

    @Override
    public boolean resolvePendingHide() {
        if (!pendingHide) {
            return false;
        }
        if (firstPick != null && states[firstPick.row()][firstPick.col()] == CellState.CARD_REVEALED) {
            states[firstPick.row()][firstPick.col()] = CellState.CARD_HIDDEN;
        }
        if (secondPick != null && states[secondPick.row()][secondPick.col()] == CellState.CARD_REVEALED) {
            states[secondPick.row()][secondPick.col()] = CellState.CARD_HIDDEN;
        }
        firstPick = null;
        secondPick = null;
        pendingHide = false;
        if (!soloMode) {
            currentTurnSeat = 1 - currentTurnSeat;
        }
        return true;
    }

    @Override
    public boolean isStreakEligible(int minPairsThreshold) {
        if (soloMode) {
            return false;
        }
        return matchedPairsTotal >= Math.max(1, minPairsThreshold);
    }

    @Override
    public BoardGameSnapshot snapshot() {
        CellState[][] stateCopy = new CellState[SIZE][SIZE];
        String[][] keyCopy = new String[SIZE][SIZE];
        Set<GridCoord> legal = new LinkedHashSet<>();
        for (int r = 0; r < SIZE; r++) {
            for (int c = 0; c < SIZE; c++) {
                stateCopy[r][c] = states[r][c];
                // 僅公開已翻開或已配對的圖案 Key，蓋牌維持隱藏（避免外漏）
                keyCopy[r][c] = (states[r][c] == CellState.CARD_HIDDEN) ? null : cards[r][c];
                if (!outcome.isFinished() && !pendingHide && states[r][c] == CellState.CARD_HIDDEN) {
                    legal.add(new GridCoord(r, c));
                }
            }
        }
        return new BoardGameSnapshot(
                BoardGameType.MEMORY_MATCH,
                SIZE,
                SIZE,
                stateCopy,
                keyCopy,
                currentTurnSeat,
                moveCount,
                seat0Pairs,
                seat1Pairs,
                lastMove,
                Collections.unmodifiableSet(legal),
                pendingHide,
                soloMode,
                false,
                outcome
        );
    }

    private static boolean inBounds(int r, int c) {
        return r >= 0 && r < SIZE && c >= 0 && c < SIZE;
    }
}
