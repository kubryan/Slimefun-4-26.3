package com.kubryan.sfutilitybridge.workbench;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.database.AbstractRepository;
import com.kubryan.sfutilitybridge.database.DatabaseManager;
import com.kubryan.sfutilitybridge.database.DatabaseMigration;
import com.kubryan.sfutilitybridge.workbench.PersistentWorkbenchManager.BlockKey;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.inventory.ItemStack;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.logging.Level;

/**
 * 原版工作檯物品留存系統持久化層：
 * <ul>
 *     <li>共用 SQLite / MySQL {@code sfub_persistent_workbenches} 資料表（每張非空工作檯 1 筆紀錄，Base64 完整保留 NBT／附魔／黏液科技物品資料）。</li>
 *     <li>若資料庫停用則自動降級原子寫入 {@code persistent-workbenches-data.yml}。</li>
 * </ul>
 */
public final class PersistentWorkbenchRepository extends AbstractRepository {

    public static final String MODULE_ID = "persistent_workbench";
    private static final String TABLE_NAME = "persistent_workbenches";

    private final SFUtilityBridge plugin;
    private final File fallbackFile;

    public PersistentWorkbenchRepository(SFUtilityBridge plugin, DatabaseManager db) {
        super(db, MODULE_ID);
        this.plugin = plugin;
        this.fallbackFile = new File(plugin.getDataFolder(), "persistent-workbenches-data.yml");
    }

    @Override
    protected List<DatabaseMigration> defineMigrations() {
        return List.of(new DatabaseMigration() {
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
                return "Create persistent workbenches table";
            }

            @Override
            public void migrate(MigrationContext context) throws SQLException {
                context.execute(
                        "CREATE TABLE IF NOT EXISTS " + context.table(TABLE_NAME) + " ("
                                + "block_key VARCHAR(128) PRIMARY KEY, "
                                + "world_name VARCHAR(64) NOT NULL, "
                                + "x INT NOT NULL, "
                                + "y INT NOT NULL, "
                                + "z INT NOT NULL, "
                                + "items_b64 TEXT NOT NULL, "
                                + "updated_at BIGINT NOT NULL"
                                + ")"
                );
            }
        });
    }

    public Map<BlockKey, ItemStack[]> loadAllSync() {
        Map<BlockKey, ItemStack[]> result = new LinkedHashMap<>();
        if (isDatabaseAvailable()) {
            String sql = "SELECT block_key, items_b64 FROM " + table(TABLE_NAME);
            try {
                return db.withConnection(conn -> {
                    Map<BlockKey, ItemStack[]> rows = new LinkedHashMap<>();
                    try (PreparedStatement ps = conn.prepareStatement(sql);
                         ResultSet rs = ps.executeQuery()) {
                        while (rs.next()) {
                            BlockKey key = BlockKey.decode(rs.getString("block_key"));
                            if (key == null) continue;
                            ItemStack[] matrix = decodeMatrix(rs.getString("items_b64"));
                            if (PersistentWorkbenchManager.hasAnyItem(matrix)) {
                                rows.put(key, matrix);
                            }
                        }
                    }
                    return rows;
                });
            } catch (Throwable ex) {
                plugin.getLogger().log(Level.WARNING, "[留存工作檯] 從資料庫載入資料失敗", ex);
            }
            return result;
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
            if (key == null) continue;
            ItemStack[] matrix = decodeMatrix(sec.getString(rawKey, ""));
            if (PersistentWorkbenchManager.hasAnyItem(matrix)) {
                result.put(key, matrix);
            }
        }
        return result;
    }

    public void upsertAsync(BlockKey key, ItemStack[] matrix) {
        if (key == null) return;
        String encoded = encodeMatrix(matrix);
        long now = System.currentTimeMillis();
        if (isDatabaseAvailable()) {
            upsertAsync(
                    TABLE_NAME,
                    List.of("block_key"),
                    List.of("world_name", "x", "y", "z", "items_b64", "updated_at"),
                    ps -> {
                        ps.setString(1, key.encode());
                        ps.setString(2, key.world());
                        ps.setInt(3, key.x());
                        ps.setInt(4, key.y());
                        ps.setInt(5, key.z());
                        ps.setString(6, encoded);
                        ps.setLong(7, now);
                    }
            ).exceptionally(ex -> {
                plugin.getLogger().log(Level.WARNING, "[留存工作檯] 非同步寫入資料庫失敗: " + key.encode(), ex);
                return 0;
            });
        }
    }

    public void deleteAsync(BlockKey key) {
        if (key == null) return;
        if (isDatabaseAvailable()) {
            String sql = "DELETE FROM " + table(TABLE_NAME) + " WHERE block_key = ?";
            updateAsync(sql, ps -> ps.setString(1, key.encode())).exceptionally(ex -> {
                plugin.getLogger().log(Level.WARNING, "[留存工作檯] 非同步刪除資料庫紀錄失敗: " + key.encode(), ex);
                return 0;
            });
        }
    }

    public void saveAllSync(Map<BlockKey, ItemStack[]> snapshot) {
        if (isDatabaseAvailable()) {
            String upsertSql = dialect().upsertSql(
                    table(TABLE_NAME),
                    List.of("block_key"),
                    List.of("world_name", "x", "y", "z", "items_b64", "updated_at")
            );
            String deleteAllSql = "DELETE FROM " + table(TABLE_NAME);
            long now = System.currentTimeMillis();
            try {
                db.inTransaction(conn -> {
                    try (PreparedStatement del = conn.prepareStatement(deleteAllSql)) {
                        del.executeUpdate();
                    }
                    try (PreparedStatement ps = conn.prepareStatement(upsertSql)) {
                        for (Map.Entry<BlockKey, ItemStack[]> entry : snapshot.entrySet()) {
                            BlockKey key = entry.getKey();
                            ItemStack[] matrix = entry.getValue();
                            if (key == null || !PersistentWorkbenchManager.hasAnyItem(matrix)) {
                                continue;
                            }
                            ps.setString(1, key.encode());
                            ps.setString(2, key.world());
                            ps.setInt(3, key.x());
                            ps.setInt(4, key.y());
                            ps.setInt(5, key.z());
                            ps.setString(6, encodeMatrix(matrix));
                            ps.setLong(7, now);
                            ps.addBatch();
                        }
                        ps.executeBatch();
                    }
                    return null;
                });
            } catch (Throwable ex) {
                plugin.getLogger().log(Level.WARNING, "[留存工作檯] 同步寫入資料庫失敗", ex);
            }
            return;
        }

        YamlConfiguration yaml = new YamlConfiguration();
        for (Map.Entry<BlockKey, ItemStack[]> entry : snapshot.entrySet()) {
            BlockKey key = entry.getKey();
            ItemStack[] matrix = entry.getValue();
            if (key == null || !PersistentWorkbenchManager.hasAnyItem(matrix)) {
                continue;
            }
            yaml.set("tables." + key.encode(), encodeMatrix(matrix));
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
                plugin.getLogger().log(Level.WARNING, "[留存工作檯] 寫入降級 YAML 失敗", fallbackEx);
            }
        }
    }

    static String encodeMatrix(ItemStack[] matrix) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < PersistentWorkbenchManager.MATRIX_SIZE; i++) {
            if (i > 0) sb.append(';');
            ItemStack item = (matrix != null && i < matrix.length) ? matrix[i] : null;
            if (!PersistentWorkbenchManager.isEmptyStack(item)) {
                sb.append(Base64.getEncoder().encodeToString(item.serializeAsBytes()));
            }
        }
        return sb.toString();
    }

    static ItemStack[] decodeMatrix(String raw) {
        ItemStack[] matrix = new ItemStack[PersistentWorkbenchManager.MATRIX_SIZE];
        if (raw == null || raw.isEmpty()) {
            return matrix;
        }
        String[] parts = raw.split(";", -1);
        for (int i = 0; i < Math.min(parts.length, matrix.length); i++) {
            String part = parts[i].trim();
            if (part.isEmpty()) continue;
            try {
                ItemStack decoded = ItemStack.deserializeBytes(Base64.getDecoder().decode(part));
                if (!PersistentWorkbenchManager.isEmptyStack(decoded)) {
                    matrix[i] = decoded;
                }
            } catch (Throwable ignored) {
                matrix[i] = null;
            }
        }
        return matrix;
    }
}
