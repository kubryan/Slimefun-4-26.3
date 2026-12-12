package com.kubryan.sfutilitybridge.database;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.sql.Connection;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.logging.Logger;

/**
 * 供各功能模組繼承的資料存取（Repository / DAO）基底類別。
 *
 * <p>擴充方式：
 * <ol>
 *   <li>繼承 {@code AbstractRepository} 並指定模組名稱（例如 {@code "xp_bank"}、{@code "land"}）。</li>
 *   <li>覆寫 {@link #defineMigrations()} 宣告版本化的建表／升版腳本。</li>
 *   <li>呼叫 {@link #initialize()} 註冊遷移，即可使用內建的非同步查詢、UPSERT 與交易輔助方法。</li>
 * </ol>
 */
public abstract class AbstractRepository {

    protected final DatabaseManager db;
    private final String moduleId;

    protected AbstractRepository(DatabaseManager db, String moduleId) {
        this.db = Objects.requireNonNull(db, "db");
        SqlDialect.validateIdentifier(moduleId);
        this.moduleId = moduleId;
    }

    public final String moduleId() {
        return moduleId;
    }

    /**
     * 註冊本 Repository 的所有版本遷移；若資料庫目前可用則會立即套用未執行的遷移。
     */
    public final void initialize() {
        List<DatabaseMigration> migrations = defineMigrations();
        if (migrations != null && !migrations.isEmpty()) {
            db.registerMigrations(migrations);
        }
    }

    /**
     * 子類別覆寫此方法以提供該模組的版本化遷移清單（version 從 1 開始遞增）。
     */
    protected List<DatabaseMigration> defineMigrations() {
        return List.of();
    }

    protected final boolean isDatabaseAvailable() {
        return db.isAvailable();
    }

    protected final SqlDialect dialect() {
        return db.getDialect();
    }

    protected final String table(String baseName) {
        return db.table(baseName);
    }

    protected final <T> CompletableFuture<Optional<T>> queryOneAsync(
            String sql,
            StatementBinder binder,
            RowMapper<T> mapper
    ) {
        return db.queryOneAsync(sql, binder, mapper);
    }

    protected final <T> CompletableFuture<List<T>> queryListAsync(
            String sql,
            StatementBinder binder,
            RowMapper<T> mapper
    ) {
        return db.queryListAsync(sql, binder, mapper);
    }

    protected final CompletableFuture<Integer> updateAsync(String sql, StatementBinder binder) {
        return db.updateAsync(sql, binder);
    }

    protected final CompletableFuture<int[]> batchUpdateAsync(String sql, List<StatementBinder> binders) {
        return db.batchUpdateAsync(sql, binders);
    }

    /**
     * 依目前資料庫方言（SQLite / MySQL / MariaDB）自動組裝並執行跨資料庫 UPSERT。
     */
    protected final CompletableFuture<Integer> upsertAsync(
            String baseTableName,
            List<String> keyColumns,
            List<String> valueColumns,
            StatementBinder binder
    ) {
        String sql = dialect().upsertSql(table(baseTableName), keyColumns, valueColumns);
        return db.updateAsync(sql, binder);
    }

    protected final <T> CompletableFuture<T> transactionAsync(SqlFunction<Connection, T> work) {
        return db.transactionAsync(work);
    }

    protected final CompletableFuture<Void> transactionVoidAsync(SqlConsumer<Connection> work) {
        return db.transactionVoidAsync(work);
    }

    /**
     * 依本 Repository 的 {@code moduleId} 序列化非同步交易，避免多執行緒全表更新產生死鎖或亂序覆蓋。
     */
    protected final CompletableFuture<Void> serializedTransactionVoidAsync(SqlConsumer<Connection> work) {
        return db.serializedTransactionVoidAsync(moduleId, work);
    }

    protected final <T> CompletableFuture<T> completeOnMainThread(CompletableFuture<T> future) {
        return db.completeOnMainThread(future);
    }

    /**
     * 舊 YAML 檔案匯入資料庫完成後，將原檔案重新命名為 {@code .migrated} 備份，避免重複匯入。
     */
    public static void archiveMigratedFile(File file, Logger logger) {
        if (file == null || !file.exists()) {
            return;
        }
        File target = new File(file.getParentFile(), file.getName() + ".migrated");
        if (target.exists()) {
            target = new File(file.getParentFile(), file.getName() + ".migrated." + System.currentTimeMillis());
        }
        try {
            Files.move(file.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING);
            if (logger != null) {
                logger.info("已將舊資料檔 " + file.getName() + " 遷移至資料庫並備份為 " + target.getName());
            }
        } catch (Exception ex) {
            if (logger != null) {
                logger.warning("已遷移 " + file.getName() + " 至資料庫，但備份改名失敗: " + ex.getMessage());
            }
        }
    }
}
