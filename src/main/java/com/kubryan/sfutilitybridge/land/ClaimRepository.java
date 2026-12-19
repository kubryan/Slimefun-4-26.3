package com.kubryan.sfutilitybridge.land;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.database.AbstractRepository;
import org.bukkit.Bukkit;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.logging.Level;

/**
 * 負責 claims.yml 的安全讀寫（暫存檔 + 原子替換；檔案損壞時自動備份並降級保護，不靜默覆寫）。
 */
public final class ClaimRepository {

    public static final int CURRENT_VERSION = 1;

    public record LoadedData(
            Map<UUID, PlayerLandProfile> profiles,
            Map<UUID, Claim> claims,
            boolean degraded
    ) {}

    private final SFUtilityBridge plugin;
    private final File claimsFile;
    private final ClaimDbRepository dbRepository;
    private volatile boolean degradedMode = false;
    private volatile boolean databaseModeUsed = false;

    public ClaimRepository(SFUtilityBridge plugin) {
        this.plugin = Objects.requireNonNull(plugin, "plugin");
        this.claimsFile = new File(plugin.getDataFolder(), "claims.yml");
        this.dbRepository = (plugin.getDatabaseManager() != null)
                ? new ClaimDbRepository(plugin.getDatabaseManager())
                : null;
        if (this.dbRepository != null) {
            this.dbRepository.initialize();
        }
    }

    public boolean isDegradedMode() {
        return degradedMode;
    }

    public LoadedData load() {
        if (dbRepository != null && dbRepository.isReady()) {
            databaseModeUsed = true;
            LoadedData fromDb = dbRepository.loadAllSync();
            if (fromDb.profiles().isEmpty() && fromDb.claims().isEmpty() && claimsFile.exists()) {
                LoadedData fromYaml = loadFromYaml();
                if (!fromYaml.degraded()) {
                    if (!fromYaml.profiles().isEmpty() || !fromYaml.claims().isEmpty()) {
                        dbRepository.saveAllSync(fromYaml.profiles().values(), fromYaml.claims().values());
                    }
                    AbstractRepository.archiveMigratedFile(claimsFile, plugin.getLogger());
                }
                return fromYaml;
            }
            this.degradedMode = false;
            return fromDb;
        }
        return loadFromYaml();
    }

    private LoadedData loadFromYaml() {
        Map<UUID, PlayerLandProfile> profiles = new HashMap<>();
        Map<UUID, Claim> claims = new HashMap<>();

        if (!claimsFile.exists()) {
            this.degradedMode = false;
            return new LoadedData(profiles, claims, false);
        }

        YamlConfiguration yaml = new YamlConfiguration();
        try {
            yaml.load(claimsFile);
        } catch (IOException | InvalidConfigurationException e) {
            this.degradedMode = true;
            backupCorruptedFile();
            plugin.getLogger().log(
                    Level.SEVERE,
                    "讀取 claims.yml 失敗！已備份損壞檔案並進入唯讀降級模式，避免清空既有領地資料。",
                    e
            );
            return new LoadedData(profiles, claims, true);
        }

        this.degradedMode = false;

        // 載入玩家遊玩時間與編號資料
        ConfigurationSection playersSection = yaml.getConfigurationSection("players");
        if (playersSection != null) {
            for (String key : playersSection.getKeys(false)) {
                UUID playerUuid = parseUuid(key);
                if (playerUuid == null) {
                    plugin.getLogger().warning("略過無效的玩家 UUID（claims.yml）: " + key);
                    continue;
                }
                ConfigurationSection ps = playersSection.getConfigurationSection(key);
                if (ps == null) {
                    continue;
                }
                long activeSeconds = Math.max(0L, ps.getLong("active-playtime-seconds", 0L));
                boolean imported = ps.getBoolean("imported-vanilla-playtime", false);
                int nextNumber = Math.max(1, ps.getInt("next-claim-number", 1));
                profiles.put(playerUuid, new PlayerLandProfile(playerUuid, activeSeconds, imported, nextNumber));
            }
        }

        // 載入領地資料
        ConfigurationSection claimsSection = yaml.getConfigurationSection("claims");
        if (claimsSection != null) {
            for (String key : claimsSection.getKeys(false)) {
                UUID claimId = parseUuid(key);
                ConfigurationSection cs = claimsSection.getConfigurationSection(key);
                if (claimId == null || cs == null) {
                    plugin.getLogger().warning("略過無效的領地項目（claims.yml）: " + key);
                    continue;
                }
                UUID owner = parseUuid(cs.getString("owner"));
                String worldName = cs.getString("world");
                if (owner == null || worldName == null || worldName.isBlank()) {
                    plugin.getLogger().warning("略過缺少 owner 或 world 的領地: " + key);
                    continue;
                }
                UUID worldUuid = parseUuid(cs.getString("world-uuid"));
                String name = cs.getString("name", "領地");
                int minX = cs.getInt("min-x");
                int maxX = cs.getInt("max-x");
                int minZ = cs.getInt("min-z");
                int maxZ = cs.getInt("max-z");
                UUID parentClaimId = parseUuid(cs.getString("parent-claim-id"));
                long now = System.currentTimeMillis();
                long createdAt = cs.getLong("created-at", now);
                long updatedAt = cs.getLong("updated-at", createdAt);

                Claim claim = new Claim(
                        claimId, owner, name, worldName, worldUuid,
                        minX, maxX, minZ, maxZ, parentClaimId, createdAt, updatedAt
                );

                // 整個領地 Flags
                ConfigurationSection flagsSection = cs.getConfigurationSection("flags");
                if (flagsSection != null) {
                    for (String flagKey : flagsSection.getKeys(false)) {
                        LandFlag flag = LandFlag.fromKey(flagKey);
                        if (flag != null) {
                            claim.loadClaimFlagRaw(flag, FlagState.fromString(flagsSection.getString(flagKey)));
                        }
                    }
                }

                // 指定玩家 Flags
                ConfigurationSection playerFlagsSection = cs.getConfigurationSection("player-flags");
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

                ConfigurationSection contribSection = cs.getConfigurationSection("contributions");
                if (contribSection != null) {
                    for (String contribKey : contribSection.getKeys(false)) {
                        UUID contribUuid = parseUuid(contribKey);
                        long amount = contribSection.getLong(contribKey, 0L);
                        if (contribUuid != null && amount > 0L) {
                            claim.loadContributionRaw(contribUuid, amount);
                        }
                    }
                }

                claims.put(claimId, claim);
                ConfigurationSection metaSection = cs.getConfigurationSection("meta");
                if (metaSection != null) {
                    ClaimMetadataCodec.readFrom(claim, metaSection);
                }
            }
        }

        return new LoadedData(profiles, claims, false);
    }

    /**
     * 非同步序列化存檔：資料庫模式走 DatabaseManager 專屬模組序列化佇列（關服可完整排水且不分裂寫入 YAML）；
     * 純 YAML 模式則交由 Bukkit 非同步執行緒受鎖寫入暫存檔並原子替換。
     */
    public CompletableFuture<Boolean> saveAsync(Collection<PlayerLandProfile> profiles, Collection<Claim> claims) {
        if (degradedMode) {
            plugin.getLogger().warning("claims.yml 目前處於損壞降級模式，已略過存檔以避免覆寫原始資料。");
            return CompletableFuture.completedFuture(false);
        }
        if (dbRepository != null && dbRepository.isReady()) {
            databaseModeUsed = true;
            return dbRepository.saveAllAsync(profiles, claims);
        }
        if (databaseModeUsed) {
            plugin.getLogger().warning("領地資料庫暫時不可用，已略過非同步存檔（避免誤寫出分裂的 claims.yml）。");
            return CompletableFuture.completedFuture(false);
        }
        CompletableFuture<Boolean> future = new CompletableFuture<>();
        if (!plugin.isEnabled()) {
            future.complete(save(profiles, claims));
            return future;
        }
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> future.complete(save(profiles, claims)));
        return future;
    }

    /**
     * 將記憶體快照序列化並以暫存檔 + 原子替換寫入 claims.yml。
     * 呼叫端應於主執行緒取得不可變快照後，再於非同步執行緒（或關服時同步）呼叫本方法。
     */
    public synchronized boolean save(Collection<PlayerLandProfile> profiles, Collection<Claim> claims) {
        if (degradedMode) {
            plugin.getLogger().warning("claims.yml 目前處於損壞降級模式，已略過存檔以避免覆寫原始資料。");
            return false;
        }
        if (dbRepository != null && dbRepository.isReady()) {
            databaseModeUsed = true;
            try {
                return dbRepository.saveAllSync(profiles, claims);
            } catch (RuntimeException ex) {
                plugin.getLogger().log(Level.SEVERE, "寫入領地資料庫失敗", ex);
                return false;
            }
        }
        if (databaseModeUsed) {
            plugin.getLogger().warning("領地資料庫目前不可用，已略過同步寫入 claims.yml 以避免資料分裂。");
            return false;
        }

        YamlConfiguration yaml = new YamlConfiguration();
        yaml.set("version", CURRENT_VERSION);

        for (PlayerLandProfile profile : profiles) {
            String base = "players." + profile.playerUuid();
            yaml.set(base + ".active-playtime-seconds", profile.activePlaytimeSeconds());
            yaml.set(base + ".imported-vanilla-playtime", profile.importedVanillaPlaytime());
            yaml.set(base + ".next-claim-number", profile.nextClaimNumber());
        }

        for (Claim claim : claims) {
            String base = "claims." + claim.id();
            yaml.set(base + ".owner", claim.owner().toString());
            yaml.set(base + ".name", claim.name());
            yaml.set(base + ".world", claim.worldName());
            if (claim.worldUuid() != null) {
                yaml.set(base + ".world-uuid", claim.worldUuid().toString());
            }
            yaml.set(base + ".min-x", claim.minX());
            yaml.set(base + ".max-x", claim.maxX());
            yaml.set(base + ".min-z", claim.minZ());
            yaml.set(base + ".max-z", claim.maxZ());
            yaml.set(base + ".parent-claim-id", claim.parentClaimId() != null ? claim.parentClaimId().toString() : null);
            yaml.set(base + ".created-at", claim.createdAt());
            yaml.set(base + ".updated-at", claim.updatedAt());

            for (Map.Entry<LandFlag, FlagState> entry : claim.getClaimFlagsView().entrySet()) {
                if (entry.getValue() != FlagState.INHERIT) {
                    yaml.set(base + ".flags." + entry.getKey().key(), entry.getValue().name());
                }
            }

            for (Map.Entry<UUID, Map<LandFlag, FlagState>> playerEntry : claim.getPlayerFlagsView().entrySet()) {
                String pBase = base + ".player-flags." + playerEntry.getKey();
                for (Map.Entry<LandFlag, FlagState> flagEntry : playerEntry.getValue().entrySet()) {
                    if (flagEntry.getValue() != FlagState.INHERIT) {
                        yaml.set(pBase + "." + flagEntry.getKey().key(), flagEntry.getValue().name());
                    }
                }
            }

            for (Map.Entry<UUID, Long> contrib : claim.getContributionsView().entrySet()) {
                if (contrib.getValue() > 0L) {
                    yaml.set(base + ".contributions." + contrib.getKey(), contrib.getValue());
                }
            }
            ClaimMetadataCodec.writeTo(claim, yaml, base + ".meta.");
        }

        try {
            if (!plugin.getDataFolder().exists()) {
                plugin.getDataFolder().mkdirs();
            }
            Path targetPath = claimsFile.toPath();
            Path tempPath = new File(plugin.getDataFolder(), "claims.yml.tmp").toPath();
            yaml.save(tempPath.toFile());
            try {
                Files.move(tempPath, targetPath, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException ignored) {
                Files.move(tempPath, targetPath, StandardCopyOption.REPLACE_EXISTING);
            }
            return true;
        } catch (IOException e) {
            plugin.getLogger().log(Level.SEVERE, "寫入 claims.yml 失敗", e);
            return false;
        }
    }

    private void backupCorruptedFile() {
        try {
            Path backupPath = new File(
                    plugin.getDataFolder(),
                    "claims.yml.corrupted." + System.currentTimeMillis()
            ).toPath();
            Files.copy(claimsFile.toPath(), backupPath, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            plugin.getLogger().log(Level.WARNING, "備份損壞的 claims.yml 失敗", e);
        }
    }

    private UUID parseUuid(String raw) {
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