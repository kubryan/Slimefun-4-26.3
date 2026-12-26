package com.kubryan.sfutilitybridge.kinetic;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.database.AbstractRepository;
import com.kubryan.sfutilitybridge.database.DatabaseManager;
import com.kubryan.sfutilitybridge.database.DatabaseMigration;
import com.kubryan.sfutilitybridge.kinetic.KineticModels.KineticFacing;
import com.kubryan.sfutilitybridge.kinetic.KineticModels.KineticGeneratorRecord;
import com.kubryan.sfutilitybridge.kinetic.KineticModels.KineticGeneratorType;
import com.kubryan.sfutilitybridge.kinetic.KineticModels.KineticTheme;
import com.kubryan.sfutilitybridge.kinetic.KineticModels.KineticUpgradeType;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import java.util.logging.Level;

/**
 * 動能綠能工坊（風力風車／水力水車）資料持久化層：
 * 優先共用 SQLite／MySQL（{@code sfub_kinetic_generators}），資料庫停用時降級原子寫入 {@code kinetic-generators.yml}。
 */
public final class KineticRepository extends AbstractRepository {

    public static final String MODULE_ID = "kinetic_energy";

    private final SFUtilityBridge plugin;
    private final File fallbackFile;

    public KineticRepository(SFUtilityBridge plugin, DatabaseManager db) {
        super(db, MODULE_ID);
        this.plugin = plugin;
        this.fallbackFile = new File(plugin.getDataFolder(), "kinetic-generators.yml");
    }

    @Override
    protected List<DatabaseMigration> defineMigrations() {
        return List.of(
                new DatabaseMigration() {
                    @Override
                    public String moduleId() { return MODULE_ID; }

                    @Override
                    public int version() { return 1; }

                    @Override
                    public String description() { return "Create kinetic generators table"; }

                    @Override
                    public void migrate(MigrationContext context) throws SQLException {
                        context.execute(
                                "CREATE TABLE IF NOT EXISTS " + context.table("kinetic_generators") + " ("
                                        + "block_key VARCHAR(128) PRIMARY KEY, "
                                        + "gen_type VARCHAR(24) NOT NULL, "
                                        + "world_name VARCHAR(64) NOT NULL, "
                                        + "x INT NOT NULL, "
                                        + "y INT NOT NULL, "
                                        + "z INT NOT NULL, "
                                        + "owner_uuid VARCHAR(36) NOT NULL, "
                                        + "owner_name VARCHAR(32) NOT NULL, "
                                        + "facing VARCHAR(16) NOT NULL, "
                                        + "theme VARCHAR(32) NOT NULL, "
                                        + "rotor_count INT NOT NULL, "
                                        + "upgrade_type VARCHAR(32) NOT NULL, "
                                        + "enabled INT NOT NULL, "
                                        + "sound_enabled INT NOT NULL"
                                        + ")"
                        );
                    }
                }
        );
    }

    public List<KineticGeneratorRecord> loadAllSync() {
        if (isDatabaseAvailable()) {
            try {
                return db.withConnection(this::readAllFromDb);
            } catch (Throwable ex) {
                plugin.getLogger().log(Level.WARNING, "[KineticEnergy] 讀取資料庫失敗，降級讀取 YAML。", ex);
            }
        }
        return loadFromYaml();
    }

    public void saveAllAsync(Collection<KineticGeneratorRecord> records) {
        List<SnapshotRow> snapshot = snapshotOf(records);
        if (isDatabaseAvailable() && db.isAsyncAvailable()) {
            db.serializedTransactionVoidAsync(MODULE_ID, conn -> replaceAllInDb(conn, snapshot));
            return;
        }
        if (isDatabaseAvailable()) {
            try {
                db.inTransaction(conn -> {
                    replaceAllInDb(conn, snapshot);
                    return null;
                });
                return;
            } catch (Throwable ex) {
                plugin.getLogger().log(Level.WARNING, "[KineticEnergy] 同步寫入資料庫失敗，降級存至 YAML。", ex);
            }
        }
        saveToYaml(snapshot);
    }

    public void saveAllSync(Collection<KineticGeneratorRecord> records) {
        List<SnapshotRow> snapshot = snapshotOf(records);
        if (isDatabaseAvailable()) {
            try {
                db.inTransaction(conn -> {
                    replaceAllInDb(conn, snapshot);
                    return null;
                });
                return;
            } catch (Throwable ex) {
                plugin.getLogger().log(Level.WARNING, "[KineticEnergy] 關服同步寫入資料庫失敗，降級存至 YAML。", ex);
            }
        }
        saveToYaml(snapshot);
    }

    private record SnapshotRow(
            String blockKey,
            String genType,
            String worldName,
            int x,
            int y,
            int z,
            String ownerUuid,
            String ownerName,
            String facing,
            String theme,
            int rotorCount,
            String upgradeType,
            int enabled,
            int soundEnabled
    ) {
    }

    private static List<SnapshotRow> snapshotOf(Collection<KineticGeneratorRecord> records) {
        List<SnapshotRow> list = new ArrayList<>(records.size());
        for (KineticGeneratorRecord r : records) {
            list.add(new SnapshotRow(
                    r.blockKey(),
                    r.type().name(),
                    r.worldName(),
                    r.x(), r.y(), r.z(),
                    r.ownerUuid().toString(),
                    r.ownerName(),
                    r.facing().name(),
                    r.theme().name(),
                    r.rotorCount(),
                    r.upgrade().name(),
                    r.isEnabled() ? 1 : 0,
                    r.isSoundEnabled() ? 1 : 0
            ));
        }
        return list;
    }

    private List<KineticGeneratorRecord> readAllFromDb(Connection conn) throws SQLException {
        List<KineticGeneratorRecord> out = new ArrayList<>();
        String sql = "SELECT block_key, gen_type, world_name, x, y, z, owner_uuid, owner_name, "
                + "facing, theme, rotor_count, upgrade_type, enabled, sound_enabled "
                + "FROM " + db.table("kinetic_generators");
        try (PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                KineticGeneratorType type = KineticGeneratorType.fromName(rs.getString(2));
                if (type == null) continue;
                try {
                    out.add(new KineticGeneratorRecord(
                            rs.getString(1),
                            type,
                            rs.getString(3),
                            rs.getInt(4),
                            rs.getInt(5),
                            rs.getInt(6),
                            UUID.fromString(rs.getString(7)),
                            rs.getString(8),
                            KineticFacing.fromName(rs.getString(9)),
                            KineticTheme.fromName(rs.getString(10), type),
                            rs.getInt(11),
                            KineticUpgradeType.fromName(rs.getString(12)),
                            rs.getInt(13) != 0,
                            rs.getInt(14) != 0
                    ));
                } catch (IllegalArgumentException ignored) {
                }
            }
        }
        return out;
    }

    private void replaceAllInDb(Connection conn, List<SnapshotRow> rows) throws SQLException {
        String table = db.table("kinetic_generators");
        try (PreparedStatement del = conn.prepareStatement("DELETE FROM " + table)) {
            del.executeUpdate();
        }
        if (rows.isEmpty()) {
            return;
        }
        String insSql = "INSERT INTO " + table
                + " (block_key, gen_type, world_name, x, y, z, owner_uuid, owner_name, "
                + "facing, theme, rotor_count, upgrade_type, enabled, sound_enabled) "
                + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)";
        try (PreparedStatement ins = conn.prepareStatement(insSql)) {
            for (SnapshotRow r : rows) {
                ins.setString(1, r.blockKey());
                ins.setString(2, r.genType());
                ins.setString(3, r.worldName());
                ins.setInt(4, r.x());
                ins.setInt(5, r.y());
                ins.setInt(6, r.z());
                ins.setString(7, r.ownerUuid());
                ins.setString(8, r.ownerName());
                ins.setString(9, r.facing());
                ins.setString(10, r.theme());
                ins.setInt(11, r.rotorCount());
                ins.setString(12, r.upgradeType());
                ins.setInt(13, r.enabled());
                ins.setInt(14, r.soundEnabled());
                ins.addBatch();
            }
            ins.executeBatch();
        }
    }

    private List<KineticGeneratorRecord> loadFromYaml() {
        List<KineticGeneratorRecord> out = new ArrayList<>();
        if (!fallbackFile.exists()) {
            return out;
        }
        YamlConfiguration yml = YamlConfiguration.loadConfiguration(fallbackFile);
        ConfigurationSection sec = yml.getConfigurationSection("generators");
        if (sec == null) {
            return out;
        }
        for (String id : sec.getKeys(false)) {
            ConfigurationSection s = sec.getConfigurationSection(id);
            if (s == null) continue;
            KineticGeneratorType type = KineticGeneratorType.fromName(s.getString("type"));
            if (type == null) continue;
            try {
                String world = s.getString("world", "world");
                int x = s.getInt("x");
                int y = s.getInt("y");
                int z = s.getInt("z");
                out.add(new KineticGeneratorRecord(
                        KineticModels.toBlockKey(world, x, y, z),
                        type,
                        world, x, y, z,
                        UUID.fromString(s.getString("owner-uuid", UUID.randomUUID().toString())),
                        s.getString("owner-name", "Unknown"),
                        KineticFacing.fromName(s.getString("facing")),
                        KineticTheme.fromName(s.getString("theme"), type),
                        s.getInt("rotor-count", 0),
                        KineticUpgradeType.fromName(s.getString("upgrade")),
                        s.getBoolean("enabled", true),
                        s.getBoolean("sound-enabled", true)
                ));
            } catch (IllegalArgumentException ignored) {
            }
        }
        return out;
    }

    private synchronized void saveToYaml(List<SnapshotRow> rows) {
        YamlConfiguration yml = new YamlConfiguration();
        for (int i = 0; i < rows.size(); i++) {
            SnapshotRow r = rows.get(i);
            String p = "generators.g" + i + ".";
            yml.set(p + "type", r.genType());
            yml.set(p + "world", r.worldName());
            yml.set(p + "x", r.x());
            yml.set(p + "y", r.y());
            yml.set(p + "z", r.z());
            yml.set(p + "owner-uuid", r.ownerUuid());
            yml.set(p + "owner-name", r.ownerName());
            yml.set(p + "facing", r.facing());
            yml.set(p + "theme", r.theme());
            yml.set(p + "rotor-count", r.rotorCount());
            yml.set(p + "upgrade", r.upgradeType());
            yml.set(p + "enabled", r.enabled() != 0);
            yml.set(p + "sound-enabled", r.soundEnabled() != 0);
        }
        try {
            File parent = fallbackFile.getParentFile();
            if (parent != null && !parent.exists()) {
                parent.mkdirs();
            }
            File tmp = new File(parent, fallbackFile.getName() + ".tmp");
            Files.writeString(tmp.toPath(), yml.saveToString(), StandardCharsets.UTF_8);
            Files.move(tmp.toPath(), fallbackFile.toPath(), StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException ex) {
            plugin.getLogger().log(Level.WARNING, "[KineticEnergy] 寫入 kinetic-generators.yml 失敗", ex);
        }
    }
}
