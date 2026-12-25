package com.kubryan.sfutilitybridge.portal;

import com.kubryan.sfutilitybridge.database.DatabaseMigration;
import com.kubryan.sfutilitybridge.database.DatabaseProvider;
import com.kubryan.sfutilitybridge.database.SqlDialect;
import com.kubryan.sfutilitybridge.portal.PortalModels.BindTransition;
import com.kubryan.sfutilitybridge.portal.PortalModels.OpResult;
import com.kubryan.sfutilitybridge.portal.PortalModels.PortalFrequency;
import com.kubryan.sfutilitybridge.portal.PortalModels.PortalNode;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.jetbrains.annotations.Nullable;

import java.io.File;
import java.io.IOException;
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
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * 科技傳送門網路資料層（支援 SQLite／MySQL 資料庫遷移與無 DB 時自動降級本地 YAML）。
 * <p>
 * <ul>
 *     <li>透過記憶體快取＋同步寫入確保跨未載入區塊也能即時查詢 {@code 1/2}／{@code 2/2} 狀態與權限。</li>
 *     <li>{@code PUBLIC} 頻率名稱全服唯一（不分大小寫）；{@code PRIVATE}／{@code TRUSTED} 以 {@code (owner_uuid, name)} 唯一。</li>
 *     <li>資料庫層使用可攜式 {@code UNIQUE (scope_key, name_key)} 與 {@code UNIQUE (world, x, y, z)}，相容 SQLite 與 MySQL。</li>
 * </ul>
 */
public final class PortalRepository {

    public static final String MIGRATION_MODULE_ID = "portal";
    public static final int MIGRATION_VERSION = 1;

    public static final String TABLE_FREQUENCIES = "portal_frequencies";
    public static final String TABLE_TRUSTED = "portal_trusted";
    public static final String TABLE_NODES = "portal_nodes";

    @FunctionalInterface
    public interface ConnectionExecutor {
        <T> T withConnection(SqlWork<T> work) throws SQLException;
    }

    @FunctionalInterface
    public interface SqlWork<T> {
        T apply(Connection conn) throws SQLException;
    }

    private final Logger logger;
    private final File yamlFallbackFile;

    @Nullable
    private ConnectionExecutor dbExecutor;
    @Nullable
    private SqlDialect dialect;
    private String tablePrefix = "sfub_";
    private boolean usingDatabase = false;

    // 執行期快取（由 synchronized 方法保護，避免多執行緒競態）
    private final Map<String, MutableFrequency> frequencies = new LinkedHashMap<>();
    private final Map<String, PortalNode> nodesById = new LinkedHashMap<>();
    private final Map<String, String> nodeIdByPosKey = new HashMap<>();
    private volatile java.util.function.BiPredicate<String, UUID> squadAccessLookup = (freqId, playerUuid) -> false;
    private volatile java.util.function.Consumer<String> onFrequencyDeleted = freqId -> {};

    public void setSquadAccessLookup(@Nullable java.util.function.BiPredicate<String, UUID> lookup) {
        this.squadAccessLookup = (lookup != null) ? lookup : (freqId, playerUuid) -> false;
    }

    public void setOnFrequencyDeleted(@Nullable java.util.function.Consumer<String> callback) {
        this.onFrequencyDeleted = (callback != null) ? callback : freqId -> {};
    }

    private boolean canAccessFrequency(PortalFrequency freq, UUID playerUuid, boolean isAdmin) {
        if (freq.canAccess(playerUuid, isAdmin)) {
            return true;
        }
        return freq.visibility() == PortalVisibility.TRUSTED
                && playerUuid != null
                && squadAccessLookup.test(freq.id(), playerUuid);
    }

    public PortalRepository(Logger logger, File yamlFallbackFile) {
        this.logger = Objects.requireNonNull(logger, "logger");
        this.yamlFallbackFile = Objects.requireNonNull(yamlFallbackFile, "yamlFallbackFile");
    }

    /** 提供 {@link DatabaseMigration} 供 {@code DatabaseManager#registerMigrations} 註冊。 */
    public static DatabaseMigration createMigrationV1() {
        return new DatabaseMigration() {
            @Override
            public String moduleId() {
                return MIGRATION_MODULE_ID;
            }

            @Override
            public int version() {
                return MIGRATION_VERSION;
            }

            @Override
            public String description() {
                return "Create portal frequencies, trusted list, and portal nodes tables";
            }

            @Override
            public void migrate(MigrationContext ctx) throws SQLException {
                SqlDialect d = ctx.dialect();
                String freqTable = d.quote(ctx.table(TABLE_FREQUENCIES));
                String trustedTable = d.quote(ctx.table(TABLE_TRUSTED));
                String nodesTable = d.quote(ctx.table(TABLE_NODES));

                String sqlFreq = "CREATE TABLE IF NOT EXISTS " + freqTable + " ("
                        + "`id` VARCHAR(64) NOT NULL PRIMARY KEY, "
                        + "`owner_uuid` VARCHAR(36) NOT NULL, "
                        + "`name` VARCHAR(64) NOT NULL, "
                        + "`scope_key` VARCHAR(36) NOT NULL, "
                        + "`name_key` VARCHAR(64) NOT NULL, "
                        + "`visibility` VARCHAR(16) NOT NULL, "
                        + "`color` VARCHAR(16) NOT NULL, "
                        + "`created_at` BIGINT NOT NULL, "
                        + "UNIQUE (`scope_key`, `name_key`)"
                        + ")" + d.tableOptions();

                String sqlTrusted = "CREATE TABLE IF NOT EXISTS " + trustedTable + " ("
                        + "`frequency_id` VARCHAR(64) NOT NULL, "
                        + "`trusted_uuid` VARCHAR(36) NOT NULL, "
                        + "PRIMARY KEY (`frequency_id`, `trusted_uuid`)"
                        + ")" + d.tableOptions();

                String sqlNodes = "CREATE TABLE IF NOT EXISTS " + nodesTable + " ("
                        + "`id` VARCHAR(64) NOT NULL PRIMARY KEY, "
                        + "`world` VARCHAR(64) NOT NULL, "
                        + "`x` INT NOT NULL, "
                        + "`y` INT NOT NULL, "
                        + "`z` INT NOT NULL, "
                        + "`axis` VARCHAR(4) NOT NULL, "
                        + "`inner_width` INT NOT NULL, "
                        + "`inner_height` INT NOT NULL, "
                        + "`frequency_id` VARCHAR(64), "
                        + "`owner_uuid` VARCHAR(36) NOT NULL, "
                        + "UNIQUE (`world`, `x`, `y`, `z`)"
                        + ")" + d.tableOptions();

                try (Statement st = ctx.connection().createStatement()) {
                    st.execute(sqlFreq);
                    st.execute(sqlTrusted);
                    st.execute(sqlNodes);
                }
            }
        };
    }

    /** 使用資料庫後端初始化並載入全部資料；失敗時自動降級 YAML。 */
    public synchronized void initializeWithDatabase(@Nullable DatabaseProvider provider, String tablePrefix) {
        if (provider == null) {
            this.dbExecutor = null;
            this.dialect = null;
            this.tablePrefix = (tablePrefix == null) ? "sfub_" : tablePrefix;
            this.usingDatabase = false;
            loadFromYaml();
            return;
        }
        ConnectionExecutor executor = new ConnectionExecutor() {
            @Override
            public <T> T withConnection(SqlWork<T> work) throws SQLException {
                try (Connection conn = provider.getConnection()) {
                    return work.apply(conn);
                }
            }
        };
        initializeWithExecutor(executor, provider.getDialect(), tablePrefix);
    }

    /** 使用 {@link ConnectionExecutor}（例如委派 {@code DatabaseManager#withConnection}）初始化並載入全部資料。 */
    public synchronized void initializeWithExecutor(
            @Nullable ConnectionExecutor executor,
            @Nullable SqlDialect dialect,
            String tablePrefix
    ) {
        this.dbExecutor = executor;
        this.dialect = dialect;
        this.tablePrefix = (tablePrefix == null) ? "sfub_" : tablePrefix;
        if (executor == null || dialect == null) {
            this.usingDatabase = false;
            loadFromYaml();
            return;
        }
        try {
            loadFromDatabase();
            this.usingDatabase = true;
        } catch (SQLException ex) {
            this.usingDatabase = false;
            logger.log(Level.WARNING, "讀取科技傳送門資料庫失敗，改降級使用本地 YAML: " + yamlFallbackFile.getName(), ex);
            loadFromYaml();
        }
    }

    /** 強制以純 YAML 模式載入（適用於無資料庫環境或單元測試）。 */
    public synchronized void initializeYamlOnly() {
        this.dbExecutor = null;
        this.dialect = null;
        this.usingDatabase = false;
        loadFromYaml();
    }

    public synchronized boolean isUsingDatabase() {
        return usingDatabase;
    }

    // =========================================================================
    // 頻率 CRUD 與三層權限
    // =========================================================================

    public synchronized OpResult<PortalFrequency> createFrequency(
            UUID ownerUuid,
            String rawName,
            PortalVisibility visibility,
            PortalColor color,
            int maxPerPlayer
    ) {
        if (ownerUuid == null) {
            return OpResult.fail("無效的建立者 UUID。");
        }
        String name = rawName == null ? "" : rawName.trim();
        if (name.isEmpty() || name.length() > 32) {
            return OpResult.fail("頻率名稱長度必須介於 1～32 字元。");
        }
        PortalVisibility vis = visibility != null ? visibility : PortalVisibility.PRIVATE;
        PortalColor col = color != null ? color : PortalColor.CYAN;

        long ownedCount = frequencies.values().stream()
                .filter(f -> f.ownerUuid.equals(ownerUuid))
                .count();
        if (ownedCount >= Math.max(1, maxPerPlayer)) {
            return OpResult.fail("你建立的頻率數量已達上限（" + maxPerPlayer + " 個）。");
        }

        String scopeKey = PortalModels.computeScopeKey(ownerUuid, vis);
        String nameKey = PortalModels.normalizeNameKey(name);
        if (hasScopeNameCollision(scopeKey, nameKey, null)) {
            return OpResult.fail(vis == PortalVisibility.PUBLIC
                    ? "全服已存在同名的公開頻率「" + name + "」。"
                    : "你已建立過同名的頻率「" + name + "」。");
        }

        String id = UUID.randomUUID().toString();
        long now = System.currentTimeMillis();
        MutableFrequency mf = new MutableFrequency(id, ownerUuid, name, vis, col, now, new LinkedHashSet<>());

        if (usingDatabase && dbExecutor != null) {
            try {
                insertFrequencyDb(mf, scopeKey, nameKey);
            } catch (SQLException ex) {
                logger.log(Level.WARNING, "建立傳送門頻率寫入資料庫失敗: " + name, ex);
                return OpResult.fail("建立頻率失敗（名稱可能衝突或資料庫異常）。");
            }
        }

        frequencies.put(id, mf);
        if (!usingDatabase) {
            saveToYaml();
        }
        return OpResult.ok("已建立頻率「" + name + "」。", mf.snapshot());
    }

    public synchronized Optional<PortalFrequency> getFrequency(String frequencyId) {
        if (frequencyId == null) {
            return Optional.empty();
        }
        MutableFrequency mf = frequencies.get(frequencyId);
        return mf == null ? Optional.empty() : Optional.of(mf.snapshot());
    }

    public synchronized List<PortalFrequency> listVisibleFrequencies(UUID viewerUuid, boolean isAdmin) {
        List<PortalFrequency> result = new ArrayList<>();
        for (MutableFrequency mf : frequencies.values()) {
            PortalFrequency snap = mf.snapshot();
            if (canAccessFrequency(snap, viewerUuid, isAdmin)) {
                result.add(snap);
            }
        }
        result.sort(Comparator.comparing(PortalFrequency::visibility)
                .thenComparing(PortalFrequency::nameKey));
        return result;
    }

    public synchronized OpResult<PortalFrequency> updateColor(
            String frequencyId,
            UUID actorUuid,
            boolean isAdmin,
            PortalColor newColor
    ) {
        MutableFrequency mf = frequencies.get(frequencyId);
        if (mf == null) {
            return OpResult.fail("找不到指定的頻率。");
        }
        if (!mf.snapshot().canManage(actorUuid, isAdmin)) {
            return OpResult.fail("只有頻率建立者或管理員可以更換顏色。");
        }
        PortalColor col = newColor != null ? newColor : PortalColor.CYAN;
        if (usingDatabase && dbExecutor != null) {
            try {
                String sql = "UPDATE " + quoteTable(TABLE_FREQUENCIES) + " SET `color` = ? WHERE `id` = ?";
                dbExecutor.withConnection(conn -> {
                    try (PreparedStatement ps = conn.prepareStatement(sql)) {
                        ps.setString(1, col.name());
                        ps.setString(2, frequencyId);
                        ps.executeUpdate();
                    }
                    return null;
                });
            } catch (SQLException ex) {
                logger.log(Level.WARNING, "更新傳送門頻率顏色失敗: " + frequencyId, ex);
                return OpResult.fail("更新顏色失敗，請稍後再試。");
            }
        }
        mf.color = col;
        if (!usingDatabase) {
            saveToYaml();
        }
        return OpResult.ok("已將頻率「" + mf.name + "」更換為" + col.getLabel() + "。", mf.snapshot());
    }

    public synchronized OpResult<PortalFrequency> updateVisibility(
            String frequencyId,
            UUID actorUuid,
            boolean isAdmin,
            PortalVisibility newVisibility
    ) {
        MutableFrequency mf = frequencies.get(frequencyId);
        if (mf == null) {
            return OpResult.fail("找不到指定的頻率。");
        }
        if (!mf.snapshot().canManage(actorUuid, isAdmin)) {
            return OpResult.fail("只有頻率建立者或管理員可以變更權限層級。");
        }
        PortalVisibility vis = newVisibility != null ? newVisibility : PortalVisibility.PRIVATE;
        String newScopeKey = PortalModels.computeScopeKey(mf.ownerUuid, vis);
        String nameKey = PortalModels.normalizeNameKey(mf.name);
        if (hasScopeNameCollision(newScopeKey, nameKey, frequencyId)) {
            return OpResult.fail(vis == PortalVisibility.PUBLIC
                    ? "全服已存在同名的公開頻率「" + mf.name + "」，無法切換為公開。"
                    : "你的私人／好友清單中已存在同名頻率「" + mf.name + "」。");
        }

        if (usingDatabase && dbExecutor != null) {
            try {
                String sql = "UPDATE " + quoteTable(TABLE_FREQUENCIES)
                        + " SET `visibility` = ?, `scope_key` = ? WHERE `id` = ?";
                dbExecutor.withConnection(conn -> {
                    try (PreparedStatement ps = conn.prepareStatement(sql)) {
                        ps.setString(1, vis.name());
                        ps.setString(2, newScopeKey);
                        ps.setString(3, frequencyId);
                        ps.executeUpdate();
                    }
                    return null;
                });
            } catch (SQLException ex) {
                logger.log(Level.WARNING, "更新傳送門頻率權限層級失敗: " + frequencyId, ex);
                return OpResult.fail("變更權限層級失敗，請稍後再試。");
            }
        }
        mf.visibility = vis;
        if (!usingDatabase) {
            saveToYaml();
        }
        return OpResult.ok("已將頻率「" + mf.name + "」權限改為" + vis.getLabel() + "。", mf.snapshot());
    }

    public synchronized OpResult<PortalFrequency> addTrusted(
            String frequencyId,
            UUID actorUuid,
            boolean isAdmin,
            UUID targetUuid,
            int maxTrusted
    ) {
        MutableFrequency mf = frequencies.get(frequencyId);
        if (mf == null) {
            return OpResult.fail("找不到指定的頻率。");
        }
        if (!mf.snapshot().canManage(actorUuid, isAdmin)) {
            return OpResult.fail("只有頻率建立者或管理員可以新增信任好友。");
        }
        if (targetUuid == null) {
            return OpResult.fail("無效的目標玩家。");
        }
        if (mf.ownerUuid.equals(targetUuid)) {
            return OpResult.fail("建立者本身已擁有完整存取權。");
        }
        if (mf.trustedUuids.contains(targetUuid)) {
            return OpResult.ok("該玩家已在信任名單中。", mf.snapshot());
        }
        if (mf.trustedUuids.size() >= Math.max(1, maxTrusted)) {
            return OpResult.fail("信任好友人數已達上限（" + maxTrusted + " 人）。");
        }

        if (usingDatabase && dbExecutor != null) {
            try {
                String sql = "INSERT INTO " + quoteTable(TABLE_TRUSTED)
                        + " (`frequency_id`, `trusted_uuid`) VALUES (?, ?)";
                dbExecutor.withConnection(conn -> {
                    try (PreparedStatement ps = conn.prepareStatement(sql)) {
                        ps.setString(1, frequencyId);
                        ps.setString(2, targetUuid.toString());
                        ps.executeUpdate();
                    }
                    return null;
                });
            } catch (SQLException ex) {
                logger.log(Level.WARNING, "新增傳送門信任好友失敗: " + frequencyId, ex);
                return OpResult.fail("新增信任好友失敗，請稍後再試。");
            }
        }
        mf.trustedUuids.add(targetUuid);
        if (!usingDatabase) {
            saveToYaml();
        }
        return OpResult.ok("已將玩家加入信任名單。", mf.snapshot());
    }

    public synchronized OpResult<PortalFrequency> removeTrusted(
            String frequencyId,
            UUID actorUuid,
            boolean isAdmin,
            UUID targetUuid
    ) {
        MutableFrequency mf = frequencies.get(frequencyId);
        if (mf == null) {
            return OpResult.fail("找不到指定的頻率。");
        }
        if (!mf.snapshot().canManage(actorUuid, isAdmin)) {
            return OpResult.fail("只有頻率建立者或管理員可以移除信任好友。");
        }
        if (targetUuid == null || !mf.trustedUuids.contains(targetUuid)) {
            return OpResult.ok("該玩家不在信任名單中。", mf.snapshot());
        }

        if (usingDatabase && dbExecutor != null) {
            try {
                String sql = "DELETE FROM " + quoteTable(TABLE_TRUSTED)
                        + " WHERE `frequency_id` = ? AND `trusted_uuid` = ?";
                dbExecutor.withConnection(conn -> {
                    try (PreparedStatement ps = conn.prepareStatement(sql)) {
                        ps.setString(1, frequencyId);
                        ps.setString(2, targetUuid.toString());
                        ps.executeUpdate();
                    }
                    return null;
                });
            } catch (SQLException ex) {
                logger.log(Level.WARNING, "移除傳送門信任好友失敗: " + frequencyId, ex);
                return OpResult.fail("移除信任好友失敗，請稍後再試。");
            }
        }
        mf.trustedUuids.remove(targetUuid);
        if (!usingDatabase) {
            saveToYaml();
        }
        return OpResult.ok("已從信任名單移除玩家。", mf.snapshot());
    }

    /**
     * 刪除頻率：級聯清除 {@code portal_trusted} 並解除所有綁定於此頻率之傳送門節點。
     * 回傳先前綁定在此頻率上的節點清單，供呼端同步熄滅門膜。
     */
    public synchronized OpResult<List<PortalNode>> deleteFrequency(
            String frequencyId,
            UUID actorUuid,
            boolean isAdmin
    ) {
        MutableFrequency mf = frequencies.get(frequencyId);
        if (mf == null) {
            return OpResult.fail("找不到指定的頻率。");
        }
        if (!mf.snapshot().canManage(actorUuid, isAdmin)) {
            return OpResult.fail("只有頻率建立者或管理員可以刪除此頻率。");
        }

        if (usingDatabase && dbExecutor != null) {
            try {
                dbExecutor.withConnection(conn -> {
                    boolean prevAuto = conn.getAutoCommit();
                    conn.setAutoCommit(false);
                    try {
                        try (PreparedStatement ps = conn.prepareStatement(
                                "UPDATE " + quoteTable(TABLE_NODES) + " SET `frequency_id` = NULL WHERE `frequency_id` = ?")) {
                            ps.setString(1, frequencyId);
                            ps.executeUpdate();
                        }
                        try (PreparedStatement ps = conn.prepareStatement(
                                "DELETE FROM " + quoteTable(TABLE_TRUSTED) + " WHERE `frequency_id` = ?")) {
                            ps.setString(1, frequencyId);
                            ps.executeUpdate();
                        }
                        try (PreparedStatement ps = conn.prepareStatement(
                                "DELETE FROM " + quoteTable(TABLE_FREQUENCIES) + " WHERE `id` = ?")) {
                            ps.setString(1, frequencyId);
                            ps.executeUpdate();
                        }
                        conn.commit();
                    } catch (SQLException ex) {
                        conn.rollback();
                        throw ex;
                    } finally {
                        conn.setAutoCommit(prevAuto);
                    }
                    return null;
                });
            } catch (SQLException ex) {
                logger.log(Level.WARNING, "刪除傳送門頻率失敗: " + frequencyId, ex);
                return OpResult.fail("刪除頻率失敗，請稍後再試。");
            }
        }

        frequencies.remove(frequencyId);
        onFrequencyDeleted.accept(frequencyId);
        List<PortalNode> affectedNodes = new ArrayList<>();
        for (Map.Entry<String, PortalNode> entry : new ArrayList<>(nodesById.entrySet())) {
            PortalNode n = entry.getValue();
            if (frequencyId.equals(n.frequencyId())) {
                PortalNode unbound = new PortalNode(
                        n.id(), n.world(), n.x(), n.y(), n.z(),
                        n.axis(), n.innerWidth(), n.innerHeight(),
                        null, n.ownerUuid()
                );
                nodesById.put(n.id(), unbound);
                affectedNodes.add(unbound);
            }
        }
        if (!usingDatabase) {
            saveToYaml();
        }
        return OpResult.ok("已刪除頻率「" + mf.name + "」，並解除 " + affectedNodes.size() + " 座門的綁定。", affectedNodes);
    }

    // =========================================================================
    // 傳送門節點 CRUD 與 2/2 綁定狀態機
    // =========================================================================

    public synchronized PortalNode upsertNode(
            String world,
            int x,
            int y,
            int z,
            PortalAxis axis,
            int innerWidth,
            int innerHeight,
            UUID ownerUuid
    ) {
        String posKey = posKey(world, x, y, z);
        String existingId = nodeIdByPosKey.get(posKey);
        PortalNode existing = existingId != null ? nodesById.get(existingId) : null;

        String id = existing != null ? existing.id() : UUID.randomUUID().toString();
        String freqId = existing != null ? existing.frequencyId() : null;
        UUID owner = existing != null ? existing.ownerUuid() : ownerUuid;

        PortalNode node = new PortalNode(id, world, x, y, z, axis, innerWidth, innerHeight, freqId, owner);
        if (usingDatabase && dbExecutor != null) {
            try {
                upsertNodeDb(node);
            } catch (SQLException ex) {
                logger.log(Level.WARNING, "寫入傳送門節點失敗: " + posKey, ex);
            }
        }
        nodesById.put(id, node);
        nodeIdByPosKey.put(posKey, id);
        if (!usingDatabase) {
            saveToYaml();
        }
        return node;
    }

    public synchronized Optional<PortalNode> getNodeById(String nodeId) {
        if (nodeId == null) {
            return Optional.empty();
        }
        return Optional.ofNullable(nodesById.get(nodeId));
    }

    public synchronized Optional<PortalNode> getNodeByPos(String world, int x, int y, int z) {
        if (world == null) {
            return Optional.empty();
        }
        String id = nodeIdByPosKey.get(posKey(world, x, y, z));
        return id == null ? Optional.empty() : Optional.ofNullable(nodesById.get(id));
    }

    public synchronized Collection<PortalNode> getAllNodes() {
        return List.copyOf(nodesById.values());
    }

    public synchronized List<PortalNode> getNodesByFrequency(String frequencyId) {
        if (frequencyId == null || frequencyId.isBlank()) {
            return List.of();
        }
        List<PortalNode> list = new ArrayList<>();
        for (PortalNode n : nodesById.values()) {
            if (frequencyId.equals(n.frequencyId())) {
                list.add(n);
            }
        }
        return list;
    }

    public synchronized Optional<PortalNode> getPeerNode(String nodeId) {
        PortalNode self = nodesById.get(nodeId);
        if (self == null || !self.isBound()) {
            return Optional.empty();
        }
        for (PortalNode other : nodesById.values()) {
            if (!other.id().equals(self.id()) && self.frequencyId().equals(other.frequencyId())) {
                return Optional.of(other);
            }
        }
        return Optional.empty();
    }

    /**
     * 將指定節點綁定至目標頻率；嚴格執行權限檢查與每頻率上限 {@code 2/2}。
     */
    public synchronized OpResult<BindTransition> bindNodeToFrequency(
            String nodeId,
            String frequencyId,
            UUID actorUuid,
            boolean isAdmin
    ) {
        PortalNode node = nodesById.get(nodeId);
        if (node == null) {
            return OpResult.fail("找不到指定的傳送門節點。");
        }
        MutableFrequency targetFreq = frequencies.get(frequencyId);
        if (targetFreq == null) {
            return OpResult.fail("找不到指定的頻率。");
        }
        if (!canAccessFrequency(targetFreq.snapshot(), actorUuid, isAdmin)) {
            return OpResult.fail("你沒有權限接入此頻率。");
        }

        String prevFreqId = node.frequencyId();
        if (frequencyId.equals(prevFreqId)) {
            List<PortalNode> current = getNodesByFrequency(frequencyId);
            PortalNode peer = current.stream().filter(n -> !n.id().equals(nodeId)).findFirst().orElse(null);
            return OpResult.ok("此傳送門目前已綁定在「" + targetFreq.name + "」。",
                    new BindTransition(node, prevFreqId, peer, frequencyId, peer, current.size()));
        }

        List<PortalNode> targetNodes = getNodesByFrequency(frequencyId);
        if (targetNodes.size() >= PortalModels.MAX_NODES_PER_FREQUENCY) {
            return OpResult.fail("頻率「" + targetFreq.name + "」已達連線上限（2/2），請先解除其中一端或使用其他頻率。");
        }

        if (usingDatabase && dbExecutor != null) {
            try {
                updateNodeFrequencyDb(nodeId, frequencyId);
            } catch (SQLException ex) {
                logger.log(Level.WARNING, "綁定傳送門頻率寫入失敗: " + nodeId + " -> " + frequencyId, ex);
                return OpResult.fail("綁定頻率失敗，請稍後再試。");
            }
        }

        PortalNode prevPeer = prevFreqId == null ? null : getPeerNode(nodeId).orElse(null);
        PortalNode updated = new PortalNode(
                node.id(), node.world(), node.x(), node.y(), node.z(),
                node.axis(), node.innerWidth(), node.innerHeight(),
                frequencyId, node.ownerUuid()
        );
        nodesById.put(nodeId, updated);
        if (!usingDatabase) {
            saveToYaml();
        }

        PortalNode newPeer = targetNodes.isEmpty() ? null : targetNodes.get(0);
        int newCount = targetNodes.size() + 1;
        String msg = newCount >= PortalModels.MAX_NODES_PER_FREQUENCY
                ? "已配對頻率「" + targetFreq.name + "」（2/2 連線就緒）！"
                : "已綁定頻率「" + targetFreq.name + "」（1/2 等待另一端配對）。";
        return OpResult.ok(msg, new BindTransition(updated, prevFreqId, prevPeer, frequencyId, newPeer, newCount));
    }

    public synchronized OpResult<BindTransition> unbindNode(String nodeId) {
        PortalNode node = nodesById.get(nodeId);
        if (node == null) {
            return OpResult.fail("找不到指定的傳送門節點。");
        }
        String prevFreqId = node.frequencyId();
        if (prevFreqId == null) {
            return OpResult.ok("此傳送門目前未綁定任何頻率。",
                    new BindTransition(node, null, null, null, null, 0));
        }

        if (usingDatabase && dbExecutor != null) {
            try {
                updateNodeFrequencyDb(nodeId, null);
            } catch (SQLException ex) {
                logger.log(Level.WARNING, "解除傳送門頻率綁定失敗: " + nodeId, ex);
                return OpResult.fail("解除綁定失敗，請稍後再試。");
            }
        }

        PortalNode prevPeer = getPeerNode(nodeId).orElse(null);
        PortalNode updated = new PortalNode(
                node.id(), node.world(), node.x(), node.y(), node.z(),
                node.axis(), node.innerWidth(), node.innerHeight(),
                null, node.ownerUuid()
        );
        nodesById.put(nodeId, updated);
        if (!usingDatabase) {
            saveToYaml();
        }
        return OpResult.ok("已解除此傳送門的頻率綁定。",
                new BindTransition(updated, prevFreqId, prevPeer, null, null, 0));
    }

    /**
     * 移除已解構的傳送門節點，並回傳原配對對端節點（若先前為 {@code 2/2}，該對端將降回 {@code 1/2}）。
     */
    public synchronized Optional<PortalNode> removeNode(String nodeId) {
        PortalNode node = nodesById.get(nodeId);
        if (node == null) {
            return Optional.empty();
        }
        PortalNode peer = getPeerNode(nodeId).orElse(null);

        if (usingDatabase && dbExecutor != null) {
            try {
                String sql = "DELETE FROM " + quoteTable(TABLE_NODES) + " WHERE `id` = ?";
                dbExecutor.withConnection(conn -> {
                    try (PreparedStatement ps = conn.prepareStatement(sql)) {
                        ps.setString(1, nodeId);
                        ps.executeUpdate();
                    }
                    return null;
                });
            } catch (SQLException ex) {
                logger.log(Level.WARNING, "刪除傳送門節點寫入失敗（保留記憶體快取防止重啟後幽靈節點復活）: " + nodeId, ex);
                return Optional.empty();
            }
        }

        nodesById.remove(nodeId);
        nodeIdByPosKey.remove(posKey(node.world(), node.x(), node.y(), node.z()));
        if (!usingDatabase) {
            saveToYaml();
        }
        return Optional.ofNullable(peer);
    }

    // =========================================================================
    // 資料庫與 YAML 讀寫內部實作
    // =========================================================================

    private void loadFromDatabase() throws SQLException {
        frequencies.clear();
        nodesById.clear();
        nodeIdByPosKey.clear();

        dbExecutor.withConnection(conn -> {
            String sqlFreq = "SELECT `id`, `owner_uuid`, `name`, `visibility`, `color`, `created_at` FROM "
                    + quoteTable(TABLE_FREQUENCIES);
            try (PreparedStatement ps = conn.prepareStatement(sqlFreq);
                 ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    String id = rs.getString(1);
                    UUID owner = UUID.fromString(rs.getString(2));
                    String name = rs.getString(3);
                    PortalVisibility vis = PortalVisibility.fromNameOrDefault(rs.getString(4), PortalVisibility.PRIVATE);
                    PortalColor col = PortalColor.fromNameOrDefault(rs.getString(5), PortalColor.CYAN);
                    long createdAt = rs.getLong(6);
                    frequencies.put(id, new MutableFrequency(id, owner, name, vis, col, createdAt, new LinkedHashSet<>()));
                }
            }

            String sqlTrusted = "SELECT `frequency_id`, `trusted_uuid` FROM " + quoteTable(TABLE_TRUSTED);
            try (PreparedStatement ps = conn.prepareStatement(sqlTrusted);
                 ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    MutableFrequency mf = frequencies.get(rs.getString(1));
                    if (mf != null) {
                        mf.trustedUuids.add(UUID.fromString(rs.getString(2)));
                    }
                }
            }

            String sqlNodes = "SELECT `id`, `world`, `x`, `y`, `z`, `axis`, `inner_width`, `inner_height`, `frequency_id`, `owner_uuid` FROM "
                    + quoteTable(TABLE_NODES);
            try (PreparedStatement ps = conn.prepareStatement(sqlNodes);
                 ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    String id = rs.getString(1);
                    String world = rs.getString(2);
                    int x = rs.getInt(3);
                    int y = rs.getInt(4);
                    int z = rs.getInt(5);
                    PortalAxis axis = PortalAxis.fromNameOrDefault(rs.getString(6), PortalAxis.X);
                    int innerW = rs.getInt(7);
                    int innerH = rs.getInt(8);
                    String freqId = rs.getString(9);
                    UUID owner = UUID.fromString(rs.getString(10));
                    if (freqId != null && !frequencies.containsKey(freqId)) {
                        freqId = null;
                    }
                    PortalNode node = new PortalNode(id, world, x, y, z, axis, innerW, innerH, freqId, owner);
                    nodesById.put(id, node);
                    nodeIdByPosKey.put(posKey(world, x, y, z), id);
                }
            }
            return null;
        });
    }

    private void insertFrequencyDb(MutableFrequency mf, String scopeKey, String nameKey) throws SQLException {
        String sql = "INSERT INTO " + quoteTable(TABLE_FREQUENCIES)
                + " (`id`, `owner_uuid`, `name`, `scope_key`, `name_key`, `visibility`, `color`, `created_at`)"
                + " VALUES (?, ?, ?, ?, ?, ?, ?, ?)";
        dbExecutor.withConnection(conn -> {
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, mf.id);
                ps.setString(2, mf.ownerUuid.toString());
                ps.setString(3, mf.name);
                ps.setString(4, scopeKey);
                ps.setString(5, nameKey);
                ps.setString(6, mf.visibility.name());
                ps.setString(7, mf.color.name());
                ps.setLong(8, mf.createdAt);
                ps.executeUpdate();
            }
            return null;
        });
    }

    private void upsertNodeDb(PortalNode node) throws SQLException {
        String sql = "REPLACE INTO " + quoteTable(TABLE_NODES)
                + " (`id`, `world`, `x`, `y`, `z`, `axis`, `inner_width`, `inner_height`, `frequency_id`, `owner_uuid`)"
                + " VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)";
        dbExecutor.withConnection(conn -> {
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, node.id());
                ps.setString(2, node.world());
                ps.setInt(3, node.x());
                ps.setInt(4, node.y());
                ps.setInt(5, node.z());
                ps.setString(6, node.axis().name());
                ps.setInt(7, node.innerWidth());
                ps.setInt(8, node.innerHeight());
                if (node.frequencyId() == null) {
                    ps.setNull(9, java.sql.Types.VARCHAR);
                } else {
                    ps.setString(9, node.frequencyId());
                }
                ps.setString(10, node.ownerUuid().toString());
                ps.executeUpdate();
            }
            return null;
        });
    }

    private void updateNodeFrequencyDb(String nodeId, @Nullable String frequencyId) throws SQLException {
        String sql = "UPDATE " + quoteTable(TABLE_NODES) + " SET `frequency_id` = ? WHERE `id` = ?";
        dbExecutor.withConnection(conn -> {
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                if (frequencyId == null) {
                    ps.setNull(1, java.sql.Types.VARCHAR);
                } else {
                    ps.setString(1, frequencyId);
                }
                ps.setString(2, nodeId);
                ps.executeUpdate();
            }
            return null;
        });
    }

    private void loadFromYaml() {
        frequencies.clear();
        nodesById.clear();
        nodeIdByPosKey.clear();
        if (!yamlFallbackFile.exists()) {
            return;
        }
        YamlConfiguration yml = YamlConfiguration.loadConfiguration(yamlFallbackFile);
        ConfigurationSection freqSec = yml.getConfigurationSection("frequencies");
        if (freqSec != null) {
            for (String id : freqSec.getKeys(false)) {
                ConfigurationSection s = freqSec.getConfigurationSection(id);
                if (s == null) continue;
                try {
                    UUID owner = UUID.fromString(s.getString("owner", ""));
                    String name = s.getString("name", id);
                    PortalVisibility vis = PortalVisibility.fromNameOrDefault(s.getString("visibility"), PortalVisibility.PRIVATE);
                    PortalColor col = PortalColor.fromNameOrDefault(s.getString("color"), PortalColor.CYAN);
                    long createdAt = s.getLong("created-at", 0L);
                    Set<UUID> trusted = new LinkedHashSet<>();
                    for (String t : s.getStringList("trusted")) {
                        try {
                            trusted.add(UUID.fromString(t));
                        } catch (IllegalArgumentException ignored) {
                        }
                    }
                    frequencies.put(id, new MutableFrequency(id, owner, name, vis, col, createdAt, trusted));
                } catch (IllegalArgumentException ignored) {
                }
            }
        }

        ConfigurationSection nodesSec = yml.getConfigurationSection("nodes");
        if (nodesSec != null) {
            for (String id : nodesSec.getKeys(false)) {
                ConfigurationSection s = nodesSec.getConfigurationSection(id);
                if (s == null) continue;
                try {
                    String world = s.getString("world", "world");
                    int x = s.getInt("x");
                    int y = s.getInt("y");
                    int z = s.getInt("z");
                    PortalAxis axis = PortalAxis.fromNameOrDefault(s.getString("axis"), PortalAxis.X);
                    int innerW = s.getInt("inner-width", 2);
                    int innerH = s.getInt("inner-height", 3);
                    String freqId = s.getString("frequency-id");
                    if (freqId != null && (freqId.isBlank() || !frequencies.containsKey(freqId))) {
                        freqId = null;
                    }
                    UUID owner = UUID.fromString(s.getString("owner", ""));
                    PortalNode node = new PortalNode(id, world, x, y, z, axis, innerW, innerH, freqId, owner);
                    nodesById.put(id, node);
                    nodeIdByPosKey.put(posKey(world, x, y, z), id);
                } catch (IllegalArgumentException ignored) {
                }
            }
        }
    }

    private void saveToYaml() {
        YamlConfiguration yml = new YamlConfiguration();
        for (MutableFrequency mf : frequencies.values()) {
            String p = "frequencies." + mf.id + ".";
            yml.set(p + "owner", mf.ownerUuid.toString());
            yml.set(p + "name", mf.name);
            yml.set(p + "visibility", mf.visibility.name());
            yml.set(p + "color", mf.color.name());
            yml.set(p + "created-at", mf.createdAt);
            List<String> trusted = new ArrayList<>();
            for (UUID u : mf.trustedUuids) {
                trusted.add(u.toString());
            }
            yml.set(p + "trusted", trusted);
        }
        for (PortalNode n : nodesById.values()) {
            String p = "nodes." + n.id() + ".";
            yml.set(p + "world", n.world());
            yml.set(p + "x", n.x());
            yml.set(p + "y", n.y());
            yml.set(p + "z", n.z());
            yml.set(p + "axis", n.axis().name());
            yml.set(p + "inner-width", n.innerWidth());
            yml.set(p + "inner-height", n.innerHeight());
            yml.set(p + "frequency-id", n.frequencyId());
            yml.set(p + "owner", n.ownerUuid().toString());
        }
        try {
            File parent = yamlFallbackFile.getParentFile();
            if (parent != null && !parent.exists()) {
                parent.mkdirs();
            }
            yml.save(yamlFallbackFile);
        } catch (IOException ex) {
            logger.log(Level.WARNING, "儲存科技傳送門 YAML 降級檔失敗: " + yamlFallbackFile.getPath(), ex);
        }
    }

    private boolean hasScopeNameCollision(String scopeKey, String nameKey, @Nullable String excludeId) {
        for (MutableFrequency mf : frequencies.values()) {
            if (excludeId != null && excludeId.equals(mf.id)) {
                continue;
            }
            String existingScope = PortalModels.computeScopeKey(mf.ownerUuid, mf.visibility);
            if (existingScope.equals(scopeKey) && PortalModels.normalizeNameKey(mf.name).equals(nameKey)) {
                return true;
            }
        }
        return false;
    }

    private String quoteTable(String baseName) {
        String full = tablePrefix + baseName;
        SqlDialect.validateIdentifier(full);
        return dialect.quote(full);
    }

    static String posKey(String world, int x, int y, int z) {
        return world + ":" + x + ":" + y + ":" + z;
    }

    private static final class MutableFrequency {
        final String id;
        final UUID ownerUuid;
        final String name;
        PortalVisibility visibility;
        PortalColor color;
        final long createdAt;
        final Set<UUID> trustedUuids;

        MutableFrequency(
                String id,
                UUID ownerUuid,
                String name,
                PortalVisibility visibility,
                PortalColor color,
                long createdAt,
                Set<UUID> trustedUuids
        ) {
            this.id = id;
            this.ownerUuid = ownerUuid;
            this.name = name;
            this.visibility = visibility;
            this.color = color;
            this.createdAt = createdAt;
            this.trustedUuids = trustedUuids;
        }

        PortalFrequency snapshot() {
            return new PortalFrequency(
                    id, ownerUuid, name, visibility, color, createdAt, new HashSet<>(trustedUuids)
            );
        }
    }
}
