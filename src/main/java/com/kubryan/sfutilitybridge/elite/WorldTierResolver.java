package com.kubryan.sfutilitybridge.elite;

import org.bukkit.World;

import java.util.function.Function;

/**
 * 世界難度階級解析器：
 * 優先順序為 {@code elite.world-tiers} 手動設定 &gt; {@link GalactifunWorldTierBridge} &gt; 預設 {@code 0}。
 */
public final class WorldTierResolver {

    private final EliteConfig config;
    private final Function<World, Integer> galactifunLookup;

    public WorldTierResolver(EliteConfig config, GalactifunWorldTierBridge galactifunBridge) {
        this(config, world -> galactifunBridge != null ? galactifunBridge.resolveTier(world, config) : null);
    }

    WorldTierResolver(EliteConfig config, Function<World, Integer> galactifunLookup) {
        this.config = config;
        this.galactifunLookup = galactifunLookup;
    }

    public int resolve(World world) {
        if (world == null) {
            return 0;
        }
        return resolveByName(world.getName(), () -> galactifunLookup != null ? galactifunLookup.apply(world) : null);
    }

    /**
     * 純字串版本（便於 JUnit 5 單元測試）。
     */
    public int resolveByName(String worldName, java.util.function.Supplier<Integer> fallbackLookup) {
        Integer manual = config.getManualWorldTier(worldName);
        if (manual != null) {
            return Math.max(0, manual);
        }
        if (fallbackLookup != null) {
            Integer gf = fallbackLookup.get();
            if (gf != null) {
                return Math.max(0, gf);
            }
        }
        return 0;
    }
}
