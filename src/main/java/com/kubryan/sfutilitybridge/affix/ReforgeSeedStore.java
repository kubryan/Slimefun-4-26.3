package com.kubryan.sfutilitybridge.affix;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.database.DatabaseManager;
import com.kubryan.sfutilitybridge.database.DatabaseMigration;
import com.kubryan.sfutilitybridge.database.DatabaseType;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;
import java.util.logging.Level;

/**
 * 玩家重鑄種子持久化儲存（支援 SQLite / MySQL 透過 {@link DatabaseManager}，資料庫不可用時退回記憶體快取）。
 * 確保三選一預覽在重開 GUI 或重登後維持不變，只有實際執行重鑄後才會推進種子。
 */
public final class ReforgeSeedStore {

    private static final String TABLE_BASE = "affix_reforge_seeds";

    private final SFUtilityBridge plugin;
    private final Map<UUID, Long> cache = new ConcurrentHashMap<>();
    private volatile boolean dbReady = false;

    public ReforgeSeedStore(SFUtilityBridge plugin) {
        this.plugin = plugin;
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
                    return "affix_reforge";
                }

                @Override
                public int version() {
                    return 1;
                }

                @Override
                public String description() {
                    return "Create affix_reforge_seeds table";
                }

                @Override
                public void migrate(MigrationContext ctx) throws SQLException {
                    String table = ctx.table(TABLE_BASE);
                    String sql = "CREATE TABLE IF NOT EXISTS " + ctx.dialect().quote(table) + " ("
                            + "`player_uuid` VARCHAR(36) NOT NULL PRIMARY KEY, "
                            + "`seed` BIGINT NOT NULL, "
                            + "`updated_at` BIGINT NOT NULL"
                            + ")" + ctx.dialect().tableOptions();
                    try (Statement st = ctx.connection().createStatement()) {
                        st.execute(sql);
                    }
                }
            }));
            loadAllFromDb(db);
            dbReady = true;
        } catch (Exception ex) {
            dbReady = false;
            plugin.getLogger().log(Level.WARNING, "初始化詞綴重鑄種子資料表失敗，改用記憶體快取", ex);
        }
    }

    private void loadAllFromDb(DatabaseManager db) {
        String table = db.table(TABLE_BASE);
        String sql = "SELECT `player_uuid`, `seed` FROM " + db.getDialect().quote(table);
        db.withConnection(conn -> {
            try (PreparedStatement ps = conn.prepareStatement(sql);
                 ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    try {
                        UUID id = UUID.fromString(rs.getString(1));
                        cache.put(id, rs.getLong(2));
                    } catch (IllegalArgumentException ignored) {
                    }
                }
            }
            return null;
        });
    }

    public long getOrCreateSeed(UUID playerId) {
        return cache.computeIfAbsent(playerId, id -> {
            long created = ThreadLocalRandom.current().nextLong();
            persistAsync(id, created);
            return created;
        });
    }

    public long advanceSeed(UUID playerId) {
        long next = ThreadLocalRandom.current().nextLong();
        cache.put(playerId, next);
        persistAsync(playerId, next);
        return next;
    }

    private void persistAsync(UUID playerId, long seed) {
        if (!dbReady) {
            return;
        }
        DatabaseManager db = plugin.getDatabaseManager();
        if (db == null || !db.isAvailable()) {
            return;
        }
        String table = db.table(TABLE_BASE);
        long now = System.currentTimeMillis();
        String sql = (db.getDatabaseType() == DatabaseType.SQLITE)
                ? "INSERT INTO " + db.getDialect().quote(table)
                + " (`player_uuid`, `seed`, `updated_at`) VALUES (?, ?, ?) "
                + "ON CONFLICT(`player_uuid`) DO UPDATE SET `seed`=excluded.`seed`, `updated_at`=excluded.`updated_at`"
                : "INSERT INTO " + db.getDialect().quote(table)
                + " (`player_uuid`, `seed`, `updated_at`) VALUES (?, ?, ?) "
                + "ON DUPLICATE KEY UPDATE `seed`=VALUES(`seed`), `updated_at`=VALUES(`updated_at`)";
        db.runAsync(conn -> {
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, playerId.toString());
                ps.setLong(2, seed);
                ps.setLong(3, now);
                ps.executeUpdate();
            }
        });
    }

    public void shutdown() {
        cache.clear();
        dbReady = false;
    }
}
