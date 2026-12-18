package com.kubryan.sfutilitybridge.apotheosis;

import org.bukkit.Material;
import org.bukkit.block.Block;

/**
 * 附魔台三屬性純計算模型（力量 Eterna、奧秘 Arcana、穩定 Stability）。
 */
public record EnchantingTableStats(
        int power,
        int maxPower,
        int arcana,
        int stability,
        int bookshelfCount,
        int arcanaBlockCount,
        int stabilityBlockCount
) {

    public int effectiveLevelCap() {
        return Math.max(30, Math.min(maxPower, Math.max(30, power)));
    }

    public boolean unlocksSpecialEnchants(int threshold) {
        return power >= threshold;
    }

    /**
     * 依穩定度計算詛咒殘留係數（穩定 100 → 0.0 完全抵銷詛咒）。
     */
    public double curseSurvivalFactor() {
        return Math.clamp(1.0 - (stability / 100.0), 0.0, 1.0);
    }

    /**
     * 依奧秘與力量計算額外觸發特殊附魔的機率（0.0 ~ 0.65）。
     */
    public double specialEnchantBonusChance(int unlockThreshold) {
        if (power < unlockThreshold) {
            return 0.0;
        }
        double base = 0.12 + ((power - unlockThreshold) * 0.01);
        double arcanaBoost = (arcana / 100.0) * 0.35;
        return Math.clamp(base + arcanaBoost, 0.0, 0.65);
    }

    public static EnchantingTableStats scanAround(Block tableBlock, int maxPower) {
        double powerAcc = 0.0;
        double arcanaAcc = 0.0;
        double stabAcc = 0.0;
        int shelves = 0;
        int arcBlocks = 0;
        int stabBlocks = 0;

        for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
                if (dx == 0 && dz == 0) {
                    continue;
                }
                for (int dy = 0; dy <= 2; dy++) {
                    Material mat = tableBlock.getRelative(dx, dy, dz).getType();
                    double p = powerContribution(mat);
                    if (p > 0.0) {
                        powerAcc += p;
                        shelves++;
                    }
                    double a = arcanaContribution(mat);
                    if (a > 0.0) {
                        arcanaAcc += a;
                        arcBlocks++;
                    }
                    double s = stabilityContribution(mat);
                    if (s > 0.0) {
                        stabAcc += s;
                        stabBlocks++;
                    }
                }
            }
        }
        return fromRawTotals(powerAcc, arcanaAcc, stabAcc, shelves, arcBlocks, stabBlocks, maxPower);
    }

    /**
     * 純 Java 工廠（便於 JUnit 5 單元測試）。
     */
    public static EnchantingTableStats fromRawTotals(
            double rawPower,
            double rawArcana,
            double rawStability,
            int shelves,
            int arcBlocks,
            int stabBlocks,
            int maxPower
    ) {
        int clampedMax = Math.max(30, maxPower);
        int p = (int) Math.min(clampedMax, Math.round(Math.max(0.0, rawPower)));
        int a = (int) Math.min(100, Math.round(Math.max(0.0, rawArcana)));
        int s = (int) Math.min(100, Math.round(Math.max(0.0, rawStability)));
        return new EnchantingTableStats(p, clampedMax, a, s, shelves, arcBlocks, stabBlocks);
    }

    public static double powerContribution(Material mat) {
        if (mat == null) return 0.0;
        return switch (mat) {
            case BOOKSHELF -> 2.0;
            case CHISELED_BOOKSHELF -> 2.5;
            case LECTERN -> 1.5;
            default -> 0.0;
        };
    }

    public static double arcanaContribution(Material mat) {
        if (mat == null) return 0.0;
        String name = mat.name();
        if (name.endsWith("_CANDLE") || mat == Material.CANDLE) {
            return 2.5;
        }
        return switch (mat) {
            case AMETHYST_CLUSTER -> 4.0;
            case AMETHYST_BLOCK, BUDDING_AMETHYST -> 2.0;
            case SKELETON_SKULL, WITHER_SKELETON_SKULL, ZOMBIE_HEAD, CREEPER_HEAD, PLAYER_HEAD, PIGLIN_HEAD -> 6.0;
            case DRAGON_HEAD -> 12.0;
            default -> 0.0;
        };
    }

    public static double stabilityContribution(Material mat) {
        if (mat == null) return 0.0;
        return switch (mat) {
            case OBSIDIAN -> 3.0;
            case CRYING_OBSIDIAN -> 5.0;
            case NETHERITE_BLOCK -> 15.0;
            default -> 0.0;
        };
    }
}
