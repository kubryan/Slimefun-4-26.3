package com.kubryan.sfutilitybridge.xp;

import com.kubryan.sfutilitybridge.database.AbstractRepository;
import com.kubryan.sfutilitybridge.database.DatabaseManager;
import com.kubryan.sfutilitybridge.database.DatabaseMigration;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * 經驗銀行資料存取層（sfub_xp_bank）。
 */
public final class XpBankRepository extends AbstractRepository {

    public static final String TABLE_BASE = "xp_bank";

    public XpBankRepository(DatabaseManager db) {
        super(db, "xp_bank");
    }

    @Override
    protected List<DatabaseMigration> defineMigrations() {
        return List.of(new DatabaseMigration() {
            @Override
            public String moduleId() {
                return "xp_bank";
            }

            @Override
            public int version() {
                return 1;
            }

            @Override
            public String description() {
                return "Create XP bank balance table";
            }

            @Override
            public void migrate(MigrationContext ctx) throws SQLException {
                ctx.execute(
                        "CREATE TABLE IF NOT EXISTS " + ctx.table(TABLE_BASE) + " ("
                                + "player_uuid VARCHAR(36) NOT NULL PRIMARY KEY, "
                                + "stored_points INT NOT NULL, "
                                + "updated_at BIGINT NOT NULL"
                                + ")" + ctx.dialect().tableOptions()
                );
            }
        });
    }

    public boolean isReady() {
        return isDatabaseAvailable();
    }

    public Map<UUID, Integer> loadAllSync() {
        Map<UUID, Integer> result = new HashMap<>();
        if (!isDatabaseAvailable()) {
            return result;
        }
        String sql = "SELECT player_uuid, stored_points FROM " + table(TABLE_BASE);
        db.withConnection(conn -> {
            try (PreparedStatement ps = conn.prepareStatement(sql);
                 ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    try {
                        UUID uuid = UUID.fromString(rs.getString("player_uuid"));
                        int points = Math.max(0, rs.getInt("stored_points"));
                        if (points > 0) {
                            result.put(uuid, points);
                        }
                    } catch (IllegalArgumentException ignored) {
                    }
                }
            }
            return null;
        });
        return result;
    }

    public void saveAllSync(Map<UUID, Integer> balances) {
        if (!isDatabaseAvailable()) {
            return;
        }
        Map<UUID, Integer> snapshot = Map.copyOf(balances);
        db.inTransaction(conn -> {
            writeAllOnConnection(conn, snapshot);
            return null;
        });
    }

    public CompletableFuture<Void> saveAllAsync(Map<UUID, Integer> balances) {
        if (!isDatabaseAvailable()) {
            return CompletableFuture.completedFuture(null);
        }
        Map<UUID, Integer> snapshot = Map.copyOf(balances);
        return transactionVoidAsync(conn -> writeAllOnConnection(conn, snapshot));
    }

    private void writeAllOnConnection(Connection conn, Map<UUID, Integer> balances) throws SQLException {
        String deleteSql = "DELETE FROM " + table(TABLE_BASE);
        String upsertSql = dialect().upsertSql(table(TABLE_BASE), List.of("player_uuid"), List.of("stored_points", "updated_at"));
        long now = System.currentTimeMillis();
        try (PreparedStatement del = conn.prepareStatement(deleteSql)) {
            del.executeUpdate();
        }
        if (!balances.isEmpty()) {
            try (PreparedStatement ps = conn.prepareStatement(upsertSql)) {
                for (Map.Entry<UUID, Integer> entry : balances.entrySet()) {
                    if (entry.getValue() <= 0) {
                        continue;
                    }
                    ps.setString(1, entry.getKey().toString());
                    ps.setInt(2, entry.getValue());
                    ps.setLong(3, now);
                    ps.addBatch();
                }
                ps.executeBatch();
            }
        }
    }

    public CompletableFuture<Integer> upsertBalanceAsync(UUID uuid, int points) {
        if (!isDatabaseAvailable()) {
            return CompletableFuture.completedFuture(0);
        }
        if (points <= 0) {
            String delSql = "DELETE FROM " + table(TABLE_BASE) + " WHERE player_uuid = ?";
            return updateAsync(delSql, ps -> ps.setString(1, uuid.toString()));
        }
        long now = System.currentTimeMillis();
        return upsertAsync(TABLE_BASE, List.of("player_uuid"), List.of("stored_points", "updated_at"), ps -> {
            ps.setString(1, uuid.toString());
            ps.setInt(2, points);
            ps.setLong(3, now);
        });
    }
}
