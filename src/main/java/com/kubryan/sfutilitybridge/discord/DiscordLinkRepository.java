package com.kubryan.sfutilitybridge.discord;

import com.kubryan.sfutilitybridge.database.AbstractRepository;
import com.kubryan.sfutilitybridge.database.DatabaseManager;
import com.kubryan.sfutilitybridge.database.DatabaseMigration;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * MC ↔ Discord 帳號綁定資料存取層，繼承資料庫基底 {@link AbstractRepository}。
 */
public final class DiscordLinkRepository extends AbstractRepository {

    public static final String TABLE_BASE = "discord_links";

    public record DiscordLinkRecord(
            UUID mcUuid,
            String mcName,
            String discordId,
            String discordName,
            long linkedAt
    ) {
    }

    public DiscordLinkRepository(DatabaseManager db) {
        super(db, "discord_link");
    }

    @Override
    protected List<DatabaseMigration> defineMigrations() {
        return List.of(new DatabaseMigration() {
            @Override
            public String moduleId() {
                return "discord_link";
            }

            @Override
            public int version() {
                return 1;
            }

            @Override
            public String description() {
                return "Create MC-Discord bidirectional account link table";
            }

            @Override
            public void migrate(MigrationContext ctx) throws SQLException {
                String tableName = ctx.table(TABLE_BASE);
                ctx.execute(
                        "CREATE TABLE IF NOT EXISTS " + tableName + " ("
                                + "mc_uuid VARCHAR(36) NOT NULL PRIMARY KEY, "
                                + "mc_name VARCHAR(32) NOT NULL, "
                                + "discord_id VARCHAR(32) NOT NULL UNIQUE, "
                                + "discord_name VARCHAR(64) NOT NULL, "
                                + "linked_at BIGINT NOT NULL"
                                + ")" + ctx.dialect().tableOptions()
                );
            }
        });
    }

    public boolean isReady() {
        return isDatabaseAvailable();
    }

    public CompletableFuture<Optional<DiscordLinkRecord>> findByMcUuid(UUID mcUuid) {
        if (!isDatabaseAvailable()) {
            return CompletableFuture.completedFuture(Optional.empty());
        }
        String sql = "SELECT mc_uuid, mc_name, discord_id, discord_name, linked_at FROM "
                + table(TABLE_BASE) + " WHERE mc_uuid = ?";
        return queryOneAsync(sql, ps -> ps.setString(1, mcUuid.toString()), DiscordLinkRepository::mapRow);
    }

    public CompletableFuture<Optional<DiscordLinkRecord>> findByDiscordId(String discordId) {
        if (!isDatabaseAvailable()) {
            return CompletableFuture.completedFuture(Optional.empty());
        }
        String sql = "SELECT mc_uuid, mc_name, discord_id, discord_name, linked_at FROM "
                + table(TABLE_BASE) + " WHERE discord_id = ?";
        return queryOneAsync(sql, ps -> ps.setString(1, discordId), DiscordLinkRepository::mapRow);
    }

    public CompletableFuture<List<DiscordLinkRecord>> findAll() {
        if (!isDatabaseAvailable()) {
            return CompletableFuture.completedFuture(List.of());
        }
        String sql = "SELECT mc_uuid, mc_name, discord_id, discord_name, linked_at FROM " + table(TABLE_BASE);
        return queryListAsync(sql, null, DiscordLinkRepository::mapRow);
    }

    public CompletableFuture<Integer> upsertLink(DiscordLinkRecord record) {
        return upsertAsync(
                TABLE_BASE,
                List.of("mc_uuid"),
                List.of("mc_name", "discord_id", "discord_name", "linked_at"),
                ps -> {
                    ps.setString(1, record.mcUuid().toString());
                    ps.setString(2, record.mcName());
                    ps.setString(3, record.discordId());
                    ps.setString(4, record.discordName());
                    ps.setLong(5, record.linkedAt());
                }
        );
    }

    public CompletableFuture<Integer> deleteByMcUuid(UUID mcUuid) {
        String sql = "DELETE FROM " + table(TABLE_BASE) + " WHERE mc_uuid = ?";
        return updateAsync(sql, ps -> ps.setString(1, mcUuid.toString()));
    }

    public CompletableFuture<Integer> deleteByDiscordId(String discordId) {
        String sql = "DELETE FROM " + table(TABLE_BASE) + " WHERE discord_id = ?";
        return updateAsync(sql, ps -> ps.setString(1, discordId));
    }

    private static DiscordLinkRecord mapRow(ResultSet rs) throws SQLException {
        return new DiscordLinkRecord(
                UUID.fromString(rs.getString("mc_uuid")),
                rs.getString("mc_name"),
                rs.getString("discord_id"),
                rs.getString("discord_name"),
                rs.getLong("linked_at")
        );
    }
}
