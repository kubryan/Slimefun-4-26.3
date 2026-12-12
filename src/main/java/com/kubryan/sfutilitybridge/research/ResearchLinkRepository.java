package com.kubryan.sfutilitybridge.research;

import com.kubryan.sfutilitybridge.database.AbstractRepository;
import com.kubryan.sfutilitybridge.database.DatabaseManager;
import com.kubryan.sfutilitybridge.database.DatabaseMigration;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Slimefun 研究進度雙向同步綁定資料存取層（sfub_research_links）。
 */
public final class ResearchLinkRepository extends AbstractRepository {

    public static final String TABLE_BASE = "research_links";

    public ResearchLinkRepository(DatabaseManager db) {
        super(db, "research_links");
    }

    @Override
    protected List<DatabaseMigration> defineMigrations() {
        return List.of(new DatabaseMigration() {
            @Override
            public String moduleId() {
                return "research_links";
            }

            @Override
            public int version() {
                return 1;
            }

            @Override
            public String description() {
                return "Create Slimefun research sync account links table";
            }

            @Override
            public void migrate(MigrationContext ctx) throws SQLException {
                ctx.execute(
                        "CREATE TABLE IF NOT EXISTS " + ctx.table(TABLE_BASE) + " ("
                                + "player_uuid VARCHAR(36) NOT NULL PRIMARY KEY, "
                                + "partner_uuid VARCHAR(36) NOT NULL, "
                                + "partner_name VARCHAR(32) NOT NULL, "
                                + "linked_at BIGINT NOT NULL"
                                + ")" + ctx.dialect().tableOptions()
                );
            }
        });
    }

    public boolean isReady() {
        return isDatabaseAvailable();
    }

    public Map<UUID, ResearchSyncManager.LinkedAccount> loadAllSync() {
        Map<UUID, ResearchSyncManager.LinkedAccount> result = new HashMap<>();
        if (!isDatabaseAvailable()) {
            return result;
        }
        String sql = "SELECT player_uuid, partner_uuid, partner_name, linked_at FROM " + table(TABLE_BASE);
        db.withConnection(conn -> {
            try (PreparedStatement ps = conn.prepareStatement(sql);
                 ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    try {
                        UUID self = UUID.fromString(rs.getString("player_uuid"));
                        UUID partner = UUID.fromString(rs.getString("partner_uuid"));
                        String partnerName = rs.getString("partner_name");
                        long linkedAt = rs.getLong("linked_at");
                        result.put(self, new ResearchSyncManager.LinkedAccount(partner, partnerName, linkedAt));
                    } catch (IllegalArgumentException ignored) {
                    }
                }
            }
            return null;
        });
        return result;
    }

    public void saveAllSync(Map<UUID, ResearchSyncManager.LinkedAccount> links) {
        if (!isDatabaseAvailable()) {
            return;
        }
        String deleteSql = "DELETE FROM " + table(TABLE_BASE);
        String upsertSql = dialect().upsertSql(
                table(TABLE_BASE),
                List.of("player_uuid"),
                List.of("partner_uuid", "partner_name", "linked_at")
        );
        db.inTransaction(conn -> {
            try (PreparedStatement del = conn.prepareStatement(deleteSql)) {
                del.executeUpdate();
            }
            if (!links.isEmpty()) {
                try (PreparedStatement ps = conn.prepareStatement(upsertSql)) {
                    for (Map.Entry<UUID, ResearchSyncManager.LinkedAccount> entry : links.entrySet()) {
                        ResearchSyncManager.LinkedAccount acc = entry.getValue();
                        ps.setString(1, entry.getKey().toString());
                        ps.setString(2, acc.partnerUuid().toString());
                        ps.setString(3, acc.partnerName());
                        ps.setLong(4, acc.linkedAt());
                        ps.addBatch();
                    }
                    ps.executeBatch();
                }
            }
            return null;
        });
    }

    public void saveAllAsync(Map<UUID, ResearchSyncManager.LinkedAccount> links) {
        if (!isDatabaseAvailable()) {
            return;
        }
        Map<UUID, ResearchSyncManager.LinkedAccount> copy = new HashMap<>(links);
        serializedTransactionVoidAsync(conn -> {
            String deleteSql = "DELETE FROM " + table(TABLE_BASE);
            String upsertSql = dialect().upsertSql(
                    table(TABLE_BASE),
                    List.of("player_uuid"),
                    List.of("partner_uuid", "partner_name", "linked_at")
            );
            try (PreparedStatement del = conn.prepareStatement(deleteSql)) {
                del.executeUpdate();
            }
            if (!copy.isEmpty()) {
                try (PreparedStatement ps = conn.prepareStatement(upsertSql)) {
                    for (Map.Entry<UUID, ResearchSyncManager.LinkedAccount> entry : copy.entrySet()) {
                        ResearchSyncManager.LinkedAccount acc = entry.getValue();
                        ps.setString(1, entry.getKey().toString());
                        ps.setString(2, acc.partnerUuid().toString());
                        ps.setString(3, acc.partnerName());
                        ps.setLong(4, acc.linkedAt());
                        ps.addBatch();
                    }
                    ps.executeBatch();
                }
            }
        });
    }
}
