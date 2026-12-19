package com.kubryan.sfutilitybridge.affix;

import net.kyori.adventure.text.format.NamedTextColor;

import java.util.Locale;

/**
 * 裝備詞綴稀有度階級（5 階）。
 */
public enum AffixRarity {
    COMMON("common", "普通", "&7", 1, 1, 0, 1, 1.00, 45),
    UNCOMMON("uncommon", "精良", "&a", 1, 2, 0, 1, 1.25, 30),
    RARE("rare", "稀有", "&9", 2, 2, 1, 2, 1.55, 16),
    EPIC("epic", "史詩", "&5", 2, 3, 1, 3, 1.90, 7),
    MYTHIC("mythic", "神話", "&6", 3, 3, 2, 3, 2.30, 2);

    private final String id;
    private final String displayName;
    private final String colorCode;
    private final int minAffixes;
    private final int maxAffixes;
    private final int minSockets;
    private final int maxSockets;
    private final double valueMultiplier;
    private final int defaultWeight;

    AffixRarity(
            String id,
            String displayName,
            String colorCode,
            int minAffixes,
            int maxAffixes,
            int minSockets,
            int maxSockets,
            double valueMultiplier,
            int defaultWeight
    ) {
        this.id = id;
        this.displayName = displayName;
        this.colorCode = colorCode;
        this.minAffixes = minAffixes;
        this.maxAffixes = maxAffixes;
        this.minSockets = minSockets;
        this.maxSockets = maxSockets;
        this.valueMultiplier = valueMultiplier;
        this.defaultWeight = defaultWeight;
    }

    public String getId() {
        return id;
    }

    public String getDisplayName() {
        return displayName;
    }

    public String getColorCode() {
        return colorCode;
    }

    public String getColoredName() {
        return colorCode + displayName;
    }

    public NamedTextColor toAdventureColor() {
        return switch (this) {
            case COMMON -> NamedTextColor.GRAY;
            case UNCOMMON -> NamedTextColor.GREEN;
            case RARE -> NamedTextColor.BLUE;
            case EPIC -> NamedTextColor.DARK_PURPLE;
            case MYTHIC -> NamedTextColor.GOLD;
        };
    }

    public int toRgbHex() {
        return switch (this) {
            case COMMON -> 0xAAAAAA;
            case UNCOMMON -> 0x55FF55;
            case RARE -> 0x5588FF;
            case EPIC -> 0xAA44FF;
            case MYTHIC -> 0xFFAA00;
        };
    }

    public boolean hasLootBeam() {
        return this == RARE || this == EPIC || this == MYTHIC;
    }

    public double getBeamHeight() {
        return switch (this) {
            case RARE -> 2.4;
            case EPIC -> 3.2;
            case MYTHIC -> 4.2;
            default -> 0.0;
        };
    }

    public int getMinAffixes() {
        return minAffixes;
    }

    public int getMaxAffixes() {
        return maxAffixes;
    }

    public int getMinSockets() {
        return minSockets;
    }

    public int getMaxSockets() {
        return maxSockets;
    }

    public double getValueMultiplier() {
        return valueMultiplier;
    }

    public int getDefaultWeight() {
        return defaultWeight;
    }

    public static AffixRarity fromId(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String key = raw.trim().toLowerCase(Locale.ROOT);
        for (AffixRarity rarity : values()) {
            if (rarity.id.equals(key) || rarity.name().equalsIgnoreCase(key)) {
                return rarity;
            }
        }
        return null;
    }
}
