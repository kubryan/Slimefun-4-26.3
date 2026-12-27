package com.kubryan.sfutilitybridge.database;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import org.bukkit.Bukkit;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.logging.Level;

/**
 * SFUtilityBridge 共用資料庫管理器：
 * <ul>
 *   <li>統一管理 database.yml 讀取、連線供應（SQLite / MySQL / MariaDB）與生命週期。</li>
 *   <li>透過獨立工作執行緒池提供非同步查詢、更新、批次寫入與交易，避免阻塞主執行緒。</li>
 *   <li>透過模組化版本遷移（schema_migrations）讓新功能可無痛註冊與升版資料表。</li>
 *   <li>當資料庫停用或連線失敗時優雅降級，不影響插件啟動與既有 YAML / PDC 模組。</li>
 * </ul>
 */
public final class DatabaseManager {

    private static final long SHUTDOWN_AWAIT_SECONDS = 10L;
    private static final long ERROR_LOG_COOLDOWN_MS = 60_000L;

    private final SFUtilityBridge plugin;
    private final MigrationRunner migrationRunner;
    private final List<DatabaseMigration> registeredMigrations = new CopyOnWriteArrayList<>();
    private final Map<String, CompletableFuture<Void>> moduleWriteQueues = new ConcurrentHashMap<>();
    private final Map<String, Long> lastErrorLogMs = new ConcurrentHashMap<>();

    private volatile DatabaseConfig config;
    private volatile DatabaseProvider provider;
    private volatile ExecutorService executor;

    public DatabaseManager(SFUtilityBridge plugin) {
        this.plugin = Objects.requireNonNull(plugin, "plugin");
        this.migrationRunner = new MigrationRunner(plugin);
        initializeInternal();
    }

    /**
     * 重新載入 database.yml 並重建連線供應器與工作執行緒池，同時補跑所有已註冊的模組遷移。
     */
    public synchronized void reload() {
        shutdownResources();
        initializeInternal();
    }

    /**
     * 關服第一階段呼叫：先停止接收新的非同步寫入並等待佇列中的舊任務全數執行完畢，
     * 同時保持底層連線池開啟，讓各模組隨後可於主執行緒安全執行最終同步落盤，避免舊快照回蓋新資料。
     */
    public synchronized void drainAsyncTasks() {
        // 先等待所有已鏈結的 moduleWriteQueues（thenCompose 佇列）完整執行完畢，避免關閉 executor 後靜默丟棄後續寫入
        List<CompletableFuture<Void>> pendingChains = new ArrayList<>(moduleWriteQueues.values());
        if (!pendingChains.isEmpty()) {
            try {
                CompletableFuture.allOf(pendingChains.toArray(new CompletableFuture[0]))
                        .get(SHUTDOWN_AWAIT_SECONDS, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } catch (Exception ex) {
                plugin.getLogger().warning("等待資料庫序列化寫入佇列完成時發生異常：" + ex.getMessage());
            }
        }

        ExecutorService exec = this.executor;
        this.executor = null;
        if (exec != null) {
            exec.shutdown();
            try {
                if (!exec.awaitTermination(SHUTDOWN_AWAIT_SECONDS, TimeUnit.SECONDS)) {
                    plugin.getLogger().warning("資料庫非同步工作於 " + SHUTDOWN_AWAIT_SECONDS + " 秒內尚未全部結束，強制中止殘留任務。");
                    exec.shutdownNow();
                }
            } catch (InterruptedException e) {
                exec.shutdownNow();
                Thread.currentThread().interrupt();
            }
        }
        moduleWriteQueues.clear();
    }

    /**
     * 伺服器關閉或插件停用時呼叫：先等待進行中的非同步寫入完成，再關閉資料庫連線池。
     */
    public synchronized void shutdown() {
        shutdownResources();
    }

    private synchronized void initializeInternal() {
        DatabaseConfig loaded = DatabaseConfig.load(plugin);
        this.config = loaded;

        if (!loaded.enabled()) {
            plugin.getLogger().info("資料庫基底已於 database.yml 設為停用（enabled: false），相關模組將維持降級模式。");
            return;
        }

        DatabaseProvider newProvider;
        try {
            newProvider = new HikariDatabaseProvider(plugin, loaded);
            newProvider.initialize();
        } catch (LinkageError | Exception ex) {
            plugin.getLogger().log(
                    Level.SEVERE,
                    "初始化資料庫連線失敗 [" + loaded.describeSafely() + "]，已降級為停用模式（不影響既有 YAML/PDC 功能）: "
                            + ex.getMessage(),
                    ex
            );
            return;
        }

        try {
            int applied = migrationRunner.applyAll(newProvider, loaded.tablePrefix(), registeredMigrations);
            this.provider = newProvider;
            this.executor = createExecutor(loaded.asyncThreads());
            plugin.getLogger().info("資料庫基底已就緒：" + loaded.describeSafely()
                    + (applied > 0 ? "（本次套用 " + applied + " 項遷移）" : ""));
        } catch (SQLException | RuntimeException ex) {
            plugin.getLogger().log(
                    Level.SEVERE,
                    "執行資料庫初始化遷移失敗 [" + loaded.describeSafely() + "]，已關閉連線並降級為停用模式。",
                    ex
            );
            newProvider.shutdown();
        }
    }

    private void shutdownResources() {
        drainAsyncTasks();

        DatabaseProvider prov = this.provider;
        this.provider = null;
        if (prov != null) {
            prov.shutdown();
        }
    }

    private ExecutorService createExecutor(int threads) {
        AtomicInteger counter = new AtomicInteger(1);
        ThreadFactory factory = runnable -> {
            Thread thread = new Thread(runnable, "SFUB-DB-Worker-" + counter.getAndIncrement());
            thread.setDaemon(true);
            return thread;
        };
        return Executors.newFixedThreadPool(Math.max(1, threads), factory);
    }

    // =========================================================================
    // 狀態與設定查詢
    // =========================================================================

    public boolean isAvailable() {
        DatabaseProvider prov = this.provider;
        return prov != null && prov.isAvailable();
    }

    public boolean isAsyncAvailable() {
        DatabaseProvider prov = this.provider;
        ExecutorService exec = this.executor;
        return prov != null && prov.isAvailable() && exec != null && !exec.isShutdown();
    }

    public DatabaseConfig getConfig() {
        return config;
    }

    public DatabaseType getDatabaseType() {
        DatabaseConfig cfg = this.config;
        return cfg != null ? cfg.type() : DatabaseType.SQLITE;
    }

    public SqlDialect getDialect() {
        DatabaseProvider prov = this.provider;
        if (prov != null) {
            return prov.getDialect();
        }
        return SqlDialect.forType(getDatabaseType());
    }

    /**
     * 取得加上統一前綴並驗證過安全性的資料表名稱。
     */
    public String table(String baseName) {
        String prefix = (config != null) ? config.tablePrefix() : "sfub_";
        String full = prefix + baseName;
        SqlDialect.validateIdentifier(full);
        return full;
    }

    // =========================================================================
    // 模組遷移註冊
    // =========================================================================

    public void registerMigration(DatabaseMigration migration) {
        registerMigrations(List.of(migration));
    }

    /**
     * 註冊模組遷移；若資料庫目前已在運行中，會立即套用尚未執行過的遷移。
     */
    public synchronized void registerMigrations(Collection<DatabaseMigration> migrations) {
        if (migrations == null || migrations.isEmpty()) {
            return;
        }
        List<DatabaseMigration> newlyAdded = new ArrayList<>();
        for (DatabaseMigration migration : migrations) {
            Objects.requireNonNull(migration, "migration");
            SqlDialect.validateIdentifier(migration.moduleId());
            if (migration.version() < 1) {
                throw new IllegalArgumentException(
                        "資料庫遷移版本號必須 >= 1: " + migration.moduleId() + " v" + migration.version()
                );
            }
            boolean duplicate = registeredMigrations.stream().anyMatch(existing ->
                    existing.moduleId().equals(migration.moduleId()) && existing.version() == migration.version()
            );
            if (!duplicate) {
                registeredMigrations.add(migration);
                newlyAdded.add(migration);
            }
        }

        if (!newlyAdded.isEmpty() && isAvailable()) {
            try {
                migrationRunner.applyAll(provider, config.tablePrefix(), registeredMigrations);
            } catch (SQLException | RuntimeException ex) {
                plugin.getLogger().log(Level.SEVERE, "註冊模組遷移後套用資料表結構失敗", ex);
                throw (ex instanceof DatabaseException dbEx)
                        ? dbEx
                        : new DatabaseException("套用模組遷移失敗", ex);
            }
        }
    }

    // =========================================================================
    // 核心連線與交易執行（同步與非同步）
    // =========================================================================

    public <T> T withConnection(SqlFunction<Connection, T> work) {
        Objects.requireNonNull(work, "work");
        DatabaseProvider prov = requireProvider();
        try (Connection conn = prov.getConnection()) {
            return work.apply(conn);
        } catch (SQLException ex) {
            throw new DatabaseException("執行資料庫操作時發生 SQL 錯誤", ex);
        }
    }

    public <T> T inTransaction(SqlFunction<Connection, T> work) {
        Objects.requireNonNull(work, "work");
        DatabaseProvider prov = requireProvider();
        try (Connection conn = prov.getConnection()) {
            boolean previousAutoCommit = conn.getAutoCommit();
            conn.setAutoCommit(false);
            try {
                T result = work.apply(conn);
                conn.commit();
                return result;
            } catch (SQLException | RuntimeException ex) {
                try {
                    if (!conn.getAutoCommit()) {
                        conn.rollback();
                    }
                } catch (SQLException rollbackEx) {
                    plugin.getLogger().log(Level.WARNING, "交易回滾失敗", rollbackEx);
                }
                if (ex instanceof DatabaseException dbEx) {
                    throw dbEx;
                }
                throw new DatabaseException("執行資料庫交易失敗，已嘗試回滾", ex);
            } finally {
                try {
                    conn.setAutoCommit(previousAutoCommit);
                } catch (SQLException ignored) {
                }
            }
        } catch (SQLException ex) {
            throw new DatabaseException("開啟資料庫交易連線失敗", ex);
        }
    }

    public <T> CompletableFuture<T> supplyAsync(SqlFunction<Connection, T> work) {
        Objects.requireNonNull(work, "work");
        ExecutorService exec = this.executor;
        if (!isAvailable() || exec == null || exec.isShutdown()) {
            return CompletableFuture.failedFuture(new DatabaseException("資料庫目前不可用。"));
        }
        try {
            return CompletableFuture.supplyAsync(() -> withConnection(work), exec);
        } catch (RejectedExecutionException ex) {
            return CompletableFuture.failedFuture(new DatabaseException("資料庫執行緒池已關閉，無法排程非同步查詢。", ex));
        }
    }

    public CompletableFuture<Void> runAsync(SqlConsumer<Connection> work) {
        Objects.requireNonNull(work, "work");
        return supplyAsync(conn -> {
            work.accept(conn);
            return null;
        });
    }

    public <T> CompletableFuture<T> transactionAsync(SqlFunction<Connection, T> work) {
        Objects.requireNonNull(work, "work");
        ExecutorService exec = this.executor;
        if (!isAvailable() || exec == null || exec.isShutdown()) {
            return CompletableFuture.failedFuture(new DatabaseException("資料庫目前不可用。"));
        }
        try {
            return CompletableFuture.supplyAsync(() -> inTransaction(work), exec);
        } catch (RejectedExecutionException ex) {
            return CompletableFuture.failedFuture(new DatabaseException("資料庫執行緒池已關閉，無法排程非同步交易。", ex));
        }
    }

    public CompletableFuture<Void> transactionVoidAsync(SqlConsumer<Connection> work) {
        Objects.requireNonNull(work, "work");
        return transactionAsync(conn -> {
            work.accept(conn);
            return null;
        });
    }

    /**
     * 依模組鍵序列化排程非同步交易：確保同一模組（尤其是全表 DELETE + INSERT 的批次存檔）
     * 在 MySQL / MariaDB 多執行緒環境下絕不併發互鎖或亂序覆蓋，並自動紀錄失敗日誌。
     */
    public CompletableFuture<Void> serializedTransactionVoidAsync(String moduleKey, SqlConsumer<Connection> work) {
        Objects.requireNonNull(moduleKey, "moduleKey");
        Objects.requireNonNull(work, "work");
        if (!isAsyncAvailable()) {
            return CompletableFuture.failedFuture(new DatabaseException("資料庫非同步執行緒目前不可用 [" + moduleKey + "]。"));
        }
        CompletableFuture<Void> chained = moduleWriteQueues.compute(moduleKey, (key, prev) -> {
            CompletableFuture<Void> base = (prev != null)
                    ? prev.exceptionally(ex -> null)
                    : CompletableFuture.completedFuture(null);
            return base.thenCompose(ignored -> transactionVoidAsync(work))
                    .whenComplete((v, err) -> {
                        if (err != null) {
                            long now = System.currentTimeMillis();
                            Long prevLog = lastErrorLogMs.get(moduleKey);
                            if (prevLog == null || (now - prevLog) >= ERROR_LOG_COOLDOWN_MS) {
                                lastErrorLogMs.put(moduleKey, now);
                                plugin.getLogger().log(Level.WARNING, "非同步資料庫交易失敗 [" + moduleKey + "]（同模組錯誤每 60 秒最多記錄一次）", err);
                            }
                        }
                    });
        });
        if (chained != null) {
            chained.whenComplete((v, err) -> moduleWriteQueues.remove(moduleKey, chained));
        }
        return (chained != null) ? chained : CompletableFuture.completedFuture(null);
    }

    // =========================================================================
    // 高階參數化查詢／寫入輔助（強制 PreparedStatement 防注入）
    // =========================================================================

    public <T> CompletableFuture<Optional<T>> queryOneAsync(
            String sql,
            StatementBinder binder,
            RowMapper<T> mapper
    ) {
        Objects.requireNonNull(sql, "sql");
        Objects.requireNonNull(mapper, "mapper");
        StatementBinder safeBinder = (binder != null) ? binder : StatementBinder.NONE;
        return supplyAsync(conn -> {
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                safeBinder.bind(ps);
                try (ResultSet rs = ps.executeQuery()) {
                    if (!rs.next()) {
                        return Optional.empty();
                    }
                    return Optional.ofNullable(mapper.map(rs));
                }
            }
        });
    }

    public <T> CompletableFuture<List<T>> queryListAsync(
            String sql,
            StatementBinder binder,
            RowMapper<T> mapper
    ) {
        Objects.requireNonNull(sql, "sql");
        Objects.requireNonNull(mapper, "mapper");
        StatementBinder safeBinder = (binder != null) ? binder : StatementBinder.NONE;
        return supplyAsync(conn -> {
            List<T> list = new ArrayList<>();
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                safeBinder.bind(ps);
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        list.add(mapper.map(rs));
                    }
                }
            }
            return list;
        });
    }

    public CompletableFuture<Integer> updateAsync(String sql, StatementBinder binder) {
        Objects.requireNonNull(sql, "sql");
        StatementBinder safeBinder = (binder != null) ? binder : StatementBinder.NONE;
        return supplyAsync(conn -> {
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                safeBinder.bind(ps);
                return ps.executeUpdate();
            }
        });
    }

    public CompletableFuture<int[]> batchUpdateAsync(String sql, List<StatementBinder> binders) {
        Objects.requireNonNull(sql, "sql");
        if (binders == null || binders.isEmpty()) {
            return CompletableFuture.completedFuture(new int[0]);
        }
        List<StatementBinder> snapshot = List.copyOf(binders);
        return transactionAsync(conn -> {
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                for (StatementBinder binder : snapshot) {
                    if (binder != null) {
                        binder.bind(ps);
                    }
                    ps.addBatch();
                }
                return ps.executeBatch();
            }
        });
    }

    public CompletableFuture<Boolean> pingAsync() {
        ExecutorService exec = this.executor;
        DatabaseProvider prov = this.provider;
        if (!isAvailable() || exec == null || exec.isShutdown() || prov == null) {
            return CompletableFuture.completedFuture(false);
        }
        try {
            return CompletableFuture.supplyAsync(prov::ping, exec);
        } catch (RejectedExecutionException ex) {
            return CompletableFuture.completedFuture(false);
        }
    }

    /**
     * 將非同步查詢結果安全切回 Bukkit 主執行緒完成，避免在資料庫執行緒操作玩家、世界或 GUI。
     */
    public <T> CompletableFuture<T> completeOnMainThread(CompletableFuture<T> source) {
        Objects.requireNonNull(source, "source");
        CompletableFuture<T> mainFuture = new CompletableFuture<>();
        source.whenComplete((value, throwable) -> {
            Runnable deliver = () -> {
                if (throwable != null) {
                    mainFuture.completeExceptionally(throwable);
                } else {
                    mainFuture.complete(value);
                }
            };
            if (Bukkit.isPrimaryThread() || !plugin.isEnabled()) {
                deliver.run();
            } else {
                Bukkit.getScheduler().runTask(plugin, deliver);
            }
        });
        return mainFuture;
    }

    private DatabaseProvider requireProvider() {
        DatabaseProvider prov = this.provider;
        if (prov == null || !prov.isAvailable()) {
            throw new DatabaseException("資料庫目前尚未啟用或無法連線。");
        }
        return prov;
    }
}
