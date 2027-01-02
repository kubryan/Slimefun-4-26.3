package com.kubryan.sfutilitybridge.music;

import com.kubryan.sfutilitybridge.config.CommentPreservingYamlMerger;
import com.kubryan.sfutilitybridge.music.provider.BiomeMusicProvider;
import com.kubryan.sfutilitybridge.music.provider.CablewayMusicProvider;
import com.kubryan.sfutilitybridge.music.provider.DynamicEnvironmentMusicProvider;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 驗證地點專屬 BGM（動態事件／生態域／纜車預設）、{@code playlist:<id>} 引用、
 * 本地 {@code music-local.yml} 疊加與增量合併，以及本機 {@code local-music/*.nbs} 實體樂譜解析。
 */
class MusicLocationAndLocalConfigTest {

    @Test
    void dynamicEnvironmentPriorityAndBiomeSemanticGroups() {
        Map<String, String> envMap = Map.of(
                "fishing", "playlist:waterside",
                "thunder", "nbs_bach_bwv565",
                "rain", "playlist:rain_jazz",
                "night", "playlist:night_serenade",
                "day", "playlist:daytime"
        );

        // 動態事件：fishing > thunder > rain（高於生態域）
        var fishing = DynamicEnvironmentMusicProvider.resolveDynamicMatch(true, true, true, true, envMap);
        assertNotNull(fishing);
        assertEquals("playlist:waterside", fishing.trackId());
        assertTrue(MusicModels.isPlaylistReference(fishing.trackId()));
        assertEquals("waterside", MusicModels.extractPlaylistId(fishing.trackId()));

        var thunder = DynamicEnvironmentMusicProvider.resolveDynamicMatch(false, true, true, true, envMap);
        assertNotNull(thunder);
        assertEquals("nbs_bach_bwv565", thunder.trackId());

        var clearDay = DynamicEnvironmentMusicProvider.resolveDynamicMatch(false, true, false, false, envMap);
        assertNull(clearDay);

        // 生態域精確比對與語義群組回退
        Map<String, String> biomes = Map.of(
                "cherry_grove", "playlist:eastern",
                "bamboo_jungle", "playlist:eastern",
                "ocean", "playlist:ocean_breeze",
                "snowy", "playlist:winter_night",
                "badlands", "nbs_take_five",
                "swamp", "nbs_twilight_souvenir"
        );

        assertEquals("playlist:eastern", BiomeMusicProvider.resolveBiomeMatch("minecraft:cherry_grove", biomes).trackId());
        assertEquals("playlist:ocean_breeze", BiomeMusicProvider.resolveBiomeMatch("deep_cold_ocean", biomes).trackId());
        assertEquals("playlist:ocean_breeze", BiomeMusicProvider.resolveBiomeMatch("stony_shore", biomes).trackId());
        assertEquals("playlist:winter_night", BiomeMusicProvider.resolveBiomeMatch("snowy_taiga", biomes).trackId());
        assertEquals("playlist:winter_night", BiomeMusicProvider.resolveBiomeMatch("jagged_peaks", biomes).trackId());
        assertEquals("nbs_take_five", BiomeMusicProvider.resolveBiomeMatch("eroded_badlands", biomes).trackId());
        assertEquals("nbs_twilight_souvenir", BiomeMusicProvider.resolveBiomeMatch("mangrove_swamp", biomes).trackId());
        assertNull(BiomeMusicProvider.resolveBiomeMatch("plains", biomes));

        // 優先級階梯確認：Cableway(300) > DynamicEnv(130) > Biome(120) > Environment(100) > World(10)
        assertTrue(new CablewayMusicProvider(null, null).priority() > new DynamicEnvironmentMusicProvider(() -> null).priority());
        assertTrue(new DynamicEnvironmentMusicProvider(() -> null).priority() > new BiomeMusicProvider(() -> null).priority());
    }

    @Test
    void cablewayFallsBackToGlobalDefaultWhenLineUnset() {
        var custom = CablewayMusicProvider.resolveLineMatch("line-1", "jay_qingtian", "playlist:sightseeing");
        assertNotNull(custom);
        assertEquals("jay_qingtian", custom.trackId());
        assertEquals("cableway:line-1", custom.contextKey());

        var def = CablewayMusicProvider.resolveLineMatch("line-2", null, "playlist:sightseeing");
        assertNotNull(def);
        assertEquals("playlist:sightseeing", def.trackId());
        assertEquals("cableway:default", def.contextKey());

        assertNull(CablewayMusicProvider.resolveLineMatch("line-3", null, null));
    }

    @Test
    void localMusicOverlayMergesCleanlyAndPreservesAdminEdits() throws Exception {
        YamlConfiguration base = new YamlConfiguration();
        base.loadFromString("""
                music:
                  enabled: true
                  contexts:
                    cableway-default: ""
                    worlds:
                      world: ""
                  tracks:
                    disc_cat:
                      title: "Cat"
                      type: VANILLA
                      source: "music_disc.cat"
                """);

        YamlConfiguration local = new YamlConfiguration();
        local.loadFromString("""
                music:
                  contexts:
                    cableway-default: "playlist:sightseeing"
                    biomes:
                      enabled: true
                      cherry_grove: "playlist:eastern"
                  playlists:
                    eastern:
                      title: "東方古風"
                      tracks:
                        - jay_qinghuaci
                  tracks:
                    jay_qinghuaci:
                      title: "青花瓷"
                      type: NBS
                      source: "jay_qinghuaci.nbs"
                """);

        MusicConfig merged = MusicConfig.from(base, local, null);
        assertEquals("playlist:sightseeing", merged.cablewayDefaultTrack());
        assertEquals("playlist:eastern", merged.biomeTrackMap().get("cherry_grove"));
        assertTrue(merged.tracks().containsKey("disc_cat"));
        assertTrue(merged.tracks().containsKey("jay_qinghuaci"));
        assertTrue(merged.playlists().containsKey("eastern"));

        // 增量補齊保留既有手改值
        String serverExisting = """
                music:
                  contexts:
                    cableway-default: "jay_qinghuaci"
                """;
        String bundledNewer = """
                music:
                  contexts:
                    cableway-default: "playlist:sightseeing"
                    worlds:
                      world_nether: "nbs_vitality"
                """;
        var mergeRes = CommentPreservingYamlMerger.mergeText(serverExisting, bundledNewer);
        assertTrue(mergeRes.addedKeys() > 0);
        YamlConfiguration afterMerge = new YamlConfiguration();
        afterMerge.loadFromString(mergeRes.content());
        assertEquals("jay_qinghuaci", afterMerge.getString("music.contexts.cableway-default"));
        assertEquals("nbs_vitality", afterMerge.getString("music.contexts.worlds.world_nether"));
    }

    @Test
    void validatesAllLocalNbsFilesAndLocalConfigWhenPresent() throws Exception {
        Path localDir = Path.of("local-music");
        Assumptions.assumeTrue(Files.isDirectory(localDir), "local-music/ 不存在（乾淨公開 clone），略過本機曲庫實檔驗證");

        Path baseYamlPath = Path.of("src/main/resources/gameplay/music.yml");
        Path localYamlPath = localDir.resolve("music-local.yml");
        assertTrue(Files.isRegularFile(localYamlPath), "local-music/music-local.yml 應存在");

        YamlConfiguration baseCfg = YamlConfiguration.loadConfiguration(baseYamlPath.toFile());
        YamlConfiguration localCfg = YamlConfiguration.loadConfiguration(localYamlPath.toFile());
        MusicConfig cfg = MusicConfig.from(baseCfg, localCfg, null);
        MusicLibrary lib = new MusicLibrary();
        lib.reload(cfg.tracks(), cfg.playlists());

        assertTrue(lib.validateFallbacks().isEmpty(), "fallback 驗證不應有警告：" + lib.validateFallbacks());
        assertTrue(lib.validatePlaylists().isEmpty(), "歌單驗證不應有警告：" + lib.validatePlaylists());

        // 檢查所有情境目標皆指向有效紅石單曲或有效歌單
        assertNotNull(cfg.cablewayDefaultTrack());
        assertTrue(lib.isValidTarget(cfg.cablewayDefaultTrack()), "無效 cableway-default: " + cfg.cablewayDefaultTrack());
        for (var e : cfg.worldTrackMap().entrySet()) {
            assertTrue(lib.isValidTarget(e.getValue()), "無效世界目標 " + e.getKey() + ": " + e.getValue());
        }
        for (var e : cfg.environmentTrackMap().entrySet()) {
            assertTrue(lib.isValidTarget(e.getValue()), "無效環境目標 " + e.getKey() + ": " + e.getValue());
        }
        for (var e : cfg.biomeTrackMap().entrySet()) {
            assertTrue(lib.isValidTarget(e.getValue()), "無效生態域目標 " + e.getKey() + ": " + e.getValue());
        }

        // 逐一以真實 NbsParser 驗證所有 NBS 曲目實體檔案皆可正常解析且含有效音符
        int parsedCount = 0;
        for (MusicModels.MusicTrack track : lib.all()) {
            if (track.type() != MusicModels.TrackType.NBS) continue;
            Path nbsFile = localDir.resolve(track.source());
            assertTrue(Files.isRegularFile(nbsFile), "缺少 NBS 檔案：" + nbsFile);
            NbsSong song = NbsParser.parseFile(nbsFile, cfg.nbsMaxFileSizeMb());
            assertTrue(song.lengthTicks() > 0, "曲目長度異常：" + track.source());
            assertFalse(song.notesByTick().isEmpty(), "曲目無任何音符：" + track.source());
            assertTrue(song.tempoTicksPerSecond() > 0f, "曲目速度異常：" + track.source());
            parsedCount++;
        }
        assertTrue(parsedCount >= 25, "應成功解析全部本地紅石樂譜（實際：" + parsedCount + "）");
        assertTrue(Files.readString(localYamlPath, StandardCharsets.UTF_8).contains("jay_qingtian"));
    }
}
