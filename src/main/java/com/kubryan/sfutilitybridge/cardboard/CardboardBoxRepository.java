package com.kubryan.sfutilitybridge.cardboard;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.database.DatabaseManager;
import com.kubryan.sfutilitybridge.database.DatabaseMigration;
import com.kubryan.sfutilitybridge.database.DatabaseType;
import org.jetbrains.annotations.Nullable;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Types;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;

/**
 * 方塊打包箱資料庫 UUID 索引與三態原子交易儲存層（SQLite / MySQL / MariaDB）。
 * <p>
 * 記憶體僅索引 {@code WRAPPED} 地上紙箱座標（O(1) 防護攔截）；
 * 所有狀態轉換（{@code WRAPPED → PACKED → UNPACKED}）皆為同步 SQL 條件更新，
 * 僅於影響列數 {@code == 1} 時才回傳 {@code true}，徹底杜絕複製物品。
 */
public final class CardboardBoxRepository {

    public record BoxRecord(
            UUID boxId,
            UUID ownerUuid,
            String sourceWorld,
            int sourceX,
            int sourceY,
            int sourceZ,
            String blockType,
            String blockData,
            String containerMeta,
            String itemsB64,
            int itemCount,
            CardboardBoxPolicy.Status status,
            @Nullable String wrappedWorld,
            @Nullable Integer wrappedX,
            @Nullable Integer wrappedY,
            @Nullable Integer wrappedZ,
            long packedAt,
            @Nullable Long unpackedAt,
            @Nullable String unpackedWorld,
            @Nullable Integer unpackedX,
            @Nullable Integer unpackedY,
            @Nullable Integer unpackedZ
    ) {
    }

    public record WrappedSummary(UUID boxId, String blockType, int itemCount) {
    }

    private static final String TABLE = "cardboard_boxes";

    private final SFUtilityBridge plugin;
    /** 地上紙箱方塊座標 -> WrappedSummary（供 O(1) 防爆／防活塞／防燃燒／防誤開與破壞查詢） */
    private final Map<CardboardBoxPolicy.BlockKey, WrappedSummary> wrappedIndex = new ConcurrentHashMap<>();
    private volatile boolean dbReady = false;

    public CardboardBoxRepository(SFUtilityBridge plugin) {
        this.plugin = plugin;
    }

    public boolean isReady() {
        return dbReady;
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
                    return "cardboard_boxes";
                }

                @Override
                public int version() {
                    return 1;
                }

                @Override
                public String description() {
                    return "Create cardboard_boxes table for Mekanism-style UUID snapshots";
                }

                @Override
                public void migrate(MigrationContext ctx) throws SQLException {
                    String t = ctx.table(TABLE);
                    String blobType = (ctx.dialect().type() == DatabaseType.SQLITE) ? "TEXT" : "LONGTEXT";
                    String sql = "CREATE TABLE IF NOT EXISTS " + ctx.dialect().quote(t) + " ("
                            + "`box_id` VARCHAR(36) NOT NULL PRIMARY KEY, "
                            + "`owner_uuid` VARCHAR(36) NOT NULL, "
                            + "`source_world` VARCHAR(128) NOT NULL, "
                            + "`source_x` INT NOT NULL, "
                            + "`source_y` INT NOT NULL, "
                            + "`source_z` INT NOT NULL, "
                            + "`block_type` VARCHAR(64) NOT NULL, "
                            + "`block_data` TEXT NOT NULL, "
                            + "`container_meta` TEXT NOT NULL, "
                            + "`items_b64` " + blobType + " NOT NULL, "
                            + "`item_count` INT NOT NULL, "
                            + "`status` VARCHAR(24) NOT NULL, "
                            + "`wrapped_world` VARCHAR(128), "
                            + "`wrapped_x` INT, "
                            + "`wrapped_y` INT, "
                            + "`wrapped_z` INT, "
                            + "`packed_at` BIGINT NOT NULL, "
                            + "`unpacked_at` BIGINT, "
                            + "`unpacked_world` VARCHAR(128), "
                            + "`unpacked_x` INT, "
                            + "`unpacked_y` INT, "
                            + "`unpacked_z` INT"
                            + ")" + ctx.dialect().tableOptions();
                    try (Statement st = ctx.connection().createStatement()) {
                        st.execute(sql);
                    }
                }
            }));
            loadWrappedIndex(db);
            dbReady = true;
        } catch (Exception ex) {
            dbReady = false;
            plugin.getLogger().log(Level.WARNING, "初始化方塊打包箱資料表失敗，打包箱功能將暫停寫入以策安全", ex);
        }
    }

    private void loadWrappedIndex(DatabaseManager db) {
        wrappedIndex.clear();
        String t = db.table(TABLE);
        db.withConnection(conn -> {
            String sql = "SELECT `box_id`, `block_type`, `item_count`, `wrapped_world`, `wrapped_x`, `wrapped_y`, `wrapped_z` FROM "
                    + db.getDialect().quote(t) + " WHERE `status` = 'WRAPPED'";
            try (PreparedStatement ps = conn.prepareStatement(sql);
                 ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    try {
                        UUID id = UUID.fromString(rs.getString(1));
                        String type = rs.getString(2);
                        int count = rs.getInt(3);
                        String w = rs.getString(4);
                        if (w != null && !w.isBlank()) {
                            var key = CardboardBoxPolicy.BlockKey.of(w, rs.getInt(5), rs.getInt(6), rs.getInt(7));
                            wrappedIndex.put(key, new WrappedSummary(id, type, count));
                        }
                    } catch (IllegalArgumentException ignored) {
                    }
                }
            }
            return null;
        });
        plugin.getLogger().info("已載入 " + wrappedIndex.size() + " 顆地上已打包紙箱方塊索引。");
    }

    public @Nullable WrappedSummary getWrappedAt(CardboardBoxPolicy.BlockKey key) {
        return wrappedIndex.get(key);
    }

    public boolean isWrappedAt(CardboardBoxPolicy.BlockKey key) {
        return wrappedIndex.containsKey(key);
    }

    public boolean insertWrapped(BoxRecord rec) {
        DatabaseManager db = plugin.getDatabaseManager();
        if (!dbReady || db == null || !db.isAvailable()) {
            return false;
        }
        String t = db.table(TABLE);
        try {
            Boolean ok = db.withConnection(conn -> {
                String sql = "INSERT INTO " + db.getDialect().quote(t) + " ("
                        + "`box_id`, `owner_uuid`, `source_world`, `source_x`, `source_y`, `source_z`, "
                        + "`block_type`, `block_data`, `container_meta`, `items_b64`, `item_count`, `status`, "
                        + "`wrapped_world`, `wrapped_x`, `wrapped_y`, `wrapped_z`, `packed_at`"
                        + ") VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 'WRAPPED', ?, ?, ?, ?, ?)";
                try (PreparedStatement ps = conn.prepareStatement(sql)) {
                    ps.setString(1, rec.boxId().toString());
                    ps.setString(2, rec.ownerUuid().toString());
                    ps.setString(3, rec.sourceWorld());
                    ps.setInt(4, rec.sourceX());
                    ps.setInt(5, rec.sourceY());
                    ps.setInt(6, rec.sourceZ());
                    ps.setString(7, rec.blockType());
                    ps.setString(8, rec.blockData());
                    ps.setString(9, rec.containerMeta());
                    ps.setString(10, rec.itemsB64());
                    ps.setInt(11, rec.itemCount());
                    ps.setString(12, rec.wrappedWorld());
                    ps.setInt(13, rec.wrappedX() != null ? rec.wrappedX() : rec.sourceX());
                    ps.setInt(14, rec.wrappedY() != null ? rec.wrappedY() : rec.sourceY());
                    ps.setInt(15, rec.wrappedZ() != null ? rec.wrappedZ() : rec.sourceZ());
                    ps.setLong(16, rec.packedAt());
                    return ps.executeUpdate() == 1;
                }
            });
            if (Boolean.TRUE.equals(ok) && rec.wrappedWorld() != null) {
                var key = CardboardBoxPolicy.BlockKey.of(
                        rec.wrappedWorld(),
                        rec.wrappedX() != null ? rec.wrappedX() : rec.sourceX(),
                        rec.wrappedY() != null ? rec.wrappedY() : rec.sourceY(),
                        rec.wrappedZ() != null ? rec.wrappedZ() : rec.sourceZ()
                );
                wrappedIndex.put(key, new WrappedSummary(rec.boxId(), rec.blockType(), rec.itemCount()));
                return true;
            }
            return false;
        } catch (Exception ex) {
            plugin.getLogger().log(Level.SEVERE, "寫入方塊打包箱快照失敗：" + rec.boxId(), ex);
            return false;
        }
    }

    public boolean insertPacked(BoxRecord rec) {
        DatabaseManager db = plugin.getDatabaseManager();
        if (!dbReady || db == null || !db.isAvailable()) {
            return false;
        }
        String t = db.table(TABLE);
        try {
            Boolean ok = db.withConnection(conn -> {
                String sql = "INSERT INTO " + db.getDialect().quote(t) + " ("
                        + "`box_id`, `owner_uuid`, `source_world`, `source_x`, `source_y`, `source_z`, "
                        + "`block_type`, `block_data`, `container_meta`, `items_b64`, `item_count`, `status`, `packed_at`"
                        + ") VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 'PACKED', ?)";
                try (PreparedStatement ps = conn.prepareStatement(sql)) {
                    ps.setString(1, rec.boxId().toString());
                    ps.setString(2, rec.ownerUuid().toString());
                    ps.setString(3, rec.sourceWorld());
                    ps.setInt(4, rec.sourceX());
                    ps.setInt(5, rec.sourceY());
                    ps.setInt(6, rec.sourceZ());
                    ps.setString(7, rec.blockType());
                    ps.setString(8, rec.blockData());
                    ps.setString(9, rec.containerMeta());
                    ps.setString(10, rec.itemsB64());
                    ps.setInt(11, rec.itemCount());
                    ps.setLong(12, rec.packedAt());
                    return ps.executeUpdate() == 1;
                }
            });
            return Boolean.TRUE.equals(ok);
        } catch (Exception ex) {
            plugin.getLogger().log(Level.SEVERE, "寫入補發打包箱快照失敗：" + rec.boxId(), ex);
            return false;
        }
    }

    /**
     * 原子轉換 {@code WRAPPED → PACKED}；僅於影響列數 {@code == 1} 時回傳 {@code true}。
     */
    public boolean transitionWrappedToPacked(UUID boxId, CardboardBoxPolicy.BlockKey blockKey) {
        DatabaseManager db = plugin.getDatabaseManager();
        if (!dbReady || db == null || !db.isAvailable()) {
            return false;
        }
        String t = db.table(TABLE);
        try {
            Boolean ok = db.withConnection(conn -> {
                String sql = "UPDATE " + db.getDialect().quote(t)
                        + " SET `status` = 'PACKED', `wrapped_world` = NULL, `wrapped_x` = NULL, "
                        + "`wrapped_y` = NULL, `wrapped_z` = NULL WHERE `box_id` = ? AND `status` = 'WRAPPED'";
                try (PreparedStatement ps = conn.prepareStatement(sql)) {
                    ps.setString(1, boxId.toString());
                    return ps.executeUpdate() == 1;
                }
            });
            if (Boolean.TRUE.equals(ok)) {
                wrappedIndex.remove(blockKey);
                return true;
            }
            return false;
        } catch (Exception ex) {
            plugin.getLogger().log(Level.SEVERE, "更新打包箱狀態 WRAPPED→PACKED 失敗：" + boxId, ex);
            return false;
        }
    }

    /**
     * 原子轉換 {@code PACKED → UNPACKED}；僅於影響列數 {@code == 1} 時回傳 {@code true}。
     */
    public boolean transitionPackedToUnpacked(UUID boxId, String world, int x, int y, int z) {
        DatabaseManager db = plugin.getDatabaseManager();
        if (!dbReady || db == null || !db.isAvailable()) {
            return false;
        }
        String t = db.table(TABLE);
        long now = System.currentTimeMillis();
        try {
            Boolean ok = db.withConnection(conn -> {
                String sql = "UPDATE " + db.getDialect().quote(t)
                        + " SET `status` = 'UNPACKED', `unpacked_at` = ?, `unpacked_world` = ?, "
                        + "`unpacked_x` = ?, `unpacked_y` = ?, `unpacked_z` = ? "
                        + "WHERE `box_id` = ? AND `status` = 'PACKED'";
                try (PreparedStatement ps = conn.prepareStatement(sql)) {
                    ps.setLong(1, now);
                    ps.setString(2, world);
                    ps.setInt(3, x);
                    ps.setInt(4, y);
                    ps.setInt(5, z);
                    ps.setString(6, boxId.toString());
                    return ps.executeUpdate() == 1;
                }
            });
            return Boolean.TRUE.equals(ok);
        } catch (Exception ex) {
            plugin.getLogger().log(Level.SEVERE, "更新打包箱狀態 PACKED→UNPACKED 失敗：" + boxId, ex);
            return false;
        }
    }

    /**
     * 原子標記 {@code ADMIN_RECOVERED}（用於管理員救回遺失打包箱，讓舊副本立即失效）。
     */
    public boolean markAdminRecovered(UUID boxId) {
        DatabaseManager db = plugin.getDatabaseManager();
        if (!dbReady || db == null || !db.isAvailable()) {
            return false;
        }
        String t = db.table(TABLE);
        try {
            Boolean ok = db.withConnection(conn -> {
                String sql = "UPDATE " + db.getDialect().quote(t)
                        + " SET `status` = 'ADMIN_RECOVERED', `wrapped_world` = NULL, `wrapped_x` = NULL, "
                        + "`wrapped_y` = NULL, `wrapped_z` = NULL "
                        + "WHERE `box_id` = ? AND `status` IN ('WRAPPED', 'PACKED')";
                try (PreparedStatement ps = conn.prepareStatement(sql)) {
                    ps.setString(1, boxId.toString());
                    return ps.executeUpdate() == 1;
                }
            });
            if (Boolean.TRUE.equals(ok)) {
                wrappedIndex.values().removeIf(s -> s.boxId().equals(boxId));
                return true;
            }
            return false;
        } catch (Exception ex) {
            plugin.getLogger().log(Level.SEVERE, "標記 ADMIN_RECOVERED 失敗：" + boxId, ex);
            return false;
        }
    }

    public @Nullable BoxRecord findById(UUID boxId) {
        DatabaseManager db = plugin.getDatabaseManager();
        if (!dbReady || db == null || !db.isAvailable()) {
            return null;
        }
        String t = db.table(TABLE);
        return db.withConnection(conn -> {
            String sql = "SELECT * FROM " + db.getDialect().quote(t) + " WHERE `box_id` = ?";
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, boxId.toString());
                try (ResultSet rs = ps.executeQuery()) {
                    return rs.next() ? mapRow(rs) : null;
                }
            }
        });
    }

    public List<BoxRecord> findActiveByOwner(UUID ownerUuid) {
        DatabaseManager db = plugin.getDatabaseManager();
        if (!dbReady || db == null || !db.isAvailable()) {
            return List.of();
        }
        String t = db.table(TABLE);
        return db.withConnection(conn -> {
            List<BoxRecord> list = new ArrayList<>();
            String sql = "SELECT * FROM " + db.getDialect().quote(t)
                    + " WHERE `owner_uuid` = ? AND `status` IN ('WRAPPED', 'PACKED') ORDER BY `packed_at` DESC";
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, ownerUuid.toString());
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        list.add(mapRow(rs));
                    }
                }
            }
            return list;
        });
    }

    private static BoxRecord mapRow(ResultSet rs) throws SQLException {
        return new BoxRecord(
                UUID.fromString(rs.getString("box_id")),
                UUID.fromString(rs.getString("owner_uuid")),
                rs.getString("source_world"),
                rs.getInt("source_x"),
                rs.getInt("source_y"),
                rs.getInt("source_z"),
                rs.getString("block_type"),
                rs.getString("block_data"),
                rs.getString("container_meta"),
                rs.getString("items_b64"),
                rs.getInt("item_count"),
                CardboardBoxPolicy.Status.parse(rs.getString("status")),
                rs.getString("wrapped_world"),
                getNullableInt(rs, "wrapped_x"),
                getNullableInt(rs, "wrapped_y"),
                getNullableInt(rs, "wrapped_z"),
                rs.getLong("packed_at"),
                getNullableLong(rs, "unpacked_at"),
                rs.getString("unpacked_world"),
                getNullableInt(rs, "unpacked_x"),
                getNullableInt(rs, "unpacked_y"),
                getNullableInt(rs, "unpacked_z")
        );
    }

    private static @Nullable Integer getNullableInt(ResultSet rs, String col) throws SQLException {
        int val = rs.getInt(col);
        return rs.wasNull() ? null : val;
    }

    private static @Nullable Long getNullableLong(ResultSet rs, String col) throws SQLException {
        long val = rs.getLong(col);
        return rs.wasNull() ? null : val;
    }

    public void shutdown() {
        wrappedIndex.clear();
        dbReady = false;
    }

    @SuppressWarnings("unused")
    private static void setNullableInt(PreparedStatement ps, int idx, @Nullable Integer val) throws SQLException {
        if (val == null) {
            ps.setNull(idx, Types.INTEGER);
        } else {
            ps.setInt(idx, val);
        }
    }
}
