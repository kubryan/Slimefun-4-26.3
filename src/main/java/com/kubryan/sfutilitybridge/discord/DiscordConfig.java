package com.kubryan.sfutilitybridge.discord;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.logging.Level;

/**
 * 不可變的 Discord 橋接設定快照，負責自動釋出與合併 {@code discord.yml} 預設鍵值，
 * 並確保 Token 與 Webhook URL 絕不會被輸出至日誌。
 */
public record DiscordConfig(
        boolean enabled,
        String botToken,
        String guildId,
        boolean activityEnabled,
        String activityFormat,
        int activityUpdateSeconds,
        String chatChannelId,
        String eventChannelId,
        boolean webhookEnabled,
        String webhookUrl,
        String webhookAvatarUrl,
        String webhookUsernameFormat,
        boolean mcToDcEnabled,
        String mcToDcBotFormat,
        boolean stripColorCodes,
        boolean dcToMcEnabled,
        String dcToMcFormat,
        String dcToMcLinkedFormat,
        int dcToMcMaxLength,
        boolean dcToMcShowAttachments,
        String dcToMcIgnorePrefix,
        boolean eventServerStart,
        boolean eventServerStop,
        boolean eventPlayerJoin,
        boolean eventPlayerQuit,
        boolean eventPlayerDeath,
        boolean eventPlayerAdvancement,
        boolean eventSlimefunResearch,
        boolean slashCommandsEnabled,
        boolean slashOnlineEnabled,
        boolean slashStatusEnabled,
        boolean slashPlayerEnabled,
        boolean slashLinkEnabled,
        boolean slashRankEnabled,
        boolean accountLinkEnabled,
        int linkCodeExpireSeconds,
        boolean healthAlertsEnabled,
        double healthTpsThreshold,
        int healthMemoryPercentThreshold,
        int healthCheckIntervalSeconds,
        int healthAlertCooldownMinutes,
        boolean dailySummaryEnabled,
        String dailySummaryTime,
        String dailySummaryTimezone
) {

    public static final String FILE_NAME = "system/discord.yml";

    public static DiscordConfig load(SFUtilityBridge plugin) {
        File file = new File(plugin.getDataFolder(), FILE_NAME);
        if (!file.exists()) {
            if (!plugin.getDataFolder().exists()) {
                plugin.getDataFolder().mkdirs();
            }
            if (plugin.getResource(FILE_NAME) != null) {
                plugin.saveResource(FILE_NAME, false);
            }
        }

        YamlConfiguration cfg = YamlConfiguration.loadConfiguration(file);
        mergeDefaults(plugin, file, cfg);

        String chatChannel = readTrimmed(cfg, "channels.chat-channel-id", "");
        String eventChannel = readTrimmed(cfg, "channels.event-channel-id", "");
        if (eventChannel.isEmpty()) {
            eventChannel = chatChannel;
        }

        return new DiscordConfig(
                cfg.getBoolean("enabled", false),
                readTrimmed(cfg, "bot.token", ""),
                readTrimmed(cfg, "bot.guild-id", ""),
                cfg.getBoolean("bot.activity-enabled", true),
                cfg.getString("bot.activity-format", "在線 %online%/%max% 人 | SFUtilityBridge"),
                Math.clamp(cfg.getInt("bot.activity-update-seconds", 60), 15, 600),
                chatChannel,
                eventChannel,
                cfg.getBoolean("webhook.enabled", true),
                readTrimmed(cfg, "webhook.url", ""),
                readTrimmed(cfg, "webhook.avatar-url", "https://mc-heads.net/avatar/%uuid%/128"),
                cfg.getString("webhook.username-format", "%player%"),
                cfg.getBoolean("chat.mc-to-dc.enabled", true),
                cfg.getString("chat.mc-to-dc.bot-format", "**%player%**: %message%"),
                cfg.getBoolean("chat.mc-to-dc.strip-color-codes", true),
                cfg.getBoolean("chat.dc-to-mc.enabled", true),
                cfg.getString("chat.dc-to-mc.format", "&9[DC] &b%user%&7: &f%message%"),
                cfg.getString("chat.dc-to-mc.linked-format", "&9[DC] &a%mc_name% &7(%user%)&7: &f%message%"),
                Math.clamp(cfg.getInt("chat.dc-to-mc.max-length", 256), 32, 1000),
                cfg.getBoolean("chat.dc-to-mc.show-attachments", true),
                readTrimmed(cfg, "chat.dc-to-mc.ignore-prefix", "!"),
                cfg.getBoolean("events.server-start", true),
                cfg.getBoolean("events.server-stop", true),
                cfg.getBoolean("events.player-join", true),
                cfg.getBoolean("events.player-quit", true),
                cfg.getBoolean("events.player-death", true),
                cfg.getBoolean("events.player-advancement", true),
                cfg.getBoolean("events.slimefun-research", true),
                cfg.getBoolean("slash-commands.enabled", true),
                cfg.getBoolean("slash-commands.online", true),
                cfg.getBoolean("slash-commands.status", true),
                cfg.getBoolean("slash-commands.player", true),
                cfg.getBoolean("slash-commands.link", true),
                cfg.getBoolean("slash-commands.rank", true),
                cfg.getBoolean("account-link.enabled", true),
                Math.clamp(cfg.getInt("account-link.code-expire-seconds", 180), 30, 900),
                cfg.getBoolean("health-alerts.enabled", true),
                Math.clamp(cfg.getDouble("health-alerts.tps-threshold", 16.0), 5.0, 19.5),
                Math.clamp(cfg.getInt("health-alerts.memory-percent-threshold", 88), 60, 99),
                Math.clamp(cfg.getInt("health-alerts.check-interval-seconds", 60), 15, 600),
                Math.clamp(cfg.getInt("health-alerts.cooldown-minutes", 15), 1, 180),
                cfg.getBoolean("daily-summary.enabled", true),
                readTrimmed(cfg, "daily-summary.time", "23:55"),
                readTrimmed(cfg, "daily-summary.timezone", "Asia/Taipei")
        );
    }

    public boolean hasValidBotToken() {
        return botToken != null && !botToken.isBlank() && !botToken.equalsIgnoreCase("YOUR_BOT_TOKEN");
    }

    public boolean hasValidWebhookUrl() {
        return webhookEnabled
                && webhookUrl != null
                && (webhookUrl.startsWith("https://discord.com/api/webhooks/")
                || webhookUrl.startsWith("https://discordapp.com/api/webhooks/")
                || webhookUrl.startsWith("https://canary.discord.com/api/webhooks/")
                || webhookUrl.startsWith("https://ptb.discord.com/api/webhooks/"));
    }

    public boolean hasChatChannel() {
        return chatChannelId != null && !chatChannelId.isBlank();
    }

    public boolean hasEventChannel() {
        return eventChannelId != null && !eventChannelId.isBlank();
    }

    public String describeSafely() {
        return "enabled=" + enabled
                + ", chatChannel=" + (hasChatChannel() ? chatChannelId : "(unset)")
                + ", eventChannel=" + (hasEventChannel() ? eventChannelId : "(unset)")
                + ", webhook=" + (hasValidWebhookUrl() ? "configured" : "fallback-bot")
                + ", guild=" + (guildId.isEmpty() ? "global" : guildId);
    }

    private static String readTrimmed(YamlConfiguration cfg, String path, String def) {
        String raw = cfg.getString(path, def);
        return (raw == null) ? def : raw.trim();
    }

    private static void mergeDefaults(SFUtilityBridge plugin, File targetFile, YamlConfiguration current) {
        try (InputStream stream = plugin.getResource(FILE_NAME)) {
            if (stream == null) {
                return;
            }
            YamlConfiguration defaults = YamlConfiguration.loadConfiguration(
                    new InputStreamReader(stream, StandardCharsets.UTF_8)
            );
            int added = 0;
            for (String key : defaults.getKeys(true)) {
                if (defaults.isConfigurationSection(key)) {
                    continue;
                }
                if (!current.contains(key)) {
                    current.set(key, defaults.get(key));
                    added++;
                }
            }
            if (added > 0) {
                current.save(targetFile);
                plugin.getLogger().info("已自動補齊 " + added + " 項新版本預設設定至 " + FILE_NAME + "。");
            }
        } catch (IOException ex) {
            plugin.getLogger().log(Level.WARNING, "合併 " + FILE_NAME + " 預設鍵值時發生錯誤", ex);
        }
    }
}
