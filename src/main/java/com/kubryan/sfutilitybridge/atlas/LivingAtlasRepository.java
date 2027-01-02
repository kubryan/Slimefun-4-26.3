package com.kubryan.sfutilitybridge.atlas;

import com.kubryan.sfutilitybridge.atlas.AtlasModels.CounterKey;
import com.kubryan.sfutilitybridge.atlas.AtlasModels.FacilityCounterRecord;
import com.kubryan.sfutilitybridge.atlas.AtlasModels.TrailEdgeKey;
import com.kubryan.sfutilitybridge.atlas.AtlasModels.WeeklyCellKey;
import com.kubryan.sfutilitybridge.atlas.AtlasModels.WeeklyCellRecord;
import com.kubryan.sfutilitybridge.atlas.AtlasModels.WeeklyTrailRecord;
import com.kubryan.sfutilitybridge.atlas.AtlasModels.WorldBiomeKey;
import com.kubryan.sfutilitybridge.atlas.AtlasModels.WorldBiomeRecord;
import com.kubryan.sfutilitybridge.database.AbstractRepository;
import com.kubryan.sfutilitybridge.database.DatabaseManager;
import com.kubryan.sfutilitybridge.database.DatabaseMigration;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.logging.Logger;

/**
 * 活體拓荒圖誌（Living Atlas）版本化資料庫存取層（獨立模組遷移 {@code atlas} v1 + v2，相容 SQLite／MySQL／MariaDB）。
 */
public final class LivingAtlasRepository extends AbstractRepository {

    public static final String TABLE_WEEKLY_CELLS = "atlas_weekly_cells";
    public static final String TABLE_WORLD_BIOMES = "atlas_world_biomes";
    public static final String TABLE_FACILITY_COUNTERS = "atlas_facility_counters";
    public static final String TABLE_WEEKLY_TRAILS = "atlas_weekly_trails";

    public record LoadedAtlasState(
            Map<WeeklyCellKey, WeeklyCellRecord> weeklyCells,
            Map<WorldBiomeKey, WorldBiomeRecord> worldBiomes,
            Map<CounterKey, FacilityCounterRecord> facilityCounters,
            Map<TrailEdgeKey, WeeklyTrailRecord> weeklyTrails
    ) {
    }

    private final Logger logger;

    public LivingAtlasRepository(DatabaseManager db, Logger logger) {
        super(db, "atlas");
        this.logger = logger;
    }

    @Override
    protected List<DatabaseMigration> defineMigrations() {
        return List.of(
                new DatabaseMigration() {
                    @Override
                    public String moduleId() {
                        return "atlas";
                    }

                    @Override
                    public int version() {
                        return 1;
                    }

                    @Override
                    public String description() {
                        return "Create Living Atlas weekly cells, world biome discovery, and facility counters tables";
                    }

                    @Override
                    public void migrate(MigrationContext ctx) throws SQLException {
                        String opts = ctx.dialect().tableOptions();
                        try (Statement st = ctx.connection().createStatement()) {
                            st.executeUpdate(
                                    "CREATE TABLE IF NOT EXISTS " + ctx.table(TABLE_WEEKLY_CELLS) + " ("
                                            + "world VARCHAR(64) NOT NULL,"
                                            + "week_key VARCHAR(16) NOT NULL,"
                                            + "cx INT NOT NULL,"
                                            + "cz INT NOT NULL,"
                                            + "placed INT NOT NULL DEFAULT 0,"
                                            + "broken INT NOT NULL DEFAULT 0,"
                                            + "travel_walk INT NOT NULL DEFAULT 0,"
                                            + "travel_vehicle INT NOT NULL DEFAULT 0,"
                                            + "travel_elytra INT NOT NULL DEFAULT 0,"
                                            + "dominant_biome VARCHAR(64) NOT NULL DEFAULT 'unknown',"
                                            + "PRIMARY KEY (world, week_key, cx, cz)"
                                            + ")" + opts
                            );

                            st.executeUpdate(
                                    "CREATE TABLE IF NOT EXISTS " + ctx.table(TABLE_WORLD_BIOMES) + " ("
                                            + "world VARCHAR(64) NOT NULL,"
                                            + "biome_key VARCHAR(64) NOT NULL,"
                                            + "first_seen_at BIGINT NOT NULL,"
                                            + "explored_cells INT NOT NULL DEFAULT 1,"
                                            + "PRIMARY KEY (world, biome_key)"
                                            + ")" + opts
                            );

                            st.executeUpdate(
                                    "CREATE TABLE IF NOT EXISTS " + ctx.table(TABLE_FACILITY_COUNTERS) + " ("
                                            + "kind VARCHAR(24) NOT NULL,"
                                            + "entity_id VARCHAR(128) NOT NULL,"
                                            + "world VARCHAR(64) NOT NULL DEFAULT '',"
                                            + "total_count BIGINT NOT NULL DEFAULT 0,"
                                            + "updated_at BIGINT NOT NULL DEFAULT 0,"
                                            + "PRIMARY KEY (kind, entity_id)"
                                            + ")" + opts
                            );
                        }
                    }
                },
                new DatabaseMigration() {
                    @Override
                    public String moduleId() {
                        return "atlas";
                    }

                    @Override
                    public int version() {
                        return 2;
                    }

                    @Override
                    public String description() {
                        return "Create Living Atlas weekly point-to-point transit trail edges table";
                    }

                    @Override
                    public void migrate(MigrationContext ctx) throws SQLException {
                        String opts = ctx.dialect().tableOptions();
                        try (Statement st = ctx.connection().createStatement()) {
                            st.executeUpdate(
                                    "CREATE TABLE IF NOT EXISTS " + ctx.table(TABLE_WEEKLY_TRAILS) + " ("
                                            + "world VARCHAR(64) NOT NULL,"
                                            + "week_key VARCHAR(16) NOT NULL,"
                                            + "ax INT NOT NULL,"
                                            + "az INT NOT NULL,"
                                            + "bx INT NOT NULL,"
                                            + "bz INT NOT NULL,"
                                            + "edge_count INT NOT NULL DEFAULT 0,"
                                            + "PRIMARY KEY (world, week_key, ax, az, bx, bz)"
                                            + ")" + opts
                            );
                        }
                    }
                }
        );
    }

    public LoadedAtlasState loadAllSync() {
        Map<WeeklyCellKey, WeeklyCellRecord> cells = new HashMap<>();
        Map<WorldBiomeKey, WorldBiomeRecord> biomes = new HashMap<>();
        Map<CounterKey, FacilityCounterRecord> counters = new HashMap<>();
        Map<TrailEdgeKey, WeeklyTrailRecord> trails = new HashMap<>();

        if (!isDatabaseAvailable()) {
            return new LoadedAtlasState(cells, biomes, counters, trails);
        }

        try {
            db.withConnection(conn -> {
                loadWeeklyCells(conn, cells);
                loadWorldBiomes(conn, biomes);
                loadFacilityCounters(conn, counters);
                loadWeeklyTrails(conn, trails);
                return null;
            });
        } catch (Exception e) {
            logger.warning("[LivingAtlas] 讀取資料庫圖誌資料失敗，將以空狀態降級運行：" + e.getMessage());
        }
        return new LoadedAtlasState(cells, biomes, counters, trails);
    }

    public CompletableFuture<Void> saveBatchAsync(
            Collection<WeeklyCellRecord> dirtyCells,
            Collection<WorldBiomeRecord> dirtyBiomes,
            Collection<FacilityCounterRecord> dirtyCounters,
            Collection<WeeklyTrailRecord> dirtyTrails,
            Set<String> keepWeeks
    ) {
        if (!isDatabaseAvailable()) {
            return CompletableFuture.completedFuture(null);
        }
        List<WeeklyCellRecord> cellCopy = new ArrayList<>(dirtyCells);
        List<WorldBiomeRecord> biomeCopy = new ArrayList<>(dirtyBiomes);
        List<FacilityCounterRecord> counterCopy = new ArrayList<>(dirtyCounters);
        List<WeeklyTrailRecord> trailCopy = new ArrayList<>(dirtyTrails);
        Set<String> keepCopy = Set.copyOf(keepWeeks);

        return serializedTransactionVoidAsync(conn -> persistBatch(conn, cellCopy, biomeCopy, counterCopy, trailCopy, keepCopy));
    }

    public void saveBatchSync(
            Collection<WeeklyCellRecord> dirtyCells,
            Collection<WorldBiomeRecord> dirtyBiomes,
            Collection<FacilityCounterRecord> dirtyCounters,
            Collection<WeeklyTrailRecord> dirtyTrails,
            Set<String> keepWeeks
    ) {
        if (!isDatabaseAvailable()) {
            return;
        }
        try {
            db.withConnection(conn -> {
                boolean prevAuto = conn.getAutoCommit();
                conn.setAutoCommit(false);
                try {
                    persistBatch(conn, dirtyCells, dirtyBiomes, dirtyCounters, dirtyTrails, keepWeeks);
                    conn.commit();
                } catch (Exception e) {
                    conn.rollback();
                    throw e;
                } finally {
                    conn.setAutoCommit(prevAuto);
                }
                return null;
            });
        } catch (Exception e) {
            logger.warning("[LivingAtlas] 同步落盤失敗：" + e.getMessage());
        }
    }

    public void deleteWorldSync(String worldName) {
        if (!isDatabaseAvailable() || worldName == null || worldName.isBlank()) {
            return;
        }
        try {
            db.withConnection(conn -> {
                boolean prevAuto = conn.getAutoCommit();
                conn.setAutoCommit(false);
                try {
                    for (String tbl : List.of(TABLE_WEEKLY_CELLS, TABLE_WORLD_BIOMES, TABLE_FACILITY_COUNTERS, TABLE_WEEKLY_TRAILS)) {
                        try (PreparedStatement ps = conn.prepareStatement("DELETE FROM " + table(tbl) + " WHERE world = ?")) {
                            ps.setString(1, worldName);
                            ps.executeUpdate();
                        }
                    }
                    conn.commit();
                } catch (Exception e) {
                    conn.rollback();
                    throw e;
                } finally {
                    conn.setAutoCommit(prevAuto);
                }
                return null;
            });
        } catch (Exception e) {
            logger.warning("[LivingAtlas] 清除世界 [" + worldName + "] 資料失敗：" + e.getMessage());
        }
    }

    private void loadWeeklyCells(Connection conn, Map<WeeklyCellKey, WeeklyCellRecord> out) throws SQLException {
        String sql = "SELECT world, week_key, cx, cz, placed, broken, travel_walk, travel_vehicle, travel_elytra, dominant_biome FROM "
                + table(TABLE_WEEKLY_CELLS);
        try (PreparedStatement ps = conn.prepareStatement(sql); ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                WeeklyCellRecord rec = new WeeklyCellRecord(
                        rs.getString(1), rs.getString(2), rs.getInt(3), rs.getInt(4),
                        rs.getInt(5), rs.getInt(6), rs.getInt(7), rs.getInt(8), rs.getInt(9), rs.getString(10)
                );
                out.put(new WeeklyCellKey(rec.world(), rec.weekKey(), rec.cx(), rec.cz()), rec);
            }
        }
    }

    private void loadWorldBiomes(Connection conn, Map<WorldBiomeKey, WorldBiomeRecord> out) throws SQLException {
        String sql = "SELECT world, biome_key, first_seen_at, explored_cells FROM " + table(TABLE_WORLD_BIOMES);
        try (PreparedStatement ps = conn.prepareStatement(sql); ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                WorldBiomeRecord rec = new WorldBiomeRecord(rs.getString(1), rs.getString(2), rs.getLong(3), rs.getInt(4));
                out.put(new WorldBiomeKey(rec.world(), rec.biomeKey()), rec);
            }
        }
    }

    private void loadFacilityCounters(Connection conn, Map<CounterKey, FacilityCounterRecord> out) throws SQLException {
        String sql = "SELECT kind, entity_id, world, total_count, updated_at FROM " + table(TABLE_FACILITY_COUNTERS);
        try (PreparedStatement ps = conn.prepareStatement(sql); ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                FacilityCounterRecord rec = new FacilityCounterRecord(
                        rs.getString(1), rs.getString(2), rs.getString(3), rs.getLong(4), rs.getLong(5)
                );
                out.put(new CounterKey(rec.kind(), rec.entityId()), rec);
            }
        }
    }

    private void loadWeeklyTrails(Connection conn, Map<TrailEdgeKey, WeeklyTrailRecord> out) throws SQLException {
        String sql = "SELECT world, week_key, ax, az, bx, bz, edge_count FROM " + table(TABLE_WEEKLY_TRAILS);
        try (PreparedStatement ps = conn.prepareStatement(sql); ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                WeeklyTrailRecord rec = new WeeklyTrailRecord(
                        rs.getString(1), rs.getString(2), rs.getInt(3), rs.getInt(4),
                        rs.getInt(5), rs.getInt(6), rs.getInt(7)
                );
                out.put(new TrailEdgeKey(rec.world(), rec.weekKey(), rec.ax(), rec.az(), rec.bx(), rec.bz()), rec);
            }
        }
    }

    private void persistBatch(
            Connection conn,
            Collection<WeeklyCellRecord> dirtyCells,
            Collection<WorldBiomeRecord> dirtyBiomes,
            Collection<FacilityCounterRecord> dirtyCounters,
            Collection<WeeklyTrailRecord> dirtyTrails,
            Set<String> keepWeeks
    ) throws SQLException {
        if (!dirtyCells.isEmpty()) {
            String cellUpsert = dialect().upsertSql(
                    table(TABLE_WEEKLY_CELLS),
                    List.of("world", "week_key", "cx", "cz"),
                    List.of("placed", "broken", "travel_walk", "travel_vehicle", "travel_elytra", "dominant_biome")
            );
            try (PreparedStatement ps = conn.prepareStatement(cellUpsert)) {
                for (WeeklyCellRecord r : dirtyCells) {
                    ps.setString(1, r.world());
                    ps.setString(2, r.weekKey());
                    ps.setInt(3, r.cx());
                    ps.setInt(4, r.cz());
                    ps.setInt(5, r.placed());
                    ps.setInt(6, r.broken());
                    ps.setInt(7, r.travelWalk());
                    ps.setInt(8, r.travelVehicle());
                    ps.setInt(9, r.travelElytra());
                    ps.setString(10, r.dominantBiome() != null ? r.dominantBiome() : "unknown");
                    ps.addBatch();
                }
                ps.executeBatch();
            }
        }

        if (!dirtyBiomes.isEmpty()) {
            String biomeUpsert = dialect().upsertSql(
                    table(TABLE_WORLD_BIOMES),
                    List.of("world", "biome_key"),
                    List.of("first_seen_at", "explored_cells")
            );
            try (PreparedStatement ps = conn.prepareStatement(biomeUpsert)) {
                for (WorldBiomeRecord r : dirtyBiomes) {
                    ps.setString(1, r.world());
                    ps.setString(2, r.biomeKey());
                    ps.setLong(3, r.firstSeenAt());
                    ps.setInt(4, r.exploredCells());
                    ps.addBatch();
                }
                ps.executeBatch();
            }
        }

        if (!dirtyCounters.isEmpty()) {
            String counterUpsert = dialect().upsertSql(
                    table(TABLE_FACILITY_COUNTERS),
                    List.of("kind", "entity_id"),
                    List.of("world", "total_count", "updated_at")
            );
            try (PreparedStatement ps = conn.prepareStatement(counterUpsert)) {
                for (FacilityCounterRecord r : dirtyCounters) {
                    ps.setString(1, r.kind());
                    ps.setString(2, r.entityId());
                    ps.setString(3, r.world() != null ? r.world() : "");
                    ps.setLong(4, r.totalCount());
                    ps.setLong(5, r.updatedAt());
                    ps.addBatch();
                }
                ps.executeBatch();
            }
        }

        if (!dirtyTrails.isEmpty()) {
            String trailUpsert = dialect().upsertSql(
                    table(TABLE_WEEKLY_TRAILS),
                    List.of("world", "week_key", "ax", "az", "bx", "bz"),
                    List.of("edge_count")
            );
            try (PreparedStatement ps = conn.prepareStatement(trailUpsert)) {
                for (WeeklyTrailRecord r : dirtyTrails) {
                    ps.setString(1, r.world());
                    ps.setString(2, r.weekKey());
                    ps.setInt(3, r.ax());
                    ps.setInt(4, r.az());
                    ps.setInt(5, r.bx());
                    ps.setInt(6, r.bz());
                    ps.setInt(7, r.count());
                    ps.addBatch();
                }
                ps.executeBatch();
            }
        }

        if (keepWeeks != null && !keepWeeks.isEmpty()) {
            StringBuilder placeholders = new StringBuilder();
            for (int i = 0; i < keepWeeks.size(); i++) {
                if (i > 0) placeholders.append(',');
                placeholders.append('?');
            }
            for (String tbl : List.of(TABLE_WEEKLY_CELLS, TABLE_WEEKLY_TRAILS)) {
                String pruneSql = "DELETE FROM " + table(tbl) + " WHERE week_key NOT IN (" + placeholders + ")";
                try (PreparedStatement ps = conn.prepareStatement(pruneSql)) {
                    int idx = 1;
                    for (String w : keepWeeks) {
                        ps.setString(idx++, w);
                    }
                    ps.executeUpdate();
                }
            }
        }
    }
}
