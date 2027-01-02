package com.kubryan.sfutilitybridge.concrete;

import org.jetbrains.annotations.Nullable;

import java.util.Locale;
import java.util.Map;

/**
 * 混凝土粉末「裝滿水煉藥鍋整組硬化」（Bulk Concrete）純邏輯工具：
 * 零 Bukkit Registry 呼叫，供離線 JUnit 5 測試與執行期共用。
 */
public final class BulkConcreteLogic {

    public static final int DEFAULT_DROP_CONVERT_DELAY_TICKS = 10;

    private static final Map<String, String> POWDER_TO_CONCRETE = Map.ofEntries(
            Map.entry("WHITE_CONCRETE_POWDER", "WHITE_CONCRETE"),
            Map.entry("ORANGE_CONCRETE_POWDER", "ORANGE_CONCRETE"),
            Map.entry("MAGENTA_CONCRETE_POWDER", "MAGENTA_CONCRETE"),
            Map.entry("LIGHT_BLUE_CONCRETE_POWDER", "LIGHT_BLUE_CONCRETE"),
            Map.entry("YELLOW_CONCRETE_POWDER", "YELLOW_CONCRETE"),
            Map.entry("LIME_CONCRETE_POWDER", "LIME_CONCRETE"),
            Map.entry("PINK_CONCRETE_POWDER", "PINK_CONCRETE"),
            Map.entry("GRAY_CONCRETE_POWDER", "GRAY_CONCRETE"),
            Map.entry("LIGHT_GRAY_CONCRETE_POWDER", "LIGHT_GRAY_CONCRETE"),
            Map.entry("CYAN_CONCRETE_POWDER", "CYAN_CONCRETE"),
            Map.entry("PURPLE_CONCRETE_POWDER", "PURPLE_CONCRETE"),
            Map.entry("BLUE_CONCRETE_POWDER", "BLUE_CONCRETE"),
            Map.entry("BROWN_CONCRETE_POWDER", "BROWN_CONCRETE"),
            Map.entry("GREEN_CONCRETE_POWDER", "GREEN_CONCRETE"),
            Map.entry("RED_CONCRETE_POWDER", "RED_CONCRETE"),
            Map.entry("BLACK_CONCRETE_POWDER", "BLACK_CONCRETE")
    );

    private BulkConcreteLogic() {
    }

    /**
     * 將 16 色原版 {@code *_CONCRETE_POWDER} 材質名映射為對應的 {@code *_CONCRETE} 材質名；
     * 非混凝土粉末（或無效名稱）回傳 {@code null}。
     */
    public static @Nullable String resolveConcreteMaterialName(@Nullable String powderMaterialName) {
        if (powderMaterialName == null || powderMaterialName.isBlank()) {
            return null;
        }
        return POWDER_TO_CONCRETE.get(powderMaterialName.trim().toUpperCase(Locale.ROOT));
    }

    public static boolean isConcretePowderMaterialName(@Nullable String materialName) {
        return resolveConcreteMaterialName(materialName) != null;
    }

    /**
     * 僅當方塊為 {@code WATER_CAULDRON} 且水位已達上限（滿水）時回傳 {@code true}。
     */
    public static boolean isFullWaterCauldron(@Nullable String blockMaterialName, int level, int maxLevel) {
        if (blockMaterialName == null || !"WATER_CAULDRON".equalsIgnoreCase(blockMaterialName.trim())) {
            return false;
        }
        return maxLevel > 0 && level >= maxLevel;
    }

    /**
     * 判斷掉落物是否符合煉藥鍋整組硬化條件（排除 Slimefun 物品與具自訂 Meta 之物品）。
     */
    public static boolean isEligibleDropForConversion(
            boolean featureEnabled,
            boolean dropperPrefEnabled,
            boolean hasSlimefunId,
            boolean hasCustomMeta,
            @Nullable String materialName,
            int amount
    ) {
        if (!featureEnabled || !dropperPrefEnabled || hasSlimefunId || hasCustomMeta || amount <= 0) {
            return false;
        }
        return isConcretePowderMaterialName(materialName);
    }

    public static int computeNextWaterLevel(int currentLevel, boolean consumeWaterLevel) {
        if (!consumeWaterLevel) {
            return currentLevel;
        }
        return Math.max(0, currentLevel - 1);
    }

    public static int clampConvertDelayTicks(int ticks) {
        return Math.max(1, Math.min(200, ticks));
    }
}
