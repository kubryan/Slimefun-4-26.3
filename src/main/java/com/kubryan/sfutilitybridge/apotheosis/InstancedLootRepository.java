package com.kubryan.sfutilitybridge.apotheosis;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.database.DatabaseManager;
import com.kubryan.sfutilitybridge.database.DatabaseMigration;
import com.kubryan.sfutilitybridge.database.DatabaseType;
import org.bukkit.inventory.ItemStack;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;

/**
 * 個人化戰利品箱資料庫儲存層（SQLite / MySQL 雙支援，資料庫停用時自動降級為記憶體快取）。
 */
public final class InstancedLootRepository {

    public record ContainerMeta(String containerKey, String lootTableKey, long baseSeed) {
    }

    private static final String CONTAINERS_TABLE = "instanced_containers";
    private static final String PLAYER_LOOT_TABLE = "instanced_player_loot";

    private final SFUtilityBridge plugin;
    private final Map<String, ContainerMeta> containerCache = new ConcurrentHashMap<>();
    private final Map<String, String> playerLootCache = new ConcurrentHashMap<>();
    private volatile boolean dbReady = false;

    public InstancedLootRepository(SFUtilityBridge plugin) {
        this.plugin = plugin;
    }

    public void initialize() {
        DatabaseManager db = plugin.getDatabaseManager();
        if (db == null || !db.isAvailable()) {
            dbReady = false;
            return;
        }
        try {
            db.registerMigrations(List.of(new DatabaseMigration() {
                @Override
                public String moduleId() {
                    return "apotheosis_instanced_loot";
                }

                @Override
                public int version() {
                    return 1;
                }

                @Override
                public String description() {
                    return "Create instanced loot container and player inventory tables";
                }

                @Override
                public void migrate(MigrationContext ctx) throws SQLException {
                    String cTable = ctx.table(CONTAINERS_TABLE);
                    String pTable = ctx.table(PLAYER_LOOT_TABLE);
                    String sql1 = "CREATE TABLE IF NOT EXISTS " + ctx.dialect().quote(cTable) + " ("
                            + "`container_key` VARCHAR(128) NOT NULL PRIMARY KEY, "
                            + "`loot_table_key` VARCHAR(128) NOT NULL, "
                            + "`base_seed` BIGINT NOT NULL, "
                            + "`created_at` BIGINT NOT NULL"
                            + ")" + ctx.dialect().tableOptions();
                    String sql2 = "CREATE TABLE IF NOT EXISTS " + ctx.dialect().quote(pTable) + " ("
                            + "`container_key` VARCHAR(128) NOT NULL, "
                            + "`player_uuid` VARCHAR(36) NOT NULL, "
                            + "`items_base64` TEXT NOT NULL, "
                            + "`updated_at` BIGINT NOT NULL, "
                            + "PRIMARY KEY (`container_key`, `player_uuid`)"
                            + ")" + ctx.dialect().tableOptions();
                    try (Statement st = ctx.connection().createStatement()) {
                        st.execute(sql1);
                        st.execute(sql2);
                    }
                }
            }));
            dbReady = true;
        } catch (Exception ex) {
            dbReady = false;
            plugin.getLogger().log(Level.WARNING, "初始化個人化戰利品箱資料表失敗，將使用記憶體快取", ex);
        }
    }

    public ContainerMeta getContainer(String containerKey) {
        if (containerKey == null) {
            return null;
        }
        ContainerMeta cached = containerCache.get(containerKey);
        if (cached != null || !dbReady) {
            return cached;
        }
        DatabaseManager db = plugin.getDatabaseManager();
        if (db == null || !db.isAvailable()) {
            return null;
        }
        String table = db.table(CONTAINERS_TABLE);
        String sql = "SELECT `loot_table_key`, `base_seed` FROM " + db.getDialect().quote(table)
                + " WHERE `container_key` = ?";
        try {
            ContainerMeta loaded = db.withConnection(conn -> {
                try (PreparedStatement ps = conn.prepareStatement(sql)) {
                    ps.setString(1, containerKey);
                    try (ResultSet rs = ps.executeQuery()) {
                        if (rs.next()) {
                            return new ContainerMeta(containerKey, rs.getString(1), rs.getLong(2));
                        }
                    }
                }
                return null;
            });
            if (loaded != null) {
                containerCache.put(containerKey, loaded);
            }
            return loaded;
        } catch (Exception ex) {
            plugin.getLogger().log(Level.WARNING, "讀取個人化容器 metadata 失敗: " + containerKey, ex);
            return null;
        }
    }

    public void saveContainer(ContainerMeta meta) {
        if (meta == null) {
            return;
        }
        containerCache.put(meta.containerKey(), meta);
        if (!dbReady) {
            return;
        }
        DatabaseManager db = plugin.getDatabaseManager();
        if (db == null || !db.isAvailable()) {
            return;
        }
        String table = db.table(CONTAINERS_TABLE);
        long now = System.currentTimeMillis();
        String sql = (db.getDatabaseType() == DatabaseType.SQLITE)
                ? "INSERT INTO " + db.getDialect().quote(table)
                + " (`container_key`, `loot_table_key`, `base_seed`, `created_at`) VALUES (?, ?, ?, ?) "
                + "ON CONFLICT(`container_key`) DO NOTHING"
                : "INSERT IGNORE INTO " + db.getDialect().quote(table)
                + " (`container_key`, `loot_table_key`, `base_seed`, `created_at`) VALUES (?, ?, ?, ?)";
        db.runAsync(conn -> {
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, meta.containerKey());
                ps.setString(2, meta.lootTableKey());
                ps.setLong(3, meta.baseSeed());
                ps.setLong(4, now);
                ps.executeUpdate();
            }
        });
    }

    public boolean hasPlayerOpened(String containerKey, UUID playerId) {
        return loadPlayerLootRaw(containerKey, playerId) != null;
    }

    public ItemStack[] loadPlayerLoot(String containerKey, UUID playerId) {
        String raw = loadPlayerLootRaw(containerKey, playerId);
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            byte[] bytes = Base64.getDecoder().decode(raw);
            return ItemStack.deserializeItemsFromBytes(bytes);
        } catch (Exception ex) {
            plugin.getLogger().log(Level.WARNING, "反序列化個人戰利品失敗: " + containerKey, ex);
            return null;
        }
    }

    private String loadPlayerLootRaw(String containerKey, UUID playerId) {
        String cacheKey = containerKey + "|" + playerId;
        String cached = playerLootCache.get(cacheKey);
        if (cached != null || !dbReady) {
            return cached;
        }
        DatabaseManager db = plugin.getDatabaseManager();
        if (db == null || !db.isAvailable()) {
            return null;
        }
        String table = db.table(PLAYER_LOOT_TABLE);
        String sql = "SELECT `items_base64` FROM " + db.getDialect().quote(table)
                + " WHERE `container_key` = ? AND `player_uuid` = ?";
        try {
            String loaded = db.withConnection(conn -> {
                try (PreparedStatement ps = conn.prepareStatement(sql)) {
                    ps.setString(1, containerKey);
                    ps.setString(2, playerId.toString());
                    try (ResultSet rs = ps.executeQuery()) {
                        if (rs.next()) {
                            return rs.getString(1);
                        }
                    }
                }
                return null;
            });
            if (loaded != null) {
                playerLootCache.put(cacheKey, loaded);
            }
            return loaded;
        } catch (Exception ex) {
            plugin.getLogger().log(Level.WARNING, "讀取個人戰利品失敗: " + containerKey, ex);
            return null;
        }
    }

    public void savePlayerLoot(String containerKey, UUID playerId, ItemStack[] contents) {
        if (containerKey == null || playerId == null || contents == null) {
            return;
        }
        String encoded = Base64.getEncoder().encodeToString(ItemStack.serializeItemsAsBytes(contents));
        playerLootCache.put(containerKey + "|" + playerId, encoded);

        if (!dbReady) {
            return;
        }
        DatabaseManager db = plugin.getDatabaseManager();
        if (db == null || !db.isAvailable()) {
            return;
        }
        String table = db.table(PLAYER_LOOT_TABLE);
        long now = System.currentTimeMillis();
        String sql = (db.getDatabaseType() == DatabaseType.SQLITE)
                ? "INSERT INTO " + db.getDialect().quote(table)
                + " (`container_key`, `player_uuid`, `items_base64`, `updated_at`) VALUES (?, ?, ?, ?) "
                + "ON CONFLICT(`container_key`, `player_uuid`) DO UPDATE SET `items_base64`=excluded.`items_base64`, `updated_at`=excluded.`updated_at`"
                : "INSERT INTO " + db.getDialect().quote(table)
                + " (`container_key`, `player_uuid`, `items_base64`, `updated_at`) VALUES (?, ?, ?, ?) "
                + "ON DUPLICATE KEY UPDATE `items_base64`=VALUES(`items_base64`), `updated_at`=VALUES(`updated_at`)";
        db.runAsync(conn -> {
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, containerKey);
                ps.setString(2, playerId.toString());
                ps.setString(3, encoded);
                ps.setLong(4, now);
                ps.executeUpdate();
            }
        });
    }

    public void shutdown() {
        containerCache.clear();
        playerLootCache.clear();
        dbReady = false;
    }
}
