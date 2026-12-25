package com.kubryan.sfutilitybridge.bedrock;

import com.kubryan.sfutilitybridge.music.MusicCommand;
import com.kubryan.sfutilitybridge.music.MusicModels;
import com.kubryan.sfutilitybridge.music.MusicModule;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;

/**
 * 基岩版（Geyser / Floodgate）音樂播放器原生表單。
 */
final class BedrockMusicForms {

    private final BedrockFormSupport support;

    BedrockMusicForms(BedrockFormSupport support) {
        this.support = support;
    }

    boolean openMusicForm(Player player) {
        MusicModule module = support.getPlugin().getMusicModule();
        if (module == null || !module.isEnabled() || !support.isAvailableFor(player)) {
            return false;
        }
        var settings = module.getRepository().getSettings(player.getUniqueId());
        var pb = module.getCoordinator().getActivePlayback(player.getUniqueId());
        String now = pb.isPlaying()
                ? pb.effectiveTrack().title().replaceAll("[&§][0-9a-fk-orA-FK-OR]", "") + "（" + pb.layer().displayName() + "）"
                : "無播放中";

        List<String> buttons = new ArrayList<>(List.of(
                "§a瀏覽曲庫／點歌",
                "§e我的收藏（" + settings.favorites().size() + "）",
                "§b下一首",
                "§c停止個人播放",
                "§d音量與偏好設定"
        ));
        boolean isAdmin = player.hasPermission(MusicCommand.PERM_ADMIN);
        if (isAdmin) {
            buttons.add("§6管理員全服廣播");
        }

        return support.sendSimpleForm(
                player,
                "♪ 音樂播放器",
                "目前播放：" + now + "\n音量：" + (settings.muted() ? "靜音" : settings.volumePercent() + "%")
                        + "｜循環：" + settings.repeatMode().displayName(),
                buttons,
                idx -> {
                    if (idx == null) return;
                    support.playClickSound(player);
                    switch (idx) {
                        case 0 -> openTrackList(player, module, false);
                        case 1 -> openTrackList(player, module, true);
                        case 2 -> {
                            module.getCoordinator().nextPersonal(player);
                            openMusicForm(player);
                        }
                        case 3 -> {
                            module.getCoordinator().stopPersonal(player);
                            openMusicForm(player);
                        }
                        case 4 -> openSettingsForm(player, module);
                        case 5 -> {
                            if (isAdmin) openBroadcastForm(player, module);
                        }
                    }
                },
                null
        );
    }

    private void openTrackList(Player player, MusicModule module, boolean favoritesOnly) {
        var settings = module.getRepository().getSettings(player.getUniqueId());
        List<MusicModels.MusicTrack> tracks = favoritesOnly
                ? module.getLibrary().all().stream().filter(t -> settings.favorites().contains(t.normalizedId())).toList()
                : new ArrayList<>(module.getLibrary().all());
        List<String> buttons = new ArrayList<>();
        for (MusicModels.MusicTrack t : tracks) {
            String cleanTitle = t.title().replaceAll("[&§][0-9a-fk-orA-FK-OR]", "");
            boolean fav = settings.favorites().contains(t.normalizedId());
            buttons.add((fav ? "★ " : "") + cleanTitle);
        }
        buttons.add("返回");

        support.sendSimpleForm(
                player,
                favoritesOnly ? "我的收藏" : "曲庫清單",
                tracks.isEmpty() ? "目前沒有曲目。" : "點選曲目即可立即播放：",
                buttons,
                idx -> {
                    if (idx == null) return;
                    support.playClickSound(player);
                    if (idx < tracks.size()) {
                        module.getCoordinator().playPersonal(player, tracks.get(idx).id(), null);
                    }
                    openMusicForm(player);
                },
                null
        );
    }

    private void openSettingsForm(Player player, MusicModule module) {
        var s = module.getRepository().getSettings(player.getUniqueId());
        List<String> buttons = List.of(
                s.muted() ? "§a解除靜音" : "§c切換靜音",
                "音量 -10%（目前 " + s.volumePercent() + "%）",
                "音量 +10%（目前 " + s.volumePercent() + "%）",
                "循環模式：" + s.repeatMode().displayName(),
                "區域 BGM：" + (s.contextEnabled() ? "開啟" : "關閉"),
                "全服廣播：" + (s.broadcastEnabled() ? "接收" : "靜音"),
                "返回"
        );
        support.sendSimpleForm(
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
        List<MusicModels.MusicTrack> tracks = new ArrayList<>(module.getLibrary().all());
        List<String> buttons = new ArrayList<>();
        buttons.add("§c停止全服廣播");
        for (MusicModels.MusicTrack t : tracks) {
            buttons.add(t.title().replaceAll("[&§][0-9a-fk-orA-FK-OR]", ""));
        }
        buttons.add("返回");

        support.sendSimpleForm(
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
}
