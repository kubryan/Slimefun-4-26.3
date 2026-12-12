package com.kubryan.sfutilitybridge.quest;

import com.kubryan.sfutilitybridge.database.AbstractRepository;
import com.kubryan.sfutilitybridge.database.DatabaseManager;
import com.kubryan.sfutilitybridge.database.DatabaseMigration;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 玩家任務進度資料存取層（sfub_quest_progress）。
 */
public final class QuestProgressRepository extends AbstractRepository {

    public static final String TABLE_BASE = "quest_progress";

    public QuestProgressRepository(DatabaseManager db) {
        super(db, "quest_progress");
    }

    @Override
    protected List<DatabaseMigration> defineMigrations() {
        return List.of(new DatabaseMigration() {
            @Override
            public String moduleId() {
                return "quest_progress";
            }

            @Override
            public int version() {
                return 1;
            }

            @Override
            public String description() {
                return "Create player quest progress table";
            }

            @Override
            public void migrate(MigrationContext ctx) throws SQLException {
                ctx.execute(
                        "CREATE TABLE IF NOT EXISTS " + ctx.table(TABLE_BASE) + " ("
                                + "player_uuid VARCHAR(36) NOT NULL PRIMARY KEY, "
                                + "payload " + ctx.dialect().longTextType() + " NOT NULL, "
                                + "updated_at BIGINT NOT NULL"
                                + ")" + ctx.dialect().tableOptions()
                );
            }
        });
    }

    public boolean isReady() {
        return isDatabaseAvailable();
    }

    public Map<UUID, String> loadAllPayloadsSync() {
        Map<UUID, String> result = new HashMap<>();
        if (!isDatabaseAvailable()) {
            return result;
        }
        String sql = "SELECT player_uuid, payload FROM " + table(TABLE_BASE);
        db.withConnection(conn -> {
            try (PreparedStatement ps = conn.prepareStatement(sql);
                 ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    try {
                        UUID uuid = UUID.fromString(rs.getString("player_uuid"));
                        String payload = rs.getString("payload");
                        if (payload != null) {
                            result.put(uuid, payload);
                        }
                    } catch (IllegalArgumentException ignored) {
                    }
                }
            }
            return null;
        });
        return result;
    }

    public void saveAllPayloadsSync(Map<UUID, String> payloads) {
        if (!isDatabaseAvailable() || payloads.isEmpty()) {
            return;
        }
        String upsertSql = dialect().upsertSql(
                table(TABLE_BASE),
                List.of("player_uuid"),
                List.of("payload", "updated_at")
        );
        long now = System.currentTimeMillis();
        db.inTransaction(conn -> {
            try (PreparedStatement ps = conn.prepareStatement(upsertSql)) {
                for (Map.Entry<UUID, String> entry : payloads.entrySet()) {
                    ps.setString(1, entry.getKey().toString());
                    ps.setString(2, entry.getValue());
                    ps.setLong(3, now);
                    ps.addBatch();
                }
                ps.executeBatch();
            }
            return null;
        });
    }

    public void saveAllPayloadsAsync(Map<UUID, String> payloads) {
        if (!isDatabaseAvailable() || payloads.isEmpty()) {
            return;
        }
        Map<UUID, String> copy = new HashMap<>(payloads);
        long now = System.currentTimeMillis();
        serializedTransactionVoidAsync(conn -> {
            String upsertSql = dialect().upsertSql(
                    table(TABLE_BASE),
                    List.of("player_uuid"),
                    List.of("payload", "updated_at")
            );
            try (PreparedStatement ps = conn.prepareStatement(upsertSql)) {
                for (Map.Entry<UUID, String> entry : copy.entrySet()) {
                    ps.setString(1, entry.getKey().toString());
                    ps.setString(2, entry.getValue());
                    ps.setLong(3, now);
                    ps.addBatch();
                }
                ps.executeBatch();
            }
        });
    }
}
