package com.kubryan.sfutilitybridge.music;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.database.DatabaseManager;
import com.kubryan.sfutilitybridge.database.DatabaseMigration;
import com.kubryan.sfutilitybridge.database.DatabaseType;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.jetbrains.annotations.Nullable;

import java.io.File;
import java.io.IOException;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;

/**
 * 音樂偏好持久化儲存層：
 * 優先透過 {@link DatabaseManager}（SQLite / MySQL / MariaDB），
 * 若資料庫未啟用或初始化失敗，自動無縫降級為 YAML 備援（{@code content/music-prefs.yml}）。
 */
public final class MusicRepository {

    private static final String TABLE = "music_prefs";

    private final @Nullable SFUtilityBridge plugin;
    private final File yamlFallbackFile;
    private final Map<UUID, MusicModels.PlayerMusicSettings> cache = new ConcurrentHashMap<>();
    private volatile MusicModels.NowPlayingMode defaultNowPlayingMode = MusicModels.NowPlayingMode.NONE;
    private volatile boolean dbReady = false;

    public MusicRepository(SFUtilityBridge plugin) {
        this(plugin, new File(plugin.getDataFolder(), "content/music-prefs.yml"));
    }

    /** 供 JUnit 5 離線測試 YAML 備援讀寫使用（plugin = null）。 */
    public MusicRepository(@Nullable SFUtilityBridge plugin, File yamlFallbackFile) {
        this.plugin = plugin;
        this.yamlFallbackFile = yamlFallbackFile;
    }

    public boolean isUsingDatabase() {
        return dbReady;
    }

    public void setDefaultNowPlayingMode(MusicModels.NowPlayingMode mode) {
        this.defaultNowPlayingMode = (mode != null) ? mode : MusicModels.NowPlayingMode.NONE;
    }

    public void initialize() {
        DatabaseManager db = (plugin != null) ? plugin.getDatabaseManager() : null;
        if (db == null || !db.isAvailable()) {
            dbReady = false;
            loadFromYaml();
            return;
        }
        try {
            db.registerMigrations(List.of(createMigrationV1()));
            loadAllFromDb(db);
            dbReady = true;
        } catch (Exception ex) {
            dbReady = false;
            if (plugin != null) {
                plugin.getLogger().log(Level.WARNING, "[Music] 初始化 music_prefs 資料表失敗，改用 YAML 備援", ex);
            }
            loadFromYaml();
        }
    }

    public static DatabaseMigration createMigrationV1() {
        return new DatabaseMigration() {
            @Override
            public String moduleId() {
                return "music";
            }

            @Override
            public int version() {
                return 1;
            }

            @Override
            public String description() {
                return "Create music_prefs table for player music preferences and favorites";
            }

            @Override
            public void migrate(MigrationContext ctx) throws SQLException {
                String t = ctx.table(TABLE);
                String sql = "CREATE TABLE IF NOT EXISTS " + ctx.dialect().quote(t) + " ("
                        + "`player_uuid` VARCHAR(36) PRIMARY KEY, "
                        + "`muted` INT NOT NULL DEFAULT 0, "
                        + "`volume_percent` INT NOT NULL DEFAULT 100, "
                        + "`context_enabled` INT NOT NULL DEFAULT 1, "
                        + "`broadcast_enabled` INT NOT NULL DEFAULT 1, "
                        + "`repeat_mode` VARCHAR(16) NOT NULL DEFAULT 'REPEAT_LIST', "
                        + "`now_playing_mode` VARCHAR(16) NOT NULL DEFAULT 'NONE', "
                        + "`favorites_csv` TEXT NOT NULL"
                        + ")" + ctx.dialect().tableOptions();
                try (Statement st = ctx.connection().createStatement()) {
                    st.execute(sql);
                }
            }
        };
    }

    public MusicModels.PlayerMusicSettings getSettings(UUID uuid) {
        return cache.computeIfAbsent(uuid, id -> MusicModels.PlayerMusicSettings.defaults(id, defaultNowPlayingMode));
    }

    public void updateSettings(MusicModels.PlayerMusicSettings settings) {
        if (settings == null) return;
        cache.put(settings.playerUuid(), settings);
        if (dbReady && plugin != null && plugin.getDatabaseManager() != null && plugin.getDatabaseManager().isAvailable()) {
            persistToDbAsync(plugin.getDatabaseManager(), settings);
        } else {
            saveToYaml();
        }
    }

    public void flush() {
        if (!dbReady) {
            saveToYaml();
        }
    }

    public void shutdown() {
        flush();
        cache.clear();
        dbReady = false;
    }

    private void loadAllFromDb(DatabaseManager db) {
        String t = db.table(TABLE);
        db.withConnection(conn -> {
            String sql = "SELECT `player_uuid`, `muted`, `volume_percent`, `context_enabled`, `broadcast_enabled`, "
                    + "`repeat_mode`, `now_playing_mode`, `favorites_csv` FROM " + db.getDialect().quote(t);
            try (PreparedStatement ps = conn.prepareStatement(sql);
                 ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    try {
                        UUID uid = UUID.fromString(rs.getString(1));
                        boolean muted = rs.getInt(2) != 0;
                        int vol = rs.getInt(3);
                        boolean ctxOn = rs.getInt(4) != 0;
                        boolean bcOn = rs.getInt(5) != 0;
                        var repeat = MusicModels.RepeatMode.parse(rs.getString(6));
                        var npMode = MusicModels.NowPlayingMode.parse(rs.getString(7));
                        Set<String> favs = parseCsv(rs.getString(8));
                        cache.put(uid, new MusicModels.PlayerMusicSettings(uid, muted, vol, ctxOn, bcOn, repeat, npMode, favs));
                    } catch (IllegalArgumentException ignored) {
                    }
                }
            }
            return null;
        });
    }

    private void persistToDbAsync(DatabaseManager db, MusicModels.PlayerMusicSettings s) {
        String table = db.table(TABLE);
        String sql = (db.getDatabaseType() == DatabaseType.SQLITE)
                ? "INSERT INTO " + db.getDialect().quote(table)
                + " (`player_uuid`, `muted`, `volume_percent`, `context_enabled`, `broadcast_enabled`, `repeat_mode`, `now_playing_mode`, `favorites_csv`) "
                + "VALUES (?, ?, ?, ?, ?, ?, ?, ?) "
                + "ON CONFLICT(`player_uuid`) DO UPDATE SET `muted`=excluded.`muted`, `volume_percent`=excluded.`volume_percent`, "
                + "`context_enabled`=excluded.`context_enabled`, `broadcast_enabled`=excluded.`broadcast_enabled`, "
                + "`repeat_mode`=excluded.`repeat_mode`, `now_playing_mode`=excluded.`now_playing_mode`, `favorites_csv`=excluded.`favorites_csv`"
                : "INSERT INTO " + db.getDialect().quote(table)
                + " (`player_uuid`, `muted`, `volume_percent`, `context_enabled`, `broadcast_enabled`, `repeat_mode`, `now_playing_mode`, `favorites_csv`) "
                + "VALUES (?, ?, ?, ?, ?, ?, ?, ?) "
                + "ON DUPLICATE KEY UPDATE `muted`=VALUES(`muted`), `volume_percent`=VALUES(`volume_percent`), "
                + "`context_enabled`=VALUES(`context_enabled`), `broadcast_enabled`=VALUES(`broadcast_enabled`), "
                + "`repeat_mode`=VALUES(`repeat_mode`), `now_playing_mode`=VALUES(`now_playing_mode`), `favorites_csv`=VALUES(`favorites_csv`)";
        String favCsv = String.join(",", s.favorites());
        db.serializedTransactionVoidAsync("music-settings:" + s.playerUuid(), conn -> {
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, s.playerUuid().toString());
                ps.setInt(2, s.muted() ? 1 : 0);
                ps.setInt(3, s.volumePercent());
                ps.setInt(4, s.contextEnabled() ? 1 : 0);
                ps.setInt(5, s.broadcastEnabled() ? 1 : 0);
                ps.setString(6, s.repeatMode().name());
                ps.setString(7, s.nowPlayingMode().name());
                ps.setString(8, favCsv);
                ps.executeUpdate();
            }
        });
    }

    public void loadFromYaml() {
        cache.clear();
        if (yamlFallbackFile == null || !yamlFallbackFile.isFile()) {
            return;
        }
        YamlConfiguration yml = YamlConfiguration.loadConfiguration(yamlFallbackFile);
        ConfigurationSection players = yml.getConfigurationSection("players");
        if (players == null) return;
        for (String key : players.getKeys(false)) {
            try {
                UUID uid = UUID.fromString(key);
                ConfigurationSection sec = players.getConfigurationSection(key);
                if (sec == null) continue;
                cache.put(uid, new MusicModels.PlayerMusicSettings(
                        uid,
                        sec.getBoolean("muted", false),
                        sec.getInt("volume-percent", 100),
                        sec.getBoolean("context-enabled", true),
                        sec.getBoolean("broadcast-enabled", true),
                        MusicModels.RepeatMode.parse(sec.getString("repeat-mode", "REPEAT_LIST")),
                        MusicModels.NowPlayingMode.parse(sec.getString("now-playing-mode", "NONE")),
                        new LinkedHashSet<>(sec.getStringList("favorites"))
                ));
            } catch (IllegalArgumentException ignored) {
            }
        }
    }

    public void saveToYaml() {
        if (yamlFallbackFile == null) return;
        File parent = yamlFallbackFile.getParentFile();
        if (parent != null && !parent.exists()) {
            parent.mkdirs();
        }
        YamlConfiguration yml = new YamlConfiguration();
        for (Map.Entry<UUID, MusicModels.PlayerMusicSettings> e : cache.entrySet()) {
            String path = "players." + e.getKey();
            MusicModels.PlayerMusicSettings s = e.getValue();
            yml.set(path + ".muted", s.muted());
            yml.set(path + ".volume-percent", s.volumePercent());
            yml.set(path + ".context-enabled", s.contextEnabled());
            yml.set(path + ".broadcast-enabled", s.broadcastEnabled());
            yml.set(path + ".repeat-mode", s.repeatMode().name());
            yml.set(path + ".now-playing-mode", s.nowPlayingMode().name());
            yml.set(path + ".favorites", List.copyOf(s.favorites()));
        }
        try {
            yml.save(yamlFallbackFile);
        } catch (IOException ex) {
            if (plugin != null) {
                plugin.getLogger().log(Level.WARNING, "[Music] 寫入 YAML 偏好備援失敗", ex);
            }
        }
    }

    private static Set<String> parseCsv(@Nullable String csv) {
        Set<String> set = new LinkedHashSet<>();
        if (csv != null && !csv.isBlank()) {
            Arrays.stream(csv.split(","))
                    .map(String::trim)
                    .filter(s -> !s.isEmpty())
                    .forEach(set::add);
        }
        return set;
    }
}
