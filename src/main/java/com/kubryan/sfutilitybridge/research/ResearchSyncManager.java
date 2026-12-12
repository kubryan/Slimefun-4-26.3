package com.kubryan.sfutilitybridge.research;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.database.AbstractRepository;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import com.kubryan.sfutilitybridge.gui.MainMenu;
import io.github.thebusybiscuit.slimefun4.api.events.ResearchUnlockEvent;
import io.github.thebusybiscuit.slimefun4.api.player.PlayerProfile;
import io.github.thebusybiscuit.slimefun4.api.researches.Research;
import io.github.thebusybiscuit.slimefun4.implementation.Slimefun;
import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.Sound;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.scheduler.BukkitTask;

import java.io.File;
import java.io.IOException;
import java.security.SecureRandom;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;

public class ResearchSyncManager implements Listener {

    private static final long CODE_EXPIRE_MILLIS = 3 * 60 * 1000L;
    private static final PlainTextComponentSerializer PLAIN_SERIALIZER = PlainTextComponentSerializer.plainText();

    private final SFUtilityBridge plugin;
    private final File storageFile;
    private final ResearchLinkRepository repository;
    private final SecureRandom random = new SecureRandom();

    private final Map<UUID, LinkedAccount> linkedAccounts = new ConcurrentHashMap<>();
    private final Map<String, PendingCode> activeCodes = new ConcurrentHashMap<>();
    private final Map<UUID, BukkitTask> pendingCodeInputs = new ConcurrentHashMap<>();

    public ResearchSyncManager(SFUtilityBridge plugin) {
        this.plugin = plugin;
        this.storageFile = new File(plugin.getDataFolder(), "research-links.yml");
        this.repository = (plugin.getDatabaseManager() != null)
                ? new ResearchLinkRepository(plugin.getDatabaseManager())
                : null;
        if (this.repository != null) {
            this.repository.initialize();
        }
        loadLinks();
    }

    public void shutdown() {
        for (BukkitTask task : pendingCodeInputs.values()) {
            if (task != null) {
                task.cancel();
            }
        }
        pendingCodeInputs.clear();
        activeCodes.clear();
        saveLinksSync();
    }

    public boolean isFeatureEnabled() {
        return plugin.getConfig().getBoolean("research-sync.enabled", true)
                && plugin.getConfig().getBoolean("research.enabled", true);
    }

    public Optional<LinkedAccount> getLinkedAccount(UUID playerUuid) {
        return Optional.ofNullable(linkedAccounts.get(playerUuid));
    }

    public boolean isLinked(UUID playerUuid) {
        return linkedAccounts.containsKey(playerUuid);
    }

    public String generatePairingCode(Player player) {
        UUID uuid = player.getUniqueId();
        long now = System.currentTimeMillis();

        // 若該玩家已有尚未過期的配對碼，直接沿用並延長效期
        for (Map.Entry<String, PendingCode> entry : activeCodes.entrySet()) {
            PendingCode existing = entry.getValue();
            if (existing.ownerUuid().equals(uuid) && existing.expiresAt() > now) {
                activeCodes.put(entry.getKey(), new PendingCode(uuid, player.getName(), now + CODE_EXPIRE_MILLIS));
                return entry.getKey();
            }
        }

        activeCodes.entrySet().removeIf(e -> e.getValue().expiresAt() <= now || e.getValue().ownerUuid().equals(uuid));

        String code;
        do {
            code = String.format("%06d", random.nextInt(1_000_000));
        } while (activeCodes.containsKey(code));

        activeCodes.put(code, new PendingCode(uuid, player.getName(), now + CODE_EXPIRE_MILLIS));
        return code;
    }

    public void promptCodeInput(Player player) {
        if (isLinked(player.getUniqueId())) {
            playSound(player, Sound.ENTITY_VILLAGER_NO, 0.8f);
            BaseMenu.sendConfigMessage(
                    plugin,
                    player,
                    "messages.research-sync-already-linked",
                    "&c其中一個帳號已經綁定過其他帳號，請先解除原有綁定後再試。"
            );
            return;
        }

        if (plugin.getBedrockFormManager() != null
                && plugin.getBedrockFormManager().openResearchSyncCodeInputForm(
                player,
                rawCode -> Bukkit.getScheduler().runTask(plugin, () -> submitPairingCode(player, rawCode)),
                () -> Bukkit.getScheduler().runTask(plugin, () -> {
                    if (player.isOnline()) {
                        new MainMenu(plugin, player).open();
                    }
                })
        )) {
            return;
        }

        player.closeInventory();
        UUID uuid = player.getUniqueId();
        BukkitTask prev = pendingCodeInputs.remove(uuid);
        if (prev != null) {
            prev.cancel();
        }

        int timeoutSeconds = Math.max(10, plugin.getConfig().getInt("input.timeout-seconds", 30));
        BaseMenu.sendConfigMessage(
                plugin,
                player,
                "messages.research-sync-input-code",
                "&e請在聊天室輸入另一個帳號產生的 &f6 位數配對碼&e（輸入 &fcancel &e取消）："
        );

        BukkitTask timeoutTask = Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (pendingCodeInputs.remove(uuid) != null && player.isOnline()) {
                BaseMenu.sendConfigMessage(
                        plugin,
                        player,
                        "messages.chat-input-timeout",
                        "&e輸入已逾時（%seconds% 秒），操作已自動取消。",
                        text -> text.replace("%seconds%", String.valueOf(timeoutSeconds))
                );
            }
        }, timeoutSeconds * 20L);

        pendingCodeInputs.put(uuid, timeoutTask);
    }

    public void submitPairingCode(Player receiver, String rawCode) {
        if (receiver == null) {
            return;
        }
        if (!Bukkit.isPrimaryThread()) {
            Bukkit.getScheduler().runTask(plugin, () -> submitPairingCode(receiver, rawCode));
            return;
        }
        if (!receiver.isOnline()) {
            return;
        }

        String code = (rawCode == null) ? "" : rawCode.trim();
        if (!code.matches("\\d{6}")) {
            playSound(receiver, Sound.ENTITY_VILLAGER_NO, 0.8f);
            BaseMenu.sendConfigMessage(
                    plugin,
                    receiver,
                    "messages.research-sync-code-invalid",
                    "&c配對碼格式錯誤，請輸入 6 位數字。"
            );
            return;
        }

        PendingCode pending = activeCodes.get(code);
        if (pending == null || pending.expiresAt() <= System.currentTimeMillis()) {
            activeCodes.remove(code);
            playSound(receiver, Sound.ENTITY_VILLAGER_NO, 0.8f);
            BaseMenu.sendConfigMessage(
                    plugin,
                    receiver,
                    "messages.research-sync-code-expired",
                    "&c配對碼無效或已過期，請重新產生配對碼。"
            );
            return;
        }

        UUID uuidA = pending.ownerUuid();
        UUID uuidB = receiver.getUniqueId();
        if (uuidA.equals(uuidB)) {
            playSound(receiver, Sound.ENTITY_VILLAGER_NO, 0.8f);
            BaseMenu.sendConfigMessage(
                    plugin,
                    receiver,
                    "messages.research-sync-self",
                    "&c無法與目前同一個帳號進行配對，請使用另一個（例如基岩版或 Java 版）帳號輸入此配對碼。"
            );
            return;
        }

        if (isLinked(uuidA) || isLinked(uuidB)) {
            playSound(receiver, Sound.ENTITY_VILLAGER_NO, 0.8f);
            BaseMenu.sendConfigMessage(
                    plugin,
                    receiver,
                    "messages.research-sync-already-linked",
                    "&c其中一個帳號已經綁定過其他帳號，請先解除原有綁定後再試。"
            );
            return;
        }

        if (!activeCodes.remove(code, pending)) {
            playSound(receiver, Sound.ENTITY_VILLAGER_NO, 0.8f);
            BaseMenu.sendConfigMessage(
                    plugin,
                    receiver,
                    "messages.research-sync-code-expired",
                    "&c配對碼無效或已過期，請重新產生配對碼。"
            );
            return;
        }

        activeCodes.entrySet().removeIf(e ->
                e.getValue().ownerUuid().equals(uuidA) || e.getValue().ownerUuid().equals(uuidB)
        );

        Player ownerOnline = Bukkit.getPlayer(uuidA);
        String nameA = (ownerOnline != null) ? ownerOnline.getName() : pending.ownerName();
        String nameB = receiver.getName();
        long now = System.currentTimeMillis();

        linkedAccounts.put(uuidA, new LinkedAccount(uuidB, nameB, now));
        linkedAccounts.put(uuidB, new LinkedAccount(uuidA, nameA, now));
        saveLinks();

        playSound(receiver, Sound.ENTITY_PLAYER_LEVELUP, 1.2f);
        BaseMenu.sendConfigMessage(
                plugin,
                receiver,
                "messages.research-sync-linked",
                "&a已成功與帳號 &f%partner% &a完成綁定！正在進行雙向科技研究同步...",
                text -> text.replace("%partner%", nameA)
        );

        if (ownerOnline != null && ownerOnline.isOnline()) {
            playSound(ownerOnline, Sound.ENTITY_PLAYER_LEVELUP, 1.2f);
            BaseMenu.sendConfigMessage(
                    plugin,
                    ownerOnline,
                    "messages.research-sync-linked",
                    "&a已成功與帳號 &f%partner% &a完成綁定！正在進行雙向科技研究同步...",
                    text -> text.replace("%partner%", nameB)
            );
        }

        syncBidirectional(receiver, true);
    }

    public boolean unlinkAccount(Player player) {
        UUID uuid = player.getUniqueId();
        LinkedAccount existing = linkedAccounts.get(uuid);
        if (existing == null) {
            return false;
        }

        // 解綁前先安全保存並關閉雙方可能開啟中的跨帳號背包，避免解綁後殘留 GUI 造成物品異常
        if (plugin.getLinkedInventoryManager() != null) {
            plugin.getLinkedInventoryManager().forceCloseForPlayer(
                    uuid,
                    "&e雙方已解除帳號綁定，已自動保存並關閉跨帳號背包。"
            );
        }

        LinkedAccount removed = linkedAccounts.remove(uuid);
        if (removed == null) {
            return false;
        }
        linkedAccounts.remove(removed.partnerUuid());
        saveLinks();

        playSound(player, Sound.UI_BUTTON_CLICK, 1.0f);
        BaseMenu.sendConfigMessage(
                plugin,
                player,
                "messages.research-sync-unlinked",
                "&e已解除與帳號 &f%partner% &e的雙向同步綁定。",
                text -> text.replace("%partner%", removed.partnerName())
        );

        Player partner = Bukkit.getPlayer(removed.partnerUuid());
        if (partner != null && partner.isOnline()) {
            BaseMenu.sendConfigMessage(
                    plugin,
                    partner,
                    "messages.research-sync-unlinked",
                    "&e已解除與帳號 &f%partner% &e的雙向同步綁定。",
                    text -> text.replace("%partner%", player.getName())
            );
        }
        return true;
    }

    public void syncBidirectional(Player initiator, boolean notifyResult) {
        if (!isFeatureEnabled() || initiator == null) {
            return;
        }
        UUID uuidA = initiator.getUniqueId();
        LinkedAccount link = linkedAccounts.get(uuidA);
        if (link == null) {
            if (notifyResult) {
                playSound(initiator, Sound.ENTITY_VILLAGER_NO, 0.8f);
                BaseMenu.sendConfigMessage(
                        plugin,
                        initiator,
                        "messages.research-sync-not-linked",
                        "&e你尚未綁定任何同步帳號。"
                );
            }
            return;
        }

        UUID uuidB = link.partnerUuid();
        OfflinePlayer offlineA = Bukkit.getOfflinePlayer(uuidA);
        OfflinePlayer offlineB = Bukkit.getOfflinePlayer(uuidB);

        if (offlineB.getName() != null && !offlineB.getName().equals(link.partnerName())) {
            linkedAccounts.put(uuidA, new LinkedAccount(uuidB, offlineB.getName(), link.linkedAt()));
            linkedAccounts.put(uuidB, new LinkedAccount(uuidA, initiator.getName(), link.linkedAt()));
            saveLinks();
        }

        PlayerProfile.get(offlineA, profileA ->
                PlayerProfile.get(offlineB, profileB ->
                        Bukkit.getScheduler().runTask(plugin, () -> {
                            if (!areLinked(uuidA, uuidB)) {
                                return;
                            }

                            List<Research> all = Slimefun.getRegistry().getResearches().stream()
                                    .filter(Research::isEnabled)
                                    .toList();

                            int addedToA = 0;
                            int addedToB = 0;

                            for (Research research : all) {
                                boolean unlockedA = profileA.hasUnlocked(research);
                                boolean unlockedB = profileB.hasUnlocked(research);
                                if (unlockedA && !unlockedB) {
                                    profileB.setResearched(research, true);
                                    addedToB++;
                                } else if (unlockedB && !unlockedA) {
                                    profileA.setResearched(research, true);
                                    addedToA++;
                                }
                            }

                            if (addedToA > 0) {
                                profileA.save();
                            }
                            if (addedToB > 0) {
                                profileB.save();
                            }

                            if (notifyResult && initiator.isOnline()) {
                                final int selfSynced = addedToA;
                                final int otherSynced = addedToB;
                                int totalSynced = selfSynced + otherSynced;
                                String partnerName = getLinkedAccount(uuidA)
                                        .map(LinkedAccount::partnerName)
                                        .orElse(link.partnerName());

                                if (totalSynced > 0) {
                                    playSound(initiator, Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 1.2f);
                                    BaseMenu.sendConfigMessage(
                                            plugin,
                                            initiator,
                                            "messages.research-sync-completed",
                                            "&a雙向同步完成！本帳號新增 &e%self% &a項、&f%partner% &a新增 &e%other% &a項科技研究。",
                                            text -> text
                                                    .replace("%self%", String.valueOf(selfSynced))
                                                    .replace("%other%", String.valueOf(otherSynced))
                                                    .replace("%partner%", partnerName)
                                    );
                                } else {
                                    playSound(initiator, Sound.UI_BUTTON_CLICK, 1.1f);
                                    BaseMenu.sendConfigMessage(
                                            plugin,
                                            initiator,
                                            "messages.research-sync-up-to-date",
                                            "&a你與 &f%partner% &a的黏液科技研究進度目前已完全一致！",
                                            text -> text.replace("%partner%", partnerName)
                                    );
                                }
                            }
                        })
                )
        );
    }

    public String getPartnerName(UUID selfUuid) {
        LinkedAccount link = linkedAccounts.get(selfUuid);
        if (link == null) {
            return "未知玩家";
        }
        Player online = Bukkit.getPlayer(link.partnerUuid());
        if (online != null) {
            return online.getName();
        }
        if (link.partnerName() != null && !link.partnerName().isBlank()) {
            return link.partnerName();
        }
        OfflinePlayer offline = Bukkit.getOfflinePlayer(link.partnerUuid());
        return (offline.getName() != null)
                ? offline.getName()
                : link.partnerUuid().toString().substring(0, 8);
    }

    public void updateKnownName(Player player) {
        if (player == null) {
            return;
        }
        UUID selfUuid = player.getUniqueId();
        LinkedAccount selfLink = linkedAccounts.get(selfUuid);
        if (selfLink == null) {
            return;
        }
        UUID partnerUuid = selfLink.partnerUuid();
        LinkedAccount partnerLink = linkedAccounts.get(partnerUuid);
        if (partnerLink != null && !player.getName().equals(partnerLink.partnerName())) {
            linkedAccounts.put(partnerUuid, new LinkedAccount(selfUuid, player.getName(), partnerLink.linkedAt()));
            saveLinks();
        }
    }

    public boolean areLinked(UUID a, UUID b) {
        if (a == null || b == null) {
            return false;
        }
        LinkedAccount linkA = linkedAccounts.get(a);
        LinkedAccount linkB = linkedAccounts.get(b);
        return linkA != null && linkB != null
                && b.equals(linkA.partnerUuid())
                && a.equals(linkB.partnerUuid());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        updateKnownName(player);
        if (!isFeatureEnabled() || !isLinked(player.getUniqueId())) {
            return;
        }
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (player.isOnline()) {
                syncBidirectional(player, false);
            }
        }, 40L);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onResearchUnlock(ResearchUnlockEvent event) {
        if (!isFeatureEnabled()) {
            return;
        }
        Player player = event.getPlayer();
        Research research = event.getResearch();
        LinkedAccount link = linkedAccounts.get(player.getUniqueId());
        if (link == null || research == null) {
            return;
        }

        UUID selfUuid = player.getUniqueId();
        UUID partnerUuid = link.partnerUuid();
        OfflinePlayer partner = Bukkit.getOfflinePlayer(partnerUuid);
        PlayerProfile.get(partner, partnerProfile ->
                Bukkit.getScheduler().runTask(plugin, () -> {
                    if (!areLinked(selfUuid, partnerUuid)) {
                        return;
                    }
                    if (!partnerProfile.hasUnlocked(research)) {
                        partnerProfile.setResearched(research, true);
                        partnerProfile.save();
                    }
                })
        );
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onAsyncChat(AsyncChatEvent event) {
        Player player = event.getPlayer();
        BukkitTask timeoutTask = pendingCodeInputs.remove(player.getUniqueId());
        if (timeoutTask == null) {
            return;
        }

        event.setCancelled(true);
        timeoutTask.cancel();

        String input = PLAIN_SERIALIZER.serialize(event.message()).trim();
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (!player.isOnline()) {
                return;
            }
            if (input.equalsIgnoreCase("cancel") || input.equals("取消")) {
                BaseMenu.sendConfigMessage(
                        plugin,
                        player,
                        "messages.chat-input-cancelled",
                        "&7已取消本次輸入。"
                );
                return;
            }
            submitPairingCode(player, input);
        });
    }

    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent event) {
        BukkitTask task = pendingCodeInputs.remove(event.getPlayer().getUniqueId());
        if (task != null) {
            task.cancel();
        }
    }

    private void loadLinks() {
        linkedAccounts.clear();
        if (repository != null && repository.isReady()) {
            linkedAccounts.putAll(repository.loadAllSync());
            if (linkedAccounts.isEmpty() && storageFile.exists()) {
                loadLinksFromYaml();
                if (!linkedAccounts.isEmpty()) {
                    repository.saveAllSync(linkedAccounts);
                }
                AbstractRepository.archiveMigratedFile(storageFile, plugin.getLogger());
            }
            return;
        }
        loadLinksFromYaml();
    }

    private void loadLinksFromYaml() {
        if (!storageFile.exists()) {
            return;
        }
        YamlConfiguration cfg = YamlConfiguration.loadConfiguration(storageFile);
        ConfigurationSection section = cfg.getConfigurationSection("links");
        if (section == null) {
            return;
        }
        for (String key : section.getKeys(false)) {
            try {
                UUID selfUuid = UUID.fromString(key);
                String partnerRaw = section.getString(key + ".partner-uuid");
                String partnerName = section.getString(key + ".partner-name", "Unknown");
                long linkedAt = section.getLong(key + ".linked-at", System.currentTimeMillis());
                if (partnerRaw != null) {
                    linkedAccounts.put(selfUuid, new LinkedAccount(UUID.fromString(partnerRaw), partnerName, linkedAt));
                }
            } catch (IllegalArgumentException ignored) {
            }
        }
    }

    private void saveLinks() {
        if (repository != null && repository.isReady()) {
            repository.saveAllAsync(linkedAccounts);
            return;
        }
        saveLinksToYaml();
    }

    private void saveLinksSync() {
        if (repository != null && repository.isReady()) {
            repository.saveAllSync(linkedAccounts);
            return;
        }
        saveLinksToYaml();
    }

    private void saveLinksToYaml() {
        if (!plugin.getDataFolder().exists() && !plugin.getDataFolder().mkdirs()) {
            return;
        }
        YamlConfiguration cfg = new YamlConfiguration();
        for (Map.Entry<UUID, LinkedAccount> entry : linkedAccounts.entrySet()) {
            String path = "links." + entry.getKey();
            LinkedAccount val = entry.getValue();
            cfg.set(path + ".partner-uuid", val.partnerUuid().toString());
            cfg.set(path + ".partner-name", val.partnerName());
            cfg.set(path + ".linked-at", val.linkedAt());
        }
        try {
            cfg.save(storageFile);
        } catch (IOException e) {
            plugin.getLogger().log(Level.WARNING, "儲存 research-links.yml 失敗", e);
        }
    }

    private void playSound(Player player, Sound sound, float pitch) {
        boolean soundsEnabled = (plugin.getConfigManager() != null)
                ? plugin.getConfigManager().getGuiBoolean("sounds-enabled", true)
                : plugin.getConfig().getBoolean("gui.sounds-enabled", true);
        if (player != null && soundsEnabled) {
            player.playSound(player.getLocation(), sound, 0.8f, pitch);
        }
    }

    public record LinkedAccount(UUID partnerUuid, String partnerName, long linkedAt) {
    }

    private record PendingCode(UUID ownerUuid, String ownerName, long expiresAt) {
    }
}