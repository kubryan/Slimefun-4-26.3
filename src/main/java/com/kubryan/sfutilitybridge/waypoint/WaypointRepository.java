package com.kubryan.sfutilitybridge.waypoint;

import com.kubryan.sfutilitybridge.database.AbstractRepository;
import com.kubryan.sfutilitybridge.database.DatabaseManager;
import com.kubryan.sfutilitybridge.database.DatabaseMigration;
import org.bukkit.Material;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 路徑點資料存取層（sfub_waypoints）。
 */
public final class WaypointRepository extends AbstractRepository {

    public static final String TABLE_BASE = "waypoints";

    public WaypointRepository(DatabaseManager db) {
        super(db, "waypoints");
    }

    @Override
    protected List<DatabaseMigration> defineMigrations() {
        return List.of(new DatabaseMigration() {
            @Override
            public String moduleId() {
                return "waypoints";
            }

            @Override
            public int version() {
                return 1;
            }

            @Override
            public String description() {
                return "Create player waypoints table";
            }

            @Override
            public void migrate(MigrationContext ctx) throws SQLException {
                ctx.execute(
                        "CREATE TABLE IF NOT EXISTS " + ctx.table(TABLE_BASE) + " ("
                                + "player_uuid VARCHAR(36) NOT NULL, "
                                + "waypoint_id VARCHAR(64) NOT NULL, "
                                + "name VARCHAR(128) NOT NULL, "
                                + "world_name VARCHAR(128) NOT NULL, "
                                + "x INT NOT NULL, "
                                + "y INT NOT NULL, "
                                + "z INT NOT NULL, "
                                + "biome_display VARCHAR(128) NOT NULL, "
                                + "icon VARCHAR(64) NOT NULL, "
                                + "PRIMARY KEY (player_uuid, waypoint_id)"
                                + ")" + ctx.dialect().tableOptions()
                );
            }
        });
    }

    public boolean isReady() {
        return isDatabaseAvailable();
    }

    public Map<UUID, List<WaypointManager.Waypoint>> loadAllSync() {
        Map<UUID, List<WaypointManager.Waypoint>> result = new HashMap<>();
        if (!isDatabaseAvailable()) {
            return result;
        }
        String sql = "SELECT player_uuid, waypoint_id, name, world_name, x, y, z, biome_display, icon FROM "
                + table(TABLE_BASE);
        db.withConnection(conn -> {
            try (PreparedStatement ps = conn.prepareStatement(sql);
                 ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    try {
                        UUID uuid = UUID.fromString(rs.getString("player_uuid"));
                        String id = rs.getString("waypoint_id");
                        String name = rs.getString("name");
                        String world = rs.getString("world_name");
                        int x = rs.getInt("x");
                        int y = rs.getInt("y");
                        int z = rs.getInt("z");
                        String biome = rs.getString("biome_display");
                        Material icon = Material.matchMaterial(rs.getString("icon"));
                        if (icon == null || !icon.isItem()) {
                            icon = Material.CAMPFIRE;
                        }
                        result.computeIfAbsent(uuid, k -> new ArrayList<>())
                                .add(new WaypointManager.Waypoint(id, name, world, x, y, z, biome, icon));
                    } catch (IllegalArgumentException ignored) {
                    }
                }
            }
            return null;
        });
        return result;
    }

    public void saveAllSync(Map<UUID, List<WaypointManager.Waypoint>> snapshot) {
        if (!isDatabaseAvailable()) {
            return;
        }
        String deleteSql = "DELETE FROM " + table(TABLE_BASE);
        String insertSql = "INSERT INTO " + table(TABLE_BASE)
                + " (player_uuid, waypoint_id, name, world_name, x, y, z, biome_display, icon) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)";
        db.inTransaction(conn -> {
            try (PreparedStatement del = conn.prepareStatement(deleteSql)) {
                del.executeUpdate();
            }
            try (PreparedStatement ps = conn.prepareStatement(insertSql)) {
                for (Map.Entry<UUID, List<WaypointManager.Waypoint>> entry : snapshot.entrySet()) {
                    String uuidStr = entry.getKey().toString();
                    for (WaypointManager.Waypoint wp : entry.getValue()) {
                        ps.setString(1, uuidStr);
                        ps.setString(2, wp.id());
                        ps.setString(3, wp.name());
                        ps.setString(4, wp.worldName());
                        ps.setInt(5, wp.x());
                        ps.setInt(6, wp.y());
                        ps.setInt(7, wp.z());
                        ps.setString(8, wp.biomeDisplay());
                        ps.setString(9, wp.icon().name());
                        ps.addBatch();
                    }
                }
                ps.executeBatch();
            }
            return null;
        });
    }

    public void saveAllAsync(Map<UUID, List<WaypointManager.Waypoint>> snapshot) {
        if (!isDatabaseAvailable()) {
            return;
        }
        Map<UUID, List<WaypointManager.Waypoint>> copy = new HashMap<>();
        for (Map.Entry<UUID, List<WaypointManager.Waypoint>> entry : snapshot.entrySet()) {
            copy.put(entry.getKey(), new ArrayList<>(entry.getValue()));
        }
        serializedTransactionVoidAsync(conn -> {
            String deleteSql = "DELETE FROM " + table(TABLE_BASE);
            String insertSql = "INSERT INTO " + table(TABLE_BASE)
                    + " (player_uuid, waypoint_id, name, world_name, x, y, z, biome_display, icon) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)";
            try (PreparedStatement del = conn.prepareStatement(deleteSql)) {
                del.executeUpdate();
            }
            try (PreparedStatement ps = conn.prepareStatement(insertSql)) {
                for (Map.Entry<UUID, List<WaypointManager.Waypoint>> entry : copy.entrySet()) {
                    String uuidStr = entry.getKey().toString();
                    for (WaypointManager.Waypoint wp : entry.getValue()) {
                        ps.setString(1, uuidStr);
                        ps.setString(2, wp.id());
                        ps.setString(3, wp.name());
                        ps.setString(4, wp.worldName());
                        ps.setInt(5, wp.x());
                        ps.setInt(6, wp.y());
                        ps.setInt(7, wp.z());
                        ps.setString(8, wp.biomeDisplay());
                        ps.setString(9, wp.icon().name());
                        ps.addBatch();
                    }
                }
                ps.executeBatch();
            }
        });
    }
}
