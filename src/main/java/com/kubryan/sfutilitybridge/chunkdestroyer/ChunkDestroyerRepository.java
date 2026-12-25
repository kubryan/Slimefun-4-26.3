package com.kubryan.sfutilitybridge.chunkdestroyer;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.chunkdestroyer.ChunkDestroyerModels.DestroyerMachine;
import com.kubryan.sfutilitybridge.chunkdestroyer.ChunkDestroyerModels.FilterMode;
import com.kubryan.sfutilitybridge.chunkdestroyer.ChunkDestroyerModels.MiningMode;
import com.kubryan.sfutilitybridge.chunkdestroyer.ChunkDestroyerModels.ScanCursor;
import com.kubryan.sfutilitybridge.database.AbstractRepository;
import com.kubryan.sfutilitybridge.database.DatabaseManager;
import com.kubryan.sfutilitybridge.database.DatabaseMigration;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.io.File;
import java.io.IOException;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.logging.Level;
import java.util.stream.Collectors;

/**
 * 區塊破壞器持久化存取層（優先共用 SQLite／MySQL，資料庫停用時自動降級存至 {@code chunk-destroyers.yml}）。
 * 完整保存每台機器的階級、模式、開關、自訂 Y 層、精準 X/Y/Z 掃描斷點、過濾名單與 27 格輸出槽物品。
 */
public final class ChunkDestroyerRepository extends AbstractRepository {

    private final SFUtilityBridge plugin;
    private final File fallbackFile;

    public ChunkDestroyerRepository(SFUtilityBridge plugin, DatabaseManager db) {
        super(db, "chunk_destroyer");
        this.plugin = plugin;
        this.fallbackFile = new File(plugin.getDataFolder(), "chunk-destroyers.yml");
    }

    @Override
    protected List<DatabaseMigration> defineMigrations() {
        return List.of(
                new DatabaseMigration() {
                    @Override
                    public String moduleId() {
                        return "chunk_destroyer";
                    }

                    @Override
                    public int version() {
                        return 1;
                    }

                    @Override
                    public String description() {
                        return "Create chunk_destroyers table";
                    }

                    @Override
                    public void migrate(MigrationContext context) throws SQLException {
                        String tbl = context.table("chunk_destroyers");
                        context.execute(
                                "CREATE TABLE IF NOT EXISTS " + tbl + " ("
                                        + "block_key VARCHAR(128) PRIMARY KEY, "
                                        + "world_name VARCHAR(64) NOT NULL, "
                                        + "x INT NOT NULL, "
                                        + "y INT NOT NULL, "
                                        + "z INT NOT NULL, "
                                        + "tier INT NOT NULL, "
                                        + "owner_uuid VARCHAR(36) NOT NULL, "
                                        + "running INT NOT NULL, "
                                        + "mining_mode VARCHAR(16) NOT NULL, "
                                        + "silk_touch INT NOT NULL, "
                                        + "drain_liquids INT NOT NULL, "
                                        + "seal_walls INT NOT NULL, "
                                        + "void_trash INT NOT NULL, "
                                        + "effects_enabled INT NOT NULL, "
                                        + "y_min INT NOT NULL, "
                                        + "y_max INT NOT NULL, "
                                        + "cursor_lx INT NOT NULL, "
                                        + "cursor_y INT NOT NULL, "
                                        + "cursor_lz INT NOT NULL, "
                                        + "completed INT NOT NULL, "
                                        + "total_mined BIGINT NOT NULL, "
                                        + "filter_mode VARCHAR(16) NOT NULL, "
                                        + "filter_materials TEXT, "
                                        + "output_blob TEXT"
                                        + ")"
                        );
                    }
                }
        );
    }

    public List<DestroyerMachine> loadAllSync() {
        if (isDatabaseAvailable()) {
            try {
                return db.withConnection(this::readAllFromDb);
            } catch (Throwable ex) {
                plugin.getLogger().log(Level.WARNING, "[ChunkDestroyer] 從資料庫讀取區塊破壞器失敗，降級讀取 YAML。", ex);
            }
        }
        return loadFromYaml();
    }

    public void saveAllSync(Collection<DestroyerMachine> machines) {
        List<MachineRow> rows = snapshotRows(machines);
        if (isDatabaseAvailable()) {
            try {
                db.inTransaction(conn -> {
                    writeAllToDb(conn, rows);
                    return null;
                });
                return;
            } catch (Throwable ex) {
                plugin.getLogger().log(Level.WARNING, "[ChunkDestroyer] 同步寫入資料庫失敗，降級存至 YAML。", ex);
            }
        }
        saveRowsToYaml(rows);
    }

    public void saveAllAsync(Collection<DestroyerMachine> machines) {
        List<MachineRow> rows = snapshotRows(machines);
        if (isDatabaseAvailable()) {
            db.serializedTransactionVoidAsync(moduleId(), conn -> writeAllToDb(conn, rows))
                    .exceptionally(ex -> {
                        plugin.getLogger().log(Level.WARNING, "[ChunkDestroyer] 非同步寫入資料庫失敗，降級存至 YAML。", ex);
                        saveRowsToYaml(rows);
                        return null;
                    });
        } else {
            saveRowsToYaml(rows);
        }
    }

    private record MachineRow(
            String blockKey, String worldName, int x, int y, int z, int tier,
            String ownerUuid, int running, String mode,
            int silkTouch, int drainLiquids, int sealWalls, int voidTrash, int effectsEnabled,
            int yMin, int yMax, int cursorLx, int cursorY, int cursorLz, int completed,
            long totalMined, String filterMode, String filterMaterials, String outputBlob
    ) {
    }

    private static List<MachineRow> snapshotRows(Collection<DestroyerMachine> machines) {
        List<MachineRow> out = new ArrayList<>(machines.size());
        for (DestroyerMachine m : machines) {
            String filterCsv = m.customFilterMaterials().stream()
                    .map(Enum::name)
                    .collect(Collectors.joining(","));
            out.add(new MachineRow(
                    m.blockKey(),
                    m.worldName(),
                    m.x(), m.y(), m.z(),
                    m.tier().level(),
                    m.ownerUuid().toString(),
                    m.isRunning() ? 1 : 0,
                    m.mode().name(),
                    m.isSilkTouch() ? 1 : 0,
                    m.isDrainLiquids() ? 1 : 0,
                    m.isSealLiquidWalls() ? 1 : 0,
                    m.isVoidDefaultTrash() ? 1 : 0,
                    m.isEffectsEnabled() ? 1 : 0,
                    m.yMin(), m.yMax(),
                    m.cursor().localX(), m.cursor().y(), m.cursor().localZ(),
                    m.isCompleted() ? 1 : 0,
                    m.totalMined(),
                    m.filterMode().name(),
                    filterCsv,
                    encodeItems(m.outputSlots())
            ));
        }
        return out;
    }

    private List<DestroyerMachine> readAllFromDb(Connection conn) throws SQLException {
        List<DestroyerMachine> out = new ArrayList<>();
        String sql = "SELECT block_key, world_name, x, y, z, tier, owner_uuid, running, mining_mode, "
                + "silk_touch, drain_liquids, seal_walls, void_trash, effects_enabled, "
                + "y_min, y_max, cursor_lx, cursor_y, cursor_lz, completed, total_mined, "
                + "filter_mode, filter_materials, output_blob FROM " + table("chunk_destroyers");
        try (PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                DestroyerMachine m = hydrateRow(
                        rs.getString("world_name"),
                        rs.getInt("x"), rs.getInt("y"), rs.getInt("z"),
                        rs.getInt("tier"),
                        rs.getString("owner_uuid"),
                        rs.getInt("running") == 1,
                        rs.getString("mining_mode"),
                        rs.getInt("silk_touch") == 1,
                        rs.getInt("drain_liquids") == 1,
                        rs.getInt("seal_walls") == 1,
                        rs.getInt("void_trash") == 1,
                        rs.getInt("effects_enabled") == 1,
                        rs.getInt("y_min"), rs.getInt("y_max"),
                        rs.getInt("cursor_lx"), rs.getInt("cursor_y"), rs.getInt("cursor_lz"),
                        rs.getInt("completed") == 1,
                        rs.getLong("total_mined"),
                        rs.getString("filter_mode"),
                        rs.getString("filter_materials"),
                        rs.getString("output_blob")
                );
                if (m != null) {
                    out.add(m);
                }
            }
        }
        return out;
    }

    private void writeAllToDb(Connection conn, List<MachineRow> rows) throws SQLException {
        String tbl = table("chunk_destroyers");
        try (PreparedStatement del = conn.prepareStatement("DELETE FROM " + tbl)) {
            del.executeUpdate();
        }
        if (rows.isEmpty()) {
            return;
        }
        String ins = "INSERT INTO " + tbl + " ("
                + "block_key, world_name, x, y, z, tier, owner_uuid, running, mining_mode, "
                + "silk_touch, drain_liquids, seal_walls, void_trash, effects_enabled, "
                + "y_min, y_max, cursor_lx, cursor_y, cursor_lz, completed, total_mined, "
                + "filter_mode, filter_materials, output_blob"
                + ") VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)";
        try (PreparedStatement ps = conn.prepareStatement(ins)) {
            for (MachineRow r : rows) {
                ps.setString(1, r.blockKey);
                ps.setString(2, r.worldName);
                ps.setInt(3, r.x);
                ps.setInt(4, r.y);
                ps.setInt(5, r.z);
                ps.setInt(6, r.tier);
                ps.setString(7, r.ownerUuid);
                ps.setInt(8, r.running);
                ps.setString(9, r.mode);
                ps.setInt(10, r.silkTouch);
                ps.setInt(11, r.drainLiquids);
                ps.setInt(12, r.sealWalls);
                ps.setInt(13, r.voidTrash);
                ps.setInt(14, r.effectsEnabled);
                ps.setInt(15, r.yMin);
                ps.setInt(16, r.yMax);
                ps.setInt(17, r.cursorLx);
                ps.setInt(18, r.cursorY);
                ps.setInt(19, r.cursorLz);
                ps.setInt(20, r.completed);
                ps.setLong(21, r.totalMined);
                ps.setString(22, r.filterMode);
                ps.setString(23, r.filterMaterials);
                ps.setString(24, r.outputBlob);
                ps.addBatch();
            }
            ps.executeBatch();
        }
    }

    private List<DestroyerMachine> loadFromYaml() {
        List<DestroyerMachine> out = new ArrayList<>();
        if (!fallbackFile.exists()) {
            return out;
        }
        YamlConfiguration yml = YamlConfiguration.loadConfiguration(fallbackFile);
        ConfigurationSection root = yml.getConfigurationSection("machines");
        if (root == null) {
            return out;
        }
        for (String key : root.getKeys(false)) {
            ConfigurationSection s = root.getConfigurationSection(key);
            if (s == null) continue;
            DestroyerMachine m = hydrateRow(
                    s.getString("world", "world"),
                    s.getInt("x"), s.getInt("y"), s.getInt("z"),
                    s.getInt("tier", 1),
                    s.getString("owner", ""),
                    s.getBoolean("running", false),
                    s.getString("mode", "CLEAR"),
                    s.getBoolean("silk-touch", false),
                    s.getBoolean("drain-liquids", false),
                    s.getBoolean("seal-walls", false),
                    s.getBoolean("void-trash", true),
                    s.getBoolean("effects-enabled", true),
                    s.getInt("y-min", -64), s.getInt("y-max", 64),
                    s.getInt("cursor-lx", 0), s.getInt("cursor-y", 64), s.getInt("cursor-lz", 0),
                    s.getBoolean("completed", false),
                    s.getLong("total-mined", 0L),
                    s.getString("filter-mode", "VOID_LIST"),
                    s.getString("filter-materials", ""),
                    s.getString("output-blob", "")
            );
            if (m != null) {
                out.add(m);
            }
        }
        return out;
    }

    private void saveRowsToYaml(List<MachineRow> rows) {
        YamlConfiguration yml = new YamlConfiguration();
        for (MachineRow r : rows) {
            String safeKey = r.blockKey.replace(':', '_');
            String p = "machines." + safeKey + ".";
            yml.set(p + "world", r.worldName);
            yml.set(p + "x", r.x);
            yml.set(p + "y", r.y);
            yml.set(p + "z", r.z);
            yml.set(p + "tier", r.tier);
            yml.set(p + "owner", r.ownerUuid);
            yml.set(p + "running", r.running == 1);
            yml.set(p + "mode", r.mode);
            yml.set(p + "silk-touch", r.silkTouch == 1);
            yml.set(p + "drain-liquids", r.drainLiquids == 1);
            yml.set(p + "seal-walls", r.sealWalls == 1);
            yml.set(p + "void-trash", r.voidTrash == 1);
            yml.set(p + "effects-enabled", r.effectsEnabled == 1);
            yml.set(p + "y-min", r.yMin);
            yml.set(p + "y-max", r.yMax);
            yml.set(p + "cursor-lx", r.cursorLx);
            yml.set(p + "cursor-y", r.cursorY);
            yml.set(p + "cursor-lz", r.cursorLz);
            yml.set(p + "completed", r.completed == 1);
            yml.set(p + "total-mined", r.totalMined);
            yml.set(p + "filter-mode", r.filterMode);
            yml.set(p + "filter-materials", r.filterMaterials);
            yml.set(p + "output-blob", r.outputBlob);
        }
        try {
            if (fallbackFile.getParentFile() != null) {
                fallbackFile.getParentFile().mkdirs();
            }
            yml.save(fallbackFile);
        } catch (IOException ex) {
            plugin.getLogger().log(Level.WARNING, "[ChunkDestroyer] 儲存備援 YAML 失敗", ex);
        }
    }

    private static @Nullable DestroyerMachine hydrateRow(
            String worldName, int x, int y, int z, int tierLvl, String ownerRaw,
            boolean running, String modeRaw, boolean silk, boolean drain, boolean seal,
            boolean voidTrash, boolean effects, int yMin, int yMax,
            int clx, int cy, int clz, boolean completed, long totalMined,
            String filterModeRaw, @Nullable String filterCsv, @Nullable String outputBlob
    ) {
        ChunkDestroyerTier tier = ChunkDestroyerTier.fromLevel(tierLvl);
        if (tier == null || worldName == null || worldName.isBlank()) {
            return null;
        }
        UUID owner;
        try {
            owner = UUID.fromString(ownerRaw);
        } catch (IllegalArgumentException ex) {
            return null;
        }
        DestroyerMachine m = new DestroyerMachine(worldName, x, y, z, tier, owner, yMin);
        m.setYRange(yMin, yMax);
        m.setRunning(running);
        m.setMode(MiningMode.parse(modeRaw));
        m.setSilkTouch(silk);
        m.setDrainLiquids(drain);
        m.setSealLiquidWalls(seal);
        m.setVoidDefaultTrash(voidTrash);
        m.setEffectsEnabled(effects);
        m.setCursor(new ScanCursor(Math.clamp(clx, 0, 15), cy, Math.clamp(clz, 0, 15), completed));
        m.setTotalMined(totalMined);
        m.setFilterMode(FilterMode.parse(filterModeRaw));
        if (filterCsv != null && !filterCsv.isBlank()) {
            Set<Material> filter = m.customFilterMaterials();
            for (String token : filterCsv.split(",")) {
                Material mat = Material.matchMaterial(token.trim());
                if (mat != null && !mat.isAir() && filter.size() < ChunkDestroyerModels.MAX_CUSTOM_FILTER_ENTRIES) {
                    filter.add(mat);
                }
            }
        }
        decodeItemsInto(outputBlob, m.outputSlots());
        m.clearDirty();
        return m;
    }

    private static String encodeItems(ItemStack[] items) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < items.length; i++) {
            if (i > 0) sb.append(';');
            ItemStack st = items[i];
            if (st != null && !st.getType().isAir() && st.getAmount() > 0) {
                try {
                    sb.append(Base64.getEncoder().encodeToString(st.serializeAsBytes()));
                } catch (Throwable ignored) {
                }
            }
        }
        return sb.toString();
    }

    private static void decodeItemsInto(@Nullable String blob, ItemStack[] dest) {
        if (blob == null || blob.isEmpty()) {
            return;
        }
        String[] parts = blob.split(";", -1);
        int limit = Math.min(parts.length, dest.length);
        for (int i = 0; i < limit; i++) {
            if (parts[i].isEmpty()) {
                dest[i] = null;
                continue;
            }
            try {
                byte[] bytes = Base64.getDecoder().decode(parts[i]);
                dest[i] = ItemStack.deserializeBytes(bytes);
            } catch (Throwable ignored) {
                dest[i] = null;
            }
        }
    }
}
