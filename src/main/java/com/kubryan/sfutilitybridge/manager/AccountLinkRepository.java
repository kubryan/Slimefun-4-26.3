package com.kubryan.sfutilitybridge.manager;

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
 * 玩家 1 對 1 雙向帳號綁定資料存取層（sfub_account_links）。
 */
public final class AccountLinkRepository extends AbstractRepository {

    public static final String TABLE_BASE = "account_links";

    public record LoadedLinks(Map<UUID, UUID> links, Map<UUID, String> names) {
    }

    public AccountLinkRepository(DatabaseManager db) {
        super(db, "account_links");
    }

    @Override
    protected List<DatabaseMigration> defineMigrations() {
        return List.of(new DatabaseMigration() {
            @Override
            public String moduleId() {
                return "account_links";
            }

            @Override
            public int version() {
                return 1;
            }

            @Override
            public String description() {
                return "Create 1-to-1 player account links table";
            }

            @Override
            public void migrate(MigrationContext ctx) throws SQLException {
                ctx.execute(
                        "CREATE TABLE IF NOT EXISTS " + ctx.table(TABLE_BASE) + " ("
                                + "player_uuid VARCHAR(36) NOT NULL PRIMARY KEY, "
                                + "partner_uuid VARCHAR(36) NOT NULL, "
                                + "player_name VARCHAR(32) NOT NULL, "
                                + "updated_at BIGINT NOT NULL"
                                + ")" + ctx.dialect().tableOptions()
                );
            }
        });
    }

    public boolean isReady() {
        return isDatabaseAvailable();
    }

    public LoadedLinks loadAllSync() {
        Map<UUID, UUID> links = new HashMap<>();
        Map<UUID, String> names = new HashMap<>();
        if (!isDatabaseAvailable()) {
            return new LoadedLinks(links, names);
        }
        String sql = "SELECT player_uuid, partner_uuid, player_name FROM " + table(TABLE_BASE);
        db.withConnection(conn -> {
            try (PreparedStatement ps = conn.prepareStatement(sql);
                 ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    try {
                        UUID self = UUID.fromString(rs.getString("player_uuid"));
                        UUID partner = UUID.fromString(rs.getString("partner_uuid"));
                        String name = rs.getString("player_name");
                        if (!self.equals(partner)) {
                            links.put(self, partner);
                            links.put(partner, self);
                        }
                        if (name != null && !name.isBlank()) {
                            names.put(self, name);
                        }
                    } catch (IllegalArgumentException ignored) {
                    }
                }
            }
            return null;
        });
        return new LoadedLinks(links, names);
    }

    public void saveAllSync(Map<UUID, UUID> links, Map<UUID, String> names) {
        if (!isDatabaseAvailable()) {
            return;
        }
        String deleteSql = "DELETE FROM " + table(TABLE_BASE);
        String upsertSql = dialect().upsertSql(
                table(TABLE_BASE),
                List.of("player_uuid"),
                List.of("partner_uuid", "player_name", "updated_at")
        );
        long now = System.currentTimeMillis();
        db.inTransaction(conn -> {
            try (PreparedStatement del = conn.prepareStatement(deleteSql)) {
                del.executeUpdate();
            }
            if (!links.isEmpty()) {
                try (PreparedStatement ps = conn.prepareStatement(upsertSql)) {
                    for (Map.Entry<UUID, UUID> entry : links.entrySet()) {
                        UUID self = entry.getKey();
                        String name = names.getOrDefault(self, "");
                        ps.setString(1, self.toString());
                        ps.setString(2, entry.getValue().toString());
                        ps.setString(3, name);
                        ps.setLong(4, now);
                        ps.addBatch();
                    }
                    ps.executeBatch();
                }
            }
            return null;
        });
    }

    public void saveAllAsync(Map<UUID, UUID> links, Map<UUID, String> names) {
        if (!isDatabaseAvailable()) {
            return;
        }
        Map<UUID, UUID> linksCopy = new HashMap<>(links);
        Map<UUID, String> namesCopy = new HashMap<>(names);
        long now = System.currentTimeMillis();
        serializedTransactionVoidAsync(conn -> {
            String deleteSql = "DELETE FROM " + table(TABLE_BASE);
            String upsertSql = dialect().upsertSql(
                    table(TABLE_BASE),
                    List.of("player_uuid"),
                    List.of("partner_uuid", "player_name", "updated_at")
            );
            try (PreparedStatement del = conn.prepareStatement(deleteSql)) {
                del.executeUpdate();
            }
            if (!linksCopy.isEmpty()) {
                try (PreparedStatement ps = conn.prepareStatement(upsertSql)) {
                    for (Map.Entry<UUID, UUID> entry : linksCopy.entrySet()) {
                        UUID self = entry.getKey();
                        String name = namesCopy.getOrDefault(self, "");
                        ps.setString(1, self.toString());
                        ps.setString(2, entry.getValue().toString());
                        ps.setString(3, name);
                        ps.setLong(4, now);
                        ps.addBatch();
                    }
                    ps.executeBatch();
                }
            }
        });
    }
}
