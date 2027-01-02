package com.kubryan.sfutilitybridge.furniture.boardgame;

import com.kubryan.sfutilitybridge.furniture.boardgame.BoardGameModels.PlayerGameStats;
import com.kubryan.sfutilitybridge.furniture.boardgame.BoardGameModels.StreakUpdateResult;
import com.kubryan.sfutilitybridge.furniture.boardgame.BoardGameModels.TableStreakRecord;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class BoardGameStreakAndRepositoryTest {

    @Test
    void streakPolicyTracksKingsRecordsAndAntiFarming() {
        UUID tableId = UUID.randomUUID();
        UUID alice = UUID.randomUUID();
        UUID bob = UUID.randomUUID();

        TableStreakRecord empty = TableStreakRecord.empty(tableId, BoardGameType.GOMOKU);

        // 未達門檻不計入
        StreakUpdateResult ignored = BoardGameStreakPolicy.applyPvpWin(
                empty, null, null, alice, "Alice", bob, "Bob", BoardGameType.GOMOKU, false, 1000L);
        assertFalse(ignored.countedForStreak());
        assertEquals(0, ignored.tableStreak().currentStreak());

        // Alice 2 連勝成為霸主並創紀錄
        StreakUpdateResult w1 = BoardGameStreakPolicy.applyPvpWin(
                empty, null, null, alice, "Alice", bob, "Bob", BoardGameType.GOMOKU, true, 2000L);
        assertTrue(w1.countedForStreak());
        assertTrue(w1.becameNewTableKing());
        assertTrue(w1.brokeTableRecord());
        assertEquals(1, w1.tableStreak().currentStreak());

        StreakUpdateResult w2 = BoardGameStreakPolicy.applyPvpWin(
                w1.tableStreak(), w1.winnerStats(), w1.loserStats(),
                alice, "Alice", bob, "Bob", BoardGameType.GOMOKU, true, 3000L);
        assertFalse(w2.becameNewTableKing());
        assertTrue(w2.brokeTableRecord());
        assertEquals(2, w2.tableStreak().currentStreak());
        assertEquals(2, w2.tableStreak().bestStreak());
        assertEquals(2, w2.winnerStats().wins());
        assertEquals(2, w2.loserStats().losses());

        // Bob 終結 Alice 連勝：Bob 變 1 連勝新霸主，但歷史最高仍保留 Alice 的 2 連勝
        StreakUpdateResult upset = BoardGameStreakPolicy.applyPvpWin(
                w2.tableStreak(), w2.loserStats(), w2.winnerStats(),
                bob, "Bob", alice, "Alice", BoardGameType.GOMOKU, true, 4000L);
        assertTrue(upset.becameNewTableKing());
        assertFalse(upset.brokeTableRecord());
        assertEquals(bob, upset.tableStreak().currentKingUuid());
        assertEquals(1, upset.tableStreak().currentStreak());
        assertEquals(alice, upset.tableStreak().bestKingUuid());
        assertEquals(2, upset.tableStreak().bestStreak());
        assertEquals(0, upset.loserStats().currentStreak(), "敗者個人連勝應歸零");
        assertEquals(2, upset.loserStats().bestStreak(), "敗者歷史最高連勝應保留");
    }

    @Test
    void soloMemoryBestMovesOnlyUpdatesOnLowerMoveCount() {
        UUID player = UUID.randomUUID();
        PlayerGameStats first = BoardGameStreakPolicy.applySoloMemoryComplete(null, player, "Alex", 14, 100L);
        assertEquals(14, first.soloBestMoves());
        PlayerGameStats slower = BoardGameStreakPolicy.applySoloMemoryComplete(first, player, "Alex", 18, 200L);
        assertEquals(14, slower.soloBestMoves());
        PlayerGameStats faster = BoardGameStreakPolicy.applySoloMemoryComplete(slower, player, "Alex", 11, 300L);
        assertEquals(11, faster.soloBestMoves());
        assertEquals(3, faster.matchesPlayed());
    }

    @Test
    void yamlFallbackRepositoryRoundTripsStreaksAndStats(@TempDir Path tempDir) {
        File yamlFile = tempDir.resolve("boardgames.yml").toFile();
        BoardGameRepository repo = new BoardGameRepository(null, yamlFile);

        UUID tableId = UUID.randomUUID();
        UUID p1 = UUID.randomUUID();
        UUID p2 = UUID.randomUUID();

        TableStreakRecord streak = new TableStreakRecord(
                tableId, BoardGameType.REVERSI, p1, "Steve", 3, p2, "Alex", 5, 123456L);
        PlayerGameStats stats = new PlayerGameStats(
                p1, "Steve", BoardGameType.MEMORY_MATCH, 4, 2, 1, 2, 3, 10, 7, 654321L);

        repo.saveAllToYamlAtomic(List.of(streak), List.of(stats));
        BoardGameRepository.LoadedData loaded = repo.loadAllFromYaml();

        assertEquals(1, loaded.streaks().size());
        assertEquals(streak, loaded.streaks().get(0));
        assertEquals(1, loaded.stats().size());
        assertEquals(stats, loaded.stats().get(0));
    }
}
