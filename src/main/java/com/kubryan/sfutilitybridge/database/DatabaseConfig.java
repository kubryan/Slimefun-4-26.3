package com.kubryan.sfutilitybridge.database;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.logging.Level;
import java.util.regex.Pattern;

/**
 * 不可變資料庫設定物件，負責讀取、釋出與自動補齊 plugins/SFUtilityBridge/database.yml。
 * 絕不於 toString() 或日誌輸出資料庫密碼。
 */
public record DatabaseConfig(
        boolean enabled,
        DatabaseType type,
        String tablePrefix,
        String sqliteFile,
        boolean sqliteWalMode,
        int sqliteBusyTimeoutMs,
        String host,
        int port,
        String database,
        String username,
        String password,
        boolean useSsl,
        Map<String, String> properties,
        int maximumPoolSize,
        int minimumIdle,
        long connectionTimeoutMs,
        long idleTimeoutMs,
        long maxLifetimeMs,
        long keepaliveTimeMs,
        int asyncThreads
) {

    public static final String FILE_NAME = "system/database.yml";
    private static final Pattern SAFE_PREFIX_PATTERN = Pattern.compile("^[a-zA-Z0-9_]{0,24}$");

    public static DatabaseConfig load(SFUtilityBridge plugin) {
        if (!plugin.getDataFolder().exists()) {
            plugin.getDataFolder().mkdirs();
        }

        File file = new File(plugin.getDataFolder(), FILE_NAME);
        if (!file.exists()) {
            if (plugin.getResource(FILE_NAME) != null) {
                plugin.saveResource(FILE_NAME, false);
            } else {
                try {
                    file.createNewFile();
                } catch (IOException e) {
                    plugin.getLogger().log(Level.WARNING, "建立預設 " + FILE_NAME + " 失敗", e);
                }
            }
        }

        YamlConfiguration cfg = YamlConfiguration.loadConfiguration(file);
        mergeDefaults(plugin, file, cfg);

        boolean enabled = cfg.getBoolean("enabled", true);
        DatabaseType type = DatabaseType.fromString(cfg.getString("type", "SQLITE"));

        String rawPrefix = cfg.getString("table-prefix", "sfub_");
        String tablePrefix = sanitizePrefix(plugin, rawPrefix);

        String rawSqliteFile = cfg.getString("sqlite.file", "data.db");
        String sqliteFile = sanitizeSqliteFile(plugin, rawSqliteFile);
        boolean sqliteWalMode = cfg.getBoolean("sqlite.wal-mode", true);
        int sqliteBusyTimeoutMs = Math.clamp(cfg.getInt("sqlite.busy-timeout-ms", 5000), 1000, 60000);

        String host = cfg.getString("mysql.host", "127.0.0.1").trim();
        if (host.isEmpty()) {
            host = "127.0.0.1";
        }
        int port = Math.clamp(cfg.getInt("mysql.port", 3306), 1, 65535);
        String database = cfg.getString("mysql.database", "sfutilitybridge").trim();
        if (database.isEmpty()) {
            database = "sfutilitybridge";
        }
        String username = cfg.getString("mysql.username", "root");
        String password = cfg.getString("mysql.password", "");
        boolean useSsl = cfg.getBoolean("mysql.use-ssl", false);

        Map<String, String> props = new LinkedHashMap<>();
        ConfigurationSection propSection = cfg.getConfigurationSection("mysql.properties");
        if (propSection != null) {
            for (String key : propSection.getKeys(false)) {
                Object val = propSection.get(key);
                if (val != null) {
                    props.put(key, String.valueOf(val));
                }
            }
        }

        int maxPool = Math.clamp(cfg.getInt("pool.maximum-pool-size", 8), 1, 64);
        int minIdle = Math.clamp(cfg.getInt("pool.minimum-idle", 2), 1, maxPool);
        long connTimeout = Math.max(1000L, cfg.getLong("pool.connection-timeout-ms", 10000L));
        long idleTimeout = Math.max(10000L, cfg.getLong("pool.idle-timeout-ms", 600000L));
        long maxLifetime = Math.max(30000L, cfg.getLong("pool.max-lifetime-ms", 1800000L));
        long keepalive = Math.max(0L, cfg.getLong("pool.keepalive-time-ms", 0L));
        int asyncThreads = type.isEmbedded()
                ? 1
                : Math.clamp(cfg.getInt("pool.async-threads", 4), 1, 16);

        return new DatabaseConfig(
                enabled,
                type,
                tablePrefix,
                sqliteFile,
                sqliteWalMode,
                sqliteBusyTimeoutMs,
                host,
                port,
                database,
                username != null ? username : "",
                password != null ? password : "",
                useSsl,
                Collections.unmodifiableMap(props),
                maxPool,
                minIdle,
                connTimeout,
                idleTimeout,
                maxLifetime,
                keepalive,
                asyncThreads
        );
    }

    public File resolveSqliteFile(SFUtilityBridge plugin) {
        Path baseDir = plugin.getDataFolder().toPath().toAbsolutePath().normalize();
        Path resolved = baseDir.resolve(sqliteFile).normalize();
        if (!resolved.startsWith(baseDir)) {
            return baseDir.resolve("data.db").toFile();
        }
        return resolved.toFile();
    }

    /**
     * 產生不含密碼的安全摘要字串，供啟動日誌輸出。
     */
    public String describeSafely() {
        if (type == DatabaseType.SQLITE) {
            return type.displayName() + " (" + sqliteFile + ", prefix=" + tablePrefix + ")";
        }
        return type.displayName() + " (" + host + ":" + port + "/" + database + ", prefix=" + tablePrefix + ")";
    }

    private static String sanitizePrefix(SFUtilityBridge plugin, String rawPrefix) {
        if (rawPrefix == null) {
            return "sfub_";
        }
        String trimmed = rawPrefix.trim();
        if (!SAFE_PREFIX_PATTERN.matcher(trimmed).matches()) {
            plugin.getLogger().warning("database.yml 的 table-prefix 格式不合法，已自動改用預設前綴 'sfub_'。");
            return "sfub_";
        }
        return trimmed;
    }

    private static String sanitizeSqliteFile(SFUtilityBridge plugin, String rawFile) {
        if (rawFile == null || rawFile.isBlank()) {
            return "data.db";
        }
        String normalized = rawFile.trim().replace('\\', '/');
        if (normalized.contains("..") || normalized.startsWith("/") || normalized.contains(":")) {
            plugin.getLogger().warning("database.yml 的 sqlite.file 不可包含上層目錄或絕對路徑，已改用 'data.db'。");
            return "data.db";
        }
        return normalized;
    }

    private static void mergeDefaults(SFUtilityBridge plugin, File targetFile, YamlConfiguration current) {
        try (InputStream stream = plugin.getResource(FILE_NAME)) {
            if (stream == null) {
                return;
            }
            YamlConfiguration defaults = YamlConfiguration.loadConfiguration(
                    new InputStreamReader(stream, StandardCharsets.UTF_8)
            );
            int added = 0;
            for (String key : defaults.getKeys(true)) {
                if (defaults.isConfigurationSection(key)) {
                    continue;
                }
                if (key.startsWith("mysql.properties.") && current.isConfigurationSection("mysql.properties")) {
                    continue;
                }
                if (!current.contains(key)) {
                    current.set(key, defaults.get(key));
                    added++;
                }
            }
            if (added > 0) {
                current.save(targetFile);
                plugin.getLogger().info("已自動補齊 " + added + " 項預設設定至 " + FILE_NAME + "。");
            }
        } catch (IOException e) {
            plugin.getLogger().warning("合併新版 " + FILE_NAME + " 設定時發生錯誤: " + e.getMessage());
        }
    }
}
