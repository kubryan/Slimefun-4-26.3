package com.kubryan.sfutilitybridge.kinetic;

import com.kubryan.sfutilitybridge.kinetic.KineticModels.KineticFacing;
import com.kubryan.sfutilitybridge.database.SqlDialect;
import com.kubryan.sfutilitybridge.kinetic.KineticModels.KineticGeneratorType;
import com.kubryan.sfutilitybridge.kinetic.KineticModels.KineticTheme;
import com.kubryan.sfutilitybridge.kinetic.KineticModels.KineticUpgradeType;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 動能綠能工坊（大型旋轉風車＆水力水車）純邏輯物理公式、結構定義與主題循環離線單元測試。
 */
class KineticPowerMathTest {

    @Test
    void wheelRadiusScalesLinearlyAcrossOneToEightRotors() {
        // 風車：1 枚 = 直徑 5m (半徑 2.5m)，8 枚 = 直徑 15m (半徑 7.5m)
        assertEquals(2.5, KineticPowerMath.computeWheelRadius(KineticGeneratorType.WINDMILL, 1), 1e-6);
        assertEquals(7.5, KineticPowerMath.computeWheelRadius(KineticGeneratorType.WINDMILL, 8), 1e-6);

        // 水車：1 枚 = 直徑 4m (半徑 2.0m)，8 枚 = 直徑 10m (半徑 5.0m)
        assertEquals(2.0, KineticPowerMath.computeWheelRadius(KineticGeneratorType.WATERWHEEL, 1), 1e-6);
        assertEquals(5.0, KineticPowerMath.computeWheelRadius(KineticGeneratorType.WATERWHEEL, 8), 1e-6);
    }

    @Test
    void windmillRespondsToHeightWeatherClearanceWakeAndCap() {
        // 無葉片或嚴重阻擋 (<50%) 必為 0
        assertEquals(0, KineticPowerMath.computeWindmillOutputPerSec(0, 120, false, false, 1.0, 0, KineticUpgradeType.NONE, 384));
        assertEquals(0, KineticPowerMath.computeWindmillOutputPerSec(8, 120, false, false, 0.49, 0, KineticUpgradeType.NONE, 384));

        // 高空 > 低空；雷暴 > 雨天 > 晴天
        int lowClear = KineticPowerMath.computeWindmillOutputPerSec(4, 60, false, false, 1.0, 0, KineticUpgradeType.NONE, 384);
        int highClear = KineticPowerMath.computeWindmillOutputPerSec(4, 160, false, false, 1.0, 0, KineticUpgradeType.NONE, 384);
        int highRain = KineticPowerMath.computeWindmillOutputPerSec(4, 160, true, false, 1.0, 0, KineticUpgradeType.NONE, 384);
        int highThunder = KineticPowerMath.computeWindmillOutputPerSec(4, 160, true, true, 1.0, 0, KineticUpgradeType.NONE, 384);
        assertTrue(highClear > lowClear);
        assertTrue(highRain > highClear);
        assertTrue(highThunder > highRain);

        // 鄰近風車尾流會降低出力，但至少維持 40% 下限
        int withWake = KineticPowerMath.computeWindmillOutputPerSec(4, 160, false, false, 1.0, 2, KineticUpgradeType.NONE, 384);
        assertTrue(withWake < highClear && withWake > 0);
        assertEquals(0.40, KineticPowerMath.computeWakeMultiplier(20), 1e-6);

        // 滿葉片 + 齒輪箱 + 高空雷暴不超過封頂 384 J/s
        int capped = KineticPowerMath.computeWindmillOutputPerSec(8, 200, true, true, 1.0, 0, KineticUpgradeType.GEARBOX, 384);
        assertEquals(384, capped);
        assertEquals(192, KineticPowerMath.toSlimefunTickOutput(capped));
    }

    @Test
    void waterwheelRespondsToFlowWaterfallUpgradeAndCap() {
        // 水量不足 (<3) 或阻擋 (<50%) 停轉
        assertEquals(0, KineticPowerMath.computeWaterwheelOutputPerSec(8, 2.5, false, 1.0, KineticUpgradeType.NONE, 512));
        assertEquals(0, KineticPowerMath.computeWaterwheelOutputPerSec(8, 12.0, true, 0.45, KineticUpgradeType.NONE, 512));

        // 流動水越多發電越高；瀑布落差與齒輪箱／增幅軸承皆提升出力
        int lowFlow = KineticPowerMath.computeWaterwheelOutputPerSec(4, 4.0, false, 1.0, KineticUpgradeType.NONE, 512);
        int highFlow = KineticPowerMath.computeWaterwheelOutputPerSec(4, 18.0, false, 1.0, KineticUpgradeType.NONE, 512);
        int withWaterfall = KineticPowerMath.computeWaterwheelOutputPerSec(4, 18.0, true, 1.0, KineticUpgradeType.NONE, 512);
        int withTurbo = KineticPowerMath.computeWaterwheelOutputPerSec(4, 18.0, true, 1.0, KineticUpgradeType.TURBO_BEARING, 512);
        assertTrue(highFlow > lowFlow);
        assertTrue(withWaterfall > highFlow);
        assertTrue(withTurbo > withWaterfall);

        // 滿配水車封頂 512 J/s (單 Slimefun tick = 256 J)
        int capped = KineticPowerMath.computeWaterwheelOutputPerSec(8, 20.0, true, 1.0, KineticUpgradeType.GEARBOX, 512);
        assertEquals(512, capped);
        assertEquals(256, KineticPowerMath.toSlimefunTickOutput(capped));
    }

    @Test
    void themesAndFacingsCycleCleanlyWithoutCrossTypeLeak() {
        KineticTheme windTheme = KineticTheme.defaultFor(KineticGeneratorType.WINDMILL);
        for (int i = 0; i < 4; i++) {
            assertEquals(KineticGeneratorType.WINDMILL, windTheme.generatorType());
            windTheme = windTheme.nextFor(KineticGeneratorType.WINDMILL);
        }
        assertEquals(KineticTheme.defaultFor(KineticGeneratorType.WINDMILL), windTheme);

        KineticTheme waterTheme = KineticTheme.defaultFor(KineticGeneratorType.WATERWHEEL);
        for (int i = 0; i < 4; i++) {
            assertEquals(KineticGeneratorType.WATERWHEEL, waterTheme.generatorType());
            waterTheme = waterTheme.nextFor(KineticGeneratorType.WATERWHEEL);
        }
        assertEquals(KineticTheme.defaultFor(KineticGeneratorType.WATERWHEEL), waterTheme);

        KineticFacing f = KineticFacing.NORTH;
        assertEquals(KineticFacing.EAST, f.rotateClockwise());
        assertEquals(KineticFacing.NORTH, f.rotateClockwise().rotateClockwise().rotateClockwise().rotateClockwise());
    }

    @Test
    void gearboxIncreasesAngularSpeed() {
        float normal = KineticPowerMath.computeAngularStepRadPer2Ticks(KineticGeneratorType.WINDMILL, 200, 384, KineticUpgradeType.NONE);
        float geared = KineticPowerMath.computeAngularStepRadPer2Ticks(KineticGeneratorType.WINDMILL, 200, 384, KineticUpgradeType.GEARBOX);
        assertTrue(geared > normal);
        assertEquals(0.0f, KineticPowerMath.computeAngularStepRadPer2Ticks(KineticGeneratorType.WINDMILL, 0, 384, KineticUpgradeType.GEARBOX));
    }

    @Test
    void repositoryModuleIdIsValidSqlIdentifier() {
        assertDoesNotThrow(() -> SqlDialect.validateIdentifier(KineticRepository.MODULE_ID));
    }
}
