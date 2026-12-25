package com.kubryan.sfutilitybridge.music;

import org.bukkit.Material;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 驗證音樂系統大檢查修復之純邏輯：pitch 時長計算與 OGG fallback 降級曲目播完歸屬判斷。
 */
class MusicAuditLogicTest {

    @Test
    void effectiveDurationAccountsForPitch() {
        assertEquals(100_000L, SoundTrackEngine.computeEffectiveDurationMs(100, 1.0f));
        assertEquals(200_000L, SoundTrackEngine.computeEffectiveDurationMs(100, 0.5f));
        assertEquals(50_000L, SoundTrackEngine.computeEffectiveDurationMs(100, 2.0f));
        assertEquals(-1L, SoundTrackEngine.computeEffectiveDurationMs(0, 1.0f));
    }

    @Test
    void finishedFallbackTrackStillRecognizedAsPersonalLayer() {
        MusicModels.MusicTrack requestedOgg = new MusicModels.MusicTrack(
                "custom_theme", "自訂主題", "SFU", "general",
                MusicModels.TrackType.OGG_PACK, "sfu:music.custom",
                120, 1.0f, 1.0f, "disc_otherside", null, Material.MUSIC_DISC_OTHERSIDE, false
        );
        MusicModels.MusicTrack fallbackDisc = new MusicModels.MusicTrack(
                "disc_otherside", "Otherside", "Lena Raine", "general",
                MusicModels.TrackType.VANILLA, "music_disc.otherside",
                195, 1.0f, 1.0f, null, null, Material.MUSIC_DISC_OTHERSIDE, false
        );

        MusicModels.ResolvedPlayback activePersonalFallback = new MusicModels.ResolvedPlayback(
                MusicModels.MusicLayer.PERSONAL,
                requestedOgg,
                fallbackDisc,
                true,
                false,
                null
        );

        // 即使 finishedTrackId 是降級後的 disc_otherside（非 personalTrackId=custom_theme），也必須辨識為個人曲目
        assertTrue(MusicPlaybackCoordinator.isFinishedTrackPersonal("custom_theme", activePersonalFallback, "disc_otherside"));
        assertTrue(MusicPlaybackCoordinator.isFinishedTrackPersonal("custom_theme", activePersonalFallback, "custom_theme"));

        // 情境層或廣播層曲目不應誤判為個人曲目
        MusicModels.ResolvedPlayback activeContext = new MusicModels.ResolvedPlayback(
                MusicModels.MusicLayer.CONTEXT,
                fallbackDisc,
                fallbackDisc,
                false,
                true,
                "land:1"
        );
        assertFalse(MusicPlaybackCoordinator.isFinishedTrackPersonal("custom_theme", activeContext, "disc_otherside"));
    }
}
