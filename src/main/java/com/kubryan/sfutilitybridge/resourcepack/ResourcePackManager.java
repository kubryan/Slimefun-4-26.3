package com.kubryan.sfutilitybridge.resourcepack;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import com.kubryan.sfutilitybridge.input.InputValidator;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerResourcePackStatusEvent;

import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Paper 26.3 原生多材質包疊加推送管理器：
 * 使用獨立 pack-id UUID 透過 {@link Player#addResourcePack} 將 SFUtilityBridge 專屬附加材質包
 * 疊加在 server.properties 的黏液科技材質包之上，兩者完全獨立、互不覆蓋。
 * 基岩版玩家會自動略過（由 Geyser 的 packs 資料夾獨立載入 .mcpack）。
 */
public final class ResourcePackManager implements Listener {

    private static final UUID DEFAULT_PACK_ID = UUID.fromString("7f3c9a10-4b2e-4d8a-9c5f-1e2a3b4c5d6e");
    private static final LegacyComponentSerializer SECTION = LegacyComponentSerializer.legacySection();

    private final SFUtilityBridge plugin;
    private final Map<UUID, PlayerResourcePackStatusEvent.Status> playerStatuses = new ConcurrentHashMap<>();

    private boolean enabled;
    private UUID packId;
    private String packUrl;
    private String sha1Hex;
    private byte[] sha1Bytes;
    private boolean required;
    private String promptText;
    private long delayTicks;

    public ResourcePackManager(SFUtilityBridge plugin) {
        this.plugin = Objects.requireNonNull(plugin, "plugin");
        reload();
    }

    public void reload() {
        UUID oldPackId = this.packId;
        var cfg = plugin.getConfig();
        this.enabled = cfg.getBoolean("resource-pack.enabled", true);
        this.packId = parseUuid(cfg.getString("resource-pack.pack-id"), DEFAULT_PACK_ID);
        String rawUrl = cfg.getString("resource-pack.url", "");
        this.packUrl = (rawUrl == null) ? "" : rawUrl.trim();
        String rawSha1 = cfg.getString("resource-pack.sha1", "");
        this.sha1Hex = (rawSha1 == null) ? "" : rawSha1.trim().toLowerCase(Locale.ROOT);
        this.sha1Bytes = parseSha1Hex(this.sha1Hex);
        this.required = cfg.getBoolean("resource-pack.required", false);
        String rawPrompt = cfg.getString(
                "resource-pack.prompt",
                "&b[SFUtilityBridge] &f套用伺服器專屬附加材質包（與黏液科技材質包自動疊加），以顯示自訂像素圖示與貼圖！"
        );
        this.promptText = SECTION.serialize(BaseMenu.colorizeItemText(rawPrompt));
        this.delayTicks = Math.clamp(cfg.getLong("resource-pack.delay-ticks", 20L), 0L, 200L);

        // 若重載後停用材質包或更換了 pack-id，主動為線上 Java 版玩家卸載舊包並清除過期狀態
        if (oldPackId != null && (!enabled || !oldPackId.equals(this.packId))) {
            playerStatuses.clear();
            for (Player online : Bukkit.getOnlinePlayers()) {
                if (!InputValidator.isBedrockPlayer(online)) {
                    try {
                        online.removeResourcePack(oldPackId);
                    } catch (Exception ignored) {
                    }
                }
                var cableway = plugin.getCablewayManager();
                if (cableway != null) {
                    cableway.syncGondolaVisibilityForPlayer(online);
                }
                var elevator = plugin.getElevatorManager();
                if (elevator != null) {
                    elevator.syncVisibilityForPlayer(online);
                }
            }
        }

        if (enabled && isConfigured()) {
            plugin.getLogger().info("已啟用附加材質包疊加推送（ID: " + packId + "，SHA-1: "
                    + (sha1Bytes != null ? "已驗證" : "未設定") + "）。");
        }
    }

    public boolean isFeatureEnabled() {
        return enabled;
    }

    public boolean isConfigured() {
        return !packUrl.isEmpty() && (packUrl.startsWith("http://") || packUrl.startsWith("https://"));
    }

    public UUID getPackId() {
        return packId;
    }

    public String getPackUrl() {
        return packUrl;
    }

    public String getSha1Hex() {
        return sha1Hex;
    }

    public boolean hasLoadedPack(Player player) {
        if (player == null) {
            return false;
        }
        return playerStatuses.get(player.getUniqueId()) == PlayerResourcePackStatusEvent.Status.SUCCESSFULLY_LOADED;
    }

    public PlayerResourcePackStatusEvent.Status getStatus(UUID playerUuid) {
        return playerStatuses.get(playerUuid);
    }

    /**
     * 疊加推送附加材質包給指定 Java 版玩家（不覆蓋 server.properties 的黏液科技材質包）。
     */
    public boolean sendPack(Player player) {
        if (!enabled || !isConfigured() || player == null || !player.isOnline()) {
            return false;
        }
        if (InputValidator.isBedrockPlayer(player)) {
            return false;
        }
        try {
            player.addResourcePack(packId, packUrl, sha1Bytes, promptText, required);
            return true;
        } catch (Exception ex) {
            plugin.getLogger().warning("推送附加材質包給 " + player.getName() + " 失敗: " + ex.getMessage());
            return false;
        }
    }

    /**
     * 移除已疊加的附加材質包（保留黏液科技主材質包）。
     */
    public boolean removePack(Player player) {
        if (player == null || !player.isOnline() || InputValidator.isBedrockPlayer(player)) {
            return false;
        }
        try {
            player.removeResourcePack(packId);
            playerStatuses.remove(player.getUniqueId());
            var cableway = plugin.getCablewayManager();
            if (cableway != null) {
                cableway.syncGondolaVisibilityForPlayer(player);
            }
            var elevator = plugin.getElevatorManager();
            if (elevator != null) {
                elevator.syncVisibilityForPlayer(player);
            }
            return true;
        } catch (Exception ex) {
            plugin.getLogger().warning("移除 " + player.getName() + " 的附加材質包失敗: " + ex.getMessage());
            return false;
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerJoin(PlayerJoinEvent event) {
        if (!enabled || !isConfigured()) {
            return;
        }
        Player player = event.getPlayer();
        if (InputValidator.isBedrockPlayer(player)) {
            return;
        }
        UUID uuid = player.getUniqueId();
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            Player live = Bukkit.getPlayer(uuid);
            if (live != null && live.isOnline()) {
                sendPack(live);
            }
        }, delayTicks);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPackStatus(PlayerResourcePackStatusEvent event) {
        if (!packId.equals(event.getID())) {
            return;
        }
        Player player = event.getPlayer();
        PlayerResourcePackStatusEvent.Status status = event.getStatus();
        playerStatuses.put(player.getUniqueId(), status);

        if (status == PlayerResourcePackStatusEvent.Status.SUCCESSFULLY_LOADED) {
            var music = plugin.getMusicModule();
            if (music != null && music.isEnabled()) {
                music.getCoordinator().refreshPlayer(player, true);
            }
            var cableway = plugin.getCablewayManager();
            if (cableway != null) {
                cableway.syncGondolaVisibilityForPlayer(player);
            }
            var elevator = plugin.getElevatorManager();
            if (elevator != null) {
                elevator.syncVisibilityForPlayer(player);
            }
        } else if (status == PlayerResourcePackStatusEvent.Status.FAILED_DOWNLOAD
                || status == PlayerResourcePackStatusEvent.Status.FAILED_RELOAD
                || status == PlayerResourcePackStatusEvent.Status.INVALID_URL) {
            plugin.getLogger().warning("玩家 " + player.getName() + " 套用附加材質包失敗（狀態：" + status.name()
                    + "，URL：" + packUrl + "，SHA-1：" + (sha1Hex.isEmpty() ? "<未設定>" : sha1Hex) + "）");
            player.sendMessage(BaseMenu.colorizeItemText(
                    "&e[SFUtilityBridge] 附加材質包套用失敗（" + status.name() + "），請確認伺服器 config.yml 的 url 與 sha1 一致後輸入 &f/sfbridge pack send &e重試。"
            ));
        }
    }

    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent event) {
        playerStatuses.remove(event.getPlayer().getUniqueId());
    }

    private static UUID parseUuid(String raw, UUID fallback) {
        if (raw == null || raw.isBlank()) {
            return fallback;
        }
        try {
            return UUID.fromString(raw.trim());
        } catch (IllegalArgumentException ex) {
            return fallback;
        }
    }

    private static byte[] parseSha1Hex(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String clean = raw.trim().toLowerCase(Locale.ROOT);
        if (clean.length() != 40) {
            return null;
        }
        byte[] bytes = new byte[20];
        for (int i = 0; i < 20; i++) {
            int hi = Character.digit(clean.charAt(i * 2), 16);
            int lo = Character.digit(clean.charAt(i * 2 + 1), 16);
            if (hi < 0 || lo < 0) {
                return null;
            }
            bytes[i] = (byte) ((hi << 4) | lo);
        }
        return bytes;
    }
}
