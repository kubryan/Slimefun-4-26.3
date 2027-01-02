package com.kubryan.sfutilitybridge.music;

import org.bukkit.Material;
import org.jetbrains.annotations.Nullable;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * 音樂系統核心列舉與不可變資料模型。
 */
public final class MusicModels {

    /** 情境／地點欄位引用歌單的標準前綴（例：{@code playlist:daytime}）。 */
    public static final String PLAYLIST_PREFIX = "playlist:";

    private MusicModels() {
    }

    public static boolean isPlaylistReference(@Nullable String raw) {
        return raw != null && raw.trim().toLowerCase(Locale.ROOT).startsWith(PLAYLIST_PREFIX);
    }

    public static @Nullable String extractPlaylistId(@Nullable String raw) {
        if (!isPlaylistReference(raw)) {
            return null;
        }
        String id = raw.trim().substring(PLAYLIST_PREFIX.length()).trim().toLowerCase(Locale.ROOT);
        return id.isEmpty() ? null : id;
    }

    /**
     * 將 Java {@code item_model} 鍵（例：{@code sfutilitybridge:music/cover_jaychou}）
     * 推導為基岩版 {@code .mcpack} 內由 {@code build-pack.ps1} 同步的 {@code FormImage} 路徑
     * （{@code textures/items/sfutilitybridge/music/cover_jaychou.png}）。
     */
    public static @Nullable String toBedrockFormImagePath(@Nullable String iconModel) {
        if (iconModel == null || iconModel.isBlank()) {
            return null;
        }
        String norm = iconModel.trim().toLowerCase(Locale.ROOT);
        if (norm.startsWith("textures/")) {
            return norm.endsWith(".png") ? norm : norm + ".png";
        }
        String rel = norm;
        int colon = norm.indexOf(':');
        if (colon >= 0) {
            String ns = norm.substring(0, colon);
            if (!"sfutilitybridge".equals(ns)) {
                return null;
            }
            rel = norm.substring(colon + 1);
        }
        if (rel.isEmpty() || rel.contains("..")) {
            return null;
        }
        if (rel.endsWith(".png")) {
            rel = rel.substring(0, rel.length() - 4);
        }
        return "textures/items/sfutilitybridge/" + rel + ".png";
    }

    public enum TrackType {
        VANILLA,
        OGG_PACK,
        NBS;

        public static TrackType parse(@Nullable String raw) {
            if (raw == null || raw.isBlank()) {
                return VANILLA;
            }
            try {
                return valueOf(raw.trim().toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException ignored) {
                return VANILLA;
            }
        }
    }

    public enum MusicLayer {
        NONE(0, "無"),
        BROADCAST(10, "全服廣播"),
        CONTEXT(20, "區域 BGM"),
        PERSONAL(30, "個人點歌");

        private final int priority;
        private final String displayName;

        MusicLayer(int priority, String displayName) {
            this.priority = priority;
            this.displayName = displayName;
        }

        public int priority() {
            return priority;
        }

        public String displayName() {
            return displayName;
        }
    }

    public enum RepeatMode {
        OFF("播完即停（單輪）"),
        REPEAT_ONE("單曲循環"),
        REPEAT_LIST("列表循環");

        private final String displayName;

        RepeatMode(String displayName) {
            this.displayName = displayName;
        }

        public String displayName() {
            return displayName;
        }

        public RepeatMode next() {
            return switch (this) {
                case OFF -> REPEAT_ONE;
                case REPEAT_ONE -> REPEAT_LIST;
                case REPEAT_LIST -> OFF;
            };
        }

        public static RepeatMode parse(@Nullable String raw) {
            if (raw == null || raw.isBlank()) {
                return REPEAT_LIST;
            }
            String norm = raw.trim().toUpperCase(Locale.ROOT);
            if ("ONE".equals(norm)) return REPEAT_ONE;
            if ("LIST".equals(norm)) return REPEAT_LIST;
            try {
                return valueOf(norm);
            } catch (IllegalArgumentException ignored) {
                return REPEAT_LIST;
            }
        }
    }

    public enum NowPlayingMode {
        NONE,
        ACTIONBAR,
        CHAT,
        BOSSBAR;

        public static NowPlayingMode parse(@Nullable String raw) {
            if (raw == null || raw.isBlank()) {
                return NONE;
            }
            try {
                return valueOf(raw.trim().toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException ignored) {
                return NONE;
            }
        }
    }

    public enum PlaybackSourceType {
        ALL,        // 全曲庫
        CATEGORY,   // 分類篩選
        PLAYLIST,   // 指定歌單
        FAVORITES   // 玩家個人收藏
    }

    public record MusicTrack(
            String id,
            String title,
            String artist,
            String category,
            TrackType type,
            String source,
            int durationSeconds,
            float volume,
            float pitch,
            @Nullable String fallbackId,
            @Nullable String permission,
            Material icon,
            boolean loopByDefault,
            @Nullable String iconModel
    ) {
        /** 向後相容建構子（不含 {@code iconModel}）。 */
        public MusicTrack(
                String id,
                String title,
                String artist,
                String category,
                TrackType type,
                String source,
                int durationSeconds,
                float volume,
                float pitch,
                @Nullable String fallbackId,
                @Nullable String permission,
                Material icon,
                boolean loopByDefault
        ) {
            this(id, title, artist, category, type, source, durationSeconds, volume, pitch, fallbackId, permission, icon, loopByDefault, null);
        }

        public String normalizedId() {
            return id.trim().toLowerCase(Locale.ROOT);
        }
    }

    public record MusicPlaylist(
            String id,
            String title,
            @Nullable String description,
            Material icon,
            @Nullable String iconModel,
            @Nullable String permission,
            boolean shuffleDefault,
            List<String> trackIds
    ) {
        public MusicPlaylist {
            Objects.requireNonNull(id, "id");
            id = id.trim().toLowerCase(Locale.ROOT);
            title = (title == null || title.isBlank()) ? id : title;
            description = (description == null || description.isBlank()) ? null : description;
            icon = (icon == null) ? Material.JUKEBOX : icon;
            iconModel = (iconModel == null || iconModel.isBlank()) ? null : iconModel.trim().toLowerCase(Locale.ROOT);
            permission = (permission == null || permission.isBlank()) ? null : permission.trim();
            if (trackIds == null || trackIds.isEmpty()) {
                trackIds = List.of();
            } else {
                LinkedHashSet<String> dedup = new LinkedHashSet<>();
                for (String raw : trackIds) {
                    if (raw == null) continue;
                    String norm = raw.trim().toLowerCase(Locale.ROOT);
                    if (!norm.isEmpty()) {
                        dedup.add(norm);
                    }
                }
                trackIds = List.copyOf(dedup);
            }
        }

        public String normalizedId() {
            return id.trim().toLowerCase(Locale.ROOT);
        }
    }

    public record PlaybackQueue(
            PlaybackSourceType sourceType,
            @Nullable String sourceId,
            List<String> trackIds,
            int currentIndex,
            boolean shuffled
    ) {
        public PlaybackQueue {
            sourceType = (sourceType != null) ? sourceType : PlaybackSourceType.ALL;
            sourceId = (sourceId == null || sourceId.isBlank()) ? null : sourceId.trim();
            trackIds = (trackIds == null) ? List.of() : List.copyOf(trackIds);
            currentIndex = Math.max(0, currentIndex);
        }

        public boolean hasSnapshot() {
            return (sourceType == PlaybackSourceType.PLAYLIST || sourceType == PlaybackSourceType.FAVORITES)
                    && !trackIds.isEmpty();
        }
    }

    public record MusicContextMatch(
            String providerId,
            String contextKey,
            String trackId,
            boolean loop
    ) {
    }

    public record ResolvedPlayback(
            MusicLayer layer,
            @Nullable MusicTrack requestedTrack,
            @Nullable MusicTrack effectiveTrack,
            boolean fallbackUsed,
            boolean loop,
            @Nullable String contextKey
    ) {
        public static final ResolvedPlayback EMPTY = new ResolvedPlayback(MusicLayer.NONE, null, null, false, false, null);

        public boolean isPlaying() {
            return layer != MusicLayer.NONE && effectiveTrack != null;
        }
    }

    public record PlayerMusicSettings(
            UUID playerUuid,
            boolean muted,
            int volumePercent,
            boolean contextEnabled,
            boolean broadcastEnabled,
            RepeatMode repeatMode,
            NowPlayingMode nowPlayingMode,
            Set<String> favorites
    ) {
        public PlayerMusicSettings {
            volumePercent = Math.clamp(volumePercent, 0, 100);
            repeatMode = (repeatMode != null) ? repeatMode : RepeatMode.REPEAT_LIST;
            nowPlayingMode = (nowPlayingMode != null) ? nowPlayingMode : NowPlayingMode.NONE;
            favorites = (favorites != null)
                    ? Collections.unmodifiableSet(new LinkedHashSet<>(favorites))
                    : Collections.emptySet();
        }

        public static PlayerMusicSettings defaults(UUID playerUuid, NowPlayingMode serverDefault) {
            return new PlayerMusicSettings(playerUuid, false, 100, true, true, RepeatMode.REPEAT_LIST, serverDefault, Set.of());
        }

        public PlayerMusicSettings withMuted(boolean value) {
            return new PlayerMusicSettings(playerUuid, value, volumePercent, contextEnabled, broadcastEnabled, repeatMode, nowPlayingMode, favorites);
        }

        public PlayerMusicSettings withVolumePercent(int value) {
            return new PlayerMusicSettings(playerUuid, muted, Math.clamp(value, 0, 100), contextEnabled, broadcastEnabled, repeatMode, nowPlayingMode, favorites);
        }

        public PlayerMusicSettings withContextEnabled(boolean value) {
            return new PlayerMusicSettings(playerUuid, muted, volumePercent, value, broadcastEnabled, repeatMode, nowPlayingMode, favorites);
        }

        public PlayerMusicSettings withBroadcastEnabled(boolean value) {
            return new PlayerMusicSettings(playerUuid, muted, volumePercent, contextEnabled, value, repeatMode, nowPlayingMode, favorites);
        }

        public PlayerMusicSettings withRepeatMode(RepeatMode value) {
            return new PlayerMusicSettings(playerUuid, muted, volumePercent, contextEnabled, broadcastEnabled, value, nowPlayingMode, favorites);
        }

        public PlayerMusicSettings withFavorites(Set<String> value) {
            return new PlayerMusicSettings(playerUuid, muted, volumePercent, contextEnabled, broadcastEnabled, repeatMode, nowPlayingMode, value);
        }
    }
}
