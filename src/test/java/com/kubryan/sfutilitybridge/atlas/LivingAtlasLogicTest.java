package com.kubryan.sfutilitybridge.atlas;

import com.kubryan.sfutilitybridge.atlas.AtlasModels.JsonBuilder;
import com.kubryan.sfutilitybridge.atlas.AtlasModels.TrailEdgeKey;
import com.kubryan.sfutilitybridge.atlas.LivingAtlasPolicy.FrontierHint;
import com.kubryan.sfutilitybridge.atlas.LivingAtlasPolicy.WorldCategory;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 活體拓荒圖誌（Living Atlas）純邏輯、Dynmap 調色盤、圖磚索引、JSON 序列化與選用 HTTP 端點單元測試（零 Paper Registry 依賴）。
 */
class LivingAtlasLogicTest {

    @Test
    void quantizesBlockCoordinatesTo64x64CellsAnd256x256Tiles() {
        assertEquals(0, LivingAtlasPolicy.toCellCoord(0, 64));
        assertEquals(0, LivingAtlasPolicy.toCellCoord(63, 64));
        assertEquals(1, LivingAtlasPolicy.toCellCoord(64, 64));
        assertEquals(-1, LivingAtlasPolicy.toCellCoord(-1, 64));
        assertEquals(-1, LivingAtlasPolicy.toCellCoord(-64, 64));
        assertEquals(-2, LivingAtlasPolicy.toCellCoord(-65, 64));

        assertEquals(32, LivingAtlasPolicy.cellCenterBlock(0, 64));
        assertEquals(-32, LivingAtlasPolicy.cellCenterBlock(-1, 64));

        assertEquals(0, LivingAtlasTileStore.blockToTileCoord(0));
        assertEquals(0, LivingAtlasTileStore.blockToTileCoord(255));
        assertEquals(1, LivingAtlasTileStore.blockToTileCoord(256));
        assertEquals(-1, LivingAtlasTileStore.blockToTileCoord(-1));
        assertEquals(-1, LivingAtlasTileStore.chunkToTileCoord(-1));
        assertEquals(0, LivingAtlasTileStore.chunkToTileCoord(15));
        assertEquals(1, LivingAtlasTileStore.chunkToTileCoord(16));
    }

    @Test
    void scansRegionMcaFileCoordsWithoutBlockingMainThread(@TempDir Path tempDir) throws Exception {
        Files.createFile(tempDir.resolve("r.0.0.mca"));
        Files.createFile(tempDir.resolve("r.-1.2.mca"));
        Files.createFile(tempDir.resolve("r.-3.-4.mca"));
        Files.createFile(tempDir.resolve("not_a_region.txt"));

        Set<Long> regions = LivingAtlasManager.scanExistingRegionCoords(tempDir.toFile());
        assertEquals(3, regions.size());
        assertTrue(regions.contains(LivingAtlasManager.packRegionKey(0, 0)));
        assertTrue(regions.contains(LivingAtlasManager.packRegionKey(-1, 2)));
        assertTrue(regions.contains(LivingAtlasManager.packRegionKey(-3, -4)));
        assertFalse(regions.contains(LivingAtlasManager.packRegionKey(5, 5)));
    }

    @Test
    void normalizesUndirectedTrailEdgeKeys() {
        TrailEdgeKey ab = TrailEdgeKey.normalized("world", "2027-W01", 2, 3, -1, 5);
        TrailEdgeKey ba = TrailEdgeKey.normalized("world", "2027-W01", -1, 5, 2, 3);
        assertEquals(ab, ba);
        assertEquals(-1, ab.ax());
        assertEquals(5, ab.az());
        assertEquals(2, ab.bx());
        assertEquals(3, ab.bz());
    }

    @Test
    void generatesOrderedRecentIsoWeeks() {
        Instant sample = Instant.parse("2027-01-02T12:00:00Z");
        String wk = LivingAtlasPolicy.isoWeekKey(sample, ZoneOffset.UTC);
        assertEquals("2026-W53", wk);

        List<String> twelve = LivingAtlasPolicy.recentWeekKeys(sample, ZoneOffset.UTC, 12);
        assertEquals(12, twelve.size());
        assertEquals(wk, twelve.get(twelve.size() - 1));
    }

    @Test
    void classifiesCoreAndGalactifunCustomWorldsAndExclusions() {
        assertTrue(LivingAtlasPolicy.isExcludedWorld("resource", Set.of("resource")));
        assertTrue(LivingAtlasPolicy.isExcludedWorld("RESOURCE", Set.of("resource")));
        assertFalse(LivingAtlasPolicy.isExcludedWorld("world", Set.of("resource")));
        assertFalse(LivingAtlasPolicy.isExcludedWorld("world_galactifun_mars", Set.of("resource")));

        assertEquals(WorldCategory.OVERWORLD, LivingAtlasPolicy.classifyWorldCategory("world", "NORMAL"));
        assertEquals(WorldCategory.NETHER, LivingAtlasPolicy.classifyWorldCategory("world_nether", "NETHER"));
        assertEquals(WorldCategory.THE_END, LivingAtlasPolicy.classifyWorldCategory("world_the_end", "THE_END"));
        assertEquals(WorldCategory.CUSTOM, LivingAtlasPolicy.classifyWorldCategory("world_galactifun_moon", "THE_END"));
        assertEquals(WorldCategory.CUSTOM, LivingAtlasPolicy.classifyWorldCategory("world_galactifun_mars", "NORMAL"));

        assertEquals("主世界", LivingAtlasSnapshotBuilder.resolveWorldDisplayName("world", WorldCategory.OVERWORLD, Map.of()));
        assertEquals("火星殖民地", LivingAtlasSnapshotBuilder.resolveWorldDisplayName(
                "world_galactifun_mars", WorldCategory.CUSTOM, Map.of("world_galactifun_mars", "火星殖民地")));
        assertEquals("星際 · moon", LivingAtlasSnapshotBuilder.prettifyCustomWorldName("world_galactifun_moon"));
    }

    @Test
    void computesBiomeCoverageAndUndiscoveredTargets() {
        assertEquals(54, LivingAtlasPolicy.standardBiomePool(WorldCategory.OVERWORLD).size());
        assertEquals(5, LivingAtlasPolicy.standardBiomePool(WorldCategory.NETHER).size());
        assertEquals(5, LivingAtlasPolicy.standardBiomePool(WorldCategory.THE_END).size());
        assertTrue(LivingAtlasPolicy.standardBiomePool(WorldCategory.CUSTOM).isEmpty());

        assertEquals(60.0, LivingAtlasPolicy.computeBiomeCoveragePercent(
                WorldCategory.NETHER,
                Set.of("minecraft:nether_wastes", "crimson_forest", "warped_forest")
        ));
        assertEquals(List.of("basalt_deltas", "soul_sand_valley"), LivingAtlasPolicy.listUndiscoveredBiomes(
                WorldCategory.NETHER,
                Set.of("minecraft:nether_wastes", "crimson_forest", "warped_forest")
        ));
        assertEquals(-1.0, LivingAtlasPolicy.computeBiomeCoveragePercent(
                WorldCategory.CUSTOM,
                Set.of("galactifun:moon_plains")
        ));
    }

    @Test
    void paletteDifferentiatesBiomesWaterDepthAndHillshade() {
        assertTrue(AtlasBlockPalette.isTransparentForTopDown("AIR"));
        assertTrue(AtlasBlockPalette.isTransparentForTopDown("TORCH"));
        assertFalse(AtlasBlockPalette.isTransparentForTopDown("STONE"));
        assertTrue(AtlasBlockPalette.isWaterMaterial("WATER"));

        int cherry = AtlasBlockPalette.resolveSurfaceRgb("CHERRY_LEAVES", "cherry_grove");
        int plainsGrass = AtlasBlockPalette.resolveSurfaceRgb("GRASS_BLOCK", "plains");
        int swampGrass = AtlasBlockPalette.resolveSurfaceRgb("GRASS_BLOCK", "swamp");
        assertNotEquals(plainsGrass, swampGrass);
        assertEquals(0xE7A4BE, cherry);

        int shallow = AtlasBlockPalette.resolveWaterRgb(1, "ocean");
        int deep = AtlasBlockPalette.resolveWaterRgb(14, "ocean");
        assertNotEquals(shallow, deep);
        // 深海應比淺灘更暗（綠色通道明顯降低）
        assertTrue(((deep >> 8) & 0xFF) < ((shallow >> 8) & 0xFF));

        int flat = 0x808080;
        int lit = AtlasBlockPalette.applyHillshade(flat, 2, 1);
        int shaded = AtlasBlockPalette.applyHillshade(flat, -2, -1);
        assertTrue((lit & 0xFF) > (flat & 0xFF));
        assertTrue((shaded & 0xFF) < (flat & 0xFF));
    }

    @Test
    void filtersArchitecturalBlocksFromFarmingAndNoiseBlocks() {
        for (String build : List.of("OAK_PLANKS", "DEEPSLATE_BRICKS", "GLASS", "COPPER_BLOCK", "CHERRY_STAIRS", "LANTERN")) {
            assertTrue(LivingAtlasPolicy.isArchitecturalBlockName(build), build);
        }
        for (String noise : List.of(
                "WHEAT", "CARROTS", "OAK_SAPLING", "MANGROVE_PROPAGULE", "OAK_LEAVES",
                "TORCH", "WALL_TORCH", "SCAFFOLDING", "SHORT_GRASS", "RED_TULIP",
                "AIR", "WATER", "FARMLAND", "SNOW", ""
        )) {
            assertFalse(LivingAtlasPolicy.isArchitecturalBlockName(noise), noise);
        }
        assertFalse(LivingAtlasPolicy.isArchitecturalBlockName(null));
    }

    @Test
    void enforcesPrivacyThresholdVisitCooldownAndFrontierRanking() {
        assertFalse(LivingAtlasPolicy.passesPrivacyThreshold(2, 3));
        assertTrue(LivingAtlasPolicy.passesPrivacyThreshold(3, 3));

        assertTrue(LivingAtlasPolicy.canRecordVisit(null, 100_000L, 1_800_000L));
        assertFalse(LivingAtlasPolicy.canRecordVisit(100_000L, 1_000_000L, 1_800_000L));
        assertTrue(LivingAtlasPolicy.canRecordVisit(100_000L, 1_900_000L, 1_800_000L));

        List<FrontierHint> hints = LivingAtlasPolicy.computeFrontierHints(
                List.of(new int[]{1, 1}, new int[]{2, 1}, new int[]{1, 2}, new int[]{-1, 1}),
                64
        );
        assertEquals(4, hints.size());
        assertEquals(0, hints.get(0).exploredCells());
        assertEquals(0, hints.get(1).exploredCells());
        assertEquals("SE", hints.get(3).directionCode());
    }

    @Test
    void serializesEscapedJsonExtractsGitTreeShaAndSanitizesTokens() {
        String json = new JsonBuilder()
                .beginObject()
                .key("title").stringValue("胡桃木 \"總站\"\n第二行\\路徑").comma()
                .key("ok").boolValue(true).comma()
                .key("count").numberValue(42)
                .endObject()
                .toString();
        assertEquals("{\"title\":\"胡桃木 \\\"總站\\\"\\n第二行\\\\路徑\",\"ok\":true,\"count\":42}", json);

        String commitJson = "{\"sha\":\"1111111111111111111111111111111111111111\","
                + "\"tree\":{\"sha\":\"2222222222222222222222222222222222222222\",\"url\":\"https://api.github.com/...\"}}";
        assertEquals("1111111111111111111111111111111111111111", LivingAtlasPublisher.extractJsonSha(commitJson));
        assertEquals("2222222222222222222222222222222222222222", LivingAtlasPublisher.extractTreeShaFromCommitJson(commitJson));
        assertEquals("/api/atlas/tiles/", LivingAtlasPublisher.deriveHttpTilesPrefix("/api/atlas/snapshot"));
        assertEquals(
                "auth failed for ***",
                LivingAtlasPublisher.sanitizeErrorMessage("auth failed for ghp_secret123456", "ghp_secret123456")
        );
    }

    @Test
    void writesLocalSnapshotAndServesHttpSnapshotAndPngTile(@TempDir Path tempDir) throws Exception {
        // 先寫入一張測試 256x256 PNG 圖磚至預期路徑
        Path tilePath = tempDir.resolve("atlas/tiles/world/0_-1.png");
        Files.createDirectories(tilePath.getParent());
        BufferedImage img = new BufferedImage(256, 256, BufferedImage.TYPE_INT_ARGB);
        img.setRGB(10, 10, 0xFF7DB054);
        ImageIO.write(img, "png", tilePath.toFile());

        LivingAtlasTileStore tileStore = new LivingAtlasTileStore(tempDir.toFile(), Logger.getLogger("AtlasTileTest"));
        LivingAtlasPublisher publisher = new LivingAtlasPublisher(tempDir.toFile(), Logger.getLogger("AtlasTest"), tileStore);
        assertEquals(1, tileStore.totalTileCount());

        int freePort;
        try (var ss = new java.net.ServerSocket(0)) {
            freePort = ss.getLocalPort();
        }
        LivingAtlasConfig cfg = new LivingAtlasConfig(
                true, 64, 3, 15, 30, 12, 30, true, Set.of("resource"),
                LivingAtlasConfig.DEFAULT_WEB_URL,
                true, 2, 24, 4096,
                true, "atlas/atlas-snapshot.json",
                false, LivingAtlasConfig.DEFAULT_GITHUB_REPO, "atlas-data", "atlas-snapshot.json", "",
                true, "127.0.0.1", freePort, "/api/atlas/snapshot", "*"
        );

        String sampleJson = "{\"schemaVersion\":2,\"worlds\":[]}";
        try {
            publisher.reconfigureHttpServer(cfg);
            assertTrue(publisher.isHttpRunning());

            var outcome = publisher.publishAsync(sampleJson, cfg, false).join();
            assertTrue(outcome.localWritten());
            assertFalse(outcome.githubAttempted());

            HttpClient client = HttpClient.newHttpClient();
            HttpResponse<String> snapRes = client.send(
                    HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + freePort + "/api/atlas/snapshot")).GET().build(),
                    HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8)
            );
            assertEquals(200, snapRes.statusCode());
            assertEquals(sampleJson, snapRes.body());

            HttpResponse<byte[]> pngRes = client.send(
                    HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + freePort + "/api/atlas/tiles/world/0_-1.png")).GET().build(),
                    HttpResponse.BodyHandlers.ofByteArray()
            );
            assertEquals(200, pngRes.statusCode());
            assertEquals("image/png", pngRes.headers().firstValue("Content-Type").orElse(""));
            assertTrue(pngRes.body().length > 50);
        } finally {
            publisher.stopHttpServer();
            tileStore.shutdown();
            assertFalse(publisher.isHttpRunning());
        }
    }
}
