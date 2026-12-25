package com.kubryan.sfutilitybridge.ranking;

import com.kubryan.sfutilitybridge.ranking.HonorLeaderboardService.RankCategory;
import com.kubryan.sfutilitybridge.ranking.HonorLeaderboardService.RankEntry;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 跨端榮譽排行榜排序、分類解析、遊玩時數格式化與獎牌標記離線單元測試。
 */
class HonorLeaderboardTest {

    @Test
    void sortsDescendingWithAlphabeticalTieBreakAndSkipsZeroScores() {
        Map<String, Long> scores = new LinkedHashMap<>();
        scores.put("Charlie", 120L);
        scores.put("Alice", 250L);
        scores.put("Bob", 250L);
        scores.put("ZeroPlayer", 0L);
        scores.put("Delta", 90L);

        List<RankEntry> ranked = HonorLeaderboardService.buildRankedByName(scores, 3, v -> v + " 戰力");
        assertEquals(3, ranked.size());
        assertEquals(1, ranked.get(0).rank());
        assertEquals("Alice", ranked.get(0).playerName());
        assertEquals("250 戰力", ranked.get(0).formattedScore());

        assertEquals(2, ranked.get(1).rank());
        assertEquals("Bob", ranked.get(1).playerName());

        assertEquals(3, ranked.get(2).rank());
        assertEquals("Charlie", ranked.get(2).playerName());
    }

    @Test
    void parsesCategoriesAndRespectsMcMmoDefaultFallback() {
        assertEquals(RankCategory.MCMMO_POWER, HonorLeaderboardService.parseCategory(null, true));
        assertEquals(RankCategory.PLAYTIME, HonorLeaderboardService.parseCategory(null, false));
        assertEquals(RankCategory.MCMMO_POWER, HonorLeaderboardService.parseCategory("mcmmo", false));
        assertEquals(RankCategory.MCMMO_POWER, HonorLeaderboardService.parseCategory("戰力", false));
        assertEquals(RankCategory.FISHING_CODEX, HonorLeaderboardService.parseCategory("fish", true));
        assertEquals(RankCategory.GOURMET_CODEX, HonorLeaderboardService.parseCategory("美食", true));
        assertEquals(RankCategory.SFU_QUESTS, HonorLeaderboardService.parseCategory("quests", true));
    }

    @Test
    void formatsPlaytimeAndMedalsCleanly() {
        assertEquals("45 分鐘", HonorLeaderboardService.formatPlaytimeHours(45 * 60L));
        assertEquals("2.5 小時", HonorLeaderboardService.formatPlaytimeHours(9000L));

        assertEquals("🥇", HonorLeaderboardService.medalPrefix(1));
        assertEquals("🥈", HonorLeaderboardService.medalPrefix(2));
        assertEquals("🥉", HonorLeaderboardService.medalPrefix(3));
        assertEquals("#4", HonorLeaderboardService.medalPrefix(4));
    }
}
