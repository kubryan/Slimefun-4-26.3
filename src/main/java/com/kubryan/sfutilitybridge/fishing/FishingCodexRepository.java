package com.kubryan.sfutilitybridge.fishing;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.database.DatabaseManager;
import com.kubryan.sfutilitybridge.database.DatabaseMigration;
import com.kubryan.sfutilitybridge.database.DatabaseType;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;

/**
 * 釣魚圖鑑、最大尺寸紀錄、稱號選擇與排行榜資料庫儲存層（SQLite / MySQL 雙支援）。
 */
public final class FishingCodexRepository {

    public record CodexEntry(
            UUID playerId,
            String playerName,
            FishSpecies species,
            int catchCount,
            double maxSizeCm,
            long firstCaughtAt
    ) {
    }

    public record CatchUpdateResult(boolean firstDiscovery, boolean newPersonalRecord, int totalUniqueUnlocked) {
    }

    private static final String CODEX_TABLE = "fishing_codex";
    private static final String PROFILE_TABLE = "fishing_profiles";

    private final SFUtilityBridge plugin;
    /** playerId -> (species -> entry) */
    private final Map<UUID, Map<FishSpecies, CodexEntry>> codexCache = new ConcurrentHashMap<>();
    /** playerId -> selectedTitleId (null or "" means hidden) */
    private final Map<UUID, String> selectedTitleCache = new ConcurrentHashMap<>();
    private volatile boolean dbReady = false;

    public FishingCodexRepository(SFUtilityBridge plugin) {
        this.plugin = plugin;
    }

    public Map<UUID, Integer> getAllUniqueUnlockedCounts() {
        Map<UUID, Integer> counts = new HashMap<>(codexCache.size());
        for (Map.Entry<UUID, Map<FishSpecies, CodexEntry>> entry : codexCache.entrySet()) {
            int unique = entry.getValue().size();
            if (unique > 0) {
                counts.put(entry.getKey(), unique);
            }
        }
        return counts;
    }

    public void initialize() {
        DatabaseManager db = plugin.getDatabaseManager();
        if (db == null || !db.isAvailable()) {
            dbReady = false;
            return;
        }
        try {
            db.registerMigrations(List.of(new DatabaseMigration() {
                @Override
                public String moduleId() {
                    return "fishing_codex";
                }

                @Override
                public int version() {
                    return 1;
                }

                @Override
                public String description() {
                    return "Create fishing_codex and fishing_profiles tables";
                }

                @Override
                public void migrate(MigrationContext ctx) throws SQLException {
                    String t1 = ctx.table(CODEX_TABLE);
                    String t2 = ctx.table(PROFILE_TABLE);
                    String sql1 = "CREATE TABLE IF NOT EXISTS " + ctx.dialect().quote(t1) + " ("
                            + "`player_uuid` VARCHAR(36) NOT NULL, "
                            + "`player_name` VARCHAR(64) NOT NULL, "
                            + "`fish_id` VARCHAR(64) NOT NULL, "
                            + "`catch_count` INT NOT NULL, "
                            + "`max_size_cm` DOUBLE NOT NULL, "
                            + "`first_caught_at` BIGINT NOT NULL, "
                            + "PRIMARY KEY (`player_uuid`, `fish_id`)"
                            + ")" + ctx.dialect().tableOptions();
                    String sql2 = "CREATE TABLE IF NOT EXISTS " + ctx.dialect().quote(t2) + " ("
                            + "`player_uuid` VARCHAR(36) NOT NULL PRIMARY KEY, "
                            + "`selected_title` VARCHAR(64) NOT NULL, "
                            + "`updated_at` BIGINT NOT NULL"
                            + ")" + ctx.dialect().tableOptions();
                    try (Statement st = ctx.connection().createStatement()) {
                        st.execute(sql1);
                        st.execute(sql2);
                    }
                }
            }));
            loadAllSync(db);
            dbReady = true;
        } catch (Exception ex) {
            dbReady = false;
            plugin.getLogger().log(Level.WARNING, "初始化釣魚圖鑑資料表失敗，改用記憶體快取", ex);
        }
    }

    private void loadAllSync(DatabaseManager db) {
        String t1 = db.table(CODEX_TABLE);
        String t2 = db.table(PROFILE_TABLE);
        db.withConnection(conn -> {
            try (PreparedStatement ps = conn.prepareStatement(
                    "SELECT `player_uuid`, `player_name`, `fish_id`, `catch_count`, `max_size_cm`, `first_caught_at` FROM "
                            + db.getDialect().quote(t1));
                 ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    try {
                        UUID uid = UUID.fromString(rs.getString(1));
                        String name = rs.getString(2);
                        FishSpecies sp = FishSpecies.fromId(rs.getString(3));
                        if (sp == null) continue;
                        CodexEntry entry = new CodexEntry(uid, name, sp, rs.getInt(4), rs.getDouble(5), rs.getLong(6));
                        codexCache.computeIfAbsent(uid, k -> new ConcurrentHashMap<>()).put(sp, entry);
                    } catch (IllegalArgumentException ignored) {
                    }
                }
            }
            try (PreparedStatement ps = conn.prepareStatement(
                    "SELECT `player_uuid`, `selected_title` FROM " + db.getDialect().quote(t2));
                 ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    try {
                        UUID uid = UUID.fromString(rs.getString(1));
                        selectedTitleCache.put(uid, rs.getString(2));
                    } catch (IllegalArgumentException ignored) {
                    }
                }
            }
            return null;
        });
    }

    public CatchUpdateResult recordCatch(UUID playerId, String playerName, FishSpecies species, double sizeCm) {
        Map<FishSpecies, CodexEntry> playerMap = codexCache.computeIfAbsent(playerId, k -> new ConcurrentHashMap<>());
        CodexEntry prev = playerMap.get(species);
        boolean first = (prev == null);
        boolean newRec = (prev == null || sizeCm > prev.maxSizeCm());
        long now = System.currentTimeMillis();
        CodexEntry updated = new CodexEntry(
                playerId,
                playerName,
                species,
                prev == null ? 1 : prev.catchCount() + 1,
                prev == null ? sizeCm : Math.max(prev.maxSizeCm(), sizeCm),
                prev == null ? now : prev.firstCaughtAt()
        );
        playerMap.put(species, updated);
        persistEntryAsync(updated);
        int unique = (int) playerMap.keySet().stream().filter(FishSpecies::isActive).count();
        return new CatchUpdateResult(first, newRec, unique);
    }

    public Map<FishSpecies, CodexEntry> getPlayerCodex(UUID playerId) {
        return codexCache.getOrDefault(playerId, Map.of());
    }

    public int getUniqueUnlockedCount(UUID playerId) {
        return (int) getPlayerCodex(playerId).keySet().stream().filter(FishSpecies::isActive).count();
    }

    public boolean hasUnlocked(UUID playerId, FishSpecies species) {
        return getPlayerCodex(playerId).containsKey(species);
    }

    public List<CodexEntry> getTopSizesFor(FishSpecies species, int limit) {
        List<CodexEntry> list = new ArrayList<>();
        for (Map<FishSpecies, CodexEntry> m : codexCache.values()) {
            CodexEntry e = m.get(species);
            if (e != null) {
                list.add(e);
            }
        }
        list.sort(Comparator.comparingDouble(CodexEntry::maxSizeCm).reversed());
        return list.size() > limit ? list.subList(0, limit) : list;
    }

    public List<Map.Entry<String, Integer>> getTopLegendaryCatchers(int limit) {
        Map<String, Integer> counts = new HashMap<>();
        for (Map<FishSpecies, CodexEntry> m : codexCache.values()) {
            int total = 0;
            String name = null;
            for (CodexEntry e : m.values()) {
                if (name == null) {
                    name = e.playerName();
                }
                if (e.species().getRarity() == FishRarity.LEGENDARY) {
                    total += e.catchCount();
                }
            }
            if (total > 0 && name != null) {
                counts.put(name, total);
            }
        }
        return counts.entrySet().stream()
                .sorted(Map.Entry.<String, Integer>comparingByValue().reversed())
                .limit(limit)
                .toList();
    }

    public String getSelectedTitle(UUID playerId) {
        return selectedTitleCache.get(playerId);
    }

    public void setSelectedTitle(UUID playerId, String titleId) {
        String val = titleId == null ? "" : titleId;
        selectedTitleCache.put(playerId, val);
        if (!dbReady) {
            return;
        }
        DatabaseManager db = plugin.getDatabaseManager();
        if (db == null || !db.isAvailable()) {
            return;
        }
        String table = db.table(PROFILE_TABLE);
        long now = System.currentTimeMillis();
        String sql = (db.getDatabaseType() == DatabaseType.SQLITE)
                ? "INSERT INTO " + db.getDialect().quote(table)
                + " (`player_uuid`, `selected_title`, `updated_at`) VALUES (?, ?, ?) "
                + "ON CONFLICT(`player_uuid`) DO UPDATE SET `selected_title`=excluded.`selected_title`, `updated_at`=excluded.`updated_at`"
                : "INSERT INTO " + db.getDialect().quote(table)
                + " (`player_uuid`, `selected_title`, `updated_at`) VALUES (?, ?, ?) "
                + "ON DUPLICATE KEY UPDATE `selected_title`=VALUES(`selected_title`), `updated_at`=VALUES(`updated_at`)";
        db.serializedTransactionVoidAsync("fishing-codex:" + playerId, conn -> {
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, playerId.toString());
                ps.setString(2, val);
                ps.setLong(3, now);
                ps.executeUpdate();
            }
        });
    }

    private void persistEntryAsync(CodexEntry e) {
        if (!dbReady) {
            return;
        }
        DatabaseManager db = plugin.getDatabaseManager();
        if (db == null || !db.isAvailable()) {
            return;
        }
        String table = db.table(CODEX_TABLE);
        String sql = (db.getDatabaseType() == DatabaseType.SQLITE)
                ? "INSERT INTO " + db.getDialect().quote(table)
                + " (`player_uuid`, `player_name`, `fish_id`, `catch_count`, `max_size_cm`, `first_caught_at`) VALUES (?, ?, ?, ?, ?, ?) "
                + "ON CONFLICT(`player_uuid`, `fish_id`) DO UPDATE SET `player_name`=excluded.`player_name`, `catch_count`=excluded.`catch_count`, `max_size_cm`=excluded.`max_size_cm`"
                : "INSERT INTO " + db.getDialect().quote(table)
                + " (`player_uuid`, `player_name`, `fish_id`, `catch_count`, `max_size_cm`, `first_caught_at`) VALUES (?, ?, ?, ?, ?, ?) "
                + "ON DUPLICATE KEY UPDATE `player_name`=VALUES(`player_name`), `catch_count`=VALUES(`catch_count`), `max_size_cm`=VALUES(`max_size_cm`)";
        db.serializedTransactionVoidAsync("fishing-codex:" + e.playerId(), conn -> {
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, e.playerId().toString());
                ps.setString(2, e.playerName());
                ps.setString(3, e.species().getId());
                ps.setInt(4, e.catchCount());
                ps.setDouble(5, e.maxSizeCm());
                ps.setLong(6, e.firstCaughtAt());
                ps.executeUpdate();
            }
        });
    }

    public void shutdown() {
        codexCache.clear();
        selectedTitleCache.clear();
        dbReady = false;
    }
}
