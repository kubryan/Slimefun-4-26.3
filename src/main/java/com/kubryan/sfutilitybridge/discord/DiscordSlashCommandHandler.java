package com.kubryan.sfutilitybridge.discord;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import com.kubryan.sfutilitybridge.input.InputValidator;
import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent;
import net.dv8tion.jda.api.interactions.commands.OptionMapping;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.awt.Color;
import java.lang.management.ManagementFactory;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;

/**
 * 處理 Discord 斜線指令（/online、/status、/player、/link、/unlink）。
 * 所有 Bukkit / Paper API 讀取一律切回主執行緒快照後再由 JDA 非同步回覆。
 */
final class DiscordSlashCommandHandler {

    private static final Color COLOR_INFO = new Color(0x3498DB);
    private static final Color COLOR_OK = new Color(0x2ECC71);
    private static final Color COLOR_WARN = new Color(0xE67E22);
    private static final Color COLOR_ERR = new Color(0xE74C3C);

    private final SFUtilityBridge plugin;
    private final DiscordBridgeManager manager;

    DiscordSlashCommandHandler(SFUtilityBridge plugin, DiscordBridgeManager manager) {
        this.plugin = Objects.requireNonNull(plugin, "plugin");
        this.manager = Objects.requireNonNull(manager, "manager");
    }

    void handle(SlashCommandInteractionEvent event) {
        DiscordConfig cfg = manager.getConfig();
        if (!cfg.slashCommandsEnabled()) {
            event.reply("伺服器目前已停用 Discord 斜線指令。").setEphemeral(true).queue();
            return;
        }

        String name = event.getName().toLowerCase(Locale.ROOT);
        switch (name) {
            case "online" -> handleOnline(event, cfg);
            case "status" -> handleStatus(event, cfg);
            case "player" -> handlePlayer(event, cfg);
            case "link" -> handleLink(event, cfg);
            case "unlink" -> handleUnlink(event, cfg);
            case "rank" -> handleRank(event, cfg);
            default -> event.reply("不支援的指令。").setEphemeral(true).queue();
        }
    }

    private void handleOnline(SlashCommandInteractionEvent event, DiscordConfig cfg) {
        if (!cfg.slashOnlineEnabled()) {
            event.reply("此斜線指令已停用。").setEphemeral(true).queue();
            return;
        }
        event.deferReply().queue();

        supplyOnMainThread(() -> {
            List<Player> players = new ArrayList<>(Bukkit.getOnlinePlayers());
            players.sort(Comparator.comparing(Player::getName, String.CASE_INSENSITIVE_ORDER));
            int max = Bukkit.getMaxPlayers();
            List<String> labels = new ArrayList<>(players.size());
            for (Player p : players) {
                String tag = InputValidator.isBedrockPlayer(p) ? "[BE]" : "[JE]";
                labels.add(tag + " `" + p.getName() + "`");
            }
            return new OnlineSnapshot(players.size(), max, labels);
        }).whenComplete((snap, err) -> {
            if (err != null || snap == null) {
                event.getHook().editOriginal("取得在線玩家清單時發生錯誤。").queue();
                return;
            }
            EmbedBuilder eb = new EmbedBuilder()
                    .setTitle("在線玩家清單（" + snap.online() + " / " + snap.max() + "）")
                    .setColor(COLOR_INFO)
                    .setTimestamp(Instant.now());

            if (snap.labels().isEmpty()) {
                eb.setDescription("目前伺服器沒有玩家在線。");
            } else {
                String joined = String.join("、", snap.labels());
                if (joined.length() > 3800) {
                    joined = joined.substring(0, 3800) + "...";
                }
                eb.setDescription(joined);
            }
            event.getHook().editOriginalEmbeds(eb.build()).queue();
        });
    }

    private void handleStatus(SlashCommandInteractionEvent event, DiscordConfig cfg) {
        if (!cfg.slashStatusEnabled()) {
            event.reply("此斜線指令已停用。").setEphemeral(true).queue();
            return;
        }
        event.deferReply().queue();

        supplyOnMainThread(() -> {
            double[] tpsArr = Bukkit.getTPS();
            double tps1m = (tpsArr.length > 0) ? Math.min(20.0, tpsArr[0]) : 20.0;
            double mspt = Bukkit.getAverageTickTime();
            int online = Bukkit.getOnlinePlayers().size();
            int max = Bukkit.getMaxPlayers();
            long uptimeSec = ManagementFactory.getRuntimeMXBean().getUptime() / 1000L;
            String version = Bukkit.getMinecraftVersion();
            return new StatusSnapshot(online, max, tps1m, mspt, uptimeSec, version);
        }).whenComplete((snap, err) -> {
            if (err != null || snap == null) {
                event.getHook().editOriginal("取得伺服器狀態時發生錯誤。").queue();
                return;
            }
            Color color = (snap.tps1m() >= 18.0) ? COLOR_OK : (snap.tps1m() >= 15.0 ? COLOR_WARN : COLOR_ERR);
            EmbedBuilder eb = new EmbedBuilder()
                    .setTitle("SFUtilityBridge 伺服器即時狀態")
                    .setColor(color)
                    .addField("在線人數", snap.online() + " / " + snap.max(), true)
                    .addField("TPS (1m)", String.format(Locale.ROOT, "%.2f", snap.tps1m()), true)
                    .addField("平均 MSPT", String.format(Locale.ROOT, "%.1f ms", snap.mspt()), true)
                    .addField("Minecraft 版本", snap.mcVersion(), true)
                    .addField("已運行時間", formatDuration(snap.uptimeSeconds()), true)
                    .setTimestamp(Instant.now());
            event.getHook().editOriginalEmbeds(eb.build()).queue();
        });
    }

    private void handlePlayer(SlashCommandInteractionEvent event, DiscordConfig cfg) {
        if (!cfg.slashPlayerEnabled()) {
            event.reply("此斜線指令已停用。").setEphemeral(true).queue();
            return;
        }
        OptionMapping nameOpt = event.getOption("name");
        String query = (nameOpt == null) ? "" : nameOpt.getAsString().trim();
        if (query.isEmpty()) {
            event.reply("請提供要查詢的玩家名稱。").setEphemeral(true).queue();
            return;
        }
        event.deferReply().queue();

        supplyOnMainThread(() -> {
            Player target = Bukkit.getPlayerExact(query);
            if (target == null) {
                for (Player p : Bukkit.getOnlinePlayers()) {
                    if (p.getName().equalsIgnoreCase(query)) {
                        target = p;
                        break;
                    }
                }
            }
            if (target == null || !target.isOnline()) {
                return null;
            }
            String platform = InputValidator.isBedrockPlayer(target) ? "基岩版 (Bedrock)" : "Java 版";
            String worldName = BaseMenu.formatWorldDisplay(plugin, target.getWorld().getName(), true)
                    .replaceAll("&[0-9a-fk-orA-FK-OR]", "");
            int ping = com.kubryan.sfutilitybridge.bedrock.PlayerPingResolver.getPing(target);
            int level = target.getLevel();
            Optional<DiscordLinkRepository.DiscordLinkRecord> linked =
                    manager.getLinkManager().getCachedByMcUuid(target.getUniqueId());
            String linkedDiscord = linked.map(DiscordLinkRepository.DiscordLinkRecord::discordName).orElse("未綁定");
            return new PlayerSnapshot(target.getName(), target.getUniqueId().toString(), platform, worldName, ping, level, linkedDiscord);
        }).whenComplete((snap, err) -> {
            if (err != null) {
                event.getHook().editOriginal("查詢玩家資訊時發生錯誤。").queue();
                return;
            }
            if (snap == null) {
                event.getHook().editOriginal("找不到目前在線的玩家 `" + query.replace("`", "") + "`。")
                        .setAllowedMentions(java.util.Collections.emptyList())
                        .queue();
                return;
            }
            EmbedBuilder eb = new EmbedBuilder()
                    .setTitle("玩家資訊 | " + snap.name())
                    .setColor(COLOR_INFO)
                    .setThumbnail("https://mc-heads.net/avatar/" + snap.uuid() + "/128")
                    .addField("平台", snap.platform(), true)
                    .addField("所在世界", snap.worldName(), true)
                    .addField("延遲", snap.ping() + " ms", true)
                    .addField("經驗等級", "Lv. " + snap.level(), true)
                    .addField("Discord 綁定", snap.linkedDiscord(), true)
                    .setTimestamp(Instant.now());
            event.getHook().editOriginalEmbeds(eb.build()).queue();
        });
    }

    private void handleLink(SlashCommandInteractionEvent event, DiscordConfig cfg) {
        if (!cfg.slashLinkEnabled() || !cfg.accountLinkEnabled()) {
            event.reply("帳號綁定功能目前已停用。").setEphemeral(true).queue();
            return;
        }
        OptionMapping codeOpt = event.getOption("code");
        String code = (codeOpt == null) ? "" : codeOpt.getAsString().trim();
        event.deferReply(true).queue();

        String discordId = event.getUser().getId();
        String discordName = (event.getMember() != null)
                ? event.getMember().getEffectiveName()
                : event.getUser().getName();

        manager.getLinkManager().completeLinkFromDiscord(code, discordId, discordName)
                .whenComplete((outcome, err) -> {
                    if (err != null || outcome == null) {
                        event.getHook().editOriginal("執行帳號綁定時發生內部錯誤，請稍後再試。").queue();
                        return;
                    }
                    event.getHook().editOriginal(outcome.message()).queue();
                });
    }

    private void handleUnlink(SlashCommandInteractionEvent event, DiscordConfig cfg) {
        if (!cfg.slashLinkEnabled() || !cfg.accountLinkEnabled()) {
            event.reply("帳號綁定功能目前已停用。").setEphemeral(true).queue();
            return;
        }
        event.deferReply(true).queue();

        manager.getLinkManager().unlinkByDiscordId(event.getUser().getId())
                .whenComplete((outcome, err) -> {
                    if (err != null || outcome == null) {
                        event.getHook().editOriginal("解除帳號綁定時發生內部錯誤，請稍後再試。").queue();
                        return;
                    }
                    event.getHook().editOriginal(outcome.message()).queue();
                });
    }

    private void handleRank(SlashCommandInteractionEvent event, DiscordConfig cfg) {
        if (!cfg.slashRankEnabled()) {
            event.reply("榮譽排行榜斜線指令目前已停用。").setEphemeral(true).queue();
            return;
        }
        OptionMapping catOpt = event.getOption("category");
        String rawCat = (catOpt != null) ? catOpt.getAsString() : null;
        event.deferReply().queue();

        var linked = manager.getLinkManager().getCachedByDiscordId(event.getUser().getId());
        java.util.UUID viewerUuid = linked.map(DiscordLinkRepository.DiscordLinkRecord::mcUuid).orElse(null);
        String viewerName = linked.map(DiscordLinkRepository.DiscordLinkRecord::mcName).orElse(null);

        supplyOnMainThread(() -> {
            boolean mcmmoOn = plugin.getMcMmoBridgeManager() != null && plugin.getMcMmoBridgeManager().isAvailable();
            var category = com.kubryan.sfutilitybridge.ranking.HonorLeaderboardService.parseCategory(rawCat, mcmmoOn);
            return com.kubryan.sfutilitybridge.ranking.HonorLeaderboardService.query(plugin, category, 10, viewerUuid, viewerName);
        }).whenComplete((snap, err) -> {
            if (err != null || snap == null) {
                event.getHook().editOriginal("取得榮譽排行榜時發生錯誤。").queue();
                return;
            }
            EmbedBuilder eb = new EmbedBuilder()
                    .setTitle("🏆 榮譽排行榜｜" + snap.category().displayName())
                    .setColor(new Color(0xF1C40F))
                    .setTimestamp(Instant.now());

            if (!snap.available()) {
                eb.setDescription(snap.unavailableReason());
                event.getHook().editOriginalEmbeds(eb.build()).queue();
                return;
            }
            if (snap.topEntries().isEmpty()) {
                eb.setDescription("目前尚無任何玩家上榜紀錄。");
                event.getHook().editOriginalEmbeds(eb.build()).queue();
                return;
            }

            StringBuilder sb = new StringBuilder();
            for (var entry : snap.topEntries()) {
                String medal = com.kubryan.sfutilitybridge.ranking.HonorLeaderboardService.medalPrefix(entry.rank());
                sb.append(medal).append(" **").append(entry.playerName()).append("** — `")
                        .append(entry.formattedScore()).append("`\n");
            }
            if (snap.viewerEntry() != null) {
                sb.append("\n📌 你的名次：**第 ").append(snap.viewerEntry().rank()).append(" 名**（`")
                        .append(snap.viewerEntry().formattedScore()).append("`）");
            }
            eb.setDescription(sb.toString());
            eb.setFooter("共 " + snap.totalParticipants() + " 位玩家上榜 • 純榮譽非經濟排行");
            event.getHook().editOriginalEmbeds(eb.build()).queue();
        });
    }

    private <T> CompletableFuture<T> supplyOnMainThread(Supplier<T> supplier) {
        CompletableFuture<T> future = new CompletableFuture<>();
        if (!plugin.isEnabled()) {
            future.completeExceptionally(new IllegalStateException("Plugin is disabled"));
            return future;
        }
        Bukkit.getScheduler().runTask(plugin, () -> {
            try {
                future.complete(supplier.get());
            } catch (Throwable t) {
                future.completeExceptionally(t);
            }
        });
        return future;
    }

    private static String formatDuration(long seconds) {
        long days = seconds / 86400;
        long hours = (seconds % 86400) / 3600;
        long minutes = (seconds % 3600) / 60;
        if (days > 0) {
            return days + " 天 " + hours + " 小時 " + minutes + " 分";
        }
        if (hours > 0) {
            return hours + " 小時 " + minutes + " 分";
        }
        return minutes + " 分 " + (seconds % 60) + " 秒";
    }

    private record OnlineSnapshot(int online, int max, List<String> labels) {}
    private record StatusSnapshot(int online, int max, double tps1m, double mspt, long uptimeSeconds, String mcVersion) {}
    private record PlayerSnapshot(String name, String uuid, String platform, String worldName, int ping, int level, String linkedDiscord) {}
}
