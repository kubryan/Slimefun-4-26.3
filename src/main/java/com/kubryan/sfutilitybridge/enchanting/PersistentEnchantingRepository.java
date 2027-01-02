package com.kubryan.sfutilitybridge.enchanting;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.database.AbstractRepository;
import com.kubryan.sfutilitybridge.database.DatabaseManager;
import com.kubryan.sfutilitybridge.database.DatabaseMigration;
import com.kubryan.sfutilitybridge.database.SqlDialect;
import com.kubryan.sfutilitybridge.enchanting.PersistentEnchantingLogic.BlockKey;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.logging.Level;

/**
 * 附魔台青金石留存持久化層（對齊 {@code PersistentWorkbenchRepository}）：
 * <ul>
 *     <li>共用 SQLite / MySQL {@code <prefix>persistent_enchanting_tables} 資料表（主鍵 {@code (world, x, y, z)}）。</li>
 *     <li>資料庫停用或異常時自動降級原子寫入 {@code persistent-enchanting-data.yml}。</li>
 * </ul>
 */
public final class PersistentEnchantingRepository extends AbstractRepository {

    public static final String MODULE_ID = "persistent_enchanting";
    public static final String TABLE_NAME = "persistent_enchanting_tables";

    private static final List<String> KEY_COLUMNS = List.of("world", "x", "y", "z");
    private static final List<String> VALUE_COLUMNS = List.of("lapis_amount", "updated_at");

    private final SFUtilityBridge plugin;
    private final File fallbackFile;

    public PersistentEnchantingRepository(SFUtilityBridge plugin, DatabaseManager db) {
        super(db, MODULE_ID);
        this.plugin = plugin;
        this.fallbackFile = new File(plugin.getDataFolder(), "persistent-enchanting-data.yml");
    }

    /**
     * 獨立暴露 v1 資料庫遷移定義，供執行期與離線記憶體 SQLite 測試共用同一套 DDL。
     */
    public static DatabaseMigration migrationV1() {
        return new DatabaseMigration() {
            @Override
            public String moduleId() {
                return MODULE_ID;
            }

            @Override
            public int version() {
                return 1;
            }

            @Override
            public String description() {
                return "Create persistent enchanting tables lapis storage";
            }

            @Override
            public void migrate(MigrationContext context) throws SQLException {
                context.execute(
                        "CREATE TABLE IF NOT EXISTS " + context.table(TABLE_NAME) + " ("
                                + "world VARCHAR(64) NOT NULL, "
                                + "x INT NOT NULL, "
                                + "y INT NOT NULL, "
                                + "z INT NOT NULL, "
                                + "lapis_amount INT NOT NULL, "
                                + "updated_at BIGINT NOT NULL, "
                                + "PRIMARY KEY (world, x, y, z)"
                                + ")"
                );
            }
        };
    }

    @Override
    protected List<DatabaseMigration> defineMigrations() {
        return List.of(migrationV1());
    }

    // ==================== 可離線測試之靜態 SQL 操作 ====================

    public static void upsertRow(
            Connection conn,
            SqlDialect dialect,
            String fullTableName,
            BlockKey key,
            int lapisAmount,
            long updatedAt
    ) throws SQLException {
        String sql = dialect.upsertSql(fullTableName, KEY_COLUMNS, VALUE_COLUMNS);
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, key.world());
            ps.setInt(2, key.x());
            ps.setInt(3, key.y());
            ps.setInt(4, key.z());
            ps.setInt(5, lapisAmount);
            ps.setLong(6, updatedAt);
            ps.executeUpdate();
        }
    }

    public static int deleteRow(Connection conn, String fullTableName, BlockKey key) throws SQLException {
        String sql = "DELETE FROM " + fullTableName + " WHERE world = ? AND x = ? AND y = ? AND z = ?";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, key.world());
            ps.setInt(2, key.x());
            ps.setInt(3, key.y());
            ps.setInt(4, key.z());
            return ps.executeUpdate();
        }
    }

    public static Map<BlockKey, Integer> loadAllRows(Connection conn, String fullTableName) throws SQLException {
        Map<BlockKey, Integer> rows = new LinkedHashMap<>();
        String sql = "SELECT world, x, y, z, lapis_amount FROM " + fullTableName;
        try (PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                String world = rs.getString("world");
                int amount = rs.getInt("lapis_amount");
                if (world == null || world.isBlank() || amount <= 0) {
                    continue;
                }
                BlockKey key = new BlockKey(world, rs.getInt("x"), rs.getInt("y"), rs.getInt("z"));
                rows.put(key, Math.min(amount, 64));
            }
        }
        return rows;
    }

    // ==================== 執行期存取 API ====================

    public Map<BlockKey, Integer> loadAllSync() {
        Map<BlockKey, Integer> result = new LinkedHashMap<>();
        if (isDatabaseAvailable()) {
            String fullTable = table(TABLE_NAME);
            try {
                return db.withConnection(conn -> loadAllRows(conn, fullTable));
            } catch (Throwable ex) {
                plugin.getLogger().log(Level.WARNING, "[附魔台青金石] 從資料庫載入資料失敗，改讀 YAML 備援。", ex);
            }
        }
        if (!fallbackFile.exists()) {
            return result;
        }
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(fallbackFile);
        ConfigurationSection sec = yaml.getConfigurationSection("tables");
        if (sec == null) {
            return result;
        }
        for (String rawKey : sec.getKeys(false)) {
            BlockKey key = BlockKey.decode(rawKey);
            int amount = sec.getInt(rawKey, 0);
            if (key != null && amount > 0) {
                result.put(key, Math.min(amount, 64));
            }
        }
        return result;
    }

    public void upsertAsync(BlockKey key, int lapisAmount) {
        if (key == null || lapisAmount <= 0) {
            return;
        }
        long now = System.currentTimeMillis();
        if (isDatabaseAvailable()) {
            upsertAsync(
                    TABLE_NAME,
                    KEY_COLUMNS,
                    VALUE_COLUMNS,
                    ps -> {
                        ps.setString(1, key.world());
                        ps.setInt(2, key.x());
                        ps.setInt(3, key.y());
                        ps.setInt(4, key.z());
                        ps.setInt(5, lapisAmount);
                        ps.setLong(6, now);
                    }
            ).exceptionally(ex -> {
                plugin.getLogger().log(Level.WARNING, "[附魔台青金石] 非同步寫入資料庫失敗: " + key.encode(), ex);
                return 0;
            });
        }
    }

    public void deleteAsync(BlockKey key) {
        if (key == null) {
            return;
        }
        if (isDatabaseAvailable()) {
            String sql = "DELETE FROM " + table(TABLE_NAME) + " WHERE world = ? AND x = ? AND y = ? AND z = ?";
            updateAsync(sql, ps -> {
                ps.setString(1, key.world());
                ps.setInt(2, key.x());
                ps.setInt(3, key.y());
                ps.setInt(4, key.z());
            }).exceptionally(ex -> {
                plugin.getLogger().log(Level.WARNING, "[附魔台青金石] 非同步刪除資料庫紀錄失敗: " + key.encode(), ex);
                return 0;
            });
        }
    }

    public void saveAllSync(Map<BlockKey, Integer> snapshot) {
        if (isDatabaseAvailable()) {
            String fullTable = table(TABLE_NAME);
            String upsertSql = dialect().upsertSql(fullTable, KEY_COLUMNS, VALUE_COLUMNS);
            String deleteAllSql = "DELETE FROM " + fullTable;
            long now = System.currentTimeMillis();
            try {
                db.inTransaction(conn -> {
                    try (PreparedStatement del = conn.prepareStatement(deleteAllSql)) {
                        del.executeUpdate();
                    }
                    try (PreparedStatement ps = conn.prepareStatement(upsertSql)) {
                        for (Map.Entry<BlockKey, Integer> entry : snapshot.entrySet()) {
                            BlockKey key = entry.getKey();
                            Integer amount = entry.getValue();
                            if (key == null || amount == null || amount <= 0) {
                                continue;
                            }
                            ps.setString(1, key.world());
                            ps.setInt(2, key.x());
                            ps.setInt(3, key.y());
                            ps.setInt(4, key.z());
                            ps.setInt(5, Math.min(amount, 64));
                            ps.setLong(6, now);
                            ps.addBatch();
                        }
                        ps.executeBatch();
                    }
                    return null;
                });
                return;
            } catch (Throwable ex) {
                plugin.getLogger().log(Level.WARNING, "[附魔台青金石] 同步寫入資料庫失敗，改寫 YAML 備援。", ex);
            }
        }

        YamlConfiguration yaml = new YamlConfiguration();
        for (Map.Entry<BlockKey, Integer> entry : snapshot.entrySet()) {
            BlockKey key = entry.getKey();
            Integer amount = entry.getValue();
            if (key == null || amount == null || amount <= 0) {
                continue;
            }
            yaml.set("tables." + key.encode(), Math.min(amount, 64));
        }
        try {
            File parent = fallbackFile.getParentFile();
            if (parent != null && !parent.exists()) {
                parent.mkdirs();
            }
            File tmp = new File(fallbackFile.getParentFile(), fallbackFile.getName() + ".tmp");
            yaml.save(tmp);
            Files.move(tmp.toPath(), fallbackFile.toPath(),
                    StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException ex) {
            try {
                yaml.save(fallbackFile);
            } catch (IOException fallbackEx) {
                plugin.getLogger().log(Level.WARNING, "[附魔台青金石] 寫入降級 YAML 失敗", fallbackEx);
            }
        }
    }
}
