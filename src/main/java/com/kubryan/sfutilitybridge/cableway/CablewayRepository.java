package com.kubryan.sfutilitybridge.cableway;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.cableway.CablewayModels.AccessPolicy;
import com.kubryan.sfutilitybridge.cableway.CablewayModels.CableStyle;
import com.kubryan.sfutilitybridge.cableway.CablewayModels.CablewayLine;
import com.kubryan.sfutilitybridge.cableway.CablewayModels.CablewayNode;
import com.kubryan.sfutilitybridge.cableway.CablewayModels.CarTheme;
import com.kubryan.sfutilitybridge.cableway.CablewayModels.CargoPhase;
import com.kubryan.sfutilitybridge.cableway.CablewayModels.DispatchMode;
import com.kubryan.sfutilitybridge.cableway.CablewayModels.NodeType;
import com.kubryan.sfutilitybridge.cableway.CablewayModels.PendingSafeReturn;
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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.logging.Level;

/**
 * 空中纜車資料持久化層（優先共用 SQLite／MySQL，停用時降級存至 {@code cableways.yml}）：
 * 保存路線拓樸、月台候車終端綁定、掛載車廂與消耗鋼索數、貨運虛擬進度與 27 格物品，以及半空斷線安全返站座標。
 */
public final class CablewayRepository extends AbstractRepository {

    private final SFUtilityBridge plugin;
    private final File fallbackFile;

    public CablewayRepository(SFUtilityBridge plugin, DatabaseManager db) {
        super(db, "cableway");
        this.plugin = plugin;
        this.fallbackFile = new File(plugin.getDataFolder(), "cableways.yml");
    }

    @Override
    protected List<DatabaseMigration> defineMigrations() {
        return List.of(
                new DatabaseMigration() {
                    @Override
                    public String moduleId() { return "cableway"; }

                    @Override
                    public int version() { return 1; }

                    @Override
                    public String description() { return "Create cableway lines and pending returns tables"; }

                    @Override
                    public void migrate(MigrationContext context) throws SQLException {
                        context.execute(
                                "CREATE TABLE IF NOT EXISTS " + context.table("cableway_lines") + " ("
                                        + "line_id VARCHAR(36) PRIMARY KEY, "
                                        + "name VARCHAR(64) NOT NULL, "
                                        + "owner_uuid VARCHAR(36) NOT NULL, "
                                        + "world_name VARCHAR(64) NOT NULL, "
                                        + "is_loop INT NOT NULL, "
                                        + "dispatch_mode VARCHAR(24) NOT NULL, "
                                        + "cable_style VARCHAR(24) NOT NULL, "
                                        + "car_theme VARCHAR(32) NOT NULL, "
                                        + "access_policy VARCHAR(24) NOT NULL, "
                                        + "passenger_mounted INT NOT NULL, "
                                        + "cargo_mounted INT NOT NULL, "
                                        + "cargo_auto INT NOT NULL, "
                                        + "cargo_bi INT NOT NULL, "
                                        + "overclock_enabled INT NOT NULL, "
                                        + "coils_spent INT NOT NULL, "
                                        + "bgm_track_id VARCHAR(64), "
                                        + "nodes_blob TEXT NOT NULL, "
                                        + "panels_blob TEXT, "
                                        + "cargo_phase VARCHAR(32) NOT NULL, "
                                        + "cargo_dist DOUBLE NOT NULL, "
                                        + "cargo_dir INT NOT NULL, "
                                        + "cargo_items_blob TEXT"
                                        + ")"
                        );
                        context.execute(
                                "CREATE TABLE IF NOT EXISTS " + context.table("cableway_pending_returns") + " ("
                                        + "player_uuid VARCHAR(36) PRIMARY KEY, "
                                        + "world_name VARCHAR(64) NOT NULL, "
                                        + "x DOUBLE NOT NULL, "
                                        + "y DOUBLE NOT NULL, "
                                        + "z DOUBLE NOT NULL"
                                        + ")"
                        );
                    }
                }
        );
    }

    public record LoadedData(List<CablewayLine> lines, Map<UUID, PendingSafeReturn> pendingReturns) {
    }

    public LoadedData loadAllSync() {
        if (isDatabaseAvailable()) {
            try {
                return db.withConnection(this::readAllFromDb);
            } catch (Throwable ex) {
                plugin.getLogger().log(Level.WARNING, "[Cableway] 讀取資料庫失敗，降級讀取 YAML。", ex);
            }
        }
        return loadFromYaml();
    }

    public void saveAllSync(Collection<CablewayLine> lines, Map<UUID, PendingSafeReturn> pendingReturns) {
        List<LineRow> lineRows = snapshotLines(lines);
        List<PendingSafeReturn> returnRows = new ArrayList<>(pendingReturns.values());
        if (isDatabaseAvailable()) {
            try {
                db.inTransaction(conn -> {
                    writeAllToDb(conn, lineRows, returnRows);
                    return null;
                });
                return;
            } catch (Throwable ex) {
                plugin.getLogger().log(Level.WARNING, "[Cableway] 同步寫入資料庫失敗，降級存至 YAML。", ex);
            }
        }
        saveRowsToYaml(lineRows, returnRows);
    }

    public void saveAllAsync(Collection<CablewayLine> lines, Map<UUID, PendingSafeReturn> pendingReturns) {
        List<LineRow> lineRows = snapshotLines(lines);
        List<PendingSafeReturn> returnRows = new ArrayList<>(pendingReturns.values());
        if (isDatabaseAvailable()) {
            db.serializedTransactionVoidAsync(moduleId(), conn -> writeAllToDb(conn, lineRows, returnRows))
                    .exceptionally(ex -> {
                        plugin.getLogger().log(Level.WARNING, "[Cableway] 非同步寫入資料庫失敗，降級存至 YAML。", ex);
                        saveRowsToYaml(lineRows, returnRows);
                        return null;
                    });
        } else {
            saveRowsToYaml(lineRows, returnRows);
        }
    }

    private record LineRow(
            String lineId, String name, String ownerUuid, String worldName,
            int loop, String dispatchMode, String cableStyle, String carTheme, String accessPolicy,
            int passengerMounted, int cargoMounted, int cargoAuto, int cargoBi, int overclock,
            int coilsSpent, @Nullable String bgmTrackId,
            String nodesBlob, String panelsBlob,
            String cargoPhase, double cargoDist, int cargoDir, String cargoItemsBlob
    ) {
    }

    private static List<LineRow> snapshotLines(Collection<CablewayLine> lines) {
        List<LineRow> out = new ArrayList<>(lines.size());
        for (CablewayLine l : lines) {
            out.add(new LineRow(
                    l.lineId().toString(),
                    l.name(),
                    l.ownerUuid().toString(),
                    l.worldName(),
                    l.isLoop() ? 1 : 0,
                    l.dispatchMode().name(),
                    l.cableStyle().name(),
                    l.carTheme().name(),
                    l.accessPolicy().name(),
                    l.isPassengerCarMounted() ? 1 : 0,
                    l.isCargoBasketMounted() ? 1 : 0,
                    l.isCargoAutoEnabled() ? 1 : 0,
                    l.isCargoBidirectional() ? 1 : 0,
                    l.isOverclockEnabled() ? 1 : 0,
                    l.coilsSpent(),
                    l.bgmTrackId(),
                    encodeNodes(l.nodes()),
                    encodePanels(l.linkedCallPanels()),
                    l.cargoRuntime().phase().name(),
                    l.cargoRuntime().distance(),
                    l.cargoRuntime().direction(),
                    encodeItems(l.cargoRuntime().slots())
            ));
        }
        return out;
    }

    private LoadedData readAllFromDb(Connection conn) throws SQLException {
        List<CablewayLine> lines = new ArrayList<>();
        String sqlLines = "SELECT * FROM " + table("cableway_lines");
        try (PreparedStatement ps = conn.prepareStatement(sqlLines);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                CablewayLine line = hydrateLine(
                        rs.getString("line_id"),
                        rs.getString("name"),
                        rs.getString("owner_uuid"),
                        rs.getString("world_name"),
                        rs.getInt("is_loop") == 1,
                        rs.getString("dispatch_mode"),
                        rs.getString("cable_style"),
                        rs.getString("car_theme"),
                        rs.getString("access_policy"),
                        rs.getInt("passenger_mounted") == 1,
                        rs.getInt("cargo_mounted") == 1,
                        rs.getInt("cargo_auto") == 1,
                        rs.getInt("cargo_bi") == 1,
                        rs.getInt("overclock_enabled") == 1,
                        rs.getInt("coils_spent"),
                        rs.getString("bgm_track_id"),
                        rs.getString("nodes_blob"),
                        rs.getString("panels_blob"),
                        rs.getString("cargo_phase"),
                        rs.getDouble("cargo_dist"),
                        rs.getInt("cargo_dir"),
                        rs.getString("cargo_items_blob")
                );
                if (line != null) {
                    lines.add(line);
                }
            }
        }

        Map<UUID, PendingSafeReturn> returns = new LinkedHashMap<>();
        String sqlRet = "SELECT player_uuid, world_name, x, y, z FROM " + table("cableway_pending_returns");
        try (PreparedStatement ps = conn.prepareStatement(sqlRet);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                try {
                    UUID pid = UUID.fromString(rs.getString("player_uuid"));
                    returns.put(pid, new PendingSafeReturn(
                            pid, rs.getString("world_name"),
                            rs.getDouble("x"), rs.getDouble("y"), rs.getDouble("z")
                    ));
                } catch (IllegalArgumentException ignored) {
                }
            }
        }
        return new LoadedData(lines, returns);
    }

    private void writeAllToDb(Connection conn, List<LineRow> lines, List<PendingSafeReturn> returns) throws SQLException {
        String tblLines = table("cableway_lines");
        try (PreparedStatement del = conn.prepareStatement("DELETE FROM " + tblLines)) {
            del.executeUpdate();
        }
        if (!lines.isEmpty()) {
            String ins = "INSERT INTO " + tblLines + " ("
                    + "line_id, name, owner_uuid, world_name, is_loop, dispatch_mode, cable_style, car_theme, access_policy, "
                    + "passenger_mounted, cargo_mounted, cargo_auto, cargo_bi, overclock_enabled, coils_spent, bgm_track_id, "
                    + "nodes_blob, panels_blob, cargo_phase, cargo_dist, cargo_dir, cargo_items_blob"
                    + ") VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)";
            try (PreparedStatement ps = conn.prepareStatement(ins)) {
                for (LineRow r : lines) {
                    ps.setString(1, r.lineId);
                    ps.setString(2, r.name);
                    ps.setString(3, r.ownerUuid);
                    ps.setString(4, r.worldName);
                    ps.setInt(5, r.loop);
                    ps.setString(6, r.dispatchMode);
                    ps.setString(7, r.cableStyle);
                    ps.setString(8, r.carTheme);
                    ps.setString(9, r.accessPolicy);
                    ps.setInt(10, r.passengerMounted);
                    ps.setInt(11, r.cargoMounted);
                    ps.setInt(12, r.cargoAuto);
                    ps.setInt(13, r.cargoBi);
                    ps.setInt(14, r.overclock);
                    ps.setInt(15, r.coilsSpent);
                    ps.setString(16, r.bgmTrackId);
                    ps.setString(17, r.nodesBlob);
                    ps.setString(18, r.panelsBlob);
                    ps.setString(19, r.cargoPhase);
                    ps.setDouble(20, r.cargoDist);
                    ps.setInt(21, r.cargoDir);
                    ps.setString(22, r.cargoItemsBlob);
                    ps.addBatch();
                }
                ps.executeBatch();
            }
        }

        String tblRet = table("cableway_pending_returns");
        try (PreparedStatement del = conn.prepareStatement("DELETE FROM " + tblRet)) {
            del.executeUpdate();
        }
        if (!returns.isEmpty()) {
            String insRet = "INSERT INTO " + tblRet + " (player_uuid, world_name, x, y, z) VALUES (?,?,?,?,?)";
            try (PreparedStatement ps = conn.prepareStatement(insRet)) {
                for (PendingSafeReturn r : returns) {
                    ps.setString(1, r.playerUuid().toString());
                    ps.setString(2, r.worldName());
                    ps.setDouble(3, r.x());
                    ps.setDouble(4, r.y());
                    ps.setDouble(5, r.z());
                    ps.addBatch();
                }
                ps.executeBatch();
            }
        }
    }

    private LoadedData loadFromYaml() {
        List<CablewayLine> lines = new ArrayList<>();
        Map<UUID, PendingSafeReturn> returns = new LinkedHashMap<>();
        if (!fallbackFile.exists()) {
            return new LoadedData(lines, returns);
        }
        YamlConfiguration yml = YamlConfiguration.loadConfiguration(fallbackFile);
        ConfigurationSection linesSec = yml.getConfigurationSection("lines");
        if (linesSec != null) {
            for (String id : linesSec.getKeys(false)) {
                ConfigurationSection s = linesSec.getConfigurationSection(id);
                if (s == null) continue;
                CablewayLine l = hydrateLine(
                        id,
                        s.getString("name", "空中纜車線"),
                        s.getString("owner", ""),
                        s.getString("world", "world"),
                        s.getBoolean("loop", false),
                        s.getString("dispatch", "ON_DEMAND"),
                        s.getString("cable-style", "CATENARY"),
                        s.getString("car-theme", "WOODEN_ALPINE"),
                        s.getString("access", "PUBLIC"),
                        s.getBoolean("passenger-mounted", false),
                        s.getBoolean("cargo-mounted", false),
                        s.getBoolean("cargo-auto", true),
                        s.getBoolean("cargo-bi", false),
                        s.getBoolean("overclock", true),
                        s.getInt("coils-spent", 0),
                        s.getString("bgm", null),
                        s.getString("nodes", ""),
                        s.getString("panels", ""),
                        s.getString("cargo-phase", "IDLE_EMPTY"),
                        s.getDouble("cargo-dist", 0.0),
                        s.getInt("cargo-dir", 1),
                        s.getString("cargo-items", "")
                );
                if (l != null) lines.add(l);
            }
        }
        ConfigurationSection retSec = yml.getConfigurationSection("pending-returns");
        if (retSec != null) {
            for (String pidStr : retSec.getKeys(false)) {
                ConfigurationSection s = retSec.getConfigurationSection(pidStr);
                if (s == null) continue;
                try {
                    UUID pid = UUID.fromString(pidStr);
                    returns.put(pid, new PendingSafeReturn(
                            pid, s.getString("world", "world"),
                            s.getDouble("x"), s.getDouble("y"), s.getDouble("z")
                    ));
                } catch (IllegalArgumentException ignored) {
                }
            }
        }
        return new LoadedData(lines, returns);
    }

    private void saveRowsToYaml(List<LineRow> lines, List<PendingSafeReturn> returns) {
        YamlConfiguration yml = new YamlConfiguration();
        for (LineRow r : lines) {
            String p = "lines." + r.lineId + ".";
            yml.set(p + "name", r.name);
            yml.set(p + "owner", r.ownerUuid);
            yml.set(p + "world", r.worldName);
            yml.set(p + "loop", r.loop == 1);
            yml.set(p + "dispatch", r.dispatchMode);
            yml.set(p + "cable-style", r.cableStyle);
            yml.set(p + "car-theme", r.carTheme);
            yml.set(p + "access", r.accessPolicy);
            yml.set(p + "passenger-mounted", r.passengerMounted == 1);
            yml.set(p + "cargo-mounted", r.cargoMounted == 1);
            yml.set(p + "cargo-auto", r.cargoAuto == 1);
            yml.set(p + "cargo-bi", r.cargoBi == 1);
            yml.set(p + "overclock", r.overclock == 1);
            yml.set(p + "coils-spent", r.coilsSpent);
            yml.set(p + "bgm", r.bgmTrackId);
            yml.set(p + "nodes", r.nodesBlob);
            yml.set(p + "panels", r.panelsBlob);
            yml.set(p + "cargo-phase", r.cargoPhase);
            yml.set(p + "cargo-dist", r.cargoDist);
            yml.set(p + "cargo-dir", r.cargoDir);
            yml.set(p + "cargo-items", r.cargoItemsBlob);
        }
        for (PendingSafeReturn r : returns) {
            String p = "pending-returns." + r.playerUuid() + ".";
            yml.set(p + "world", r.worldName());
            yml.set(p + "x", r.x());
            yml.set(p + "y", r.y());
            yml.set(p + "z", r.z());
        }
        try {
            if (fallbackFile.getParentFile() != null) {
                fallbackFile.getParentFile().mkdirs();
            }
            yml.save(fallbackFile);
        } catch (IOException ex) {
            plugin.getLogger().log(Level.WARNING, "[Cableway] 儲存備援 YAML 失敗", ex);
        }
    }

    private static @Nullable CablewayLine hydrateLine(
            String idRaw, String name, String ownerRaw, String worldName,
            boolean loop, String dispatchRaw, String styleRaw, String themeRaw, String accessRaw,
            boolean passengerMounted, boolean cargoMounted, boolean cargoAuto, boolean cargoBi,
            boolean overclock, int coilsSpent, @Nullable String bgmTrackId,
            String nodesBlob, @Nullable String panelsBlob,
            String cargoPhaseRaw, double cargoDist, int cargoDir, @Nullable String cargoItemsBlob
    ) {
        UUID lineId, ownerId;
        try {
            lineId = UUID.fromString(idRaw);
            ownerId = UUID.fromString(ownerRaw);
        } catch (IllegalArgumentException ex) {
            return null;
        }
        List<CablewayNode> nodes = decodeNodes(worldName, nodesBlob);
        if (nodes.size() < 2) {
            return null;
        }
        CablewayLine line = new CablewayLine(lineId, name, ownerId, worldName, nodes);
        line.setLoop(loop);
        line.setDispatchMode(DispatchMode.parse(dispatchRaw));
        line.setCableStyle(CableStyle.parse(styleRaw));
        line.setCarTheme(CarTheme.parse(themeRaw));
        line.setAccessPolicy(AccessPolicy.parse(accessRaw));
        line.setPassengerCarMounted(passengerMounted);
        line.setCargoBasketMounted(cargoMounted);
        line.setCargoAutoEnabled(cargoAuto);
        line.setCargoBidirectional(cargoBi);
        line.setOverclockEnabled(overclock);
        line.setCoilsSpent(coilsSpent);
        line.setBgmTrackId(bgmTrackId);
        decodePanelsInto(panelsBlob, line.linkedCallPanels());

        line.cargoRuntime().setPhase(CargoPhase.parse(cargoPhaseRaw));
        line.cargoRuntime().setDistance(cargoDist);
        line.cargoRuntime().setDirection(cargoDir);
        decodeItemsInto(cargoItemsBlob, line.cargoRuntime().slots());

        // 初始化客運車廂停靠於第一座車站
        int firstStation = line.firstStationIndex();
        line.passengerRuntime().setCurrentStationNodeIndex(firstStation);
        line.passengerRuntime().setDistance(line.distanceOfNode(firstStation));
        line.clearDirty();
        return line;
    }

    private static String encodeNodes(List<CablewayNode> nodes) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < nodes.size(); i++) {
            if (i > 0) sb.append('\n');
            CablewayNode n = nodes.get(i);
            String safeName = Base64.getEncoder().encodeToString(n.stationName().getBytes(java.nio.charset.StandardCharsets.UTF_8));
            sb.append(n.x()).append(',').append(n.y()).append(',').append(n.z())
                    .append(',').append(n.type().name()).append(',').append(safeName);
        }
        return sb.toString();
    }

    private static List<CablewayNode> decodeNodes(String worldName, @Nullable String blob) {
        List<CablewayNode> out = new ArrayList<>();
        if (blob == null || blob.isBlank()) return out;
        for (String row : blob.split("\n")) {
            if (row.isBlank()) continue;
            String[] p = row.split(",", 5);
            if (p.length < 4) continue;
            try {
                int x = Integer.parseInt(p[0]);
                int y = Integer.parseInt(p[1]);
                int z = Integer.parseInt(p[2]);
                NodeType type = NodeType.parse(p[3]);
                String stationName = (p.length >= 5 && !p[4].isBlank())
                        ? new String(Base64.getDecoder().decode(p[4]), java.nio.charset.StandardCharsets.UTF_8)
                        : (type == NodeType.STATION ? "車站" : "纜柱");
                out.add(new CablewayNode(worldName, x, y, z, type, stationName));
            } catch (Exception ignored) {
            }
        }
        return out;
    }

    private static String encodePanels(Map<String, Integer> panels) {
        if (panels.isEmpty()) return "";
        StringBuilder sb = new StringBuilder();
        boolean first = true;
        for (Map.Entry<String, Integer> e : panels.entrySet()) {
            if (!first) sb.append(';');
            first = false;
            sb.append(e.getKey()).append('=').append(e.getValue());
        }
        return sb.toString();
    }

    private static void decodePanelsInto(@Nullable String blob, Map<String, Integer> dest) {
        if (blob == null || blob.isBlank()) return;
        for (String pair : blob.split(";")) {
            int eq = pair.lastIndexOf('=');
            if (eq <= 0) continue;
            try {
                dest.put(pair.substring(0, eq), Integer.parseInt(pair.substring(eq + 1)));
            } catch (NumberFormatException ignored) {
            }
        }
    }

    private static String encodeItems(ItemStack[] items) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < items.length; i++) {
            if (i > 0) sb.append(';');
            ItemStack st = items[i];
            if (st != null && st.getType() != Material.AIR && st.getAmount() > 0) {
                try {
                    sb.append(Base64.getEncoder().encodeToString(st.serializeAsBytes()));
                } catch (Throwable ignored) {
                }
            }
        }
        return sb.toString();
    }

    private static void decodeItemsInto(@Nullable String blob, ItemStack[] dest) {
        if (blob == null || blob.isEmpty()) return;
        String[] parts = blob.split(";", -1);
        int limit = Math.min(parts.length, dest.length);
        for (int i = 0; i < limit; i++) {
            if (parts[i].isEmpty()) {
                dest[i] = null;
                continue;
            }
            try {
                dest[i] = ItemStack.deserializeBytes(Base64.getDecoder().decode(parts[i]));
            } catch (Throwable ignored) {
                dest[i] = null;
            }
        }
    }
}
