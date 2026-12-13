package com.kubryan.sfutilitybridge.database;

import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.*;

class MigrationRunnerTest {

    private static Connection nonClosingProxy(Connection real) {
        return (Connection) Proxy.newProxyInstance(
                Connection.class.getClassLoader(),
                new Class<?>[]{Connection.class},
                (proxy, method, args) -> {
                    if ("close".equals(method.getName())) {
                        return null;
                    }
                    return method.invoke(real, args);
                }
        );
    }

    @Test
    void appliesMigrationsInOrderAndRemainsIdempotentOnInMemorySqlite() throws Exception {
        try (Connection realConn = DriverManager.getConnection("jdbc:sqlite::memory:")) {
            DatabaseProvider provider = new DatabaseProvider() {
                @Override
                public void initialize() {}

                @Override
                public Connection getConnection() { return nonClosingProxy(realConn); }

                @Override
                public DatabaseType getType() { return DatabaseType.SQLITE; }

                @Override
                public SqlDialect getDialect() { return new SqlDialect.SqliteDialect(); }

                @Override
                public boolean isAvailable() { return true; }

                @Override
                public boolean ping() { return true; }

                @Override
                public void shutdown() {}
            };

            DatabaseMigration v1 = new DatabaseMigration() {
                @Override
                public String moduleId() { return "test_mod"; }
                @Override
                public int version() { return 1; }
                @Override
                public String description() { return "create test table"; }
                @Override
                public void migrate(MigrationContext context) throws SQLException {
                    context.execute("CREATE TABLE " + context.table("items") + " (id INT PRIMARY KEY, name TEXT)");
                }
            };
            DatabaseMigration v2 = new DatabaseMigration() {
                @Override
                public String moduleId() { return "test_mod"; }
                @Override
                public int version() { return 2; }
                @Override
                public String description() { return "add score column"; }
                @Override
                public void migrate(MigrationContext context) throws SQLException {
                    context.execute("ALTER TABLE " + context.table("items") + " ADD COLUMN score INT NOT NULL DEFAULT 0");
                }
            };

            MigrationRunner runner = new MigrationRunner(Logger.getLogger("MigrationRunnerTest"));
            // 故意亂序傳入 v2, v1，驗證會自動依版號排序執行
            int firstRun = runner.applyAll(provider, "sfu_", List.of(v2, v1));
            assertEquals(2, firstRun);

            // 重複執行必須冪等（0 筆新遷移）
            int secondRun = runner.applyAll(provider, "sfu_", List.of(v1, v2));
            assertEquals(0, secondRun);

            // 驗證欄位已實際存在且可寫入讀取
            try (PreparedStatement ins = realConn.prepareStatement("INSERT INTO sfu_items (id, name, score) VALUES (1, 'alpha', 99)")) {
                ins.executeUpdate();
            }
            try (PreparedStatement sel = realConn.prepareStatement("SELECT score FROM sfu_items WHERE id = 1");
                 ResultSet rs = sel.executeQuery()) {
                assertTrue(rs.next());
                assertEquals(99, rs.getInt(1));
            }
        }
    }
}
