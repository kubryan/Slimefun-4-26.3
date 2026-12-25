package com.kubryan.sfutilitybridge.music;

import org.bukkit.Material;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class MusicLibraryTest {

    private static MusicModels.MusicTrack track(String id, String cat, MusicModels.TrackType type, String fb) {
        return new MusicModels.MusicTrack(id, id, "artist", cat, type, "src:" + id, 100, 1f, 1f, fb, null, Material.MUSIC_DISC_CAT, true);
    }

    @Test
    void resolvesFallbackChainAndDetectsCycles() {
        MusicLibrary lib = new MusicLibrary();
        Map<String, MusicModels.MusicTrack> map = new LinkedHashMap<>();
        map.put("ogg_a", track("ogg_a", "boss", MusicModels.TrackType.OGG_PACK, "nbs_b"));
        map.put("nbs_b", track("nbs_b", "boss", MusicModels.TrackType.NBS, "disc_c"));
        map.put("disc_c", track("disc_c", "disc", MusicModels.TrackType.VANILLA, null));
        map.put("loop_1", track("loop_1", "misc", MusicModels.TrackType.OGG_PACK, "loop_2"));
        map.put("loop_2", track("loop_2", "misc", MusicModels.TrackType.OGG_PACK, "loop_1"));
        lib.reload(map);

        var res = lib.resolvePlayable("ogg_a", t -> t.type() == MusicModels.TrackType.VANILLA);
        assertNotNull(res.track());
        assertEquals("disc_c", res.track().id());
        assertTrue(res.fallbackUsed());

        var loopRes = lib.resolvePlayable("loop_1", t -> false);
        assertNull(loopRes.track());
        assertTrue(loopRes.fallbackUsed());

        var warnings = lib.validateFallbacks();
        assertFalse(warnings.isEmpty());
        assertTrue(warnings.stream().anyMatch(w -> w.contains("循環引用")));
    }

    @Test
    void cyclesNextAndPrevByCategory() {
        MusicLibrary lib = new MusicLibrary();
        Map<String, MusicModels.MusicTrack> map = new LinkedHashMap<>();
        map.put("a", track("a", "chill", MusicModels.TrackType.VANILLA, null));
        map.put("b", track("b", "chill", MusicModels.TrackType.VANILLA, null));
        map.put("c", track("c", "boss", MusicModels.TrackType.VANILLA, null));
        lib.reload(map);

        assertEquals("b", lib.nextTrack("a", "chill").id());
        assertEquals("a", lib.nextTrack("b", "chill").id());
        assertEquals("b", lib.prevTrack("a", "chill").id());
        assertEquals("c", lib.nextTrack("b", null).id());
    }
}
