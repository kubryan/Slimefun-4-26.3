package com.kubryan.sfutilitybridge.database;

import com.kubryan.sfutilitybridge.SFUtilityBridge;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.logging.Level;

/**
 * 負責建立 schema_migrations 追蹤表，並依 (module_id, version) 順序安全套用尚未執行的遷移。
 */
final class MigrationRunner {

    private static final String MIGRATIONS_BASE_TABLE = "schema_migrations";

    private final java.util.logging.Logger logger;

    MigrationRunner(SFUtilityBridge plugin) {
        this(Objects.requireNonNull(plugin, "plugin").getLogger());
    }

    MigrationRunner(java.util.logging.Logger logger) {
        this.logger = Objects.requireNonNull(logger, "logger");
    }

    /**
     * 確保追蹤表存在，並套用清單中所有尚未執行過的遷移。
     */
    synchronized int applyAll(
            DatabaseProvider provider,
            String tablePrefix,
            Collection<DatabaseMigration> migrations
    ) throws SQLException {
        Objects.requireNonNull(provider, "provider");
        SqlDialect dialect = provider.getDialect();
        String migrationsTable = tablePrefix + MIGRATIONS_BASE_TABLE;
        SqlDialect.validateIdentifier(migrationsTable);

        List<DatabaseMigration> ordered = validateAndSort(migrations);

        try (Connection conn = provider.getConnection()) {
            ensureMigrationsTable(conn, dialect, migrationsTable);
            if (ordered.isEmpty()) {
                return 0;
            }

            Map<String, Set<Integer>> applied = loadAppliedVersions(conn, dialect, migrationsTable);
            int appliedCount = 0;

            for (DatabaseMigration migration : ordered) {
                Set<Integer> moduleVersions = applied.getOrDefault(migration.moduleId(), Set.of());
                if (moduleVersions.contains(migration.version())) {
                    continue;
                }

                applySingle(conn, dialect, tablePrefix, migrationsTable, migration);
                applied.computeIfAbsent(migration.moduleId(), k -> new HashSet<>()).add(migration.version());
                appliedCount++;
            }

            return appliedCount;
        }
    }

    private void ensureMigrationsTable(Connection conn, SqlDialect dialect, String migrationsTable) throws SQLException {
        String sql = "CREATE TABLE IF NOT EXISTS " + dialect.quote(migrationsTable) + " ("
                + "`module_id` VARCHAR(64) NOT NULL, "
                + "`version` INT NOT NULL, "
                + "`description` VARCHAR(255) NOT NULL, "
                + "`applied_at` BIGINT NOT NULL, "
                + "PRIMARY KEY (`module_id`, `version`)"
                + ")" + dialect.tableOptions();
        try (Statement stmt = conn.createStatement()) {
            stmt.execute(sql);
        }
    }

    private Map<String, Set<Integer>> loadAppliedVersions(
            Connection conn,
            SqlDialect dialect,
            String migrationsTable
    ) throws SQLException {
        Map<String, Set<Integer>> result = new HashMap<>();
        String sql = "SELECT `module_id`, `version` FROM " + dialect.quote(migrationsTable);
        try (PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                String moduleId = rs.getString(1);
                int version = rs.getInt(2);
                result.computeIfAbsent(moduleId, k -> new HashSet<>()).add(version);
            }
        }
        return result;
    }

    private void applySingle(
            Connection conn,
            SqlDialect dialect,
            String tablePrefix,
            String migrationsTable,
            DatabaseMigration migration
    ) throws SQLException {
        boolean previousAutoCommit = conn.getAutoCommit();
        conn.setAutoCommit(false);
        try {
            DatabaseMigration.MigrationContext ctx =
                    new DatabaseMigration.MigrationContext(conn, dialect, tablePrefix);
            migration.migrate(ctx);

            String insertSql = "INSERT INTO " + dialect.quote(migrationsTable)
                    + " (`module_id`, `version`, `description`, `applied_at`) VALUES (?, ?, ?, ?)";
            try (PreparedStatement ps = conn.prepareStatement(insertSql)) {
                ps.setString(1, migration.moduleId());
                ps.setInt(2, migration.version());
                ps.setString(3, truncate(migration.description(), 255));
                ps.setLong(4, System.currentTimeMillis());
                ps.executeUpdate();
            }

            conn.commit();
            logger.info("已套用資料庫遷移 [" + migration.moduleId() + " v" + migration.version() + "]: "
                    + migration.description());
        } catch (SQLException | RuntimeException ex) {
            try {
                if (!conn.getAutoCommit()) {
                    conn.rollback();
                }
            } catch (SQLException rollbackEx) {
                logger.log(Level.WARNING, "資料庫遷移失敗後回滾交易發生例外", rollbackEx);
            }
            throw new DatabaseException(
                    "套用資料庫遷移失敗 [" + migration.moduleId() + " v" + migration.version() + "]",
                    ex
            );
        } finally {
            try {
                conn.setAutoCommit(previousAutoCommit);
            } catch (SQLException ignored) {
            }
        }
    }

    private static List<DatabaseMigration> validateAndSort(Collection<DatabaseMigration> migrations) {
        if (migrations == null || migrations.isEmpty()) {
            return List.of();
        }
        List<DatabaseMigration> list = new ArrayList<>(migrations.size());
        Set<String> seenKeys = new HashSet<>();

        for (DatabaseMigration m : migrations) {
            Objects.requireNonNull(m, "migration");
            SqlDialect.validateIdentifier(m.moduleId());
            if (m.version() < 1) {
                throw new IllegalArgumentException(
                        "資料庫遷移版本號必須 >= 1: " + m.moduleId() + " v" + m.version()
                );
            }
            String uniqueKey = m.moduleId() + "#" + m.version();
            if (!seenKeys.add(uniqueKey)) {
                throw new IllegalArgumentException("偵測到重複的資料庫遷移版本: " + uniqueKey);
            }
            list.add(m);
        }

        list.sort(Comparator
                .comparing(DatabaseMigration::moduleId)
                .thenComparingInt(DatabaseMigration::version));
        return list;
    }

    private static String truncate(String raw, int maxLen) {
        if (raw == null) {
            return "";
        }
        return raw.length() <= maxLen ? raw : raw.substring(0, maxLen);
    }
}
