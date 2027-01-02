package com.kubryan.sfutilitybridge.bedrock;

import com.kubryan.sfutilitybridge.music.MusicCatalogSorter;
import com.kubryan.sfutilitybridge.music.MusicCommand;
import com.kubryan.sfutilitybridge.music.MusicModels;
import com.kubryan.sfutilitybridge.music.MusicModule;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * 基岩版（Geyser / Floodgate）音樂播放器原生表單（含中文分類瀏覽、智慧排序、精簡 3 層 SimpleForm 歌單與收藏連播）。
 */
final class BedrockMusicForms {

    private static final String MODEL_PREFIX = "sfutilitybridge:music/";

    private final BedrockFormSupport support;

    BedrockMusicForms(BedrockFormSupport support) {
        this.support = support;
    }

    /** 依設定開關將 {@code icon-model} 或圖示鍵轉為基岩版 {@code FormImage} 路徑；關閉時回傳 {@code null}。 */
    static @Nullable String resolveIconPath(boolean formImagesEnabled, @Nullable String iconModel) {
        if (!formImagesEnabled) {
            return null;
        }
        return MusicModels.toBedrockFormImagePath(iconModel);
    }

    private static BedrockFormSupport.SimpleButton iconButton(boolean formImagesEnabled, String label, @Nullable String iconModel) {
        return BedrockFormSupport.SimpleButton.of(label, resolveIconPath(formImagesEnabled, iconModel));
    }

    boolean openMusicForm(Player player) {
        MusicModule module = support.getPlugin().getMusicModule();
        if (module == null || !module.isEnabled() || !support.isAvailableFor(player)) {
            return false;
        }
        boolean icons = module.config().bedrockFormImagesEnabled();
        var settings = module.getRepository().getSettings(player.getUniqueId());
        var pb = module.getCoordinator().getActivePlayback(player.getUniqueId());
        String now = (pb.isPlaying() && pb.effectiveTrack() != null)
                ? stripColor(pb.effectiveTrack().title()) + "（" + pb.layer().displayName() + "）"
                : "無播放中";
        String sourceDesc = module.getCoordinator().describePersonalSource(player.getUniqueId());
        int accessiblePlaylists = getAccessiblePlaylists(player, module).size();

        List<BedrockFormSupport.SimpleButton> buttons = new ArrayList<>(List.of(
                iconButton(icons, "§a瀏覽曲庫（依分類）", MODEL_PREFIX + "tab_all"),
                iconButton(icons, "§6精選歌單（" + accessiblePlaylists + "）", MODEL_PREFIX + "tab_playlists"),
                iconButton(icons, "§e我的收藏（" + settings.favorites().size() + "）", MODEL_PREFIX + "tab_favorites"),
                iconButton(icons, "§b上一首", MODEL_PREFIX + "btn_prev"),
                iconButton(icons, "§b下一首", MODEL_PREFIX + "btn_next"),
                iconButton(icons, "§c停止個人播放", MODEL_PREFIX + "btn_stop"),
                iconButton(icons, "§d音量與偏好設定", MODEL_PREFIX + (settings.muted() ? "btn_vol_muted" : "btn_vol_on"))
        ));
        boolean isAdmin = player.hasPermission(MusicCommand.PERM_ADMIN);
        if (isAdmin) {
            buttons.add(iconButton(icons, "§6管理員全服廣播", MODEL_PREFIX + "btn_broadcast_on"));
        }

        return support.sendSimpleFormWithIcons(
                player,
                "♪ 音樂播放器",
                "目前播放：" + now
                        + "\n個人佇列：" + sourceDesc
                        + "\n音量：" + (settings.muted() ? "靜音" : settings.volumePercent() + "%")
                        + "｜循環：" + settings.repeatMode().displayName(),
                buttons,
                idx -> {
                    if (idx == null) return;
                    support.playClickSound(player);
                    switch (idx) {
                        case 0 -> openCategoryPickerForm(player, module);
                        case 1 -> openPlaylistListForm(player, module);
                        case 2 -> openTrackList(player, module, true, null);
                        case 3 -> {
                            module.getCoordinator().prevPersonal(player);
                            openMusicForm(player);
                        }
                        case 4 -> {
                            module.getCoordinator().nextPersonal(player);
                            openMusicForm(player);
                        }
                        case 5 -> {
                            module.getCoordinator().stopPersonal(player);
                            openMusicForm(player);
                        }
                        case 6 -> openSettingsForm(player, module);
                        case 7 -> {
                            if (isAdmin) openBroadcastForm(player, module);
                        }
                    }
                },
                null
        );
    }

    private void openCategoryPickerForm(Player player, MusicModule module) {
        boolean icons = module.config().bedrockFormImagesEnabled();
        List<MusicModels.MusicTrack> visible = module.getLibrary().all().stream()
                .filter(t -> canViewTrack(player, t))
                .toList();
        List<String> cats = MusicCatalogSorter.extractSortedCategories(visible);
        List<BedrockFormSupport.SimpleButton> buttons = new ArrayList<>();
        buttons.add(iconButton(icons, "§a全部曲目（" + visible.size() + " 首｜依分類＋歌手排序）", MODEL_PREFIX + "tab_all"));
        for (String cat : cats) {
            long count = visible.stream()
                    .filter(t -> MusicCatalogSorter.effectiveCategory(t).equalsIgnoreCase(cat))
                    .count();
            buttons.add(iconButton(icons, "§b" + MusicCatalogSorter.categoryDisplayName(cat) + " §7（" + count + " 首）", MODEL_PREFIX + "tab_category"));
        }
        buttons.add(iconButton(icons, "返回", MODEL_PREFIX + "btn_back"));

        support.sendSimpleFormWithIcons(
                player,
                "選擇曲目分類",
                "依分類快速尋找歌曲（紅石曲目優先，同歌手整齊連排）：",
                buttons,
                idx -> {
                    if (idx == null) return;
                    support.playClickSound(player);
                    if (idx == 0) {
                        openTrackList(player, module, false, null);
                    } else if (idx <= cats.size()) {
                        openTrackList(player, module, false, cats.get(idx - 1));
                    } else {
                        openMusicForm(player);
                    }
                },
                null
        );
    }

    private void openPlaylistListForm(Player player, MusicModule module) {
        boolean icons = module.config().bedrockFormImagesEnabled();
        List<MusicModels.MusicPlaylist> playlists = getAccessiblePlaylists(player, module);
        List<BedrockFormSupport.SimpleButton> buttons = new ArrayList<>();
        for (MusicModels.MusicPlaylist pl : playlists) {
            int count = countPlayableTracks(player, module.getLibrary().tracksInPlaylist(pl.normalizedId()));
            String cover = (pl.iconModel() != null) ? pl.iconModel() : (MODEL_PREFIX + "cover_vinyl");
            buttons.add(iconButton(icons, "§6♪ " + stripColor(pl.title()) + " §7（" + count + " 首）", cover));
        }
        buttons.add(iconButton(icons, "返回", MODEL_PREFIX + "btn_back"));

        support.sendSimpleFormWithIcons(
                player,
                "精選歌單",
                playlists.isEmpty() ? "目前尚未設定任何可用歌單。" : "點選歌單進入播放：",
                buttons,
                idx -> {
                    if (idx == null) return;
                    support.playClickSound(player);
                    if (idx < playlists.size()) {
                        openPlaylistTracksForm(player, module, playlists.get(idx));
                    } else {
                        openMusicForm(player);
                    }
                },
                null
        );
    }

    private void openPlaylistTracksForm(Player player, MusicModule module, MusicModels.MusicPlaylist playlist) {
        boolean icons = module.config().bedrockFormImagesEnabled();
        List<MusicModels.MusicTrack> tracks = new ArrayList<>();
        for (MusicModels.MusicTrack t : module.getLibrary().tracksInPlaylist(playlist.normalizedId())) {
            if (canViewTrack(player, t)) {
                tracks.add(t);
            }
        }
        List<BedrockFormSupport.SimpleButton> buttons = new ArrayList<>();
        boolean hasControls = !tracks.isEmpty();
        if (hasControls) {
            buttons.add(iconButton(icons, "§a▶ 順序播放此歌單", MODEL_PREFIX + "btn_play_seq"));
            buttons.add(iconButton(icons, "§d✦ 隨機洗牌播放", MODEL_PREFIX + "btn_play_shuffle"));
        }
        var settings = module.getRepository().getSettings(player.getUniqueId());
        for (MusicModels.MusicTrack t : tracks) {
            boolean fav = settings.favorites().contains(t.normalizedId());
            String artistSuffix = (t.artist() != null && !t.artist().isBlank()) ? " §7- " + t.artist() : "";
            String trackIcon = (t.iconModel() != null)
                    ? t.iconModel()
                    : (MODEL_PREFIX + (fav ? "tab_favorites" : "cover_vinyl"));
            buttons.add(iconButton(icons, (fav ? "§e★ §f" : "§f") + stripColor(t.title()) + artistSuffix, trackIcon));
        }
        buttons.add(iconButton(icons, "返回歌單清單", MODEL_PREFIX + "btn_back"));

        String desc = (playlist.description() != null ? playlist.description() + "\n" : "")
                + "收錄曲目：" + tracks.size() + " 首（點擊任一曲立即從該曲連播）";

        support.sendSimpleFormWithIcons(
                player,
                stripColor(playlist.title()),
                tracks.isEmpty() ? "此歌單內目前沒有可播放的曲目。" : desc,
                buttons,
                idx -> {
                    if (idx == null) return;
                    support.playClickSound(player);
                    if (hasControls) {
                        if (idx == 0) {
                            module.getCoordinator().playPlaylist(player, playlist.normalizedId(), null, false);
                            openMusicForm(player);
                            return;
                        }
                        if (idx == 1) {
                            module.getCoordinator().playPlaylist(player, playlist.normalizedId(), null, true);
                            openMusicForm(player);
                            return;
                        }
                        int trackIdx = idx - 2;
                        if (trackIdx >= 0 && trackIdx < tracks.size()) {
                            module.getCoordinator().playPlaylist(player, playlist.normalizedId(), tracks.get(trackIdx).id(), false);
                            openMusicForm(player);
                            return;
                        }
                    }
                    openPlaylistListForm(player, module);
                },
                null
        );
    }

    private void openTrackList(Player player, MusicModule module, boolean favoritesOnly, @Nullable String categoryFilter) {
        boolean icons = module.config().bedrockFormImagesEnabled();
        var settings = module.getRepository().getSettings(player.getUniqueId());
        List<MusicModels.MusicTrack> rawTracks = new ArrayList<>();
        if (favoritesOnly) {
            for (String favId : settings.favorites()) {
                MusicModels.MusicTrack t = module.getLibrary().get(favId);
                if (t != null && canViewTrack(player, t)) {
                    rawTracks.add(t);
                }
            }
        } else {
            for (MusicModels.MusicTrack t : module.getLibrary().all()) {
                if (canViewTrack(player, t)
                        && (categoryFilter == null || MusicCatalogSorter.effectiveCategory(t).equalsIgnoreCase(categoryFilter))) {
                    rawTracks.add(t);
                }
            }
        }
        List<MusicModels.MusicTrack> tracks = MusicCatalogSorter.sortTracks(rawTracks, MusicCatalogSorter.SortMode.CATEGORY_ARTIST);

        List<BedrockFormSupport.SimpleButton> buttons = new ArrayList<>();
        boolean showFavPlayButtons = favoritesOnly && !tracks.isEmpty();
        if (showFavPlayButtons) {
            buttons.add(iconButton(icons, "§a▶ 順序連播我的收藏", MODEL_PREFIX + "btn_play_seq"));
            buttons.add(iconButton(icons, "§d✦ 隨機連播我的收藏", MODEL_PREFIX + "btn_play_shuffle"));
        }
        for (MusicModels.MusicTrack t : tracks) {
            String cleanTitle = stripColor(t.title());
            boolean fav = settings.favorites().contains(t.normalizedId());
            String artistSuffix = (t.artist() != null && !t.artist().isBlank()) ? " §7- " + t.artist() : "";
            String trackIcon = (t.iconModel() != null)
                    ? t.iconModel()
                    : (MODEL_PREFIX + (fav ? "tab_favorites" : "cover_vinyl"));
            buttons.add(iconButton(icons, (fav ? "§e★ §f" : "§f") + cleanTitle + artistSuffix, trackIcon));
        }
        buttons.add(iconButton(icons, favoritesOnly ? "返回" : "返回分類選擇", MODEL_PREFIX + "btn_back"));

        String formTitle = favoritesOnly
                ? "我的收藏"
                : (categoryFilter != null ? MusicCatalogSorter.categoryDisplayName(categoryFilter) : "全部曲目");

        support.sendSimpleFormWithIcons(
                player,
                formTitle,
                tracks.isEmpty() ? "目前沒有曲目。" : "點選曲目播放或加入收藏（共 " + tracks.size() + " 首）：",
                buttons,
                idx -> {
                    if (idx == null) return;
                    support.playClickSound(player);
                    int offset = showFavPlayButtons ? 2 : 0;
                    if (showFavPlayButtons && idx == 0) {
                        module.getCoordinator().playFavorites(player, null, false);
                        openMusicForm(player);
                        return;
                    }
                    if (showFavPlayButtons && idx == 1) {
                        module.getCoordinator().playFavorites(player, null, true);
                        openMusicForm(player);
                        return;
                    }
                    int trackIdx = idx - offset;
                    if (trackIdx >= 0 && trackIdx < tracks.size()) {
                        openTrackActionForm(player, module, tracks.get(trackIdx), favoritesOnly, categoryFilter);
                    } else if (favoritesOnly) {
                        openMusicForm(player);
                    } else {
                        openCategoryPickerForm(player, module);
                    }
                },
                null
        );
    }

    private void openTrackActionForm(
            Player player,
            MusicModule module,
            MusicModels.MusicTrack track,
            boolean returnToFavorites,
            @Nullable String returnCategory
    ) {
        boolean icons = module.config().bedrockFormImagesEnabled();
        var settings = module.getRepository().getSettings(player.getUniqueId());
        boolean fav = settings.favorites().contains(track.normalizedId());
        String cleanTitle = stripColor(track.title());
        List<BedrockFormSupport.SimpleButton> buttons = List.of(
                iconButton(icons, returnToFavorites ? "§a▶ 從此曲連播我的收藏" : "§a▶ 立即播放此曲", MODEL_PREFIX + "btn_play_seq"),
                iconButton(icons, fav ? "§c★ 從我的收藏移除" : "§e☆ 加入我的收藏", MODEL_PREFIX + (fav ? "btn_fav_mode_on" : "btn_fav_mode_off")),
                iconButton(icons, "返回清單", MODEL_PREFIX + "btn_back")
        );
        String catName = MusicCatalogSorter.categoryDisplayName(MusicCatalogSorter.effectiveCategory(track));
        String typeName = MusicCatalogSorter.typeDisplayName(track.type());
        support.sendSimpleFormWithIcons(
                player,
                cleanTitle,
                "分類：" + catName + "｜類型：" + typeName
                        + (track.artist() != null && !track.artist().isBlank() ? "\n歌手／作者：" + track.artist() : ""),
                buttons,
                idx -> {
                    if (idx == null) return;
                    support.playClickSound(player);
                    switch (idx) {
                        case 0 -> {
                            if (returnToFavorites) {
                                module.getCoordinator().playFavorites(player, track.id(), false);
                            } else {
                                module.getCoordinator().playPersonal(player, track.id(), returnCategory);
                            }
                            openMusicForm(player);
                        }
                        case 1 -> {
                            module.toggleFavorite(player, track.id());
                            openTrackActionForm(player, module, track, returnToFavorites, returnCategory);
                        }
                        default -> openTrackList(player, module, returnToFavorites, returnCategory);
                    }
                },
                null
        );
    }

    private void openSettingsForm(Player player, MusicModule module) {
        boolean icons = module.config().bedrockFormImagesEnabled();
        var s = module.getRepository().getSettings(player.getUniqueId());
        String repeatIcon = switch (s.repeatMode()) {
            case OFF -> MODEL_PREFIX + "btn_repeat_off";
            case REPEAT_ONE -> MODEL_PREFIX + "btn_repeat_one";
            case REPEAT_LIST -> MODEL_PREFIX + "btn_repeat_list";
        };
        List<BedrockFormSupport.SimpleButton> buttons = List.of(
                iconButton(icons, s.muted() ? "§a解除靜音" : "§c切換靜音", MODEL_PREFIX + (s.muted() ? "btn_vol_on" : "btn_vol_muted")),
                iconButton(icons, "音量 -10%（目前 " + s.volumePercent() + "%）", MODEL_PREFIX + "btn_vol_on"),
                iconButton(icons, "音量 +10%（目前 " + s.volumePercent() + "%）", MODEL_PREFIX + "btn_vol_on"),
                iconButton(icons, "循環模式：" + s.repeatMode().displayName(), repeatIcon),
                iconButton(icons, "區域 BGM：" + (s.contextEnabled() ? "開啟" : "關閉"), MODEL_PREFIX + (s.contextEnabled() ? "btn_context_on" : "btn_context_off")),
                iconButton(icons, "全服廣播：" + (s.broadcastEnabled() ? "接收" : "靜音"), MODEL_PREFIX + (s.broadcastEnabled() ? "btn_broadcast_on" : "btn_broadcast_off")),
                iconButton(icons, "返回", MODEL_PREFIX + "btn_back")
        );
        support.sendSimpleFormWithIcons(
                player,
                "音量與偏好設定",
                "調整你的個人音樂設定：",
                buttons,
                idx -> {
                    if (idx == null) return;
                    support.playClickSound(player);
                    var cur = module.getRepository().getSettings(player.getUniqueId());
                    switch (idx) {
                        case 0 -> {
                            module.getRepository().updateSettings(cur.withMuted(!cur.muted()));
                            module.getCoordinator().refreshPlayerVolume(player);
                            openSettingsForm(player, module);
                        }
                        case 1 -> {
                            int v = Math.max(0, cur.volumePercent() - 10);
                            module.getRepository().updateSettings(cur.withVolumePercent(v).withMuted(v == 0));
                            module.getCoordinator().refreshPlayerVolume(player);
                            openSettingsForm(player, module);
                        }
                        case 2 -> {
                            int v = Math.min(100, cur.volumePercent() + 10);
                            module.getRepository().updateSettings(cur.withVolumePercent(v).withMuted(false));
                            module.getCoordinator().refreshPlayerVolume(player);
                            openSettingsForm(player, module);
                        }
                        case 3 -> {
                            module.getRepository().updateSettings(cur.withRepeatMode(cur.repeatMode().next()));
                            module.getCoordinator().refreshPlayer(player, true);
                            openSettingsForm(player, module);
                        }
                        case 4 -> {
                            module.getRepository().updateSettings(cur.withContextEnabled(!cur.contextEnabled()));
                            module.getCoordinator().refreshPlayer(player, true);
                            openSettingsForm(player, module);
                        }
                        case 5 -> {
                            module.getRepository().updateSettings(cur.withBroadcastEnabled(!cur.broadcastEnabled()));
                            module.getCoordinator().refreshPlayer(player, true);
                            openSettingsForm(player, module);
                        }
                        default -> openMusicForm(player);
                    }
                },
                null
        );
    }

    private void openBroadcastForm(Player player, MusicModule module) {
        boolean icons = module.config().bedrockFormImagesEnabled();
        List<MusicModels.MusicTrack> tracks = MusicCatalogSorter.sortTracks(
                module.getLibrary().all(), MusicCatalogSorter.SortMode.CATEGORY_ARTIST);
        List<BedrockFormSupport.SimpleButton> buttons = new ArrayList<>();
        buttons.add(iconButton(icons, "§c停止全服廣播", MODEL_PREFIX + "btn_stop"));
        for (MusicModels.MusicTrack t : tracks) {
            String trackIcon = (t.iconModel() != null) ? t.iconModel() : (MODEL_PREFIX + "btn_broadcast_on");
            buttons.add(iconButton(icons, stripColor(t.title()), trackIcon));
        }
        buttons.add(iconButton(icons, "返回", MODEL_PREFIX + "btn_back"));

        support.sendSimpleFormWithIcons(
                player,
                "管理員全服廣播",
                "選擇要廣播給全服玩家的曲目：",
                buttons,
                idx -> {
                    if (idx == null) return;
                    support.playClickSound(player);
                    if (idx == 0) {
                        module.getCoordinator().setBroadcast(null);
                    } else if (idx <= tracks.size()) {
                        module.getCoordinator().setBroadcast(tracks.get(idx - 1).id());
                    }
                    openMusicForm(player);
                },
                null
        );
    }

    private List<MusicModels.MusicPlaylist> getAccessiblePlaylists(Player player, MusicModule module) {
        List<MusicModels.MusicPlaylist> raw = new ArrayList<>();
        for (MusicModels.MusicPlaylist pl : module.getLibrary().allPlaylists()) {
            if (pl.permission() == null || player.hasPermission(pl.permission())) {
                raw.add(pl);
            }
        }
        return MusicCatalogSorter.sortPlaylists(raw);
    }

    private boolean canViewTrack(Player player, MusicModels.MusicTrack track) {
        return track.permission() == null || track.permission().isBlank() || player.hasPermission(track.permission());
    }

    private int countPlayableTracks(Player player, List<MusicModels.MusicTrack> tracks) {
        int c = 0;
        for (MusicModels.MusicTrack t : tracks) {
            if (canViewTrack(player, t)) c++;
        }
        return c;
    }

    private static String stripColor(String raw) {
        if (raw == null) return "";
        return raw.replaceAll("[&§][0-9a-fk-orA-FK-OR]", "");
    }
}
