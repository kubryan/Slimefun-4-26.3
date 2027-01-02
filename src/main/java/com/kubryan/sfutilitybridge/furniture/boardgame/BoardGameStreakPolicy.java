package com.kubryan.sfutilitybridge.furniture.boardgame;

import com.kubryan.sfutilitybridge.furniture.boardgame.BoardGameModels.PlayerGameStats;
import com.kubryan.sfutilitybridge.furniture.boardgame.BoardGameModels.StreakUpdateResult;
import com.kubryan.sfutilitybridge.furniture.boardgame.BoardGameModels.TableStreakRecord;

import java.util.UUID;

/**
 * 分遊戲連勝牌坊與個人趣味統計純邏輯結算規則（供 JUnit 5 離線驗證）。
 */
public final class BoardGameStreakPolicy {

    private BoardGameStreakPolicy() {
    }

    /**
     * 結算 PvP 分出勝負之對局（若未達防洗榜門檻，不計入連勝與勝負統計）。
     */
    public static StreakUpdateResult applyPvpWin(
            TableStreakRecord currentTable,
            PlayerGameStats winnerPrev,
            PlayerGameStats loserPrev,
            UUID winnerUuid,
            String winnerName,
            UUID loserUuid,
            String loserName,
            BoardGameType gameType,
            boolean eligible,
            long nowMillis
    ) {
        String safeWinnerName = safeName(winnerName, winnerUuid);
        String safeLoserName = safeName(loserName, loserUuid);

        TableStreakRecord tableBase = currentTable != null
                ? currentTable
                : TableStreakRecord.empty(UUID.randomUUID(), gameType);
        PlayerGameStats winBase = winnerPrev != null
                ? winnerPrev
                : PlayerGameStats.empty(winnerUuid, safeWinnerName, gameType);
        PlayerGameStats loseBase = loserPrev != null
                ? loserPrev
                : PlayerGameStats.empty(loserUuid, safeLoserName, gameType);

        if (!eligible || winnerUuid == null || loserUuid == null || winnerUuid.equals(loserUuid)) {
            return new StreakUpdateResult(false, tableBase, winBase, loseBase, false, false);
        }

        // 1. 更新本桌連勝牌坊
        boolean sameKing = winnerUuid.equals(tableBase.currentKingUuid());
        int nextTableStreak = sameKing ? (tableBase.currentStreak() + 1) : 1;
        boolean becameNewKing = !sameKing;

        UUID nextBestUuid = tableBase.bestKingUuid();
        String nextBestName = tableBase.bestKingName();
        int nextBestStreak = tableBase.bestStreak();
        boolean brokeRecord = false;
        if (nextTableStreak > nextBestStreak) {
            nextBestUuid = winnerUuid;
            nextBestName = safeWinnerName;
            nextBestStreak = nextTableStreak;
            brokeRecord = true;
        }

        TableStreakRecord updatedTable = new TableStreakRecord(
                tableBase.instanceId(),
                gameType,
                winnerUuid,
                safeWinnerName,
                nextTableStreak,
                nextBestUuid,
                nextBestName,
                nextBestStreak,
                nowMillis
        );

        // 2. 更新勝者個人統計
        int nextWinStreak = winBase.currentStreak() + 1;
        int nextWinBest = Math.max(winBase.bestStreak(), nextWinStreak);
        PlayerGameStats updatedWinner = new PlayerGameStats(
                winnerUuid,
                safeWinnerName,
                gameType,
                winBase.wins() + 1,
                winBase.losses(),
                winBase.draws(),
                nextWinStreak,
                nextWinBest,
                winBase.soloBestMoves(),
                winBase.matchesPlayed() + 1,
                nowMillis
        );

        // 3. 更新敗者個人統計（個人連勝歸零）
        PlayerGameStats updatedLoser = new PlayerGameStats(
                loserUuid,
                safeLoserName,
                gameType,
                loseBase.wins(),
                loseBase.losses() + 1,
                loseBase.draws(),
                0,
                loseBase.bestStreak(),
                loseBase.soloBestMoves(),
                loseBase.matchesPlayed() + 1,
                nowMillis
        );

        return new StreakUpdateResult(
                true,
                updatedTable,
                updatedWinner,
                updatedLoser,
                becameNewKing,
                brokeRecord
        );
    }

    /** 結算 PvP 和局（達門檻才累計 draws 與 matchesPlayed，不打斷現任本桌連勝王）。 */
    public static PlayerGameStats applyPvpDraw(
            PlayerGameStats prev,
            UUID playerUuid,
            String playerName,
            BoardGameType gameType,
            boolean eligible,
            long nowMillis
    ) {
        String safe = safeName(playerName, playerUuid);
        PlayerGameStats base = prev != null ? prev : PlayerGameStats.empty(playerUuid, safe, gameType);
        if (!eligible || playerUuid == null) {
            return base;
        }
        return new PlayerGameStats(
                playerUuid,
                safe,
                gameType,
                base.wins(),
                base.losses(),
                base.draws() + 1,
                base.currentStreak(),
                base.bestStreak(),
                base.soloBestMoves(),
                base.matchesPlayed() + 1,
                nowMillis
        );
    }

    /** 結算單人記憶翻牌完成步數（不影響連勝王，僅更新個人最佳步數）。 */
    public static PlayerGameStats applySoloMemoryComplete(
            PlayerGameStats prev,
            UUID playerUuid,
            String playerName,
            int totalMoves,
            long nowMillis
    ) {
        String safe = safeName(playerName, playerUuid);
        PlayerGameStats base = prev != null ? prev : PlayerGameStats.empty(playerUuid, safe, BoardGameType.MEMORY_MATCH);
        if (playerUuid == null || totalMoves <= 0) {
            return base;
        }
        int nextBest = (base.soloBestMoves() <= 0)
                ? totalMoves
                : Math.min(base.soloBestMoves(), totalMoves);
        return new PlayerGameStats(
                playerUuid,
                safe,
                BoardGameType.MEMORY_MATCH,
                base.wins(),
                base.losses(),
                base.draws(),
                base.currentStreak(),
                base.bestStreak(),
                nextBest,
                base.matchesPlayed() + 1,
                nowMillis
        );
    }

    private static String safeName(String name, UUID uuid) {
        if (name != null && !name.isBlank()) {
            return name.trim();
        }
        return uuid != null ? uuid.toString().substring(0, 8) : "未知玩家";
    }
}
