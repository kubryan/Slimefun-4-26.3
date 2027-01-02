package com.kubryan.sfutilitybridge.music;

import org.bukkit.Material;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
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

    @Test
    void filtersInvalidPlaylistTracksDeduplicatesAndValidates() {
        MusicLibrary lib = new MusicLibrary();
        Map<String, MusicModels.MusicTrack> tracks = new LinkedHashMap<>();
        tracks.put("t1", track("t1", "cpop", MusicModels.TrackType.NBS, null));
        tracks.put("t2", track("t2", "cpop", MusicModels.TrackType.NBS, null));

        Map<String, MusicModels.MusicPlaylist> playlists = new LinkedHashMap<>();
        playlists.put("jay", new MusicModels.MusicPlaylist(
                "jay", "&e周杰倫精選", "desc", Material.JUKEBOX, null, null, false,
                List.of("T1", "missing_song", "t1", " t2 ")
        ));
        playlists.put("empty_pl", new MusicModels.MusicPlaylist(
                "empty_pl", "空歌單", null, Material.JUKEBOX, null, null, false,
                List.of("non_existent")
        ));

        lib.reload(tracks, playlists);

        var jayTracks = lib.tracksInPlaylist("jay");
        assertEquals(2, jayTracks.size());
        assertEquals("t1", jayTracks.get(0).id());
        assertEquals("t2", jayTracks.get(1).id());

        assertTrue(lib.tracksInPlaylist("empty_pl").isEmpty());
        assertTrue(lib.isValidTarget("playlist:jay"));
        assertFalse(lib.isValidTarget("playlist:empty_pl"));
        assertTrue(lib.isValidTarget("t1"));

        var targets = lib.allSelectableTargets();
        assertEquals(List.of("playlist:jay", "t1", "t2"), targets);
        assertTrue(lib.describeTarget("playlist:jay").contains("歌單"));

        var warnings = lib.validatePlaylists();
        assertTrue(warnings.stream().anyMatch(w -> w.contains("missing_song")));
        assertTrue(warnings.stream().anyMatch(w -> w.contains("empty_pl") && w.contains("沒有任何有效曲目")));

        // 舊單參數 reload(tracks) 向後相容並清空歌單
        lib.reload(tracks);
        assertTrue(lib.allPlaylists().isEmpty());
    }

    @Test
    void sortsTracksWithRedstoneFirstCategoryGroupingAndPlaylistsPriority() {
        var vanillaChill = new MusicModels.MusicTrack("disc_cat", "&bCat", "C418", "chill",
                MusicModels.TrackType.VANILLA, "music_disc.cat", 185, 1f, 1f, null, null, Material.MUSIC_DISC_CAT, true);
        var jay1 = new MusicModels.MusicTrack("jay_qingtian", "&e晴天", "周杰倫", "cpop",
                MusicModels.TrackType.NBS, "jay_qingtian.nbs", 200, 1f, 1f, null, null, Material.SUNFLOWER, true);
        var jj1 = new MusicModels.MusicTrack("yt_caocao", "&c曹操", "林俊傑", "cpop",
                MusicModels.TrackType.NBS, "yt_caocao.nbs", 240, 1f, 1f, null, null, Material.IRON_SWORD, true);
        var jay2 = new MusicModels.MusicTrack("jay_yequ", "&5夜曲", "周杰倫", "cpop",
                MusicModels.TrackType.NBS, "jay_yequ.nbs", 224, 1f, 1f, null, null, Material.SOUL_LANTERN, true);
        var eastern = new MusicModels.MusicTrack("nbs_liyue", "&6璃月山河", "Genshin", "eastern",
                MusicModels.TrackType.NBS, "liyue.nbs", 180, 1f, 1f, null, null, Material.BAMBOO, true);

        var sorted = MusicCatalogSorter.sortTracks(
                List.of(vanillaChill, eastern, jj1, jay2, jay1),
                MusicCatalogSorter.SortMode.CATEGORY_ARTIST
        );
        // 周杰倫兩首集中在前、接林俊傑、再接東方古風，原版唱片排最後
        assertEquals("周杰倫", sorted.get(0).artist());
        assertEquals("周杰倫", sorted.get(1).artist());
        assertEquals("林俊傑", sorted.get(2).artist());
        assertEquals("nbs_liyue", sorted.get(3).id());
        assertEquals("disc_cat", sorted.get(4).id());
        assertEquals("disc", MusicCatalogSorter.effectiveCategory(vanillaChill));
        assertEquals("華語流行", MusicCatalogSorter.categoryDisplayName("cpop"));
        assertEquals("紅石音符盒", MusicCatalogSorter.typeDisplayName(MusicModels.TrackType.NBS));

        // 歌單排序：yt_favorites -> jaychou -> 其他主題 -> vanilla_classics 排最後
        var plVanilla = new MusicModels.MusicPlaylist("vanilla_classics", "原版", null, Material.JUKEBOX, null, null, false, List.of("disc_cat"));
        var plEastern = new MusicModels.MusicPlaylist("eastern", "東方", null, Material.JUKEBOX, null, null, true, List.of("nbs_liyue"));
        var plJay = new MusicModels.MusicPlaylist("jaychou", "周杰倫", null, Material.JUKEBOX, null, null, false, List.of("jay_qingtian"));
        var plYt = new MusicModels.MusicPlaylist("yt_favorites", "YT 精選", null, Material.JUKEBOX, null, null, false, List.of("jay_qingtian"));

        var sortedPls = MusicCatalogSorter.sortPlaylists(List.of(plVanilla, plEastern, plJay, plYt));
        assertEquals(List.of("yt_favorites", "jaychou", "eastern", "vanilla_classics"),
                sortedPls.stream().map(MusicModels.MusicPlaylist::id).toList());
    }
}
