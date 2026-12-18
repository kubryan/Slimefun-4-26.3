package com.kubryan.sfutilitybridge.affix;

import java.util.Locale;

/**
 * 寶石 5 階純度（3 顆同種同純度可於工作台 3 合 1 升階）。
 */
public enum GemPurity {
    CRACKED("cracked", "裂紋", "&7", 0.45, 0),
    FLAWED("flawed", "瑕疵", "&a", 0.70, 1),
    NORMAL("normal", "普通", "&9", 1.00, 2),
    FLAWLESS("flawless", "無瑕", "&5", 1.35, 3),
    PERFECT("perfect", "完美", "&6", 1.80, 4);

    private final String id;
    private final String displayName;
    private final String colorCode;
    private final double valueFactor;
    private final int tierIndex;

    GemPurity(String id, String displayName, String colorCode, double valueFactor, int tierIndex) {
        this.id = id;
        this.displayName = displayName;
        this.colorCode = colorCode;
        this.valueFactor = valueFactor;
        this.tierIndex = tierIndex;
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

    public double getValueFactor() {
        return valueFactor;
    }

    public int getTierIndex() {
        return tierIndex;
    }

    public GemPurity nextTier() {
        GemPurity[] all = values();
        return (tierIndex + 1 < all.length) ? all[tierIndex + 1] : null;
    }

    public static GemPurity fromId(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String key = raw.trim().toLowerCase(Locale.ROOT);
        for (GemPurity purity : values()) {
            if (purity.id.equals(key) || purity.name().equalsIgnoreCase(key)) {
                return purity;
            }
        }
        return null;
    }
}
