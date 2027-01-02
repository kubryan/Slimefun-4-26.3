package com.kubryan.sfutilitybridge.music.provider;

import com.kubryan.sfutilitybridge.music.MusicConfig;
import com.kubryan.sfutilitybridge.music.MusicContextProvider;
import com.kubryan.sfutilitybridge.music.MusicModels;
import org.bukkit.block.Biome;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Supplier;

/**
 * 生態域自動 BGM 提供者（{@code priority = 120}）：
 * 低於動態事件（釣魚／雷雨／下雨 = 130）與領地（200），高於日夜（100）與世界預設（10）。
 * <p>
 * 同時支援精確原版生態域鍵名（例如 {@code cherry_grove}、{@code bamboo_jungle}、{@code deep_dark}、{@code lush_caves}）
 * 與語義群組別名（{@code ocean}、{@code beach}、{@code snowy}、{@code desert}、{@code badlands}、{@code jungle}、{@code swamp}），
 * 讓同類地形不需逐一列舉十幾個變體即可共享專屬曲目或歌單（{@code playlist:<id>}）。
 */
public final class BiomeMusicProvider implements MusicContextProvider {

    private final Supplier<MusicConfig> configSupplier;

    public BiomeMusicProvider(Supplier<MusicConfig> configSupplier) {
        this.configSupplier = configSupplier;
    }

    @Override
    public String id() {
        return "biome";
    }

    @Override
    public int priority() {
        return 120;
    }

    @Override
    public @Nullable MusicModels.MusicContextMatch match(Player player) {
        if (player == null || player.getWorld() == null) {
            return null;
        }
        MusicConfig cfg = configSupplier.get();
        if (cfg == null || !cfg.biomeContextEnabled() || cfg.biomeTrackMap().isEmpty()) {
            return null;
        }
        Biome biome = player.getLocation().getBlock().getBiome();
        if (biome == null) {
            return null;
        }
        String key = biome.getKey().getKey().toLowerCase(Locale.ROOT);
        return resolveBiomeMatch(key, cfg.biomeTrackMap());
    }

    /**
     * 純邏輯生態域 BGM 比對器（先比對精確鍵名，再依序回退語義群組鍵名），供 JUnit 5 離線測試直接驗證。
     */
    public static @Nullable MusicModels.MusicContextMatch resolveBiomeMatch(
            @Nullable String rawBiomeKey,
            @Nullable Map<String, String> biomeTracks
    ) {
        if (rawBiomeKey == null || rawBiomeKey.isBlank() || biomeTracks == null || biomeTracks.isEmpty()) {
            return null;
        }
        String key = normalizeBiomeKey(rawBiomeKey);
        String exact = nonBlank(biomeTracks.get(key));
        if (exact != null) {
            return new MusicModels.MusicContextMatch("biome", "biome:" + key, exact, true);
        }
        for (String group : resolveSemanticGroups(key)) {
            String grouped = nonBlank(biomeTracks.get(group));
            if (grouped != null) {
                return new MusicModels.MusicContextMatch("biome", "biome:" + group, grouped, true);
            }
        }
        return null;
    }

    public static String normalizeBiomeKey(String raw) {
        String s = raw.trim().toLowerCase(Locale.ROOT);
        int colon = s.indexOf(':');
        return (colon >= 0) ? s.substring(colon + 1) : s;
    }

    /**
     * 將 Minecraft 生態域變體映射到可讀語義群組鍵名（依特異性由高到低）。
     */
    public static List<String> resolveSemanticGroups(String biomeKey) {
        if (biomeKey.contains("cherry")) {
            return List.of("cherry_grove");
        }
        if (biomeKey.contains("bamboo")) {
            return List.of("bamboo_jungle", "jungle");
        }
        if (biomeKey.contains("deep_dark")) {
            return List.of("deep_dark");
        }
        if (biomeKey.contains("lush_caves")) {
            return List.of("lush_caves");
        }
        if (biomeKey.contains("mangrove") || biomeKey.contains("swamp")) {
            return List.of("swamp");
        }
        if (biomeKey.contains("jungle")) {
            return List.of("jungle");
        }
        if (biomeKey.contains("badlands")) {
            return List.of("badlands", "desert");
        }
        if (biomeKey.contains("desert")) {
            return List.of("desert");
        }
        if (biomeKey.contains("ocean")) {
            return List.of("ocean");
        }
        if (biomeKey.contains("beach") || biomeKey.contains("stony_shore")) {
            return List.of("beach", "ocean");
        }
        if (biomeKey.contains("snowy")
                || biomeKey.contains("frozen")
                || biomeKey.contains("ice_spikes")
                || biomeKey.contains("grove")
                || biomeKey.contains("jagged_peaks")) {
            return List.of("snowy");
        }
        return List.of();
    }

    private static @Nullable String nonBlank(@Nullable String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        return raw.trim();
    }
}
