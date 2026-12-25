package com.kubryan.sfutilitybridge.compass;

import org.bukkit.configuration.file.FileConfiguration;

import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/**
 * 生態域指南針設定快照（對應 {@code gameplay/biome-compass.yml}）。
 */
public record BiomeCompassConfig(
        boolean enabled,
        int cooldownSeconds,
        int biomeSearchRadius,
        int structureSearchRadius,
        int maxConcurrentSearches,
        int resultCacheSeconds,
        int biomeStepHorizontal,
        int biomeStepVertical,
        Set<String> disabledTargets
) {

    public static BiomeCompassConfig from(FileConfiguration cfg) {
        String p = "biome-compass.";
        Set<String> disabled = new HashSet<>();
        for (String raw : cfg.getStringList(p + "disabled-targets")) {
            if (raw != null && !raw.isBlank()) {
                disabled.add(raw.trim().toLowerCase(Locale.ROOT));
            }
        }
        return new BiomeCompassConfig(
                cfg.getBoolean(p + "enabled", true),
                Math.clamp(cfg.getInt(p + "cooldown-seconds", 10), 1, 300),
                Math.clamp(cfg.getInt(p + "biome-search-radius", 4000), 256, 12000),
                Math.clamp(cfg.getInt(p + "structure-search-radius", 3200), 256, 10000),
                Math.clamp(cfg.getInt(p + "max-concurrent-searches", 2), 1, 8),
                Math.clamp(cfg.getInt(p + "result-cache-seconds", 60), 0, 600),
                Math.clamp(cfg.getInt(p + "biome-step-horizontal", 32), 8, 128),
                Math.clamp(cfg.getInt(p + "biome-step-vertical", 32), 8, 64),
                Set.copyOf(disabled)
        );
    }

    public long cooldownMs() {
        return cooldownSeconds * 1000L;
    }

    public long resultCacheMs() {
        return resultCacheSeconds * 1000L;
    }
}
