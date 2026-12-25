package com.kubryan.sfutilitybridge.discord;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import org.bukkit.Bukkit;
import org.bukkit.scheduler.BukkitTask;

import java.awt.Color;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.logging.Level;

/**
 * Discord ↔ Minecraft 雙向連通主管理器。
 *
 * <p>本類別刻意不直接 import {@code net.dv8tion.jda.*}，
 * 若伺服器處於離線環境導致 Paper 無法透過 {@code plugin.yml libraries:} 下載 JDA，
 * 將自動捕捉 {@link LinkageError} 並安全降級，不會造成主插件啟動失敗。
 */
public final class DiscordBridgeManager {

    private final SFUtilityBridge plugin;
    private final DiscordWebhookClient webhookClient;
    private final DiscordLinkManager linkManager;
    private final DiscordChatListener chatListener;
    private final DiscordEventNotifier eventNotifier;
    private final DiscordHealthMonitor healthMonitor;
    private final AtomicBoolean startNoticeSent = new AtomicBoolean(false);
    private final AtomicLong connectGeneration = new AtomicLong(0L);

    private volatile DiscordConfig config;
    private volatile Object jdaClientRef;
    private BukkitTask activityTask;

    public DiscordBridgeManager(SFUtilityBridge plugin) {
        this.plugin = Objects.requireNonNull(plugin, "plugin");
        this.webhookClient = new DiscordWebhookClient(plugin);
        this.linkManager = new DiscordLinkManager(plugin, plugin.getDatabaseManager());
        this.chatListener = new DiscordChatListener(plugin, this);
        this.eventNotifier = new DiscordEventNotifier(plugin, this);
        this.healthMonitor = new DiscordHealthMonitor(plugin, this);
        this.config = DiscordConfig.load(plugin);
    }

    public void start() {
        reload(true);
    }

    public void reload() {
        reload(false);
    }

    private synchronized void reload(boolean initialStartup) {
        connectGeneration.incrementAndGet();
        stopActivityTask();
        healthMonitor.stop();
        shutdownJdaClient();

        DiscordConfig loaded = DiscordConfig.load(plugin);
        this.config = loaded;
        this.linkManager.reload(loaded);

        if (!loaded.enabled()) {
            plugin.getLogger().info("Discord 雙向連通目前為停用狀態（discord.yml enabled: false）。");
            return;
        }
        if (!loaded.hasValidBotToken()) {
            plugin.getLogger().warning("Discord 雙向連通已開啟但尚未填入有效的 bot.token，已安全降級為停用模式。");
            return;
        }
        if (!loaded.hasChatChannel()) {
            plugin.getLogger().warning("Discord 雙向連通尚未設定 channels.chat-channel-id，請於 discord.yml 補齊頻道 ID。");
        }

        plugin.getLogger().info("正在非同步連線至 Discord（" + loaded.describeSafely() + "）...");
        long generation = connectGeneration.incrementAndGet();

        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            DiscordJdaClient client = null;
            try {
                client = new DiscordJdaClient(
                        plugin,
                        this,
                        chatListener::handleIncomingDiscordMessage
                );
                synchronized (this) {
                    if (connectGeneration.get() != generation || !plugin.isEnabled()) {
                        return;
                    }
                    this.jdaClientRef = client;
                }
                client.connect(loaded, () -> {
                    if (connectGeneration.get() == generation) {
                        onJdaReady(initialStartup);
                    }
                });
                // 若連線建立期間已觸發新一輪 reload 或 shutdown，立即釋放這個過期的 JDA 實例避免雙 Bot 共存
                synchronized (this) {
                    if (connectGeneration.get() != generation || !plugin.isEnabled()) {
                        client.shutdown();
                        if (this.jdaClientRef == client) {
                            this.jdaClientRef = null;
                        }
                    }
                }
            } catch (LinkageError err) {
                if (this.jdaClientRef == client) {
                    this.jdaClientRef = null;
                }
                plugin.getLogger().warning("無法載入 JDA 函式庫（" + err.getClass().getSimpleName()
                        + "），請確認伺服器能連線至 Maven Central 下載 plugin.yml libraries，Discord 模組已安全停用。");
            } catch (Exception ex) {
                if (this.jdaClientRef == client) {
                    this.jdaClientRef = null;
                }
                plugin.getLogger().log(Level.WARNING, "初始化 Discord 模組時發生錯誤，已安全停用", ex);
            }
        });
    }

    private void onJdaReady(boolean initialStartup) {
        if (!plugin.isEnabled()) {
            return;
        }
        Bukkit.getScheduler().runTask(plugin, () -> {
            startActivityTask();
            healthMonitor.start();
            if (initialStartup && startNoticeSent.compareAndSet(false, true)) {
                eventNotifier.notifyServerStart();
            }
        });
    }

    public synchronized void shutdown() {
        connectGeneration.incrementAndGet();
        stopActivityTask();
        healthMonitor.stop();
        if (isConnected()) {
            eventNotifier.notifyServerStopBlocking();
        }
        shutdownJdaClient();
        linkManager.shutdown();
    }

    private void shutdownJdaClient() {
        Object ref = this.jdaClientRef;
        this.jdaClientRef = null;
        if (ref == null) {
            return;
        }
        try {
            if (ref instanceof DiscordJdaClient client) {
                client.shutdown();
            }
        } catch (LinkageError | Exception ex) {
            plugin.getLogger().log(Level.FINE, "關閉 Discord 連線時發生例外", ex);
        }
    }

    private void startActivityTask() {
        stopActivityTask();
        DiscordConfig cfg = this.config;
        if (!cfg.activityEnabled() || !isConnected()) {
            return;
        }
        long periodTicks = cfg.activityUpdateSeconds() * 20L;
        this.activityTask = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            DiscordConfig currentCfg = this.config;
            if (!currentCfg.activityEnabled() || !isConnected()) {
                return;
            }
            int online = Bukkit.getOnlinePlayers().size();
            int max = Bukkit.getMaxPlayers();
            String text = currentCfg.activityFormat()
                    .replace("%online%", String.valueOf(online))
                    .replace("%max%", String.valueOf(max));
            Object ref = this.jdaClientRef;
            if (ref instanceof DiscordJdaClient client) {
                client.updateActivity(text);
            }
        }, 20L, periodTicks);
    }

    private void stopActivityTask() {
        if (activityTask != null) {
            activityTask.cancel();
            activityTask = null;
        }
    }

    public boolean isFeatureEnabled() {
        return config != null && config.enabled();
    }

    public boolean isConnected() {
        Object ref = this.jdaClientRef;
        if (ref == null) {
            return false;
        }
        try {
            return (ref instanceof DiscordJdaClient client) && client.isReady();
        } catch (LinkageError err) {
            return false;
        }
    }

    public DiscordConfig getConfig() {
        return config;
    }

    public DiscordLinkManager getLinkManager() {
        return linkManager;
    }

    public DiscordChatListener getChatListener() {
        return chatListener;
    }

    public DiscordEventNotifier getEventNotifier() {
        return eventNotifier;
    }

    public DiscordHealthMonitor getHealthMonitor() {
        return healthMonitor;
    }

    void sendMinecraftChatToDiscord(UUID playerUuid, String playerName, String message) {
        DiscordConfig cfg = this.config;
        if (!cfg.hasChatChannel()) {
            return;
        }

        if (cfg.hasValidWebhookUrl()) {
            String username = cfg.webhookUsernameFormat().replace("%player%", playerName);
            String avatarUrl = cfg.webhookAvatarUrl()
                    .replace("%uuid%", playerUuid.toString())
                    .replace("%player%", playerName);

            webhookClient.sendAsync(cfg.webhookUrl(), username, avatarUrl, message)
                    .thenAccept(success -> {
                        if (!Boolean.TRUE.equals(success)) {
                            sendBotChatFallback(cfg, playerName, message);
                        }
                    });
            return;
        }

        sendBotChatFallback(cfg, playerName, message);
    }

    private void sendBotChatFallback(DiscordConfig cfg, String playerName, String message) {
        Object ref = this.jdaClientRef;
        if (!(ref instanceof DiscordJdaClient client) || !client.isReady()) {
            return;
        }
        String formatted = cfg.mcToDcBotFormat()
                .replace("%player%", playerName)
                .replace("%message%", message);
        client.sendPlainMessage(cfg.chatChannelId(), formatted);
    }

    /**
     * 供內部系統模組（例如定時重啟）於 Discord 事件頻道發送系統通知 Embed。
     */
    public void sendSystemNotice(String title, String description, Color color) {
        sendEventEmbed(title, description, color, null);
    }

    /**
     * 若指定 Minecraft 玩家已綁定 Discord 帳號，非同步發送私訊 Embed 提醒（例如區塊加載器低燃料預警）。
     */
    public boolean sendDirectMessageToLinkedPlayer(UUID mcUuid, String title, String description, Color color) {
        if (mcUuid == null || !isConnected()) {
            return false;
        }
        var linked = linkManager.getCachedByMcUuid(mcUuid);
        if (linked.isEmpty()) {
            return false;
        }
        Object ref = this.jdaClientRef;
        if (!(ref instanceof DiscordJdaClient client) || !client.isReady()) {
            return false;
        }
        client.sendDirectMessageEmbed(linked.get().discordId(), title, description, color);
        return true;
    }

    void sendEventEmbed(String title, String description, Color color, String thumbnailUrl) {
        DiscordConfig cfg = this.config;
        Object ref = this.jdaClientRef;
        if (!cfg.hasEventChannel() || !(ref instanceof DiscordJdaClient client) || !client.isReady()) {
            return;
        }
        client.sendEmbed(cfg.eventChannelId(), title, description, color, thumbnailUrl);
    }

    void sendEventEmbedBlocking(String title, String description, Color color, long timeoutMillis) {
        DiscordConfig cfg = this.config;
        Object ref = this.jdaClientRef;
        if (!cfg.hasEventChannel() || !(ref instanceof DiscordJdaClient client) || !client.isReady()) {
            return;
        }
        client.sendEmbedBlocking(cfg.eventChannelId(), title, description, color, timeoutMillis);
    }
}
