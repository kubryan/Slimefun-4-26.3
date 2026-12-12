package com.kubryan.sfutilitybridge.database;

import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * 封裝 SQLite、MySQL 與 MariaDB 之間的 SQL 語法差異，讓各模組 Repository 無需重複寫條件分支。
 */
public sealed interface SqlDialect permits SqlDialect.SqliteDialect, SqlDialect.MySqlDialect {

    Pattern SAFE_IDENTIFIER = Pattern.compile("^[a-zA-Z_][a-zA-Z0-9_]{0,63}$");

    DatabaseType type();

    /**
     * 自增主鍵欄位宣告片段（不含欄位名稱）。
     */
    String autoIncrementPrimaryKey();

    /**
     * CREATE TABLE 結尾語句（例如 MySQL/MariaDB 的 InnoDB + utf8mb4 宣告）。
     */
    String tableOptions();

    /**
     * 適合儲存較大序列化文本（如背包快照、領地權限、任務進度）的欄位型別。
     */
    default String longTextType() {
        return type() == DatabaseType.SQLITE ? "TEXT" : "MEDIUMTEXT";
    }

    /**
     * 預設時間戳記宣告。
     */
    default String currentTimestampDefault() {
        return "CURRENT_TIMESTAMP";
    }

    /**
     * 驗證並安全引用資料表或欄位名稱，防止動態表名拼接導致注入風險。
     */
    default String quote(String identifier) {
        validateIdentifier(identifier);
        return "`" + identifier + "`";
    }

    /**
     * 產生跨 SQLite / MySQL / MariaDB 的參數化 UPSERT SQL（所有值皆使用 ? 佔位符）。
     *
     * @param tableName    含前綴之完整資料表名
     * @param keyColumns   主鍵或唯一索引欄位（用於衝突判定，不會被覆寫）
     * @param valueColumns 衝突時需更新的非主鍵欄位
     */
    String upsertSql(String tableName, List<String> keyColumns, List<String> valueColumns);

    static void validateIdentifier(String identifier) {
        if (identifier == null || !SAFE_IDENTIFIER.matcher(identifier).matches()) {
            throw new IllegalArgumentException("不合法的 SQL 識別字: " + identifier);
        }
    }

    static SqlDialect forType(DatabaseType type) {
        return switch (type) {
            case SQLITE -> new SqliteDialect();
            case MYSQL -> new MySqlDialect(DatabaseType.MYSQL);
            case MARIADB -> new MySqlDialect(DatabaseType.MARIADB);
        };
    }

    final class SqliteDialect implements SqlDialect {

        @Override
        public DatabaseType type() {
            return DatabaseType.SQLITE;
        }

        @Override
        public String autoIncrementPrimaryKey() {
            return "INTEGER PRIMARY KEY AUTOINCREMENT";
        }

        @Override
        public String tableOptions() {
            return "";
        }

        @Override
        public String upsertSql(String tableName, List<String> keyColumns, List<String> valueColumns) {
            validateUpsertArgs(tableName, keyColumns, valueColumns);
            List<String> allCols = concat(keyColumns, valueColumns);
            String colList = allCols.stream().map(this::quote).collect(Collectors.joining(", "));
            String placeholders = allCols.stream().map(c -> "?").collect(Collectors.joining(", "));
            String conflictKeys = keyColumns.stream().map(this::quote).collect(Collectors.joining(", "));

            if (valueColumns.isEmpty()) {
                return "INSERT INTO " + quote(tableName)
                        + " (" + colList + ") VALUES (" + placeholders + ")"
                        + " ON CONFLICT(" + conflictKeys + ") DO NOTHING";
            }

            String updates = valueColumns.stream()
                    .map(c -> quote(c) + " = excluded." + quote(c))
                    .collect(Collectors.joining(", "));
            return "INSERT INTO " + quote(tableName)
                    + " (" + colList + ") VALUES (" + placeholders + ")"
                    + " ON CONFLICT(" + conflictKeys + ") DO UPDATE SET " + updates;
        }
    }

    final class MySqlDialect implements SqlDialect {

        private final DatabaseType type;

        public MySqlDialect(DatabaseType type) {
            this.type = type;
        }

        @Override
        public DatabaseType type() {
            return type;
        }

        @Override
        public String autoIncrementPrimaryKey() {
            return "BIGINT AUTO_INCREMENT PRIMARY KEY";
        }

        @Override
        public String tableOptions() {
            return " ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci";
        }

        @Override
        public String upsertSql(String tableName, List<String> keyColumns, List<String> valueColumns) {
            validateUpsertArgs(tableName, keyColumns, valueColumns);
            List<String> allCols = concat(keyColumns, valueColumns);
            String colList = allCols.stream().map(this::quote).collect(Collectors.joining(", "));
            String placeholders = allCols.stream().map(c -> "?").collect(Collectors.joining(", "));

            if (valueColumns.isEmpty()) {
                return "INSERT IGNORE INTO " + quote(tableName)
                        + " (" + colList + ") VALUES (" + placeholders + ")";
            }

            String updates = valueColumns.stream()
                    .map(c -> quote(c) + " = VALUES(" + quote(c) + ")")
                    .collect(Collectors.joining(", "));
            return "INSERT INTO " + quote(tableName)
                    + " (" + colList + ") VALUES (" + placeholders + ")"
                    + " ON DUPLICATE KEY UPDATE " + updates;
        }
    }

    private static void validateUpsertArgs(String tableName, List<String> keyColumns, List<String> valueColumns) {
        validateIdentifier(tableName);
        if (keyColumns == null || keyColumns.isEmpty()) {
            throw new IllegalArgumentException("UPSERT 至少需要一個主鍵或唯一鍵欄位。");
        }
        keyColumns.forEach(SqlDialect::validateIdentifier);
        if (valueColumns != null) {
            valueColumns.forEach(SqlDialect::validateIdentifier);
        }
    }

    private static List<String> concat(List<String> a, List<String> b) {
        if (b == null || b.isEmpty()) {
            return List.copyOf(a);
        }
        java.util.ArrayList<String> merged = new java.util.ArrayList<>(a.size() + b.size());
        merged.addAll(a);
        merged.addAll(b);
        return merged;
    }
}
