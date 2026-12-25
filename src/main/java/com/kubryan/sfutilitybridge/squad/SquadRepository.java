package com.kubryan.sfutilitybridge.squad;

import com.kubryan.sfutilitybridge.database.AbstractRepository;
import com.kubryan.sfutilitybridge.database.DatabaseManager;
import com.kubryan.sfutilitybridge.database.DatabaseMigration;
import com.kubryan.sfutilitybridge.database.DatabaseType;
import com.kubryan.sfutilitybridge.database.SqlDialect;
import com.kubryan.sfutilitybridge.squad.SquadModels.Squad;
import com.kubryan.sfutilitybridge.squad.SquadModels.SquadInvite;
import com.kubryan.sfutilitybridge.squad.SquadModels.SquadLink;
import com.kubryan.sfutilitybridge.squad.SquadModels.SquadMember;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * 統一小隊資料庫存取層（繼承 {@link AbstractRepository}），同時支援 SQLite / MySQL / MariaDB。
 */
public final class SquadRepository extends AbstractRepository {

    public static final String MODULE_ID = "squad";
    static final String TABLE_SQUADS = "squads";
    static final String TABLE_MEMBERS = "squad_members";
    static final String TABLE_INVITES = "squad_invites";
    static final String TABLE_LINKS = "squad_links";

    public SquadRepository(DatabaseManager db) {
        super(db, MODULE_ID);
    }

    @Override
    protected List<DatabaseMigration> defineMigrations() {
        return List.of(createV1Migration());
    }

    public static DatabaseMigration createV1Migration() {
        return new DatabaseMigration() {
            @Override
            public String moduleId() {
                return MODULE_ID;
            }

            @Override
            public int version() {
                return 1;
            }

            @Override
            public String description() {
                return "Create squads, squad_members, squad_invites, and squad_links tables";
            }

            @Override
            public void migrate(MigrationContext ctx) throws SQLException {
                SqlDialect d = ctx.dialect();
                String tSquads = d.quote(ctx.table(TABLE_SQUADS));
                String tMembers = d.quote(ctx.table(TABLE_MEMBERS));
                String tInvites = d.quote(ctx.table(TABLE_INVITES));
                String tLinks = d.quote(ctx.table(TABLE_LINKS));

                String sqlSquads = "CREATE TABLE IF NOT EXISTS " + tSquads + " ("
                        + "`squad_id` VARCHAR(36) NOT NULL PRIMARY KEY, "
                        + "`name` VARCHAR(32) NOT NULL, "
                        + "`owner_uuid` VARCHAR(36) NOT NULL, "
                        + "`tag` VARCHAR(16), "
                        + "`color` VARCHAR(16) NOT NULL, "
                        + "`created_at` BIGINT NOT NULL, "
                        + "`updated_at` BIGINT NOT NULL"
                        + ")" + d.tableOptions();

                String sqlMembers = "CREATE TABLE IF NOT EXISTS " + tMembers + " ("
                        + "`squad_id` VARCHAR(36) NOT NULL, "
                        + "`player_uuid` VARCHAR(36) NOT NULL, "
                        + "`role` VARCHAR(16) NOT NULL, "
                        + "`notify_enabled` BOOLEAN NOT NULL, "
                        + "`joined_at` BIGINT NOT NULL, "
                        + "PRIMARY KEY (`squad_id`, `player_uuid`)"
                        + ")" + d.tableOptions();

                String sqlInvites = "CREATE TABLE IF NOT EXISTS " + tInvites + " ("
                        + "`invite_id` VARCHAR(36) NOT NULL PRIMARY KEY, "
                        + "`squad_id` VARCHAR(36) NOT NULL, "
                        + "`inviter_uuid` VARCHAR(36) NOT NULL, "
                        + "`target_uuid` VARCHAR(36) NOT NULL, "
                        + "`created_at` BIGINT NOT NULL, "
                        + "`expires_at` BIGINT NOT NULL"
                        + ")" + d.tableOptions();

                String sqlLinks = "CREATE TABLE IF NOT EXISTS " + tLinks + " ("
                        + "`squad_id` VARCHAR(36) NOT NULL, "
                        + "`module_type` VARCHAR(16) NOT NULL, "
                        + "`resource_id` VARCHAR(128) NOT NULL, "
                        + "`grant_level` VARCHAR(16) NOT NULL, "
                        + "`linked_by` VARCHAR(36) NOT NULL, "
                        + "`created_at` BIGINT NOT NULL, "
                        + "PRIMARY KEY (`squad_id`, `module_type`, `resource_id`)"
                        + ")" + d.tableOptions();

                try (Statement st = ctx.connection().createStatement()) {
                    st.execute(sqlSquads);
                    st.execute(sqlMembers);
                    st.execute(sqlInvites);
                    st.execute(sqlLinks);
                }

                // 索引建立採容錯方式（MySQL / MariaDB 重複建立時忽略）
                tryCreateIndex(ctx.connection(), d, ctx.table(TABLE_MEMBERS),
                        "idx_" + ctx.table(TABLE_MEMBERS) + "_player", "`player_uuid`");
                tryCreateIndex(ctx.connection(), d, ctx.table(TABLE_INVITES),
                        "idx_" + ctx.table(TABLE_INVITES) + "_target", "`target_uuid`");
                tryCreateIndex(ctx.connection(), d, ctx.table(TABLE_LINKS),
                        "idx_" + ctx.table(TABLE_LINKS) + "_resource", "`module_type`, `resource_id`");
            }

            private void tryCreateIndex(Connection conn, SqlDialect d, String tableName, String indexName, String cols) {
                String sql = (d.type() == DatabaseType.SQLITE)
                        ? "CREATE INDEX IF NOT EXISTS " + d.quote(indexName) + " ON " + d.quote(tableName) + " (" + cols + ")"
                        : "CREATE INDEX " + d.quote(indexName) + " ON " + d.quote(tableName) + " (" + cols + ")";
                try (Statement st = conn.createStatement()) {
                    st.execute(sql);
                } catch (SQLException ignored) {
                    // MySQL/MariaDB 若索引已存在可安全忽略
                }
            }
        };
    }

    public record Snapshot(
            List<Squad> squads,
            List<SquadMember> members,
            List<SquadInvite> invites,
            List<SquadLink> links
    ) {
    }

    public Snapshot loadAll(long nowMs) {
        return db.withConnection(conn -> {
            SqlDialect d = db.getDialect();
            List<Squad> squads = new ArrayList<>();
            try (PreparedStatement ps = conn.prepareStatement(
                    "SELECT `squad_id`, `name`, `owner_uuid`, `tag`, `color`, `created_at`, `updated_at` FROM "
                            + d.quote(table(TABLE_SQUADS)));
                 ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    squads.add(new Squad(
                            UUID.fromString(rs.getString(1)),
                            rs.getString(2),
                            UUID.fromString(rs.getString(3)),
                            rs.getString(4),
                            rs.getString(5),
                            rs.getLong(6),
                            rs.getLong(7)
                    ));
                }
            }

            List<SquadMember> members = new ArrayList<>();
            try (PreparedStatement ps = conn.prepareStatement(
                    "SELECT `squad_id`, `player_uuid`, `role`, `notify_enabled`, `joined_at` FROM "
                            + d.quote(table(TABLE_MEMBERS)));
                 ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    members.add(new SquadMember(
                            UUID.fromString(rs.getString(1)),
                            UUID.fromString(rs.getString(2)),
                            SquadRole.fromString(rs.getString(3)),
                            rs.getBoolean(4),
                            rs.getLong(5)
                    ));
                }
            }

            // 載入時順手清掉過期邀請
            try (PreparedStatement ps = conn.prepareStatement(
                    "DELETE FROM " + d.quote(table(TABLE_INVITES)) + " WHERE `expires_at` < ?")) {
                ps.setLong(1, nowMs);
                ps.executeUpdate();
            }

            List<SquadInvite> invites = new ArrayList<>();
            try (PreparedStatement ps = conn.prepareStatement(
                    "SELECT `invite_id`, `squad_id`, `inviter_uuid`, `target_uuid`, `created_at`, `expires_at` FROM "
                            + d.quote(table(TABLE_INVITES)))) {
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        invites.add(new SquadInvite(
                                UUID.fromString(rs.getString(1)),
                                UUID.fromString(rs.getString(2)),
                                UUID.fromString(rs.getString(3)),
                                UUID.fromString(rs.getString(4)),
                                rs.getLong(5),
                                rs.getLong(6)
                        ));
                    }
                }
            }

            List<SquadLink> links = new ArrayList<>();
            try (PreparedStatement ps = conn.prepareStatement(
                    "SELECT `squad_id`, `module_type`, `resource_id`, `grant_level`, `linked_by`, `created_at` FROM "
                            + d.quote(table(TABLE_LINKS)));
                 ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    SquadLinkModule mod = SquadLinkModule.fromString(rs.getString(2));
                    if (mod == null) {
                        continue;
                    }
                    links.add(new SquadLink(
                            UUID.fromString(rs.getString(1)),
                            mod,
                            rs.getString(3),
                            rs.getString(4),
                            UUID.fromString(rs.getString(5)),
                            rs.getLong(6)
                    ));
                }
            }

            return new Snapshot(squads, members, invites, links);
        });
    }

    public void createSquadWithOwner(Squad squad, SquadMember ownerMember) {
        db.inTransaction(conn -> {
            SqlDialect d = db.getDialect();
            try (PreparedStatement ps = conn.prepareStatement(
                    "INSERT INTO " + d.quote(table(TABLE_SQUADS))
                            + " (`squad_id`, `name`, `owner_uuid`, `tag`, `color`, `created_at`, `updated_at`) "
                            + "VALUES (?, ?, ?, ?, ?, ?, ?)")) {
                ps.setString(1, squad.squadId().toString());
                ps.setString(2, squad.name());
                ps.setString(3, squad.ownerUuid().toString());
                ps.setString(4, squad.tag());
                ps.setString(5, squad.color());
                ps.setLong(6, squad.createdAt());
                ps.setLong(7, squad.updatedAt());
                ps.executeUpdate();
            }
            try (PreparedStatement ps = conn.prepareStatement(
                    "INSERT INTO " + d.quote(table(TABLE_MEMBERS))
                            + " (`squad_id`, `player_uuid`, `role`, `notify_enabled`, `joined_at`) "
                            + "VALUES (?, ?, ?, ?, ?)")) {
                ps.setString(1, ownerMember.squadId().toString());
                ps.setString(2, ownerMember.playerUuid().toString());
                ps.setString(3, ownerMember.role().name());
                ps.setBoolean(4, ownerMember.notifyEnabled());
                ps.setLong(5, ownerMember.joinedAt());
                ps.executeUpdate();
            }
            return null;
        });
    }

    public void updateSquadMeta(Squad squad) {
        db.withConnection(conn -> {
            SqlDialect d = db.getDialect();
            try (PreparedStatement ps = conn.prepareStatement(
                    "UPDATE " + d.quote(table(TABLE_SQUADS))
                            + " SET `name` = ?, `owner_uuid` = ?, `tag` = ?, `color` = ?, `updated_at` = ? "
                            + "WHERE `squad_id` = ?")) {
                ps.setString(1, squad.name());
                ps.setString(2, squad.ownerUuid().toString());
                ps.setString(3, squad.tag());
                ps.setString(4, squad.color());
                ps.setLong(5, squad.updatedAt());
                ps.setString(6, squad.squadId().toString());
                ps.executeUpdate();
            }
            return null;
        });
    }

    public void upsertInvite(SquadInvite invite) {
        db.inTransaction(conn -> {
            SqlDialect d = db.getDialect();
            try (PreparedStatement del = conn.prepareStatement(
                    "DELETE FROM " + d.quote(table(TABLE_INVITES))
                            + " WHERE `squad_id` = ? AND `target_uuid` = ?")) {
                del.setString(1, invite.squadId().toString());
                del.setString(2, invite.targetUuid().toString());
                del.executeUpdate();
            }
            try (PreparedStatement ins = conn.prepareStatement(
                    "INSERT INTO " + d.quote(table(TABLE_INVITES))
                            + " (`invite_id`, `squad_id`, `inviter_uuid`, `target_uuid`, `created_at`, `expires_at`) "
                            + "VALUES (?, ?, ?, ?, ?, ?)")) {
                ins.setString(1, invite.inviteId().toString());
                ins.setString(2, invite.squadId().toString());
                ins.setString(3, invite.inviterUuid().toString());
                ins.setString(4, invite.targetUuid().toString());
                ins.setLong(5, invite.createdAt());
                ins.setLong(6, invite.expiresAt());
                ins.executeUpdate();
            }
            return null;
        });
    }

    public void deleteInvite(UUID inviteId) {
        db.withConnection(conn -> {
            SqlDialect d = db.getDialect();
            try (PreparedStatement ps = conn.prepareStatement(
                    "DELETE FROM " + d.quote(table(TABLE_INVITES)) + " WHERE `invite_id` = ?")) {
                ps.setString(1, inviteId.toString());
                ps.executeUpdate();
            }
            return null;
        });
    }

    public void acceptInviteTransaction(UUID inviteId, SquadMember newMember) {
        db.inTransaction(conn -> {
            SqlDialect d = db.getDialect();
            try (PreparedStatement del = conn.prepareStatement(
                    "DELETE FROM " + d.quote(table(TABLE_INVITES)) + " WHERE `invite_id` = ?")) {
                del.setString(1, inviteId.toString());
                del.executeUpdate();
            }
            try (PreparedStatement ins = conn.prepareStatement(
                    "INSERT INTO " + d.quote(table(TABLE_MEMBERS))
                            + " (`squad_id`, `player_uuid`, `role`, `notify_enabled`, `joined_at`) "
                            + "VALUES (?, ?, ?, ?, ?)")) {
                ins.setString(1, newMember.squadId().toString());
                ins.setString(2, newMember.playerUuid().toString());
                ins.setString(3, newMember.role().name());
                ins.setBoolean(4, newMember.notifyEnabled());
                ins.setLong(5, newMember.joinedAt());
                ins.executeUpdate();
            }
            return null;
        });
    }

    public void updateMemberRole(UUID squadId, UUID playerUuid, SquadRole newRole) {
        db.withConnection(conn -> {
            SqlDialect d = db.getDialect();
            try (PreparedStatement ps = conn.prepareStatement(
                    "UPDATE " + d.quote(table(TABLE_MEMBERS))
                            + " SET `role` = ? WHERE `squad_id` = ? AND `player_uuid` = ?")) {
                ps.setString(1, newRole.name());
                ps.setString(2, squadId.toString());
                ps.setString(3, playerUuid.toString());
                ps.executeUpdate();
            }
            return null;
        });
    }

    public void updateMemberNotify(UUID squadId, UUID playerUuid, boolean notifyEnabled) {
        db.withConnection(conn -> {
            SqlDialect d = db.getDialect();
            try (PreparedStatement ps = conn.prepareStatement(
                    "UPDATE " + d.quote(table(TABLE_MEMBERS))
                            + " SET `notify_enabled` = ? WHERE `squad_id` = ? AND `player_uuid` = ?")) {
                ps.setBoolean(1, notifyEnabled);
                ps.setString(2, squadId.toString());
                ps.setString(3, playerUuid.toString());
                ps.executeUpdate();
            }
            return null;
        });
    }

    public void transferOwnerTransaction(UUID squadId, UUID oldOwner, UUID newOwner, long updatedAt) {
        db.inTransaction(conn -> {
            SqlDialect d = db.getDialect();
            try (PreparedStatement ps = conn.prepareStatement(
                    "UPDATE " + d.quote(table(TABLE_SQUADS))
                            + " SET `owner_uuid` = ?, `updated_at` = ? WHERE `squad_id` = ?")) {
                ps.setString(1, newOwner.toString());
                ps.setLong(2, updatedAt);
                ps.setString(3, squadId.toString());
                ps.executeUpdate();
            }
            try (PreparedStatement ps = conn.prepareStatement(
                    "UPDATE " + d.quote(table(TABLE_MEMBERS))
                            + " SET `role` = ? WHERE `squad_id` = ? AND `player_uuid` = ?")) {
                ps.setString(1, SquadRole.OFFICER.name());
                ps.setString(2, squadId.toString());
                ps.setString(3, oldOwner.toString());
                ps.executeUpdate();
            }
            try (PreparedStatement ps = conn.prepareStatement(
                    "UPDATE " + d.quote(table(TABLE_MEMBERS))
                            + " SET `role` = ? WHERE `squad_id` = ? AND `player_uuid` = ?")) {
                ps.setString(1, SquadRole.OWNER.name());
                ps.setString(2, squadId.toString());
                ps.setString(3, newOwner.toString());
                ps.executeUpdate();
            }
            return null;
        });
    }

    /**
     * 退隊／踢出級聯交易：移除成員紀錄，並一併解除該成員個人所擁有且綁定於該小隊的所有 {@code squad_links}。
     */
    public void removeMemberAndOwnLinks(UUID squadId, UUID playerUuid) {
        db.inTransaction(conn -> {
            SqlDialect d = db.getDialect();
            try (PreparedStatement delLinks = conn.prepareStatement(
                    "DELETE FROM " + d.quote(table(TABLE_LINKS))
                            + " WHERE `squad_id` = ? AND `linked_by` = ?")) {
                delLinks.setString(1, squadId.toString());
                delLinks.setString(2, playerUuid.toString());
                delLinks.executeUpdate();
            }
            try (PreparedStatement delMember = conn.prepareStatement(
                    "DELETE FROM " + d.quote(table(TABLE_MEMBERS))
                            + " WHERE `squad_id` = ? AND `player_uuid` = ?")) {
                delMember.setString(1, squadId.toString());
                delMember.setString(2, playerUuid.toString());
                delMember.executeUpdate();
            }
            return null;
        });
    }

    /**
     * 解散小隊單一交易：依序清除 {@code squad_links}、{@code squad_invites}、{@code squad_members}、{@code squads}。
     */
    public void disbandSquadTransaction(UUID squadId) {
        db.inTransaction(conn -> {
            SqlDialect d = db.getDialect();
            String id = squadId.toString();
            for (String tbl : List.of(TABLE_LINKS, TABLE_INVITES, TABLE_MEMBERS, TABLE_SQUADS)) {
                try (PreparedStatement ps = conn.prepareStatement(
                        "DELETE FROM " + d.quote(table(tbl)) + " WHERE `squad_id` = ?")) {
                    ps.setString(1, id);
                    ps.executeUpdate();
                }
            }
            return null;
        });
    }

    public void upsertLink(SquadLink link) {
        db.inTransaction(conn -> {
            SqlDialect d = db.getDialect();
            try (PreparedStatement del = conn.prepareStatement(
                    "DELETE FROM " + d.quote(table(TABLE_LINKS))
                            + " WHERE `squad_id` = ? AND `module_type` = ? AND `resource_id` = ?")) {
                del.setString(1, link.squadId().toString());
                del.setString(2, link.moduleType().name());
                del.setString(3, link.resourceId());
                del.executeUpdate();
            }
            try (PreparedStatement ins = conn.prepareStatement(
                    "INSERT INTO " + d.quote(table(TABLE_LINKS))
                            + " (`squad_id`, `module_type`, `resource_id`, `grant_level`, `linked_by`, `created_at`) "
                            + "VALUES (?, ?, ?, ?, ?, ?)")) {
                ins.setString(1, link.squadId().toString());
                ins.setString(2, link.moduleType().name());
                ins.setString(3, link.resourceId());
                ins.setString(4, link.grantLevel());
                ins.setString(5, link.linkedBy().toString());
                ins.setLong(6, link.createdAt());
                ins.executeUpdate();
            }
            return null;
        });
    }

    public void deleteLink(UUID squadId, SquadLinkModule moduleType, String resourceId) {
        db.withConnection(conn -> {
            SqlDialect d = db.getDialect();
            try (PreparedStatement ps = conn.prepareStatement(
                    "DELETE FROM " + d.quote(table(TABLE_LINKS))
                            + " WHERE `squad_id` = ? AND `module_type` = ? AND `resource_id` = ?")) {
                ps.setString(1, squadId.toString());
                ps.setString(2, moduleType.name());
                ps.setString(3, resourceId);
                ps.executeUpdate();
            }
            return null;
        });
    }

    public void deleteLinksByResource(SquadLinkModule moduleType, String resourceId) {
        db.withConnection(conn -> {
            SqlDialect d = db.getDialect();
            try (PreparedStatement ps = conn.prepareStatement(
                    "DELETE FROM " + d.quote(table(TABLE_LINKS))
                            + " WHERE `module_type` = ? AND `resource_id` = ?")) {
                ps.setString(1, moduleType.name());
                ps.setString(2, resourceId);
                ps.executeUpdate();
            }
            return null;
        });
    }
}
