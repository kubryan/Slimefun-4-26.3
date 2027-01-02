package com.kubryan.sfutilitybridge.atlas;

import org.jetbrains.annotations.Nullable;

import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.temporal.IsoFields;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * 活體拓荒圖誌（Living Atlas）純邏輯規則與計算輔助（零 Paper Registry 依賴，可直接離線 JUnit 5 測試）。
 */
public final class LivingAtlasPolicy {

    private LivingAtlasPolicy() {
    }

    public enum WorldCategory {
        OVERWORLD,
        NETHER,
        THE_END,
        CUSTOM
    }

    /** 主世界 53 種原版標準生態域（1.21.4+ / 26.3 含蒼白花園與櫻花樹林） */
    private static final Set<String> OVERWORLD_BIOMES = Set.of(
            "plains", "sunflower_plains", "snowy_plains", "ice_spikes",
            "desert", "swamp", "mangrove_swamp",
            "forest", "flower_forest", "birch_forest", "old_growth_birch_forest",
            "dark_forest", "pale_garden",
            "old_growth_pine_taiga", "old_growth_spruce_taiga", "taiga", "snowy_taiga",
            "savanna", "savanna_plateau", "windswept_hills", "windswept_gravelly_hills",
            "windswept_forest", "windswept_savanna",
            "jungle", "sparse_jungle", "bamboo_jungle",
            "badlands", "eroded_badlands", "wooded_badlands",
            "meadow", "cherry_grove", "grove", "snowy_slopes",
            "frozen_peaks", "jagged_peaks", "stony_peaks",
            "river", "frozen_river", "beach", "snowy_beach", "stony_shore",
            "warm_ocean", "lukewarm_ocean", "deep_lukewarm_ocean",
            "ocean", "deep_ocean", "cold_ocean", "deep_cold_ocean",
            "frozen_ocean", "deep_frozen_ocean",
            "mushroom_fields", "dripstone_caves", "lush_caves", "deep_dark"
    );

    /** 地獄 5 種原版標準生態域 */
    private static final Set<String> NETHER_BIOMES = Set.of(
            "nether_wastes", "warped_forest", "crimson_forest", "soul_sand_valley", "basalt_deltas"
    );

    /** 終界 5 種原版標準生態域 */
    private static final Set<String> END_BIOMES = Set.of(
            "the_end", "end_highlands", "end_midlands", "end_barrens", "small_end_islands"
    );

    /** 明確排除的非建築雜訊方塊（農作物、自然植被、臨時照明／鷹架、流體等） */
    private static final Set<String> NON_ARCHITECTURAL_EXACT = Set.of(
            "AIR", "CAVE_AIR", "VOID_AIR", "WATER", "LAVA", "FIRE", "SOUL_FIRE",
            "SNOW", "FARMLAND", "DIRT_PATH", "SCAFFOLDING",
            "TORCH", "WALL_TORCH", "SOUL_TORCH", "SOUL_WALL_TORCH",
            "REDSTONE_TORCH", "REDSTONE_WALL_TORCH",
            "WHEAT", "CARROTS", "POTATOES", "BEETROOTS", "NETHER_WART",
            "SUGAR_CANE", "BAMBOO", "BAMBOO_SAPLING", "KELP", "KELP_PLANT",
            "SWEET_BERRY_BUSH", "COCOA", "MELON_STEM", "PUMPKIN_STEM",
            "ATTACHED_MELON_STEM", "ATTACHED_PUMPKIN_STEM",
            "TORCHFLOWER_CROP", "PITCHER_CROP", "PITCHER_PLANT", "TORCHFLOWER",
            "CHORUS_PLANT", "CHORUS_FLOWER",
            "SHORT_GRASS", "TALL_GRASS", "FERN", "LARGE_FERN", "DEAD_BUSH",
            "SEAGRASS", "TALL_SEAGRASS", "VINE", "GLOW_LICHEN", "HANGING_ROOTS",
            "SPORE_BLOSSOM", "LILY_PAD", "PINK_PETALS", "LEAF_LITTER", "WILDFLOWERS",
            "BUSH", "FIREFLY_BUSH", "CACTUS_FLOWER", "SHORT_DRY_GRASS", "TALL_DRY_GRASS",
            "DANDELION", "POPPY", "BLUE_ORCHID", "ALLIUM", "AZURE_BLUET",
            "OXEYE_DAISY", "CORNFLOWER", "LILY_OF_THE_VALLEY", "WITHER_ROSE",
            "SUNFLOWER", "LILAC", "ROSE_BUSH", "PEONY", "OPEN_EYEBLOSSOM", "CLOSED_EYEBLOSSOM",
            "BROWN_MUSHROOM", "RED_MUSHROOM", "CRIMSON_FUNGUS", "WARPED_FUNGUS",
            "CRIMSON_ROOTS", "WARPED_ROOTS", "NETHER_SPROUTS",
            "CAVE_VINES", "CAVE_VINES_PLANT",
            "TWISTING_VINES", "TWISTING_VINES_PLANT",
            "WEEPING_VINES", "WEEPING_VINES_PLANT",
            "PALE_HANGING_MOSS", "MOSS_CARPET", "PALE_MOSS_CARPET"
    );

    public static int toCellCoord(int blockCoord, int cellSize) {
        int safeSize = Math.max(1, cellSize);
        return Math.floorDiv(blockCoord, safeSize);
    }

    public static int cellCenterBlock(int cellCoord, int cellSize) {
        int safeSize = Math.max(1, cellSize);
        return cellCoord * safeSize + (safeSize / 2);
    }

    public static String isoWeekKey(Instant instant, ZoneId zone) {
        ZonedDateTime zdt = instant.atZone(zone);
        int year = zdt.get(IsoFields.WEEK_BASED_YEAR);
        int week = zdt.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR);
        return String.format(Locale.ROOT, "%04d-W%02d", year, week);
    }

    /**
     * 回傳包含本週在內的最近 {@code count} 個 ISO 週次鍵（由最舊到最新排序）。
     */
    public static List<String> recentWeekKeys(Instant now, ZoneId zone, int count) {
        int safeCount = Math.max(1, Math.min(52, count));
        ZonedDateTime base = now.atZone(zone);
        List<String> keys = new ArrayList<>(safeCount);
        for (int i = safeCount - 1; i >= 0; i--) {
            ZonedDateTime target = base.minusWeeks(i);
            int year = target.get(IsoFields.WEEK_BASED_YEAR);
            int week = target.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR);
            String key = String.format(Locale.ROOT, "%04d-W%02d", year, week);
            if (keys.isEmpty() || !keys.get(keys.size() - 1).equals(key)) {
                keys.add(key);
            }
        }
        return keys;
    }

    public static boolean isExcludedWorld(@Nullable String worldName, Set<String> excludedWorlds) {
        if (worldName == null || worldName.isBlank()) {
            return true;
        }
        return excludedWorlds.contains(worldName.trim().toLowerCase(Locale.ROOT));
    }

    /**
     * 依世界名稱與 Bukkit Environment 名稱判斷世界分類：
     * 主世界／地獄／終界歸類核心維度；Galactifun 星球與其他擴充世界歸類 {@link WorldCategory#CUSTOM}。
     */
    public static WorldCategory classifyWorldCategory(@Nullable String worldName, @Nullable String environmentName) {
        String lowerName = worldName == null ? "" : worldName.trim().toLowerCase(Locale.ROOT);
        if (lowerName.equals("world") || lowerName.equals("overworld")) {
            return WorldCategory.OVERWORLD;
        }
        if (lowerName.equals("world_nether") || lowerName.equals("nether")) {
            return WorldCategory.NETHER;
        }
        if (lowerName.equals("world_the_end") || lowerName.equals("the_end")) {
            return WorldCategory.THE_END;
        }
        // Galactifun 等自訂星球世界雖常使用 NORMAL/THE_END environment，但名稱含世界前綴應視為 CUSTOM
        if (lowerName.startsWith("world_galactifun") || lowerName.contains("galactifun")) {
            return WorldCategory.CUSTOM;
        }
        if (environmentName != null) {
            String env = environmentName.trim().toUpperCase(Locale.ROOT);
            if (env.equals("NETHER")) {
                return WorldCategory.NETHER;
            }
            if (env.equals("THE_END")) {
                return WorldCategory.THE_END;
            }
        }
        return WorldCategory.CUSTOM;
    }

    public static Set<String> standardBiomePool(WorldCategory category) {
        return switch (category) {
            case OVERWORLD -> OVERWORLD_BIOMES;
            case NETHER -> NETHER_BIOMES;
            case THE_END -> END_BIOMES;
            case CUSTOM -> Collections.emptySet();
        };
    }

    /**
     * 計算生態域種類探索完成度百分比（保留 1 位小數）；{@link WorldCategory#CUSTOM} 回傳 {@code -1.0}。
     */
    public static double computeBiomeCoveragePercent(WorldCategory category, Set<String> discoveredBiomeKeys) {
        Set<String> pool = standardBiomePool(category);
        if (pool.isEmpty()) {
            return -1.0;
        }
        if (discoveredBiomeKeys == null || discoveredBiomeKeys.isEmpty()) {
            return 0.0;
        }
        int matched = 0;
        for (String key : discoveredBiomeKeys) {
            if (key != null && pool.contains(normalizeBiomeKey(key))) {
                matched++;
            }
        }
        return Math.round((matched * 1000.0) / pool.size()) / 10.0;
    }

    public static List<String> listUndiscoveredBiomes(WorldCategory category, Set<String> discoveredBiomeKeys) {
        Set<String> pool = standardBiomePool(category);
        if (pool.isEmpty()) {
            return List.of();
        }
        Set<String> normalized = new LinkedHashSet<>();
        if (discoveredBiomeKeys != null) {
            for (String k : discoveredBiomeKeys) {
                if (k != null) {
                    normalized.add(normalizeBiomeKey(k));
                }
            }
        }
        List<String> missing = new ArrayList<>();
        for (String candidate : pool) {
            if (!normalized.contains(candidate)) {
                missing.add(candidate);
            }
        }
        Collections.sort(missing);
        return missing;
    }

    public static String normalizeBiomeKey(@Nullable String raw) {
        if (raw == null || raw.isBlank()) {
            return "unknown";
        }
        String trimmed = raw.trim().toLowerCase(Locale.ROOT);
        int colon = trimmed.indexOf(':');
        if (colon >= 0 && trimmed.startsWith("minecraft:")) {
            return trimmed.substring(colon + 1);
        }
        return trimmed;
    }

    /**
     * 判斷方塊材質是否屬於計入「每週建築方塊變動量」的建築性方塊（排除農作物、草花、樹苗、樹葉、火把與鷹架等雜訊）。
     */
    public static boolean isArchitecturalBlockName(@Nullable String materialName) {
        if (materialName == null || materialName.isBlank()) {
            return false;
        }
        String upper = materialName.trim().toUpperCase(Locale.ROOT);
        if (NON_ARCHITECTURAL_EXACT.contains(upper)) {
            return false;
        }
        if (upper.endsWith("_SAPLING")
                || upper.endsWith("_PROPAGULE")
                || upper.endsWith("_LEAVES")
                || upper.endsWith("_TULIP")
                || upper.endsWith("_CORAL")
                || upper.endsWith("_CORAL_FAN")
                || upper.endsWith("_CORAL_WALL_FAN")) {
            return false;
        }
        return true;
    }

    public static boolean passesPrivacyThreshold(int totalActivity, int minThreshold) {
        return totalActivity >= Math.max(1, minThreshold);
    }

    public static boolean canRecordVisit(@Nullable Long lastVisitEpochMs, long nowEpochMs, long cooldownMs) {
        if (lastVisitEpochMs == null) {
            return true;
        }
        return (nowEpochMs - lastVisitEpochMs) >= Math.max(0L, cooldownMs);
    }

    /**
     * 依已探索格網座標計算八方位象限探索分佈，回傳最空曠的未開發拓荒方向建議。
     */
    public static List<FrontierHint> computeFrontierHints(List<int[]> exploredCellCoords, int cellSize) {
        if (exploredCellCoords == null || exploredCellCoords.isEmpty()) {
            return List.of(
                    new FrontierHint("NE", "東北邊境", 0, 0, cellSize * 8),
                    new FrontierHint("NW", "西北邊境", 0, 0, cellSize * 8),
                    new FrontierHint("SE", "東南邊境", 0, 0, cellSize * 8),
                    new FrontierHint("SW", "西南邊境", 0, 0, cellSize * 8)
            );
        }
        // 4 象限統計：NE (x>=0,z<0), SE (x>=0,z>=0), SW (x<0,z>=0), NW (x<0,z<0)
        String[] codes = {"NE", "SE", "SW", "NW"};
        String[] labels = {"東北邊境", "東南邊境", "西南邊境", "西北邊境"};
        int[] counts = new int[4];
        int[] maxDistBlocks = new int[4];

        for (int[] c : exploredCellCoords) {
            int cx = c[0];
            int cz = c[1];
            int idx;
            if (cx >= 0 && cz < 0) idx = 0;
            else if (cx >= 0) idx = 1;
            else if (cz >= 0) idx = 2;
            else idx = 3;
            counts[idx]++;
            int dist = (int) Math.round(Math.hypot(cellCenterBlock(cx, cellSize), cellCenterBlock(cz, cellSize)));
            if (dist > maxDistBlocks[idx]) {
                maxDistBlocks[idx] = dist;
            }
        }

        int total = exploredCellCoords.size();
        List<FrontierHint> hints = new ArrayList<>(4);
        for (int i = 0; i < 4; i++) {
            double share = Math.round((counts[i] * 1000.0) / total) / 10.0;
            int suggestedStart = Math.max(cellSize * 4, ((maxDistBlocks[i] / 256) + 1) * 256);
            hints.add(new FrontierHint(codes[i], labels[i], counts[i], share, suggestedStart));
        }
        hints.sort((a, b) -> {
            int cmp = Integer.compare(a.exploredCells(), b.exploredCells());
            return cmp != 0 ? cmp : Integer.compare(a.suggestedDistanceBlocks(), b.suggestedDistanceBlocks());
        });
        return hints;
    }

    public record FrontierHint(
            String directionCode,
            String labelZh,
            int exploredCells,
            double sharePercent,
            int suggestedDistanceBlocks
    ) {
    }
}
