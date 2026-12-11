package com.kubryan.sfutilitybridge.database;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Objects;

/**
 * 模組化版本遷移介面。
 * 每個功能模組各自擁有獨立的 moduleId（例如 "xp_bank"、"land"、"waypoints"）與遞增 version（1, 2, 3...），
 * 彼此不衝突，可自由新增模組或升版資料表結構。
 */
public interface DatabaseMigration {

    /**
     * 模組識別碼（僅允許英數字與底線，例如 "core"、"land"）。
     */
    String moduleId();

    /**
     * 該模組內的遞增版本號（必須大於等於 1）。
     */
    int version();

    /**
     * 本次遷移的簡要說明，會記錄於 schema_migrations 追蹤表與啟動日誌。
     */
    String description();

    /**
     * 執行建表或結構變更邏輯。
     */
    void migrate(MigrationContext context) throws SQLException;

    /**
     * 提供給遷移腳本使用的安全上下文（自動帶入資料表前綴與資料庫方言）。
     */
    final class MigrationContext {

        private final Connection connection;
        private final SqlDialect dialect;
        private final String tablePrefix;

        public MigrationContext(Connection connection, SqlDialect dialect, String tablePrefix) {
            this.connection = Objects.requireNonNull(connection, "connection");
            this.dialect = Objects.requireNonNull(dialect, "dialect");
            this.tablePrefix = Objects.requireNonNull(tablePrefix, "tablePrefix");
        }

        public Connection connection() {
            return connection;
        }

        public SqlDialect dialect() {
            return dialect;
        }

        /**
         * 取得帶前綴且通過合法性驗證的完整資料表名稱。
         */
        public String table(String baseName) {
            String fullName = tablePrefix + baseName;
            SqlDialect.validateIdentifier(fullName);
            return fullName;
        }

        /**
         * 直接執行一筆 DDL / DML 語句（僅供受信任的程式碼遷移腳本使用）。
         */
        public void execute(String sql) throws SQLException {
            try (Statement stmt = connection.createStatement()) {
                stmt.execute(sql);
            }
        }
    }
}
