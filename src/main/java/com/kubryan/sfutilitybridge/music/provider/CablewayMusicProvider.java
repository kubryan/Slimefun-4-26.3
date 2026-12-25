package com.kubryan.sfutilitybridge.music.provider;

import com.kubryan.sfutilitybridge.cableway.CablewayManager;
import com.kubryan.sfutilitybridge.cableway.CablewayModels.CablewayLine;
import com.kubryan.sfutilitybridge.music.MusicContextProvider;
import com.kubryan.sfutilitybridge.music.MusicModels;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.Nullable;

/**
 * 空中纜車觀光背景音樂提供者（priority = 300，高於領地音樂 200 與情境音樂）：
 * 玩家搭乘已設定觀光 BGM 的纜車路線時自動切換播放，抵達下車瞬間自動交還原本的領地／環境 BGM。
 */
public final class CablewayMusicProvider implements MusicContextProvider {

    private final @Nullable CablewayManager cablewayManager;

    public CablewayMusicProvider(@Nullable CablewayManager cablewayManager) {
        this.cablewayManager = cablewayManager;
    }

    @Override
    public String id() {
        return "cableway";
    }

    @Override
    public int priority() {
        return 300;
    }

    @Override
    public @Nullable MusicModels.MusicContextMatch match(Player player) {
        if (player == null || cablewayManager == null || !cablewayManager.isFeatureEnabled()) {
            return null;
        }
        CablewayLine line = cablewayManager.getRidingLine(player);
        if (line == null) {
            return null;
        }
        String trackId = line.bgmTrackId();
        if (trackId == null || trackId.isBlank()) {
            return null;
        }
        return new MusicModels.MusicContextMatch(id(), "cableway:" + line.lineId(), trackId, true);
    }
}
