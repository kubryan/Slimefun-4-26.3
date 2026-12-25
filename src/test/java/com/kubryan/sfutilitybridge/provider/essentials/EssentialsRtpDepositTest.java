package com.kubryan.sfutilitybridge.provider.essentials;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 離線單元測試：驗證隨機傳送（RTP）扣款優先序與鑽石預存次數試算邏輯。
 */
class EssentialsRtpDepositTest {

    @Test
    void resolveChargeSourcePrioritizesFreeThenStoredThenDirectDiamond() {
        // 優先順序：免費 → 預存 → 背包原版鑽石
        assertEquals(
                EssentialsRtpService.ChargeSource.FREE,
                EssentialsRtpService.resolveChargeSource(2, 10, 64, 5)
        );
        assertEquals(
                EssentialsRtpService.ChargeSource.STORED,
                EssentialsRtpService.resolveChargeSource(0, 3, 64, 5)
        );
        assertEquals(
                EssentialsRtpService.ChargeSource.STORED,
                EssentialsRtpService.resolveChargeSource(0, 1, 0, 5)
        );
        assertEquals(
                EssentialsRtpService.ChargeSource.DIRECT_DIAMOND,
                EssentialsRtpService.resolveChargeSource(0, 0, 5, 5)
        );
        assertEquals(
                EssentialsRtpService.ChargeSource.INSUFFICIENT,
                EssentialsRtpService.resolveChargeSource(0, 0, 4, 5)
        );
        // 當鑽石費用設定為 0 時，不需預存也能直接傳送
        assertEquals(
                EssentialsRtpService.ChargeSource.DIRECT_DIAMOND,
                EssentialsRtpService.resolveChargeSource(0, 0, 0, 0)
        );
    }

    @Test
    void planDepositCalculatesFixedCountsAndClampsToCap() {
        // 正常預存 +1 次
        EssentialsRtpService.DepositPlan p1 = EssentialsRtpService.planDeposit(1, 0, 50, 12, 5);
        assertTrue(p1.isSuccess());
        assertEquals(1, p1.usesToAdd());
        assertEquals(5, p1.totalDiamondCost());
        assertEquals(1, p1.resultingStoredUses());

        // 正常預存 +5 次
        EssentialsRtpService.DepositPlan p5 = EssentialsRtpService.planDeposit(5, 10, 50, 30, 5);
        assertTrue(p5.isSuccess());
        assertEquals(5, p5.usesToAdd());
        assertEquals(25, p5.totalDiamondCost());
        assertEquals(15, p5.resultingStoredUses());

        // 接近上限時請求 +5，只補滿剩餘 2 格並只扣 2 次費用
        EssentialsRtpService.DepositPlan clamped = EssentialsRtpService.planDeposit(5, 48, 50, 64, 5);
        assertTrue(clamped.isSuccess());
        assertEquals(2, clamped.usesToAdd());
        assertEquals(10, clamped.totalDiamondCost());
        assertEquals(50, clamped.resultingStoredUses());
    }

    @Test
    void planDepositHandlesMaxModeAndEdgeCases() {
        // 全部預存模式（requestedUses <= 0）：27 顆鑽石可預存 5 次（扣 25 顆）
        EssentialsRtpService.DepositPlan maxByDiamonds = EssentialsRtpService.planDeposit(0, 3, 50, 27, 5);
        assertTrue(maxByDiamonds.isSuccess());
        assertEquals(5, maxByDiamonds.usesToAdd());
        assertEquals(25, maxByDiamonds.totalDiamondCost());
        assertEquals(8, maxByDiamonds.resultingStoredUses());

        // 全部預存受限於剩餘上限
        EssentialsRtpService.DepositPlan maxByCap = EssentialsRtpService.planDeposit(0, 47, 50, 64, 5);
        assertTrue(maxByCap.isSuccess());
        assertEquals(3, maxByCap.usesToAdd());
        assertEquals(15, maxByCap.totalDiamondCost());
        assertEquals(50, maxByCap.resultingStoredUses());

        // 無上限設定（maxStored = 0）
        EssentialsRtpService.DepositPlan unlimited = EssentialsRtpService.planDeposit(0, 100, 0, 64, 5);
        assertTrue(unlimited.isSuccess());
        assertEquals(12, unlimited.usesToAdd());
        assertEquals(60, unlimited.totalDiamondCost());
        assertEquals(112, unlimited.resultingStoredUses());

        // 已達上限
        EssentialsRtpService.DepositPlan full = EssentialsRtpService.planDeposit(1, 50, 50, 64, 5);
        assertFalse(full.isSuccess());
        assertEquals(EssentialsRtpService.DepositStatus.CAP_REACHED, full.status());

        // 鑽石不足
        EssentialsRtpService.DepositPlan poor = EssentialsRtpService.planDeposit(5, 0, 50, 20, 5);
        assertFalse(poor.isSuccess());
        assertEquals(EssentialsRtpService.DepositStatus.NOT_ENOUGH_DIAMONDS, poor.status());
        assertEquals(25, poor.totalDiamondCost());

        // 全部預存但連 1 次的鑽石都沒有
        EssentialsRtpService.DepositPlan poorMax = EssentialsRtpService.planDeposit(0, 0, 50, 4, 5);
        assertFalse(poorMax.isSuccess());
        assertEquals(EssentialsRtpService.DepositStatus.NOT_ENOUGH_DIAMONDS, poorMax.status());
        assertEquals(5, poorMax.totalDiamondCost());

        // 免費 RTP 不需要預存
        EssentialsRtpService.DepositPlan freeRtp = EssentialsRtpService.planDeposit(1, 0, 50, 64, 0);
        assertFalse(freeRtp.isSuccess());
        assertEquals(EssentialsRtpService.DepositStatus.FREE_RTP_NO_DEPOSIT, freeRtp.status());
    }
}
