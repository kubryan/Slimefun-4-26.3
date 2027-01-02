package com.kubryan.sfutilitybridge.preferences;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.database.AbstractRepository;
import com.kubryan.sfutilitybridge.database.DatabaseManager;
import com.kubryan.sfutilitybridge.database.DatabaseMigration;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;

/**
 * 玩家個人偏好開關資料庫存取層（共用 SQLite/MySQL，停用時降級 player-preferences.yml）。
 * <p>同一 {@code prefs_data} 欄位同時承載布林開關（{@link PreferenceKey}）與輕量整數偏好（例如 {@code slot_lock_mask}）。</p>
 */
public final class PreferencesRepository extends AbstractRepository {

    public record PlayerPrefsData(
            EnumMap<PreferenceKey, Boolean> booleans,
            Map<String, Integer> ints
    ) {
        public PlayerPrefsData {
            booleans = booleans != null ? new EnumMap<>(booleans) : new EnumMap<>(PreferenceKey.class);
            ints = ints != null ? new LinkedHashMap<>(ints) : new LinkedHashMap<>();
        }
    }

    private final SFUtilityBridge plugin;
    private final File fallbackFile;

    public PreferencesRepository(SFUtilityBridge plugin, DatabaseManager db) {
        super(db, "player_preferences");
        this.plugin = plugin;
        this.fallbackFile = new File(plugin.getDataFolder(), "player-preferences.yml");
    }

    @Override
    protected List<DatabaseMigration> defineMigrations() {
        return List.of(new DatabaseMigration() {
            @Override
            public String moduleId() { return "player_preferences"; }

            @Override
            public int version() { return 1; }

            @Override
            public String description() { return "Create player_preferences table"; }

            @Override
            public void migrate(MigrationContext context) throws SQLException {
                String tbl = context.table("player_preferences");
                context.execute(
                        "CREATE TABLE IF NOT EXISTS " + tbl + " ("
                                + "player_uuid VARCHAR(36) PRIMARY KEY, "
                                + "prefs_data TEXT NOT NULL, "
                                + "updated_at BIGINT NOT NULL"
                                + ")"
                );
            }
        });
    }

    public Map<UUID, PlayerPrefsData> loadAllSync() {
        Map<UUID, PlayerPrefsData> result = new ConcurrentHashMap<>();
        if (isDatabaseAvailable()) {
            try {
                String sql = "SELECT player_uuid, prefs_data FROM " + table("player_preferences");
                db.withConnection(conn -> {
                    try (PreparedStatement ps = conn.prepareStatement(sql);
                         ResultSet rs = ps.executeQuery()) {
                        while (rs.next()) {
                            try {
                                UUID uuid = UUID.fromString(rs.getString("player_uuid"));
                                result.put(uuid, decodeData(rs.getString("prefs_data")));
                            } catch (IllegalArgumentException ignored) {
                            }
                        }
                    }
                    return null;
                });
                return result;
            } catch (Throwable ex) {
                plugin.getLogger().log(Level.WARNING, "讀取 player_preferences 資料表失敗，改讀 YAML。", ex);
            }
        }
        return loadFromYaml();
    }

    public void savePlayerAsync(UUID uuid, EnumMap<PreferenceKey, Boolean> booleans, Map<String, Integer> ints) {
        String encoded = encodeData(booleans, ints);
        long now = System.currentTimeMillis();
        if (isDatabaseAvailable()) {
            db.serializedTransactionVoidAsync(moduleId(), conn -> upsertRow(conn, uuid, encoded, now))
                    .exceptionally(ex -> {
                        plugin.getLogger().log(Level.WARNING, "儲存玩家個人偏好失敗", ex);
                        return null;
                    });
            return;
        }
        saveSingleToYaml(uuid, encoded);
    }

    public void saveAllSync(Map<UUID, PlayerPrefsData> all) {
        if (all.isEmpty()) {
            return;
        }
        long now = System.currentTimeMillis();
        if (isDatabaseAvailable()) {
            try {
                db.inTransaction(conn -> {
                    for (Map.Entry<UUID, PlayerPrefsData> e : all.entrySet()) {
                        PlayerPrefsData data = e.getValue();
                        upsertRow(conn, e.getKey(), encodeData(data.booleans(), data.ints()), now);
                    }
                    return null;
                });
                return;
            } catch (Throwable ex) {
                plugin.getLogger().log(Level.WARNING, "同步儲存 player_preferences 失敗，改寫 YAML。", ex);
            }
        }
        YamlConfiguration yaml = new YamlConfiguration();
        for (Map.Entry<UUID, PlayerPrefsData> e : all.entrySet()) {
            PlayerPrefsData data = e.getValue();
            yaml.set("players." + e.getKey(), encodeData(data.booleans(), data.ints()));
        }
        try {
            yaml.save(fallbackFile);
        } catch (IOException ex) {
            plugin.getLogger().log(Level.WARNING, "儲存 player-preferences.yml 失敗", ex);
        }
    }

    private void upsertRow(java.sql.Connection conn, UUID uuid, String encoded, long now) throws SQLException {
        String tbl = table("player_preferences");
        String del = "DELETE FROM " + tbl + " WHERE player_uuid = ?";
        try (PreparedStatement ps = conn.prepareStatement(del)) {
            ps.setString(1, uuid.toString());
            ps.executeUpdate();
        }
        String ins = "INSERT INTO " + tbl + " (player_uuid, prefs_data, updated_at) VALUES (?, ?, ?)";
        try (PreparedStatement ps = conn.prepareStatement(ins)) {
            ps.setString(1, uuid.toString());
            ps.setString(2, encoded);
            ps.setLong(3, now);
            ps.executeUpdate();
        }
    }

    private Map<UUID, PlayerPrefsData> loadFromYaml() {
        Map<UUID, PlayerPrefsData> result = new ConcurrentHashMap<>();
        if (!fallbackFile.exists()) return result;
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(fallbackFile);
        ConfigurationSection sec = yaml.getConfigurationSection("players");
        if (sec == null) return result;
        for (String key : sec.getKeys(false)) {
            try {
                UUID uuid = UUID.fromString(key);
                result.put(uuid, decodeData(sec.getString(key, "")));
            } catch (IllegalArgumentException ignored) {
            }
        }
        return result;
    }

    private synchronized void saveSingleToYaml(UUID uuid, String encoded) {
        YamlConfiguration yaml = fallbackFile.exists()
                ? YamlConfiguration.loadConfiguration(fallbackFile)
                : new YamlConfiguration();
        yaml.set("players." + uuid, encoded);
        try {
            yaml.save(fallbackFile);
        } catch (IOException ex) {
            plugin.getLogger().log(Level.WARNING, "儲存 player-preferences.yml 失敗", ex);
        }
    }

    public static String encodeData(Map<PreferenceKey, Boolean> booleans, Map<String, Integer> ints) {
        StringBuilder sb = new StringBuilder();
        if (booleans != null) {
            for (Map.Entry<PreferenceKey, Boolean> e : booleans.entrySet()) {
                if (e.getKey() == null) continue;
                if (!sb.isEmpty()) sb.append(',');
                sb.append(e.getKey().id()).append('=').append(Boolean.TRUE.equals(e.getValue()) ? '1' : '0');
            }
        }
        if (ints != null) {
            for (Map.Entry<String, Integer> e : ints.entrySet()) {
                String key = normalizeIntKey(e.getKey());
                Integer val = e.getValue();
                if (key == null || val == null || PreferenceKey.fromId(key) != null) continue;
                if (!sb.isEmpty()) sb.append(',');
                sb.append(key).append('=').append(val);
            }
        }
        return sb.toString();
    }

    public static PlayerPrefsData decodeData(String raw) {
        EnumMap<PreferenceKey, Boolean> booleans = new EnumMap<>(PreferenceKey.class);
        Map<String, Integer> ints = new LinkedHashMap<>();
        if (raw == null || raw.isBlank()) {
            return new PlayerPrefsData(booleans, ints);
        }
        for (String pair : raw.split(",")) {
            String[] parts = pair.split("=", 2);
            if (parts.length != 2) continue;
            String keyStr = parts[0].trim();
            String valStr = parts[1].trim();
            if (keyStr.isEmpty() || valStr.isEmpty()) continue;
            PreferenceKey k = PreferenceKey.fromId(keyStr);
            if (k != null) {
                booleans.put(k, "1".equals(valStr) || "true".equalsIgnoreCase(valStr));
                continue;
            }
            String normalizedKey = normalizeIntKey(keyStr);
            if (normalizedKey != null) {
                try {
                    ints.put(normalizedKey, Integer.parseInt(valStr));
                } catch (NumberFormatException ignored) {
                }
            }
        }
        return new PlayerPrefsData(booleans, ints);
    }

    public static String normalizeIntKey(String key) {
        if (key == null) return null;
        String trimmed = key.trim().toLowerCase(Locale.ROOT);
        if (trimmed.isEmpty() || trimmed.indexOf(',') >= 0 || trimmed.indexOf('=') >= 0) {
            return null;
        }
        return trimmed;
    }
}
