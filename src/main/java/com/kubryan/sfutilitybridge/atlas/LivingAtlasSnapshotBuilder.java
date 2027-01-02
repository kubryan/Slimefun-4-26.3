package com.kubryan.sfutilitybridge.atlas;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.atlas.AtlasModels.CellCoord;
import com.kubryan.sfutilitybridge.atlas.AtlasModels.CounterKey;
import com.kubryan.sfutilitybridge.atlas.AtlasModels.FacilityCounterRecord;
import com.kubryan.sfutilitybridge.atlas.AtlasModels.JsonBuilder;
import com.kubryan.sfutilitybridge.atlas.AtlasModels.WeeklyCellRecord;
import com.kubryan.sfutilitybridge.atlas.AtlasModels.WeeklyTrailRecord;
import com.kubryan.sfutilitybridge.atlas.AtlasModels.WorldBiomeRecord;
import com.kubryan.sfutilitybridge.atlas.LivingAtlasPolicy.FrontierHint;
import com.kubryan.sfutilitybridge.atlas.LivingAtlasPolicy.WorldCategory;
import com.kubryan.sfutilitybridge.atlas.LivingAtlasTileStore.TileMeta;
import com.kubryan.sfutilitybridge.cableway.CablewayModels.AccessPolicy;
import com.kubryan.sfutilitybridge.cableway.CablewayModels.CablewayLine;
import com.kubryan.sfutilitybridge.cableway.CablewayModels.CablewayNode;
import com.kubryan.sfutilitybridge.hud.SidebarInfoManager;
import com.kubryan.sfutilitybridge.land.Claim;
import com.kubryan.sfutilitybridge.portal.PortalModels.PortalFrequency;
import com.kubryan.sfutilitybridge.portal.PortalModels.PortalNode;
import com.kubryan.sfutilitybridge.portal.PortalVisibility;
import com.kubryan.sfutilitybridge.service.WarpService;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;
import org.jetbrains.annotations.Nullable;

import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * 將主執行緒採集到的世界公開設施、高清圖磚索引、點對點交通廊道與聚合統計建構為 RFC-8259 快照 JSON。
 */
public final class LivingAtlasSnapshotBuilder {

    public static final int SCHEMA_VERSION = 2;

    private LivingAtlasSnapshotBuilder() {
    }

    public record PublicClaimDto(
            String id,
            String name,
            @Nullable String ownerName,
            @Nullable String description,
            String world,
            int minX,
            int maxX,
            int minZ,
            int maxZ,
            long area,
            long visits
    ) {
    }

    public record PublicCablewayNodeDto(int x, int y, int z, String type, String stationName) {
    }

    public record PublicCablewayDto(
            String id,
            String name,
            @Nullable String ownerName,
            String world,
            boolean loop,
            double length,
            long rides,
            List<PublicCablewayNodeDto> nodes
    ) {
    }

    public record PublicPortalNodeDto(String world, int x, int y, int z) {
    }

    public record PublicPortalDto(
            String frequencyId,
            String name,
            @Nullable String ownerName,
            String color,
            long uses,
            List<PublicPortalNodeDto> nodes
    ) {
    }

    public record PublicWarpDto(
            String name,
            @Nullable String ownerName,
            String world,
            int x,
            int y,
            int z,
            long uses
    ) {
    }

    /**
     * 必須於主執行緒呼叫以安全讀取 Bukkit Worlds、公開領地、公開纜車、公開傳送門、公開地標與圖磚索引。
     */
    public static String buildSnapshotJson(
            SFUtilityBridge plugin,
            LivingAtlasConfig config,
            Collection<WeeklyCellRecord> weeklyCells,
            Collection<WorldBiomeRecord> worldBiomes,
            Map<CounterKey, FacilityCounterRecord> counters,
            Collection<WeeklyTrailRecord> weeklyTrails,
            @Nullable LivingAtlasTileStore tileStore,
            Instant now
    ) {
        ZoneId zone = ZoneId.systemDefault();
        List<String> recentWeeks = LivingAtlasPolicy.recentWeekKeys(now, zone, config.historyWeeks());
        Set<String> weekSet = new LinkedHashSet<>(recentWeeks);

        Map<String, String> worldAliases = loadWorldAliases(plugin);

        List<PublicClaimDto> allClaims = collectPublicClaims(plugin, config, counters);
        List<PublicCablewayDto> allCableways = collectPublicCableways(plugin, config, counters);
        List<PublicPortalDto> allPortals = collectPublicPortals(plugin, config, counters);
        List<PublicWarpDto> allWarps = collectPublicWarps(plugin, config, counters);

        Map<String, WorldCategory> worldCategories = new LinkedHashMap<>();
        for (World w : Bukkit.getWorlds()) {
            String wName = w.getName();
            if (LivingAtlasPolicy.isExcludedWorld(wName, config.excludedWorlds())) {
                continue;
            }
            WorldCategory cat = LivingAtlasPolicy.classifyWorldCategory(wName, w.getEnvironment().name());
            if (cat != WorldCategory.CUSTOM) {
                worldCategories.put(wName, cat);
            }
        }
        for (WeeklyCellRecord r : weeklyCells) registerWorldIfEligible(r.world(), config, worldCategories);
        for (WorldBiomeRecord b : worldBiomes) registerWorldIfEligible(b.world(), config, worldCategories);
        for (PublicClaimDto c : allClaims) registerWorldIfEligible(c.world(), config, worldCategories);
        for (PublicCablewayDto c : allCableways) registerWorldIfEligible(c.world(), config, worldCategories);
        for (PublicWarpDto w : allWarps) registerWorldIfEligible(w.world(), config, worldCategories);

        List<String> orderedWorlds = new ArrayList<>(worldCategories.keySet());
        orderedWorlds.sort(Comparator
                .comparingInt((String w) -> categorySortRank(worldCategories.get(w)))
                .thenComparing(String::compareToIgnoreCase));

        Map<String, List<WeeklyCellRecord>> cellsByWorld = new HashMap<>();
        for (WeeklyCellRecord r : weeklyCells) {
            if (weekSet.contains(r.weekKey()) && worldCategories.containsKey(r.world())) {
                cellsByWorld.computeIfAbsent(r.world(), ignored -> new ArrayList<>()).add(r);
            }
        }

        Map<String, List<WorldBiomeRecord>> biomesByWorld = new HashMap<>();
        for (WorldBiomeRecord b : worldBiomes) {
            if (worldCategories.containsKey(b.world())) {
                biomesByWorld.computeIfAbsent(b.world(), ignored -> new ArrayList<>()).add(b);
            }
        }

        Map<String, List<WeeklyTrailRecord>> trailsByWorld = new HashMap<>();
        for (WeeklyTrailRecord t : weeklyTrails) {
            if (weekSet.contains(t.weekKey()) && worldCategories.containsKey(t.world())) {
                trailsByWorld.computeIfAbsent(t.world(), ignored -> new ArrayList<>()).add(t);
            }
        }

        JsonBuilder jb = new JsonBuilder();
        jb.beginObject()
                .key("schemaVersion").numberValue(SCHEMA_VERSION).comma()
                .key("generatedAt").stringValue(now.toString()).comma()
                .key("generatedAtMs").numberValue(now.toEpochMilli()).comma()
                .key("cellSize").numberValue(config.cellSizeBlocks()).comma()
                .key("tileSize").numberValue(LivingAtlasTileStore.TILE_SIZE_BLOCKS).comma()
                .key("tilesBaseUrl").stringValue(config.deriveGithubTilesBaseUrl()).comma()
                .key("minCellThreshold").numberValue(config.minCellActivityThreshold()).comma()
                .key("historyWeeks").numberValue(config.historyWeeks()).comma()
                .key("weeks").stringArray(recentWeeks).comma()
                .key("portalsEnabled").boolValue(plugin.getPortalModule() != null && plugin.getPortalModule().getConfig().isEnabled()).comma()
                .key("worlds").beginArray();

        for (int i = 0; i < orderedWorlds.size(); i++) {
            if (i > 0) jb.comma();
            String worldName = orderedWorlds.get(i);
            WorldCategory cat = worldCategories.get(worldName);
            String displayName = resolveWorldDisplayName(worldName, cat, worldAliases);

            List<WeeklyCellRecord> wCells = cellsByWorld.getOrDefault(worldName, List.of());
            List<WorldBiomeRecord> wBiomes = biomesByWorld.getOrDefault(worldName, List.of());
            List<WeeklyTrailRecord> wTrails = trailsByWorld.getOrDefault(worldName, List.of());
            List<TileMeta> wTiles = (tileStore != null && config.tilesEnabled())
                    ? tileStore.listWorldTiles(worldName)
                    : List.of();
            List<PublicClaimDto> wClaims = allClaims.stream().filter(c -> worldName.equals(c.world())).toList();
            List<PublicCablewayDto> wCableways = allCableways.stream().filter(c -> worldName.equals(c.world())).toList();
            List<PublicWarpDto> wWarps = allWarps.stream().filter(w -> worldName.equals(w.world())).toList();
            List<PublicPortalDto> wPortals = allPortals.stream()
                    .filter(p -> p.nodes().stream().anyMatch(n -> worldName.equals(n.world())))
                    .toList();

            writeWorldJson(jb, worldName, displayName, cat, config, recentWeeks, wCells, wBiomes, wTrails, wTiles, wClaims, wCableways, wPortals, wWarps);
        }

        jb.endArray().endObject();
        return jb.toString();
    }

    private static void writeWorldJson(
            JsonBuilder jb,
            String worldName,
            String displayName,
            WorldCategory category,
            LivingAtlasConfig config,
            List<String> recentWeeks,
            List<WeeklyCellRecord> weeklyRecords,
            List<WorldBiomeRecord> biomeRecords,
            List<WeeklyTrailRecord> weeklyTrails,
            List<TileMeta> worldTiles,
            List<PublicClaimDto> claims,
            List<PublicCablewayDto> cableways,
            List<PublicPortalDto> portals,
            List<PublicWarpDto> warps
    ) {
        int cellSize = config.cellSizeBlocks();
        int threshold = config.minCellActivityThreshold();

        final class CellAgg {
            int cx, cz;
            long placed, broken, walk, vehicle, elytra;
            String biome = "unknown";
            long maxWeight = -1;
        }
        Map<CellCoord, CellAgg> aggByCoord = new LinkedHashMap<>();
        Map<String, List<WeeklyCellRecord>> byWeek = new HashMap<>();

        for (WeeklyCellRecord r : weeklyRecords) {
            byWeek.computeIfAbsent(r.weekKey(), ignored -> new ArrayList<>()).add(r);
            CellCoord cc = new CellCoord(worldName, r.cx(), r.cz());
            CellAgg agg = aggByCoord.computeIfAbsent(cc, ignored -> {
                CellAgg a = new CellAgg();
                a.cx = r.cx();
                a.cz = r.cz();
                return a;
            });
            agg.placed += r.placed();
            agg.broken += r.broken();
            agg.walk += r.travelWalk();
            agg.vehicle += r.travelVehicle();
            agg.elytra += r.travelElytra();
            long w = r.totalActivity();
            if (r.dominantBiome() != null && !r.dominantBiome().equals("unknown") && w >= agg.maxWeight) {
                agg.biome = r.dominantBiome();
                agg.maxWeight = w;
            }
        }

        List<CellAgg> visibleCells = new ArrayList<>();
        List<int[]> exploredCoords = new ArrayList<>();
        long worldPlaced = 0, worldBroken = 0, worldTravel = 0;

        for (CellAgg a : aggByCoord.values()) {
            long totalAct = a.placed + a.broken + a.walk + a.vehicle + a.elytra;
            worldPlaced += a.placed;
            worldBroken += a.broken;
            worldTravel += (a.walk + a.vehicle + a.elytra);
            if (LivingAtlasPolicy.passesPrivacyThreshold((int) Math.min(Integer.MAX_VALUE, totalAct), threshold)) {
                visibleCells.add(a);
                exploredCoords.add(new int[]{a.cx, a.cz});
            }
        }
        visibleCells.sort(Comparator.comparingInt((CellAgg a) -> a.cx).thenComparingInt(a -> a.cz));

        Set<CellCoord> allowedCoords = new LinkedHashSet<>();
        for (CellAgg a : visibleCells) {
            allowedCoords.add(new CellCoord(worldName, a.cx, a.cz));
        }

        // 彙總點對點移動廊道線段（只保留兩端皆通過隱私門檻且累計 >= 2 的熱門路線）
        record EdgePair(int ax, int az, int bx, int bz) {}
        Map<EdgePair, Integer> trailAgg = new HashMap<>();
        for (WeeklyTrailRecord tr : weeklyTrails) {
            if (!allowedCoords.contains(new CellCoord(worldName, tr.ax(), tr.az()))
                    || !allowedCoords.contains(new CellCoord(worldName, tr.bx(), tr.bz()))) {
                continue;
            }
            EdgePair pair = new EdgePair(tr.ax(), tr.az(), tr.bx(), tr.bz());
            trailAgg.merge(pair, tr.count(), Integer::sum);
        }
        List<Map.Entry<EdgePair, Integer>> visibleTrails = trailAgg.entrySet().stream()
                .filter(e -> e.getValue() >= 2)
                .sorted(Map.Entry.<EdgePair, Integer>comparingByValue().reversed())
                .limit(400)
                .toList();

        // 生態域覆蓋統計
        Set<String> discoveredKeys = new LinkedHashSet<>();
        int totalBiomeCells = 0;
        for (WorldBiomeRecord br : biomeRecords) {
            discoveredKeys.add(LivingAtlasPolicy.normalizeBiomeKey(br.biomeKey()));
            totalBiomeCells += Math.max(1, br.exploredCells());
        }
        Set<String> standardPool = LivingAtlasPolicy.standardBiomePool(category);
        double coveragePct = LivingAtlasPolicy.computeBiomeCoveragePercent(category, discoveredKeys);
        List<String> undiscovered = LivingAtlasPolicy.listUndiscoveredBiomes(category, discoveredKeys);
        List<WorldBiomeRecord> sortedBiomes = new ArrayList<>(biomeRecords);
        sortedBiomes.sort(Comparator.comparingInt(WorldBiomeRecord::exploredCells).reversed()
                .thenComparing(WorldBiomeRecord::biomeKey));

        List<FrontierHint> frontierHints = LivingAtlasPolicy.computeFrontierHints(exploredCoords, cellSize);

        jb.beginObject()
                .key("world").stringValue(worldName).comma()
                .key("tileFolder").stringValue(LivingAtlasTileStore.sanitizeWorldFolder(worldName)).comma()
                .key("displayName").stringValue(displayName).comma()
                .key("category").stringValue(category.name()).comma()
                .key("summary").beginObject()
                .key("exploredCells").numberValue(visibleCells.size()).comma()
                .key("tileCount").numberValue(worldTiles.size()).comma()
                .key("totalPlaced").numberValue(worldPlaced).comma()
                .key("totalBroken").numberValue(worldBroken).comma()
                .key("totalNet").numberValue(worldPlaced - worldBroken).comma()
                .key("totalTravel").numberValue(worldTravel).comma()
                .key("publicClaimCount").numberValue(claims.size()).comma()
                .key("publicCablewayCount").numberValue(cableways.size()).comma()
                .key("publicPortalCount").numberValue(portals.size()).comma()
                .key("publicWarpCount").numberValue(warps.size())
                .endObject().comma();

        // HD PNG Tiles index
        jb.key("tiles").beginArray();
        for (int i = 0; i < worldTiles.size(); i++) {
            if (i > 0) jb.comma();
            TileMeta tm = worldTiles.get(i);
            jb.beginObject()
                    .key("tx").numberValue(tm.tx()).comma()
                    .key("tz").numberValue(tm.tz()).comma()
                    .key("rev").numberValue(tm.rev())
                    .endObject();
        }
        jb.endArray().comma();

        // Point-to-point transit trails
        jb.key("trails").beginArray();
        for (int i = 0; i < visibleTrails.size(); i++) {
            if (i > 0) jb.comma();
            EdgePair ep = visibleTrails.get(i).getKey();
            jb.beginObject()
                    .key("ax").numberValue(LivingAtlasPolicy.cellCenterBlock(ep.ax(), cellSize)).comma()
                    .key("az").numberValue(LivingAtlasPolicy.cellCenterBlock(ep.az(), cellSize)).comma()
                    .key("bx").numberValue(LivingAtlasPolicy.cellCenterBlock(ep.bx(), cellSize)).comma()
                    .key("bz").numberValue(LivingAtlasPolicy.cellCenterBlock(ep.bz(), cellSize)).comma()
                    .key("weight").numberValue(visibleTrails.get(i).getValue())
                    .endObject();
        }
        jb.endArray().comma();

        // Biomes block
        jb.key("biomes").beginObject()
                .key("poolSize").numberValue(standardPool.size()).comma()
                .key("discoveredCount").numberValue(discoveredKeys.size()).comma()
                .key("coveragePercent").numberValue(coveragePct).comma()
                .key("discovered").beginArray();
        for (int i = 0; i < sortedBiomes.size(); i++) {
            if (i > 0) jb.comma();
            WorldBiomeRecord br = sortedBiomes.get(i);
            String bKey = LivingAtlasPolicy.normalizeBiomeKey(br.biomeKey());
            double share = totalBiomeCells > 0 ? Math.round((br.exploredCells() * 1000.0) / totalBiomeCells) / 10.0 : 0.0;
            jb.beginObject()
                    .key("key").stringValue(bKey).comma()
                    .key("label").stringValue(translateBiome(bKey)).comma()
                    .key("cells").numberValue(br.exploredCells()).comma()
                    .key("sharePercent").numberValue(share).comma()
                    .key("firstSeenAt").numberValue(br.firstSeenAt())
                    .endObject();
        }
        jb.endArray().comma()
                .key("undiscovered").beginArray();
        for (int i = 0; i < undiscovered.size(); i++) {
            if (i > 0) jb.comma();
            String bKey = undiscovered.get(i);
            jb.beginObject()
                    .key("key").stringValue(bKey).comma()
                    .key("label").stringValue(translateBiome(bKey))
                    .endObject();
        }
        jb.endArray().endObject().comma();

        // Frontier hints
        jb.key("frontierHints").beginArray();
        for (int i = 0; i < frontierHints.size(); i++) {
            if (i > 0) jb.comma();
            FrontierHint fh = frontierHints.get(i);
            jb.beginObject()
                    .key("code").stringValue(fh.directionCode()).comma()
                    .key("label").stringValue(fh.labelZh()).comma()
                    .key("exploredCells").numberValue(fh.exploredCells()).comma()
                    .key("sharePercent").numberValue(fh.sharePercent()).comma()
                    .key("suggestedDistance").numberValue(fh.suggestedDistanceBlocks())
                    .endObject();
        }
        jb.endArray().comma();

        // Cumulative cells
        jb.key("cells").beginArray();
        for (int i = 0; i < visibleCells.size(); i++) {
            if (i > 0) jb.comma();
            CellAgg a = visibleCells.get(i);
            String bKey = LivingAtlasPolicy.normalizeBiomeKey(a.biome);
            jb.beginObject()
                    .key("cx").numberValue(a.cx).comma()
                    .key("cz").numberValue(a.cz).comma()
                    .key("x").numberValue(LivingAtlasPolicy.cellCenterBlock(a.cx, cellSize)).comma()
                    .key("z").numberValue(LivingAtlasPolicy.cellCenterBlock(a.cz, cellSize)).comma()
                    .key("biome").stringValue(bKey).comma()
                    .key("biomeLabel").stringValue(translateBiome(bKey)).comma()
                    .key("placed").numberValue(a.placed).comma()
                    .key("broken").numberValue(a.broken).comma()
                    .key("net").numberValue(a.placed - a.broken).comma()
                    .key("activity").numberValue(a.placed + a.broken).comma()
                    .key("walk").numberValue(a.walk).comma()
                    .key("vehicle").numberValue(a.vehicle).comma()
                    .key("elytra").numberValue(a.elytra).comma()
                    .key("travel").numberValue(a.walk + a.vehicle + a.elytra)
                    .endObject();
        }
        jb.endArray().comma();

        // Weekly timeline snapshots
        jb.key("weekly").beginArray();
        for (int i = 0; i < recentWeeks.size(); i++) {
            if (i > 0) jb.comma();
            String wk = recentWeeks.get(i);
            List<WeeklyCellRecord> wkCells = byWeek.getOrDefault(wk, List.of());
            long wkPlaced = 0, wkBroken = 0, wkTravel = 0;
            List<WeeklyCellRecord> exportWkCells = new ArrayList<>();
            for (WeeklyCellRecord r : wkCells) {
                if (!allowedCoords.contains(new CellCoord(worldName, r.cx(), r.cz()))) {
                    continue;
                }
                wkPlaced += r.placed();
                wkBroken += r.broken();
                wkTravel += r.totalTravel();
                exportWkCells.add(r);
            }
            jb.beginObject()
                    .key("week").stringValue(wk).comma()
                    .key("placed").numberValue(wkPlaced).comma()
                    .key("broken").numberValue(wkBroken).comma()
                    .key("net").numberValue(wkPlaced - wkBroken).comma()
                    .key("activity").numberValue(wkPlaced + wkBroken).comma()
                    .key("travel").numberValue(wkTravel).comma()
                    .key("activeCells").numberValue(exportWkCells.size()).comma()
                    .key("cells").beginArray();
            for (int j = 0; j < exportWkCells.size(); j++) {
                if (j > 0) jb.comma();
                WeeklyCellRecord r = exportWkCells.get(j);
                jb.beginObject()
                        .key("cx").numberValue(r.cx()).comma()
                        .key("cz").numberValue(r.cz()).comma()
                        .key("placed").numberValue(r.placed()).comma()
                        .key("broken").numberValue(r.broken()).comma()
                        .key("net").numberValue(r.net()).comma()
                        .key("activity").numberValue(r.buildActivity()).comma()
                        .key("travel").numberValue(r.totalTravel())
                        .endObject();
            }
            jb.endArray().endObject();
        }
        jb.endArray().comma();

        // Public claims
        jb.key("publicClaims").beginArray();
        for (int i = 0; i < claims.size(); i++) {
            if (i > 0) jb.comma();
            PublicClaimDto c = claims.get(i);
            jb.beginObject()
                    .key("id").stringValue(c.id()).comma()
                    .key("name").stringValue(c.name()).comma()
                    .key("owner").stringValue(c.ownerName()).comma()
                    .key("description").stringValue(c.description()).comma()
                    .key("minX").numberValue(c.minX()).comma()
                    .key("maxX").numberValue(c.maxX()).comma()
                    .key("minZ").numberValue(c.minZ()).comma()
                    .key("maxZ").numberValue(c.maxZ()).comma()
                    .key("area").numberValue(c.area()).comma()
                    .key("visits").numberValue(c.visits())
                    .endObject();
        }
        jb.endArray().comma();

        // Public cableways
        jb.key("publicCableways").beginArray();
        for (int i = 0; i < cableways.size(); i++) {
            if (i > 0) jb.comma();
            PublicCablewayDto c = cableways.get(i);
            jb.beginObject()
                    .key("id").stringValue(c.id()).comma()
                    .key("name").stringValue(c.name()).comma()
                    .key("owner").stringValue(c.ownerName()).comma()
                    .key("loop").boolValue(c.loop()).comma()
                    .key("length").numberValue(Math.round(c.length() * 10.0) / 10.0).comma()
                    .key("rides").numberValue(c.rides()).comma()
                    .key("nodes").beginArray();
            for (int j = 0; j < c.nodes().size(); j++) {
                if (j > 0) jb.comma();
                PublicCablewayNodeDto n = c.nodes().get(j);
                jb.beginObject()
                        .key("x").numberValue(n.x()).comma()
                        .key("y").numberValue(n.y()).comma()
                        .key("z").numberValue(n.z()).comma()
                        .key("type").stringValue(n.type()).comma()
                        .key("stationName").stringValue(n.stationName())
                        .endObject();
            }
            jb.endArray().endObject();
        }
        jb.endArray().comma();

        // Public portals
        jb.key("publicPortals").beginArray();
        for (int i = 0; i < portals.size(); i++) {
            if (i > 0) jb.comma();
            PublicPortalDto p = portals.get(i);
            jb.beginObject()
                    .key("frequencyId").stringValue(p.frequencyId()).comma()
                    .key("name").stringValue(p.name()).comma()
                    .key("owner").stringValue(p.ownerName()).comma()
                    .key("color").stringValue(p.color()).comma()
                    .key("uses").numberValue(p.uses()).comma()
                    .key("nodes").beginArray();
            for (int j = 0; j < p.nodes().size(); j++) {
                if (j > 0) jb.comma();
                PublicPortalNodeDto n = p.nodes().get(j);
                jb.beginObject()
                        .key("world").stringValue(n.world()).comma()
                        .key("x").numberValue(n.x()).comma()
                        .key("y").numberValue(n.y()).comma()
                        .key("z").numberValue(n.z())
                        .endObject();
            }
            jb.endArray().endObject();
        }
        jb.endArray().comma();

        // Public warps
        jb.key("publicWarps").beginArray();
        for (int i = 0; i < warps.size(); i++) {
            if (i > 0) jb.comma();
            PublicWarpDto w = warps.get(i);
            jb.beginObject()
                    .key("name").stringValue(w.name()).comma()
                    .key("owner").stringValue(w.ownerName()).comma()
                    .key("x").numberValue(w.x()).comma()
                    .key("y").numberValue(w.y()).comma()
                    .key("z").numberValue(w.z()).comma()
                    .key("uses").numberValue(w.uses())
                    .endObject();
        }
        jb.endArray().endObject();
    }

    private static List<PublicClaimDto> collectPublicClaims(
            SFUtilityBridge plugin,
            LivingAtlasConfig config,
            Map<CounterKey, FacilityCounterRecord> counters
    ) {
        var cm = plugin.getClaimManager();
        if (cm == null || !cm.settings().isEnabled()) {
            return List.of();
        }
        List<PublicClaimDto> out = new ArrayList<>();
        for (Claim claim : cm.getAllPublicClaims()) {
            if (LivingAtlasPolicy.isExcludedWorld(claim.worldName(), config.excludedWorlds())) {
                continue;
            }
            String claimId = claim.id().toString();
            long visits = counterValue(counters, AtlasModels.COUNTER_CLAIM_VISIT, claimId);
            String owner = config.showPublicCreators() ? resolvePlayerName(claim.owner()) : null;
            out.add(new PublicClaimDto(
                    claimId,
                    claim.name(),
                    owner,
                    claim.description(),
                    claim.worldName(),
                    claim.minX(),
                    claim.maxX(),
                    claim.minZ(),
                    claim.maxZ(),
                    claim.area(),
                    visits
            ));
        }
        out.sort(Comparator.comparingLong(PublicClaimDto::visits).reversed().thenComparing(PublicClaimDto::name));
        return out;
    }

    private static List<PublicCablewayDto> collectPublicCableways(
            SFUtilityBridge plugin,
            LivingAtlasConfig config,
            Map<CounterKey, FacilityCounterRecord> counters
    ) {
        var cw = plugin.getCablewayManager();
        if (cw == null || !cw.isFeatureEnabled()) {
            return List.of();
        }
        List<PublicCablewayDto> out = new ArrayList<>();
        for (CablewayLine line : cw.getAllLines()) {
            if (line.accessPolicy() != AccessPolicy.PUBLIC) {
                continue;
            }
            if (LivingAtlasPolicy.isExcludedWorld(line.worldName(), config.excludedWorlds())) {
                continue;
            }
            String lineId = line.lineId().toString();
            long rides = counterValue(counters, AtlasModels.COUNTER_CABLEWAY_RIDE, lineId);
            String owner = config.showPublicCreators() ? resolvePlayerName(line.ownerUuid()) : null;
            List<PublicCablewayNodeDto> nodes = new ArrayList<>(line.nodes().size());
            for (CablewayNode node : line.nodes()) {
                nodes.add(new PublicCablewayNodeDto(node.x(), node.y(), node.z(), node.type().name(), node.stationName()));
            }
            out.add(new PublicCablewayDto(
                    lineId, line.name(), owner, line.worldName(),
                    line.isLoop(), line.totalArcLength(), rides, nodes
            ));
        }
        out.sort(Comparator.comparingLong(PublicCablewayDto::rides).reversed().thenComparing(PublicCablewayDto::name));
        return out;
    }

    private static List<PublicPortalDto> collectPublicPortals(
            SFUtilityBridge plugin,
            LivingAtlasConfig config,
            Map<CounterKey, FacilityCounterRecord> counters
    ) {
        var pm = plugin.getPortalModule();
        if (pm == null || !pm.getConfig().isEnabled()) {
            return List.of();
        }
        var repo = pm.getRepository();
        if (repo == null) {
            return List.of();
        }
        List<PublicPortalDto> out = new ArrayList<>();
        for (PortalFrequency freq : repo.listVisibleFrequencies(null, false)) {
            if (freq.visibility() != PortalVisibility.PUBLIC) {
                continue;
            }
            List<PortalNode> rawNodes = repo.getNodesByFrequency(freq.id());
            if (rawNodes.isEmpty()) {
                continue;
            }
            List<PublicPortalNodeDto> nodes = new ArrayList<>(rawNodes.size());
            for (PortalNode n : rawNodes) {
                if (!LivingAtlasPolicy.isExcludedWorld(n.world(), config.excludedWorlds())) {
                    nodes.add(new PublicPortalNodeDto(n.world(), n.x(), n.y(), n.z()));
                }
            }
            if (nodes.isEmpty()) {
                continue;
            }
            long uses = counterValue(counters, AtlasModels.COUNTER_PORTAL_USE, freq.id());
            String owner = config.showPublicCreators() ? resolvePlayerName(freq.ownerUuid()) : null;
            out.add(new PublicPortalDto(freq.id(), freq.name(), owner, freq.color().name(), uses, nodes));
        }
        out.sort(Comparator.comparingLong(PublicPortalDto::uses).reversed().thenComparing(PublicPortalDto::name));
        return out;
    }

    private static List<PublicWarpDto> collectPublicWarps(
            SFUtilityBridge plugin,
            LivingAtlasConfig config,
            Map<CounterKey, FacilityCounterRecord> counters
    ) {
        var sm = plugin.getServiceManager();
        if (sm == null || sm.getWarpService() == null || !sm.getWarpService().isEnabled()) {
            return List.of();
        }
        List<PublicWarpDto> out = new ArrayList<>();
        for (WarpService.WarpEntry entry : sm.getWarpService().getAllWarpEntries()) {
            if (!entry.validWorld() || LivingAtlasPolicy.isExcludedWorld(entry.worldName(), config.excludedWorlds())) {
                continue;
            }
            String key = entry.name().toLowerCase(Locale.ROOT);
            long uses = counterValue(counters, AtlasModels.COUNTER_WARP_USE, key);
            String owner = config.showPublicCreators() ? entry.ownerName() : null;
            out.add(new PublicWarpDto(entry.name(), owner, entry.worldName(), entry.x(), entry.y(), entry.z(), uses));
        }
        out.sort(Comparator.comparingLong(PublicWarpDto::uses).reversed().thenComparing(PublicWarpDto::name));
        return out;
    }

    private static long counterValue(Map<CounterKey, FacilityCounterRecord> counters, String kind, String entityId) {
        FacilityCounterRecord rec = counters.get(new CounterKey(kind, entityId));
        return rec != null ? rec.totalCount() : 0L;
    }

    private static void registerWorldIfEligible(
            @Nullable String worldName,
            LivingAtlasConfig config,
            Map<String, WorldCategory> map
    ) {
        if (worldName == null || worldName.isBlank() || map.containsKey(worldName)) {
            return;
        }
        if (LivingAtlasPolicy.isExcludedWorld(worldName, config.excludedWorlds())) {
            return;
        }
        World loaded = Bukkit.getWorld(worldName);
        String env = loaded != null ? loaded.getEnvironment().name() : null;
        map.put(worldName, LivingAtlasPolicy.classifyWorldCategory(worldName, env));
    }

    private static int categorySortRank(WorldCategory cat) {
        return switch (cat) {
            case OVERWORLD -> 0;
            case NETHER -> 1;
            case THE_END -> 2;
            case CUSTOM -> 3;
        };
    }

    private static Map<String, String> loadWorldAliases(SFUtilityBridge plugin) {
        Map<String, String> aliases = new HashMap<>();
        ConfigurationSection sec = plugin.getConfig().getConfigurationSection("world-aliases");
        if (sec != null) {
            for (String key : sec.getKeys(false)) {
                String val = sec.getString(key);
                if (val != null && !val.isBlank()) {
                    aliases.put(key.toLowerCase(Locale.ROOT), val.trim());
                }
            }
        }
        return aliases;
    }

    static String resolveWorldDisplayName(String worldName, WorldCategory cat, Map<String, String> aliases) {
        String alias = aliases.get(worldName.toLowerCase(Locale.ROOT));
        if (alias != null && !alias.isBlank()) {
            return alias;
        }
        return switch (cat) {
            case OVERWORLD -> "主世界";
            case NETHER -> "地獄";
            case THE_END -> "終界";
            case CUSTOM -> prettifyCustomWorldName(worldName);
        };
    }

    static String prettifyCustomWorldName(String raw) {
        String cleaned = raw;
        if (cleaned.toLowerCase(Locale.ROOT).startsWith("world_galactifun_")) {
            cleaned = "星際 · " + cleaned.substring("world_galactifun_".length());
        } else if (cleaned.toLowerCase(Locale.ROOT).startsWith("world_")) {
            cleaned = cleaned.substring("world_".length());
        }
        return cleaned.replace('_', ' ');
    }

    private static String translateBiome(String biomeKey) {
        String translated = SidebarInfoManager.translateBiomePublic(biomeKey);
        if (translated != null && !translated.isBlank()) {
            return translated;
        }
        return biomeKey.replace('_', ' ');
    }

    private static @Nullable String resolvePlayerName(@Nullable UUID uuid) {
        if (uuid == null) {
            return null;
        }
        var online = Bukkit.getPlayer(uuid);
        if (online != null) {
            return online.getName();
        }
        OfflinePlayer offline = Bukkit.getOfflinePlayer(uuid);
        String name = offline.getName();
        return (name != null && !name.isBlank()) ? name : null;
    }
}
