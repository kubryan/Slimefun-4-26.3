package com.kubryan.sfutilitybridge.discord;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.JDA;
import net.dv8tion.jda.api.JDABuilder;
import net.dv8tion.jda.api.entities.Activity;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.Message;
import net.dv8tion.jda.api.entities.MessageEmbed;
import net.dv8tion.jda.api.entities.channel.concrete.TextChannel;
import net.dv8tion.jda.api.entities.sticker.StickerItem;
import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent;
import net.dv8tion.jda.api.events.message.MessageReceivedEvent;
import net.dv8tion.jda.api.events.session.ReadyEvent;
import net.dv8tion.jda.api.exceptions.InsufficientPermissionException;
import net.dv8tion.jda.api.hooks.ListenerAdapter;
import net.dv8tion.jda.api.interactions.commands.OptionType;
import net.dv8tion.jda.api.interactions.commands.build.CommandData;
import net.dv8tion.jda.api.interactions.commands.build.Commands;
import net.dv8tion.jda.api.interactions.commands.build.OptionData;
import net.dv8tion.jda.api.requests.GatewayIntent;
import net.dv8tion.jda.api.utils.cache.CacheFlag;
import org.jetbrains.annotations.NotNull;

import java.awt.Color;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;

/**
 * 隔離所有 JDA 類別參照的連線實作，確保離線環境或未載入 JDA 時不影響主插件啟動。
 */
final class DiscordJdaClient {

    @FunctionalInterface
    interface IncomingMessageHandler {
        void onDiscordMessage(
                String channelId,
                String authorId,
                String authorDisplayName,
                String rawContent,
                List<DiscordChatListener.DiscordMediaItem> mediaItems
        );
    }

    private final SFUtilityBridge plugin;
    private final DiscordBridgeManager manager;
    private final DiscordSlashCommandHandler slashHandler;
    private final IncomingMessageHandler incomingHandler;
    private final Map<String, Long> permWarnCooldownMs = new ConcurrentHashMap<>();

    private volatile JDA jda;
    private volatile boolean ready = false;

    DiscordJdaClient(
            SFUtilityBridge plugin,
            DiscordBridgeManager manager,
            IncomingMessageHandler incomingHandler
    ) {
        this.plugin = Objects.requireNonNull(plugin, "plugin");
        this.manager = Objects.requireNonNull(manager, "manager");
        this.incomingHandler = Objects.requireNonNull(incomingHandler, "incomingHandler");
        this.slashHandler = new DiscordSlashCommandHandler(plugin, manager);
    }

    void connect(DiscordConfig config, Runnable onReadyCallback) {
        shutdown();
        try {
            JDA built = JDABuilder.createLight(
                            config.botToken(),
                            GatewayIntent.GUILD_MESSAGES,
                            GatewayIntent.MESSAGE_CONTENT
                    )
                    .disableCache(
                            CacheFlag.VOICE_STATE,
                            CacheFlag.EMOJI,
                            CacheFlag.STICKER,
                            CacheFlag.SCHEDULED_EVENTS,
                            CacheFlag.CLIENT_STATUS,
                            CacheFlag.ONLINE_STATUS,
                            CacheFlag.ACTIVITY
                    )
                    .addEventListeners(new JdaListener(onReadyCallback))
                    .build();
            this.jda = built;
        } catch (Exception ex) {
            plugin.getLogger().log(Level.WARNING, "連線至 Discord Gateway 失敗，請檢查 discord.yml 的 bot.token 與網路設定: " + ex.getMessage());
            this.jda = null;
            this.ready = false;
        }
    }

    boolean isReady() {
        return ready && jda != null && jda.getStatus() == JDA.Status.CONNECTED;
    }

    void updateActivity(String text) {
        JDA current = this.jda;
        if (current == null || !ready || text == null || text.isBlank()) {
            return;
        }
        try {
            current.getPresence().setActivity(Activity.playing(text));
        } catch (Exception ex) {
            plugin.getLogger().log(Level.FINE, "更新 Discord Bot 狀態失敗", ex);
        }
    }

    void sendPlainMessage(String channelId, String content) {
        TextChannel channel = resolveTextChannel(channelId);
        if (channel == null || content == null || content.isBlank()) {
            return;
        }
        if (!channel.canTalk()) {
            warnMissingChannelPermission(channel, "MESSAGE_SEND");
            return;
        }
        String safe = content.length() > 1900 ? content.substring(0, 1900) : content;
        try {
            channel.sendMessage(safe)
                    .setAllowedMentions(Collections.emptyList())
                    .queue(
                            null,
                            err -> plugin.getLogger().warning("發送 Discord 訊息失敗: " + err.getMessage())
                    );
        } catch (InsufficientPermissionException ex) {
            warnMissingChannelPermission(channel, ex.getPermission().name());
        }
    }

    void sendEmbed(String channelId, String title, String description, Color color, String thumbnailUrl) {
        TextChannel channel = resolveTextChannel(channelId);
        if (channel == null) {
            return;
        }
        if (!channel.canTalk()) {
            warnMissingChannelPermission(channel, "MESSAGE_SEND");
            return;
        }
        try {
            EmbedBuilder embed = buildEmbed(title, description, color, thumbnailUrl);
            channel.sendMessageEmbeds(embed.build())
                    .setAllowedMentions(Collections.emptyList())
                    .queue(
                            null,
                            err -> plugin.getLogger().warning("發送 Discord Embed 失敗: " + err.getMessage())
                    );
        } catch (InsufficientPermissionException ex) {
            warnMissingChannelPermission(channel, ex.getPermission().name());
        } catch (IllegalArgumentException ex) {
            plugin.getLogger().warning("建立或發送 Discord Embed 參數無效: " + ex.getMessage());
        }
    }

    /**
     * 向指定 Discord 使用者發送私訊 Embed（用於區塊加載器低燃料警告等個人提醒）。
     * 若對方關閉陌生私訊或使用者 ID 無效，靜默忽略且不阻塞主執行緒。
     */
    void sendDirectMessageEmbed(String discordUserId, String title, String description, Color color) {
        JDA current = this.jda;
        if (current == null || !ready || discordUserId == null || discordUserId.isBlank()) {
            return;
        }
        long userId;
        try {
            userId = Long.parseLong(discordUserId.trim());
        } catch (NumberFormatException ignored) {
            return;
        }
        EmbedBuilder embed;
        try {
            embed = buildEmbed(title, description, color, null);
        } catch (IllegalArgumentException ignored) {
            return;
        }
        current.retrieveUserById(userId).queue(
                user -> user.openPrivateChannel().queue(
                        dm -> dm.sendMessageEmbeds(embed.build())
                                .setAllowedMentions(Collections.emptyList())
                                .queue(null, err -> plugin.getLogger().log(Level.FINE, "發送 Discord 私訊失敗: " + err.getMessage())),
                        err -> plugin.getLogger().log(Level.FINE, "開啟 Discord 私訊頻道失敗: " + err.getMessage())
                ),
                err -> plugin.getLogger().log(Level.FINE, "查詢 Discord 使用者失敗: " + err.getMessage())
        );
    }

    /**
     * 關服通知專用：於限定秒數內同步等待送出，避免卡住關服流程。
     */
    void sendEmbedBlocking(String channelId, String title, String description, Color color, long timeoutMillis) {
        TextChannel channel = resolveTextChannel(channelId);
        if (channel == null || !channel.canTalk()) {
            return;
        }
        EmbedBuilder embed = buildEmbed(title, description, color, null);
        try {
            channel.sendMessageEmbeds(embed.build())
                    .setAllowedMentions(Collections.emptyList())
                    .submit()
                    .get(timeoutMillis, TimeUnit.MILLISECONDS);
        } catch (Exception ignored) {
            // 關服逾時或權限不足時不阻塞主執行緒關閉
        }
    }

    private void warnMissingChannelPermission(TextChannel channel, String permissionName) {
        long now = System.currentTimeMillis();
        String key = channel.getId() + ":" + permissionName;
        Long last = permWarnCooldownMs.get(key);
        if (last != null && (now - last) < 60_000L) {
            return;
        }
        permWarnCooldownMs.put(key, now);
        plugin.getLogger().warning("Discord Bot 在頻道 #" + channel.getName() + " (" + channel.getId()
                + ") 缺少權限 " + permissionName + "，請至該頻道的「編輯頻道 -> 權限」為 Bot 開啟「檢視頻道、傳送訊息、嵌入連結」。");
    }

    void shutdown() {
        this.ready = false;
        JDA current = this.jda;
        this.jda = null;
        if (current != null) {
            try {
                current.shutdownNow();
            } catch (Exception ex) {
                plugin.getLogger().log(Level.FINE, "關閉 JDA 實例時發生例外", ex);
            }
        }
    }

    private TextChannel resolveTextChannel(String channelId) {
        JDA current = this.jda;
        if (current == null || !ready || channelId == null || channelId.isBlank()) {
            return null;
        }
        try {
            return current.getTextChannelById(channelId);
        } catch (NumberFormatException ex) {
            plugin.getLogger().warning("無效的 Discord 頻道 ID：" + channelId);
            return null;
        }
    }

    private EmbedBuilder buildEmbed(String title, String description, Color color, String thumbnailUrl) {
        EmbedBuilder eb = new EmbedBuilder();
        String safeTitle = (title != null && title.length() > 256) ? title.substring(0, 253) + "..." : title;
        String safeDesc = (description != null && description.length() > 4096) ? description.substring(0, 4093) + "..." : description;
        if (safeTitle != null && !safeTitle.isBlank()) {
            eb.setTitle(safeTitle);
        }
        if (safeDesc != null && !safeDesc.isBlank()) {
            eb.setDescription(safeDesc);
        }
        if (color != null) {
            eb.setColor(color);
        }
        if (thumbnailUrl != null && !thumbnailUrl.isBlank()) {
            String safeUrl = thumbnailUrl.trim().replace(" ", "%20");
            try {
                eb.setAuthor(safeTitle, null, safeUrl);
                eb.setTitle(null);
            } catch (IllegalArgumentException ignored) {
                // 無效頭像 URL 時保留原本標題而不中斷事件
            }
        }
        eb.setTimestamp(Instant.now());
        return eb;
    }

    private void registerSlashCommands(JDA current, DiscordConfig config) {
        if (!config.slashCommandsEnabled()) {
            return;
        }
        List<CommandData> commands = new ArrayList<>();
        if (config.slashOnlineEnabled()) {
            commands.add(Commands.slash("online", "查詢目前在線的 Minecraft 玩家清單"));
        }
        if (config.slashStatusEnabled()) {
            commands.add(Commands.slash("status", "查詢 Minecraft 伺服器 TPS、人數與運行狀態"));
        }
        if (config.slashPlayerEnabled()) {
            commands.add(Commands.slash("player", "查詢指定在線玩家的伺服器資訊")
                    .addOption(OptionType.STRING, "name", "Minecraft 玩家名稱", true));
        }
        if (config.slashLinkEnabled() && config.accountLinkEnabled()) {
            commands.add(Commands.slash("link", "使用遊戲內產生的 6 位數配對碼綁定 Minecraft 帳號")
                    .addOption(OptionType.STRING, "code", "6 位數配對碼（於遊戲內執行 /sfbridge discord link 取得）", true));
            commands.add(Commands.slash("unlink", "解除目前 Discord 與 Minecraft 帳號的綁定"));
        }
        if (config.slashRankEnabled()) {
            OptionData catOpt = new OptionData(OptionType.STRING, "category", "選擇排行榜項目", false)
                    .addChoice("mcMMO 總戰力", "mcmmo")
                    .addChoice("有效遊玩時數", "playtime")
                    .addChoice("生態釣魚圖鑑", "fishing")
                    .addChoice("美食料理圖鑑", "gourmet")
                    .addChoice("開荒任務進度", "quests");
            commands.add(Commands.slash("rank", "查詢伺服器榮譽排行榜 Top 10（含 mcMMO 戰力、遊玩時數與雙圖鑑）")
                    .addOptions(catOpt));
        }

        if (commands.isEmpty()) {
            return;
        }

        String guildId = config.guildId();
        if (guildId != null && !guildId.isBlank()) {
            Guild guild = null;
            try {
                guild = current.getGuildById(guildId.trim());
            } catch (NumberFormatException ex) {
                plugin.getLogger().warning("discord.yml 的 bot.guild-id 不是有效的純數字伺服器 ID（" + guildId + "），將改以全域方式註冊斜線指令。");
            }
            if (guild != null) {
                guild.updateCommands().addCommands(commands).queue(
                        ok -> plugin.getLogger().info("已於指定 Discord 伺服器註冊 " + commands.size() + " 個斜線指令。"),
                        err -> plugin.getLogger().warning("註冊伺服器斜線指令失敗: " + err.getMessage())
                );
                return;
            }
            plugin.getLogger().warning("找不到設定的 bot.guild-id（" + guildId + "），改以全域方式註冊斜線指令。");
        }

        current.updateCommands().addCommands(commands).queue(
                ok -> plugin.getLogger().info("已註冊 " + commands.size() + " 個全域 Discord 斜線指令。"),
                err -> plugin.getLogger().warning("註冊全域斜線指令失敗: " + err.getMessage())
        );
    }

    private final class JdaListener extends ListenerAdapter {

        private final Runnable onReadyCallback;

        private JdaListener(Runnable onReadyCallback) {
            this.onReadyCallback = onReadyCallback;
        }

        @Override
        public void onReady(@NotNull ReadyEvent event) {
            ready = true;
            JDA current = event.getJDA();
            plugin.getLogger().info("Discord Bot 已連線：" + current.getSelfUser().getAsTag());

            DiscordConfig cfg = manager.getConfig();
            registerSlashCommands(current, cfg);
            if (onReadyCallback != null) {
                onReadyCallback.run();
            }
        }

        @Override
        public void onMessageReceived(@NotNull MessageReceivedEvent event) {
            if (!event.isFromGuild()) {
                return;
            }
            if (event.getAuthor().isBot() || event.isWebhookMessage()) {
                return;
            }
            Message msg = event.getMessage();
            String displayName = (event.getMember() != null)
                    ? event.getMember().getEffectiveName()
                    : event.getAuthor().getName();
            List<DiscordChatListener.DiscordMediaItem> mediaItems = collectMediaItems(msg);
            incomingHandler.onDiscordMessage(
                    event.getChannel().getId(),
                    event.getAuthor().getId(),
                    displayName,
                    msg.getContentDisplay(),
                    mediaItems
            );
        }

        private List<DiscordChatListener.DiscordMediaItem> collectMediaItems(Message msg) {
            List<DiscordChatListener.DiscordMediaItem> items = new ArrayList<>();

            // 1. 附件（圖片、GIF、影片、一般檔案）
            for (Message.Attachment att : msg.getAttachments()) {
                if (att == null) {
                    continue;
                }
                String fileName = att.getFileName();
                String url = att.getUrl();
                if (att.isImage()) {
                    boolean isGif = fileName != null && fileName.toLowerCase(java.util.Locale.ROOT).endsWith(".gif");
                    items.add(new DiscordChatListener.DiscordMediaItem(
                            isGif ? DiscordChatListener.MediaKind.GIF : DiscordChatListener.MediaKind.IMAGE,
                            fileName,
                            url
                    ));
                } else if (att.isVideo()) {
                    items.add(new DiscordChatListener.DiscordMediaItem(
                            DiscordChatListener.MediaKind.VIDEO,
                            fileName,
                            url
                    ));
                } else {
                    items.add(new DiscordChatListener.DiscordMediaItem(
                            DiscordChatListener.MediaKind.FILE,
                            fileName,
                            url
                    ));
                }
            }

            // 2. Discord 貼圖／表情包（Stickers）
            for (StickerItem sticker : msg.getStickers()) {
                if (sticker == null) {
                    continue;
                }
                items.add(new DiscordChatListener.DiscordMediaItem(
                        DiscordChatListener.MediaKind.STICKER,
                        sticker.getName(),
                        sticker.getIconUrl()
                ));
            }

            // 3. 若無文字與附件但含有 Embed 圖片／影片（例如轉傳圖片或 GIF 卡片）
            if (items.isEmpty() && msg.getContentDisplay().isBlank()) {
                for (MessageEmbed embed : msg.getEmbeds()) {
                    if (embed == null) {
                        continue;
                    }
                    if (embed.getImage() != null && embed.getImage().getUrl() != null) {
                        items.add(new DiscordChatListener.DiscordMediaItem(
                                DiscordChatListener.MediaKind.IMAGE,
                                embed.getTitle() != null ? embed.getTitle() : "嵌入圖片",
                                embed.getImage().getUrl()
                        ));
                    } else if (embed.getVideoInfo() != null && embed.getVideoInfo().getUrl() != null) {
                        items.add(new DiscordChatListener.DiscordMediaItem(
                                DiscordChatListener.MediaKind.GIF,
                                embed.getTitle() != null ? embed.getTitle() : "嵌入動圖",
                                embed.getUrl() != null ? embed.getUrl() : embed.getVideoInfo().getUrl()
                        ));
                    } else if (embed.getThumbnail() != null && embed.getThumbnail().getUrl() != null) {
                        items.add(new DiscordChatListener.DiscordMediaItem(
                                DiscordChatListener.MediaKind.IMAGE,
                                embed.getTitle() != null ? embed.getTitle() : "嵌入圖片",
                                embed.getThumbnail().getUrl()
                        ));
                    }
                }
            }

            return items;
        }

        @Override
        public void onSlashCommandInteraction(@NotNull SlashCommandInteractionEvent event) {
            slashHandler.handle(event);
        }
    }
}
