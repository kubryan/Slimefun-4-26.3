package com.kubryan.sfutilitybridge.music;

import org.bukkit.Material;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class MusicPlaybackCoordinatorTest {

    private static MusicLibrary sampleLibrary() {
        MusicLibrary lib = new MusicLibrary();
        lib.reload(Map.of(
                "personal_ogg", new MusicModels.MusicTrack("personal_ogg", "P", "", "disc",
                        MusicModels.TrackType.OGG_PACK, "sf:p", 60, 1f, 1f, "disc_cat", null, Material.NETHER_STAR, true),
                "world_bgm", new MusicModels.MusicTrack("world_bgm", "W", "", "chill",
                        MusicModels.TrackType.VANILLA, "music_disc.relic", 120, 1f, 1f, null, null, Material.MUSIC_DISC_RELIC, true),
                "event_bc", new MusicModels.MusicTrack("event_bc", "B", "", "event",
                        MusicModels.TrackType.VANILLA, "music_disc.pigstep", 120, 1f, 1f, null, null, Material.MUSIC_DISC_PIGSTEP, true),
                "disc_cat", new MusicModels.MusicTrack("disc_cat", "Cat", "", "chill",
                        MusicModels.TrackType.VANILLA, "music_disc.cat", 180, 1f, 1f, null, null, Material.MUSIC_DISC_CAT, true)
        ));
        return lib;
    }

    @Test
    void enforcesLayeredPriorityAndMuteFlags() {
        var lib = sampleLibrary();
        var uid = UUID.randomUUID();
        var defaults = MusicModels.PlayerMusicSettings.defaults(uid, MusicModels.NowPlayingMode.NONE);
        var ctx = new MusicModels.MusicContextMatch("world", "world:world", "world_bgm", true);

        // PERSONAL > CONTEXT > BROADCAST
        var p = MusicPlaybackCoordinator.resolveLayeredTrack(lib, defaults, "personal_ogg", ctx, "event_bc",
                t -> t.type() == MusicModels.TrackType.VANILLA);
        assertEquals(MusicModels.MusicLayer.PERSONAL, p.layer());
        assertEquals("disc_cat", p.effectiveTrack().id());
        assertTrue(p.fallbackUsed());

        // 無個人點歌 -> CONTEXT
        var c = MusicPlaybackCoordinator.resolveLayeredTrack(lib, defaults, null, ctx, "event_bc", t -> true);
        assertEquals(MusicModels.MusicLayer.CONTEXT, c.layer());
        assertEquals("world_bgm", c.effectiveTrack().id());

        // 關閉區域 BGM -> 退回 BROADCAST
        var b = MusicPlaybackCoordinator.resolveLayeredTrack(lib, defaults.withContextEnabled(false), null, ctx, "event_bc", t -> true);
        assertEquals(MusicModels.MusicLayer.BROADCAST, b.layer());
        assertEquals("event_bc", b.effectiveTrack().id());

        // 靜音 -> NONE
        var muted = MusicPlaybackCoordinator.resolveLayeredTrack(lib, defaults.withMuted(true), "personal_ogg", ctx, "event_bc", t -> true);
        assertFalse(muted.isPlaying());
    }

    @Test
    void evaluatesClientCompatibilityAndDebounce() {
        var ogg = new MusicModels.MusicTrack("o", "O", "", "misc", MusicModels.TrackType.OGG_PACK, "sf:o", 60, 1f, 1f, null, null, Material.PAPER, true);
        var nbs = new MusicModels.MusicTrack("n", "N", "", "misc", MusicModels.TrackType.NBS, "a.nbs", 60, 1f, 1f, null, null, Material.NOTE_BLOCK, true);
        var van = new MusicModels.MusicTrack("v", "V", "", "misc", MusicModels.TrackType.VANILLA, "music_disc.cat", 60, 1f, 1f, null, null, Material.MUSIC_DISC_CAT, true);

        assertTrue(MusicPlaybackCoordinator.isTrackPlayableForClient(van, true, false, false, false));
        assertFalse(MusicPlaybackCoordinator.isTrackPlayableForClient(ogg, false, false, false, false));
        assertTrue(MusicPlaybackCoordinator.isTrackPlayableForClient(ogg, false, true, false, false));
        assertFalse(MusicPlaybackCoordinator.isTrackPlayableForClient(ogg, true, true, false, false));
        assertTrue(MusicPlaybackCoordinator.isTrackPlayableForClient(ogg, true, false, true, false));
        assertFalse(MusicPlaybackCoordinator.isTrackPlayableForClient(nbs, false, true, true, false));
        assertTrue(MusicPlaybackCoordinator.isTrackPlayableForClient(nbs, false, false, false, true));

        assertFalse(MusicPlaybackCoordinator.isDebounceSatisfied(10_000L, 11_499L, 1500L));
        assertTrue(MusicPlaybackCoordinator.isDebounceSatisfied(10_000L, 11_500L, 1500L));
    }
}
