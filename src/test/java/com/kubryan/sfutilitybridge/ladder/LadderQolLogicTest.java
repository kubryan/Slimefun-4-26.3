package com.kubryan.sfutilitybridge.ladder;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LadderQolLogicTest {

    @Test
    void computesFastSlideDownAndGentleClimbUp() {
        // 視角向下 >= 55°、未蹲下、未觸地 → 快速滑落並清除摔落距離
        var slide = LadderQolLogic.computeLadderMove(
                true, true, false, false, true, false,
                60.0f, -0.05, true, 55.0, 0.35, true, -45.0, 0.22);
        assertEquals(LadderQolLogic.LadderMoveAction.FAST_SLIDE_DOWN, slide.action());
        assertEquals(-0.35, slide.targetYVelocity(), 1e-6);
        assertTrue(slide.clearFallDistance());

        // 已觸地停止滑落
        var grounded = LadderQolLogic.computeLadderMove(
                true, true, false, false, true, true,
                75.0f, 0.0, true, 55.0, 0.35, true, -45.0, 0.22);
        assertEquals(LadderQolLogic.LadderMoveAction.NONE, grounded.action());

        // 蹲下立即停住不滑落
        var sneaking = LadderQolLogic.computeLadderMove(
                true, true, true, false, true, false,
                80.0f, -0.05, true, 55.0, 0.35, true, -45.0, 0.22);
        assertEquals(LadderQolLogic.LadderMoveAction.NONE, sneaking.action());

        // 視角向上 <= -45° 且正在上升 → 輕量加速上爬
        var climb = LadderQolLogic.computeLadderMove(
                true, true, false, false, true, false,
                -55.0f, 0.11, true, 55.0, 0.35, true, -45.0, 0.22);
        assertEquals(LadderQolLogic.LadderMoveAction.FAST_CLIMB_UP, climb.action());
        assertEquals(0.22, climb.targetYVelocity(), 1e-6);
        assertFalse(climb.clearFallDistance());

        // 視角向上但未上升（例如靜止或往下滑）不加速上爬
        var notClimbing = LadderQolLogic.computeLadderMove(
                true, true, false, false, true, false,
                -55.0f, 0.0, true, 55.0, 0.35, true, -45.0, 0.22);
        assertEquals(LadderQolLogic.LadderMoveAction.NONE, notClimbing.action());

        // 個人偏好關閉 → 不觸發
        var prefOff = LadderQolLogic.computeLadderMove(
                true, false, false, false, true, false,
                75.0f, -0.05, true, 55.0, 0.35, true, -45.0, 0.22);
        assertEquals(LadderQolLogic.LadderMoveAction.NONE, prefOff.action());
    }

    @Test
    void clampsSpeedsAndDepthSafely() {
        assertEquals(0.15, LadderQolLogic.clampSlideSpeed(0.01), 1e-6);
        assertEquals(0.55, LadderQolLogic.clampSlideSpeed(9.9), 1e-6);
        assertEquals(0.12, LadderQolLogic.clampClimbSpeed(0.02), 1e-6);
        assertEquals(0.30, LadderQolLogic.clampClimbSpeed(2.0), 1e-6);
        assertEquals(1, LadderQolLogic.clampMaxExtendDepth(0));
        assertEquals(64, LadderQolLogic.clampMaxExtendDepth(200));
    }

    @Test
    void downwardExtendHandlesDryWaterloggedSupportPermissionAndDepthLimits() {
        // 穿透 2 格既有梯子後放置在空氣（乾梯子）
        var dry = LadderQolLogic.findDownwardExtendTarget(List.of(
                new LadderQolLogic.ColumnCell(1, LadderQolLogic.ColumnCellKind.SAME_LADDER, true, true),
                new LadderQolLogic.ColumnCell(2, LadderQolLogic.ColumnCellKind.SAME_LADDER, true, true),
                new LadderQolLogic.ColumnCell(3, LadderQolLogic.ColumnCellKind.REPLACEABLE_AIR, true, true)
        ), 32);
        assertEquals(LadderQolLogic.ExtendOutcome.PLACE_DRY, dry.outcome());
        assertEquals(3, dry.targetDepth());

        // 水源格自動放置含水梯子
        var water = LadderQolLogic.findDownwardExtendTarget(List.of(
                new LadderQolLogic.ColumnCell(1, LadderQolLogic.ColumnCellKind.SAME_LADDER, true, true),
                new LadderQolLogic.ColumnCell(2, LadderQolLogic.ColumnCellKind.REPLACEABLE_WATER_SOURCE, true, true)
        ), 32);
        assertEquals(LadderQolLogic.ExtendOutcome.PLACE_WATERLOGGED, water.outcome());
        assertEquals(2, water.targetDepth());

        // 背後無實體支撐方塊
        var noSupport = LadderQolLogic.findDownwardExtendTarget(List.of(
                new LadderQolLogic.ColumnCell(1, LadderQolLogic.ColumnCellKind.REPLACEABLE_AIR, false, true)
        ), 32);
        assertEquals(LadderQolLogic.ExtendOutcome.NO_SUPPORT, noSupport.outcome());

        // 無領地建造權限
        var noPerm = LadderQolLogic.findDownwardExtendTarget(List.of(
                new LadderQolLogic.ColumnCell(1, LadderQolLogic.ColumnCellKind.REPLACEABLE_WATER_SOURCE, true, false)
        ), 32);
        assertEquals(LadderQolLogic.ExtendOutcome.NO_BUILD_PERMISSION, noPerm.outcome());

        // 下方觸底／被方塊阻擋
        var blocked = LadderQolLogic.findDownwardExtendTarget(List.of(
                new LadderQolLogic.ColumnCell(1, LadderQolLogic.ColumnCellKind.SAME_LADDER, true, true),
                new LadderQolLogic.ColumnCell(2, LadderQolLogic.ColumnCellKind.BLOCKED, false, false)
        ), 32);
        assertEquals(LadderQolLogic.ExtendOutcome.BLOCKED, blocked.outcome());

        // 超過最大延伸深度
        List<LadderQolLogic.ColumnCell> deepChain = new ArrayList<>();
        for (int i = 1; i <= 32; i++) {
            deepChain.add(new LadderQolLogic.ColumnCell(i, LadderQolLogic.ColumnCellKind.SAME_LADDER, true, true));
        }
        var maxDepth = LadderQolLogic.findDownwardExtendTarget(deepChain, 32);
        assertEquals(LadderQolLogic.ExtendOutcome.MAX_DEPTH_REACHED, maxDepth.outcome());
    }
}
