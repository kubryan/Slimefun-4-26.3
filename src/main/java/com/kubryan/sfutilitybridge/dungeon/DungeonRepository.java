package com.kubryan.sfutilitybridge.dungeon;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.database.DatabaseManager;
import com.kubryan.sfutilitybridge.database.DatabaseMigration;

import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;
import java.util.logging.Level;

/**
 * 地牢實例歷史紀錄資料庫層（非同步寫入，支援 SQLite／MySQL）。
 */
public final class DungeonRepository {

    private static final String TABLE_RUNS = "dungeon_runs";

    private final SFUtilityBridge plugin;
    private volatile boolean dbReady = false;

    public DungeonRepository(SFUtilityBridge plugin) {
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
                    return "dungeon";
                }

                @Override
                public int version() {
                    return 1;
                }

                @Override
                public String description() {
                    return "Create dungeon_runs table";
                }

                @Override
                public void migrate(MigrationContext ctx) throws SQLException {
                    String t = ctx.table(TABLE_RUNS);
                    String sql = "CREATE TABLE IF NOT EXISTS " + ctx.dialect().quote(t) + " ("
                            + "`instance_id` VARCHAR(64) NOT NULL PRIMARY KEY, "
                            + "`leader_uuid` VARCHAR(36) NOT NULL, "
                            + "`difficulty` VARCHAR(24) NOT NULL, "
                            + "`origin_x` INT NOT NULL, "
                            + "`origin_z` INT NOT NULL, "
                            + "`status` VARCHAR(24) NOT NULL, "
                            + "`boss_id` VARCHAR(48), "
                            + "`started_at` BIGINT NOT NULL, "
                            + "`ended_at` BIGINT NOT NULL"
                            + ")" + ctx.dialect().tableOptions();
                    try (Statement st = ctx.connection().createStatement()) {
                        st.execute(sql);
                    }
                }
            }));
            dbReady = true;
        } catch (Exception ex) {
            dbReady = false;
            plugin.getLogger().log(Level.WARNING, "初始化地牢紀錄資料表失敗", ex);
        }
    }

    public void saveRunRecordAsync(DungeonModels.DungeonInstance instance, String status) {
        if (!dbReady || instance == null) {
            return;
        }
        DatabaseManager db = plugin.getDatabaseManager();
        if (db == null || !db.isAvailable()) {
            return;
        }
        String table = db.table(TABLE_RUNS);
        String sql = "REPLACE INTO " + db.getDialect().quote(table)
                + " (`instance_id`, `leader_uuid`, `difficulty`, `origin_x`, `origin_z`, `status`, `boss_id`, `started_at`, `ended_at`)"
                + " VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)";
        long endedAt = instance.getEndedAtMillis() > 0 ? instance.getEndedAtMillis() : System.currentTimeMillis();
        org.bukkit.Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            try {
                db.withConnection(conn -> {
                    try (PreparedStatement ps = conn.prepareStatement(sql)) {
                        ps.setString(1, instance.getInstanceId());
                        ps.setString(2, instance.getLeaderId().toString());
                        ps.setString(3, instance.getDifficulty().id());
                        ps.setInt(4, instance.getOriginX());
                        ps.setInt(5, instance.getOriginZ());
                        ps.setString(6, status);
                        ps.setString(7, instance.getBossId() != null ? instance.getBossId() : "");
                        ps.setLong(8, instance.getStartedAtMillis());
                        ps.setLong(9, endedAt);
                        ps.executeUpdate();
                    }
                    return null;
                });
            } catch (Exception ex) {
                plugin.getLogger().log(Level.WARNING, "寫入地牢紀錄失敗: " + instance.getInstanceId(), ex);
            }
        });
    }
}
