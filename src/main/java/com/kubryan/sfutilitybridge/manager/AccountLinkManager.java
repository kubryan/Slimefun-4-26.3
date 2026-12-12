package com.kubryan.sfutilitybridge.manager;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.database.AbstractRepository;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.security.SecureRandom;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;

/**
 * 管理玩家間 1 對 1 雙向帳號綁定（6 位數配對碼 + YAML 持久化）。
 */
public class AccountLinkManager {

    private static final long CODE_EXPIRE_MILLIS = 5 * 60 * 1000L; // 配對碼 5 分鐘有效
    private static final SecureRandom RANDOM = new SecureRandom();

    private final JavaPlugin plugin;
    private final File storageFile;
    private final AccountLinkRepository repository;

    private final Map<UUID, UUID> links = new ConcurrentHashMap<>();
    private final Map<UUID, String> lastKnownNames = new ConcurrentHashMap<>();
    private final Map<String, PendingCode> pendingCodes = new ConcurrentHashMap<>();

    public record PendingCode(UUID issuerUuid, String issuerName, long expiresAt) {
        public boolean isExpired() {
            return System.currentTimeMillis() > expiresAt;
        }
    }

    public record BindResult(boolean success, String message, UUID partnerUuid, String partnerName) {}

    public AccountLinkManager(JavaPlugin plugin) {
        this.plugin = plugin;
        this.storageFile = new File(plugin.getDataFolder(), "linked-accounts.yml");
        this.repository = (plugin instanceof SFUtilityBridge sfub && sfub.getDatabaseManager() != null)
                ? new AccountLinkRepository(sfub.getDatabaseManager())
                : null;
        if (this.repository != null) {
            this.repository.initialize();
        }
        load();
    }

    public void updateKnownName(Player player) {
        if (player == null) return;
        String prev = lastKnownNames.put(player.getUniqueId(), player.getName());
        if (links.containsKey(player.getUniqueId()) && !player.getName().equals(prev)) {
            save();
        }
    }

    public Optional<UUID> getLinkedPartner(UUID playerUuid) {
        return Optional.ofNullable(links.get(playerUuid));
    }

    public boolean isLinked(UUID playerUuid) {
        return links.containsKey(playerUuid);
    }

    public boolean areLinked(UUID a, UUID b) {
        if (a == null || b == null) return false;
        return b.equals(links.get(a)) && a.equals(links.get(b));
    }

    public String getKnownName(UUID uuid) {
        if (uuid == null) return "未知玩家";
        Player online = Bukkit.getPlayer(uuid);
        if (online != null) {
            lastKnownNames.put(uuid, online.getName());
            return online.getName();
        }
        String cached = lastKnownNames.get(uuid);
        if (cached != null && !cached.isBlank()) {
            return cached;
        }
        OfflinePlayer offline = Bukkit.getOfflinePlayer(uuid);
        return (offline.getName() != null) ? offline.getName() : uuid.toString().substring(0, 8);
    }

    /**
     * 產生 6 位數配對碼（若該玩家已存在未過期配對碼則先移除舊碼）。
     */
    public String generatePairingCode(Player issuer) {
        purgeExpiredCodes();
        UUID uuid = issuer.getUniqueId();
        pendingCodes.entrySet().removeIf(entry -> entry.getValue().issuerUuid().equals(uuid));

        String code;
        do {
            code = String.format("%06d", RANDOM.nextInt(1_000_000));
        } while (pendingCodes.containsKey(code));

        pendingCodes.put(code, new PendingCode(uuid, issuer.getName(), System.currentTimeMillis() + CODE_EXPIRE_MILLIS));
        lastKnownNames.put(uuid, issuer.getName());
        return code;
    }

    /**
     * 透過 6 位數配對碼完成雙向綁定。
     */
    public BindResult acceptPairingCode(Player acceptor, String rawCode) {
        purgeExpiredCodes();
        if (rawCode == null || !rawCode.trim().matches("\\d{6}")) {
            return new BindResult(false, "&c配對碼格式錯誤，請輸入 6 位數數字。", null, null);
        }

        String code = rawCode.trim();
        PendingCode pending = pendingCodes.get(code);
        if (pending == null || pending.isExpired()) {
            pendingCodes.remove(code);
            return new BindResult(false, "&c配對碼無效或已過期，請對方重新產生。", null, null);
        }

        UUID acceptorUuid = acceptor.getUniqueId();
        UUID issuerUuid = pending.issuerUuid();

        if (acceptorUuid.equals(issuerUuid)) {
            return new BindResult(false, "&c無法與自己的帳號進行綁定。", null, null);
        }
        if (isLinked(acceptorUuid)) {
            return new BindResult(false, "&c你目前已有綁定帳號，請先解除綁定後再重新配對。", null, null);
        }
        if (isLinked(issuerUuid)) {
            pendingCodes.remove(code);
            return new BindResult(false, "&c對方目前已有其他綁定帳號，無法完成配對。", null, null);
        }

        pendingCodes.remove(code);
        links.put(acceptorUuid, issuerUuid);
        links.put(issuerUuid, acceptorUuid);
        lastKnownNames.put(acceptorUuid, acceptor.getName());
        lastKnownNames.put(issuerUuid, pending.issuerName());
        save();

        return new BindResult(true, "&a已成功與 &f" + pending.issuerName() + " &a完成雙向帳號綁定！", issuerUuid, pending.issuerName());
    }

    /**
     * 解除雙向綁定，回傳原綁定對象 UUID（若有）。
     */
    public Optional<UUID> unbind(UUID playerUuid) {
        UUID partner = links.remove(playerUuid);
        if (partner != null) {
            links.remove(partner);
            save();
        }
        return Optional.ofNullable(partner);
    }

    private void purgeExpiredCodes() {
        pendingCodes.entrySet().removeIf(entry -> entry.getValue().isExpired());
    }

    private void load() {
        links.clear();
        lastKnownNames.clear();
        if (repository != null && repository.isReady()) {
            AccountLinkRepository.LoadedLinks loaded = repository.loadAllSync();
            links.putAll(loaded.links());
            lastKnownNames.putAll(loaded.names());
            if (links.isEmpty() && storageFile.exists()) {
                loadFromYaml();
                if (!links.isEmpty()) {
                    repository.saveAllSync(links, lastKnownNames);
                }
                AbstractRepository.archiveMigratedFile(storageFile, plugin.getLogger());
            }
            return;
        }
        loadFromYaml();
    }

    private void loadFromYaml() {
        if (!storageFile.exists()) return;
        YamlConfiguration config = YamlConfiguration.loadConfiguration(storageFile);

        ConfigurationSection namesSec = config.getConfigurationSection("names");
        if (namesSec != null) {
            for (String key : namesSec.getKeys(false)) {
                try {
                    UUID uuid = UUID.fromString(key);
                    String name = namesSec.getString(key);
                    if (name != null && !name.isBlank()) {
                        lastKnownNames.put(uuid, name);
                    }
                } catch (IllegalArgumentException ignored) {
                }
            }
        }

        ConfigurationSection linksSec = config.getConfigurationSection("links");
        if (linksSec != null) {
            for (String key : linksSec.getKeys(false)) {
                try {
                    UUID a = UUID.fromString(key);
                    String bStr = linksSec.getString(key);
                    if (bStr == null) continue;
                    UUID b = UUID.fromString(bStr);
                    if (!a.equals(b)) {
                        links.put(a, b);
                        links.put(b, a);
                    }
                } catch (IllegalArgumentException ignored) {
                }
            }
        }
    }

    public synchronized void save() {
        if (repository != null && repository.isReady()) {
            repository.saveAllAsync(links, lastKnownNames);
            return;
        }
        saveToYaml();
    }

    public synchronized void saveSync() {
        if (repository != null && repository.isReady()) {
            repository.saveAllSync(links, lastKnownNames);
            return;
        }
        saveToYaml();
    }

    private void saveToYaml() {
        YamlConfiguration config = new YamlConfiguration();
        for (Map.Entry<UUID, UUID> entry : links.entrySet()) {
            config.set("links." + entry.getKey(), entry.getValue().toString());
        }
        for (Map.Entry<UUID, String> entry : lastKnownNames.entrySet()) {
            config.set("names." + entry.getKey(), entry.getValue());
        }
        try {
            if (!storageFile.getParentFile().exists()) {
                storageFile.getParentFile().mkdirs();
            }
            config.save(storageFile);
        } catch (IOException ex) {
            plugin.getLogger().log(Level.SEVERE, "無法儲存 linked-accounts.yml", ex);
        }
    }
}