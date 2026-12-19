package com.kubryan.sfutilitybridge.elite;

import com.kubryan.sfutilitybridge.affix.AffixRarity;
import org.bukkit.Material;

import java.util.List;

/**
 * Apotheosis 1.21 風格「個人 5 階世界階級」（Haven / Frontier / Ascent / Summit / Pinnacle）。
 * 純 Java 列舉與規則判定（零 Paper Registry 依賴，便於 JUnit 5 單元測試）。
 */
public enum PersonalWorldTier {
    HAVEN(0, "haven", "避風港", "&7", Material.OAK_SAPLING,
            1.00, 0.00, 0.00,
            "預設開放（安全輕鬆）"),
    FRONTIER(1, "frontier", "邊境", "&a", Material.IRON_SWORD,
            1.15, 0.35, 0.02,
            "穿戴精良+詞綴裝 ×1 或 進入地獄"),
    ASCENT(2, "ascent", "攀升", "&9", Material.DIAMOND_SWORD,
            1.30, 0.70, 0.04,
            "穿戴稀有+詞綴裝 ×2 或 進入終界"),
    SUMMIT(3, "summit", "巔峰", "&5", Material.END_CRYSTAL,
            1.50, 1.10, 0.06,
            "穿戴史詩+詞綴裝 ×3 或 擊殺終界龍"),
    PINNACLE(4, "pinnacle", "頂點", "&6&l", Material.NETHER_STAR,
            1.75, 1.60, 0.10,
            "穿戴史詩+×4（含神話×1）或 擊殺凋靈");

    private final int level;
    private final String id;
    private final String displayName;
    private final String colorCode;
    private final Material icon;
    private final double incomingMonsterDamageMult;
    private final double rarityBiasBonus;
    private final double extraEssenceChance;
    private final String unlockHint;

    PersonalWorldTier(
            int level,
            String id,
            String displayName,
            String colorCode,
            Material icon,
            double incomingMonsterDamageMult,
            double rarityBiasBonus,
            double extraEssenceChance,
            String unlockHint
    ) {
        this.level = level;
        this.id = id;
        this.displayName = displayName;
        this.colorCode = colorCode;
        this.icon = icon;
        this.incomingMonsterDamageMult = incomingMonsterDamageMult;
        this.rarityBiasBonus = rarityBiasBonus;
        this.extraEssenceChance = extraEssenceChance;
        this.unlockHint = unlockHint;
    }

    public int getLevel() { return level; }
    public String getId() { return id; }
    public String getDisplayName() { return displayName; }
    public String getColorCode() { return colorCode; }
    public String getColoredName() { return colorCode + "T" + level + " " + displayName; }
    public Material getIcon() { return icon; }
    public double getIncomingMonsterDamageMult() { return incomingMonsterDamageMult; }
    public double getRarityBiasBonus() { return rarityBiasBonus; }
    public double getExtraEssenceChance() { return extraEssenceChance; }
    public String getUnlockHint() { return unlockHint; }

    public static PersonalWorldTier fromLevel(int level) {
        int clamped = Math.clamp(level, 0, values().length - 1);
        return values()[clamped];
    }

    /**
     * 最終有效階級：取「個人自選階級」與「當前世界／星球基礎階級」較高者（避免數值膨脹失控）。
     */
    public static int mergeEffectiveTier(int personalTier, int worldBaseTier) {
        return Math.max(Math.max(0, personalTier), Math.max(0, worldBaseTier));
    }

    /**
     * 依目前穿戴詞綴裝稀有度清單，計算最高可解鎖的個人階級（0..4）。
     */
    public static int computeGearUnlockedMaxTier(List<AffixRarity> equippedRarities) {
        if (equippedRarities == null || equippedRarities.isEmpty()) {
            return 0;
        }
        int uncommonPlus = 0;
        int rarePlus = 0;
        int epicPlus = 0;
        int mythicCount = 0;
        for (AffixRarity r : equippedRarities) {
            if (r == null) {
                continue;
            }
            if (r.ordinal() >= AffixRarity.UNCOMMON.ordinal()) {
                uncommonPlus++;
            }
            if (r.ordinal() >= AffixRarity.RARE.ordinal()) {
                rarePlus++;
            }
            if (r.ordinal() >= AffixRarity.EPIC.ordinal()) {
                epicPlus++;
            }
            if (r == AffixRarity.MYTHIC) {
                mythicCount++;
            }
        }
        if (epicPlus >= 4 && mythicCount >= 1) {
            return 4;
        }
        if (epicPlus >= 3) {
            return 3;
        }
        if (rarePlus >= 2) {
            return 2;
        }
        if (uncommonPlus >= 1) {
            return 1;
        }
        return 0;
    }

    public static boolean isTierUnlocked(int bitmask, int tierLevel) {
        if (tierLevel <= 0) {
            return true;
        }
        return (bitmask & (1 << tierLevel)) != 0;
    }

    public static int unlockUpTo(int currentMask, int maxTierLevel) {
        int mask = currentMask | 1;
        for (int t = 1; t <= Math.clamp(maxTierLevel, 0, 4); t++) {
            mask |= (1 << t);
        }
        return mask;
    }
}
