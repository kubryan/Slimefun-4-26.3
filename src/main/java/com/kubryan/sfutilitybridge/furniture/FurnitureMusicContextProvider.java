package com.kubryan.sfutilitybridge.furniture;

import com.kubryan.sfutilitybridge.music.MusicContextProvider;
import com.kubryan.sfutilitybridge.music.MusicModels;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.Nullable;

/**
 * 復古留聲機／音樂盒區域音樂情境提供者：
 * 掛載於 {@code MusicModule}（優先級 {@code 250}，高於領地 {@code 200}、低於空中纜車 {@code 300}），
 * 自動繼承玩家靜音、音量、客戶端降級與離開半徑切回下層 BGM 機制。
 */
public final class FurnitureMusicContextProvider implements MusicContextProvider {

    public static final int PRIORITY = 250;

    private final FurnitureManager furnitureManager;

    public FurnitureMusicContextProvider(FurnitureManager furnitureManager) {
        this.furnitureManager = furnitureManager;
    }

    @Override
    public String id() {
        return "furniture_gramophone";
    }

    @Override
    public int priority() {
        return PRIORITY;
    }

    @Override
    public @Nullable MusicModels.MusicContextMatch match(Player player) {
        if (player == null || !player.isOnline() || !furnitureManager.isEnabled()) {
            return null;
        }
        Location loc = player.getLocation();
        if (loc.getWorld() == null) {
            return null;
        }
        FurnitureInstance nearest = furnitureManager.findNearestActiveGramophone(loc);
        if (nearest == null || nearest.musicTrackId() == null || nearest.musicTrackId().isBlank()) {
            return null;
        }
        return new MusicModels.MusicContextMatch(
                "furniture",
                "furniture:" + nearest.instanceId(),
                nearest.musicTrackId(),
                true
        );
    }
}
