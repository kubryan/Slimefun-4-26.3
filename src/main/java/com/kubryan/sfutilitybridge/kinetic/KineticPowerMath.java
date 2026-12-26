package com.kubryan.sfutilitybridge.kinetic;

import com.kubryan.sfutilitybridge.kinetic.KineticModels.KineticGeneratorType;
import com.kubryan.sfutilitybridge.kinetic.KineticModels.KineticTheme;
import com.kubryan.sfutilitybridge.kinetic.KineticModels.KineticUpgradeType;

/**
 * 動能綠能工坊純邏輯物理與發電數學核心（零 Bukkit 依賴，完整離線 JUnit 5 測試覆蓋）。
 */
public final class KineticPowerMath {

    public static final double MIN_CLEARANCE_TO_RUN = 0.50;
    public static final double MIN_WATER_WEIGHTED_TO_RUN = 3.0;

    private KineticPowerMath() {
    }

    /**
     * 計算轉子半徑（單位：格）：
     * <ul>
     *     <li>風車：1..8 枚 → 半徑 2.5m .. 7.5m（直徑 5m .. 15m）</li>
     *     <li>水車：1..8 枚 → 半徑 2.0m .. 5.0m（直徑 4m .. 10m）</li>
     * </ul>
     */
    public static double computeWheelRadius(KineticGeneratorType type, int rotorCount) {
        int clamped = Math.clamp(rotorCount, 1, KineticModels.MAX_ROTORS);
        double t = (clamped - 1) / 7.0;
        if (type == KineticGeneratorType.WATERWHEEL) {
            return 2.0 + t * 3.0; // 直徑 4m ~ 10m
        }
        return 2.5 + t * 5.0; // 直徑 5m ~ 15m
    }

    /**
     * 計算視覺葉片／輻條數量。
     */
    public static int computeVisualBladeArms(KineticGeneratorType type, KineticTheme theme, int rotorCount) {
        int clamped = Math.clamp(rotorCount, 1, KineticModels.MAX_ROTORS);
        if (type == KineticGeneratorType.WATERWHEEL) {
            return (clamped <= 3) ? 6 : 8;
        }
        if (theme == KineticTheme.MODERN_TURBINE) {
            return 3; // 現代風機固定經典三葉流線造型（隨葉片數拉長葉片）
        }
        if (clamped <= 2) return 4;
        if (clamped <= 5) return 4;
        return 6;
    }

    /**
     * 風車高度係數：Y <= 64 為 0.85×；64..160 線性升至 1.35×；>= 160 上限 1.45×。
     */
    public static double computeWindHeightMultiplier(int y) {
        if (y <= 64) {
            return 0.85;
        }
        if (y >= 160) {
            return 1.45;
        }
        double t = (y - 64.0) / (160.0 - 64.0);
        return 0.85 + t * 0.50;
    }

    /**
     * 風車天氣係數（暴風增幅軸承可顯著放大雨雪與雷暴加成）。
     */
    public static double computeWindWeatherMultiplier(boolean raining, boolean thundering, KineticUpgradeType upgrade) {
        boolean turbo = (upgrade == KineticUpgradeType.TURBO_BEARING);
        if (thundering) {
            return turbo ? 1.80 : 1.45;
        }
        if (raining) {
            return turbo ? 1.40 : 1.20;
        }
        return turbo ? 1.05 : 1.00;
    }

    /**
     * 風車尾流干擾係數：12 格內每多 1 座運作中的其他風車乘以 0.85×（最低 0.40×）。
     */
    public static double computeWakeMultiplier(int nearbyActiveWindmills) {
        if (nearbyActiveWindmills <= 0) {
            return 1.0;
        }
        return Math.max(0.40, Math.pow(0.85, nearbyActiveWindmills));
    }

    /**
     * 水車水流接觸係數：加權水流格數 < 3.0 回傳 0（停轉）；3.0..18.0 線性升至 1.35×。
     */
    public static double computeWaterFlowMultiplier(double weightedWaterBlocks) {
        if (weightedWaterBlocks < MIN_WATER_WEIGHTED_TO_RUN) {
            return 0.0;
        }
        double t = Math.clamp((weightedWaterBlocks - 3.0) / 15.0, 0.0, 1.0);
        return 0.70 + t * 0.65;
    }

    /**
     * 水車瀑布落差與軸承加成係數。
     */
    public static double computeWaterWaterfallMultiplier(boolean hasWaterfall, KineticUpgradeType upgrade) {
        boolean turbo = (upgrade == KineticUpgradeType.TURBO_BEARING);
        if (hasWaterfall) {
            return turbo ? 1.30 : 1.15;
        }
        return turbo ? 1.12 : 1.00;
    }

    /**
     * 計算風力風車即時發電量（J/s）。
     */
    public static int computeWindmillOutputPerSec(
            int rotorCount,
            int coreY,
            boolean raining,
            boolean thundering,
            double clearanceRatio,
            int wakeNeighbors,
            KineticUpgradeType upgrade,
            int maxOutputCap
    ) {
        if (rotorCount <= 0 || clearanceRatio < MIN_CLEARANCE_TO_RUN) {
            return 0;
        }
        int clampedRotors = Math.clamp(rotorCount, 1, KineticModels.MAX_ROTORS);
        double base = 48.0 + clampedRotors * 24.0;
        double heightMul = computeWindHeightMultiplier(coreY);
        double weatherMul = computeWindWeatherMultiplier(raining, thundering, upgrade);
        double clearanceMul = Math.clamp(clearanceRatio, MIN_CLEARANCE_TO_RUN, 1.0);
        double wakeMul = computeWakeMultiplier(wakeNeighbors);
        double upgradeMul = (upgrade == KineticUpgradeType.GEARBOX) ? 1.25 : 1.0;

        int raw = (int) Math.round(base * heightMul * weatherMul * clearanceMul * wakeMul * upgradeMul);
        int cap = Math.max(64, maxOutputCap);
        return Math.clamp(raw, 1, cap);
    }

    /**
     * 計算水力水車即時發電量（J/s）。
     */
    public static int computeWaterwheelOutputPerSec(
            int rotorCount,
            double weightedWaterBlocks,
            boolean hasWaterfall,
            double clearanceRatio,
            KineticUpgradeType upgrade,
            int maxOutputCap
    ) {
        if (rotorCount <= 0 || clearanceRatio < MIN_CLEARANCE_TO_RUN) {
            return 0;
        }
        double flowMul = computeWaterFlowMultiplier(weightedWaterBlocks);
        if (flowMul <= 0.0) {
            return 0;
        }
        int clampedRotors = Math.clamp(rotorCount, 1, KineticModels.MAX_ROTORS);
        double base = 64.0 + clampedRotors * 32.0;
        double fallMul = computeWaterWaterfallMultiplier(hasWaterfall, upgrade);
        double clearanceMul = Math.clamp(clearanceRatio, MIN_CLEARANCE_TO_RUN, 1.0);
        double upgradeMul = (upgrade == KineticUpgradeType.GEARBOX) ? 1.25 : 1.0;

        int raw = (int) Math.round(base * flowMul * fallMul * clearanceMul * upgradeMul);
        int cap = Math.max(64, maxOutputCap);
        return Math.clamp(raw, 1, cap);
    }

    /**
     * Slimefun4 EnergyNet 預設每 0.5 秒（2 次／秒）呼叫一次 {@code getGeneratedOutput}，
     * 將每秒 J/s 換算為單次 Slimefun tick 輸出量。
     */
    public static int toSlimefunTickOutput(int outputPerSec) {
        if (outputPerSec <= 0) {
            return 0;
        }
        return Math.max(1, (int) Math.round(outputPerSec / 2.0));
    }

    /**
     * 依發電效率與升級模組計算每次 2-tick 更新的旋轉角增量（弧度）。
     * 大尺寸巨輪視覺更沉穩雄偉，高速齒輪箱與雷暴／高流速會明顯加快轉速！
     */
    public static float computeAngularStepRadPer2Ticks(
            KineticGeneratorType type,
            int outputPerSec,
            int maxOutputCap,
            KineticUpgradeType upgrade
    ) {
        if (outputPerSec <= 0) {
            return 0.0f;
        }
        double ratio = Math.clamp(outputPerSec / (double) Math.max(1, maxOutputCap), 0.15, 1.0);
        double baseStep = (type == KineticGeneratorType.WATERWHEEL)
                ? (0.045 + ratio * 0.085)
                : (0.055 + ratio * 0.115);
        if (upgrade == KineticUpgradeType.GEARBOX) {
            baseStep *= 1.30;
        }
        return (float) baseStep;
    }
}
