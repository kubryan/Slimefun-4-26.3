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
                sender.sendMessage(BaseMenu.colorizeItemText("&e用法：&f/music [broadcast|playfor|reload|list|playlist]"));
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
                sender.sendMessage(BaseMenu.colorizeItemText("&a[音樂] 已重新載入音樂設定與曲庫快取（共 "
                        + module.getLibrary().all().size() + " 首曲目、"
                        + module.getLibrary().allPlaylists().size() + " 組歌單）。"));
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
                var sorted = MusicCatalogSorter.sortTracks(module.getLibrary().all(), MusicCatalogSorter.SortMode.CATEGORY_ARTIST);
                sender.sendMessage(BaseMenu.colorizeItemText("&d[音樂] 目前曲庫（共 " + sorted.size() + " 首）："));
                for (MusicModels.MusicTrack t : sorted) {
                    String catLabel = MusicCatalogSorter.categoryDisplayName(MusicCatalogSorter.effectiveCategory(t));
                    String typeLabel = MusicCatalogSorter.typeDisplayName(t.type());
                    sender.sendMessage(BaseMenu.colorizeItemText(" &8- &e" + t.id() + " &7| &f" + t.title()
                            + (t.artist() != null && !t.artist().isBlank() ? " &8- &7" + t.artist() : "")
                            + " &8[" + catLabel + "｜" + typeLabel + "]"));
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
                    player.sendMessage(BaseMenu.colorizeItemText("&c[音樂] 找不到或無權播放曲目 ID：&f" + args[1]));
                }
            }
            case "playlist", "pl" -> handlePlaylistCommand(player, args);
            case "favorites", "fav" -> {
                boolean shuffle = args.length >= 2 && "shuffle".equalsIgnoreCase(args[1]);
                if (coord.playFavorites(player, null, shuffle)) {
                    var pb = coord.getActivePlayback(player.getUniqueId());
                    player.sendMessage(BaseMenu.colorizeItemText("&d♪ 開始" + (shuffle ? "隨機" : "順序") + "連播「我的收藏」："
                            + (pb.effectiveTrack() != null ? pb.effectiveTrack().title() : "")));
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
                player.sendMessage(BaseMenu.colorizeItemText(" &7個人播放來源：&f" + coord.describePersonalSource(player.getUniqueId())));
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
                        + " &8| &7區域情境 " + (settings.contextEnabled() ? "&a開" : "&c關")
                        + " &8| &7循環 &f" + settings.repeatMode().displayName()));
            }
            default -> module.openMenu(player);
        }
    }

    private void handlePlaylistCommand(Player player, String[] args) {
        MusicLibrary lib = module.getLibrary();
        if (args.length < 2 || "list".equalsIgnoreCase(args[1])) {
            List<MusicModels.MusicPlaylist> accessible = new ArrayList<>();
            for (MusicModels.MusicPlaylist pl : lib.allPlaylists()) {
                if (pl.permission() == null || player.hasPermission(pl.permission())) {
                    accessible.add(pl);
                }
            }
            if (accessible.isEmpty()) {
                player.sendMessage(BaseMenu.colorizeItemText("&e[音樂] 目前尚未設定任何可用的歌單。"));
                return;
            }
            player.sendMessage(BaseMenu.colorizeItemText("&d[音樂] 可用歌單（共 " + accessible.size() + " 組）："));
            for (MusicModels.MusicPlaylist pl : accessible) {
                int count = lib.tracksInPlaylist(pl.normalizedId()).size();
                player.sendMessage(BaseMenu.colorizeItemText(" &8- &e" + pl.id() + " &7| &f" + pl.title() + " &8(" + count + " 首)"));
            }
            player.sendMessage(BaseMenu.colorizeItemText("&7用法：&f/music playlist <歌單ID> [shuffle] &8| &f/music playlist info <歌單ID>"));
            return;
        }
        if ("info".equalsIgnoreCase(args[1])) {
            if (args.length < 3) {
                player.sendMessage(BaseMenu.colorizeItemText("&e用法：&f/music playlist info <歌單ID>"));
                return;
            }
            MusicModels.MusicPlaylist pl = lib.getPlaylist(args[2]);
            if (pl == null) {
                player.sendMessage(BaseMenu.colorizeItemText("&c[音樂] 找不到歌單：&f" + args[2]));
                return;
            }
            if (pl.permission() != null && !player.hasPermission(pl.permission())) {
                player.sendMessage(BaseMenu.colorizeItemText("&c[音樂] 你沒有檢視此歌單的權限。"));
                return;
            }
            List<MusicModels.MusicTrack> tracks = lib.tracksInPlaylist(pl.normalizedId());
            player.sendMessage(BaseMenu.colorizeItemText("&d[歌單] &f" + pl.title() + " &8(" + pl.id() + "，共 " + tracks.size() + " 首)"));
            if (pl.description() != null) {
                player.sendMessage(BaseMenu.colorizeItemText(" &7" + pl.description()));
            }
            for (int i = 0; i < tracks.size(); i++) {
                MusicModels.MusicTrack t = tracks.get(i);
                player.sendMessage(BaseMenu.colorizeItemText(" &e" + (i + 1) + ". &f" + t.title() + " &8(" + t.id() + ")"));
            }
            return;
        }

        String playlistId = args[1];
        Boolean shuffleOverride = (args.length >= 3 && "shuffle".equalsIgnoreCase(args[2])) ? Boolean.TRUE : null;
        if (module.getCoordinator().playPlaylist(player, playlistId, null, shuffleOverride)) {
            MusicModels.MusicPlaylist pl = lib.getPlaylist(playlistId);
            var pb = module.getCoordinator().getActivePlayback(player.getUniqueId());
            boolean shuffled = shuffleOverride != null ? shuffleOverride : (pl != null && pl.shuffleDefault());
            player.sendMessage(BaseMenu.colorizeItemText("&d♪ 開始" + (shuffled ? "隨機" : "順序") + "播放歌單「&f"
                    + (pl != null ? pl.title() : playlistId) + "&d」："
                    + (pb.effectiveTrack() != null ? pb.effectiveTrack().title() : "")));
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
            List<String> base = new ArrayList<>(List.of(
                    "play", "playlist", "fav", "stop", "next", "prev", "mute", "volume", "context", "repeat", "check", "list"
            ));
            if (sender.hasPermission(PERM_ADMIN)) {
                base.addAll(List.of("broadcast", "playfor", "reload"));
            }
            for (String s : base) if (s.startsWith(prefix)) out.add(s);
            return out;
        }
        String first = args[0].toLowerCase(Locale.ROOT);
        if (args.length == 2) {
            if ("play".equals(first)) {
                for (var t : module.getLibrary().all()) if (t.id().startsWith(prefix)) out.add(t.id());
            } else if ("playlist".equals(first) || "pl".equals(first)) {
                if ("list".startsWith(prefix)) out.add("list");
                if ("info".startsWith(prefix)) out.add("info");
                for (var pl : module.getLibrary().allPlaylists()) {
                    if ((pl.permission() == null || sender.hasPermission(pl.permission())) && pl.id().startsWith(prefix)) {
                        out.add(pl.id());
                    }
                }
            } else if ("favorites".equals(first) || "fav".equals(first)) {
                if ("shuffle".startsWith(prefix)) out.add("shuffle");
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
        } else if (args.length == 3) {
            if ("playfor".equals(first) && sender.hasPermission(PERM_ADMIN)) {
                if ("stop".startsWith(prefix)) out.add("stop");
                for (var t : module.getLibrary().all()) if (t.id().startsWith(prefix)) out.add(t.id());
            } else if ("playlist".equals(first) || "pl".equals(first)) {
                if ("info".equalsIgnoreCase(args[1])) {
                    for (var pl : module.getLibrary().allPlaylists()) {
                        if ((pl.permission() == null || sender.hasPermission(pl.permission())) && pl.id().startsWith(prefix)) {
                            out.add(pl.id());
                        }
                    }
                } else if (!"list".equalsIgnoreCase(args[1])) {
                    if ("shuffle".startsWith(prefix)) out.add("shuffle");
                }
            }
        }
        return out;
    }
}
