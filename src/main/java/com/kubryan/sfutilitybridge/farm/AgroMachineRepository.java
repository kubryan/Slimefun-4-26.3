package com.kubryan.sfutilitybridge.farm;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.database.AbstractRepository;
import com.kubryan.sfutilitybridge.database.DatabaseManager;
import com.kubryan.sfutilitybridge.database.DatabaseMigration;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.inventory.ItemStack;

import java.io.File;
import java.io.IOException;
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
 * 自動化農牧擴充機器持久化存取層（共用 SQLite/MySQL，停用時降級 agro-machines.yml）。
 */
public final class AgroMachineRepository extends AbstractRepository {

    private final SFUtilityBridge plugin;
    private final File fallbackFile;

    public AgroMachineRepository(SFUtilityBridge plugin, DatabaseManager db) {
        super(db, "agro_machines");
        this.plugin = plugin;
        this.fallbackFile = new File(plugin.getDataFolder(), "agro-machines.yml");
    }

    @Override
    protected List<DatabaseMigration> defineMigrations() {
        return List.of(new DatabaseMigration() {
            @Override
            public String moduleId() { return "agro_machines"; }

            @Override
            public int version() { return 1; }

            @Override
            public String description() { return "Create agro_machines table"; }

            @Override
            public void migrate(MigrationContext context) throws SQLException {
                String tbl = context.table("agro_machines");
                context.execute(
                        "CREATE TABLE IF NOT EXISTS " + tbl + " ("
                                + "block_key VARCHAR(128) PRIMARY KEY, "
                                + "machine_type VARCHAR(48) NOT NULL, "
                                + "world_name VARCHAR(64) NOT NULL, "
                                + "x INT NOT NULL, y INT NOT NULL, z INT NOT NULL, "
                                + "owner_uuid VARCHAR(36) NOT NULL, "
                                + "owner_name VARCHAR(32) NOT NULL, "
                                + "enabled INT NOT NULL, "
                                + "option_flag INT NOT NULL, "
                                + "stored_exp INT NOT NULL DEFAULT 0, "
                                + "tool_b64 TEXT, "
                                + "inputs_b64 TEXT, "
                                + "outputs_b64 TEXT"
                                + ")"
                );
            }
        }, new DatabaseMigration() {
            @Override
            public String moduleId() { return "agro_machines"; }

            @Override
            public int version() { return 2; }

            @Override
            public String description() { return "Add extra_flags column to agro_machines"; }

            @Override
            public void migrate(MigrationContext context) throws SQLException {
                String tbl = context.table("agro_machines");
                try {
                    context.execute("ALTER TABLE " + tbl + " ADD COLUMN extra_flags INT NOT NULL DEFAULT 0");
                } catch (SQLException ignored) {
                    // 欄位若已存在則略過
                }
            }
        });
    }

    public List<AgroMachineRecord> loadAllSync() {
        if (isDatabaseAvailable()) {
            try {
                String sql = "SELECT block_key, machine_type, world_name, x, y, z, owner_uuid, owner_name, "
                        + "enabled, option_flag, extra_flags, stored_exp, tool_b64, inputs_b64, outputs_b64 FROM "
                        + table("agro_machines");
                return db.withConnection(conn -> {
                    List<AgroMachineRecord> list = new ArrayList<>();
                    try (PreparedStatement ps = conn.prepareStatement(sql);
                         ResultSet rs = ps.executeQuery()) {
                        while (rs.next()) {
                            try {
                                AgroMachineType type = AgroMachineType.fromId(rs.getString("machine_type"));
                                if (type == null) continue;
                                UUID owner = UUID.fromString(rs.getString("owner_uuid"));
                                AgroMachineRecord rec = new AgroMachineRecord(
                                        rs.getString("block_key"),
                                        type,
                                        rs.getString("world_name"),
                                        rs.getInt("x"),
                                        rs.getInt("y"),
                                        rs.getInt("z"),
                                        owner,
                                        rs.getString("owner_name"),
                                        rs.getInt("enabled") != 0,
                                        rs.getInt("option_flag") != 0,
                                        rs.getInt("extra_flags"),
                                        rs.getInt("stored_exp")
                                );
                                rec.setTool(decodeItem(rs.getString("tool_b64")));
                                decodeArray(rs.getString("inputs_b64"), rec.getInputSlots());
                                decodeArray(rs.getString("outputs_b64"), rec.getOutputSlots());
                                list.add(rec);
                            } catch (IllegalArgumentException ignored) {
                            }
                        }
                    }
                    return list;
                });
            } catch (Throwable ex) {
                plugin.getLogger().log(Level.WARNING, "自資料庫讀取農牧擴充機器失敗，改嘗試 YAML。", ex);
            }
        }
        return loadFromYaml();
    }

    public void replaceAllAsync(Collection<AgroMachineRecord> records) {
        List<AgroMachineRecord> snapshot = new ArrayList<>(records.size());
        for (AgroMachineRecord r : records) {
            snapshot.add(r.deepCopy());
        }
        if (isDatabaseAvailable()) {
            db.serializedTransactionVoidAsync(moduleId(), conn -> writeAll(conn, snapshot))
                    .exceptionally(ex -> {
                        plugin.getLogger().log(Level.WARNING, "非同步儲存農牧擴充機器失敗", ex);
                        return null;
                    });
            return;
        }
        saveToYaml(snapshot);
    }

    public void replaceAllSync(Collection<AgroMachineRecord> records) {
        List<AgroMachineRecord> snapshot = new ArrayList<>(records.size());
        for (AgroMachineRecord r : records) {
            snapshot.add(r.deepCopy());
        }
        if (isDatabaseAvailable()) {
            try {
                db.inTransaction(conn -> {
                    writeAll(conn, snapshot);
                    return null;
                });
                return;
            } catch (Throwable ex) {
                plugin.getLogger().log(Level.WARNING, "同步儲存農牧擴充機器至資料庫失敗，改存至 YAML。", ex);
            }
        }
        saveToYaml(snapshot);
    }

    private void writeAll(Connection conn, List<AgroMachineRecord> snapshot) throws SQLException {
        String tbl = table("agro_machines");
        try (PreparedStatement del = conn.prepareStatement("DELETE FROM " + tbl)) {
            del.executeUpdate();
        }
        if (snapshot.isEmpty()) {
            return;
        }
        String insert = "INSERT INTO " + tbl
                + " (block_key, machine_type, world_name, x, y, z, owner_uuid, owner_name, enabled, option_flag, extra_flags, stored_exp, tool_b64, inputs_b64, outputs_b64) "
                + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)";
        try (PreparedStatement ps = conn.prepareStatement(insert)) {
            for (AgroMachineRecord r : snapshot) {
                ps.setString(1, r.getBlockKey());
                ps.setString(2, r.getType().getSlimefunId());
                ps.setString(3, r.getWorldName());
                ps.setInt(4, r.getX());
                ps.setInt(5, r.getY());
                ps.setInt(6, r.getZ());
                ps.setString(7, r.getOwnerUuid().toString());
                ps.setString(8, r.getOwnerName());
                ps.setInt(9, r.isEnabled() ? 1 : 0);
                ps.setInt(10, r.isOptionFlag() ? 1 : 0);
                ps.setInt(11, r.getExtraFlags());
                ps.setInt(12, r.getStoredExp());
                ps.setString(13, encodeItem(r.getTool()));
                ps.setString(14, encodeArray(r.getInputSlots()));
                ps.setString(15, encodeArray(r.getOutputSlots()));
                ps.addBatch();
            }
            ps.executeBatch();
        }
    }

    private List<AgroMachineRecord> loadFromYaml() {
        List<AgroMachineRecord> list = new ArrayList<>();
        if (!fallbackFile.exists()) {
            return list;
        }
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(fallbackFile);
        ConfigurationSection root = yaml.getConfigurationSection("machines");
        if (root == null) {
            return list;
        }
        for (String key : root.getKeys(false)) {
            ConfigurationSection sec = root.getConfigurationSection(key);
            if (sec == null) continue;
            try {
                AgroMachineType type = AgroMachineType.fromId(sec.getString("type", ""));
                if (type == null) continue;
                String world = sec.getString("world", "world");
                int x = sec.getInt("x");
                int y = sec.getInt("y");
                int z = sec.getInt("z");
                UUID owner = UUID.fromString(sec.getString("owner-uuid", ""));
                AgroMachineRecord rec = new AgroMachineRecord(
                        AgroMachineRecord.makeBlockKey(world, x, y, z),
                        type, world, x, y, z, owner,
                        sec.getString("owner-name", "Unknown"),
                        sec.getBoolean("enabled", true),
                        sec.getBoolean("option-flag", false),
                        sec.getInt("extra-flags", 0),
                        sec.getInt("stored-exp", 0)
                );
                rec.setTool(decodeItem(sec.getString("tool", "")));
                decodeArray(sec.getString("inputs", ""), rec.getInputSlots());
                decodeArray(sec.getString("outputs", ""), rec.getOutputSlots());
                list.add(rec);
            } catch (IllegalArgumentException ignored) {
            }
        }
        return list;
    }

    private void saveToYaml(List<AgroMachineRecord> snapshot) {
        YamlConfiguration yaml = new YamlConfiguration();
        int idx = 0;
        for (AgroMachineRecord r : snapshot) {
            String p = "machines.m_" + (idx++);
            yaml.set(p + ".type", r.getType().getSlimefunId());
            yaml.set(p + ".world", r.getWorldName());
            yaml.set(p + ".x", r.getX());
            yaml.set(p + ".y", r.getY());
            yaml.set(p + ".z", r.getZ());
            yaml.set(p + ".owner-uuid", r.getOwnerUuid().toString());
            yaml.set(p + ".owner-name", r.getOwnerName());
            yaml.set(p + ".enabled", r.isEnabled());
            yaml.set(p + ".option-flag", r.isOptionFlag());
            yaml.set(p + ".extra-flags", r.getExtraFlags());
            yaml.set(p + ".stored-exp", r.getStoredExp());
            yaml.set(p + ".tool", encodeItem(r.getTool()));
            yaml.set(p + ".inputs", encodeArray(r.getInputSlots()));
            yaml.set(p + ".outputs", encodeArray(r.getOutputSlots()));
        }
        try {
            yaml.save(fallbackFile);
        } catch (IOException ex) {
            plugin.getLogger().log(Level.WARNING, "儲存 agro-machines.yml 失敗", ex);
        }
    }

    private static String encodeItem(ItemStack stack) {
        if (stack == null || stack.getType().isAir() || stack.getAmount() <= 0) {
            return "";
        }
        return Base64.getEncoder().encodeToString(stack.serializeAsBytes());
    }

    private static ItemStack decodeItem(String b64) {
        if (b64 == null || b64.isBlank()) {
            return null;
        }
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
        if (raw == null || raw.isEmpty()) {
            return;
        }
        String[] parts = raw.split(";", -1);
        for (int i = 0; i < Math.min(parts.length, target.length); i++) {
            target[i] = decodeItem(parts[i]);
        }
    }
}
