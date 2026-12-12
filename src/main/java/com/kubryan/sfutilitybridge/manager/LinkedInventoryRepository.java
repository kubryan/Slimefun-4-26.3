package com.kubryan.sfutilitybridge.manager;

import com.kubryan.sfutilitybridge.database.AbstractRepository;
import com.kubryan.sfutilitybridge.database.DatabaseManager;
import com.kubryan.sfutilitybridge.database.DatabaseMigration;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * 綁定帳號離線背包快照資料存取層（sfub_linked_inventories）。
 */
public final class LinkedInventoryRepository extends AbstractRepository {

    public static final String TABLE_BASE = "linked_inventories";

    public record SnapshotRecord(UUID playerUuid, boolean dirty, String payload, long updatedAt) {
    }

    public LinkedInventoryRepository(DatabaseManager db) {
        super(db, "linked_inventories");
    }

    @Override
    protected List<DatabaseMigration> defineMigrations() {
        return List.of(new DatabaseMigration() {
            @Override
            public String moduleId() {
                return "linked_inventories";
            }

            @Override
            public int version() {
                return 1;
            }

            @Override
            public String description() {
                return "Create linked offline inventory snapshot table";
            }

            @Override
            public void migrate(MigrationContext ctx) throws SQLException {
                ctx.execute(
                        "CREATE TABLE IF NOT EXISTS " + ctx.table(TABLE_BASE) + " ("
                                + "player_uuid VARCHAR(36) NOT NULL PRIMARY KEY, "
                                + "dirty BOOLEAN NOT NULL, "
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

    public Optional<SnapshotRecord> findSync(UUID playerUuid) {
        if (!isDatabaseAvailable() || playerUuid == null) {
            return Optional.empty();
        }
        String sql = "SELECT player_uuid, dirty, payload, updated_at FROM " + table(TABLE_BASE) + " WHERE player_uuid = ?";
        return db.withConnection(conn -> {
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, playerUuid.toString());
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) {
                        return Optional.of(new SnapshotRecord(
                                playerUuid,
                                rs.getBoolean("dirty"),
                                rs.getString("payload"),
                                rs.getLong("updated_at")
                        ));
                    }
                }
            }
            return Optional.empty();
        });
    }

    public void upsertSync(UUID playerUuid, boolean dirty, String payload, long updatedAt) {
        if (!isDatabaseAvailable() || playerUuid == null) {
            return;
        }
        String sql = dialect().upsertSql(
                table(TABLE_BASE),
                List.of("player_uuid"),
                List.of("dirty", "payload", "updated_at")
        );
        db.withConnection(conn -> {
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, playerUuid.toString());
                ps.setBoolean(2, dirty);
                ps.setString(3, payload);
                ps.setLong(4, updatedAt);
                ps.executeUpdate();
            }
            return null;
        });
    }
}
