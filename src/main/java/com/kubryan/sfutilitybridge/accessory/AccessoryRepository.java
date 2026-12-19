package com.kubryan.sfutilitybridge.accessory;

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
 * 飾品欄 DB 持久化層（採用 Paper 原生 {@link ItemStack#serializeAsBytes()} / {@link ItemStack#deserializeBytes(byte[])}，
 * 搭配玩家專屬順序寫入、離線同步 flush 與管理員快照備份／還原）。
 */
public final class AccessoryRepository {

    private static final String TABLE_SLOTS = "accessories";
    private static final String TABLE_BACKUPS = "accessories_backups";

    private final SFUtilityBridge plugin;
    private final Map<UUID, AccessoryProfile> cache = new ConcurrentHashMap<>();
    private volatile boolean dbReady = false;

    public AccessoryRepository(SFUtilityBridge plugin) {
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
                    return "accessories";
                }

                @Override
                public int version() {
                    return 1;
                }

                @Override
                public String description() {
                    return "Create accessories and accessories_backups tables";
                }

                @Override
                public void migrate(MigrationContext ctx) throws SQLException {
                    String t1 = ctx.table(TABLE_SLOTS);
                    String t2 = ctx.table(TABLE_BACKUPS);
                    String sql1 = "CREATE TABLE IF NOT EXISTS " + ctx.dialect().quote(t1) + " ("
                            + "`player_uuid` VARCHAR(36) NOT NULL, "
                            + "`page_id` VARCHAR(16) NOT NULL, "
                            + "`slot_index` INT NOT NULL, "
                            + "`enabled` TINYINT NOT NULL, "
                            + "`item_base64` TEXT, "
                            + "`updated_at` BIGINT NOT NULL, "
                            + "PRIMARY KEY (`player_uuid`, `page_id`, `slot_index`)"
                            + ")" + ctx.dialect().tableOptions();
                    String sql2 = "CREATE TABLE IF NOT EXISTS " + ctx.dialect().quote(t2) + " ("
                            + "`player_uuid` VARCHAR(36) NOT NULL, "
                            + "`page_id` VARCHAR(16) NOT NULL, "
                            + "`slot_index` INT NOT NULL, "
                            + "`enabled` TINYINT NOT NULL, "
                            + "`item_base64` TEXT, "
                            + "`backed_up_at` BIGINT NOT NULL, "
                            + "PRIMARY KEY (`player_uuid`, `page_id`, `slot_index`)"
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
            plugin.getLogger().log(Level.WARNING, "初始化飾品欄資料表失敗，將使用記憶體快取", ex);
        }
    }

    public AccessoryProfile getOrLoad(UUID playerId) {
        return cache.computeIfAbsent(playerId, this::loadFromDbSync);
    }

    private AccessoryProfile loadFromDbSync(UUID playerId) {
        AccessoryProfile profile = new AccessoryProfile(playerId);
        if (!dbReady) {
            return profile;
        }
        DatabaseManager db = plugin.getDatabaseManager();
        if (db == null || !db.isAvailable()) {
            return profile;
        }
        String table = db.table(TABLE_SLOTS);
        String sql = "SELECT `page_id`, `slot_index`, `enabled`, `item_base64` FROM "
                + db.getDialect().quote(table) + " WHERE `player_uuid` = ?";
        try {
            db.withConnection(conn -> {
                try (PreparedStatement ps = conn.prepareStatement(sql)) {
                    ps.setString(1, playerId.toString());
                    try (ResultSet rs = ps.executeQuery()) {
                        while (rs.next()) {
                            AccessoryPage page = AccessoryPage.fromId(rs.getString(1));
                            int slot = rs.getInt(2);
                            boolean enabled = rs.getInt(3) != 0;
                            String b64 = rs.getString(4);
                            if (page != null && slot >= 0 && slot < page.slotCount()) {
                                profile.setSlotEnabled(page, slot, enabled);
                                if (b64 != null && !b64.isBlank()) {
                                    profile.setItem(page, slot, deserializeItem(b64));
                                }
                            }
                        }
                    }
                }
                return null;
            });
        } catch (Exception ex) {
            plugin.getLogger().log(Level.WARNING, "載入玩家飾品資料失敗: " + playerId, ex);
        }
        return profile;
    }

    public void saveProfileAsync(AccessoryProfile profile) {
        if (profile == null) {
            return;
        }
        AccessoryProfile snapshot = profile.deepCopy();
        if (!dbReady) {
            return;
        }
        DatabaseManager db = plugin.getDatabaseManager();
        if (db == null || !db.isAvailable()) {
            return;
        }
        db.runAsync(conn -> writeProfile(conn, db, TABLE_SLOTS, snapshot));
    }

    public void saveProfileSync(AccessoryProfile profile) {
        if (profile == null || !dbReady) {
            return;
        }
        DatabaseManager db = plugin.getDatabaseManager();
        if (db == null || !db.isAvailable()) {
            return;
        }
        AccessoryProfile snapshot = profile.deepCopy();
        try {
            db.withConnection(conn -> {
                writeProfile(conn, db, TABLE_SLOTS, snapshot);
                return null;
            });
        } catch (Exception ex) {
            plugin.getLogger().log(Level.WARNING, "同步寫入玩家飾品失敗: " + profile.getPlayerId(), ex);
        }
    }

    public boolean createBackupSync(UUID playerId) {
        AccessoryProfile profile = getOrLoad(playerId);
        if (!dbReady) {
            return false;
        }
        DatabaseManager db = plugin.getDatabaseManager();
        if (db == null || !db.isAvailable()) {
            return false;
        }
        try {
            db.withConnection(conn -> {
                writeProfile(conn, db, TABLE_BACKUPS, profile.deepCopy());
                return null;
            });
            return true;
        } catch (Exception ex) {
            plugin.getLogger().log(Level.WARNING, "備份玩家飾品失敗: " + playerId, ex);
            return false;
        }
    }

    public boolean restoreBackupSync(UUID playerId) {
        if (!dbReady) {
            return false;
        }
        DatabaseManager db = plugin.getDatabaseManager();
        if (db == null || !db.isAvailable()) {
            return false;
        }
        String table = db.table(TABLE_BACKUPS);
        String sql = "SELECT `page_id`, `slot_index`, `enabled`, `item_base64` FROM "
                + db.getDialect().quote(table) + " WHERE `player_uuid` = ?";
        try {
            AccessoryProfile restored = new AccessoryProfile(playerId);
            boolean[] found = {false};
            db.withConnection(conn -> {
                try (PreparedStatement ps = conn.prepareStatement(sql)) {
                    ps.setString(1, playerId.toString());
                    try (ResultSet rs = ps.executeQuery()) {
                        while (rs.next()) {
                            found[0] = true;
                            AccessoryPage page = AccessoryPage.fromId(rs.getString(1));
                            int slot = rs.getInt(2);
                            boolean enabled = rs.getInt(3) != 0;
                            String b64 = rs.getString(4);
                            if (page != null && slot >= 0 && slot < page.slotCount()) {
                                restored.setSlotEnabled(page, slot, enabled);
                                if (b64 != null && !b64.isBlank()) {
                                    restored.setItem(page, slot, deserializeItem(b64));
                                }
                            }
                        }
                    }
                }
                return null;
            });
            if (!found[0]) {
                return false;
            }
            cache.put(playerId, restored);
            saveProfileSync(restored);
            return true;
        } catch (Exception ex) {
            plugin.getLogger().log(Level.WARNING, "還原玩家飾品備份失敗: " + playerId, ex);
            return false;
        }
    }

    public void evictAndFlush(UUID playerId) {
        AccessoryProfile p = cache.remove(playerId);
        if (p != null) {
            saveProfileSync(p);
        }
    }

    public void shutdown() {
        for (AccessoryProfile p : cache.values()) {
            saveProfileSync(p);
        }
        cache.clear();
        dbReady = false;
    }

    private void writeProfile(java.sql.Connection conn, DatabaseManager db, String baseTable, AccessoryProfile profile) throws SQLException {
        String table = db.table(baseTable);
        String timeCol = TABLE_BACKUPS.equals(baseTable) ? "backed_up_at" : "updated_at";
        long now = System.currentTimeMillis();
        String sql = (db.getDatabaseType() == DatabaseType.SQLITE)
                ? "INSERT INTO " + db.getDialect().quote(table)
                + " (`player_uuid`, `page_id`, `slot_index`, `enabled`, `item_base64`, `" + timeCol + "`) VALUES (?, ?, ?, ?, ?, ?) "
                + "ON CONFLICT(`player_uuid`, `page_id`, `slot_index`) DO UPDATE SET `enabled`=excluded.`enabled`, `item_base64`=excluded.`item_base64`, `" + timeCol + "`=excluded.`" + timeCol + "`"
                : "INSERT INTO " + db.getDialect().quote(table)
                + " (`player_uuid`, `page_id`, `slot_index`, `enabled`, `item_base64`, `" + timeCol + "`) VALUES (?, ?, ?, ?, ?, ?) "
                + "ON DUPLICATE KEY UPDATE `enabled`=VALUES(`enabled`), `item_base64`=VALUES(`item_base64`), `" + timeCol + "`=VALUES(`" + timeCol + "`)";

        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            for (AccessoryPage page : AccessoryPage.values()) {
                for (int i = 0; i < page.slotCount(); i++) {
                    ps.setString(1, profile.getPlayerId().toString());
                    ps.setString(2, page.getId());
                    ps.setInt(3, i);
                    ps.setInt(4, profile.isSlotEnabled(page, i) ? 1 : 0);
                    ItemStack item = profile.getItem(page, i);
                    ps.setString(5, item != null ? serializeItem(item) : null);
                    ps.setLong(6, now);
                    ps.addBatch();
                }
            }
            ps.executeBatch();
        }
    }

    private static String serializeItem(ItemStack item) {
        return Base64.getEncoder().encodeToString(item.serializeAsBytes());
    }

    private static ItemStack deserializeItem(String base64) {
        try {
            return ItemStack.deserializeBytes(Base64.getDecoder().decode(base64));
        } catch (Throwable ignored) {
            return null;
        }
    }
}
