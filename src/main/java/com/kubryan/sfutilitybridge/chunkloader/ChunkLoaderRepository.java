package com.kubryan.sfutilitybridge.chunkloader;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.database.AbstractRepository;
import com.kubryan.sfutilitybridge.database.DatabaseManager;
import com.kubryan.sfutilitybridge.database.DatabaseMigration;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import java.util.logging.Level;

/**
 * 區塊加載器資料庫存取層（優先使用共用 SQLite/MySQL，資料庫停用時自動降級至 chunk-loaders.yml）。
 */
public class ChunkLoaderRepository extends AbstractRepository {

    private final SFUtilityBridge plugin;
    private final File fallbackFile;

    public ChunkLoaderRepository(SFUtilityBridge plugin, DatabaseManager db) {
        super(db, "chunk_loader");
        this.plugin = plugin;
        this.fallbackFile = new File(plugin.getDataFolder(), "chunk-loaders.yml");
    }

    @Override
    protected List<DatabaseMigration> defineMigrations() {
        return List.of(
                new DatabaseMigration() {
                    @Override
                    public String moduleId() {
                        return "chunk_loader";
                    }

                    @Override
                    public int version() {
                        return 1;
                    }

                    @Override
                    public String description() {
                        return "Create chunk_loaders table";
                    }

                    @Override
                    public void migrate(MigrationContext context) throws java.sql.SQLException {
                        String tbl = context.table("chunk_loaders");
                        context.execute(
                                "CREATE TABLE IF NOT EXISTS " + tbl + " ("
                                        + "block_key VARCHAR(128) PRIMARY KEY, "
                                        + "world_name VARCHAR(64) NOT NULL, "
                                        + "x INT NOT NULL, "
                                        + "y INT NOT NULL, "
                                        + "z INT NOT NULL, "
                                        + "owner_uuid VARCHAR(36) NOT NULL, "
                                        + "owner_name VARCHAR(32) NOT NULL, "
                                        + "advanced INT NOT NULL, "
                                        + "radius INT NOT NULL, "
                                        + "enabled INT NOT NULL, "
                                        + "keep_offline INT NOT NULL, "
                                        + "fuel_seconds DOUBLE NOT NULL"
                                        + ")"
                        );
                    }
                }
        );
    }

    public List<ChunkLoaderRecord> loadAllSync() {
        if (isDatabaseAvailable()) {
            try {
                String sql = "SELECT block_key, world_name, x, y, z, owner_uuid, owner_name, advanced, radius, enabled, keep_offline, fuel_seconds FROM "
                        + table("chunk_loaders");
                return db.withConnection(conn -> {
                    List<ChunkLoaderRecord> list = new ArrayList<>();
                    try (PreparedStatement ps = conn.prepareStatement(sql);
                         ResultSet rs = ps.executeQuery()) {
                        while (rs.next()) {
                            try {
                                UUID owner = UUID.fromString(rs.getString("owner_uuid"));
                                list.add(new ChunkLoaderRecord(
                                        rs.getString("block_key"),
                                        rs.getString("world_name"),
                                        rs.getInt("x"),
                                        rs.getInt("y"),
                                        rs.getInt("z"),
                                        owner,
                                        rs.getString("owner_name"),
                                        rs.getInt("advanced") != 0,
                                        rs.getInt("radius"),
                                        rs.getInt("enabled") != 0,
                                        rs.getInt("keep_offline") != 0,
                                        rs.getDouble("fuel_seconds")
                                ));
                            } catch (IllegalArgumentException ignored) {
                            }
                        }
                    }
                    return list;
                });
            } catch (Throwable ex) {
                plugin.getLogger().log(Level.WARNING, "自資料庫讀取區塊加載器失敗，嘗試回退 YAML。", ex);
            }
        }
        return loadFromYaml();
    }

    public void replaceAllAsync(Collection<ChunkLoaderRecord> records) {
        List<ChunkLoaderRecord> snapshot = new ArrayList<>(records.size());
        for (ChunkLoaderRecord r : records) {
            snapshot.add(r.copy());
        }
        if (isDatabaseAvailable()) {
            db.serializedTransactionVoidAsync(moduleId(), conn -> writeAll(conn, snapshot))
                    .exceptionally(ex -> {
                        plugin.getLogger().log(Level.WARNING, "非同步儲存區塊加載器失敗", ex);
                        return null;
                    });
            return;
        }
        saveToYaml(snapshot);
    }

    public void replaceAllSync(Collection<ChunkLoaderRecord> records) {
        List<ChunkLoaderRecord> snapshot = new ArrayList<>(records.size());
        for (ChunkLoaderRecord r : records) {
            snapshot.add(r.copy());
        }
        if (isDatabaseAvailable()) {
            try {
                db.inTransaction(conn -> {
                    writeAll(conn, snapshot);
                    return null;
                });
                return;
            } catch (Throwable ex) {
                plugin.getLogger().log(Level.WARNING, "同步儲存區塊加載器至資料庫失敗，改存至 YAML。", ex);
            }
        }
        saveToYaml(snapshot);
    }

    private void writeAll(Connection conn, List<ChunkLoaderRecord> snapshot) throws java.sql.SQLException {
        String tbl = table("chunk_loaders");
        try (PreparedStatement del = conn.prepareStatement("DELETE FROM " + tbl)) {
            del.executeUpdate();
        }
        if (snapshot.isEmpty()) {
            return;
        }
        String insert = "INSERT INTO " + tbl
                + " (block_key, world_name, x, y, z, owner_uuid, owner_name, advanced, radius, enabled, keep_offline, fuel_seconds) "
                + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)";
        try (PreparedStatement ps = conn.prepareStatement(insert)) {
            for (ChunkLoaderRecord r : snapshot) {
                ps.setString(1, r.getBlockKey());
                ps.setString(2, r.getWorldName());
                ps.setInt(3, r.getX());
                ps.setInt(4, r.getY());
                ps.setInt(5, r.getZ());
                ps.setString(6, r.getOwnerUuid().toString());
                ps.setString(7, r.getOwnerName());
                ps.setInt(8, r.isAdvanced() ? 1 : 0);
                ps.setInt(9, r.getRadius());
                ps.setInt(10, r.isEnabled() ? 1 : 0);
                ps.setInt(11, r.isKeepLoadedOffline() ? 1 : 0);
                ps.setDouble(12, r.getFuelSeconds());
                ps.addBatch();
            }
            ps.executeBatch();
        }
    }

    private List<ChunkLoaderRecord> loadFromYaml() {
        List<ChunkLoaderRecord> list = new ArrayList<>();
        if (!fallbackFile.exists()) {
            return list;
        }
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(fallbackFile);
        ConfigurationSection root = yaml.getConfigurationSection("loaders");
        if (root == null) {
            return list;
        }
        for (String key : root.getKeys(false)) {
            ConfigurationSection sec = root.getConfigurationSection(key);
            if (sec == null) {
                continue;
            }
            try {
                String world = sec.getString("world", "world");
                int x = sec.getInt("x");
                int y = sec.getInt("y");
                int z = sec.getInt("z");
                UUID owner = UUID.fromString(sec.getString("owner-uuid", ""));
                list.add(new ChunkLoaderRecord(
                        ChunkLoaderRecord.makeBlockKey(world, x, y, z),
                        world, x, y, z,
                        owner,
                        sec.getString("owner-name", "Unknown"),
                        sec.getBoolean("advanced", false),
                        sec.getInt("radius", 0),
                        sec.getBoolean("enabled", true),
                        sec.getBoolean("keep-offline", false),
                        sec.getDouble("fuel-seconds", 0.0)
                ));
            } catch (IllegalArgumentException ignored) {
            }
        }
        return list;
    }

    private void saveToYaml(List<ChunkLoaderRecord> snapshot) {
        YamlConfiguration yaml = new YamlConfiguration();
        int idx = 0;
        for (ChunkLoaderRecord r : snapshot) {
            String path = "loaders.loader_" + (idx++);
            yaml.set(path + ".world", r.getWorldName());
            yaml.set(path + ".x", r.getX());
            yaml.set(path + ".y", r.getY());
            yaml.set(path + ".z", r.getZ());
            yaml.set(path + ".owner-uuid", r.getOwnerUuid().toString());
            yaml.set(path + ".owner-name", r.getOwnerName());
            yaml.set(path + ".advanced", r.isAdvanced());
            yaml.set(path + ".radius", r.getRadius());
            yaml.set(path + ".enabled", r.isEnabled());
            yaml.set(path + ".keep-offline", r.isKeepLoadedOffline());
            yaml.set(path + ".fuel-seconds", r.getFuelSeconds());
        }
        try {
            yaml.save(fallbackFile);
        } catch (IOException ex) {
            plugin.getLogger().log(Level.WARNING, "儲存 chunk-loaders.yml 失敗", ex);
        }
    }
}
