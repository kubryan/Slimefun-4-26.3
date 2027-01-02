package com.kubryan.sfutilitybridge.music.provider;

import com.kubryan.sfutilitybridge.elevator.ElevatorManager;
import com.kubryan.sfutilitybridge.elevator.ElevatorModels.ElevatorShaft;
import com.kubryan.sfutilitybridge.elevator.ElevatorMotionMath;
import com.kubryan.sfutilitybridge.music.MusicContextProvider;
import com.kubryan.sfutilitybridge.music.MusicModels;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.Nullable;

/**
 * 平滑實體電梯背景輕音樂提供者（預設 {@code priority = 290}：纜車 300 > 電梯 290 > 留聲機 250 > 領地 200）。
 * <p>
 * 僅在該部電梯啟用音樂、設定有效歌單／單曲、且本次搭乘行程距離達門檻（預設 20 格）時觸發，
 * 避免短程上下 1～2 層頻繁打斷領地環境 BGM。
 */
public final class ElevatorMusicProvider implements MusicContextProvider {

    private final @Nullable ElevatorManager elevatorManager;

    public ElevatorMusicProvider(@Nullable ElevatorManager elevatorManager) {
        this.elevatorManager = elevatorManager;
    }

    @Override
    public String id() {
        return "elevator";
    }

    @Override
    public int priority() {
        return (elevatorManager != null) ? elevatorManager.getMusicPriority() : 290;
    }

    @Override
    public @Nullable MusicModels.MusicContextMatch match(Player player) {
        if (player == null || elevatorManager == null || !elevatorManager.isFeatureEnabled()) {
            return null;
        }
        ElevatorShaft shaft = elevatorManager.getRidingShaft(player);
        if (shaft == null) {
            return null;
        }
        return resolveMatch(
                shaft.shaftId().toString(),
                shaft.isMusicEnabled(),
                shaft.musicPlaylist(),
                shaft.runtime().tripMusicTravelBlocks(),
                shaft.musicMinBlocks()
        );
    }

    public static @Nullable MusicModels.MusicContextMatch resolveMatch(
            String shaftId,
            boolean musicEnabled,
            @Nullable String playlistOrTrack,
            double travelBlocks,
            int minBlocks
    ) {
        if (!ElevatorMotionMath.shouldTriggerElevatorMusic(musicEnabled, playlistOrTrack, travelBlocks, minBlocks)) {
            return null;
        }
        return new MusicModels.MusicContextMatch(
                "elevator",
                "elevator:" + shaftId,
                playlistOrTrack.trim(),
                true
        );
    }
}
