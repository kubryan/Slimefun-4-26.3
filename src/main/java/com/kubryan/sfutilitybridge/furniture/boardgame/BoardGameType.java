package com.kubryan.sfutilitybridge.furniture.boardgame;

import java.util.Locale;

/**
 * 胡桃木棋盤桌支援的三款純實體桌面小遊戲類型。
 */
public enum BoardGameType {

    GOMOKU("gomoku", "九路五子棋", 9, 9, 10, true, false),
    REVERSI("reversi", "經典黑白棋", 8, 8, 10, true, false),
    MEMORY_MATCH("memory", "記憶翻牌", 4, 4, 4, false, true);

    private final String id;
    private final String displayName;
    private final int rows;
    private final int cols;
    private final int defaultMinMovesForStreak;
    private final boolean supportsAi;
    private final boolean supportsSolo;

    BoardGameType(
            String id,
            String displayName,
            int rows,
            int cols,
            int defaultMinMovesForStreak,
            boolean supportsAi,
            boolean supportsSolo
    ) {
        this.id = id;
        this.displayName = displayName;
        this.rows = rows;
        this.cols = cols;
        this.defaultMinMovesForStreak = defaultMinMovesForStreak;
        this.supportsAi = supportsAi;
        this.supportsSolo = supportsSolo;
    }

    public String id() {
        return id;
    }

    public String displayName() {
        return displayName;
    }

    public int rows() {
        return rows;
    }

    public int cols() {
        return cols;
    }

    public int defaultMinMovesForStreak() {
        return defaultMinMovesForStreak;
    }

    public boolean supportsAi() {
        return supportsAi;
    }

    public boolean supportsSolo() {
        return supportsSolo;
    }

    public BoardGameType next() {
        BoardGameType[] all = values();
        return all[(ordinal() + 1) % all.length];
    }

    public static BoardGameType parseOrDefault(String raw, BoardGameType fallback) {
        if (raw == null || raw.isBlank()) {
            return fallback;
        }
        String norm = raw.trim().toLowerCase(Locale.ROOT);
        for (BoardGameType type : values()) {
            if (type.id.equals(norm) || type.name().equalsIgnoreCase(norm)) {
                return type;
            }
        }
        return fallback;
    }
}
