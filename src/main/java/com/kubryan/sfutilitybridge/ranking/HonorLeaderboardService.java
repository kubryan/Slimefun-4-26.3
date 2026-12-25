package com.kubryan.sfutilitybridge.ranking;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.land.PlayerLandProfile;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.Statistic;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;

/**
 * 跨端榮譽排行榜聚合服務（純榮譽無經濟，串接 mcMMO 戰力、有效遊玩時數、釣魚圖鑑、美食圖鑑與 SFU 任務）。
 */
public final class HonorLeaderboardService {

    public enum RankCategory {
        MCMMO_POWER(
                "mcmmo",
                "mcMMO 總戰力",
                Material.NETHERITE_SWORD,
                2,
                Material.RED_STAINED_GLASS_PANE,
                "整合 mcMMO 技能總戰力排行"
        ),
        PLAYTIME(
                "playtime",
                "有效遊玩時數",
                Material.CLOCK,
                3,
                Material.LIGHT_BLUE_STAINED_GLASS_PANE,
                "累積活躍在線時長排行（排除掛機）"
        ),
        FISHING_CODEX(
                "fishing",
                "生態釣魚圖鑑",
                Material.TROPICAL_FISH,
                4,
                Material.CYAN_STAINED_GLASS_PANE,
                "已解鎖生態魚種數量排行"
        ),
        GOURMET_CODEX(
                "gourmet",
                "美食料理圖鑑",
                Material.COOKED_SALMON,
                5,
                Material.ORANGE_STAINED_GLASS_PANE,
                "跨插件品嚐解鎖料理數量排行"
        ),
        SFU_QUESTS(
                "quests",
                "開荒任務進度",
                Material.WRITABLE_BOOK,
                6,
                Material.LIME_STAINED_GLASS_PANE,
                "SFU 開荒任務完成領獎數排行"
        );

        private final String key;
        private final String displayName;
        private final Material icon;
        private final int tabSlot;
        private final Material accentPane;
        private final String description;

        RankCategory(
                String key,
                String displayName,
                Material icon,
                int tabSlot,
                Material accentPane,
                String description
        ) {
            this.key = key;
            this.displayName = displayName;
            this.icon = icon;
            this.tabSlot = tabSlot;
            this.accentPane = accentPane;
            this.description = description;
        }

        public String key() {
            return key;
        }

        public String displayName() {
            return displayName;
        }

        public Material icon() {
            return icon;
        }

        public int tabSlot() {
            return tabSlot;
        }

        public Material accentPane() {
            return accentPane;
        }

        public String description() {
            return description;
        }

        public static @Nullable RankCategory fromTabSlot(int slot) {
            for (RankCategory cat : values()) {
                if (cat.tabSlot == slot) {
                    return cat;
                }
            }
            return null;
        }
    }

    public record RankEntry(
            int rank,
            @Nullable UUID playerUuid,
            String playerName,
            long score,
            String formattedScore
    ) {
    }

    public record LeaderboardSnapshot(
            RankCategory category,
            boolean available,
            String unavailableReason,
            List<RankEntry> topEntries,
            int totalParticipants,
            @Nullable RankEntry viewerEntry
    ) {
    }

    private HonorLeaderboardService() {
    }

    public static LeaderboardSnapshot query(
            SFUtilityBridge plugin,
            RankCategory category,
            int limit,
            @Nullable UUID viewerUuid,
            @Nullable String viewerName
    ) {
        int safeLimit = Math.clamp(limit, 1, 25);
        return switch (category) {
            case MCMMO_POWER -> queryMcMmo(plugin, safeLimit, viewerUuid, viewerName);
            case PLAYTIME -> queryPlaytime(plugin, safeLimit, viewerUuid);
            case FISHING_CODEX -> queryFishing(plugin, safeLimit, viewerUuid);
            case GOURMET_CODEX -> queryGourmet(plugin, safeLimit, viewerUuid);
            case SFU_QUESTS -> queryQuests(plugin, safeLimit, viewerUuid);
        };
    }

    private static LeaderboardSnapshot queryMcMmo(
            SFUtilityBridge plugin,
            int limit,
            @Nullable UUID viewerUuid,
            @Nullable String viewerName
    ) {
        var mcmmo = plugin.getMcMmoBridgeManager();
        if (mcmmo == null || !mcmmo.isAvailable()) {
            return new LeaderboardSnapshot(RankCategory.MCMMO_POWER, false, "伺服器目前未安裝或未啟用 mcMMO。", List.of(), 0, null);
        }
        Map<String, Long> scores = mcmmo.readPowerLeaderboard(Math.max(limit, 50));
        List<RankEntry> rankedAll = buildRankedByName(scores, scores.size(), v -> String.format(Locale.ROOT, "%,d 戰力", v));
        List<RankEntry> top = rankedAll.size() > limit ? rankedAll.subList(0, limit) : rankedAll;
        RankEntry viewerEntry = findViewerByNameOrUuid(rankedAll, viewerUuid, viewerName);
        return new LeaderboardSnapshot(RankCategory.MCMMO_POWER, true, null, top, rankedAll.size(), viewerEntry);
    }

    private static LeaderboardSnapshot queryPlaytime(SFUtilityBridge plugin, int limit, @Nullable UUID viewerUuid) {
        Map<UUID, Long> scores = new LinkedHashMap<>();
        var cm = plugin.getClaimManager();
        if (cm != null) {
            for (PlayerLandProfile profile : cm.getAllProfilesSnapshot()) {
                if (profile.activePlaytimeSeconds() > 0L) {
                    scores.put(profile.playerUuid(), profile.activePlaytimeSeconds());
                }
            }
        }
        // 若領地未啟用或無紀錄，補上在線玩家原版遊玩時數作為備援
        if (scores.isEmpty()) {
            for (Player p : Bukkit.getOnlinePlayers()) {
                long sec = p.getStatistic(Statistic.PLAY_ONE_MINUTE) / 20L;
                if (sec > 0L) {
                    scores.put(p.getUniqueId(), sec);
                }
            }
        }
        return buildUuidSnapshot(RankCategory.PLAYTIME, scores, limit, viewerUuid, HonorLeaderboardService::formatPlaytimeHours);
    }

    private static LeaderboardSnapshot queryFishing(SFUtilityBridge plugin, int limit, @Nullable UUID viewerUuid) {
        var fm = plugin.getFishingManager();
        if (fm == null || !fm.isFeatureEnabled()) {
            return new LeaderboardSnapshot(RankCategory.FISHING_CODEX, false, "生態釣魚系統目前未啟用。", List.of(), 0, null);
        }
        int totalFish = com.kubryan.sfutilitybridge.fishing.FishSpecies.getActiveSpecies().size();
        Map<UUID, Long> scores = new LinkedHashMap<>();
        for (var e : fm.getRepository().getAllUniqueUnlockedCounts().entrySet()) {
            scores.put(e.getKey(), e.getValue().longValue());
        }
        return buildUuidSnapshot(RankCategory.FISHING_CODEX, scores, limit, viewerUuid,
                v -> v + " / " + totalFish + " 種魚");
    }

    private static LeaderboardSnapshot queryGourmet(SFUtilityBridge plugin, int limit, @Nullable UUID viewerUuid) {
        var gm = plugin.getGourmetCodexManager();
        if (gm == null || !gm.isEnabled()) {
            return new LeaderboardSnapshot(RankCategory.GOURMET_CODEX, false, "美食料理圖鑑目前未啟用。", List.of(), 0, null);
        }
        int totalDishes = gm.getTotalCount();
        Map<UUID, Long> scores = new LinkedHashMap<>();
        for (var e : gm.getRepository().getAllUnlockedCountsInCatalog(gm.getCatalog()).entrySet()) {
            scores.put(e.getKey(), e.getValue().longValue());
        }
        return buildUuidSnapshot(RankCategory.GOURMET_CODEX, scores, limit, viewerUuid,
                v -> v + " / " + totalDishes + " 道料理");
    }

    private static LeaderboardSnapshot queryQuests(SFUtilityBridge plugin, int limit, @Nullable UUID viewerUuid) {
        var qm = plugin.getQuestManager();
        if (qm == null || !qm.isFeatureEnabled()) {
            return new LeaderboardSnapshot(RankCategory.SFU_QUESTS, false, "SFU 開荒任務書目前未啟用。", List.of(), 0, null);
        }
        int totalQuests = qm.getTotalQuestCount();
        Map<UUID, Long> scores = new LinkedHashMap<>();
        for (var e : qm.getAllClaimedQuestCounts().entrySet()) {
            scores.put(e.getKey(), e.getValue().longValue());
        }
        return buildUuidSnapshot(RankCategory.SFU_QUESTS, scores, limit, viewerUuid,
                v -> v + " / " + totalQuests + " 項任務");
    }

    private static LeaderboardSnapshot buildUuidSnapshot(
            RankCategory category,
            Map<UUID, Long> scoresByUuid,
            int limit,
            @Nullable UUID viewerUuid,
            Function<Long, String> formatter
    ) {
        List<Map.Entry<UUID, Long>> sorted = new ArrayList<>(scoresByUuid.entrySet());
        sorted.sort(Comparator.<Map.Entry<UUID, Long>>comparingLong(Map.Entry::getValue).reversed()
                .thenComparing(e -> resolvePlayerName(e.getKey()), String.CASE_INSENSITIVE_ORDER));

        List<RankEntry> top = new ArrayList<>(Math.min(limit, sorted.size()));
        RankEntry viewerEntry = null;
        for (int i = 0; i < sorted.size(); i++) {
            UUID uid = sorted.get(i).getKey();
            long score = sorted.get(i).getValue();
            int rank = i + 1;
            if (rank <= limit || uid.equals(viewerUuid)) {
                RankEntry entry = new RankEntry(rank, uid, resolvePlayerName(uid), score, formatter.apply(score));
                if (rank <= limit) {
                    top.add(entry);
                }
                if (uid.equals(viewerUuid)) {
                    viewerEntry = entry;
                }
            }
        }
        return new LeaderboardSnapshot(category, true, null, List.copyOf(top), sorted.size(), viewerEntry);
    }

    private static @Nullable RankEntry findViewerByNameOrUuid(
            List<RankEntry> entries,
            @Nullable UUID viewerUuid,
            @Nullable String viewerName
    ) {
        if (viewerUuid == null && (viewerName == null || viewerName.isBlank())) {
            return null;
        }
        for (RankEntry e : entries) {
            if (viewerUuid != null && viewerUuid.equals(e.playerUuid())) {
                return e;
            }
            if (viewerName != null && e.playerName().equalsIgnoreCase(viewerName)) {
                return e;
            }
        }
        return null;
    }

    private static String resolvePlayerName(UUID uuid) {
        Player online = Bukkit.getPlayer(uuid);
        if (online != null) {
            return online.getName();
        }
        OfflinePlayer op = Bukkit.getOfflinePlayer(uuid);
        String name = op.getName();
        return (name != null && !name.isBlank()) ? name : uuid.toString().substring(0, 8);
    }

    // =========================================================================
    // 純邏輯靜態方法（供離線 JUnit 5 單元測試安全驗證）
    // =========================================================================

    public static List<RankEntry> buildRankedByName(
            Map<String, Long> scoresByName,
            int limit,
            Function<Long, String> formatter
    ) {
        if (scoresByName == null || scoresByName.isEmpty() || limit <= 0) {
            return List.of();
        }
        List<Map.Entry<String, Long>> list = new ArrayList<>();
        for (Map.Entry<String, Long> e : scoresByName.entrySet()) {
            if (e.getKey() != null && !e.getKey().isBlank() && e.getValue() != null && e.getValue() > 0L) {
                list.add(e);
            }
        }
        list.sort(Comparator.<Map.Entry<String, Long>>comparingLong(Map.Entry::getValue).reversed()
                .thenComparing(Map.Entry::getKey, String.CASE_INSENSITIVE_ORDER));

        int bound = Math.min(limit, list.size());
        List<RankEntry> out = new ArrayList<>(bound);
        for (int i = 0; i < bound; i++) {
            var e = list.get(i);
            out.add(new RankEntry(i + 1, null, e.getKey(), e.getValue(), formatter.apply(e.getValue())));
        }
        return List.copyOf(out);
    }

    public static RankCategory parseCategory(@Nullable String raw, boolean mcmmoAvailable) {
        if (raw == null || raw.isBlank()) {
            return mcmmoAvailable ? RankCategory.MCMMO_POWER : RankCategory.PLAYTIME;
        }
        String norm = raw.trim().toLowerCase(Locale.ROOT);
        return switch (norm) {
            case "mcmmo", "power", "skills", "skill", "戰力" -> RankCategory.MCMMO_POWER;
            case "playtime", "time", "hours", "時數", "遊玩" -> RankCategory.PLAYTIME;
            case "fishing", "fish", "釣魚" -> RankCategory.FISHING_CODEX;
            case "gourmet", "food", "cooking", "美食" -> RankCategory.GOURMET_CODEX;
            case "quests", "quest", "任務" -> RankCategory.SFU_QUESTS;
            default -> mcmmoAvailable ? RankCategory.MCMMO_POWER : RankCategory.PLAYTIME;
        };
    }

    public static String formatPlaytimeHours(long totalSeconds) {
        long safe = Math.max(0L, totalSeconds);
        if (safe < 3600L) {
            long mins = Math.max(1L, safe / 60L);
            return mins + " 分鐘";
        }
        double hours = safe / 3600.0;
        return String.format(Locale.ROOT, "%.1f 小時", hours);
    }

    public static String medalPrefix(int rank) {
        return switch (rank) {
            case 1 -> "🥇";
            case 2 -> "🥈";
            case 3 -> "🥉";
            default -> "#" + rank;
        };
    }
}
