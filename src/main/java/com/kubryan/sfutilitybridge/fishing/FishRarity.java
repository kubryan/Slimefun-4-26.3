package com.kubryan.sfutilitybridge.fishing;

import org.bukkit.Color;

import java.util.Locale;

/**
 * 生態釣魚魚種等級（稀有度）：統一控制名稱顏色、Lore 顏色與掉落粒子光柱顏色。
 */
public enum FishRarity {
    COMMON("common", "普通", "&f", 65.0, false, Color.WHITE, 0),
    RARE("rare", "稀有", "&a", 26.0, true, Color.fromRGB(85, 255, 85), 1),
    EPIC("epic", "史詩", "&5", 8.75, true, Color.fromRGB(170, 0, 255), 2),
    LEGENDARY("legendary", "傳說", "&6", 0.25, true, Color.fromRGB(255, 200, 30), 3);

    private final String id;
    private final String displayName;
    private final String colorCode;
    private final double defaultWeight;
    private final boolean hasBeam;
    private final Color beamColor;
    private final int priority;

    FishRarity(
            String id,
            String displayName,
            String colorCode,
            double defaultWeight,
            boolean hasBeam,
            Color beamColor,
            int priority
    ) {
        this.id = id;
        this.displayName = displayName;
        this.colorCode = colorCode;
        this.defaultWeight = defaultWeight;
        this.hasBeam = hasBeam;
        this.beamColor = beamColor;
        this.priority = priority;
    }

    public String getId() { return id; }
    public String getDisplayName() { return displayName; }
    public String getColorCode() { return colorCode; }
    public double getDefaultWeight() { return defaultWeight; }
    public boolean hasBeam() { return hasBeam; }
    public Color getBeamColor() { return beamColor; }
    public int getPriority() { return priority; }

    public static FishRarity fromId(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String key = raw.trim().toLowerCase(Locale.ROOT);
        for (FishRarity r : values()) {
            if (r.id.equals(key) || r.name().equalsIgnoreCase(key)) {
                return r;
            }
        }
        return null;
    }
}
