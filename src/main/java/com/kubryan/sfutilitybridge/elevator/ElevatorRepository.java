package com.kubryan.sfutilitybridge.elevator;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.database.AbstractRepository;
import com.kubryan.sfutilitybridge.database.DatabaseManager;
import com.kubryan.sfutilitybridge.database.DatabaseMigration;
import com.kubryan.sfutilitybridge.elevator.ElevatorModels.AccessMode;
import com.kubryan.sfutilitybridge.elevator.ElevatorModels.CabinTheme;
import com.kubryan.sfutilitybridge.elevator.ElevatorModels.DoorFacing;
import com.kubryan.sfutilitybridge.elevator.ElevatorModels.ElevatorFloor;
import com.kubryan.sfutilitybridge.elevator.ElevatorModels.ElevatorShaft;
import com.kubryan.sfutilitybridge.elevator.ElevatorModels.PendingSafeReturn;
import com.kubryan.sfutilitybridge.elevator.ElevatorModels.ShaftSize;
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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * 平滑實體電梯資料持久化層（SQLite / MySQL / MariaDB 版本化遷移＋本地 {@code elevators.yml} 降級備援）。
 */
public final class ElevatorRepository extends AbstractRepository {

    private final @Nullable Logger logger;
    private final File fallbackFile;

    public ElevatorRepository(SFUtilityBridge plugin, DatabaseManager db) {
        super(db, "elevator");
        this.fallbackFile = new File(plugin.getDataFolder(), "elevators.yml");
        this.logger = plugin.getLogger();
    }

    @Override
    protected List<DatabaseMigration> defineMigrations() {
        return createMigrations();
    }

    static List<DatabaseMigration> createMigrations() {
        return List.of(
                new DatabaseMigration() {
                    @Override
                    public String moduleId() { return "elevator"; }

                    @Override
                    public int version() { return 1; }

                    @Override
                    public String description() { return "Create elevator shafts, floors, and pending returns tables"; }

                    @Override
                    public void migrate(MigrationContext context) throws SQLException {
                        context.execute(
                                "CREATE TABLE IF NOT EXISTS " + context.table("elevator_shafts") + " ("
                                        + "shaft_id VARCHAR(36) PRIMARY KEY, "
                                        + "name VARCHAR(64) NOT NULL, "
                                        + "world VARCHAR(64) NOT NULL, "
                                        + "pulley_x INT NOT NULL, "
                                        + "pulley_y INT NOT NULL, "
                                        + "pulley_z INT NOT NULL, "
                                        + "shaft_size VARCHAR(24) NOT NULL, "
                                        + "shaft_offset_x INT NOT NULL DEFAULT 0, "
                                        + "shaft_offset_z INT NOT NULL DEFAULT 0, "
                                        + "theme VARCHAR(32) NOT NULL, "
                                        + "unlocked_themes VARCHAR(128) NOT NULL, "
                                        + "current_floor_id VARCHAR(36), "
                                        + "access_mode VARCHAR(24) NOT NULL, "
                                        + "owner_uuid VARCHAR(36) NOT NULL, "
                                        + "squad_id VARCHAR(36), "
                                        + "music_enabled INT NOT NULL DEFAULT 0, "
                                        + "music_playlist VARCHAR(96), "
                                        + "music_min_blocks INT NOT NULL DEFAULT 20, "
                                        + "overclock_enabled INT NOT NULL DEFAULT 1, "
                                        + "created_at BIGINT NOT NULL"
                                        + ")"
                        );
                        context.execute(
                                "CREATE TABLE IF NOT EXISTS " + context.table("elevator_floors") + " ("
                                        + "floor_id VARCHAR(36) PRIMARY KEY, "
                                        + "shaft_id VARCHAR(36) NOT NULL, "
                                        + "panel_x INT NOT NULL, "
                                        + "panel_y INT NOT NULL, "
                                        + "panel_z INT NOT NULL, "
                                        + "exit_x DOUBLE NOT NULL, "
                                        + "exit_y DOUBLE NOT NULL, "
                                        + "exit_z DOUBLE NOT NULL, "
                                        + "exit_yaw FLOAT NOT NULL, "
                                        + "floor_name VARCHAR(64) NOT NULL, "
                                        + "floor_y INT NOT NULL, "
                                        + "door_facing VARCHAR(16) NOT NULL DEFAULT 'SOUTH', "
                                        + "FOREIGN KEY (shaft_id) REFERENCES " + context.table("elevator_shafts")
                                        + "(shaft_id) ON DELETE CASCADE"
                                        + ")"
                        );
                        context.execute(
                                "CREATE INDEX IF NOT EXISTS idx_" + context.table("elevator_floors_shaft")
                                        + " ON " + context.table("elevator_floors") + " (shaft_id)"
                        );
                        context.execute(
                                "CREATE TABLE IF NOT EXISTS " + context.table("elevator_pending_returns") + " ("
                                        + "player_uuid VARCHAR(36) PRIMARY KEY, "
                                        + "world VARCHAR(64) NOT NULL, "
                                        + "x DOUBLE NOT NULL, "
                                        + "y DOUBLE NOT NULL, "
                                        + "z DOUBLE NOT NULL, "
                                        + "yaw FLOAT NOT NULL DEFAULT 0"
                                        + ")"
                        );
                    }
                }
        );
    }

    /** 供 JUnit 5 記憶體 SQLite 測試直接套用版本化 Migration */
    static void applyMigrationsForTest(
            Connection conn,
            com.kubryan.sfutilitybridge.database.SqlDialect dialect,
            String prefix
    ) throws SQLException {
        DatabaseMigration.MigrationContext ctx = new DatabaseMigration.MigrationContext(conn, dialect, prefix);
        for (DatabaseMigration m : createMigrations()) {
            m.migrate(ctx);
        }
    }

    static void saveAllOnConnectionForTest(
            Connection conn,
            String prefix,
            Collection<ElevatorShaft> shafts,
            Map<UUID, PendingSafeReturn> returns
    ) throws SQLException {
        writeAllToDbStatic(conn, prefix, true, snapshotShafts(shafts), snapshotFloors(shafts), new ArrayList<>(returns.values()));
    }

    static LoadedData loadAllOnConnectionForTest(Connection conn, String prefix) throws SQLException {
        return readAllFromDbStatic(conn, prefix, true);
    }

    static boolean deleteShaftOnConnectionForTest(Connection conn, String prefix, UUID shaftId) throws SQLException {
        try (Statement st = conn.createStatement()) {
            st.execute("PRAGMA foreign_keys = ON");
        }
        try (PreparedStatement ps = conn.prepareStatement(
                "DELETE FROM " + prefix + "elevator_shafts WHERE shaft_id = ?")) {
            ps.setString(1, shaftId.toString());
            return ps.executeUpdate() > 0;
        }
    }

    static void saveToYamlForTest(File file, Collection<ElevatorShaft> shafts, Map<UUID, PendingSafeReturn> returns) {
        saveRowsToYamlStatic(file, null, snapshotShafts(shafts), snapshotFloors(shafts), new ArrayList<>(returns.values()));
    }

    static LoadedData loadFromYamlForTest(File file) {
        return loadFromYamlStatic(file);
    }

    public record LoadedData(List<ElevatorShaft> shafts, Map<UUID, PendingSafeReturn> pendingReturns) {
    }

    public LoadedData loadAllSync() {
        if (isDatabaseAvailable()) {
            try {
                return db.withConnection(this::readAllFromDb);
            } catch (Throwable ex) {
                logWarn("[Elevator] 讀取資料庫失敗，降級讀取 YAML。", ex);
            }
        }
        return loadFromYaml();
    }

    public void saveAllSync(Collection<ElevatorShaft> shafts, Map<UUID, PendingSafeReturn> pendingReturns) {
        List<ShaftRow> shaftRows = snapshotShafts(shafts);
        List<FloorRow> floorRows = snapshotFloors(shafts);
        List<PendingSafeReturn> returnRows = new ArrayList<>(pendingReturns.values());
        if (isDatabaseAvailable()) {
            try {
                db.inTransaction(conn -> {
                    writeAllToDb(conn, shaftRows, floorRows, returnRows);
                    return null;
                });
                return;
            } catch (Throwable ex) {
                logWarn("[Elevator] 同步寫入資料庫失敗，降級存至 YAML。", ex);
            }
        }
        saveRowsToYaml(shaftRows, floorRows, returnRows);
    }

    public void saveAllAsync(Collection<ElevatorShaft> shafts, Map<UUID, PendingSafeReturn> pendingReturns) {
        List<ShaftRow> shaftRows = snapshotShafts(shafts);
        List<FloorRow> floorRows = snapshotFloors(shafts);
        List<PendingSafeReturn> returnRows = new ArrayList<>(pendingReturns.values());
        if (isDatabaseAvailable()) {
            db.serializedTransactionVoidAsync(moduleId(), conn -> writeAllToDb(conn, shaftRows, floorRows, returnRows))
                    .exceptionally(ex -> {
                        logWarn("[Elevator] 非同步寫入資料庫失敗，降級存至 YAML。", ex);
                        saveRowsToYaml(shaftRows, floorRows, returnRows);
                        return null;
                    });
        } else {
            saveRowsToYaml(shaftRows, floorRows, returnRows);
        }
    }

    /** 單筆刪除電梯（驗證資料庫 ON DELETE CASCADE 級聯刪除樓層） */
    public boolean deleteShaftFromDbSync(UUID shaftId) {
        if (!isDatabaseAvailable()) {
            return false;
        }
        try {
            return db.inTransaction(conn -> {
                enableSqliteForeignKeys(conn);
                try (PreparedStatement ps = conn.prepareStatement(
                        "DELETE FROM " + table("elevator_shafts") + " WHERE shaft_id = ?")) {
                    ps.setString(1, shaftId.toString());
                    return ps.executeUpdate() > 0;
                }
            });
        } catch (Throwable ex) {
            logWarn("[Elevator] 刪除電梯資料失敗: " + shaftId, ex);
            return false;
        }
    }

    private record ShaftRow(
            String shaftId, String name, String world,
            int pulleyX, int pulleyY, int pulleyZ,
            String shaftSize, int shaftOffsetX, int shaftOffsetZ,
            String theme, String unlockedThemes, @Nullable String currentFloorId,
            String accessMode, String ownerUuid, @Nullable String squadId,
            int musicEnabled, @Nullable String musicPlaylist, int musicMinBlocks,
            int overclockEnabled, long createdAt
    ) {
    }

    private record FloorRow(
            String floorId, String shaftId,
            int panelX, int panelY, int panelZ,
            double exitX, double exitY, double exitZ, float exitYaw,
            String floorName, int floorY, String doorFacing
    ) {
    }

    private static List<ShaftRow> snapshotShafts(Collection<ElevatorShaft> shafts) {
        List<ShaftRow> out = new ArrayList<>(shafts.size());
        for (ElevatorShaft s : shafts) {
            out.add(new ShaftRow(
                    s.shaftId().toString(),
                    s.name(),
                    s.worldName(),
                    s.pulleyX(),
                    s.pulleyY(),
                    s.pulleyZ(),
                    s.shaftSize().name(),
                    s.shaftOffsetX(),
                    s.shaftOffsetZ(),
                    s.theme().name(),
                    s.encodeUnlockedThemes(),
                    s.currentFloorId() != null ? s.currentFloorId().toString() : null,
                    s.accessMode().name(),
                    s.ownerUuid().toString(),
                    s.squadId() != null ? s.squadId().toString() : null,
                    s.isMusicEnabled() ? 1 : 0,
                    s.musicPlaylist(),
                    s.musicMinBlocks(),
                    s.isOverclockEnabled() ? 1 : 0,
                    s.createdAt()
            ));
        }
        return out;
    }

    private static List<FloorRow> snapshotFloors(Collection<ElevatorShaft> shafts) {
        List<FloorRow> out = new ArrayList<>();
        for (ElevatorShaft s : shafts) {
            for (ElevatorFloor f : s.floors()) {
                out.add(new FloorRow(
                        f.floorId().toString(),
                        f.shaftId().toString(),
                        f.panelX(),
                        f.panelY(),
                        f.panelZ(),
                        f.exitX(),
                        f.exitY(),
                        f.exitZ(),
                        f.exitYaw(),
                        f.floorName(),
                        f.floorY(),
                        f.doorFacing().name()
                ));
            }
        }
        return out;
    }

    private LoadedData readAllFromDb(Connection conn) throws SQLException {
        return readAllFromDbStatic(conn, db.getConfig().tablePrefix(), isSqlite());
    }

    private static LoadedData readAllFromDbStatic(Connection conn, String prefix, boolean sqlite) throws SQLException {
        if (sqlite) {
            try (Statement st = conn.createStatement()) {
                st.execute("PRAGMA foreign_keys = ON");
            } catch (SQLException ignored) {
            }
        }
        Map<UUID, ElevatorShaft> shaftsById = new LinkedHashMap<>();
        String sqlShafts = "SELECT * FROM " + prefix + "elevator_shafts";
        try (PreparedStatement ps = conn.prepareStatement(sqlShafts);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                ElevatorShaft shaft = hydrateShaft(
                        rs.getString("shaft_id"),
                        rs.getString("name"),
                        rs.getString("world"),
                        rs.getInt("pulley_x"),
                        rs.getInt("pulley_y"),
                        rs.getInt("pulley_z"),
                        rs.getString("shaft_size"),
                        rs.getInt("shaft_offset_x"),
                        rs.getInt("shaft_offset_z"),
                        rs.getString("theme"),
                        rs.getString("unlocked_themes"),
                        rs.getString("current_floor_id"),
                        rs.getString("access_mode"),
                        rs.getString("owner_uuid"),
                        rs.getString("squad_id"),
                        rs.getInt("music_enabled") == 1,
                        rs.getString("music_playlist"),
                        rs.getInt("music_min_blocks"),
                        rs.getInt("overclock_enabled") == 1,
                        rs.getLong("created_at")
                );
                if (shaft != null) {
                    shaftsById.put(shaft.shaftId(), shaft);
                }
            }
        }

        String sqlFloors = "SELECT * FROM " + prefix + "elevator_floors";
        try (PreparedStatement ps = conn.prepareStatement(sqlFloors);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                UUID floorId = parseUuid(rs.getString("floor_id"));
                UUID shaftId = parseUuid(rs.getString("shaft_id"));
                if (floorId == null || shaftId == null) continue;
                ElevatorShaft parent = shaftsById.get(shaftId);
                if (parent == null) continue;
                parent.floors().add(new ElevatorFloor(
                        floorId,
                        shaftId,
                        rs.getInt("panel_x"),
                        rs.getInt("panel_y"),
                        rs.getInt("panel_z"),
                        rs.getDouble("exit_x"),
                        rs.getDouble("exit_y"),
                        rs.getDouble("exit_z"),
                        rs.getFloat("exit_yaw"),
                        rs.getString("floor_name"),
                        rs.getInt("floor_y"),
                        DoorFacing.parse(rs.getString("door_facing"))
                ));
            }
        }

        for (ElevatorShaft shaft : shaftsById.values()) {
            initializeShaftRuntimePosition(shaft);
        }

        Map<UUID, PendingSafeReturn> returns = new LinkedHashMap<>();
        String sqlRet = "SELECT player_uuid, world, x, y, z, yaw FROM " + prefix + "elevator_pending_returns";
        try (PreparedStatement ps = conn.prepareStatement(sqlRet);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                UUID pid = parseUuid(rs.getString("player_uuid"));
                if (pid == null) continue;
                returns.put(pid, new PendingSafeReturn(
                        pid,
                        rs.getString("world"),
                        rs.getDouble("x"),
                        rs.getDouble("y"),
                        rs.getDouble("z"),
                        rs.getFloat("yaw")
                ));
            }
        }
        return new LoadedData(new ArrayList<>(shaftsById.values()), returns);
    }

    private void writeAllToDb(
            Connection conn,
            List<ShaftRow> shafts,
            List<FloorRow> floors,
            List<PendingSafeReturn> returns
    ) throws SQLException {
        writeAllToDbStatic(conn, db.getConfig().tablePrefix(), isSqlite(), shafts, floors, returns);
    }

    private static void writeAllToDbStatic(
            Connection conn,
            String prefix,
            boolean sqlite,
            List<ShaftRow> shafts,
            List<FloorRow> floors,
            List<PendingSafeReturn> returns
    ) throws SQLException {
        if (sqlite) {
            try (Statement st = conn.createStatement()) {
                st.execute("PRAGMA foreign_keys = ON");
            } catch (SQLException ignored) {
            }
        }
        String tblFloors = prefix + "elevator_floors";
        String tblShafts = prefix + "elevator_shafts";
        String tblRet = prefix + "elevator_pending_returns";

        try (PreparedStatement delF = conn.prepareStatement("DELETE FROM " + tblFloors)) {
            delF.executeUpdate();
        }
        try (PreparedStatement delS = conn.prepareStatement("DELETE FROM " + tblShafts)) {
            delS.executeUpdate();
        }

        if (!shafts.isEmpty()) {
            String insShaft = "INSERT INTO " + tblShafts + " ("
                    + "shaft_id, name, world, pulley_x, pulley_y, pulley_z, "
                    + "shaft_size, shaft_offset_x, shaft_offset_z, theme, unlocked_themes, "
                    + "current_floor_id, access_mode, owner_uuid, squad_id, "
                    + "music_enabled, music_playlist, music_min_blocks, overclock_enabled, created_at"
                    + ") VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)";
            try (PreparedStatement ps = conn.prepareStatement(insShaft)) {
                for (ShaftRow r : shafts) {
                    ps.setString(1, r.shaftId);
                    ps.setString(2, r.name);
                    ps.setString(3, r.world);
                    ps.setInt(4, r.pulleyX);
                    ps.setInt(5, r.pulleyY);
                    ps.setInt(6, r.pulleyZ);
                    ps.setString(7, r.shaftSize);
                    ps.setInt(8, r.shaftOffsetX);
                    ps.setInt(9, r.shaftOffsetZ);
                    ps.setString(10, r.theme);
                    ps.setString(11, r.unlockedThemes);
                    ps.setString(12, r.currentFloorId);
                    ps.setString(13, r.accessMode);
                    ps.setString(14, r.ownerUuid);
                    ps.setString(15, r.squadId);
                    ps.setInt(16, r.musicEnabled);
                    ps.setString(17, r.musicPlaylist);
                    ps.setInt(18, r.musicMinBlocks);
                    ps.setInt(19, r.overclockEnabled);
                    ps.setLong(20, r.createdAt);
                    ps.addBatch();
                }
                ps.executeBatch();
            }
        }

        if (!floors.isEmpty()) {
            String insFloor = "INSERT INTO " + tblFloors + " ("
                    + "floor_id, shaft_id, panel_x, panel_y, panel_z, "
                    + "exit_x, exit_y, exit_z, exit_yaw, floor_name, floor_y, door_facing"
                    + ") VALUES (?,?,?,?,?,?,?,?,?,?,?,?)";
            try (PreparedStatement ps = conn.prepareStatement(insFloor)) {
                for (FloorRow f : floors) {
                    ps.setString(1, f.floorId);
                    ps.setString(2, f.shaftId);
                    ps.setInt(3, f.panelX);
                    ps.setInt(4, f.panelY);
                    ps.setInt(5, f.panelZ);
                    ps.setDouble(6, f.exitX);
                    ps.setDouble(7, f.exitY);
                    ps.setDouble(8, f.exitZ);
                    ps.setFloat(9, f.exitYaw);
                    ps.setString(10, f.floorName);
                    ps.setInt(11, f.floorY);
                    ps.setString(12, f.doorFacing);
                    ps.addBatch();
                }
                ps.executeBatch();
            }
        }

        try (PreparedStatement delR = conn.prepareStatement("DELETE FROM " + tblRet)) {
            delR.executeUpdate();
        }
        if (!returns.isEmpty()) {
            String insRet = "INSERT INTO " + tblRet + " (player_uuid, world, x, y, z, yaw) VALUES (?,?,?,?,?,?)";
            try (PreparedStatement ps = conn.prepareStatement(insRet)) {
                for (PendingSafeReturn r : returns) {
                    ps.setString(1, r.playerUuid().toString());
                    ps.setString(2, r.worldName());
                    ps.setDouble(3, r.x());
                    ps.setDouble(4, r.y());
                    ps.setDouble(5, r.z());
                    ps.setFloat(6, r.yaw());
                    ps.addBatch();
                }
                ps.executeBatch();
            }
        }
    }

    private LoadedData loadFromYaml() {
        return loadFromYamlStatic(fallbackFile);
    }

    private static LoadedData loadFromYamlStatic(File fallbackFile) {
        List<ElevatorShaft> shafts = new ArrayList<>();
        Map<UUID, PendingSafeReturn> returns = new LinkedHashMap<>();
        if (!fallbackFile.exists()) {
            return new LoadedData(shafts, returns);
        }
        YamlConfiguration yml = YamlConfiguration.loadConfiguration(fallbackFile);
        ConfigurationSection shaftsSec = yml.getConfigurationSection("shafts");
        if (shaftsSec != null) {
            for (String id : shaftsSec.getKeys(false)) {
                ConfigurationSection s = shaftsSec.getConfigurationSection(id);
                if (s == null) continue;
                ElevatorShaft shaft = hydrateShaft(
                        id,
                        s.getString("name", "實體電梯"),
                        s.getString("world", "world"),
                        s.getInt("pulley-x"),
                        s.getInt("pulley-y"),
                        s.getInt("pulley-z"),
                        s.getString("shaft-size", "STANDARD_3X3"),
                        s.getInt("shaft-offset-x", 0),
                        s.getInt("shaft-offset-z", 0),
                        s.getString("theme", "WALNUT_BRASS"),
                        s.getString("unlocked-themes", "WALNUT_BRASS"),
                        s.getString("current-floor-id", null),
                        s.getString("access-mode", "PUBLIC"),
                        s.getString("owner-uuid", ""),
                        s.getString("squad-id", null),
                        s.getBoolean("music-enabled", false),
                        s.getString("music-playlist", null),
                        s.getInt("music-min-blocks", 20),
                        s.getBoolean("overclock-enabled", true),
                        s.getLong("created-at", System.currentTimeMillis())
                );
                if (shaft == null) continue;
                ConfigurationSection floorsSec = s.getConfigurationSection("floors");
                if (floorsSec != null) {
                    for (String fid : floorsSec.getKeys(false)) {
                        ConfigurationSection f = floorsSec.getConfigurationSection(fid);
                        UUID floorUuid = parseUuid(fid);
                        if (f == null || floorUuid == null) continue;
                        shaft.floors().add(new ElevatorFloor(
                                floorUuid,
                                shaft.shaftId(),
                                f.getInt("panel-x"),
                                f.getInt("panel-y"),
                                f.getInt("panel-z"),
                                f.getDouble("exit-x"),
                                f.getDouble("exit-y"),
                                f.getDouble("exit-z"),
                                (float) f.getDouble("exit-yaw", 0.0),
                                f.getString("floor-name", ""),
                                f.getInt("floor-y"),
                                DoorFacing.parse(f.getString("door-facing", "SOUTH"))
                        ));
                    }
                }
                initializeShaftRuntimePosition(shaft);
                shafts.add(shaft);
            }
        }

        ConfigurationSection retSec = yml.getConfigurationSection("pending-returns");
        if (retSec != null) {
            for (String pidStr : retSec.getKeys(false)) {
                ConfigurationSection r = retSec.getConfigurationSection(pidStr);
                UUID pid = parseUuid(pidStr);
                if (r == null || pid == null) continue;
                returns.put(pid, new PendingSafeReturn(
                        pid,
                        r.getString("world", "world"),
                        r.getDouble("x"),
                        r.getDouble("y"),
                        r.getDouble("z"),
                        (float) r.getDouble("yaw", 0.0)
                ));
            }
        }
        return new LoadedData(shafts, returns);
    }

    private void saveRowsToYaml(
            List<ShaftRow> shafts,
            List<FloorRow> floors,
            List<PendingSafeReturn> returns
    ) {
        saveRowsToYamlStatic(fallbackFile, logger, shafts, floors, returns);
    }

    private static void saveRowsToYamlStatic(
            File fallbackFile,
            @Nullable Logger logger,
            List<ShaftRow> shafts,
            List<FloorRow> floors,
            List<PendingSafeReturn> returns
    ) {
        YamlConfiguration yml = new YamlConfiguration();
        for (ShaftRow r : shafts) {
            String p = "shafts." + r.shaftId + ".";
            yml.set(p + "name", r.name);
            yml.set(p + "world", r.world);
            yml.set(p + "pulley-x", r.pulleyX);
            yml.set(p + "pulley-y", r.pulleyY);
            yml.set(p + "pulley-z", r.pulleyZ);
            yml.set(p + "shaft-size", r.shaftSize);
            yml.set(p + "shaft-offset-x", r.shaftOffsetX);
            yml.set(p + "shaft-offset-z", r.shaftOffsetZ);
            yml.set(p + "theme", r.theme);
            yml.set(p + "unlocked-themes", r.unlockedThemes);
            yml.set(p + "current-floor-id", r.currentFloorId);
            yml.set(p + "access-mode", r.accessMode);
            yml.set(p + "owner-uuid", r.ownerUuid);
            yml.set(p + "squad-id", r.squadId);
            yml.set(p + "music-enabled", r.musicEnabled == 1);
            yml.set(p + "music-playlist", r.musicPlaylist);
            yml.set(p + "music-min-blocks", r.musicMinBlocks);
            yml.set(p + "overclock-enabled", r.overclockEnabled == 1);
            yml.set(p + "created-at", r.createdAt);
        }
        for (FloorRow f : floors) {
            String p = "shafts." + f.shaftId + ".floors." + f.floorId + ".";
            yml.set(p + "panel-x", f.panelX);
            yml.set(p + "panel-y", f.panelY);
            yml.set(p + "panel-z", f.panelZ);
            yml.set(p + "exit-x", f.exitX);
            yml.set(p + "exit-y", f.exitY);
            yml.set(p + "exit-z", f.exitZ);
            yml.set(p + "exit-yaw", f.exitYaw);
            yml.set(p + "floor-name", f.floorName);
            yml.set(p + "floor-y", f.floorY);
            yml.set(p + "door-facing", f.doorFacing);
        }
        for (PendingSafeReturn r : returns) {
            String p = "pending-returns." + r.playerUuid() + ".";
            yml.set(p + "world", r.worldName());
            yml.set(p + "x", r.x());
            yml.set(p + "y", r.y());
            yml.set(p + "z", r.z());
            yml.set(p + "yaw", r.yaw());
        }
        try {
            if (fallbackFile.getParentFile() != null) {
                fallbackFile.getParentFile().mkdirs();
            }
            yml.save(fallbackFile);
        } catch (IOException ex) {
            if (logger != null) {
                logger.log(Level.WARNING, "[Elevator] 儲存備援 YAML 失敗。", ex);
            }
        }
    }

    private static void initializeShaftRuntimePosition(ElevatorShaft shaft) {
        shaft.sortFloorsDescending();
        ElevatorFloor cur = shaft.getCurrentFloor();
        if (cur != null) {
            shaft.setCurrentFloorId(cur.floorId());
            shaft.runtime().setCurrentY(cur.floorY());
            shaft.runtime().setActiveDoorFacing(cur.doorFacing());
            shaft.runtime().setDoorOpenProgress(1.0);
        } else {
            shaft.runtime().setCurrentY(shaft.pulleyY() - 4);
            shaft.runtime().setDoorOpenProgress(0.0);
        }
    }

    private static @Nullable ElevatorShaft hydrateShaft(
            String idRaw, String name, String world,
            int pulleyX, int pulleyY, int pulleyZ,
            String sizeRaw, int offsetX, int offsetZ,
            String themeRaw, String unlockedRaw, @Nullable String currentFloorRaw,
            String accessRaw, String ownerRaw, @Nullable String squadRaw,
            boolean musicEnabled, @Nullable String musicPlaylist, int musicMinBlocks,
            boolean overclockEnabled, long createdAt
    ) {
        UUID shaftId = parseUuid(idRaw);
        UUID ownerId = parseUuid(ownerRaw);
        if (shaftId == null || ownerId == null) return null;
        return new ElevatorShaft(
                shaftId,
                name,
                world,
                pulleyX,
                pulleyY,
                pulleyZ,
                ShaftSize.parse(sizeRaw),
                offsetX,
                offsetZ,
                CabinTheme.parse(themeRaw),
                ElevatorShaft.decodeUnlockedThemes(unlockedRaw),
                parseUuid(currentFloorRaw),
                AccessMode.parse(accessRaw),
                ownerId,
                parseUuid(squadRaw),
                musicEnabled,
                musicPlaylist,
                musicMinBlocks,
                overclockEnabled,
                createdAt
        );
    }

    private boolean isSqlite() {
        return db != null && db.getDialect() != null
                && db.getDialect().type() == com.kubryan.sfutilitybridge.database.DatabaseType.SQLITE;
    }

    private void enableSqliteForeignKeys(Connection conn) {
        if (isSqlite()) {
            try (Statement st = conn.createStatement()) {
                st.execute("PRAGMA foreign_keys = ON");
            } catch (SQLException ignored) {
            }
        }
    }

    private static @Nullable UUID parseUuid(@Nullable String raw) {
        if (raw == null || raw.isBlank()) return null;
        try {
            return UUID.fromString(raw.trim());
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }

    private void logWarn(String msg, Throwable ex) {
        if (logger != null) {
            logger.log(Level.WARNING, msg, ex);
        }
    }
}
