package com.kubryan.sfutilitybridge.gourmet;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.database.DatabaseManager;
import com.kubryan.sfutilitybridge.database.DatabaseMigration;
import com.kubryan.sfutilitybridge.database.DatabaseType;
import org.jetbrains.annotations.Nullable;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;

/**
 * 美食料理圖鑑與純外觀稱號資料庫儲存層（SQLite / MySQL / MariaDB 雙支援）。
 */
public final class GourmetCodexRepository {

    public record DishRecord(
            UUID playerUuid,
            String entryKey,
            GourmetSource source,
            long firstEatenAt,
            int eatCount
    ) {
    }

    public record EatResult(boolean firstDiscovery, int newEatCount) {
    }

    private static final String ENTRIES_TABLE = "gourmet_codex_entries";
    private static final String PROFILES_TABLE = "gourmet_codex_profiles";

    private final SFUtilityBridge plugin;
    private final Map<UUID, Map<String, DishRecord>> entryCache = new ConcurrentHashMap<>();
    private final Map<UUID, String> equippedTitleCache = new ConcurrentHashMap<>();
    private final Map<UUID, Set<String>> unlockedTitlesCache = new ConcurrentHashMap<>();
    private volatile boolean dbReady = false;

    public GourmetCodexRepository(SFUtilityBridge plugin) {
        this.plugin = plugin;
    }

    public Map<UUID, Integer> getAllUnlockedCountsInCatalog(Map<String, GourmetEntry> catalog) {
        Map<UUID, Integer> counts = new java.util.HashMap<>(entryCache.size());
        if (catalog == null || catalog.isEmpty()) {
            return counts;
        }
        for (Map.Entry<UUID, Map<String, DishRecord>> entry : entryCache.entrySet()) {
            int c = 0;
            for (String key : entry.getValue().keySet()) {
                if (catalog.containsKey(key)) {
                    c++;
                }
            }
            if (c > 0) {
                counts.put(entry.getKey(), c);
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
                    return "gourmet_codex";
                }

                @Override
                public int version() {
                    return 1;
                }

                @Override
                public String description() {
                    return "Create gourmet_codex_entries and gourmet_codex_profiles tables";
                }

                @Override
                public void migrate(MigrationContext ctx) throws SQLException {
                    String t1 = ctx.table(ENTRIES_TABLE);
                    String t2 = ctx.table(PROFILES_TABLE);
                    String sql1 = "CREATE TABLE IF NOT EXISTS " + ctx.dialect().quote(t1) + " ("
                            + "`player_uuid` VARCHAR(36) NOT NULL, "
                            + "`entry_key` VARCHAR(128) NOT NULL, "
                            + "`source` VARCHAR(32) NOT NULL, "
                            + "`first_eaten_at` BIGINT NOT NULL, "
                            + "`eat_count` INT NOT NULL, "
                            + "PRIMARY KEY (`player_uuid`, `entry_key`)"
                            + ")" + ctx.dialect().tableOptions();
                    String sql2 = "CREATE TABLE IF NOT EXISTS " + ctx.dialect().quote(t2) + " ("
                            + "`player_uuid` VARCHAR(36) NOT NULL PRIMARY KEY, "
                            + "`equipped_title_id` VARCHAR(64) NOT NULL, "
                            + "`unlocked_titles_csv` TEXT NOT NULL, "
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
            plugin.getLogger().log(Level.WARNING, "初始化美食料理圖鑑資料表失敗，改用記憶體快取", ex);
        }
    }

    private void loadAllSync(DatabaseManager db) {
        String t1 = db.table(ENTRIES_TABLE);
        String t2 = db.table(PROFILES_TABLE);
        db.withConnection(conn -> {
            try (PreparedStatement ps = conn.prepareStatement(
                    "SELECT `player_uuid`, `entry_key`, `source`, `first_eaten_at`, `eat_count` FROM "
                            + db.getDialect().quote(t1));
                 ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    try {
                        UUID uid = UUID.fromString(rs.getString(1));
                        String key = rs.getString(2);
                        GourmetSource src = GourmetSource.parse(rs.getString(3));
                        if (src == null) src = GourmetSource.SLIMEFUN;
                        long firstAt = rs.getLong(4);
                        int count = Math.max(1, rs.getInt(5));
                        entryCache.computeIfAbsent(uid, k -> new ConcurrentHashMap<>())
                                .put(key, new DishRecord(uid, key, src, firstAt, count));
                    } catch (IllegalArgumentException ignored) {
                    }
                }
            }
            try (PreparedStatement ps = conn.prepareStatement(
                    "SELECT `player_uuid`, `equipped_title_id`, `unlocked_titles_csv` FROM "
                            + db.getDialect().quote(t2));
                 ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    try {
                        UUID uid = UUID.fromString(rs.getString(1));
                        String equipped = rs.getString(2);
                        String csv = rs.getString(3);
                        equippedTitleCache.put(uid, equipped == null ? "" : equipped);
                        Set<String> set = ConcurrentHashMap.newKeySet();
                        if (csv != null && !csv.isBlank()) {
                            Arrays.stream(csv.split(","))
                                    .map(String::trim)
                                    .filter(s -> !s.isEmpty())
                                    .forEach(set::add);
                        }
                        unlockedTitlesCache.put(uid, set);
                    } catch (IllegalArgumentException ignored) {
                    }
                }
            }
            return null;
        });
    }

    public EatResult recordEat(UUID playerUuid, GourmetEntry entry) {
        Map<String, DishRecord> map = entryCache.computeIfAbsent(playerUuid, k -> new ConcurrentHashMap<>());
        DishRecord prev = map.get(entry.entryKey());
        boolean first = (prev == null);
        long now = System.currentTimeMillis();
        DishRecord updated = new DishRecord(
                playerUuid,
                entry.entryKey(),
                entry.source(),
                first ? now : prev.firstEatenAt(),
                first ? 1 : prev.eatCount() + 1
        );
        map.put(entry.entryKey(), updated);
        persistEntryAsync(updated);
        return new EatResult(first, updated.eatCount());
    }

    public Map<String, DishRecord> getPlayerEntries(UUID playerUuid) {
        return entryCache.getOrDefault(playerUuid, Map.of());
    }

    public @Nullable DishRecord getDishRecord(UUID playerUuid, String entryKey) {
        return getPlayerEntries(playerUuid).get(entryKey);
    }

    public int countUnlockedInCatalog(UUID playerUuid, Map<String, GourmetEntry> activeCatalog) {
        Map<String, DishRecord> map = getPlayerEntries(playerUuid);
        int count = 0;
        for (String key : activeCatalog.keySet()) {
            if (map.containsKey(key)) {
                count++;
            }
        }
        return count;
    }

    public Set<String> getUnlockedTitles(UUID playerUuid) {
        Set<String> set = unlockedTitlesCache.get(playerUuid);
        return set == null ? Collections.emptySet() : Collections.unmodifiableSet(new LinkedHashSet<>(set));
    }

    public void addUnlockedTitle(UUID playerUuid, String titleId) {
        Set<String> set = unlockedTitlesCache.computeIfAbsent(playerUuid, k -> ConcurrentHashMap.newKeySet());
        if (set.add(titleId)) {
            persistProfileAsync(playerUuid);
        }
    }

    public String getEquippedTitleId(UUID playerUuid) {
        return equippedTitleCache.getOrDefault(playerUuid, "");
    }

    public void setEquippedTitleId(UUID playerUuid, @Nullable String titleId) {
        equippedTitleCache.put(playerUuid, titleId == null ? "" : titleId);
        persistProfileAsync(playerUuid);
    }

    private void persistEntryAsync(DishRecord rec) {
        if (!dbReady) {
            return;
        }
        DatabaseManager db = plugin.getDatabaseManager();
        if (db == null || !db.isAvailable()) {
            return;
        }
        String table = db.table(ENTRIES_TABLE);
        String sql = (db.getDatabaseType() == DatabaseType.SQLITE)
                ? "INSERT INTO " + db.getDialect().quote(table)
                + " (`player_uuid`, `entry_key`, `source`, `first_eaten_at`, `eat_count`) VALUES (?, ?, ?, ?, ?) "
                + "ON CONFLICT(`player_uuid`, `entry_key`) DO UPDATE SET `eat_count`=excluded.`eat_count`"
                : "INSERT INTO " + db.getDialect().quote(table)
                + " (`player_uuid`, `entry_key`, `source`, `first_eaten_at`, `eat_count`) VALUES (?, ?, ?, ?, ?) "
                + "ON DUPLICATE KEY UPDATE `eat_count`=VALUES(`eat_count`)";
        db.serializedTransactionVoidAsync("gourmet-codex:" + rec.playerUuid(), conn -> {
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, rec.playerUuid().toString());
                ps.setString(2, rec.entryKey());
                ps.setString(3, rec.source().name());
                ps.setLong(4, rec.firstEatenAt());
                ps.setInt(5, rec.eatCount());
                ps.executeUpdate();
            }
        });
    }

    private void persistProfileAsync(UUID playerUuid) {
        if (!dbReady) {
            return;
        }
        DatabaseManager db = plugin.getDatabaseManager();
        if (db == null || !db.isAvailable()) {
            return;
        }
        String equipped = equippedTitleCache.getOrDefault(playerUuid, "");
        String csv = String.join(",", getUnlockedTitles(playerUuid));
        long now = System.currentTimeMillis();
        String table = db.table(PROFILES_TABLE);
        String sql = (db.getDatabaseType() == DatabaseType.SQLITE)
                ? "INSERT INTO " + db.getDialect().quote(table)
                + " (`player_uuid`, `equipped_title_id`, `unlocked_titles_csv`, `updated_at`) VALUES (?, ?, ?, ?) "
                + "ON CONFLICT(`player_uuid`) DO UPDATE SET `equipped_title_id`=excluded.`equipped_title_id`, "
                + "`unlocked_titles_csv`=excluded.`unlocked_titles_csv`, `updated_at`=excluded.`updated_at`"
                : "INSERT INTO " + db.getDialect().quote(table)
                + " (`player_uuid`, `equipped_title_id`, `unlocked_titles_csv`, `updated_at`) VALUES (?, ?, ?, ?) "
                + "ON DUPLICATE KEY UPDATE `equipped_title_id`=VALUES(`equipped_title_id`), "
                + "`unlocked_titles_csv`=VALUES(`unlocked_titles_csv`), `updated_at`=VALUES(`updated_at`)";
        db.serializedTransactionVoidAsync("gourmet-codex:" + playerUuid, conn -> {
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, playerUuid.toString());
                ps.setString(2, equipped);
                ps.setString(3, csv);
                ps.setLong(4, now);
                ps.executeUpdate();
            }
        });
    }

    public void shutdown() {
        entryCache.clear();
        equippedTitleCache.clear();
        unlockedTitlesCache.clear();
        dbReady = false;
    }
}
