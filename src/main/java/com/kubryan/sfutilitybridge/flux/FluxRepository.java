package com.kubryan.sfutilitybridge.flux;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.database.AbstractRepository;
import com.kubryan.sfutilitybridge.database.DatabaseManager;
import com.kubryan.sfutilitybridge.database.DatabaseMigration;
import com.kubryan.sfutilitybridge.flux.FluxModels.FluxAccessMode;
import com.kubryan.sfutilitybridge.flux.FluxModels.FluxColor;
import com.kubryan.sfutilitybridge.flux.FluxModels.FluxNetwork;
import com.kubryan.sfutilitybridge.flux.FluxModels.FluxNode;
import com.kubryan.sfutilitybridge.flux.FluxModels.FluxNodeType;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import java.util.logging.Level;

/**
 * 通量無線電力網路資料庫存取層（優先共用 SQLite／MySQL，資料庫停用時自動降級至 flux-networks.yml）。
 */
public final class FluxRepository extends AbstractRepository {

    public record LoadedData(List<FluxNetwork> networks, List<FluxNode> nodes) {
    }

    private final SFUtilityBridge plugin;
    private final File fallbackFile;

    public FluxRepository(SFUtilityBridge plugin, DatabaseManager db) {
        super(db, "flux_energy");
        this.plugin = plugin;
        this.fallbackFile = new File(plugin.getDataFolder(), "flux-networks.yml");
    }

    @Override
    protected List<DatabaseMigration> defineMigrations() {
        return List.of(
                new DatabaseMigration() {
                    @Override
                    public String moduleId() {
                        return "flux_energy";
                    }

                    @Override
                    public int version() {
                        return 1;
                    }

                    @Override
                    public String description() {
                        return "Create flux_networks and flux_nodes tables";
                    }

                    @Override
                    public void migrate(MigrationContext context) throws SQLException {
                        String netTbl = context.table("flux_networks");
                        String nodeTbl = context.table("flux_nodes");
                        context.execute(
                                "CREATE TABLE IF NOT EXISTS " + netTbl + " ("
                                        + "network_id VARCHAR(36) PRIMARY KEY, "
                                        + "owner_uuid VARCHAR(36) NOT NULL, "
                                        + "owner_name VARCHAR(32) NOT NULL, "
                                        + "name VARCHAR(32) NOT NULL, "
                                        + "color VARCHAR(16) NOT NULL, "
                                        + "access_mode VARCHAR(16) NOT NULL, "
                                        + "password_hash VARCHAR(160), "
                                        + "buffer_energy BIGINT NOT NULL, "
                                        + "controller_key VARCHAR(128), "
                                        + "controller_enabled INT NOT NULL, "
                                        + "members_json TEXT, "
                                        + "created_at BIGINT NOT NULL"
                                        + ")"
                        );
                        context.execute(
                                "CREATE TABLE IF NOT EXISTS " + nodeTbl + " ("
                                        + "block_key VARCHAR(128) PRIMARY KEY, "
                                        + "world_name VARCHAR(64) NOT NULL, "
                                        + "x INT NOT NULL, "
                                        + "y INT NOT NULL, "
                                        + "z INT NOT NULL, "
                                        + "node_type VARCHAR(16) NOT NULL, "
                                        + "owner_uuid VARCHAR(36) NOT NULL, "
                                        + "network_id VARCHAR(36), "
                                        + "label VARCHAR(48) NOT NULL, "
                                        + "enabled INT NOT NULL, "
                                        + "priority INT NOT NULL, "
                                        + "transfer_limit INT NOT NULL"
                                        + ")"
                        );
                    }
                }
        );
    }

    public LoadedData loadAllSync() {
        if (isDatabaseAvailable()) {
            try {
                return db.withConnection(this::readAllFromDb);
            } catch (Throwable ex) {
                plugin.getLogger().log(Level.WARNING, "[Flux] 從資料庫讀取通量無線電力資料失敗，改讀 YAML 備援。", ex);
            }
        }
        return loadFromYaml();
    }

    public void saveAllAsync(Collection<FluxNetwork> networks, Collection<FluxNode> nodes) {
        List<FluxNetwork> netSnap = snapshotNetworks(networks);
        List<FluxNode> nodeSnap = snapshotNodes(nodes);
        if (isDatabaseAvailable()) {
            db.serializedTransactionVoidAsync(moduleId(), conn -> writeAllToDb(conn, netSnap, nodeSnap))
                    .exceptionally(ex -> {
                        plugin.getLogger().log(Level.WARNING, "[Flux] 非同步寫入通量電力資料庫失敗，降級寫入 YAML。", ex);
                        saveToYaml(netSnap, nodeSnap);
                        return null;
                    });
            return;
        }
        plugin.getServer().getScheduler().runTaskAsynchronously(plugin, () -> saveToYaml(netSnap, nodeSnap));
    }

    public void saveAllSync(Collection<FluxNetwork> networks, Collection<FluxNode> nodes) {
        List<FluxNetwork> netSnap = snapshotNetworks(networks);
        List<FluxNode> nodeSnap = snapshotNodes(nodes);
        if (isDatabaseAvailable()) {
            try {
                db.inTransaction(conn -> {
                    writeAllToDb(conn, netSnap, nodeSnap);
                    return null;
                });
                return;
            } catch (Throwable ex) {
                plugin.getLogger().log(Level.WARNING, "[Flux] 同步寫入通量電力資料庫失敗，降級寫入 YAML。", ex);
            }
        }
        saveToYaml(netSnap, nodeSnap);
    }

    private LoadedData readAllFromDb(Connection conn) throws SQLException {
        List<FluxNetwork> nets = new ArrayList<>();
        List<FluxNode> nodes = new ArrayList<>();

        String netSql = "SELECT network_id, owner_uuid, owner_name, name, color, access_mode, password_hash, "
                + "buffer_energy, controller_key, controller_enabled, members_json, created_at FROM "
                + table("flux_networks");
        try (PreparedStatement ps = conn.prepareStatement(netSql);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                try {
                    UUID netId = UUID.fromString(rs.getString("network_id"));
                    UUID owner = UUID.fromString(rs.getString("owner_uuid"));
                    FluxNetwork net = new FluxNetwork(
                            netId,
                            owner,
                            rs.getString("owner_name"),
                            rs.getString("name"),
                            FluxColor.fromName(rs.getString("color")),
                            FluxAccessMode.fromName(rs.getString("access_mode")),
                            rs.getString("password_hash"),
                            rs.getLong("buffer_energy"),
                            rs.getString("controller_key"),
                            rs.getInt("controller_enabled") != 0,
                            FluxModels.deserializeMemberUuids(rs.getString("members_json")),
                            rs.getLong("created_at")
                    );
                    nets.add(net);
                } catch (IllegalArgumentException ignored) {
                    // 略過損毀資料列
                }
            }
        }

        String nodeSql = "SELECT block_key, world_name, x, y, z, node_type, owner_uuid, network_id, label, "
                + "enabled, priority, transfer_limit FROM " + table("flux_nodes");
        try (PreparedStatement ps = conn.prepareStatement(nodeSql);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                try {
                    UUID owner = UUID.fromString(rs.getString("owner_uuid"));
                    String netRaw = rs.getString("network_id");
                    UUID netId = (netRaw != null && !netRaw.isBlank()) ? UUID.fromString(netRaw) : null;
                    FluxNode node = new FluxNode(
                            rs.getString("block_key"),
                            rs.getString("world_name"),
                            rs.getInt("x"),
                            rs.getInt("y"),
                            rs.getInt("z"),
                            FluxNodeType.fromName(rs.getString("node_type")),
                            owner,
                            netId,
                            rs.getString("label"),
                            rs.getInt("enabled") != 0,
                            rs.getInt("priority"),
                            rs.getInt("transfer_limit")
                    );
                    nodes.add(node);
                } catch (IllegalArgumentException ignored) {
                    // 略過損毀資料列
                }
            }
        }
        return new LoadedData(nets, nodes);
    }

    private void writeAllToDb(Connection conn, List<FluxNetwork> nets, List<FluxNode> nodes) throws SQLException {
        String netTbl = table("flux_networks");
        String nodeTbl = table("flux_nodes");
        try (PreparedStatement delNets = conn.prepareStatement("DELETE FROM " + netTbl);
             PreparedStatement delNodes = conn.prepareStatement("DELETE FROM " + nodeTbl)) {
            delNets.executeUpdate();
            delNodes.executeUpdate();
        }

        if (!nets.isEmpty()) {
            String insNet = "INSERT INTO " + netTbl
                    + " (network_id, owner_uuid, owner_name, name, color, access_mode, password_hash, "
                    + "buffer_energy, controller_key, controller_enabled, members_json, created_at) "
                    + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)";
            try (PreparedStatement ps = conn.prepareStatement(insNet)) {
                for (FluxNetwork net : nets) {
                    ps.setString(1, net.getNetworkId().toString());
                    ps.setString(2, net.getOwnerUuid().toString());
                    ps.setString(3, net.getOwnerName());
                    ps.setString(4, net.getName());
                    ps.setString(5, net.getColor().name());
                    ps.setString(6, net.getAccessMode().name());
                    ps.setString(7, net.getPasswordHash());
                    ps.setLong(8, net.getBufferEnergy());
                    ps.setString(9, net.getControllerBlockKey());
                    ps.setInt(10, net.isControllerEnabled() ? 1 : 0);
                    ps.setString(11, FluxModels.serializeMemberUuids(net.getAuthorizedMembersView()));
                    ps.setLong(12, net.getCreatedAt());
                    ps.addBatch();
                }
                ps.executeBatch();
            }
        }

        if (!nodes.isEmpty()) {
            String insNode = "INSERT INTO " + nodeTbl
                    + " (block_key, world_name, x, y, z, node_type, owner_uuid, network_id, label, "
                    + "enabled, priority, transfer_limit) "
                    + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)";
            try (PreparedStatement ps = conn.prepareStatement(insNode)) {
                for (FluxNode node : nodes) {
                    ps.setString(1, node.getBlockKey());
                    ps.setString(2, node.getWorldName());
                    ps.setInt(3, node.getX());
                    ps.setInt(4, node.getY());
                    ps.setInt(5, node.getZ());
                    ps.setString(6, node.getNodeType().name());
                    ps.setString(7, node.getOwnerUuid().toString());
                    ps.setString(8, node.getNetworkId() != null ? node.getNetworkId().toString() : null);
                    ps.setString(9, node.getLabel());
                    ps.setInt(10, node.isEnabled() ? 1 : 0);
                    ps.setInt(11, node.getPriority());
                    ps.setInt(12, node.getTransferLimit());
                    ps.addBatch();
                }
                ps.executeBatch();
            }
        }
    }

    private LoadedData loadFromYaml() {
        List<FluxNetwork> nets = new ArrayList<>();
        List<FluxNode> nodes = new ArrayList<>();
        if (!fallbackFile.exists()) {
            return new LoadedData(nets, nodes);
        }
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(fallbackFile);
        ConfigurationSection netRoot = yaml.getConfigurationSection("networks");
        if (netRoot != null) {
            for (String idKey : netRoot.getKeys(false)) {
                ConfigurationSection sec = netRoot.getConfigurationSection(idKey);
                if (sec == null) {
                    continue;
                }
                try {
                    UUID netId = UUID.fromString(idKey);
                    UUID owner = UUID.fromString(sec.getString("owner-uuid", ""));
                    nets.add(new FluxNetwork(
                            netId,
                            owner,
                            sec.getString("owner-name", "Unknown"),
                            sec.getString("name", "通量網路"),
                            FluxColor.fromName(sec.getString("color", "RED")),
                            FluxAccessMode.fromName(sec.getString("access-mode", "PRIVATE")),
                            sec.getString("password-hash", null),
                            sec.getLong("buffer-energy", 0L),
                            sec.getString("controller-key", null),
                            sec.getBoolean("controller-enabled", true),
                            FluxModels.deserializeMemberUuids(sec.getString("members", "")),
                            sec.getLong("created-at", System.currentTimeMillis())
                    ));
                } catch (IllegalArgumentException ignored) {
                    // 略過無效條目
                }
            }
        }

        ConfigurationSection nodeRoot = yaml.getConfigurationSection("nodes");
        if (nodeRoot != null) {
            for (String idx : nodeRoot.getKeys(false)) {
                ConfigurationSection sec = nodeRoot.getConfigurationSection(idx);
                if (sec == null) {
                    continue;
                }
                try {
                    String world = sec.getString("world", "world");
                    int x = sec.getInt("x");
                    int y = sec.getInt("y");
                    int z = sec.getInt("z");
                    UUID owner = UUID.fromString(sec.getString("owner-uuid", ""));
                    String netRaw = sec.getString("network-id", null);
                    UUID netId = (netRaw != null && !netRaw.isBlank()) ? UUID.fromString(netRaw) : null;
                    nodes.add(new FluxNode(
                            FluxModels.makeBlockKey(world, x, y, z),
                            world, x, y, z,
                            FluxNodeType.fromName(sec.getString("node-type", "POINT")),
                            owner,
                            netId,
                            sec.getString("label", ""),
                            sec.getBoolean("enabled", true),
                            sec.getInt("priority", 0),
                            sec.getInt("transfer-limit", 0)
                    ));
                } catch (IllegalArgumentException ignored) {
                    // 略過無效條目
                }
            }
        }
        return new LoadedData(nets, nodes);
    }

    private synchronized void saveToYaml(List<FluxNetwork> nets, List<FluxNode> nodes) {
        YamlConfiguration yaml = new YamlConfiguration();
        for (FluxNetwork net : nets) {
            String base = "networks." + net.getNetworkId();
            yaml.set(base + ".owner-uuid", net.getOwnerUuid().toString());
            yaml.set(base + ".owner-name", net.getOwnerName());
            yaml.set(base + ".name", net.getName());
            yaml.set(base + ".color", net.getColor().name());
            yaml.set(base + ".access-mode", net.getAccessMode().name());
            yaml.set(base + ".password-hash", net.getPasswordHash());
            yaml.set(base + ".buffer-energy", net.getBufferEnergy());
            yaml.set(base + ".controller-key", net.getControllerBlockKey());
            yaml.set(base + ".controller-enabled", net.isControllerEnabled());
            yaml.set(base + ".members", FluxModels.serializeMemberUuids(net.getAuthorizedMembersView()));
            yaml.set(base + ".created-at", net.getCreatedAt());
        }
        int idx = 0;
        for (FluxNode node : nodes) {
            String base = "nodes.n" + (idx++);
            yaml.set(base + ".world", node.getWorldName());
            yaml.set(base + ".x", node.getX());
            yaml.set(base + ".y", node.getY());
            yaml.set(base + ".z", node.getZ());
            yaml.set(base + ".node-type", node.getNodeType().name());
            yaml.set(base + ".owner-uuid", node.getOwnerUuid().toString());
            yaml.set(base + ".network-id", node.getNetworkId() != null ? node.getNetworkId().toString() : null);
            yaml.set(base + ".label", node.getLabel());
            yaml.set(base + ".enabled", node.isEnabled());
            yaml.set(base + ".priority", node.getPriority());
            yaml.set(base + ".transfer-limit", node.getTransferLimit());
        }
        try {
            if (!fallbackFile.getParentFile().exists()) {
                //noinspection ResultOfMethodCallIgnored
                fallbackFile.getParentFile().mkdirs();
            }
            yaml.save(fallbackFile);
        } catch (IOException ex) {
            plugin.getLogger().log(Level.WARNING, "[Flux] 寫入 flux-networks.yml 失敗", ex);
        }
    }

    private static List<FluxNetwork> snapshotNetworks(Collection<FluxNetwork> networks) {
        List<FluxNetwork> out = new ArrayList<>(networks.size());
        for (FluxNetwork net : networks) {
            out.add(net.copySnapshot());
        }
        return out;
    }

    private static List<FluxNode> snapshotNodes(Collection<FluxNode> nodes) {
        List<FluxNode> out = new ArrayList<>(nodes.size());
        for (FluxNode node : nodes) {
            out.add(node.copySnapshot());
        }
        return out;
    }
}
