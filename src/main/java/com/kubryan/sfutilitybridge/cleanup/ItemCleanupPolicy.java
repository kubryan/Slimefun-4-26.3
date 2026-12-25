package com.kubryan.sfutilitybridge.cleanup;

import org.jetbrains.annotations.Nullable;

import java.util.Locale;
import java.util.Set;

/**
 * 內建地面清理純邏輯規則（不依賴 Paper Registry 或 Bukkit 實體，便於 JUnit 5 直接測試）。
 */
public final class ItemCleanupPolicy {

    private ItemCleanupPolicy() {
    }

    public static boolean isShulkerBoxMaterialName(@Nullable String materialName) {
        if (materialName == null || materialName.isBlank()) {
            return false;
        }
        String upper = materialName.trim().toUpperCase(Locale.ROOT);
        return upper.equals("SHULKER_BOX") || upper.endsWith("_SHULKER_BOX");
    }

    public static boolean isBundleMaterialName(@Nullable String materialName) {
        if (materialName == null || materialName.isBlank()) {
            return false;
        }
        String upper = materialName.trim().toUpperCase(Locale.ROOT);
        return upper.equals("BUNDLE") || upper.endsWith("_BUNDLE");
    }

    /**
     * 判定地面掉落物是否必須保護（回傳 {@code true} 代表跳過不清除）。
     */
    public static boolean shouldProtectItem(
            int ageTicks,
            int minAgeTicks,
            long deathProtectedUntilMs,
            long nowMs,
            boolean soulbound,
            boolean protectSoulbound,
            boolean slimefunBackpack,
            boolean protectSlimefunBackpacks,
            boolean shulkerBox,
            boolean protectShulkerBoxes,
            boolean bundle,
            boolean protectBundles,
            boolean hasCustomName,
            boolean protectNamedItems,
            boolean hasEnchants,
            boolean protectEnchantedItems,
            @Nullable String affixRarityId,
            Set<String> protectedAffixRarities
    ) {
        if (minAgeTicks > 0 && ageTicks < minAgeTicks) {
            return true;
        }
        if (deathProtectedUntilMs > nowMs) {
            return true;
        }
        if (protectSoulbound && soulbound) {
            return true;
        }
        if (protectSlimefunBackpacks && slimefunBackpack) {
            return true;
        }
        if (protectShulkerBoxes && shulkerBox) {
            return true;
        }
        if (protectBundles && bundle) {
            return true;
        }
        if (protectNamedItems && hasCustomName) {
            return true;
        }
        if (protectEnchantedItems && hasEnchants) {
            return true;
        }
        if (affixRarityId != null && !affixRarityId.isBlank()
                && protectedAffixRarities != null && !protectedAffixRarities.isEmpty()) {
            if (protectedAffixRarities.contains(affixRarityId.trim().toUpperCase(Locale.ROOT))) {
                return true;
            }
        }
        return false;
    }

    /**
     * 判定投射物箭矢是否可清除：僅清除已插在方塊內、非三叉戟且超過存活門檻者。
     */
    public static boolean shouldRemoveArrow(boolean inBlock, boolean isTrident, int ageTicks, int minAgeTicks) {
        if (isTrident || !inBlock) {
            return false;
        }
        return ageTicks >= Math.max(0, minAgeTicks);
    }

    public static boolean shouldRemoveExpOrb(int ageTicks, int minAgeTicks) {
        return ageTicks >= Math.max(0, minAgeTicks);
    }

    public static boolean shouldSendActionBar(long remainingSec, int thresholdSec, boolean suppressedByOtherHud) {
        if (suppressedByOtherHud || thresholdSec <= 0) {
            return false;
        }
        return remainingSec > 0 && remainingSec <= thresholdSec;
    }

    public static boolean shouldPlayCountdownSound(long remainingSec) {
        return remainingSec == 10L || (remainingSec >= 1L && remainingSec <= 3L);
    }

    public static String formatCountdown(long remainingSec) {
        long safe = Math.max(0L, remainingSec);
        long min = safe / 60L;
        long sec = safe % 60L;
        return String.format(Locale.ROOT, "%02d:%02d", min, sec);
    }

    public static String countdownColorCode(long remainingSec) {
        if (remainingSec <= 10L) {
            return "&c&l";
        }
        if (remainingSec <= 30L) {
            return "&e";
        }
        return "&a";
    }
}
