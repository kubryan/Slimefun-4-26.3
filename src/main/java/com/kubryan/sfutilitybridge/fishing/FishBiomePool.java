package com.kubryan.sfutilitybridge.fishing;

import org.bukkit.World;
import org.bukkit.block.Biome;

import java.util.Locale;

/**
 * 生態釣魚七大魚池（依浮標所在世界與生態域判定；Galactifun 星球預留介面）。
 */
public enum FishBiomePool {
    OCEAN("ocean", "海洋", "&b"),
    RIVER("river", "河流", "&3"),
    SWAMP("swamp", "沼澤／紅樹林", "&2"),
    SNOW("snow", "雪地／冰洋", "&f"),
    CAVE("cave", "洞穴水體", "&7"),
    NETHER("nether", "地獄熔岩", "&c"),
    END("end", "末地虛空水池", "&d");

    private final String id;
    private final String displayName;
    private final String colorCode;

    FishBiomePool(String id, String displayName, String colorCode) {
        this.id = id;
        this.displayName = displayName;
        this.colorCode = colorCode;
    }

    public String getId() { return id; }
    public String getDisplayName() { return displayName; }
    public String getColorCode() { return colorCode; }

    /**
     * 依浮標所在環境、生態域名稱、高度與天空光判定魚池（純 Java 邏輯便於單元測試）。
     */
    public static FishBiomePool resolve(World.Environment env, String biomeKey, int y, int skyLight) {
        if (env == World.Environment.THE_END) {
            return END;
        }
        if (env == World.Environment.NETHER) {
            return NETHER;
        }
        // 地底水體：Y 低於海平面（60）且無天空光
        if (y < 60 && skyLight == 0) {
            return CAVE;
        }
        String b = biomeKey == null ? "" : biomeKey.toLowerCase(Locale.ROOT);
        if (b.contains("swamp") || b.contains("mangrove")) {
            return SWAMP;
        }
        if (b.contains("snow") || b.contains("frozen") || b.contains("ice") || b.contains("grove") || b.contains("peaks")) {
            return SNOW;
        }
        if (b.contains("ocean") || b.contains("beach")) {
            return OCEAN;
        }
        return RIVER;
    }

    public static FishBiomePool resolve(World.Environment env, Biome biome, int y, int skyLight) {
        String key = (biome != null && biome.getKey() != null) ? biome.getKey().getKey() : "";
        return resolve(env, key, y, skyLight);
    }
}
