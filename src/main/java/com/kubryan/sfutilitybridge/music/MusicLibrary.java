package com.kubryan.sfutilitybridge.music;

import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

/**
 * 統一曲庫與歌單註冊表：提供分類查詢、歌單查詢、前／下一首循環、以及 {@code fallbackId} 鏈式解析與驗證。
 */
public final class MusicLibrary {

    public static final int MAX_FALLBACK_DEPTH = 4;

    private final Map<String, MusicModels.MusicTrack> tracks = new LinkedHashMap<>();
    private final Map<String, MusicModels.MusicPlaylist> playlists = new LinkedHashMap<>();

    /** 向後相容重載簽章（清空歌單）。 */
    public void reload(Map<String, MusicModels.MusicTrack> newTracks) {
        reload(newTracks, Map.of());
    }

    public void reload(
            @Nullable Map<String, MusicModels.MusicTrack> newTracks,
            @Nullable Map<String, MusicModels.MusicPlaylist> newPlaylists
    ) {
        tracks.clear();
        if (newTracks != null) {
            for (MusicModels.MusicTrack track : newTracks.values()) {
                if (track != null && track.id() != null && !track.id().isBlank()) {
                    tracks.put(track.normalizedId(), track);
                }
            }
        }
        playlists.clear();
        if (newPlaylists != null) {
            for (MusicModels.MusicPlaylist pl : newPlaylists.values()) {
                if (pl != null && pl.id() != null && !pl.id().isBlank()) {
                    playlists.put(pl.normalizedId(), pl);
                }
            }
        }
    }

    public @Nullable MusicModels.MusicTrack get(@Nullable String trackId) {
        if (trackId == null || trackId.isBlank()) {
            return null;
        }
        return tracks.get(trackId.trim().toLowerCase(Locale.ROOT));
    }

    public Collection<MusicModels.MusicTrack> all() {
        return Collections.unmodifiableCollection(tracks.values());
    }

    public @Nullable MusicModels.MusicPlaylist getPlaylist(@Nullable String playlistId) {
        if (playlistId == null || playlistId.isBlank()) {
            return null;
        }
        return playlists.get(playlistId.trim().toLowerCase(Locale.ROOT));
    }

    public Collection<MusicModels.MusicPlaylist> allPlaylists() {
        return Collections.unmodifiableCollection(playlists.values());
    }

    public Set<String> playlistIds() {
        return Collections.unmodifiableSet(playlists.keySet());
    }

    /**
     * 依歌單內定義的順序回傳所有存在於曲庫中的有效曲目（自動過濾無效或已刪除的 ID）。
     */
    public List<MusicModels.MusicTrack> tracksInPlaylist(@Nullable String playlistId) {
        MusicModels.MusicPlaylist pl = getPlaylist(playlistId);
        if (pl == null || pl.trackIds().isEmpty()) {
            return List.of();
        }
        List<MusicModels.MusicTrack> out = new ArrayList<>(pl.trackIds().size());
        for (String tid : pl.trackIds()) {
            MusicModels.MusicTrack track = tracks.get(tid);
            if (track != null) {
                out.add(track);
            }
        }
        return List.copyOf(out);
    }

    /** 驗證目標值是否為有效單曲 ID 或有效 {@code playlist:<id>}。 */
    public boolean isValidTarget(@Nullable String targetId) {
        if (targetId == null || targetId.isBlank()) {
            return false;
        }
        if (MusicModels.isPlaylistReference(targetId)) {
            String plId = MusicModels.extractPlaylistId(targetId);
            return plId != null && !tracksInPlaylist(plId).isEmpty();
        }
        return get(targetId) != null;
    }

    /** 列出所有可綁定至地點／領地／纜車的目標 ID（有效歌單 {@code playlist:<id>} 在前，單曲 ID 在後）。 */
    public List<String> allSelectableTargets() {
        List<String> out = new ArrayList<>();
        for (MusicModels.MusicPlaylist pl : playlists.values()) {
            if (!tracksInPlaylist(pl.normalizedId()).isEmpty()) {
                out.add(MusicModels.PLAYLIST_PREFIX + pl.normalizedId());
            }
        }
        for (MusicModels.MusicTrack t : tracks.values()) {
            out.add(t.normalizedId());
        }
        return List.copyOf(out);
    }

    /** 回傳單曲 ID 或 {@code playlist:<id>} 的人類可讀顯示標題（保留 {@code &} 色碼）。 */
    public @Nullable String describeTarget(@Nullable String targetId) {
        if (targetId == null || targetId.isBlank()) {
            return null;
        }
        if (MusicModels.isPlaylistReference(targetId)) {
            String plId = MusicModels.extractPlaylistId(targetId);
            MusicModels.MusicPlaylist pl = getPlaylist(plId);
            return (pl != null) ? "&6[歌單] " + pl.title() : "&f" + targetId;
        }
        MusicModels.MusicTrack t = get(targetId);
        return (t != null) ? t.title() : "&f" + targetId;
    }

    public List<MusicModels.MusicTrack> byCategory(@Nullable String category) {
        if (category == null || category.isBlank() || "all".equalsIgnoreCase(category)) {
            return new ArrayList<>(tracks.values());
        }
        String norm = category.trim().toLowerCase(Locale.ROOT);
        List<MusicModels.MusicTrack> out = new ArrayList<>();
        for (MusicModels.MusicTrack t : tracks.values()) {
            if (t.category().equalsIgnoreCase(norm)) {
                out.add(t);
            }
        }
        return out;
    }

    public Set<String> categories() {
        Set<String> cats = new LinkedHashSet<>();
        for (MusicModels.MusicTrack t : tracks.values()) {
            if (t.category() != null && !t.category().isBlank()) {
                cats.add(t.category());
            }
        }
        return cats;
    }

    public @Nullable MusicModels.MusicTrack nextTrack(@Nullable String currentTrackId, @Nullable String categoryFilter) {
        List<MusicModels.MusicTrack> list = byCategory(categoryFilter);
        if (list.isEmpty()) return null;
        if (currentTrackId == null) return list.get(0);
        for (int i = 0; i < list.size(); i++) {
            if (list.get(i).id().equalsIgnoreCase(currentTrackId)) {
                return list.get((i + 1) % list.size());
            }
        }
        return list.get(0);
    }

    public @Nullable MusicModels.MusicTrack prevTrack(@Nullable String currentTrackId, @Nullable String categoryFilter) {
        List<MusicModels.MusicTrack> list = byCategory(categoryFilter);
        if (list.isEmpty()) return null;
        if (currentTrackId == null) return list.get(list.size() - 1);
        for (int i = 0; i < list.size(); i++) {
            if (list.get(i).id().equalsIgnoreCase(currentTrackId)) {
                return list.get((i - 1 + list.size()) % list.size());
            }
        }
        return list.get(list.size() - 1);
    }

    /**
     * 沿 {@code fallbackId} 鏈找出第一首實際可播放的曲目（含循環參考與最大深度防護）。
     */
    public record FallbackResult(@Nullable MusicModels.MusicTrack track, boolean fallbackUsed) {
    }

    public FallbackResult resolvePlayable(@Nullable String requestedId, Predicate<MusicModels.MusicTrack> canPlay) {
        if (requestedId == null || requestedId.isBlank()) {
            return new FallbackResult(null, false);
        }
        Set<String> visited = new HashSet<>();
        String cursorId = requestedId.trim().toLowerCase(Locale.ROOT);
        for (int depth = 0; depth <= MAX_FALLBACK_DEPTH; depth++) {
            if (!visited.add(cursorId)) {
                return new FallbackResult(null, depth > 0);
            }
            MusicModels.MusicTrack track = get(cursorId);
            if (track == null) {
                return new FallbackResult(null, depth > 0);
            }
            if (canPlay.test(track)) {
                return new FallbackResult(track, depth > 0);
            }
            if (track.fallbackId() == null || track.fallbackId().isBlank()) {
                return new FallbackResult(null, depth > 0);
            }
            cursorId = track.fallbackId().trim().toLowerCase(Locale.ROOT);
        }
        return new FallbackResult(null, true);
    }

    /**
     * 檢查曲庫內所有 {@code fallbackId} 是否存在循環引用或懸空參考，回傳警告訊息清單。
     */
    public List<String> validateFallbacks() {
        List<String> warnings = new ArrayList<>();
        for (MusicModels.MusicTrack start : tracks.values()) {
            if (start.fallbackId() == null) continue;
            Set<String> visited = new HashSet<>();
            visited.add(start.normalizedId());
            String cursor = start.fallbackId();
            for (int depth = 1; depth <= MAX_FALLBACK_DEPTH + 1; depth++) {
                if (cursor == null || cursor.isBlank()) break;
                if (!visited.add(cursor)) {
                    warnings.add("曲目「" + start.id() + "」的 fallbackId 存在循環引用：" + cursor);
                    break;
                }
                MusicModels.MusicTrack next = get(cursor);
                if (next == null) {
                    warnings.add("曲目「" + start.id() + "」的 fallbackId 指向不存在曲目：" + cursor);
                    break;
                }
                cursor = next.fallbackId();
            }
        }
        return warnings;
    }

    /**
     * 檢查所有歌單引用的曲目 ID 是否存在於曲庫，以及過濾後有效曲目數是否為 0。
     */
    public List<String> validatePlaylists() {
        List<String> warnings = new ArrayList<>();
        for (MusicModels.MusicPlaylist pl : playlists.values()) {
            int validCount = 0;
            for (String tid : pl.trackIds()) {
                if (tracks.containsKey(tid)) {
                    validCount++;
                } else {
                    warnings.add("歌單「" + pl.id() + "」引用了不存在的曲目 ID：" + tid);
                }
            }
            if (validCount == 0) {
                warnings.add("歌單「" + pl.id() + "」沒有任何有效曲目（總定義數：" + pl.trackIds().size() + "）。");
            }
        }
        return warnings;
    }
}
