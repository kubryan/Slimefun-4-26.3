package com.kubryan.sfutilitybridge.database;

import java.util.Locale;

/**
 * 支援的關聯式資料庫後端類型。
 */
public enum DatabaseType {

    SQLITE("SQLite", "org.sqlite.JDBC", true),
    MYSQL("MySQL", "com.mysql.cj.jdbc.Driver", false),
    MARIADB("MariaDB", "org.mariadb.jdbc.Driver", false);

    private final String displayName;
    private final String driverClassName;
    private final boolean embedded;

    DatabaseType(String displayName, String driverClassName, boolean embedded) {
        this.displayName = displayName;
        this.driverClassName = driverClassName;
        this.embedded = embedded;
    }

    public String displayName() {
        return displayName;
    }

    public String driverClassName() {
        return driverClassName;
    }

    public boolean isEmbedded() {
        return embedded;
    }

    public static DatabaseType fromString(String raw) {
        if (raw == null || raw.isBlank()) {
            return SQLITE;
        }
        return switch (raw.trim().toUpperCase(Locale.ROOT)) {
            case "MYSQL" -> MYSQL;
            case "MARIADB", "MARIA" -> MARIADB;
            default -> SQLITE;
        };
    }
}
