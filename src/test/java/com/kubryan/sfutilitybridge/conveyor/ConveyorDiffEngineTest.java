package com.kubryan.sfutilitybridge.conveyor;

import com.kubryan.sfutilitybridge.conveyor.ConveyorDiffEngine.DiffOutcome;
import com.kubryan.sfutilitybridge.conveyor.ConveyorModels.ConveyorItemFingerprint;
import com.kubryan.sfutilitybridge.conveyor.ConveyorModels.DetectMode;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class ConveyorDiffEngineTest {

    private static final ConveyorItemFingerprint IRON_ORE =
            new ConveyorItemFingerprint("RAW_IRON", "", 0, 0, "", false);
    private static final ConveyorItemFingerprint SPEED_POTION =
            new ConveyorItemFingerprint("POTION", "", 0, 0, "SWIFTNESS", false);
    private static final ConveyorItemFingerprint HEAL_POTION =
            new ConveyorItemFingerprint("POTION", "", 0, 0, "HEALING", false);
    private static final ConveyorItemFingerprint ENCH_BOOK =
            new ConveyorItemFingerprint("ENCHANTED_BOOK", "", 0, 0, "", true);
    private static final ConveyorItemFingerprint PLAIN_BOOK =
            new ConveyorItemFingerprint("BOOK", "", 0, 0, "", false);

    @Test
    void dualVerifiedDetectsConfirmedTransfersAndIgnoresManualTakeOrMachineConsumption() {
        // 正常物流搬運：來源 -16，目標 +16 => 確認 16 件，拆成 2 個圖示
        DiffOutcome normal = ConveyorDiffEngine.computeDiff(
                DetectMode.DUAL_VERIFIED,
                Map.of(IRON_ORE, 64), Map.of(IRON_ORE, 48),
                Map.of(IRON_ORE, 0), Map.of(IRON_ORE, 16),
                false, false, 0, 12, 100L, -1L, 4
        );
        assertTrue(normal.hasAnyTransfer());
        assertEquals(16, normal.totalTransferredItems());
        assertEquals(2, normal.totalIconsToSpawn());

        // 玩家手動從來源拿走 32 個（目標未增加）=> 交集為 0，不誤觸
        DiffOutcome manualTake = ConveyorDiffEngine.computeDiff(
                DetectMode.DUAL_VERIFIED,
                Map.of(IRON_ORE, 64), Map.of(IRON_ORE, 32),
                Map.of(IRON_ORE, 10), Map.of(IRON_ORE, 10),
                false, false, 0, 12, 120L, 100L, 4
        );
        assertFalse(manualTake.hasAnyTransfer());

        // 終點機器自然消耗（來源未變、目標減少）=> 0，不誤觸
        DiffOutcome machineConsume = ConveyorDiffEngine.computeDiff(
                DetectMode.DUAL_VERIFIED,
                Map.of(IRON_ORE, 32), Map.of(IRON_ORE, 32),
                Map.of(IRON_ORE, 10), Map.of(IRON_ORE, 2),
                false, false, 0, 12, 130L, 100L, 4
        );
        assertFalse(machineConsume.hasAnyTransfer());
    }

    @Test
    void distinguishesPotionsAndEnchantedItemsAndThrottlesLargeBursts() {
        assertNotEquals(SPEED_POTION, HEAL_POTION);
        assertNotEquals(ENCH_BOOK, PLAIN_BOOK);

        // 一次搬運 64 瓶迅捷藥水＋64 本附魔書 => 受單輪 burst 上限 (3) 與單條上限保護
        DiffOutcome burst = ConveyorDiffEngine.computeDiff(
                DetectMode.DUAL_VERIFIED,
                Map.of(SPEED_POTION, 64, ENCH_BOOK, 64),
                Map.of(SPEED_POTION, 0, ENCH_BOOK, 0),
                Map.of(),
                Map.of(SPEED_POTION, 64, ENCH_BOOK, 64),
                false, false, 10, 12, 200L, 100L, 4
        );
        assertEquals(128, burst.totalTransferredItems());
        // 剩餘容量 12 - 10 = 2，嚴格受限於 2
        assertEquals(2, burst.totalIconsToSpawn());

        // 間隔未達 minSpawnIntervalTicks(4) => 仍記錄真實流量但本輪不生成圖示
        DiffOutcome throttled = ConveyorDiffEngine.computeDiff(
                DetectMode.DUAL_VERIFIED,
                Map.of(HEAL_POTION, 10), Map.of(HEAL_POTION, 5),
                Map.of(), Map.of(HEAL_POTION, 5),
                false, false, 0, 12, 102L, 100L, 4
        );
        assertEquals(5, throttled.totalTransferredItems());
        assertEquals(0, throttled.totalIconsToSpawn());
    }

    @Test
    void singleModeSuppressesRecentPlayerInteractionWindow() {
        DiffOutcome suppressed = ConveyorDiffEngine.computeDiff(
                DetectMode.SINGLE_SOURCE,
                Map.of(IRON_ORE, 64), Map.of(IRON_ORE, 32),
                Map.of(), Map.of(),
                true, false, 0, 12, 50L, -1L, 4
        );
        assertFalse(suppressed.hasAnyTransfer());

        DiffOutcome allowed = ConveyorDiffEngine.computeDiff(
                DetectMode.SINGLE_SOURCE,
                Map.of(IRON_ORE, 64), Map.of(IRON_ORE, 32),
                Map.of(), Map.of(),
                false, false, 0, 12, 50L, -1L, 4
        );
        assertTrue(allowed.hasAnyTransfer());
        assertEquals(32, allowed.totalTransferredItems());
        assertEquals(2, allowed.totalIconsToSpawn());
    }
}
