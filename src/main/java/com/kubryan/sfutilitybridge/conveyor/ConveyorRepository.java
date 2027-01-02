package com.kubryan.sfutilitybridge.conveyor;

import com.kubryan.sfutilitybridge.conveyor.ConveyorModels.BlockPos;
import com.kubryan.sfutilitybridge.conveyor.ConveyorModels.ConveyorBelt;
import com.kubryan.sfutilitybridge.conveyor.ConveyorModels.ConveyorTheme;
import com.kubryan.sfutilitybridge.conveyor.ConveyorModels.DetectMode;
import com.kubryan.sfutilitybridge.conveyor.ConveyorModels.OpResult;
import com.kubryan.sfutilitybridge.database.DatabaseMigration;
import com.kubryan.sfutilitybridge.database.DatabaseProvider;
import com.kubryan.sfutilitybridge.database.SqlDialect;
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
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.Executor;
import java.util.function.Predicate;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * 視覺輸送帶資料持久層：
 * <ul>
 *     <li>統一支援 SQLite / MySQL / MariaDB 版本化遷移（{@code moduleId = "conveyor", version = 1}）。</li>
 *     <li>無資料庫時自動降級本地 YAML（{@code conveyors.yml}）。</li>
 *     <li>資料庫僅存 Slimefun 物流節點座標拓撲與外觀／偵測設定，絕不儲存任何物品資料。</li>
 * </ul>
 */
public final class ConveyorRepository {

    public static final String MIGRATION_MODULE_ID = "conveyor";
    public static final int MIGRATION_VERSION = 1;
    public static final String TABLE_CONVEYORS = "visual_conveyors";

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
    private Executor writeExecutor = Runnable::run;

    private final Map<String, ConveyorBelt> beltsById = new LinkedHashMap<>();

    public ConveyorRepository(Logger logger, File yamlFallbackFile) {
        this.logger = Objects.requireNonNull(logger, "logger");
        this.yamlFallbackFile = Objects.requireNonNull(yamlFallbackFile, "yamlFallbackFile");
    }

    /** 設定非同步寫入執行器（預設同步執行，供測試或關服時直寫；執行期可切為非同步執行緒）。 */
    public void setWriteExecutor(@Nullable Executor executor) {
        this.writeExecutor = executor != null ? executor : Runnable::run;
    }

    /** 建立資料庫遷移 v1，供 {@code DatabaseManager#registerMigration} 註冊。 */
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
                return "Create visual_conveyors table for Slimefun CargoNet visual conveyor overlays";
            }

            @Override
            public void migrate(MigrationContext ctx) throws SQLException {
                SqlDialect d = ctx.dialect();
                String table = d.quote(ctx.table(TABLE_CONVEYORS));
                String sql = "CREATE TABLE IF NOT EXISTS " + table + " ("
                        + "`id` VARCHAR(36) NOT NULL PRIMARY KEY, "
                        + "`owner_uuid` VARCHAR(36) NOT NULL, "
                        + "`world_name` VARCHAR(64) NOT NULL, "
                        + "`input_node_x` INT NOT NULL, "
                        + "`input_node_y` INT NOT NULL, "
                        + "`input_node_z` INT NOT NULL, "
                        + "`output_node_x` INT NOT NULL, "
                        + "`output_node_y` INT NOT NULL, "
                        + "`output_node_z` INT NOT NULL, "
                        + "`relay_nodes_json` TEXT NOT NULL, "
                        + "`cargo_frequency` INT NOT NULL, "
                        + "`detect_mode` VARCHAR(24) NOT NULL DEFAULT 'DUAL_VERIFIED', "
                        + "`theme` VARCHAR(32) NOT NULL DEFAULT 'INDUSTRIAL_RUBBER', "
                        + "`speed_blocks_per_sec` DOUBLE NOT NULL DEFAULT 3.5, "
                        + "`enabled` BOOLEAN NOT NULL DEFAULT TRUE, "
                        + "`created_at` BIGINT NOT NULL"
                        + ")" + d.tableOptions();
                try (Statement st = ctx.connection().createStatement()) {
                    st.execute(sql);
                }
            }
        };
    }

    public synchronized void initializeWithDatabase(@Nullable DatabaseProvider provider, String tablePrefix) {
        if (provider == null) {
            this.dbExecutor = null;
            this.dialect = null;
            this.tablePrefix = tablePrefix == null ? "sfub_" : tablePrefix;
            this.usingDatabase = false;
            loadFromYaml();
            return;
        }
        ConnectionExecutor exec = new ConnectionExecutor() {
            @Override
            public <T> T withConnection(SqlWork<T> work) throws SQLException {
                try (Connection conn = provider.getConnection()) {
                    return work.apply(conn);
                }
            }
        };
        initializeWithExecutor(exec, provider.getDialect(), tablePrefix);
    }

    public synchronized void initializeWithExecutor(
            @Nullable ConnectionExecutor executor,
            @Nullable SqlDialect dialect,
            String tablePrefix
    ) {
        this.dbExecutor = executor;
        this.dialect = dialect;
        this.tablePrefix = tablePrefix == null ? "sfub_" : tablePrefix;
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
            logger.log(Level.WARNING, "讀取視覺輸送帶資料庫失敗，改降級使用本地 YAML: " + yamlFallbackFile.getName(), ex);
            loadFromYaml();
        }
    }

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
    // 查詢方法
    // =========================================================================

    public synchronized List<ConveyorBelt> getAllBelts() {
        return List.copyOf(beltsById.values());
    }

    public synchronized Optional<ConveyorBelt> getById(String id) {
        if (id == null) {
            return Optional.empty();
        }
        return Optional.ofNullable(beltsById.get(id));
    }

    public synchronized List<ConveyorBelt> findByOwner(UUID ownerUuid) {
        if (ownerUuid == null) {
            return List.of();
        }
        List<ConveyorBelt> result = new ArrayList<>();
        for (ConveyorBelt b : beltsById.values()) {
            if (b.ownerUuid().equals(ownerUuid)) {
                result.add(b);
            }
        }
        result.sort(Comparator.comparingLong(ConveyorBelt::createdAt));
        return result;
    }

    public synchronized int countByOwner(UUID ownerUuid) {
        if (ownerUuid == null) {
            return 0;
        }
        int count = 0;
        for (ConveyorBelt b : beltsById.values()) {
            if (b.ownerUuid().equals(ownerUuid)) {
                count++;
            }
        }
        return count;
    }

    public synchronized List<ConveyorBelt> findByEndpoint(String worldName, int x, int y, int z) {
        List<ConveyorBelt> result = new ArrayList<>();
        for (ConveyorBelt b : beltsById.values()) {
            if (b.isEndpoint(worldName, x, y, z)) {
                result.add(b);
            }
        }
        return result;
    }

    public synchronized List<ConveyorBelt> findTouchingNode(String worldName, int x, int y, int z) {
        List<ConveyorBelt> result = new ArrayList<>();
        for (ConveyorBelt b : beltsById.values()) {
            if (b.touchesNode(worldName, x, y, z)) {
                result.add(b);
            }
        }
        return result;
    }

    public synchronized boolean hasDuplicatePair(String worldName, BlockPos inputNode, BlockPos outputNode) {
        for (ConveyorBelt b : beltsById.values()) {
            if (b.worldName().equals(worldName)
                    && b.inputNode().equals(inputNode)
                    && b.outputNode().equals(outputNode)) {
                return true;
            }
        }
        return false;
    }

    // =========================================================================
    // 新增／更新／刪除
    // =========================================================================

    public synchronized OpResult<ConveyorBelt> createBelt(
            UUID ownerUuid,
            String worldName,
            BlockPos inputNode,
            BlockPos outputNode,
            List<BlockPos> relayNodes,
            int cargoFrequency,
            int maxPerPlayer,
            boolean bypassLimit
    ) {
        if (ownerUuid == null || worldName == null || worldName.isBlank()) {
            return OpResult.fail("無效的建立者或世界名稱。");
        }
        if (hasDuplicatePair(worldName, inputNode, outputNode)) {
            return OpResult.fail("這組起點與終點節點已建立過視覺輸送帶，請勿重複鋪設。");
        }
        if (!bypassLimit && maxPerPlayer > 0 && countByOwner(ownerUuid) >= maxPerPlayer) {
            return OpResult.fail("你的視覺輸送帶數量已達上限（" + maxPerPlayer + " 條），請先刪除不使用的條目。");
        }

        ConveyorBelt belt = new ConveyorBelt(
                UUID.randomUUID().toString(),
                ownerUuid,
                worldName,
                inputNode,
                outputNode,
                relayNodes == null ? List.of() : relayNodes,
                cargoFrequency,
                DetectMode.DUAL_VERIFIED,
                ConveyorTheme.INDUSTRIAL_RUBBER,
                ConveyorModels.BeltSpeed.NORMAL.blocksPerSec(),
                true,
                System.currentTimeMillis()
        );
        beltsById.put(belt.id(), belt);
        scheduleUpsert(belt);
        return OpResult.ok(belt, "已建立視覺輸送帶。");
    }

    public synchronized OpResult<ConveyorBelt> updateBelt(ConveyorBelt updated) {
        if (updated == null || !beltsById.containsKey(updated.id())) {
            return OpResult.fail("找不到指定的視覺輸送帶。");
        }
        beltsById.put(updated.id(), updated);
        scheduleUpsert(updated);
        return OpResult.ok(updated, "已更新輸送帶設定。");
    }

    public synchronized Optional<ConveyorBelt> deleteBelt(String beltId) {
        if (beltId == null) {
            return Optional.empty();
        }
        ConveyorBelt removed = beltsById.remove(beltId);
        if (removed != null) {
            scheduleDelete(beltId);
        }
        return Optional.ofNullable(removed);
    }

    public synchronized List<ConveyorBelt> deleteMatching(Predicate<ConveyorBelt> predicate) {
        List<ConveyorBelt> removed = new ArrayList<>();
        for (ConveyorBelt belt : List.copyOf(beltsById.values())) {
            if (predicate.test(belt)) {
                beltsById.remove(belt.id());
                removed.add(belt);
                scheduleDelete(belt.id());
            }
        }
        return removed;
    }

    // =========================================================================
    // JSON 中繼點序列化（純標準 Java、零額外依賴）
    // =========================================================================

    public static String serializeRelayNodes(List<BlockPos> nodes) {
        if (nodes == null || nodes.isEmpty()) {
            return "[]";
        }
        StringBuilder sb = new StringBuilder(nodes.size() * 20 + 2);
        sb.append('[');
        for (int i = 0; i < nodes.size(); i++) {
            if (i > 0) sb.append(',');
            BlockPos p = nodes.get(i);
            sb.append('[').append(p.x()).append(',').append(p.y()).append(',').append(p.z()).append(']');
        }
        sb.append(']');
        return sb.toString();
    }

    public static List<BlockPos> deserializeRelayNodes(@Nullable String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        List<BlockPos> result = new ArrayList<>();
        int idx = 0;
        int len = json.length();
        // 尋找每個內層 [x,y,z]
        while (idx < len) {
            int open = json.indexOf('[', idx);
            if (open < 0) break;
            // 跳過最外層起始 '['
            if (open == json.indexOf('[')) {
                idx = open + 1;
                continue;
            }
            int close = json.indexOf(']', open + 1);
            if (close < 0) break;
            String inside = json.substring(open + 1, close).trim();
            String[] parts = inside.split(",");
            if (parts.length == 3) {
                try {
                    int x = Integer.parseInt(parts[0].trim());
                    int y = Integer.parseInt(parts[1].trim());
                    int z = Integer.parseInt(parts[2].trim());
                    result.add(new BlockPos(x, y, z));
                } catch (NumberFormatException ignored) {
                }
            }
            idx = close + 1;
        }
        return List.copyOf(result);
    }

    // =========================================================================
    // 資料庫與 YAML 讀寫實作
    // =========================================================================

    private String quotedTable() {
        SqlDialect d = Objects.requireNonNull(dialect, "dialect");
        String fullName = tablePrefix + TABLE_CONVEYORS;
        SqlDialect.validateIdentifier(fullName);
        return d.quote(fullName);
    }

    private void loadFromDatabase() throws SQLException {
        beltsById.clear();
        String sql = "SELECT id, owner_uuid, world_name, "
                + "input_node_x, input_node_y, input_node_z, "
                + "output_node_x, output_node_y, output_node_z, "
                + "relay_nodes_json, cargo_frequency, detect_mode, theme, "
                + "speed_blocks_per_sec, enabled, created_at "
                + "FROM " + quotedTable() + " ORDER BY created_at ASC";
        Objects.requireNonNull(dbExecutor, "dbExecutor").withConnection(conn -> {
            try (PreparedStatement ps = conn.prepareStatement(sql);
                 ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    try {
                        String id = rs.getString("id");
                        UUID owner = UUID.fromString(rs.getString("owner_uuid"));
                        String world = rs.getString("world_name");
                        BlockPos input = new BlockPos(
                                rs.getInt("input_node_x"),
                                rs.getInt("input_node_y"),
                                rs.getInt("input_node_z")
                        );
                        BlockPos output = new BlockPos(
                                rs.getInt("output_node_x"),
                                rs.getInt("output_node_y"),
                                rs.getInt("output_node_z")
                        );
                        List<BlockPos> relays = deserializeRelayNodes(rs.getString("relay_nodes_json"));
                        int freq = rs.getInt("cargo_frequency");
                        DetectMode mode = DetectMode.fromName(rs.getString("detect_mode"));
                        ConveyorTheme theme = ConveyorTheme.fromName(rs.getString("theme"));
                        double speed = rs.getDouble("speed_blocks_per_sec");
                        boolean enabled = rs.getBoolean("enabled");
                        long createdAt = rs.getLong("created_at");
                        beltsById.put(id, new ConveyorBelt(
                                id, owner, world, input, output, relays,
                                freq, mode, theme, speed, enabled, createdAt
                        ));
                    } catch (Exception rowEx) {
                        logger.log(Level.WARNING, "跳過損毀的視覺輸送帶資料列", rowEx);
                    }
                }
            }
            return null;
        });
    }

    private void scheduleUpsert(ConveyorBelt belt) {
        if (!usingDatabase) {
            List<ConveyorBelt> snapshot = List.copyOf(beltsById.values());
            writeExecutor.execute(() -> saveToYaml(snapshot));
            return;
        }
        writeExecutor.execute(() -> {
            try {
                upsertToDatabase(belt);
            } catch (SQLException ex) {
                logger.log(Level.WARNING, "寫入視覺輸送帶至資料庫失敗 (" + belt.id() + ")", ex);
            }
        });
    }

    private void scheduleDelete(String beltId) {
        if (!usingDatabase) {
            List<ConveyorBelt> snapshot = List.copyOf(beltsById.values());
            writeExecutor.execute(() -> saveToYaml(snapshot));
            return;
        }
        writeExecutor.execute(() -> {
            try {
                deleteFromDatabase(beltId);
            } catch (SQLException ex) {
                logger.log(Level.WARNING, "自資料庫刪除視覺輸送帶失敗 (" + beltId + ")", ex);
            }
        });
    }

    private void upsertToDatabase(ConveyorBelt belt) throws SQLException {
        if (dbExecutor == null || dialect == null) {
            return;
        }
        String table = quotedTable();
        String updateSql = "UPDATE " + table + " SET "
                + "owner_uuid=?, world_name=?, "
                + "input_node_x=?, input_node_y=?, input_node_z=?, "
                + "output_node_x=?, output_node_y=?, output_node_z=?, "
                + "relay_nodes_json=?, cargo_frequency=?, detect_mode=?, theme=?, "
                + "speed_blocks_per_sec=?, enabled=?, created_at=? "
                + "WHERE id=?";
        String insertSql = "INSERT INTO " + table + " ("
                + "id, owner_uuid, world_name, "
                + "input_node_x, input_node_y, input_node_z, "
                + "output_node_x, output_node_y, output_node_z, "
                + "relay_nodes_json, cargo_frequency, detect_mode, theme, "
                + "speed_blocks_per_sec, enabled, created_at"
                + ") VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)";
        dbExecutor.withConnection(conn -> {
            int updated;
            try (PreparedStatement ps = conn.prepareStatement(updateSql)) {
                ps.setString(1, belt.ownerUuid().toString());
                ps.setString(2, belt.worldName());
                ps.setInt(3, belt.inputNode().x());
                ps.setInt(4, belt.inputNode().y());
                ps.setInt(5, belt.inputNode().z());
                ps.setInt(6, belt.outputNode().x());
                ps.setInt(7, belt.outputNode().y());
                ps.setInt(8, belt.outputNode().z());
                ps.setString(9, serializeRelayNodes(belt.relayNodes()));
                ps.setInt(10, belt.cargoFrequency());
                ps.setString(11, belt.detectMode().name());
                ps.setString(12, belt.theme().name());
                ps.setDouble(13, belt.speedBlocksPerSec());
                ps.setBoolean(14, belt.enabled());
                ps.setLong(15, belt.createdAt());
                ps.setString(16, belt.id());
                updated = ps.executeUpdate();
            }
            if (updated == 0) {
                try (PreparedStatement ps = conn.prepareStatement(insertSql)) {
                    ps.setString(1, belt.id());
                    ps.setString(2, belt.ownerUuid().toString());
                    ps.setString(3, belt.worldName());
                    ps.setInt(4, belt.inputNode().x());
                    ps.setInt(5, belt.inputNode().y());
                    ps.setInt(6, belt.inputNode().z());
                    ps.setInt(7, belt.outputNode().x());
                    ps.setInt(8, belt.outputNode().y());
                    ps.setInt(9, belt.outputNode().z());
                    ps.setString(10, serializeRelayNodes(belt.relayNodes()));
                    ps.setInt(11, belt.cargoFrequency());
                    ps.setString(12, belt.detectMode().name());
                    ps.setString(13, belt.theme().name());
                    ps.setDouble(14, belt.speedBlocksPerSec());
                    ps.setBoolean(15, belt.enabled());
                    ps.setLong(16, belt.createdAt());
                    ps.executeUpdate();
                }
            }
            return null;
        });
    }

    private void deleteFromDatabase(String beltId) throws SQLException {
        if (dbExecutor == null || dialect == null) {
            return;
        }
        String sql = "DELETE FROM " + quotedTable() + " WHERE id=?";
        dbExecutor.withConnection(conn -> {
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, beltId);
                ps.executeUpdate();
            }
            return null;
        });
    }

    private void loadFromYaml() {
        beltsById.clear();
        if (!yamlFallbackFile.exists()) {
            return;
        }
        YamlConfiguration yml = YamlConfiguration.loadConfiguration(yamlFallbackFile);
        ConfigurationSection root = yml.getConfigurationSection("conveyors");
        if (root == null) {
            return;
        }
        for (String id : root.getKeys(false)) {
            ConfigurationSection s = root.getConfigurationSection(id);
            if (s == null) continue;
            try {
                UUID owner = UUID.fromString(Objects.requireNonNull(s.getString("owner-uuid")));
                String world = Objects.requireNonNull(s.getString("world"));
                BlockPos input = new BlockPos(s.getInt("input.x"), s.getInt("input.y"), s.getInt("input.z"));
                BlockPos output = new BlockPos(s.getInt("output.x"), s.getInt("output.y"), s.getInt("output.z"));
                List<BlockPos> relays = deserializeRelayNodes(s.getString("relay-nodes-json", "[]"));
                int freq = s.getInt("cargo-frequency", 0);
                DetectMode mode = DetectMode.fromName(s.getString("detect-mode"));
                ConveyorTheme theme = ConveyorTheme.fromName(s.getString("theme"));
                double speed = s.getDouble("speed-blocks-per-sec", 3.5);
                boolean enabled = s.getBoolean("enabled", true);
                long createdAt = s.getLong("created-at", System.currentTimeMillis());
                beltsById.put(id, new ConveyorBelt(
                        id, owner, world, input, output, relays,
                        freq, mode, theme, speed, enabled, createdAt
                ));
            } catch (Exception ex) {
                logger.log(Level.WARNING, "跳過損毀的 YAML 輸送帶紀錄: " + id, ex);
            }
        }
    }

    private synchronized void saveToYaml(List<ConveyorBelt> snapshot) {
        YamlConfiguration yml = new YamlConfiguration();
        for (ConveyorBelt b : snapshot) {
            String p = "conveyors." + b.id() + ".";
            yml.set(p + "owner-uuid", b.ownerUuid().toString());
            yml.set(p + "world", b.worldName());
            yml.set(p + "input.x", b.inputNode().x());
            yml.set(p + "input.y", b.inputNode().y());
            yml.set(p + "input.z", b.inputNode().z());
            yml.set(p + "output.x", b.outputNode().x());
            yml.set(p + "output.y", b.outputNode().y());
            yml.set(p + "output.z", b.outputNode().z());
            yml.set(p + "relay-nodes-json", serializeRelayNodes(b.relayNodes()));
            yml.set(p + "cargo-frequency", b.cargoFrequency());
            yml.set(p + "detect-mode", b.detectMode().name());
            yml.set(p + "theme", b.theme().name());
            yml.set(p + "speed-blocks-per-sec", b.speedBlocksPerSec());
            yml.set(p + "enabled", b.enabled());
            yml.set(p + "created-at", b.createdAt());
        }
        try {
            File parent = yamlFallbackFile.getParentFile();
            if (parent != null && !parent.exists()) {
                parent.mkdirs();
            }
            yml.save(yamlFallbackFile);
        } catch (IOException ex) {
            logger.log(Level.WARNING, "儲存視覺輸送帶 YAML 失敗: " + yamlFallbackFile.getName(), ex);
        }
    }
}
