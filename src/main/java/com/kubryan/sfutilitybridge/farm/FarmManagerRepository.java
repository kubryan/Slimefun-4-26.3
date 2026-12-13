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
 * 農場管理器持久化存取層（共用 SQLite/MySQL，停用時降級 farm-managers.yml），
 * 完整保存設定與武器槽／食物槽／戰利品槽物品（含所有附魔與 NBT）。
 */
public final class FarmManagerRepository extends AbstractRepository {

    private final SFUtilityBridge plugin;
    private final File fallbackFile;

    public FarmManagerRepository(SFUtilityBridge plugin, DatabaseManager db) {
        super(db, "farm_manager");
        this.plugin = plugin;
        this.fallbackFile = new File(plugin.getDataFolder(), "farm-managers.yml");
    }

    @Override
    protected List<DatabaseMigration> defineMigrations() {
        return List.of(
                new DatabaseMigration() {
                    @Override
                    public String moduleId() { return "farm_manager"; }

                    @Override
                    public int version() { return 1; }

                    @Override
                    public String description() { return "Create farm_managers table"; }

                    @Override
                    public void migrate(MigrationContext context) throws SQLException {
                        String tbl = context.table("farm_managers");
                        context.execute(
                                "CREATE TABLE IF NOT EXISTS " + tbl + " ("
                                        + "block_key VARCHAR(128) PRIMARY KEY, "
                                        + "world_name VARCHAR(64) NOT NULL, "
                                        + "x INT NOT NULL, y INT NOT NULL, z INT NOT NULL, "
                                        + "owner_uuid VARCHAR(36) NOT NULL, "
                                        + "owner_name VARCHAR(32) NOT NULL, "
                                        + "enabled INT NOT NULL, "
                                        + "auto_breed INT NOT NULL, "
                                        + "auto_cull INT NOT NULL, "
                                        + "max_adults INT NOT NULL, "
                                        + "weapon_b64 TEXT, "
                                        + "foods_b64 TEXT, "
                                        + "loots_b64 TEXT"
                                        + ")"
                        );
                    }
                },
                new DatabaseMigration() {
                    @Override
                    public String moduleId() { return "farm_manager"; }

                    @Override
                    public int version() { return 2; }

                    @Override
                    public String description() { return "Add stored_exp column to farm_managers"; }

                    @Override
                    public void migrate(MigrationContext context) throws SQLException {
                        String tbl = context.table("farm_managers");
                        try {
                            context.execute("ALTER TABLE " + tbl + " ADD COLUMN stored_exp INT NOT NULL DEFAULT 0");
                        } catch (SQLException ignored) {
                            // 欄位若已存在則略過
                        }
                    }
                }
        );
    }

    public List<FarmManagerRecord> loadAllSync() {
        if (isDatabaseAvailable()) {
            try {
                String sql = "SELECT block_key, world_name, x, y, z, owner_uuid, owner_name, "
                        + "enabled, auto_breed, auto_cull, max_adults, weapon_b64, foods_b64, loots_b64, stored_exp FROM "
                        + table("farm_managers");
                return db.withConnection(conn -> {
                    List<FarmManagerRecord> list = new ArrayList<>();
                    try (PreparedStatement ps = conn.prepareStatement(sql);
                         ResultSet rs = ps.executeQuery()) {
                        while (rs.next()) {
                            try {
                                UUID owner = UUID.fromString(rs.getString("owner_uuid"));
                                FarmManagerRecord rec = new FarmManagerRecord(
                                        rs.getString("block_key"),
                                        rs.getString("world_name"),
                                        rs.getInt("x"),
                                        rs.getInt("y"),
                                        rs.getInt("z"),
                                        owner,
                                        rs.getString("owner_name"),
                                        rs.getInt("enabled") != 0,
                                        rs.getInt("auto_breed") != 0,
                                        rs.getInt("auto_cull") != 0,
                                        rs.getInt("max_adults")
                                );
                                rec.setWeapon(decodeItem(rs.getString("weapon_b64")));
                                decodeArray(rs.getString("foods_b64"), rec.getFoodSlots());
                                decodeArray(rs.getString("loots_b64"), rec.getLootSlots());
                                rec.setStoredExp(rs.getInt("stored_exp"));
                                list.add(rec);
                            } catch (IllegalArgumentException ignored) {
                            }
                        }
                    }
                    return list;
                });
            } catch (Throwable ex) {
                plugin.getLogger().log(Level.WARNING, "自資料庫讀取農場管理器失敗，改嘗試 YAML。", ex);
            }
        }
        return loadFromYaml();
    }

    public void replaceAllAsync(Collection<FarmManagerRecord> records) {
        List<FarmManagerRecord> snapshot = new ArrayList<>(records.size());
        for (FarmManagerRecord r : records) {
            snapshot.add(r.deepCopy());
        }
        if (isDatabaseAvailable()) {
            db.serializedTransactionVoidAsync(moduleId(), conn -> writeAll(conn, snapshot))
                    .exceptionally(ex -> {
                        plugin.getLogger().log(Level.WARNING, "非同步儲存農場管理器失敗", ex);
                        return null;
                    });
            return;
        }
        saveToYaml(snapshot);
    }

    public void replaceAllSync(Collection<FarmManagerRecord> records) {
        List<FarmManagerRecord> snapshot = new ArrayList<>(records.size());
        for (FarmManagerRecord r : records) {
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
                plugin.getLogger().log(Level.WARNING, "同步儲存農場管理器至資料庫失敗，改存至 YAML。", ex);
            }
        }
        saveToYaml(snapshot);
    }

    private void writeAll(Connection conn, List<FarmManagerRecord> snapshot) throws SQLException {
        String tbl = table("farm_managers");
        try (PreparedStatement del = conn.prepareStatement("DELETE FROM " + tbl)) {
            del.executeUpdate();
        }
        if (snapshot.isEmpty()) {
            return;
        }
        String insert = "INSERT INTO " + tbl
                + " (block_key, world_name, x, y, z, owner_uuid, owner_name, enabled, auto_breed, auto_cull, max_adults, weapon_b64, foods_b64, loots_b64, stored_exp) "
                + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)";
        try (PreparedStatement ps = conn.prepareStatement(insert)) {
            for (FarmManagerRecord r : snapshot) {
                ps.setString(1, r.getBlockKey());
                ps.setString(2, r.getWorldName());
                ps.setInt(3, r.getX());
                ps.setInt(4, r.getY());
                ps.setInt(5, r.getZ());
                ps.setString(6, r.getOwnerUuid().toString());
                ps.setString(7, r.getOwnerName());
                ps.setInt(8, r.isEnabled() ? 1 : 0);
                ps.setInt(9, r.isAutoBreedEnabled() ? 1 : 0);
                ps.setInt(10, r.isAutoCullEnabled() ? 1 : 0);
                ps.setInt(11, r.getMaxAdultsPerType());
                ps.setString(12, encodeItem(r.getWeapon()));
                ps.setString(13, encodeArray(r.getFoodSlots()));
                ps.setString(14, encodeArray(r.getLootSlots()));
                ps.setInt(15, r.getStoredExp());
                ps.addBatch();
            }
            ps.executeBatch();
        }
    }

    private List<FarmManagerRecord> loadFromYaml() {
        List<FarmManagerRecord> list = new ArrayList<>();
        if (!fallbackFile.exists()) {
            return list;
        }
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(fallbackFile);
        ConfigurationSection root = yaml.getConfigurationSection("farms");
        if (root == null) {
            return list;
        }
        for (String key : root.getKeys(false)) {
            ConfigurationSection sec = root.getConfigurationSection(key);
            if (sec == null) continue;
            try {
                String world = sec.getString("world", "world");
                int x = sec.getInt("x");
                int y = sec.getInt("y");
                int z = sec.getInt("z");
                UUID owner = UUID.fromString(sec.getString("owner-uuid", ""));
                FarmManagerRecord rec = new FarmManagerRecord(
                        FarmManagerRecord.makeBlockKey(world, x, y, z),
                        world, x, y, z, owner,
                        sec.getString("owner-name", "Unknown"),
                        sec.getBoolean("enabled", true),
                        sec.getBoolean("auto-breed", true),
                        sec.getBoolean("auto-cull", true),
                        sec.getInt("max-adults", 8)
                );
                rec.setWeapon(decodeItem(sec.getString("weapon", "")));
                decodeArray(sec.getString("foods", ""), rec.getFoodSlots());
                decodeArray(sec.getString("loots", ""), rec.getLootSlots());
                rec.setStoredExp(sec.getInt("stored-exp", 0));
                list.add(rec);
            } catch (IllegalArgumentException ignored) {
            }
        }
        return list;
    }

    private void saveToYaml(List<FarmManagerRecord> snapshot) {
        YamlConfiguration yaml = new YamlConfiguration();
        int idx = 0;
        for (FarmManagerRecord r : snapshot) {
            String p = "farms.farm_" + (idx++);
            yaml.set(p + ".world", r.getWorldName());
            yaml.set(p + ".x", r.getX());
            yaml.set(p + ".y", r.getY());
            yaml.set(p + ".z", r.getZ());
            yaml.set(p + ".owner-uuid", r.getOwnerUuid().toString());
            yaml.set(p + ".owner-name", r.getOwnerName());
            yaml.set(p + ".enabled", r.isEnabled());
            yaml.set(p + ".auto-breed", r.isAutoBreedEnabled());
            yaml.set(p + ".auto-cull", r.isAutoCullEnabled());
            yaml.set(p + ".max-adults", r.getMaxAdultsPerType());
            yaml.set(p + ".weapon", encodeItem(r.getWeapon()));
            yaml.set(p + ".foods", encodeArray(r.getFoodSlots()));
            yaml.set(p + ".loots", encodeArray(r.getLootSlots()));
            yaml.set(p + ".stored-exp", r.getStoredExp());
        }
        try {
            yaml.save(fallbackFile);
        } catch (IOException ex) {
            plugin.getLogger().log(Level.WARNING, "儲存 farm-managers.yml 失敗", ex);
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
