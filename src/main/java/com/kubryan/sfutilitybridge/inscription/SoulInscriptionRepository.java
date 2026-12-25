package com.kubryan.sfutilitybridge.inscription;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.database.AbstractRepository;
import com.kubryan.sfutilitybridge.database.DatabaseManager;
import com.kubryan.sfutilitybridge.database.DatabaseMigration;
import com.kubryan.sfutilitybridge.inscription.SoulInscriptionModels.ForgeSession;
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
import java.util.UUID;
import java.util.logging.Level;

/**
 * 鑄魂銘刻台進行中工作階段資料庫存取層（優先共用 SQLite／MySQL，停用時降級至 soul-inscription-forges.yml）。
 * <p>確保重啟或斷服時鎖定中之基底／來源／成品裝備不遺失、不複製。</p>
 */
public final class SoulInscriptionRepository extends AbstractRepository {

    private final SFUtilityBridge plugin;
    private final File fallbackFile;

    public SoulInscriptionRepository(SFUtilityBridge plugin, DatabaseManager db) {
        super(db, "soul_inscription");
        this.plugin = plugin;
        this.fallbackFile = new File(plugin.getDataFolder(), "soul-inscription-forges.yml");
    }

    @Override
    protected List<DatabaseMigration> defineMigrations() {
        return List.of(
                new DatabaseMigration() {
                    @Override
                    public String moduleId() {
                        return "soul_inscription";
                    }

                    @Override
                    public int version() {
                        return 1;
                    }

                    @Override
                    public String description() {
                        return "Create soul_forge_sessions table";
                    }

                    @Override
                    public void migrate(MigrationContext context) throws SQLException {
                        String tbl = context.table("soul_forge_sessions");
                        context.execute(
                                "CREATE TABLE IF NOT EXISTS " + tbl + " ("
                                        + "block_key VARCHAR(128) PRIMARY KEY, "
                                        + "world_name VARCHAR(64) NOT NULL, "
                                        + "x INT NOT NULL, "
                                        + "y INT NOT NULL, "
                                        + "z INT NOT NULL, "
                                        + "owner_uuid VARCHAR(36) NOT NULL, "
                                        + "base_item_b64 TEXT, "
                                        + "source_item_b64 TEXT, "
                                        + "output_item_b64 TEXT, "
                                        + "progress_ticks INT NOT NULL, "
                                        + "total_ticks INT NOT NULL, "
                                        + "running INT NOT NULL"
                                        + ")"
                        );
                    }
                }
        );
    }

    public List<ForgeSession> loadAllSync() {
        if (isDatabaseAvailable()) {
            try {
                return db.withConnection(this::readAllFromDb);
            } catch (Throwable ex) {
                plugin.getLogger().log(Level.WARNING, "[SoulInscription] 從資料庫讀取鑄魂工作階段失敗，降級讀取 YAML。", ex);
            }
        }
        return loadFromYaml();
    }

    public void saveAllAsync(Collection<ForgeSession> sessions) {
        List<ForgeSession> snap = snapshot(sessions);
        if (isDatabaseAvailable()) {
            db.serializedTransactionVoidAsync(moduleId(), conn -> writeAllToDb(conn, snap))
                    .exceptionally(ex -> {
                        plugin.getLogger().log(Level.WARNING, "[SoulInscription] 非同步寫入資料庫失敗，降級存至 YAML。", ex);
                        saveToYaml(snap);
                        return null;
                    });
            return;
        }
        plugin.getServer().getScheduler().runTaskAsynchronously(plugin, () -> saveToYaml(snap));
    }

    public void saveAllSync(Collection<ForgeSession> sessions) {
        List<ForgeSession> snap = snapshot(sessions);
        if (isDatabaseAvailable()) {
            try {
                db.inTransaction(conn -> {
                    writeAllToDb(conn, snap);
                    return null;
                });
                return;
            } catch (Throwable ex) {
                plugin.getLogger().log(Level.WARNING, "[SoulInscription] 同步寫入資料庫失敗，降級存至 YAML。", ex);
            }
        }
        saveToYaml(snap);
    }

    private List<ForgeSession> readAllFromDb(Connection conn) throws SQLException {
        List<ForgeSession> list = new ArrayList<>();
        String sql = "SELECT block_key, world_name, x, y, z, owner_uuid, base_item_b64, source_item_b64, "
                + "output_item_b64, progress_ticks, total_ticks, running FROM " + table("soul_forge_sessions");
        try (PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                try {
                    UUID owner = UUID.fromString(rs.getString("owner_uuid"));
                    list.add(new ForgeSession(
                            rs.getString("block_key"),
                            rs.getString("world_name"),
                            rs.getInt("x"),
                            rs.getInt("y"),
                            rs.getInt("z"),
                            owner,
                            decodeItem(rs.getString("base_item_b64")),
                            decodeItem(rs.getString("source_item_b64")),
                            decodeItem(rs.getString("output_item_b64")),
                            rs.getInt("progress_ticks"),
                            rs.getInt("total_ticks"),
                            rs.getInt("running") != 0
                    ));
                } catch (Exception ignored) {
                    // 略過損毀資料列
                }
            }
        }
        return list;
    }

    private void writeAllToDb(Connection conn, List<ForgeSession> snap) throws SQLException {
        String tbl = table("soul_forge_sessions");
        try (PreparedStatement del = conn.prepareStatement("DELETE FROM " + tbl)) {
            del.executeUpdate();
        }
        if (snap.isEmpty()) {
            return;
        }
        String ins = "INSERT INTO " + tbl
                + " (block_key, world_name, x, y, z, owner_uuid, base_item_b64, source_item_b64, "
                + "output_item_b64, progress_ticks, total_ticks, running) "
                + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)";
        try (PreparedStatement ps = conn.prepareStatement(ins)) {
            for (ForgeSession s : snap) {
                ps.setString(1, s.getBlockKey());
                ps.setString(2, s.getWorldName());
                ps.setInt(3, s.getX());
                ps.setInt(4, s.getY());
                ps.setInt(5, s.getZ());
                ps.setString(6, s.getOwnerUuid().toString());
                ps.setString(7, encodeItem(s.getBaseItem()));
                ps.setString(8, encodeItem(s.getSourceItem()));
                ps.setString(9, encodeItem(s.getOutputItem()));
                ps.setInt(10, s.getProgressTicks());
                ps.setInt(11, s.getTotalTicks());
                ps.setInt(12, s.isRunning() ? 1 : 0);
                ps.addBatch();
            }
            ps.executeBatch();
        }
    }

    private List<ForgeSession> loadFromYaml() {
        List<ForgeSession> list = new ArrayList<>();
        if (!fallbackFile.exists()) {
            return list;
        }
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(fallbackFile);
        ConfigurationSection root = yaml.getConfigurationSection("sessions");
        if (root == null) {
            return list;
        }
        for (String key : root.getKeys(false)) {
            ConfigurationSection sec = root.getConfigurationSection(key);
            if (sec == null) continue;
            try {
                String world = sec.getString("world", "world");
                int x = sec.getInt("x");
                int y = sec.getInt("y");
                int z = sec.getInt("z");
                UUID owner = UUID.fromString(sec.getString("owner-uuid", ""));
                list.add(new ForgeSession(
                        SoulInscriptionModels.makeBlockKey(world, x, y, z),
                        world, x, y, z, owner,
                        decodeItem(sec.getString("base-b64")),
                        decodeItem(sec.getString("source-b64")),
                        decodeItem(sec.getString("output-b64")),
                        sec.getInt("progress-ticks", 0),
                        sec.getInt("total-ticks", 40),
                        sec.getBoolean("running", false)
                ));
            } catch (Exception ignored) {
                // 略過無效條目
            }
        }
        return list;
    }

    private synchronized void saveToYaml(List<ForgeSession> snap) {
        YamlConfiguration yaml = new YamlConfiguration();
        int idx = 0;
        for (ForgeSession s : snap) {
            String base = "sessions.s" + (idx++);
            yaml.set(base + ".world", s.getWorldName());
            yaml.set(base + ".x", s.getX());
            yaml.set(base + ".y", s.getY());
            yaml.set(base + ".z", s.getZ());
            yaml.set(base + ".owner-uuid", s.getOwnerUuid().toString());
            yaml.set(base + ".base-b64", encodeItem(s.getBaseItem()));
            yaml.set(base + ".source-b64", encodeItem(s.getSourceItem()));
            yaml.set(base + ".output-b64", encodeItem(s.getOutputItem()));
            yaml.set(base + ".progress-ticks", s.getProgressTicks());
            yaml.set(base + ".total-ticks", s.getTotalTicks());
            yaml.set(base + ".running", s.isRunning());
        }
        try {
            if (!fallbackFile.getParentFile().exists()) {
                //noinspection ResultOfMethodCallIgnored
                fallbackFile.getParentFile().mkdirs();
            }
            yaml.save(fallbackFile);
        } catch (IOException ex) {
            plugin.getLogger().log(Level.WARNING, "[SoulInscription] 寫入 soul-inscription-forges.yml 失敗", ex);
        }
    }

    private static List<ForgeSession> snapshot(Collection<ForgeSession> sessions) {
        List<ForgeSession> out = new ArrayList<>(sessions.size());
        for (ForgeSession s : sessions) {
            if (s.hasAnyItem() || s.isRunning()) {
                out.add(s.copySnapshot());
            }
        }
        return out;
    }

    private static @Nullable String encodeItem(@Nullable ItemStack item) {
        if (item == null || item.getType().isAir()) {
            return null;
        }
        return Base64.getEncoder().encodeToString(item.serializeAsBytes());
    }

    private static @Nullable ItemStack decodeItem(@Nullable String b64) {
        if (b64 == null || b64.isBlank()) {
            return null;
        }
        try {
            return ItemStack.deserializeBytes(Base64.getDecoder().decode(b64));
        } catch (Throwable ex) {
            return null;
        }
    }
}
