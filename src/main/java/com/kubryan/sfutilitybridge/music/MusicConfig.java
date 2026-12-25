package com.kubryan.sfutilitybridge.music;

import org.bukkit.Material;
import org.bukkit.SoundCategory;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * 音樂系統設定快照（對應 {@code gameplay/music.yml} 的 {@code music:} 區段）。
 */
public record MusicConfig(
        boolean enabled,
        SoundCategory soundCategory,
        MusicModels.NowPlayingMode nowPlayingMode,
        long contextSwitchDebounceMs,
        long contextPollIntervalTicks,
        int maxFavoritesPerPlayer,
        int nbsMaxFileSizeMb,
        boolean bedrockPackAssumedLoaded,
        Map<String, String> worldTrackMap,
        boolean environmentContextEnabled,
        Map<String, String> environmentTrackMap,
        Map<String, MusicModels.MusicTrack> tracks
) {

    public static MusicConfig from(FileConfiguration cfg) {
        String p = "music.";
        SoundCategory cat = parseSoundCategory(cfg.getString(p + "sound-category", "RECORDS"));
        MusicModels.NowPlayingMode mode = MusicModels.NowPlayingMode.parse(cfg.getString(p + "now-playing-mode", "NONE"));

        Map<String, String> worlds = new LinkedHashMap<>();
        ConfigurationSection ws = cfg.getConfigurationSection(p + "contexts.worlds");
        if (ws != null) {
            for (String key : ws.getKeys(false)) {
                String val = ws.getString(key, "");
                if (val != null && !val.isBlank()) {
                    worlds.put(key.trim(), val.trim().toLowerCase(Locale.ROOT));
                }
            }
        }

        boolean envEnabled = cfg.getBoolean(p + "contexts.environment.enabled", true);
        Map<String, String> envTracks = new LinkedHashMap<>();
        ConfigurationSection es = cfg.getConfigurationSection(p + "contexts.environment");
        if (es != null) {
            for (String key : es.getKeys(false)) {
                if ("enabled".equalsIgnoreCase(key)) {
                    continue;
                }
                String val = es.getString(key, "");
                if (val != null && !val.isBlank()) {
                    envTracks.put(key.trim().toLowerCase(Locale.ROOT), val.trim().toLowerCase(Locale.ROOT));
                }
            }
        }

        Map<String, MusicModels.MusicTrack> trackMap = new LinkedHashMap<>();
        ConfigurationSection ts = cfg.getConfigurationSection(p + "tracks");
        if (ts != null) {
            for (String rawId : ts.getKeys(false)) {
                ConfigurationSection sec = ts.getConfigurationSection(rawId);
                if (sec == null) continue;
                String id = rawId.trim().toLowerCase(Locale.ROOT);
                String source = sec.getString("source", "");
                if (source == null || source.isBlank()) continue;

                String title = sec.getString("title", id);
                String artist = sec.getString("artist", "");
                String category = sec.getString("category", "misc").trim().toLowerCase(Locale.ROOT);
                MusicModels.TrackType type = MusicModels.TrackType.parse(sec.getString("type", "VANILLA"));
                int duration = Math.max(0, sec.getInt("duration-seconds", 0));
                float vol = (float) Math.clamp(sec.getDouble("volume", 1.0), 0.1, 2.0);
                float pitch = (float) Math.clamp(sec.getDouble("pitch", 1.0), 0.5, 2.0);
                String fb = sec.getString("fallback-id");
                if (fb != null) {
                    fb = fb.trim().toLowerCase(Locale.ROOT);
                    if (fb.isEmpty()) fb = null;
                }
                String perm = sec.getString("permission");
                if (perm != null && perm.isBlank()) perm = null;

                Material icon = Material.matchMaterial(sec.getString("icon", "MUSIC_DISC_CAT"));
                if (icon == null || !icon.isItem()) {
                    icon = (type == MusicModels.TrackType.NBS) ? Material.NOTE_BLOCK : Material.MUSIC_DISC_CAT;
                }
                boolean loopByDefault = sec.getBoolean("loop-by-default", true);

                trackMap.put(id, new MusicModels.MusicTrack(
                        id, title, artist, category, type, source.trim(),
                        duration, vol, pitch, fb, perm, icon, loopByDefault
                ));
            }
        }

        return new MusicConfig(
                cfg.getBoolean(p + "enabled", true),
                cat,
                mode,
                Math.clamp(cfg.getLong(p + "context-switch-debounce-ms", 1500L), 0L, 15_000L),
                Math.clamp(cfg.getLong(p + "context-poll-interval-ticks", 20L), 5L, 200L),
                Math.clamp(cfg.getInt(p + "max-favorites-per-player", 30), 5, 100),
                Math.clamp(cfg.getInt(p + "nbs-max-file-size-mb", 4), 1, 16),
                cfg.getBoolean(p + "resource-pack.bedrock-pack-assumed-loaded", false),
                Map.copyOf(worlds),
                envEnabled,
                Map.copyOf(envTracks),
                Map.copyOf(trackMap)
        );
    }

    private static SoundCategory parseSoundCategory(String raw) {
        if (raw == null || raw.isBlank()) {
            return SoundCategory.RECORDS;
        }
        try {
            return SoundCategory.valueOf(raw.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ignored) {
            return SoundCategory.RECORDS;
        }
    }
}
