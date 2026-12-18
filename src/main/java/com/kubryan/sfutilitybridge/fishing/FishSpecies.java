package com.kubryan.sfutilitybridge.fishing;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 全 36 種生態收集魚定義（與 {@code fishing-textures/} 的 36 張 32x32 PNG 貼圖一一對應）。
 * 其中 31 條為 Phase 1/2 啟用魚種（含完整 3 條傳說魚），5 條地獄熔岩魚預留給 Phase 3。
 */
public enum FishSpecies {

    // ===== 海洋（8 條） =====
    SHALLOW_HERRING("shallow_herring", "淺灘銀鯡", FishRarity.COMMON, FishBiomePool.OCEAN, Condition.ANY, 18, 42, true),
    REEF_DAMSELFISH("reef_damselfish", "珊瑚礁雀鯛", FishRarity.COMMON, FishBiomePool.OCEAN, Condition.ANY, 12, 28, true),
    KELP_MACKEREL("kelp_mackerel", "海帶青魚", FishRarity.COMMON, FishBiomePool.OCEAN, Condition.ANY, 25, 55, true),
    WAVE_FLYING_FISH("wave_flying_fish", "浪花飛魚", FishRarity.COMMON, FishBiomePool.OCEAN, Condition.ANY, 22, 48, true),
    LANTERN_FISH("lantern_fish", "深水燈籠魚", FishRarity.RARE, FishBiomePool.OCEAN, Condition.DEEP_WATER, 30, 68, true),
    RAIN_SWORDFISH("rain_swordfish", "雨幕旗魚", FishRarity.RARE, FishBiomePool.OCEAN, Condition.RAIN, 90, 210, true),
    MOONTIDE_TUNA("moontide_tuna", "月潮金槍", FishRarity.EPIC, FishBiomePool.OCEAN, Condition.DEEP_NIGHT, 110, 260, true),
    DEEP_SEA_NIGHT_LEGENDARY("deep_sea_night_legendary", "深海夜航者", FishRarity.LEGENDARY, FishBiomePool.OCEAN, Condition.DEEP_NIGHT, 180, 420, true),

    // ===== 河流（6 條） =====
    STREAM_GROUPER("stream_grouper", "溪石斑", FishRarity.COMMON, FishBiomePool.RIVER, Condition.ANY, 15, 36, true),
    REED_CRUCIAN("reed_crucian", "蘆葦鯽", FishRarity.COMMON, FishBiomePool.RIVER, Condition.ANY, 16, 40, true),
    RAINBOW_TROUT("rainbow_trout", "急流虹鱒", FishRarity.COMMON, FishBiomePool.RIVER, Condition.ANY, 28, 65, true),
    NIGHT_CATFISH("night_catfish", "夜巡鯰", FishRarity.RARE, FishBiomePool.RIVER, Condition.NIGHT, 45, 115, true),
    WATERFALL_CARP("waterfall_carp", "瀑布躍鯉", FishRarity.RARE, FishBiomePool.RIVER, Condition.ANY, 38, 88, true),
    STAR_RIVER_EEL("star_river_eel", "星河銀鰻", FishRarity.EPIC, FishBiomePool.RIVER, Condition.NIGHT, 75, 165, true),

    // ===== 沼澤／紅樹林（5 條） =====
    MUD_GOBY("mud_goby", "泥沼彈塗", FishRarity.COMMON, FishBiomePool.SWAMP, Condition.ANY, 10, 24, true),
    RUST_PERCH("rust_perch", "紅樹根鱸", FishRarity.COMMON, FishBiomePool.SWAMP, Condition.ANY, 22, 52, true),
    FIREFLY_TROUT("firefly_trout", "螢火鱂", FishRarity.RARE, FishBiomePool.SWAMP, Condition.NIGHT, 14, 32, true),
    SPORE_PUFFER("spore_puffer", "毒霧河豚", FishRarity.EPIC, FishBiomePool.SWAMP, Condition.RAIN, 26, 60, true),
    SWAMP_GOLD_LEGENDARY("swamp_gold_legendary", "雨沼金鱗", FishRarity.LEGENDARY, FishBiomePool.SWAMP, Condition.RAIN_NIGHT, 140, 320, true),

    // ===== 雪地／冰洋（4 條） =====
    UNDER_ICE_COD("under_ice_cod", "冰下鱈", FishRarity.COMMON, FishBiomePool.SNOW, Condition.ANY, 30, 72, true),
    SNOWFIELD_WHITE_SALMON("snowfield_white_salmon", "雪原白鮭", FishRarity.COMMON, FishBiomePool.SNOW, Condition.ANY, 35, 85, true),
    AURORA_HERRING("aurora_herring", "極光鯡", FishRarity.RARE, FishBiomePool.SNOW, Condition.NIGHT, 24, 58, true),
    BLIZZARD_ICE_DRAGONFISH("blizzard_ice_dragonfish", "暴風雪冰龍魚", FishRarity.EPIC, FishBiomePool.SNOW, Condition.SNOWING, 95, 220, true),

    // ===== 洞穴水體（4 條） =====
    BLIND_CAVE_FISH("blind_cave_fish", "盲洞魚", FishRarity.COMMON, FishBiomePool.CAVE, Condition.ANY, 12, 26, true),
    STONE_SCALE_LOACH("stone_scale_loach", "鐘乳石鰍", FishRarity.COMMON, FishBiomePool.CAVE, Condition.ANY, 18, 42, true),
    GLOWMOSS_CATFISH("glowmoss_catfish", "螢光洞鯰", FishRarity.RARE, FishBiomePool.CAVE, Condition.ANY, 36, 84, true),
    AMETHYST_BASS("amethyst_bass", "紫晶洞魚", FishRarity.EPIC, FishBiomePool.CAVE, Condition.ANY, 48, 118, true),

    // ===== 地獄熔岩（5 條，Phase 3 預留） =====
    MAGMA_CARP("magma_carp", "熔岩小鯉", FishRarity.COMMON, FishBiomePool.NETHER, Condition.LAVA, 25, 58, false),
    BASALT_EEL("basalt_eel", "黑石鰻", FishRarity.COMMON, FishBiomePool.NETHER, Condition.LAVA, 40, 95, false),
    BLAZE_BASS("blaze_bass", "烈焰鱸", FishRarity.RARE, FishBiomePool.NETHER, Condition.LAVA, 48, 112, false),
    SOUL_SAND_CATFISH("soul_sand_catfish", "靈魂沙鯰", FishRarity.RARE, FishBiomePool.NETHER, Condition.LAVA, 55, 130, false),
    WITHER_LAVA_DRAGONFISH("wither_lava_dragonfish", "熔核龍魚", FishRarity.EPIC, FishBiomePool.NETHER, Condition.LAVA, 115, 260, false),

    // ===== 末地虛空水池（4 條） =====
    ENDERMAN_FISH("enderman_fish", "末影小魚", FishRarity.COMMON, FishBiomePool.END, Condition.ANY, 20, 46, true),
    CHORUS_BASS("chorus_bass", "歌萊果鯛", FishRarity.COMMON, FishBiomePool.END, Condition.ANY, 26, 62, true),
    VOID_RAY("void_ray", "虛空浮鰩", FishRarity.EPIC, FishBiomePool.END, Condition.ANY, 90, 210, true),
    VOID_STAR_LEGENDARY("void_star_legendary", "虛空星鯨", FishRarity.LEGENDARY, FishBiomePool.END, Condition.ANY, 220, 520, true);

    public enum Condition {
        ANY("全天候"),
        NIGHT("夜間"),
        RAIN("雨天"),
        SNOWING("降雪／暴風雪"),
        DEEP_WATER("深水 (≥6格)"),
        DEEP_NIGHT("深水＋夜間"),
        RAIN_NIGHT("雨天＋夜間"),
        LAVA("地獄熔岩 (Phase 3)");

        private final String hint;

        Condition(String hint) {
            this.hint = hint;
        }

        public String getHint() {
            return hint;
        }

        public boolean matches(boolean isNight, boolean isRaining, int waterDepth, boolean hasNightMod, boolean hasRainMod, boolean hasDeepMod) {
            return switch (this) {
                case ANY -> true;
                case NIGHT -> isNight || hasNightMod;
                case RAIN, SNOWING -> isRaining || hasRainMod;
                case DEEP_WATER -> waterDepth >= 6 || hasDeepMod;
                case DEEP_NIGHT -> (waterDepth >= 6 || hasDeepMod) && (isNight || hasNightMod);
                case RAIN_NIGHT -> (isRaining || hasRainMod) && (isNight || hasNightMod);
                case LAVA -> false;
            };
        }
    }

    private final String id;
    private final String displayName;
    private final FishRarity rarity;
    private final FishBiomePool pool;
    private final Condition condition;
    private final int minCm;
    private final int maxCm;
    private final boolean active;

    FishSpecies(
            String id,
            String displayName,
            FishRarity rarity,
            FishBiomePool pool,
            Condition condition,
            int minCm,
            int maxCm,
            boolean active
    ) {
        this.id = id;
        this.displayName = displayName;
        this.rarity = rarity;
        this.pool = pool;
        this.condition = condition;
        this.minCm = minCm;
        this.maxCm = maxCm;
        this.active = active;
    }

    public String getId() { return id; }
    public String getDisplayName() { return displayName; }
    public FishRarity getRarity() { return rarity; }
    public FishBiomePool getPool() { return pool; }
    public Condition getCondition() { return condition; }
    public int getMinCm() { return minCm; }
    public int getMaxCm() { return maxCm; }
    public boolean isActive() { return active; }

    public String getColoredName() {
        return rarity.getColorCode() + displayName;
    }

    public String getConditionHint() {
        return pool.getDisplayName() + "・" + condition.getHint();
    }

    public double rollSizeCm(double unitRandom01, boolean giantModule) {
        double r = Math.clamp(unitRandom01, 0.0, 1.0);
        if (giantModule) {
            r = Math.min(1.0, Math.pow(r, 0.65)); // 巨物模組偏大尺寸分佈
        }
        double raw = minCm + (maxCm - minCm) * r;
        return Math.round(raw * 10.0) / 10.0;
    }

    public static List<FishSpecies> getActiveSpecies() {
        List<FishSpecies> list = new ArrayList<>();
        for (FishSpecies s : values()) {
            if (s.active) {
                list.add(s);
            }
        }
        return list;
    }

    public static FishSpecies fromId(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String key = raw.trim().toLowerCase(Locale.ROOT);
        for (FishSpecies s : values()) {
            if (s.id.equals(key) || s.name().equalsIgnoreCase(key)) {
                return s;
            }
        }
        return null;
    }
}
