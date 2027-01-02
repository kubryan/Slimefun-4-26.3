package com.kubryan.sfutilitybridge.music;

import org.bukkit.Material;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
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

    @Test
    void decision1AOffPlaysSinglePassAndRepeatListWraps() {
        assertEquals("播完即停（單輪）", MusicModels.RepeatMode.OFF.displayName());

        var queue = MusicPlaybackCoordinator.createQueueSnapshot(
                MusicModels.PlaybackSourceType.PLAYLIST, "jaychou",
                List.of("jay_1", "jay_2"), null, false, new Random(42)
        );
        assertEquals(0, queue.currentIndex());
        assertTrue(queue.hasSnapshot());

        // OFF (wrap = false)：第 1 首播完自動接第 2 首
        var step1 = MusicPlaybackCoordinator.advanceQueue(queue, +1, false, id -> true);
        assertTrue(step1.found());
        assertEquals("jay_2", step1.nextTrackId());
        assertEquals(1, step1.nextIndex());

        // 第 2 首播完抵達結尾（reachedEnd = true）
        var qAtEnd = new MusicModels.PlaybackQueue(queue.sourceType(), queue.sourceId(), queue.trackIds(), 1, false);
        var step2Off = MusicPlaybackCoordinator.advanceQueue(qAtEnd, +1, false, id -> true);
        assertFalse(step2Off.found());
        assertTrue(step2Off.reachedEnd());

        // REPEAT_LIST (wrap = true)：第 2 首播完自動繞回 index 0
        var step2Loop = MusicPlaybackCoordinator.advanceQueue(qAtEnd, +1, true, id -> true);
        assertTrue(step2Loop.found());
        assertEquals("jay_1", step2Loop.nextTrackId());
        assertEquals(0, step2Loop.nextIndex());
    }

    @Test
    void decision2AShuffleSnapshotNoDuplicatesAndExactBacktrack() {
        List<String> input = List.of("a", "b", "c", "d", "e");
        var queue = MusicPlaybackCoordinator.createQueueSnapshot(
                MusicModels.PlaybackSourceType.PLAYLIST, "mix", input, "c", true, new Random(12345)
        );
        assertEquals(5, queue.trackIds().size());
        assertEquals(Set.copyOf(input), new HashSet<>(queue.trackIds()));
        // 指定 startTrackId = "c" 時必固定在 index 0
        assertEquals("c", queue.trackIds().get(0));
        assertEquals(0, queue.currentIndex());

        // next 後再 prev 精準回到前一首
        var next = MusicPlaybackCoordinator.advanceQueue(queue, +1, true, id -> true);
        assertTrue(next.found());
        assertEquals(1, next.nextIndex());
        var atOne = new MusicModels.PlaybackQueue(queue.sourceType(), queue.sourceId(), queue.trackIds(), next.nextIndex(), true);
        var back = MusicPlaybackCoordinator.advanceQueue(atOne, -1, true, id -> true);
        assertTrue(back.found());
        assertEquals(0, back.nextIndex());
        assertEquals("c", back.nextTrackId());
    }

    @Test
    void guardrailsPreventInfiniteLoopHandleRaceAndEdgeSizes() {
        // QA 護欄 1：全曲不可播時於 size 上限停止，不遞迴不卡死
        var qAllBad = new MusicModels.PlaybackQueue(
                MusicModels.PlaybackSourceType.PLAYLIST, "bad", List.of("x1", "x2", "x3"), 0, false
        );
        var resBad = MusicPlaybackCoordinator.advanceQueue(qAllBad, +1, true, id -> false);
        assertFalse(resBad.found());
        assertFalse(resBad.reachedEnd());

        // QA 護欄 2：競態序號驗證
        assertTrue(MusicPlaybackCoordinator.isRequestSeqCurrent(5L, 5L));
        assertFalse(MusicPlaybackCoordinator.isRequestSeqCurrent(4L, 5L));
        assertFalse(MusicPlaybackCoordinator.isRequestSeqCurrent(5L, null));

        // QA 護欄 3：單曲與空歌單邊界
        var single = MusicPlaybackCoordinator.createQueueSnapshot(
                MusicModels.PlaybackSourceType.PLAYLIST, "one", List.of("only"), null, true, new Random(1)
        );
        var singleNext = MusicPlaybackCoordinator.advanceQueue(single, +1, true, id -> true);
        assertTrue(singleNext.found());
        assertEquals("only", singleNext.nextTrackId());
        var singlePrev = MusicPlaybackCoordinator.advanceQueue(single, -1, true, id -> true);
        assertTrue(singlePrev.found());
        assertEquals("only", singlePrev.nextTrackId());

        var empty = MusicPlaybackCoordinator.createQueueSnapshot(
                MusicModels.PlaybackSourceType.PLAYLIST, "empty", List.of(), null, false, new Random(1)
        );
        assertFalse(empty.hasSnapshot());
        assertFalse(MusicPlaybackCoordinator.advanceQueue(empty, +1, true, id -> true).found());

        // QA 護欄 5：28 格分頁邊界
        assertEquals(1, MusicMenu.computeTotalPages(0, MusicMenu.PAGE_SIZE));
        assertEquals(1, MusicMenu.computeTotalPages(28, MusicMenu.PAGE_SIZE));
        assertEquals(2, MusicMenu.computeTotalPages(29, MusicMenu.PAGE_SIZE));
        assertEquals(2, MusicMenu.computeTotalPages(56, MusicMenu.PAGE_SIZE));
        assertEquals(3, MusicMenu.computeTotalPages(57, MusicMenu.PAGE_SIZE));
        assertEquals(0, MusicMenu.clampPage(-3, 2));
        assertEquals(1, MusicMenu.clampPage(9, 2));
    }

    @Test
    void guardrail4HandlesMidPlaybackUnfavoriteAndReloadRemovingPlaylist() {
        MusicLibrary lib = sampleLibrary();
        var uid = UUID.randomUUID();
        var settings = MusicModels.PlayerMusicSettings.defaults(uid, MusicModels.NowPlayingMode.NONE)
                .withFavorites(Set.of("world_bgm", "event_bc", "disc_cat"));

        // 1. 播放 FAVORITES 佇列途中，玩家取消收藏 event_bc（或該曲從曲庫消失）
        var favQueue = MusicPlaybackCoordinator.createQueueSnapshot(
                MusicModels.PlaybackSourceType.FAVORITES,
                null,
                List.of("world_bgm", "event_bc", "disc_cat"),
                "world_bgm",
                false,
                new Random(7)
        );
        Set<String> remainingFavorites = Set.of("world_bgm", "disc_cat");
        var nextAfterUnfav = MusicPlaybackCoordinator.advanceQueue(
                favQueue, +1, false, id -> lib.get(id) != null && remainingFavorites.contains(id)
        );
        assertTrue(nextAfterUnfav.found());
        assertEquals("disc_cat", nextAfterUnfav.nextTrackId());
        assertEquals(2, nextAfterUnfav.nextIndex());

        // 2. 模擬 /music reload 刪除原本的歌單與所有曲目，確認平滑安全停止且不丟例外
        var plQueue = MusicPlaybackCoordinator.createQueueSnapshot(
                MusicModels.PlaybackSourceType.PLAYLIST,
                "deleted_playlist",
                List.of("world_bgm", "event_bc"),
                null,
                false,
                new Random(9)
        );
        lib.reload(Map.of(), Map.of());
        assertNull(lib.getPlaylist("deleted_playlist"));
        var afterReloadAdvance = MusicPlaybackCoordinator.advanceQueue(
                plQueue, +1, true, id -> lib.get(id) != null
        );
        assertFalse(afterReloadAdvance.found());
        assertFalse(afterReloadAdvance.reachedEnd());

        var resolvedAfterReload = MusicPlaybackCoordinator.resolveLayeredTrack(
                lib, settings, "world_bgm", null, null, t -> true
        );
        assertFalse(resolvedAfterReload.isPlaying());
    }
}
