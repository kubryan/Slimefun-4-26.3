package com.kubryan.sfutilitybridge.music.provider;

import com.kubryan.sfutilitybridge.cableway.CablewayManager;
import com.kubryan.sfutilitybridge.cableway.CablewayModels.CablewayLine;
import com.kubryan.sfutilitybridge.music.MusicConfig;
import com.kubryan.sfutilitybridge.music.MusicContextProvider;
import com.kubryan.sfutilitybridge.music.MusicModels;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.Nullable;

import java.util.function.Supplier;

/**
 * 空中纜車觀光背景音樂提供者（{@code priority = 300}，高於傢俱留聲機 250 與領地音樂 200）：
 * 玩家搭乘纜車時，優先播放該路線自訂 BGM（支援單曲或 {@code playlist:<id>}），
 * 若路線未自訂則自動退回 {@code music.contexts.cableway-default} 全域預設觀光 BGM。
 */
public final class CablewayMusicProvider implements MusicContextProvider {

    private final @Nullable CablewayManager cablewayManager;
    private final @Nullable Supplier<MusicConfig> configSupplier;

    public CablewayMusicProvider(@Nullable CablewayManager cablewayManager) {
        this(cablewayManager, null);
    }

    public CablewayMusicProvider(@Nullable CablewayManager cablewayManager, @Nullable Supplier<MusicConfig> configSupplier) {
        this.cablewayManager = cablewayManager;
        this.configSupplier = configSupplier;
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
        String defaultTrack = null;
        if (configSupplier != null) {
            MusicConfig cfg = configSupplier.get();
            if (cfg != null) {
                defaultTrack = cfg.cablewayDefaultTrack();
            }
        }
        return resolveLineMatch(String.valueOf(line.lineId()), line.bgmTrackId(), defaultTrack);
    }

    public static @Nullable MusicModels.MusicContextMatch resolveLineMatch(
            String lineId,
            @Nullable String lineTrackId,
            @Nullable String defaultTrackId
    ) {
        if (lineTrackId != null && !lineTrackId.isBlank()) {
            return new MusicModels.MusicContextMatch("cableway", "cableway:" + lineId, lineTrackId.trim(), true);
        }
        if (defaultTrackId != null && !defaultTrackId.isBlank()) {
            return new MusicModels.MusicContextMatch("cableway", "cableway:default", defaultTrackId.trim(), true);
        }
        return null;
    }
}
