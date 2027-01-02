package com.kubryan.sfutilitybridge.furniture.boardgame;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.database.DatabaseManager;
import com.kubryan.sfutilitybridge.database.DatabaseType;
import com.kubryan.sfutilitybridge.furniture.FurnitureDatabaseMigration;
import com.kubryan.sfutilitybridge.furniture.boardgame.BoardGameModels.PlayerGameStats;
import com.kubryan.sfutilitybridge.furniture.boardgame.BoardGameModels.TableStreakRecord;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.jetbrains.annotations.Nullable;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import java.util.logging.Level;

/**
 * 客廳桌遊連勝牌坊與個人趣味統計持久化倉儲：
 * 優先寫入 {@link DatabaseManager}（SQLite / MySQL / MariaDB），
 * 若資料庫不可用則自動降級為原子寫入 YAML（{@code content/furniture-boardgames-data.yml}）。
 */
public final class BoardGameRepository {

    public record LoadedData(List<TableStreakRecord> streaks, List<PlayerGameStats> stats) {
    }

    private final @Nullable SFUtilityBridge plugin;
    private final File yamlFallbackFile;
    private volatile boolean dbReady = false;

    public BoardGameRepository(SFUtilityBridge plugin) {
        this(plugin, new File(plugin.getDataFolder(), "content/furniture-boardgames-data.yml"));
    }

    /** 供離線 JUnit 5 測試 YAML 備援讀寫使用。 */
    public BoardGameRepository(@Nullable SFUtilityBridge plugin, File yamlFallbackFile) {
        this.plugin = plugin;
        this.yamlFallbackFile = yamlFallbackFile;
    }

    public boolean isUsingDatabase() {
        return dbReady;
    }

    public LoadedData initializeAndLoadAll() {
        DatabaseManager db = (plugin != null) ? plugin.getDatabaseManager() : null;
        if (db == null || !db.isAvailable()) {
            dbReady = false;
            return loadAllFromYaml();
        }
        try {
            db.registerMigrations(List.of(
                    FurnitureDatabaseMigration.v1(),
                    FurnitureDatabaseMigration.v2()
            ));
            List<TableStreakRecord> streaks = loadStreaksFromDb(db);
            List<PlayerGameStats> stats = loadStatsFromDb(db);
            dbReady = true;
            return new LoadedData(streaks, stats);
        } catch (Exception ex) {
            dbReady = false;
            if (plugin != null) {
                plugin.getLogger().log(Level.WARNING, "[BoardGame] 初始化資料庫失敗，自動切換為 YAML 備援", ex);
            }
            return loadAllFromYaml();
        }
    }

    public void saveStreakAsync(
            TableStreakRecord record,
            Collection<TableStreakRecord> allStreaksFallback,
            Collection<PlayerGameStats> allStatsFallback
    ) {
        if (record == null) {
            return;
        }
        DatabaseManager db = (plugin != null) ? plugin.getDatabaseManager() : null;
        if (dbReady && db != null && db.isAvailable()) {
            String sql = buildStreakUpsertSql(db);
            db.serializedTransactionVoidAsync("boardgame-streak:" + record.instanceId(), conn -> {
                try (PreparedStatement ps = conn.prepareStatement(sql)) {
                    bindStreak(ps, record);
                    ps.executeUpdate();
                }
            });
        } else {
            saveAllToYamlAtomic(allStreaksFallback, allStatsFallback);
        }
    }

    public void deleteTableStreaksAsync(
            UUID instanceId,
            Collection<TableStreakRecord> allStreaksFallback,
            Collection<PlayerGameStats> allStatsFallback
    ) {
        if (instanceId == null) {
            return;
        }
        DatabaseManager db = (plugin != null) ? plugin.getDatabaseManager() : null;
        if (dbReady && db != null && db.isAvailable()) {
            String table = db.table(FurnitureDatabaseMigration.TABLE_BOARD_STREAKS);
            String sql = "DELETE FROM " + db.getDialect().quote(table) + " WHERE `instance_id` = ?";
            db.serializedTransactionVoidAsync("boardgame-streak:" + instanceId, conn -> {
                try (PreparedStatement ps = conn.prepareStatement(sql)) {
                    ps.setString(1, instanceId.toString());
                    ps.executeUpdate();
                }
            });
        } else {
            saveAllToYamlAtomic(allStreaksFallback, allStatsFallback);
        }
    }

    public void savePlayerStatsAsync(
            PlayerGameStats stats,
            Collection<TableStreakRecord> allStreaksFallback,
            Collection<PlayerGameStats> allStatsFallback
    ) {
        if (stats == null) {
            return;
        }
        DatabaseManager db = (plugin != null) ? plugin.getDatabaseManager() : null;
        if (dbReady && db != null && db.isAvailable()) {
            String sql = buildStatsUpsertSql(db);
            db.serializedTransactionVoidAsync("boardgame-stats:" + stats.playerUuid(), conn -> {
                try (PreparedStatement ps = conn.prepareStatement(sql)) {
                    bindStats(ps, stats);
                    ps.executeUpdate();
                }
            });
        } else {
            saveAllToYamlAtomic(allStreaksFallback, allStatsFallback);
        }
    }

    public void flushAllSync(Collection<TableStreakRecord> streaks, Collection<PlayerGameStats> stats) {
        DatabaseManager db = (plugin != null) ? plugin.getDatabaseManager() : null;
        if (!dbReady || db == null || !db.isAvailable()) {
            saveAllToYamlAtomic(streaks, stats);
            return;
        }
        String streakSql = buildStreakUpsertSql(db);
        String statsSql = buildStatsUpsertSql(db);
        try {
            db.withConnection(conn -> {
                boolean prevAuto = conn.getAutoCommit();
                conn.setAutoCommit(false);
                try {
                    if (streaks != null && !streaks.isEmpty()) {
                        try (PreparedStatement ps = conn.prepareStatement(streakSql)) {
                            for (TableStreakRecord rec : streaks) {
                                bindStreak(ps, rec);
                                ps.addBatch();
                            }
                            ps.executeBatch();
                        }
                    }
                    if (stats != null && !stats.isEmpty()) {
                        try (PreparedStatement ps = conn.prepareStatement(statsSql)) {
                            for (PlayerGameStats st : stats) {
                                bindStats(ps, st);
                                ps.addBatch();
                            }
                            ps.executeBatch();
                        }
                    }
                    conn.commit();
                } catch (SQLException ex) {
                    conn.rollback();
                    throw ex;
                } finally {
                    conn.setAutoCommit(prevAuto);
                }
                return null;
            });
        } catch (Exception ex) {
            if (plugin != null) {
                plugin.getLogger().log(Level.WARNING, "[BoardGame] 同步落盤失敗，改寫 YAML 備援", ex);
            }
            saveAllToYamlAtomic(streaks, stats);
        }
    }

    private List<TableStreakRecord> loadStreaksFromDb(DatabaseManager db) throws Exception {
        String table = db.table(FurnitureDatabaseMigration.TABLE_BOARD_STREAKS);
        String sql = "SELECT `instance_id`, `game_type`, `current_king_uuid`, `current_king_name`, `current_streak`, "
                + "`best_king_uuid`, `best_king_name`, `best_streak`, `updated_at` FROM "
                + db.getDialect().quote(table);
        return db.withConnection(conn -> {
            List<TableStreakRecord> list = new ArrayList<>();
            try (PreparedStatement ps = conn.prepareStatement(sql);
                 ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    UUID instId = parseUuid(rs.getString("instance_id"));
                    BoardGameType type = BoardGameType.parseOrDefault(rs.getString("game_type"), null);
                    if (instId == null || type == null) {
                        continue;
                    }
                    list.add(new TableStreakRecord(
                            instId,
                            type,
                            parseUuid(rs.getString("current_king_uuid")),
                            safeString(rs.getString("current_king_name")),
                            Math.max(0, rs.getInt("current_streak")),
                            parseUuid(rs.getString("best_king_uuid")),
                            safeString(rs.getString("best_king_name")),
                            Math.max(0, rs.getInt("best_streak")),
                            rs.getLong("updated_at")
                    ));
                }
            }
            return list;
        });
    }

    private List<PlayerGameStats> loadStatsFromDb(DatabaseManager db) throws Exception {
        String table = db.table(FurnitureDatabaseMigration.TABLE_BOARD_PLAYER_STATS);
        String sql = "SELECT `player_uuid`, `player_name`, `game_type`, `wins`, `losses`, `draws`, "
                + "`current_streak`, `best_streak`, `solo_best_moves`, `matches_played`, `updated_at` FROM "
                + db.getDialect().quote(table);
        return db.withConnection(conn -> {
            List<PlayerGameStats> list = new ArrayList<>();
            try (PreparedStatement ps = conn.prepareStatement(sql);
                 ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    UUID playerUuid = parseUuid(rs.getString("player_uuid"));
                    BoardGameType type = BoardGameType.parseOrDefault(rs.getString("game_type"), null);
                    if (playerUuid == null || type == null) {
                        continue;
                    }
                    list.add(new PlayerGameStats(
                            playerUuid,
                            safeString(rs.getString("player_name")),
                            type,
                            Math.max(0, rs.getInt("wins")),
                            Math.max(0, rs.getInt("losses")),
                            Math.max(0, rs.getInt("draws")),
                            Math.max(0, rs.getInt("current_streak")),
                            Math.max(0, rs.getInt("best_streak")),
                            Math.max(0, rs.getInt("solo_best_moves")),
                            Math.max(0, rs.getInt("matches_played")),
                            rs.getLong("updated_at")
                    ));
                }
            }
            return list;
        });
    }

    private String buildStreakUpsertSql(DatabaseManager db) {
        String table = db.getDialect().quote(db.table(FurnitureDatabaseMigration.TABLE_BOARD_STREAKS));
        if (db.getDialect().type() == DatabaseType.SQLITE) {
            return "INSERT INTO " + table + " (`instance_id`, `game_type`, `current_king_uuid`, `current_king_name`, "
                    + "`current_streak`, `best_king_uuid`, `best_king_name`, `best_streak`, `updated_at`) "
                    + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?) "
                    + "ON CONFLICT(`instance_id`, `game_type`) DO UPDATE SET "
                    + "`current_king_uuid`=excluded.`current_king_uuid`, "
                    + "`current_king_name`=excluded.`current_king_name`, "
                    + "`current_streak`=excluded.`current_streak`, "
                    + "`best_king_uuid`=excluded.`best_king_uuid`, "
                    + "`best_king_name`=excluded.`best_king_name`, "
                    + "`best_streak`=excluded.`best_streak`, "
                    + "`updated_at`=excluded.`updated_at`";
        }
        return "INSERT INTO " + table + " (`instance_id`, `game_type`, `current_king_uuid`, `current_king_name`, "
                + "`current_streak`, `best_king_uuid`, `best_king_name`, `best_streak`, `updated_at`) "
                + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?) "
                + "ON DUPLICATE KEY UPDATE "
                + "`current_king_uuid`=VALUES(`current_king_uuid`), "
                + "`current_king_name`=VALUES(`current_king_name`), "
                + "`current_streak`=VALUES(`current_streak`), "
                + "`best_king_uuid`=VALUES(`best_king_uuid`), "
                + "`best_king_name`=VALUES(`best_king_name`), "
                + "`best_streak`=VALUES(`best_streak`), "
                + "`updated_at`=VALUES(`updated_at`)";
    }

    private String buildStatsUpsertSql(DatabaseManager db) {
        String table = db.getDialect().quote(db.table(FurnitureDatabaseMigration.TABLE_BOARD_PLAYER_STATS));
        if (db.getDialect().type() == DatabaseType.SQLITE) {
            return "INSERT INTO " + table + " (`player_uuid`, `player_name`, `game_type`, `wins`, `losses`, `draws`, "
                    + "`current_streak`, `best_streak`, `solo_best_moves`, `matches_played`, `updated_at`) "
                    + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?) "
                    + "ON CONFLICT(`player_uuid`, `game_type`) DO UPDATE SET "
                    + "`player_name`=excluded.`player_name`, "
                    + "`wins`=excluded.`wins`, "
                    + "`losses`=excluded.`losses`, "
                    + "`draws`=excluded.`draws`, "
                    + "`current_streak`=excluded.`current_streak`, "
                    + "`best_streak`=excluded.`best_streak`, "
                    + "`solo_best_moves`=excluded.`solo_best_moves`, "
                    + "`matches_played`=excluded.`matches_played`, "
                    + "`updated_at`=excluded.`updated_at`";
        }
        return "INSERT INTO " + table + " (`player_uuid`, `player_name`, `game_type`, `wins`, `losses`, `draws`, "
                + "`current_streak`, `best_streak`, `solo_best_moves`, `matches_played`, `updated_at`) "
                + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?) "
                + "ON DUPLICATE KEY UPDATE "
                + "`player_name`=VALUES(`player_name`), "
                + "`wins`=VALUES(`wins`), "
                + "`losses`=VALUES(`losses`), "
                + "`draws`=VALUES(`draws`), "
                + "`current_streak`=VALUES(`current_streak`), "
                + "`best_streak`=VALUES(`best_streak`), "
                + "`solo_best_moves`=VALUES(`solo_best_moves`), "
                + "`matches_played`=VALUES(`matches_played`), "
                + "`updated_at`=VALUES(`updated_at`)";
    }

    private static void bindStreak(PreparedStatement ps, TableStreakRecord r) throws SQLException {
        ps.setString(1, r.instanceId().toString());
        ps.setString(2, r.gameType().id());
        ps.setString(3, r.currentKingUuid() != null ? r.currentKingUuid().toString() : null);
        ps.setString(4, safeString(r.currentKingName()));
        ps.setInt(5, r.currentStreak());
        ps.setString(6, r.bestKingUuid() != null ? r.bestKingUuid().toString() : null);
        ps.setString(7, safeString(r.bestKingName()));
        ps.setInt(8, r.bestStreak());
        ps.setLong(9, r.updatedAt());
    }

    private static void bindStats(PreparedStatement ps, PlayerGameStats s) throws SQLException {
        ps.setString(1, s.playerUuid().toString());
        ps.setString(2, safeString(s.playerName()));
        ps.setString(3, s.gameType().id());
        ps.setInt(4, s.wins());
        ps.setInt(5, s.losses());
        ps.setInt(6, s.draws());
        ps.setInt(7, s.currentStreak());
        ps.setInt(8, s.bestStreak());
        ps.setInt(9, s.soloBestMoves());
        ps.setInt(10, s.matchesPlayed());
        ps.setLong(11, s.updatedAt());
    }

    // ==================== YAML 備援讀寫（離線測試與無資料庫降級） ====================

    public LoadedData loadAllFromYaml() {
        List<TableStreakRecord> streaks = new ArrayList<>();
        List<PlayerGameStats> stats = new ArrayList<>();
        if (yamlFallbackFile == null || !yamlFallbackFile.isFile()) {
            return new LoadedData(streaks, stats);
        }
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(yamlFallbackFile);

        ConfigurationSection streakRoot = yaml.getConfigurationSection("streaks");
        if (streakRoot != null) {
            for (String instKey : streakRoot.getKeys(false)) {
                UUID instId = parseUuid(instKey);
                ConfigurationSection instSec = streakRoot.getConfigurationSection(instKey);
                if (instId == null || instSec == null) {
                    continue;
                }
                for (String typeKey : instSec.getKeys(false)) {
                    BoardGameType type = BoardGameType.parseOrDefault(typeKey, null);
                    ConfigurationSection s = instSec.getConfigurationSection(typeKey);
                    if (type == null || s == null) {
                        continue;
                    }
                    streaks.add(new TableStreakRecord(
                            instId,
                            type,
                            parseUuid(s.getString("current-king-uuid")),
                            safeString(s.getString("current-king-name")),
                            Math.max(0, s.getInt("current-streak", 0)),
                            parseUuid(s.getString("best-king-uuid")),
                            safeString(s.getString("best-king-name")),
                            Math.max(0, s.getInt("best-streak", 0)),
                            s.getLong("updated-at", 0L)
                    ));
                }
            }
        }

        ConfigurationSection statsRoot = yaml.getConfigurationSection("player-stats");
        if (statsRoot != null) {
            for (String playerKey : statsRoot.getKeys(false)) {
                UUID playerUuid = parseUuid(playerKey);
                ConfigurationSection pSec = statsRoot.getConfigurationSection(playerKey);
                if (playerUuid == null || pSec == null) {
                    continue;
                }
                for (String typeKey : pSec.getKeys(false)) {
                    BoardGameType type = BoardGameType.parseOrDefault(typeKey, null);
                    ConfigurationSection s = pSec.getConfigurationSection(typeKey);
                    if (type == null || s == null) {
                        continue;
                    }
                    stats.add(new PlayerGameStats(
                            playerUuid,
                            safeString(s.getString("player-name")),
                            type,
                            Math.max(0, s.getInt("wins", 0)),
                            Math.max(0, s.getInt("losses", 0)),
                            Math.max(0, s.getInt("draws", 0)),
                            Math.max(0, s.getInt("current-streak", 0)),
                            Math.max(0, s.getInt("best-streak", 0)),
                            Math.max(0, s.getInt("solo-best-moves", 0)),
                            Math.max(0, s.getInt("matches-played", 0)),
                            s.getLong("updated-at", 0L)
                    ));
                }
            }
        }
        return new LoadedData(streaks, stats);
    }

    public synchronized void saveAllToYamlAtomic(
            @Nullable Collection<TableStreakRecord> streaks,
            @Nullable Collection<PlayerGameStats> stats
    ) {
        if (yamlFallbackFile == null) {
            return;
        }
        YamlConfiguration yaml = new YamlConfiguration();
        if (streaks != null) {
            for (TableStreakRecord r : streaks) {
                String base = "streaks." + r.instanceId() + "." + r.gameType().id();
                yaml.set(base + ".current-king-uuid", r.currentKingUuid() != null ? r.currentKingUuid().toString() : null);
                yaml.set(base + ".current-king-name", safeString(r.currentKingName()));
                yaml.set(base + ".current-streak", r.currentStreak());
                yaml.set(base + ".best-king-uuid", r.bestKingUuid() != null ? r.bestKingUuid().toString() : null);
                yaml.set(base + ".best-king-name", safeString(r.bestKingName()));
                yaml.set(base + ".best-streak", r.bestStreak());
                yaml.set(base + ".updated-at", r.updatedAt());
            }
        }
        if (stats != null) {
            for (PlayerGameStats s : stats) {
                String base = "player-stats." + s.playerUuid() + "." + s.gameType().id();
                yaml.set(base + ".player-name", safeString(s.playerName()));
                yaml.set(base + ".wins", s.wins());
                yaml.set(base + ".losses", s.losses());
                yaml.set(base + ".draws", s.draws());
                yaml.set(base + ".current-streak", s.currentStreak());
                yaml.set(base + ".best-streak", s.bestStreak());
                yaml.set(base + ".solo-best-moves", s.soloBestMoves());
                yaml.set(base + ".matches-played", s.matchesPlayed());
                yaml.set(base + ".updated-at", s.updatedAt());
            }
        }
        try {
            File parent = yamlFallbackFile.getParentFile();
            if (parent != null && !parent.exists()) {
                parent.mkdirs();
            }
            File tmp = new File(yamlFallbackFile.getPath() + ".tmp");
            Files.writeString(tmp.toPath(), yaml.saveToString(), StandardCharsets.UTF_8);
            Files.move(tmp.toPath(), yamlFallbackFile.toPath(),
                    StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException ex) {
            try {
                yaml.save(yamlFallbackFile);
            } catch (IOException ignored) {
                if (plugin != null) {
                    plugin.getLogger().log(Level.WARNING, "[BoardGame] 寫入 YAML 備援失敗", ex);
                }
            }
        }
    }

    private static @Nullable UUID parseUuid(@Nullable String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return UUID.fromString(raw.trim());
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }

    private static String safeString(@Nullable String raw) {
        return raw == null ? "" : raw;
    }
}
