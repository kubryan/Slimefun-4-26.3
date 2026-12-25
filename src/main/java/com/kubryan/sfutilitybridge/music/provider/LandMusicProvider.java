package com.kubryan.sfutilitybridge.music.provider;

import com.kubryan.sfutilitybridge.land.Claim;
import com.kubryan.sfutilitybridge.land.ClaimManager;
import com.kubryan.sfutilitybridge.music.MusicContextProvider;
import com.kubryan.sfutilitybridge.music.MusicModels;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.Nullable;

/**
 * Phase 2 情境提供者：依玩家所在領地的自訂背景音樂提供 BGM（priority = 200，高於 World=10）。
 */
public final class LandMusicProvider implements MusicContextProvider {

    private final @Nullable ClaimManager claimManager;

    public LandMusicProvider(@Nullable ClaimManager claimManager) {
        this.claimManager = claimManager;
    }

    @Override
    public String id() {
        return "land";
    }

    @Override
    public int priority() {
        return 200;
    }

    @Override
    public @Nullable MusicModels.MusicContextMatch match(Player player) {
        if (player == null || claimManager == null || !claimManager.settings().isEnabled()) {
            return null;
        }
        Claim claim = claimManager.getClaimAt(player.getLocation());
        if (claim == null) {
            return null;
        }
        String trackId = claim.musicTrackId();
        if (trackId == null || trackId.isBlank()) {
            return null;
        }
        return new MusicModels.MusicContextMatch(id(), "land:" + claim.id(), trackId, true);
    }
}
