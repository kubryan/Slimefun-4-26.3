package com.kubryan.sfutilitybridge.elite;

import net.kyori.adventure.bossbar.BossBar;

/**
 * 菁英怪星級（★1～★4）。
 */
public enum EliteTier {
    STAR_1(1, "★ 菁英", "&a", 1.7, 1.25, 1, 2, BossBar.Color.GREEN),
    STAR_2(2, "★★ 精銳", "&9", 2.5, 1.50, 2, 3, BossBar.Color.BLUE),
    STAR_3(3, "★★★ 霸主", "&5", 3.8, 1.85, 2, 4, BossBar.Color.PURPLE),
    STAR_4(4, "★★★★ 災厄", "&6", 5.2, 2.25, 3, 5, BossBar.Color.YELLOW);

    private final int stars;
    private final String titlePrefix;
    private final String colorCode;
    private final double healthMultiplier;
    private final double rawDamageMultiplier;
    private final int affixCount;
    private final int expMultiplier;
    private final BossBar.Color barColor;

    EliteTier(
            int stars,
            String titlePrefix,
            String colorCode,
            double healthMultiplier,
            double rawDamageMultiplier,
            int affixCount,
            int expMultiplier,
            BossBar.Color barColor
    ) {
        this.stars = stars;
        this.titlePrefix = titlePrefix;
        this.colorCode = colorCode;
        this.healthMultiplier = healthMultiplier;
        this.rawDamageMultiplier = rawDamageMultiplier;
        this.affixCount = affixCount;
        this.expMultiplier = expMultiplier;
        this.barColor = barColor;
    }

    public int getStars() {
        return stars;
    }

    public String getTitlePrefix() {
        return titlePrefix;
    }

    public String getColorCode() {
        return colorCode;
    }

    public double getHealthMultiplier() {
        return healthMultiplier;
    }

    public double getRawDamageMultiplier() {
        return rawDamageMultiplier;
    }

    public int getAffixCount() {
        return affixCount;
    }

    public int getExpMultiplier() {
        return expMultiplier;
    }

    public BossBar.Color getBarColor() {
        return barColor;
    }

    public static EliteTier fromStars(int stars) {
        return switch (Math.clamp(stars, 1, 4)) {
            case 1 -> STAR_1;
            case 2 -> STAR_2;
            case 3 -> STAR_3;
            default -> STAR_4;
        };
    }

    /**
     * 依世界階級（0..5）與隨機值（0..1）決定自然轉換的菁英星級。
     */
    public static EliteTier rollForWorldTier(int worldTier, double unitRandom01) {
        double r = Math.clamp(unitRandom01, 0.0, 0.999999);
        int wt = Math.max(0, worldTier);
        double p4 = Math.min(0.25, 0.02 + wt * 0.05);
        double p3 = Math.min(0.35, 0.10 + wt * 0.07);
        double p2 = Math.min(0.40, 0.28 + wt * 0.04);
        if (r < p4) {
            return STAR_4;
        }
        if (r < p4 + p3) {
            return STAR_3;
        }
        if (r < p4 + p3 + p2) {
            return STAR_2;
        }
        return STAR_1;
    }
}
