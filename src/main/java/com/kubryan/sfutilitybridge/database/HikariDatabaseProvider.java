package com.kubryan.sfutilitybridge.database;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;

import java.io.File;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Map;
import java.util.Objects;

/**
 * 基於 HikariCP 的多後端連線供應實作（支援 SQLite、MySQL 與 MariaDB）。
 */
final class HikariDatabaseProvider implements DatabaseProvider {

    private final SFUtilityBridge plugin;
    private final DatabaseConfig config;
    private final SqlDialect dialect;
    private volatile HikariDataSource dataSource;

    HikariDatabaseProvider(SFUtilityBridge plugin, DatabaseConfig config) {
        this.plugin = Objects.requireNonNull(plugin, "plugin");
        this.config = Objects.requireNonNull(config, "config");
        this.dialect = SqlDialect.forType(config.type());
    }

    @Override
    public synchronized void initialize() throws SQLException {
        if (this.dataSource != null && !this.dataSource.isClosed()) {
            return;
        }

        // 顯式預先載入對應 JDBC 驅動，確保 Paper LibraryLoader 的 ClassLoader 可正確定位驅動類別
        try {
            Class.forName(config.type().driverClassName());
        } catch (ClassNotFoundException e) {
            throw new SQLException(
                    "找不到 " + config.type().displayName() + " JDBC 驅動 (" + config.type().driverClassName()
                            + ")，請確認伺服器可下載 plugin.yml 的 libraries 依賴。",
                    e
            );
        }

        HikariConfig hikari = buildHikariConfig();
        HikariDataSource created = new HikariDataSource(hikari);
        try {
            if (config.type() == DatabaseType.SQLITE) {
                applySqlitePragmas(created);
            }
            // 啟動階段即驗證連線可用性
            try (Connection testConn = created.getConnection()) {
                if (!testConn.isValid(3)) {
                    throw new SQLException("資料庫連線測試無效。");
                }
            }
            this.dataSource = created;
        } catch (SQLException | RuntimeException ex) {
            created.close();
            throw ex;
        }
    }

    private HikariConfig buildHikariConfig() {
        HikariConfig hikari = new HikariConfig();
        hikari.setPoolName("SFUtilityBridge-" + config.type().displayName());
        hikari.setDriverClassName(config.type().driverClassName());
        hikari.setConnectionTimeout(config.connectionTimeoutMs());
        hikari.setIdleTimeout(config.idleTimeoutMs());
        hikari.setMaxLifetime(config.maxLifetimeMs());
        if (config.keepaliveTimeMs() > 0L) {
            hikari.setKeepaliveTime(config.keepaliveTimeMs());
        }

        if (config.type() == DatabaseType.SQLITE) {
            File dbFile = config.resolveSqliteFile(plugin);
            File parent = dbFile.getParentFile();
            if (parent != null && !parent.exists()) {
                parent.mkdirs();
            }
            StringBuilder url = new StringBuilder("jdbc:sqlite:").append(dbFile.getAbsolutePath())
                    .append("?foreign_keys=on&busy_timeout=").append(config.sqliteBusyTimeoutMs());
            if (config.sqliteWalMode()) {
                url.append("&journal_mode=WAL&synchronous=NORMAL");
            }
            hikari.setJdbcUrl(url.toString());
            // SQLite 單一連線池可完全避免多執行緒同時寫入觸發 SQLITE_BUSY
            hikari.setMaximumPoolSize(1);
            hikari.setMinimumIdle(1);
            // 單一陳述式避免 sqlite-jdbc 忽略分號後指令；其餘 PRAGMA 由 URL 參數在每次重建連線時自動套用
            hikari.setConnectionInitSql("PRAGMA foreign_keys = ON;");
            return hikari;
        }

        String scheme = (config.type() == DatabaseType.MARIADB) ? "mariadb" : "mysql";
        hikari.setJdbcUrl("jdbc:" + scheme + "://" + config.host() + ":" + config.port() + "/" + config.database());
        hikari.setUsername(config.username());
        hikari.setPassword(config.password());
        hikari.setMaximumPoolSize(config.maximumPoolSize());
        hikari.setMinimumIdle(config.minimumIdle());

        if (config.type() == DatabaseType.MARIADB) {
            hikari.addDataSourceProperty("sslMode", config.useSsl() ? "trust" : "disable");
        } else {
            hikari.addDataSourceProperty("useSSL", String.valueOf(config.useSsl()));
        }

        for (Map.Entry<String, String> entry : config.properties().entrySet()) {
            String key = entry.getKey();
            String value = entry.getValue();
            // MySQL Connector/J 的 characterEncoding 要求標準 Java 字元集名稱（UTF-8 會自動對應 MySQL utf8mb4）
            if ("characterEncoding".equalsIgnoreCase(key) && value != null
                    && value.trim().equalsIgnoreCase("utf8mb4")) {
                value = "UTF-8";
                plugin.getLogger().info("偵測到 database.yml 的 characterEncoding=utf8mb4，已自動修正為 JDBC 標準值 UTF-8。");
            }
            hikari.addDataSourceProperty(key, value);
        }

        return hikari;
    }

    private void applySqlitePragmas(HikariDataSource ds) throws SQLException {
        try (Connection conn = ds.getConnection();
             Statement stmt = conn.createStatement()) {
            stmt.execute("PRAGMA foreign_keys = ON;");
            stmt.execute("PRAGMA busy_timeout = " + config.sqliteBusyTimeoutMs() + ";");
            stmt.execute("PRAGMA temp_store = MEMORY;");
            if (config.sqliteWalMode()) {
                stmt.execute("PRAGMA journal_mode = WAL;");
                stmt.execute("PRAGMA synchronous = NORMAL;");
                stmt.execute("PRAGMA journal_size_limit = 16777216;");
            }
        }
    }

    @Override
    public Connection getConnection() throws SQLException {
        HikariDataSource ds = this.dataSource;
        if (ds == null || ds.isClosed()) {
            throw new SQLException("資料庫連線池尚未初始化或已關閉。");
        }
        return ds.getConnection();
    }

    @Override
    public DatabaseType getType() {
        return config.type();
    }

    @Override
    public SqlDialect getDialect() {
        return dialect;
    }

    @Override
    public boolean isAvailable() {
        HikariDataSource ds = this.dataSource;
        return ds != null && !ds.isClosed();
    }

    @Override
    public boolean ping() {
        if (!isAvailable()) {
            return false;
        }
        try (Connection conn = getConnection()) {
            return conn.isValid(3);
        } catch (SQLException ignored) {
            return false;
        }
    }

    @Override
    public synchronized void shutdown() {
        HikariDataSource ds = this.dataSource;
        this.dataSource = null;
        if (ds != null && !ds.isClosed()) {
            ds.close();
        }
    }
}
