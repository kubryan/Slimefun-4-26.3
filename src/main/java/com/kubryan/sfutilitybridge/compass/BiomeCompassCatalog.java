package com.kubryan.sfutilitybridge.compass;

import com.kubryan.sfutilitybridge.waypoint.WaypointManager;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.World;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * 生態域與精選原版遺蹟目標目錄（支援動態 Registry 驗證與量化區域快取鍵）。
 */
public final class BiomeCompassCatalog {

    public enum TargetKind {
        BIOME("生態域", WaypointManager.BIOME_TEMP_PREFIX),
        STRUCTURE("原版遺蹟", WaypointManager.STRUCT_TEMP_PREFIX);

        private final String displayName;
        private final String trackPrefix;

        TargetKind(String displayName, String trackPrefix) {
            this.displayName = displayName;
            this.trackPrefix = trackPrefix;
        }

        public String displayName() {
            return displayName;
        }

        public String trackPrefix() {
            return trackPrefix;
        }
    }

    public record TargetSpec(
            String key,
            TargetKind kind,
            World.Environment environment,
            String displayName,
            Material icon
    ) {
        public String tempTrackId() {
            return kind.trackPrefix() + key;
        }
    }

    private static final List<TargetSpec> ALL_SPECS = List.of(
            // === 主世界生態域 ===
            biome("cherry_grove", World.Environment.NORMAL, "櫻花林", Material.CHERRY_SAPLING),
            biome("lush_caves", World.Environment.NORMAL, "繁茂洞穴", Material.GLOW_BERRIES),
            biome("dripstone_caves", World.Environment.NORMAL, "鐘乳石洞穴", Material.POINTED_DRIPSTONE),
            biome("deep_dark", World.Environment.NORMAL, "深邃黑暗", Material.SCULK),
            biome("swamp", World.Environment.NORMAL, "沼澤", Material.SLIME_BALL),
            biome("mangrove_swamp", World.Environment.NORMAL, "紅樹林沼澤", Material.MANGROVE_PROPAGULE),
            biome("badlands", World.Environment.NORMAL, "惡地", Material.RED_SAND),
            biome("mushroom_fields", World.Environment.NORMAL, "蘑菇島", Material.RED_MUSHROOM),
            biome("ice_spikes", World.Environment.NORMAL, "冰刺平原", Material.PACKED_ICE),
            biome("jungle", World.Environment.NORMAL, "叢林", Material.JUNGLE_SAPLING),
            biome("bamboo_jungle", World.Environment.NORMAL, "竹林", Material.BAMBOO),
            biome("pale_garden", World.Environment.NORMAL, "蒼白花園", Material.PALE_OAK_SAPLING),
            biome("flower_forest", World.Environment.NORMAL, "繁花森林", Material.POPPY),
            biome("warm_ocean", World.Environment.NORMAL, "暖水海洋", Material.TUBE_CORAL),
            biome("desert", World.Environment.NORMAL, "沙漠", Material.SAND),
            biome("snowy_plains", World.Environment.NORMAL, "雪原", Material.SNOWBALL),

            // === 主世界精選原版遺蹟 ===
            struct("ancient_city", World.Environment.NORMAL, "古代城市", Material.ECHO_SHARD),
            struct("trial_chambers", World.Environment.NORMAL, "試煉密室", Material.TRIAL_KEY),
            struct("monument", World.Environment.NORMAL, "海底神殿", Material.PRISMARINE_SHARD),
            struct("mansion", World.Environment.NORMAL, "林地府邸", Material.TOTEM_OF_UNDYING),
            struct("swamp_hut", World.Environment.NORMAL, "沼澤小屋", Material.CAULDRON),
            struct("jungle_pyramid", World.Environment.NORMAL, "叢林神廟", Material.MOSSY_COBBLESTONE),
            struct("desert_pyramid", World.Environment.NORMAL, "沙漠神殿", Material.CHISELED_SANDSTONE),
            struct("pillager_outpost", World.Environment.NORMAL, "掠奪者前哨站", Material.CROSSBOW),
            struct("village_plains", World.Environment.NORMAL, "平原村莊", Material.EMERALD),

            // === 地獄生態域與遺蹟 ===
            biome("crimson_forest", World.Environment.NETHER, "緋紅森林", Material.CRIMSON_FUNGUS),
            biome("warped_forest", World.Environment.NETHER, "扭曲森林", Material.WARPED_FUNGUS),
            biome("basalt_deltas", World.Environment.NETHER, "玄武岩三角洲", Material.BASALT),
            biome("soul_sand_valley", World.Environment.NETHER, "靈魂沙峽谷", Material.SOUL_SAND),
            struct("fortress", World.Environment.NETHER, "地獄堡壘", Material.NETHER_BRICKS),
            struct("bastion_remnant", World.Environment.NETHER, "堡壘遺址", Material.GOLD_BLOCK),

            // === 終界生態域與遺蹟 ===
            biome("end_highlands", World.Environment.THE_END, "終界高地", Material.CHORUS_FRUIT),
            biome("end_barrens", World.Environment.THE_END, "終界荒地", Material.END_STONE),
            struct("end_city", World.Environment.THE_END, "終界城", Material.PURPUR_BLOCK)
    );

    private BiomeCompassCatalog() {
    }

    private static TargetSpec biome(String key, World.Environment env, String displayName, Material icon) {
        return new TargetSpec(key, TargetKind.BIOME, env, displayName, icon);
    }

    private static TargetSpec struct(String key, World.Environment env, String displayName, Material icon) {
        return new TargetSpec(key, TargetKind.STRUCTURE, env, displayName, icon);
    }

    public static List<TargetSpec> allSpecs() {
        return ALL_SPECS;
    }

    /**
     * 純邏輯篩選（供 JUnit 5 離線測試）。
     */
    public static List<TargetSpec> filterSpecs(
            List<TargetSpec> source,
            TargetKind kind,
            World.Environment environment,
            Set<String> disabledKeys
    ) {
        List<TargetSpec> out = new ArrayList<>();
        for (TargetSpec spec : source) {
            if (spec.kind() == kind
                    && spec.environment() == environment
                    && (disabledKeys == null || !disabledKeys.contains(spec.key().toLowerCase(Locale.ROOT)))) {
                out.add(spec);
            }
        }
        return out;
    }

    /**
     * 以目前伺服器 Registry 核對有效鍵值，避免未來版本更名造成崩潰。
     */
    public static List<TargetSpec> getAvailableTargets(
            TargetKind kind,
            World.Environment environment,
            Set<String> disabledKeys
    ) {
        List<TargetSpec> filtered = filterSpecs(ALL_SPECS, kind, environment, disabledKeys);
        List<TargetSpec> verified = new ArrayList<>(filtered.size());
        for (TargetSpec spec : filtered) {
            NamespacedKey nk = NamespacedKey.minecraft(spec.key());
            boolean exists = (kind == TargetKind.BIOME)
                    ? (Registry.BIOME.get(nk) != null)
                    : (Registry.STRUCTURE.get(nk) != null);
            if (exists) {
                verified.add(spec);
            }
        }
        return verified;
    }

    /**
     * 量化區域快取鍵（將玩家座標對齊至 128×128 格網格，降低重複查詢開銷）。
     */
    public static String buildCacheKey(String worldName, TargetSpec spec, int originX, int originZ) {
        return worldName + "|" + spec.kind().name() + ":" + spec.key()
                + "|" + (originX >> 7) + "," + (originZ >> 7);
    }

    public static int remainingCooldownSeconds(@Nullable Long lastSearchMs, long nowMs, long cooldownMs) {
        if (lastSearchMs == null || cooldownMs <= 0L) {
            return 0;
        }
        long elapsed = nowMs - lastSearchMs;
        if (elapsed >= cooldownMs) {
            return 0;
        }
        return (int) Math.max(1L, (cooldownMs - elapsed + 999L) / 1000L);
    }
}
