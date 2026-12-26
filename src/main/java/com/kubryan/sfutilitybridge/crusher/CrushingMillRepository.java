package com.kubryan.sfutilitybridge.crusher;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.crusher.CrushingMillModels.CrushingMillRecord;
import com.kubryan.sfutilitybridge.crusher.CrushingMillModels.CrushingMode;
import com.kubryan.sfutilitybridge.crusher.CrushingMillModels.CrushingTheme;
import com.kubryan.sfutilitybridge.crusher.CrushingMillModels.CrushingUpgradeType;
import com.kubryan.sfutilitybridge.crusher.CrushingMillModels.MillFacing;
import com.kubryan.sfutilitybridge.database.AbstractRepository;
import com.kubryan.sfutilitybridge.database.DatabaseManager;
import com.kubryan.sfutilitybridge.database.DatabaseMigration;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.inventory.ItemStack;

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
import java.util.Base64;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import java.util.logging.Level;

/**
 * 巨型雙齒輪粉碎磨坊持久化存取層（共用 SQLite/MySQL {@code sfub_crushing_mills}，停用時降級原子寫入 {@code crushing-mills.yml}）。
 */
public final class CrushingMillRepository extends AbstractRepository {

    public static final String MODULE_ID = "crushing_mill";

    private final SFUtilityBridge plugin;
    private final File fallbackFile;

    public CrushingMillRepository(SFUtilityBridge plugin, DatabaseManager db) {
        super(db, MODULE_ID);
        this.plugin = plugin;
        this.fallbackFile = new File(plugin.getDataFolder(), "crushing-mills.yml");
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
                    public String description() { return "Create crushing mills table"; }

                    @Override
                    public void migrate(MigrationContext context) throws SQLException {
                        context.execute(
                                "CREATE TABLE IF NOT EXISTS " + context.table("crushing_mills") + " ("
                                        + "block_key VARCHAR(128) PRIMARY KEY, "
                                        + "world_name VARCHAR(64) NOT NULL, "
                                        + "x INT NOT NULL, "
                                        + "y INT NOT NULL, "
                                        + "z INT NOT NULL, "
                                        + "owner_uuid VARCHAR(36) NOT NULL, "
                                        + "owner_name VARCHAR(32) NOT NULL, "
                                        + "facing VARCHAR(16) NOT NULL, "
                                        + "mode VARCHAR(24) NOT NULL, "
                                        + "theme VARCHAR(24) NOT NULL, "
                                        + "upgrade_0 VARCHAR(24) NOT NULL, "
                                        + "upgrade_1 VARCHAR(24) NOT NULL, "
                                        + "enabled INT NOT NULL, "
                                        + "sound_enabled INT NOT NULL, "
                                        + "pending_cobble_queue BIGINT NOT NULL DEFAULT 0, "
                                        + "total_processed BIGINT NOT NULL DEFAULT 0, "
                                        + "inputs_b64 TEXT, "
                                        + "outputs_b64 TEXT"
                                        + ")"
                        );
                    }
                }
        );
    }

    public List<CrushingMillRecord> loadAllSync() {
        if (isDatabaseAvailable()) {
            try {
                return db.withConnection(this::readAllFromDb);
            } catch (Throwable ex) {
                plugin.getLogger().log(Level.WARNING, "[CrushingMill] 讀取資料庫失敗，降級讀取 YAML。", ex);
            }
        }
        return loadFromYaml();
    }

    public void saveAllAsync(Collection<CrushingMillRecord> records) {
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
                plugin.getLogger().log(Level.WARNING, "[CrushingMill] 寫入資料庫失敗，降級寫入 YAML。", ex);
            }
        }
        saveToYaml(snapshot);
    }

    public void saveAllSync(Collection<CrushingMillRecord> records) {
        List<SnapshotRow> snapshot = snapshotOf(records);
        if (isDatabaseAvailable()) {
            try {
                db.inTransaction(conn -> {
                    replaceAllInDb(conn, snapshot);
                    return null;
                });
                return;
            } catch (Throwable ex) {
                plugin.getLogger().log(Level.WARNING, "[CrushingMill] 同步落盤失敗，改寫 YAML 備援。", ex);
            }
        }
        saveToYaml(snapshot);
    }

    private List<CrushingMillRecord> readAllFromDb(Connection conn) throws SQLException {
        List<CrushingMillRecord> out = new ArrayList<>();
        String sql = "SELECT block_key, world_name, x, y, z, owner_uuid, owner_name, facing, mode, theme, "
                + "upgrade_0, upgrade_1, enabled, sound_enabled, pending_cobble_queue, total_processed, "
                + "inputs_b64, outputs_b64 FROM " + table("crushing_mills");
        try (PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                try {
                    CrushingMillRecord rec = new CrushingMillRecord(
                            rs.getString("block_key"),
                            rs.getString("world_name"),
                            rs.getInt("x"),
                            rs.getInt("y"),
                            rs.getInt("z"),
                            UUID.fromString(rs.getString("owner_uuid")),
                            rs.getString("owner_name"),
                            MillFacing.fromString(rs.getString("facing")),
                            CrushingMode.fromString(rs.getString("mode")),
                            CrushingTheme.fromString(rs.getString("theme")),
                            CrushingUpgradeType.fromString(rs.getString("upgrade_0")),
                            CrushingUpgradeType.fromString(rs.getString("upgrade_1")),
                            rs.getInt("enabled") != 0,
                            rs.getInt("sound_enabled") != 0,
                            rs.getLong("pending_cobble_queue"),
                            rs.getLong("total_processed")
                    );
                    decodeArray(rs.getString("inputs_b64"), rec.inputSlots());
                    decodeArray(rs.getString("outputs_b64"), rec.outputSlots());
                    out.add(rec);
                } catch (IllegalArgumentException ignored) {
                }
            }
        }
        return out;
    }

    private void replaceAllInDb(Connection conn, List<SnapshotRow> rows) throws SQLException {
        String tbl = table("crushing_mills");
        try (PreparedStatement del = conn.prepareStatement("DELETE FROM " + tbl)) {
            del.executeUpdate();
        }
        if (rows.isEmpty()) return;
        String ins = "INSERT INTO " + tbl + " ("
                + "block_key, world_name, x, y, z, owner_uuid, owner_name, facing, mode, theme, "
                + "upgrade_0, upgrade_1, enabled, sound_enabled, pending_cobble_queue, total_processed, "
                + "inputs_b64, outputs_b64"
                + ") VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)";
        try (PreparedStatement ps = conn.prepareStatement(ins)) {
            for (SnapshotRow r : rows) {
                ps.setString(1, r.blockKey);
                ps.setString(2, r.worldName);
                ps.setInt(3, r.x);
                ps.setInt(4, r.y);
                ps.setInt(5, r.z);
                ps.setString(6, r.ownerUuid);
                ps.setString(7, r.ownerName);
                ps.setString(8, r.facing);
                ps.setString(9, r.mode);
                ps.setString(10, r.theme);
                ps.setString(11, r.upgrade0);
                ps.setString(12, r.upgrade1);
                ps.setInt(13, r.enabled ? 1 : 0);
                ps.setInt(14, r.soundEnabled ? 1 : 0);
                ps.setLong(15, r.pendingCobbleQueue);
                ps.setLong(16, r.totalProcessed);
                ps.setString(17, r.inputsB64);
                ps.setString(18, r.outputsB64);
                ps.addBatch();
            }
            ps.executeBatch();
        }
    }

    private List<CrushingMillRecord> loadFromYaml() {
        List<CrushingMillRecord> out = new ArrayList<>();
        if (!fallbackFile.exists()) return out;
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(fallbackFile);
        ConfigurationSection root = yaml.getConfigurationSection("mills");
        if (root == null) return out;
        for (String id : root.getKeys(false)) {
            ConfigurationSection sec = root.getConfigurationSection(id);
            if (sec == null) continue;
            try {
                String world = sec.getString("world", "world");
                int x = sec.getInt("x");
                int y = sec.getInt("y");
                int z = sec.getInt("z");
                CrushingMillRecord rec = new CrushingMillRecord(
                        CrushingMillModels.toBlockKey(world, x, y, z),
                        world, x, y, z,
                        UUID.fromString(sec.getString("owner-uuid", "")),
                        sec.getString("owner-name", "Unknown"),
                        MillFacing.fromString(sec.getString("facing")),
                        CrushingMode.fromString(sec.getString("mode")),
                        CrushingTheme.fromString(sec.getString("theme")),
                        CrushingUpgradeType.fromString(sec.getString("upgrade-0")),
                        CrushingUpgradeType.fromString(sec.getString("upgrade-1")),
                        sec.getBoolean("enabled", true),
                        sec.getBoolean("sound-enabled", true),
                        sec.getLong("pending-cobble-queue", 0L),
                        sec.getLong("total-processed", 0L)
                );
                decodeArray(sec.getString("inputs", ""), rec.inputSlots());
                decodeArray(sec.getString("outputs", ""), rec.outputSlots());
                out.add(rec);
            } catch (IllegalArgumentException ignored) {
            }
        }
        return out;
    }

    private void saveToYaml(List<SnapshotRow> rows) {
        YamlConfiguration yaml = new YamlConfiguration();
        int idx = 0;
        for (SnapshotRow r : rows) {
            String p = "mills.m_" + (idx++);
            yaml.set(p + ".world", r.worldName);
            yaml.set(p + ".x", r.x);
            yaml.set(p + ".y", r.y);
            yaml.set(p + ".z", r.z);
            yaml.set(p + ".owner-uuid", r.ownerUuid);
            yaml.set(p + ".owner-name", r.ownerName);
            yaml.set(p + ".facing", r.facing);
            yaml.set(p + ".mode", r.mode);
            yaml.set(p + ".theme", r.theme);
            yaml.set(p + ".upgrade-0", r.upgrade0);
            yaml.set(p + ".upgrade-1", r.upgrade1);
            yaml.set(p + ".enabled", r.enabled);
            yaml.set(p + ".sound-enabled", r.soundEnabled);
            yaml.set(p + ".pending-cobble-queue", r.pendingCobbleQueue);
            yaml.set(p + ".total-processed", r.totalProcessed);
            yaml.set(p + ".inputs", r.inputsB64);
            yaml.set(p + ".outputs", r.outputsB64);
        }
        try {
            File parent = fallbackFile.getParentFile();
            if (parent != null && !parent.exists()) parent.mkdirs();
            File tmp = new File(parent, fallbackFile.getName() + ".tmp");
            Files.writeString(tmp.toPath(), yaml.saveToString(), StandardCharsets.UTF_8);
            Files.move(tmp.toPath(), fallbackFile.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException ex) {
            plugin.getLogger().log(Level.WARNING, "[CrushingMill] 儲存 crushing-mills.yml 失敗。", ex);
        }
    }

    private record SnapshotRow(
            String blockKey,
            String worldName,
            int x, int y, int z,
            String ownerUuid,
            String ownerName,
            String facing,
            String mode,
            String theme,
            String upgrade0,
            String upgrade1,
            boolean enabled,
            boolean soundEnabled,
            long pendingCobbleQueue,
            long totalProcessed,
            String inputsB64,
            String outputsB64
    ) {
    }

    private static List<SnapshotRow> snapshotOf(Collection<CrushingMillRecord> records) {
        List<SnapshotRow> list = new ArrayList<>(records.size());
        for (CrushingMillRecord r : records) {
            list.add(new SnapshotRow(
                    r.blockKey(),
                    r.worldName(),
                    r.x(), r.y(), r.z(),
                    r.ownerUuid().toString(),
                    r.ownerName(),
                    r.facing().name(),
                    r.mode().name(),
                    r.theme().name(),
                    r.getUpgrade(0).name(),
                    r.getUpgrade(1).name(),
                    r.isEnabled(),
                    r.isSoundEnabled(),
                    r.pendingCobbleQueue(),
                    r.totalProcessed(),
                    encodeArray(r.inputSlots()),
                    encodeArray(r.outputSlots())
            ));
        }
        return list;
    }

    private static String encodeItem(ItemStack stack) {
        if (stack == null || stack.getType().isAir() || stack.getAmount() <= 0) return "";
        return Base64.getEncoder().encodeToString(stack.serializeAsBytes());
    }

    private static ItemStack decodeItem(String b64) {
        if (b64 == null || b64.isBlank()) return null;
        try {
            return ItemStack.deserializeBytes(Base64.getDecoder().decode(b64.trim()));
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static String encodeArray(ItemStack[] items) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < items.length; i++) {
            if (i > 0) sb.append(';');
            sb.append(encodeItem(items[i]));
        }
        return sb.toString();
    }

    private static void decodeArray(String raw, ItemStack[] target) {
        if (raw == null || raw.isEmpty()) return;
        String[] parts = raw.split(";", -1);
        for (int i = 0; i < Math.min(parts.length, target.length); i++) {
            target[i] = decodeItem(parts[i]);
        }
    }
}
