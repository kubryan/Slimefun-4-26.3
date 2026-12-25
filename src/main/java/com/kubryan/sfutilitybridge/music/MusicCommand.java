package com.kubryan.sfutilitybridge.music;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * {@code /music} 指令處理器（別名：{@code /bgm}、{@code /jukebox}）。
 */
public final class MusicCommand implements CommandExecutor, TabCompleter {

    public static final String PERM_USE = "sfutilitybridge.music.use";
    public static final String PERM_ADMIN = "sfutilitybridge.music.admin";

    private final SFUtilityBridge plugin;
    private final MusicModule module;

    public MusicCommand(SFUtilityBridge plugin, MusicModule module) {
        this.plugin = plugin;
        this.module = module;
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command, @NotNull String label, @NotNull String[] args) {
        if (!sender.hasPermission(PERM_USE)) {
            BaseMenu.sendConfigMessage(plugin, sender, "messages.no-permission", "&c你沒有使用此指令的權限。");
            return true;
        }
        if (args.length == 0) {
            if (!(sender instanceof Player player)) {
                sender.sendMessage(BaseMenu.colorizeItemText("&e用法：&f/music [broadcast|playfor|reload|list]"));
                return true;
            }
            module.openMenu(player);
            return true;
        }

        String sub = args[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "reload" -> {
                if (!requireAdmin(sender)) return true;
                plugin.reloadSingleModule("music");
                sender.sendMessage(BaseMenu.colorizeItemText("&a[音樂] 已重新載入 gameplay/music.yml 與曲庫快取（共 "
                        + module.getLibrary().all().size() + " 首）。"));
            }
            case "broadcast" -> {
                if (!requireAdmin(sender)) return true;
                if (args.length < 2) {
                    sender.sendMessage(BaseMenu.colorizeItemText("&e用法：&f/music broadcast <trackId|stop>"));
                    return true;
                }
                if ("stop".equalsIgnoreCase(args[1])) {
                    module.getCoordinator().setBroadcast(null);
                    sender.sendMessage(BaseMenu.colorizeItemText("&7[音樂] 已停止全服廣播音樂。"));
                } else {
                    var track = module.getLibrary().get(args[1]);
                    if (track == null) {
                        sender.sendMessage(BaseMenu.colorizeItemText("&c[音樂] 找不到曲目 ID：&f" + args[1]));
                        return true;
                    }
                    module.getCoordinator().setBroadcast(track.id());
                    sender.sendMessage(BaseMenu.colorizeItemText("&a[音樂] 已向全服廣播曲目：&f" + track.title()));
                }
            }
            case "playfor" -> {
                if (!requireAdmin(sender)) return true;
                if (args.length < 3) {
                    sender.sendMessage(BaseMenu.colorizeItemText("&e用法：&f/music playfor <玩家> <trackId|stop>"));
                    return true;
                }
                Player target = Bukkit.getPlayerExact(args[1]);
                if (target == null || !target.isOnline()) {
                    sender.sendMessage(BaseMenu.colorizeItemText("&c[音樂] 找不到在線玩家：&f" + args[1]));
                    return true;
                }
                if ("stop".equalsIgnoreCase(args[2])) {
                    module.getCoordinator().stopPersonal(target);
                    sender.sendMessage(BaseMenu.colorizeItemText("&7[音樂] 已停止 &f" + target.getName() + " &7的個人播放。"));
                } else {
                    if (module.getCoordinator().playPersonal(target, args[2], null)) {
                        var t = module.getLibrary().get(args[2]);
                        sender.sendMessage(BaseMenu.colorizeItemText("&a[音樂] 已為 &f" + target.getName()
                                + " &a播放：&f" + (t != null ? t.title() : args[2])));
                    } else {
                        sender.sendMessage(BaseMenu.colorizeItemText("&c[音樂] 找不到曲目 ID：&f" + args[2]));
                    }
                }
            }
            case "list" -> {
                sender.sendMessage(BaseMenu.colorizeItemText("&d[音樂] 目前曲庫（共 " + module.getLibrary().all().size() + " 首）："));
                for (MusicModels.MusicTrack t : module.getLibrary().all()) {
                    sender.sendMessage(BaseMenu.colorizeItemText(" &8- &e" + t.id() + " &7| &f" + t.title() + " &8[" + t.type() + "]"));
                }
            }
            default -> handlePlayerSubcommand(sender, sub, args);
        }
        return true;
    }

    private void handlePlayerSubcommand(CommandSender sender, String sub, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage(BaseMenu.colorizeItemText("&e此子指令僅供遊戲內玩家使用。"));
            return;
        }
        if (!module.isEnabled()) {
            player.sendMessage(BaseMenu.colorizeItemText("&e音樂系統目前未啟用（gameplay/music.yml）。"));
            return;
        }
        var coord = module.getCoordinator();
        var repo = module.getRepository();
        var settings = repo.getSettings(player.getUniqueId());
        switch (sub) {
            case "play" -> {
                if (args.length < 2) {
                    player.sendMessage(BaseMenu.colorizeItemText("&e用法：&f/music play <trackId>"));
                    return;
                }
                if (coord.playPersonal(player, args[1], null)) {
                    var t = module.getLibrary().get(args[1]);
                    player.sendMessage(BaseMenu.colorizeItemText("&d♪ 開始播放：&f" + (t != null ? t.title() : args[1])));
                } else {
                    player.sendMessage(BaseMenu.colorizeItemText("&c[音樂] 找不到曲目 ID：&f" + args[1]));
                }
            }
            case "stop" -> {
                coord.stopPersonal(player);
                player.sendMessage(BaseMenu.colorizeItemText("&7[音樂] 已停止個人點歌，回歸區域／廣播層。"));
            }
            case "next" -> {
                if (coord.nextPersonal(player)) {
                    var pb = coord.getActivePlayback(player.getUniqueId());
                    player.sendMessage(BaseMenu.colorizeItemText("&d♪ 已切換至下一首：" + (pb.effectiveTrack() != null ? pb.effectiveTrack().title() : "")));
                }
            }
            case "prev" -> {
                if (coord.prevPersonal(player)) {
                    var pb = coord.getActivePlayback(player.getUniqueId());
                    player.sendMessage(BaseMenu.colorizeItemText("&d♪ 已切換至上一首：" + (pb.effectiveTrack() != null ? pb.effectiveTrack().title() : "")));
                }
            }
            case "mute" -> {
                boolean next = !settings.muted();
                repo.updateSettings(settings.withMuted(next));
                coord.refreshPlayerVolume(player);
                player.sendMessage(BaseMenu.colorizeItemText(next ? "&e[音樂] 已開啟個人靜音。" : "&a[音樂] 已解除個人靜音。"));
            }
            case "volume" -> {
                if (args.length < 2) {
                    player.sendMessage(BaseMenu.colorizeItemText("&7[音樂] 目前個人音量：&e" + settings.volumePercent() + "% &8（用法：/music volume 0-100）"));
                    return;
                }
                try {
                    int vol = Math.clamp(Integer.parseInt(args[1]), 0, 100);
                    repo.updateSettings(settings.withVolumePercent(vol).withMuted(vol == 0));
                    coord.refreshPlayerVolume(player);
                    player.sendMessage(BaseMenu.colorizeItemText("&a[音樂] 個人音量已設為：&e" + vol + "%"));
                } catch (NumberFormatException ignored) {
                    player.sendMessage(BaseMenu.colorizeItemText("&c請輸入 0～100 之間的整數。"));
                }
            }
            case "context" -> {
                if (args.length < 2 || (!args[1].equalsIgnoreCase("on") && !args[1].equalsIgnoreCase("off"))) {
                    player.sendMessage(BaseMenu.colorizeItemText("&e用法：&f/music context <on|off>"));
                    return;
                }
                boolean on = args[1].equalsIgnoreCase("on");
                repo.updateSettings(settings.withContextEnabled(on));
                coord.refreshPlayer(player, true);
                player.sendMessage(BaseMenu.colorizeItemText(on ? "&a[音樂] 已開啟接收區域 BGM。" : "&e[音樂] 已關閉接收區域 BGM。"));
            }
            case "repeat" -> {
                if (args.length < 2) {
                    player.sendMessage(BaseMenu.colorizeItemText("&7[音樂] 目前循環模式：&e" + settings.repeatMode().displayName() + " &8（off|one|list）"));
                    return;
                }
                var mode = MusicModels.RepeatMode.parse(args[1]);
                repo.updateSettings(settings.withRepeatMode(mode));
                coord.refreshPlayer(player, true);
                player.sendMessage(BaseMenu.colorizeItemText("&a[音樂] 循環模式已切換為：&e" + mode.displayName()));
            }
            case "check" -> {
                var pb = coord.getActivePlayback(player.getUniqueId());
                var ctx = coord.inspectContextMatch(player);
                player.sendMessage(BaseMenu.colorizeItemText("&d&l[音樂診斷] &7目前播放層級：&e" + pb.layer().name()));
                if (pb.isPlaying() && pb.effectiveTrack() != null) {
                    player.sendMessage(BaseMenu.colorizeItemText(" &7目前曲目：&f" + pb.effectiveTrack().title()
                            + " &8(" + pb.effectiveTrack().id() + (pb.fallbackUsed() ? "｜已自動降級" : "") + ")"));
                } else {
                    player.sendMessage(BaseMenu.colorizeItemText(" &7目前曲目：&8無播放中曲目"));
                }
                if (ctx != null) {
                    player.sendMessage(BaseMenu.colorizeItemText(" &7最高命中情境：&b" + ctx.providerId()
                            + " &8→ &f" + ctx.contextKey() + " &8(&e" + ctx.trackId() + "&8)"));
                } else {
                    player.sendMessage(BaseMenu.colorizeItemText(" &7最高命中情境：&8無（未配置或不在區域內）"));
                }
                player.sendMessage(BaseMenu.colorizeItemText(" &7已掛載提供者：&f"
                        + String.join(" > ", coord.getRegisteredProviderLabels())));
                player.sendMessage(BaseMenu.colorizeItemText(" &7個人設定：音量 &e" + settings.volumePercent()
                        + "% &8| &7靜音 " + (settings.muted() ? "&c開" : "&a關")
                        + " &8| &7區域情境 " + (settings.contextEnabled() ? "&a開" : "&c關")));
            }
            default -> module.openMenu(player);
        }
    }

    private boolean requireAdmin(CommandSender sender) {
        if (!sender.hasPermission(PERM_ADMIN)) {
            BaseMenu.sendConfigMessage(plugin, sender, "messages.no-permission", "&c你沒有使用此指令的權限。");
            return false;
        }
        return true;
    }

    @Override
    public @NotNull List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command command, @NotNull String label, @NotNull String[] args) {
        List<String> out = new ArrayList<>();
        String prefix = args.length > 0 ? args[args.length - 1].toLowerCase(Locale.ROOT) : "";
        if (args.length == 1) {
            List<String> base = new ArrayList<>(List.of("play", "stop", "next", "prev", "mute", "volume", "context", "repeat", "check", "list"));
            if (sender.hasPermission(PERM_ADMIN)) {
                base.addAll(List.of("broadcast", "playfor", "reload"));
            }
            for (String s : base) if (s.startsWith(prefix)) out.add(s);
            return out;
        }
        if (args.length == 2) {
            String first = args[0].toLowerCase(Locale.ROOT);
            if ("play".equals(first)) {
                for (var t : module.getLibrary().all()) if (t.id().startsWith(prefix)) out.add(t.id());
            } else if ("broadcast".equals(first) && sender.hasPermission(PERM_ADMIN)) {
                if ("stop".startsWith(prefix)) out.add("stop");
                for (var t : module.getLibrary().all()) if (t.id().startsWith(prefix)) out.add(t.id());
            } else if ("playfor".equals(first) && sender.hasPermission(PERM_ADMIN)) {
                for (Player p : Bukkit.getOnlinePlayers()) if (p.getName().toLowerCase(Locale.ROOT).startsWith(prefix)) out.add(p.getName());
            } else if ("context".equals(first)) {
                for (String s : List.of("on", "off")) if (s.startsWith(prefix)) out.add(s);
            } else if ("repeat".equals(first)) {
                for (String s : List.of("off", "one", "list")) if (s.startsWith(prefix)) out.add(s);
            } else if ("volume".equals(first)) {
                for (String s : List.of("0", "25", "50", "75", "100")) if (s.startsWith(prefix)) out.add(s);
            }
        } else if (args.length == 3 && "playfor".equalsIgnoreCase(args[0]) && sender.hasPermission(PERM_ADMIN)) {
            if ("stop".startsWith(prefix)) out.add("stop");
            for (var t : module.getLibrary().all()) if (t.id().startsWith(prefix)) out.add(t.id());
        }
        return out;
    }
}
