package com.kubryan.sfutilitybridge.music;

import org.bukkit.entity.Player;

/**
 * 統一音樂播放引擎介面（由 {@link SoundTrackEngine} 與 {@link NbsPlaybackEngine} 實作）。
 */
public interface MusicEngine {

    boolean supports(MusicModels.MusicTrack track);

    void start(Player player, MusicModels.MusicTrack track, float volumeMultiplier, boolean loop);

    void updateVolume(Player player, float volumeMultiplier);

    default void setLoop(Player player, boolean loop) {}

    void stop(Player player);

    boolean isRunning(Player player);

    void shutdown();
}
