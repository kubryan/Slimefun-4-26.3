package com.kubryan.sfutilitybridge.land;

import com.kubryan.sfutilitybridge.database.AbstractRepository;
import com.kubryan.sfutilitybridge.database.DatabaseManager;
import com.kubryan.sfutilitybridge.database.DatabaseMigration;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * 領地系統資料庫存取層（sfub_land_profiles + sfub_land_claims）。
 */
public final class ClaimDbRepository extends AbstractRepository {

    public static final String PROFILES_TABLE = "land_profiles";
    public static final String CLAIMS_TABLE = "land_claims";

    public ClaimDbRepository(DatabaseManager db) {
        super(db, "land_claims");
    }

    @Override
    protected List<DatabaseMigration> defineMigrations() {
        return List.of(new DatabaseMigration() {
            @Override
            public String moduleId() {
                return "land_claims";
            }

            @Override
            public int version() {
                return 1;
            }

            @Override
            public String description() {
                return "Create land player profiles and claims tables";
            }

            @Override
            public void migrate(MigrationContext ctx) throws SQLException {
                ctx.execute(
                        "CREATE TABLE IF NOT EXISTS " + ctx.table(PROFILES_TABLE) + " ("
                                + "player_uuid VARCHAR(36) NOT NULL PRIMARY KEY, "
                                + "active_playtime_seconds BIGINT NOT NULL, "
                                + "imported_vanilla_playtime BOOLEAN NOT NULL, "
                                + "next_claim_number INT NOT NULL"
                                + ")" + ctx.dialect().tableOptions()
                );
                ctx.execute(
                        "CREATE TABLE IF NOT EXISTS " + ctx.table(CLAIMS_TABLE) + " ("
                                + "claim_id VARCHAR(36) NOT NULL PRIMARY KEY, "
                                + "owner_uuid VARCHAR(36) NOT NULL, "
                                + "name VARCHAR(64) NOT NULL, "
                                + "world_name VARCHAR(128) NOT NULL, "
                                + "world_uuid VARCHAR(36), "
                                + "min_x INT NOT NULL, "
                                + "max_x INT NOT NULL, "
                                + "min_z INT NOT NULL, "
                                + "max_z INT NOT NULL, "
                                + "parent_claim_id VARCHAR(36), "
                                + "created_at BIGINT NOT NULL, "
                                + "updated_at BIGINT NOT NULL, "
                                + "flags_payload " + ctx.dialect().longTextType() + " NOT NULL"
                                + ")" + ctx.dialect().tableOptions()
                );
            }
        });
    }

    public boolean isReady() {
        return isDatabaseAvailable();
    }

    public ClaimRepository.LoadedData loadAllSync() {
        Map<UUID, PlayerLandProfile> profiles = new LinkedHashMap<>();
        Map<UUID, Claim> claims = new LinkedHashMap<>();
        if (!isDatabaseAvailable()) {
            return new ClaimRepository.LoadedData(profiles, claims, false);
        }

        String profileSql = "SELECT player_uuid, active_playtime_seconds, imported_vanilla_playtime, next_claim_number FROM "
                + table(PROFILES_TABLE);
        String claimSql = "SELECT claim_id, owner_uuid, name, world_name, world_uuid, min_x, max_x, min_z, max_z, "
                + "parent_claim_id, created_at, updated_at, flags_payload FROM " + table(CLAIMS_TABLE);

        db.withConnection(conn -> {
            try (PreparedStatement ps = conn.prepareStatement(profileSql);
                 ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    UUID uuid = parseUuid(rs.getString("player_uuid"));
                    if (uuid == null) {
                        continue;
                    }
                    long playtime = Math.max(0L, rs.getLong("active_playtime_seconds"));
                    boolean imported = rs.getBoolean("imported_vanilla_playtime");
                    int nextNum = Math.max(1, rs.getInt("next_claim_number"));
                    profiles.put(uuid, new PlayerLandProfile(uuid, playtime, imported, nextNum));
                }
            }
            try (PreparedStatement ps = conn.prepareStatement(claimSql);
                 ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    UUID claimId = parseUuid(rs.getString("claim_id"));
                    UUID owner = parseUuid(rs.getString("owner_uuid"));
                    String worldName = rs.getString("world_name");
                    if (claimId == null || owner == null || worldName == null || worldName.isBlank()) {
                        continue;
                    }
                    Claim claim = new Claim(
                            claimId,
                            owner,
                            rs.getString("name"),
                            worldName,
                            parseUuid(rs.getString("world_uuid")),
                            rs.getInt("min_x"),
                            rs.getInt("max_x"),
                            rs.getInt("min_z"),
                            rs.getInt("max_z"),
                            parseUuid(rs.getString("parent_claim_id")),
                            rs.getLong("created_at"),
                            rs.getLong("updated_at")
                    );
                    applyFlagsPayload(claim, rs.getString("flags_payload"));
                    claims.put(claimId, claim);
                }
            }
            return null;
        });

        return new ClaimRepository.LoadedData(profiles, claims, false);
    }

    public boolean saveAllSync(Collection<PlayerLandProfile> profiles, Collection<Claim> claims) {
        if (!isDatabaseAvailable()) {
            return false;
        }
        db.inTransaction(conn -> {
            writeAllOnConnection(conn, profiles, claims);
            return null;
        });
        return true;
    }

    public CompletableFuture<Boolean> saveAllAsync(Collection<PlayerLandProfile> profiles, Collection<Claim> claims) {
        if (!isDatabaseAvailable()) {
            return CompletableFuture.completedFuture(false);
        }
        return serializedTransactionVoidAsync(conn -> writeAllOnConnection(conn, profiles, claims))
                .thenApply(ignored -> true)
                .exceptionally(ex -> false);
    }

    private void writeAllOnConnection(
            Connection conn,
            Collection<PlayerLandProfile> profiles,
            Collection<Claim> claims
    ) throws SQLException {
        String delProfiles = "DELETE FROM " + table(PROFILES_TABLE);
        String insProfile = "INSERT INTO " + table(PROFILES_TABLE)
                + " (player_uuid, active_playtime_seconds, imported_vanilla_playtime, next_claim_number) VALUES (?, ?, ?, ?)";
        String delClaims = "DELETE FROM " + table(CLAIMS_TABLE);
        String insClaim = "INSERT INTO " + table(CLAIMS_TABLE)
                + " (claim_id, owner_uuid, name, world_name, world_uuid, min_x, max_x, min_z, max_z, "
                + "parent_claim_id, created_at, updated_at, flags_payload) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)";

        try (PreparedStatement del = conn.prepareStatement(delProfiles)) {
            del.executeUpdate();
        }
        if (!profiles.isEmpty()) {
            try (PreparedStatement ps = conn.prepareStatement(insProfile)) {
                for (PlayerLandProfile profile : profiles) {
                    ps.setString(1, profile.playerUuid().toString());
                    ps.setLong(2, profile.activePlaytimeSeconds());
                    ps.setBoolean(3, profile.importedVanillaPlaytime());
                    ps.setInt(4, profile.nextClaimNumber());
                    ps.addBatch();
                }
                ps.executeBatch();
            }
        }
        try (PreparedStatement del = conn.prepareStatement(delClaims)) {
            del.executeUpdate();
        }
        if (!claims.isEmpty()) {
            try (PreparedStatement ps = conn.prepareStatement(insClaim)) {
                for (Claim claim : claims) {
                    ps.setString(1, claim.id().toString());
                    ps.setString(2, claim.owner().toString());
                    ps.setString(3, claim.name());
                    ps.setString(4, claim.worldName());
                    ps.setString(5, claim.worldUuid() != null ? claim.worldUuid().toString() : null);
                    ps.setInt(6, claim.minX());
                    ps.setInt(7, claim.maxX());
                    ps.setInt(8, claim.minZ());
                    ps.setInt(9, claim.maxZ());
                    ps.setString(10, claim.parentClaimId() != null ? claim.parentClaimId().toString() : null);
                    ps.setLong(11, claim.createdAt());
                    ps.setLong(12, claim.updatedAt());
                    ps.setString(13, serializeFlagsPayload(claim));
                    ps.addBatch();
                }
                ps.executeBatch();
            }
        }
    }

    private static String serializeFlagsPayload(Claim claim) {
        YamlConfiguration yaml = new YamlConfiguration();
        for (Map.Entry<LandFlag, FlagState> entry : claim.getClaimFlagsView().entrySet()) {
            if (entry.getValue() != FlagState.INHERIT) {
                yaml.set("flags." + entry.getKey().key(), entry.getValue().name());
            }
        }
        for (Map.Entry<UUID, Map<LandFlag, FlagState>> playerEntry : claim.getPlayerFlagsView().entrySet()) {
            String pBase = "player-flags." + playerEntry.getKey();
            for (Map.Entry<LandFlag, FlagState> flagEntry : playerEntry.getValue().entrySet()) {
                if (flagEntry.getValue() != FlagState.INHERIT) {
                    yaml.set(pBase + "." + flagEntry.getKey().key(), flagEntry.getValue().name());
                }
            }
        }
        for (Map.Entry<UUID, Long> contrib : claim.getContributionsView().entrySet()) {
            if (contrib.getValue() > 0L) {
                yaml.set("contributions." + contrib.getKey(), contrib.getValue());
            }
        }
        ClaimMetadataCodec.writeTo(claim, yaml, "meta.");
        return yaml.saveToString();
    }

    private static void applyFlagsPayload(Claim claim, String rawPayload) {
        if (rawPayload == null || rawPayload.isBlank()) {
            return;
        }
        YamlConfiguration yaml = new YamlConfiguration();
        try {
            yaml.loadFromString(rawPayload);
        } catch (InvalidConfigurationException ignored) {
            return;
        }
        ConfigurationSection flagsSection = yaml.getConfigurationSection("flags");
        if (flagsSection != null) {
            for (String flagKey : flagsSection.getKeys(false)) {
                LandFlag flag = LandFlag.fromKey(flagKey);
                if (flag != null) {
                    claim.loadClaimFlagRaw(flag, FlagState.fromString(flagsSection.getString(flagKey)));
                }
            }
        }
        ConfigurationSection playerFlagsSection = yaml.getConfigurationSection("player-flags");
        if (playerFlagsSection != null) {
            for (String targetKey : playerFlagsSection.getKeys(false)) {
                UUID targetUuid = parseUuid(targetKey);
                ConfigurationSection targetSection = playerFlagsSection.getConfigurationSection(targetKey);
                if (targetUuid == null || targetSection == null) {
                    continue;
                }
                for (String flagKey : targetSection.getKeys(false)) {
                    LandFlag flag = LandFlag.fromKey(flagKey);
                    if (flag != null) {
                        claim.loadPlayerFlagRaw(targetUuid, flag, FlagState.fromString(targetSection.getString(flagKey)));
                    }
                }
            }
        }
        ConfigurationSection contribSection = yaml.getConfigurationSection("contributions");
        if (contribSection != null) {
            for (String contribKey : contribSection.getKeys(false)) {
                UUID contribUuid = parseUuid(contribKey);
                long amount = contribSection.getLong(contribKey, 0L);
                if (contribUuid != null && amount > 0L) {
                    claim.loadContributionRaw(contribUuid, amount);
                }
            }
        }
        ConfigurationSection metaSection = yaml.getConfigurationSection("meta");
        if (metaSection != null) {
            ClaimMetadataCodec.readFrom(claim, metaSection);
        }
    }

    private static UUID parseUuid(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return UUID.fromString(raw.trim());
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }
}
