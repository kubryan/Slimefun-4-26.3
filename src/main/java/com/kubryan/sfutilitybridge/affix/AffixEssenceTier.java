package com.kubryan.sfutilitybridge.affix;

import org.bukkit.Material;

import java.util.Locale;

/**
 * 簡化版 Apotheosis 3 階詞綴拆解材料（支援 4 合 1 升階，降低前期農度與背包格子壓力）。
 */
public enum AffixEssenceTier {
    LOW("low", "&f凡品碎屑", Material.FLINT, 1),
    MID("mid", "&9秘法結晶", Material.PRISMARINE_CRYSTALS, 2),
    HIGH("high", "&6&l神話餘燼", Material.BLAZE_POWDER, 3);

    public static final int UPGRADE_RATIO = 4;

    private final String id;
    private final String displayName;
    private final Material material;
    private final int order;

    AffixEssenceTier(String id, String displayName, Material material, int order) {
        this.id = id;
        this.displayName = displayName;
        this.material = material;
        this.order = order;
    }

    public String getId() {
        return id;
    }

    public String getDisplayName() {
        return displayName;
    }

    public Material getMaterial() {
        return material;
    }

    public int getOrder() {
        return order;
    }

    public AffixEssenceTier nextTier() {
        return switch (this) {
            case LOW -> MID;
            case MID -> HIGH;
            case HIGH -> null;
        };
    }

    public static AffixEssenceTier forRarity(AffixRarity rarity) {
        if (rarity == null) {
            return LOW;
        }
        return switch (rarity) {
            case COMMON, UNCOMMON -> LOW;
            case RARE, EPIC -> MID;
            case MYTHIC -> HIGH;
        };
    }

    public static int defaultYieldForRarity(AffixRarity rarity) {
        if (rarity == null) {
            return 1;
        }
        return switch (rarity) {
            case COMMON -> 1;
            case UNCOMMON -> 2;
            case RARE -> 1;
            case EPIC -> 2;
            case MYTHIC -> 1;
        };
    }

    public static AffixEssenceTier fromId(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String key = raw.trim().toLowerCase(Locale.ROOT);
        if ("none".equals(key)) {
            return null;
        }
        for (AffixEssenceTier t : values()) {
            if (t.id.equals(key) || t.name().toLowerCase(Locale.ROOT).equals(key)) {
                return t;
            }
        }
        return null;
    }
}
