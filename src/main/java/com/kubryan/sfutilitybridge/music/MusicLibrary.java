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
 * 統一曲庫註冊表：提供分類查詢、前／下一首循環、以及 {@code fallbackId} 鏈式解析與循環參考偵測。
 */
public final class MusicLibrary {

    public static final int MAX_FALLBACK_DEPTH = 4;

    private final Map<String, MusicModels.MusicTrack> tracks = new LinkedHashMap<>();

    public void reload(Map<String, MusicModels.MusicTrack> newTracks) {
        tracks.clear();
        if (newTracks != null) {
            for (MusicModels.MusicTrack track : newTracks.values()) {
                if (track != null && track.id() != null && !track.id().isBlank()) {
                    tracks.put(track.normalizedId(), track);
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
}
