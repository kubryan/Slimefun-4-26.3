package com.kubryan.sfutilitybridge.furniture;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.database.DatabaseManager;
import com.kubryan.sfutilitybridge.database.DatabaseType;
import com.kubryan.sfutilitybridge.furniture.FurnitureInstance.BlockKey;
import com.kubryan.sfutilitybridge.furniture.FurnitureInstance.DisplaySlotEntry;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.jetbrains.annotations.Nullable;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.logging.Level;

/**
 * 傢俱持久化倉儲：
 * 優先透過 {@link DatabaseManager}（SQLite / MySQL / MariaDB），
 * 若資料庫不可用則自動降級為原子寫入 YAML（{@code content/furniture-data.yml}）。
 */
public final class FurnitureRepository {

    private final @Nullable SFUtilityBridge plugin;
    private final File yamlFallbackFile;
    private volatile boolean dbReady = false;

    public FurnitureRepository(SFUtilityBridge plugin) {
        this(plugin, new File(plugin.getDataFolder(), "content/furniture-data.yml"));
    }

    /** 供離線 JUnit 5 測試 YAML 備援讀寫使用。 */
    public FurnitureRepository(@Nullable SFUtilityBridge plugin, File yamlFallbackFile) {
        this.plugin = plugin;
        this.yamlFallbackFile = yamlFallbackFile;
    }

    public boolean isUsingDatabase() {
        return dbReady;
    }

    /** 初始化資料表並載入所有已放置傢俱。 */
    public List<FurnitureInstance> initializeAndLoadAll() {
        DatabaseManager db = (plugin != null) ? plugin.getDatabaseManager() : null;
        if (db == null || !db.isAvailable()) {
            dbReady = false;
            return loadAllFromYaml();
        }
        try {
            db.registerMigrations(List.of(
                    FurnitureDatabaseMigration.v1(),
                    FurnitureDatabaseMigration.v2()
            ));
            List<FurnitureInstance> loaded = loadAllFromDb(db);
            dbReady = true;
            return loaded;
        } catch (Exception ex) {
            dbReady = false;
            if (plugin != null) {
                plugin.getLogger().log(Level.WARNING, "[Furniture] 初始化資料庫失敗，自動切換為 YAML 備援", ex);
            }
            return loadAllFromYaml();
        }
    }

    public void saveAsync(FurnitureInstance inst, Collection<FurnitureInstance> allForYamlFallback) {
        if (inst == null) {
            return;
        }
        DatabaseManager db = (plugin != null) ? plugin.getDatabaseManager() : null;
        if (dbReady && db != null && db.isAvailable()) {
            upsertDbAsync(db, inst);
        } else {
            saveAllToYamlAtomic(allForYamlFallback);
        }
    }

    public void deleteAsync(UUID instanceId, Collection<FurnitureInstance> allForYamlFallback) {
        if (instanceId == null) {
            return;
        }
        DatabaseManager db = (plugin != null) ? plugin.getDatabaseManager() : null;
        if (dbReady && db != null && db.isAvailable()) {
            String table = db.table(FurnitureDatabaseMigration.TABLE_INSTANCES);
            String sql = "DELETE FROM " + db.getDialect().quote(table) + " WHERE `instance_id` = ?";
            db.serializedTransactionVoidAsync("furniture:" + instanceId, conn -> {
                try (PreparedStatement ps = conn.prepareStatement(sql)) {
                    ps.setString(1, instanceId.toString());
                    ps.executeUpdate();
                }
            });
        } else {
            saveAllToYamlAtomic(allForYamlFallback);
        }
    }

    /** 關服前同步落盤全部資料，確保不遺失狀態。 */
    public void flushAllSync(Collection<FurnitureInstance> instances) {
        DatabaseManager db = (plugin != null) ? plugin.getDatabaseManager() : null;
        if (!dbReady || db == null || !db.isAvailable()) {
            saveAllToYamlAtomic(instances);
            return;
        }
        if (instances == null || instances.isEmpty()) {
            return;
        }
        String sql = buildUpsertSql(db);
        try {
            db.withConnection(conn -> {
                boolean prevAuto = conn.getAutoCommit();
                conn.setAutoCommit(false);
                try (PreparedStatement ps = conn.prepareStatement(sql)) {
                    for (FurnitureInstance inst : instances) {
                        bindUpsertParams(ps, inst);
                        ps.addBatch();
                    }
                    ps.executeBatch();
                    conn.commit();
                } catch (Exception ex) {
                    conn.rollback();
                    throw ex;
                } finally {
                    conn.setAutoCommit(prevAuto);
                }
                return null;
            });
        } catch (Exception ex) {
            if (plugin != null) {
                plugin.getLogger().log(Level.WARNING, "[Furniture] 關服同步寫入資料庫失敗", ex);
            }
        }
    }

    private List<FurnitureInstance> loadAllFromDb(DatabaseManager db) {
        List<FurnitureInstance> out = new ArrayList<>();
        String table = db.table(FurnitureDatabaseMigration.TABLE_INSTANCES);
        String sql = "SELECT `instance_id`, `world`, `x`, `y`, `z`, `definition_id`, `owner_uuid`, "
                + "`yaw`, `offset_x`, `offset_y`, `offset_z`, `wood_type`, `dye_color`, "
                + "`active`, `music_track_id`, `music_radius`, `display_items_data`, `updated_at` "
                + "FROM " + db.getDialect().quote(table);
        db.withConnection(conn -> {
            try (PreparedStatement ps = conn.prepareStatement(sql);
                 ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    try {
                        UUID id = UUID.fromString(rs.getString(1));
                        BlockKey anchor = new BlockKey(rs.getString(2), rs.getInt(3), rs.getInt(4), rs.getInt(5));
                        String defId = rs.getString(6);
                        UUID owner = UUID.fromString(rs.getString(7));
                        float yaw = (float) rs.getDouble(8);
                        float ox = (float) rs.getDouble(9);
                        float oy = (float) rs.getDouble(10);
                        float oz = (float) rs.getDouble(11);
                        FurnitureWoodType wood = FurnitureWoodType.parseOrDefault(rs.getString(12), FurnitureWoodType.OAK);
                        FurnitureDyeColor dye = FurnitureDyeColor.parseOrDefault(rs.getString(13), FurnitureDyeColor.WHITE);
                        boolean active = rs.getInt(14) != 0;
                        String trackId = rs.getString(15);
                        int radius = rs.getInt(16);
                        Map<Integer, DisplaySlotEntry> items = decodeDisplayItems(rs.getString(17));
                        long updatedAt = rs.getLong(18);
                        out.add(new FurnitureInstance(
                                id, anchor, defId, owner, yaw, ox, oy, oz,
                                wood, dye, active, trackId, radius, items, updatedAt
                        ));
                    } catch (IllegalArgumentException ignored) {
                    }
                }
            }
            return null;
        });
        return out;
    }

    private void upsertDbAsync(DatabaseManager db, FurnitureInstance inst) {
        String sql = buildUpsertSql(db);
        // 在呼叫執行緒先快照欄位，避免非同步任務讀到可變物件的競態狀態
        String idStr = inst.instanceId().toString();
        String world = inst.anchor().world();
        int x = inst.anchor().x();
        int y = inst.anchor().y();
        int z = inst.anchor().z();
        String defId = inst.definitionId();
        String ownerStr = inst.ownerUuid().toString();
        double yaw = inst.yawDegrees();
        double ox = inst.offsetX();
        double oy = inst.offsetY();
        double oz = inst.offsetZ();
        String wood = inst.woodType().name();
        String dye = inst.dyeColor().name();
        int active = inst.active() ? 1 : 0;
        String track = inst.musicTrackId();
        int radius = inst.musicRadius();
        String displayData = encodeDisplayItems(inst.displayItemsView());
        long updatedAt = inst.updatedAt();

        db.serializedTransactionVoidAsync("furniture:" + idStr, conn -> {
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, idStr);
                ps.setString(2, world);
                ps.setInt(3, x);
                ps.setInt(4, y);
                ps.setInt(5, z);
                ps.setString(6, defId);
                ps.setString(7, ownerStr);
                ps.setDouble(8, yaw);
                ps.setDouble(9, ox);
                ps.setDouble(10, oy);
                ps.setDouble(11, oz);
                ps.setString(12, wood);
                ps.setString(13, dye);
                ps.setInt(14, active);
                ps.setString(15, track);
                ps.setInt(16, radius);
                ps.setString(17, displayData);
                ps.setLong(18, updatedAt);
                ps.executeUpdate();
            }
        });
    }

    private String buildUpsertSql(DatabaseManager db) {
        String table = db.table(FurnitureDatabaseMigration.TABLE_INSTANCES);
        String quoted = db.getDialect().quote(table);
        String cols = "(`instance_id`, `world`, `x`, `y`, `z`, `definition_id`, `owner_uuid`, "
                + "`yaw`, `offset_x`, `offset_y`, `offset_z`, `wood_type`, `dye_color`, "
                + "`active`, `music_track_id`, `music_radius`, `display_items_data`, `updated_at`)";
        if (db.getDatabaseType() == DatabaseType.SQLITE) {
            return "INSERT INTO " + quoted + " " + cols + " VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?) "
                    + "ON CONFLICT(`instance_id`) DO UPDATE SET "
                    + "`world`=excluded.`world`, `x`=excluded.`x`, `y`=excluded.`y`, `z`=excluded.`z`, "
                    + "`definition_id`=excluded.`definition_id`, `owner_uuid`=excluded.`owner_uuid`, "
                    + "`yaw`=excluded.`yaw`, `offset_x`=excluded.`offset_x`, `offset_y`=excluded.`offset_y`, `offset_z`=excluded.`offset_z`, "
                    + "`wood_type`=excluded.`wood_type`, `dye_color`=excluded.`dye_color`, `active`=excluded.`active`, "
                    + "`music_track_id`=excluded.`music_track_id`, `music_radius`=excluded.`music_radius`, "
                    + "`display_items_data`=excluded.`display_items_data`, `updated_at`=excluded.`updated_at`";
        }
        return "INSERT INTO " + quoted + " " + cols + " VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?) "
                + "ON DUPLICATE KEY UPDATE "
                + "`world`=VALUES(`world`), `x`=VALUES(`x`), `y`=VALUES(`y`), `z`=VALUES(`z`), "
                + "`definition_id`=VALUES(`definition_id`), `owner_uuid`=VALUES(`owner_uuid`), "
                + "`yaw`=VALUES(`yaw`), `offset_x`=VALUES(`offset_x`), `offset_y`=VALUES(`offset_y`), `offset_z`=VALUES(`offset_z`), "
                + "`wood_type`=VALUES(`wood_type`), `dye_color`=VALUES(`dye_color`), `active`=VALUES(`active`), "
                + "`music_track_id`=VALUES(`music_track_id`), `music_radius`=VALUES(`music_radius`), "
                + "`display_items_data`=VALUES(`display_items_data`), `updated_at`=VALUES(`updated_at`)";
    }

    private void bindUpsertParams(PreparedStatement ps, FurnitureInstance inst) throws java.sql.SQLException {
        ps.setString(1, inst.instanceId().toString());
        ps.setString(2, inst.anchor().world());
        ps.setInt(3, inst.anchor().x());
        ps.setInt(4, inst.anchor().y());
        ps.setInt(5, inst.anchor().z());
        ps.setString(6, inst.definitionId());
        ps.setString(7, inst.ownerUuid().toString());
        ps.setDouble(8, inst.yawDegrees());
        ps.setDouble(9, inst.offsetX());
        ps.setDouble(10, inst.offsetY());
        ps.setDouble(11, inst.offsetZ());
        ps.setString(12, inst.woodType().name());
        ps.setString(13, inst.dyeColor().name());
        ps.setInt(14, inst.active() ? 1 : 0);
        ps.setString(15, inst.musicTrackId());
        ps.setInt(16, inst.musicRadius());
        ps.setString(17, encodeDisplayItems(inst.displayItemsView()));
        ps.setLong(18, inst.updatedAt());
    }

    // ==================== YAML 備援讀寫 ====================

    public List<FurnitureInstance> loadAllFromYaml() {
        List<FurnitureInstance> out = new ArrayList<>();
        if (yamlFallbackFile == null || !yamlFallbackFile.isFile()) {
            return out;
        }
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(yamlFallbackFile);
        ConfigurationSection root = yaml.getConfigurationSection("instances");
        if (root == null) {
            return out;
        }
        for (String idKey : root.getKeys(false)) {
            ConfigurationSection s = root.getConfigurationSection(idKey);
            if (s == null) {
                continue;
            }
            try {
                UUID id = UUID.fromString(idKey);
                String world = s.getString("world", "world");
                BlockKey anchor = new BlockKey(world, s.getInt("x"), s.getInt("y"), s.getInt("z"));
                String defId = s.getString("definition", "");
                if (defId.isBlank()) {
                    continue;
                }
                UUID owner = UUID.fromString(s.getString("owner", new UUID(0L, 0L).toString()));
                out.add(new FurnitureInstance(
                        id, anchor, defId, owner,
                        (float) s.getDouble("yaw", 0.0),
                        (float) s.getDouble("offset-x", 0.0),
                        (float) s.getDouble("offset-y", 0.0),
                        (float) s.getDouble("offset-z", 0.0),
                        FurnitureWoodType.parseOrDefault(s.getString("wood"), FurnitureWoodType.OAK),
                        FurnitureDyeColor.parseOrDefault(s.getString("dye"), FurnitureDyeColor.WHITE),
                        s.getBoolean("active", false),
                        s.getString("music-track", null),
                        s.getInt("music-radius", 16),
                        decodeDisplayItems(s.getString("display-items", "")),
                        s.getLong("updated-at", System.currentTimeMillis())
                ));
            } catch (IllegalArgumentException ignored) {
            }
        }
        return out;
    }

    public synchronized void saveAllToYamlAtomic(Collection<FurnitureInstance> instances) {
        if (yamlFallbackFile == null) {
            return;
        }
        YamlConfiguration yaml = new YamlConfiguration();
        if (instances != null) {
            for (FurnitureInstance inst : instances) {
                String p = "instances." + inst.instanceId() + ".";
                yaml.set(p + "world", inst.anchor().world());
                yaml.set(p + "x", inst.anchor().x());
                yaml.set(p + "y", inst.anchor().y());
                yaml.set(p + "z", inst.anchor().z());
                yaml.set(p + "definition", inst.definitionId());
                yaml.set(p + "owner", inst.ownerUuid().toString());
                yaml.set(p + "yaw", inst.yawDegrees());
                yaml.set(p + "offset-x", inst.offsetX());
                yaml.set(p + "offset-y", inst.offsetY());
                yaml.set(p + "offset-z", inst.offsetZ());
                yaml.set(p + "wood", inst.woodType().name());
                yaml.set(p + "dye", inst.dyeColor().name());
                yaml.set(p + "active", inst.active());
                yaml.set(p + "music-track", inst.musicTrackId());
                yaml.set(p + "music-radius", inst.musicRadius());
                yaml.set(p + "display-items", encodeDisplayItems(inst.displayItemsView()));
                yaml.set(p + "updated-at", inst.updatedAt());
            }
        }
        try {
            File parent = yamlFallbackFile.getParentFile();
            if (parent != null && !parent.exists()) {
                parent.mkdirs();
            }
            File tmp = new File(yamlFallbackFile.getParentFile(), yamlFallbackFile.getName() + ".tmp");
            Files.writeString(tmp.toPath(), yaml.saveToString(), StandardCharsets.UTF_8);
            Files.move(tmp.toPath(), yamlFallbackFile.toPath(),
                    StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException ex) {
            // 部分檔案系統不支援 ATOMIC_MOVE 時降級標準 REPLACE_EXISTING
            try {
                File tmp = new File(yamlFallbackFile.getParentFile(), yamlFallbackFile.getName() + ".tmp");
                Files.writeString(tmp.toPath(), yaml.saveToString(), StandardCharsets.UTF_8);
                Files.move(tmp.toPath(), yamlFallbackFile.toPath(), StandardCopyOption.REPLACE_EXISTING);
            } catch (IOException ex2) {
                if (plugin != null) {
                    plugin.getLogger().log(Level.WARNING, "[Furniture] YAML 備援寫入失敗", ex2);
                }
            }
        }
    }

    // ==================== 展示格安全編解碼（無外部依賴） ====================

    /**
     * 將展示格物品編碼為 {@code slot:0|1:base64;...}（Base64 不含 {@code :} 與 {@code ;}）。
     */
    public static String encodeDisplayItems(Map<Integer, DisplaySlotEntry> map) {
        if (map == null || map.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<Integer, DisplaySlotEntry> entry : map.entrySet()) {
            DisplaySlotEntry val = entry.getValue();
            if (val == null || val.itemBase64() == null || val.itemBase64().isBlank()) {
                continue;
            }
            if (!sb.isEmpty()) {
                sb.append(';');
            }
            sb.append(entry.getKey())
                    .append(':')
                    .append(val.flatPose() ? '1' : '0')
                    .append(':')
                    .append(val.itemBase64());
        }
        return sb.toString();
    }

    public static Map<Integer, DisplaySlotEntry> decodeDisplayItems(String raw) {
        Map<Integer, DisplaySlotEntry> map = new LinkedHashMap<>();
        if (raw == null || raw.isBlank()) {
            return map;
        }
        String[] parts = raw.split(";");
        for (String token : parts) {
            if (token.isBlank()) {
                continue;
            }
            int first = token.indexOf(':');
            if (first <= 0) {
                continue;
            }
            int second = token.indexOf(':', first + 1);
            if (second <= first + 1 || second >= token.length() - 1) {
                continue;
            }
            try {
                int slot = Integer.parseInt(token.substring(0, first));
                boolean flat = "1".equals(token.substring(first + 1, second));
                String b64 = token.substring(second + 1);
                map.put(slot, new DisplaySlotEntry(b64, flat));
            } catch (NumberFormatException ignored) {
            }
        }
        return map;
    }
}
