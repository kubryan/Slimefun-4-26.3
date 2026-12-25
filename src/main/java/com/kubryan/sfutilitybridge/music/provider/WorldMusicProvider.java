package com.kubryan.sfutilitybridge.music.provider;

import com.kubryan.sfutilitybridge.music.MusicConfig;
import com.kubryan.sfutilitybridge.music.MusicContextProvider;
import com.kubryan.sfutilitybridge.music.MusicModels;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.Nullable;

import java.util.function.Supplier;

/**
 * Phase 1 內建情境提供者：依世界名稱提供預設背景音樂（priority = 10）。
 */
public final class WorldMusicProvider implements MusicContextProvider {

    private final Supplier<MusicConfig> configSupplier;

    public WorldMusicProvider(Supplier<MusicConfig> configSupplier) {
        this.configSupplier = configSupplier;
    }

    @Override
    public String id() {
        return "world";
    }

    @Override
    public int priority() {
        return 10;
    }

    @Override
    public @Nullable MusicModels.MusicContextMatch match(Player player) {
        if (player == null || player.getWorld() == null) {
            return null;
        }
        MusicConfig cfg = configSupplier.get();
        if (cfg == null || cfg.worldTrackMap().isEmpty()) {
            return null;
        }
        String worldName = player.getWorld().getName();
        String trackId = cfg.worldTrackMap().get(worldName);
        if (trackId == null || trackId.isBlank()) {
            trackId = cfg.worldTrackMap().get("default");
        }
        if (trackId == null || trackId.isBlank()) {
            return null;
        }
        return new MusicModels.MusicContextMatch(id(), "world:" + worldName, trackId, true);
    }
}
