package com.kubryan.sfutilitybridge.music;

import org.bukkit.Material;
import org.bukkit.SoundCategory;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.jetbrains.annotations.Nullable;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.logging.Logger;

/**
 * 音樂系統設定快照（對應 {@code gameplay/music.yml} 與選用 {@code gameplay/music-local.yml} 的 {@code music:} 區段）。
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
        boolean javaUiPackAssumedLoaded,
        boolean bedrockFormImagesEnabled,
        Map<String, String> worldTrackMap,
        boolean environmentContextEnabled,
        Map<String, String> environmentTrackMap,
        boolean biomeContextEnabled,
        Map<String, String> biomeTrackMap,
        @Nullable String cablewayDefaultTrack,
        Map<String, MusicModels.MusicTrack> tracks,
        Map<String, MusicModels.MusicPlaylist> playlists
) {

    public static MusicConfig from(FileConfiguration cfg) {
        return from(cfg, null, null);
    }

    public static MusicConfig from(FileConfiguration baseCfg, @Nullable FileConfiguration localOverlayCfg, @Nullable Logger logger) {
        FileConfiguration effective = (localOverlayCfg != null) ? mergeMusicOverlay(baseCfg, localOverlayCfg) : baseCfg;
        String p = "music.";
        SoundCategory cat = parseSoundCategory(effective.getString(p + "sound-category", "RECORDS"));
        MusicModels.NowPlayingMode mode = MusicModels.NowPlayingMode.parse(effective.getString(p + "now-playing-mode", "NONE"));

        Map<String, String> worlds = new LinkedHashMap<>();
        ConfigurationSection ws = effective.getConfigurationSection(p + "contexts.worlds");
        if (ws != null) {
            for (String key : ws.getKeys(false)) {
                String val = ws.getString(key, "");
                if (val != null && !val.isBlank()) {
                    worlds.put(key.trim(), val.trim().toLowerCase(Locale.ROOT));
                }
            }
        }

        boolean envEnabled = effective.getBoolean(p + "contexts.environment.enabled", true);
        Map<String, String> envTracks = new LinkedHashMap<>();
        ConfigurationSection es = effective.getConfigurationSection(p + "contexts.environment");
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

        boolean biomeEnabled = effective.getBoolean(p + "contexts.biomes.enabled", true);
        Map<String, String> biomeTracks = new LinkedHashMap<>();
        ConfigurationSection bs = effective.getConfigurationSection(p + "contexts.biomes");
        if (bs != null) {
            for (String key : bs.getKeys(false)) {
                if ("enabled".equalsIgnoreCase(key)) {
                    continue;
                }
                String val = bs.getString(key, "");
                if (val != null && !val.isBlank()) {
                    biomeTracks.put(key.trim().toLowerCase(Locale.ROOT), val.trim().toLowerCase(Locale.ROOT));
                }
            }
        }

        String cablewayDefault = effective.getString(p + "contexts.cableway-default", "");
        if (cablewayDefault != null) {
            cablewayDefault = cablewayDefault.trim().toLowerCase(Locale.ROOT);
            if (cablewayDefault.isEmpty()) {
                cablewayDefault = null;
            }
        }

        Map<String, MusicModels.MusicTrack> trackMap = new LinkedHashMap<>();
        ConfigurationSection ts = effective.getConfigurationSection(p + "tracks");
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

                String iconRaw = sec.getString("icon", "MUSIC_DISC_CAT");
                Material icon = resolveIconMaterial(iconRaw,
                        (type == MusicModels.TrackType.NBS) ? Material.NOTE_BLOCK : Material.MUSIC_DISC_CAT,
                        null, null);
                boolean loopByDefault = sec.getBoolean("loop-by-default", true);
                String iconModel = sec.getString("icon-model");
                if (iconModel != null) {
                    iconModel = iconModel.trim().toLowerCase(Locale.ROOT);
                    if (iconModel.isEmpty()) iconModel = null;
                }

                trackMap.put(id, new MusicModels.MusicTrack(
                        id, title, artist, category, type, source.trim(),
                        duration, vol, pitch, fb, perm, icon, loopByDefault, iconModel
                ));
            }
        }

        Map<String, MusicModels.MusicPlaylist> playlistMap = new LinkedHashMap<>();
        ConfigurationSection ps = effective.getConfigurationSection(p + "playlists");
        if (ps != null) {
            for (String rawId : ps.getKeys(false)) {
                ConfigurationSection sec = ps.getConfigurationSection(rawId);
                if (sec == null) continue;
                String id = rawId.trim().toLowerCase(Locale.ROOT);
                if (id.isEmpty()) continue;

                String title = sec.getString("title", id);
                String description = sec.getString("description");
                String iconRaw = sec.getString("icon", "JUKEBOX");
                Material icon = resolveIconMaterial(iconRaw, Material.JUKEBOX, logger, id);
                String iconModel = sec.getString("icon-model");
                String permission = sec.getString("permission");
                boolean shuffleDefault = sec.getBoolean("shuffle-default", false);
                List<String> trackIds = sec.getStringList("tracks");

                playlistMap.put(id, new MusicModels.MusicPlaylist(
                        id, title, description, icon, iconModel, permission, shuffleDefault, trackIds
                ));
            }
        }

        return new MusicConfig(
                effective.getBoolean(p + "enabled", true),
                cat,
                mode,
                Math.clamp(effective.getLong(p + "context-switch-debounce-ms", 1500L), 0L, 15_000L),
                Math.clamp(effective.getLong(p + "context-poll-interval-ticks", 20L), 5L, 200L),
                Math.clamp(effective.getInt(p + "max-favorites-per-player", 30), 5, 100),
                Math.clamp(effective.getInt(p + "nbs-max-file-size-mb", 4), 1, 16),
                effective.getBoolean(p + "resource-pack.bedrock-pack-assumed-loaded", false),
                effective.getBoolean(p + "resource-pack.java-ui-pack-assumed-loaded", false),
                effective.getBoolean(p + "resource-pack.bedrock-form-images-enabled", true),
                Map.copyOf(worlds),
                envEnabled,
                Map.copyOf(envTracks),
                biomeEnabled,
                Map.copyOf(biomeTracks),
                cablewayDefault,
                Map.copyOf(trackMap),
                Map.copyOf(playlistMap)
        );
    }

    /**
     * 將本地覆寫檔（{@code gameplay/music-local.yml}）深度合併至主設定的 {@code music} 區段上，
     * 讓本機私有曲庫、歌單與情境綁定可無縫疊加而不污染公開 repo 的 {@code gameplay/music.yml}。
     */
    public static YamlConfiguration mergeMusicOverlay(FileConfiguration baseCfg, FileConfiguration localOverlayCfg) {
        YamlConfiguration merged = new YamlConfiguration();
        if (baseCfg != null) {
            ConfigurationSection baseMusic = baseCfg.getConfigurationSection("music");
            if (baseMusic != null) {
                copyDeep(baseMusic, merged.createSection("music"));
            }
        }
        if (localOverlayCfg != null) {
            ConfigurationSection localMusic = localOverlayCfg.getConfigurationSection("music");
            if (localMusic != null) {
                ConfigurationSection target = merged.getConfigurationSection("music");
                if (target == null) {
                    target = merged.createSection("music");
                }
                copyDeep(localMusic, target);
            }
        }
        return merged;
    }

    private static void copyDeep(ConfigurationSection src, ConfigurationSection dst) {
        for (String key : src.getKeys(false)) {
            if (src.isConfigurationSection(key)) {
                ConfigurationSection childSrc = src.getConfigurationSection(key);
                if (childSrc != null) {
                    ConfigurationSection childDst = dst.getConfigurationSection(key);
                    if (childDst == null) {
                        childDst = dst.createSection(key);
                    }
                    copyDeep(childSrc, childDst);
                }
            } else {
                dst.set(key, src.get(key));
            }
        }
    }

    private static Material resolveIconMaterial(
            @Nullable String raw,
            Material fallback,
            @Nullable Logger logger,
            @Nullable String playlistIdForWarn
    ) {
        Material icon = (raw != null && !raw.isBlank()) ? Material.matchMaterial(raw.trim()) : null;
        if (!isUsableItemMaterial(icon)) {
            if (logger != null && playlistIdForWarn != null && raw != null && !raw.isBlank()) {
                logger.warning("[Music] 歌單「" + playlistIdForWarn + "」的 icon 無效（" + raw + "），已退回 " + fallback.name() + "。");
            }
            return fallback;
        }
        return icon;
    }

    private static boolean isUsableItemMaterial(@Nullable Material icon) {
        if (icon == null || icon == Material.AIR || icon == Material.CAVE_AIR || icon == Material.VOID_AIR) {
            return false;
        }
        try {
            return icon.isItem();
        } catch (Throwable ignored) {
            // 離線 JUnit 測試環境無 Paper RegistryAccess 時，降級以有效非空氣 Material 通過
            return true;
        }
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
