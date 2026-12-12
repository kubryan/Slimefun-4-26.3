package com.kubryan.sfutilitybridge.network;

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
 * Networks 無線終端綁定資料存取層（sfub_network_bindings）。
 */
public final class NetworkBindingRepository extends AbstractRepository {

    public static final String TABLE_BASE = "network_bindings";

    public NetworkBindingRepository(DatabaseManager db) {
        super(db, "network_bindings");
    }

    @Override
    protected List<DatabaseMigration> defineMigrations() {
        return List.of(new DatabaseMigration() {
            @Override
            public String moduleId() {
                return "network_bindings";
            }

            @Override
            public int version() {
                return 1;
            }

            @Override
            public String description() {
                return "Create Networks wireless terminal bindings table";
            }

            @Override
            public void migrate(MigrationContext ctx) throws SQLException {
                ctx.execute(
                        "CREATE TABLE IF NOT EXISTS " + ctx.table(TABLE_BASE) + " ("
                                + "player_uuid VARCHAR(36) NOT NULL PRIMARY KEY, "
                                + "world_name VARCHAR(128) NOT NULL, "
                                + "x INT NOT NULL, "
                                + "y INT NOT NULL, "
                                + "z INT NOT NULL, "
                                + "remote_range INT NOT NULL, "
                                + "updated_at BIGINT NOT NULL"
                                + ")" + ctx.dialect().tableOptions()
                );
            }
        });
    }

    public boolean isReady() {
        return isDatabaseAvailable();
    }

    public Map<UUID, NetworkBindingManager.BoundTarget> loadAllSync() {
        Map<UUID, NetworkBindingManager.BoundTarget> result = new HashMap<>();
        if (!isDatabaseAvailable()) {
            return result;
        }
        String sql = "SELECT player_uuid, world_name, x, y, z, remote_range FROM " + table(TABLE_BASE);
        db.withConnection(conn -> {
            try (PreparedStatement ps = conn.prepareStatement(sql);
                 ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    try {
                        UUID uuid = UUID.fromString(rs.getString("player_uuid"));
                        String world = rs.getString("world_name");
                        if (world == null || world.isBlank()) {
                            continue;
                        }
                        result.put(uuid, new NetworkBindingManager.BoundTarget(
                                world,
                                rs.getInt("x"),
                                rs.getInt("y"),
                                rs.getInt("z"),
                                rs.getInt("remote_range")
                        ));
                    } catch (IllegalArgumentException ignored) {
                    }
                }
            }
            return null;
        });
        return result;
    }

    public void saveAllSync(Map<UUID, NetworkBindingManager.BoundTarget> bindings) {
        if (!isDatabaseAvailable()) {
            return;
        }
        String deleteSql = "DELETE FROM " + table(TABLE_BASE);
        String upsertSql = dialect().upsertSql(
                table(TABLE_BASE),
                List.of("player_uuid"),
                List.of("world_name", "x", "y", "z", "remote_range", "updated_at")
        );
        long now = System.currentTimeMillis();
        db.inTransaction(conn -> {
            try (PreparedStatement del = conn.prepareStatement(deleteSql)) {
                del.executeUpdate();
            }
            if (!bindings.isEmpty()) {
                try (PreparedStatement ps = conn.prepareStatement(upsertSql)) {
                    for (Map.Entry<UUID, NetworkBindingManager.BoundTarget> entry : bindings.entrySet()) {
                        NetworkBindingManager.BoundTarget t = entry.getValue();
                        ps.setString(1, entry.getKey().toString());
                        ps.setString(2, t.worldName());
                        ps.setInt(3, t.x());
                        ps.setInt(4, t.y());
                        ps.setInt(5, t.z());
                        ps.setInt(6, t.remoteRange());
                        ps.setLong(7, now);
                        ps.addBatch();
                    }
                    ps.executeBatch();
                }
            }
            return null;
        });
    }

    public void saveAllAsync(Map<UUID, NetworkBindingManager.BoundTarget> bindings) {
        if (!isDatabaseAvailable()) {
            return;
        }
        Map<UUID, NetworkBindingManager.BoundTarget> copy = new HashMap<>(bindings);
        long now = System.currentTimeMillis();
        transactionVoidAsync(conn -> {
            String deleteSql = "DELETE FROM " + table(TABLE_BASE);
            String upsertSql = dialect().upsertSql(
                    table(TABLE_BASE),
                    List.of("player_uuid"),
                    List.of("world_name", "x", "y", "z", "remote_range", "updated_at")
            );
            try (PreparedStatement del = conn.prepareStatement(deleteSql)) {
                del.executeUpdate();
            }
            if (!copy.isEmpty()) {
                try (PreparedStatement ps = conn.prepareStatement(upsertSql)) {
                    for (Map.Entry<UUID, NetworkBindingManager.BoundTarget> entry : copy.entrySet()) {
                        NetworkBindingManager.BoundTarget t = entry.getValue();
                        ps.setString(1, entry.getKey().toString());
                        ps.setString(2, t.worldName());
                        ps.setInt(3, t.x());
                        ps.setInt(4, t.y());
                        ps.setInt(5, t.z());
                        ps.setInt(6, t.remoteRange());
                        ps.setLong(7, now);
                        ps.addBatch();
                    }
                    ps.executeBatch();
                }
            }
        });
    }
}
