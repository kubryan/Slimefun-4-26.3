package com.kubryan.sfutilitybridge.gourmet;

import org.bukkit.Material;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;

/**
 * 美食料理圖鑑收錄來源（嚴格不包含原版食物）。
 * 權重 {@link #priority()} 越高者越優先歸類，避免同一 Slimefun ID 重複出現於 {@link #SLIMEFUN}。
 */
public enum GourmetSource {

    FISHING("fishing", "生態魚料理", Material.COOKED_SALMON, null, 100),
    EXOTIC_GARDEN("exotic-garden", "ExoticGarden", Material.SWEET_BERRIES, "ExoticGarden", 90),
    GASTRONOMICON("gastronomicon", "Gastronomicon", Material.MUSHROOM_STEW, "Gastronomicon", 80),
    BREWERY_MENU("brewery-menu", "BreweryMenu", Material.HONEY_BOTTLE, "BreweryMenu", 70),
    SLIMEFUN("slimefun", "Slimefun 食物", Material.COOKED_BEEF, null, 10);

    private final String configKey;
    private final String displayName;
    private final Material icon;
    private final @Nullable String requiredPlugin;
    private final int priority;

    GourmetSource(String configKey, String displayName, Material icon, @Nullable String requiredPlugin, int priority) {
        this.configKey = configKey;
        this.displayName = displayName;
        this.icon = icon;
        this.requiredPlugin = requiredPlugin;
        this.priority = priority;
    }

    public String configKey() {
        return configKey;
    }

    public String displayName() {
        return displayName;
    }

    public Material icon() {
        return icon;
    }

    public @Nullable String requiredPlugin() {
        return requiredPlugin;
    }

    public int priority() {
        return priority;
    }

    public static @Nullable GourmetSource parse(@Nullable String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String norm = raw.trim().toUpperCase(Locale.ROOT).replace('-', '_');
        for (GourmetSource src : values()) {
            if (src.name().equals(norm) || src.configKey.equalsIgnoreCase(raw.trim())) {
                return src;
            }
        }
        return null;
    }
}
