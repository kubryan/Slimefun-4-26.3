package com.kubryan.sfutilitybridge.music;

import org.bukkit.Material;
import org.jetbrains.annotations.Nullable;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

/**
 * 音樂系統核心列舉與不可變資料模型。
 */
public final class MusicModels {

    private MusicModels() {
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
        OFF("不循環"),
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
            boolean loopByDefault
    ) {
        public String normalizedId() {
            return id.trim().toLowerCase(Locale.ROOT);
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
