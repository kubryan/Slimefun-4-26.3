package com.kubryan.sfutilitybridge.ladder;

import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * 梯子體驗升級（Ladder QoL）純邏輯工具：
 * <ul>
 *     <li>快速滑落（視角向下且未蹲下、未觸地）與輕量加速上爬（視角向上且正在上升）。</li>
 *     <li>手持梯子右鍵既有梯子向下延伸鋪設（支援含水梯子、背後實心支撐與領地權限檢核）。</li>
 * </ul>
 */
public final class LadderQolLogic {

    public static final double DEFAULT_SLIDE_PITCH_MIN = 55.0;
    public static final double DEFAULT_SLIDE_SPEED = 0.35;
    public static final double DEFAULT_CLIMB_PITCH_MAX = -45.0;
    public static final double DEFAULT_CLIMB_SPEED = 0.22;
    public static final int DEFAULT_MAX_EXTEND_DEPTH = 32;

    public enum LadderMoveAction {
        NONE,
        FAST_SLIDE_DOWN,
        FAST_CLIMB_UP
    }

    public record LadderMoveDecision(
            LadderMoveAction action,
            double targetYVelocity,
            boolean clearFallDistance
    ) {
        public static final LadderMoveDecision NO_OP = new LadderMoveDecision(LadderMoveAction.NONE, 0.0, false);
    }

    public enum ColumnCellKind {
        SAME_LADDER,
        REPLACEABLE_AIR,
        REPLACEABLE_WATER_SOURCE,
        BLOCKED
    }

    public record ColumnCell(
            int depth,
            ColumnCellKind kind,
            boolean hasSolidSupportBehind,
            boolean hasBuildPermission
    ) {
    }

    public enum ExtendOutcome {
        PLACE_DRY,
        PLACE_WATERLOGGED,
        NO_SUPPORT,
        NO_BUILD_PERMISSION,
        BLOCKED,
        MAX_DEPTH_REACHED
    }

    public record ExtendDecision(ExtendOutcome outcome, int targetDepth) {
    }

    private LadderQolLogic() {
    }

    public static double clampSlideSpeed(double speed) {
        if (!Double.isFinite(speed)) {
            return DEFAULT_SLIDE_SPEED;
        }
        return Math.max(0.15, Math.min(0.55, Math.abs(speed)));
    }

    public static double clampClimbSpeed(double speed) {
        if (!Double.isFinite(speed)) {
            return DEFAULT_CLIMB_SPEED;
        }
        return Math.max(0.12, Math.min(0.30, Math.abs(speed)));
    }

    public static int clampMaxExtendDepth(int depth) {
        return Math.max(1, Math.min(64, depth));
    }

    /**
     * 計算玩家在梯子內的加速動作：
     * <ul>
     *     <li>快速滑落：{@code pitch >= slideDownPitchMin}、未蹲下、未觸地且 {@code deltaY <= 0.02} → 向下速度 {@code -slideSpeed} 並清除摔落傷害。</li>
     *     <li>輕量加速上爬：{@code pitch <= climbUpPitchMax}、未蹲下且正在上升（{@code deltaY > 0.05}）→ 向上速度 {@code +climbSpeed}。</li>
     * </ul>
     */
    public static LadderMoveDecision computeLadderMove(
            boolean featureEnabled,
            boolean playerPrefEnabled,
            boolean isSneaking,
            boolean isFlyingOrSpecialState,
            boolean isInLadder,
            boolean isOnGround,
            float pitch,
            double deltaY,
            boolean fastSlideEnabled,
            double slideDownPitchMin,
            double slideDownSpeed,
            boolean fastClimbEnabled,
            double climbUpPitchMax,
            double climbUpSpeed
    ) {
        if (!featureEnabled || !playerPrefEnabled || isSneaking || isFlyingOrSpecialState || !isInLadder) {
            return LadderMoveDecision.NO_OP;
        }
        if (fastSlideEnabled && !isOnGround && pitch >= slideDownPitchMin && deltaY <= 0.02) {
            return new LadderMoveDecision(
                    LadderMoveAction.FAST_SLIDE_DOWN,
                    -clampSlideSpeed(slideDownSpeed),
                    true
            );
        }
        if (fastClimbEnabled && pitch <= climbUpPitchMax && deltaY > 0.05) {
            return new LadderMoveDecision(
                    LadderMoveAction.FAST_CLIMB_UP,
                    clampClimbSpeed(climbUpSpeed),
                    false
            );
        }
        return LadderMoveDecision.NO_OP;
    }

    /**
     * 沿著既有梯子由上而下掃描目標延伸格位（僅限向下延伸）。
     * <ul>
     *     <li>連續相同朝向的 {@code SAME_LADDER} 會繼續往下穿透掃描。</li>
     *     <li>遇到第一個空氣或水源格時，檢查背後是否有實心支撐方塊與領地建造權限，決定放置乾梯子或含水梯子。</li>
     *     <li>遇到其他方塊回傳 {@code BLOCKED}；超過 {@code maxDepth} 仍為梯子回傳 {@code MAX_DEPTH_REACHED}。</li>
     * </ul>
     */
    public static ExtendDecision findDownwardExtendTarget(@Nullable List<ColumnCell> cellsBelow, int maxDepth) {
        int limit = clampMaxExtendDepth(maxDepth);
        if (cellsBelow == null || cellsBelow.isEmpty()) {
            return new ExtendDecision(ExtendOutcome.MAX_DEPTH_REACHED, 0);
        }
        int checked = 0;
        for (ColumnCell cell : cellsBelow) {
            if (cell == null) {
                continue;
            }
            checked++;
            if (checked > limit || cell.depth() > limit) {
                return new ExtendDecision(ExtendOutcome.MAX_DEPTH_REACHED, limit);
            }
            switch (cell.kind()) {
                case SAME_LADDER -> {
                    // 繼續向下尋找底端空位
                }
                case REPLACEABLE_AIR, REPLACEABLE_WATER_SOURCE -> {
                    if (!cell.hasSolidSupportBehind()) {
                        return new ExtendDecision(ExtendOutcome.NO_SUPPORT, cell.depth());
                    }
                    if (!cell.hasBuildPermission()) {
                        return new ExtendDecision(ExtendOutcome.NO_BUILD_PERMISSION, cell.depth());
                    }
                    return new ExtendDecision(
                            cell.kind() == ColumnCellKind.REPLACEABLE_WATER_SOURCE
                                    ? ExtendOutcome.PLACE_WATERLOGGED
                                    : ExtendOutcome.PLACE_DRY,
                            cell.depth()
                    );
                }
                case BLOCKED -> {
                    return new ExtendDecision(ExtendOutcome.BLOCKED, cell.depth());
                }
            }
        }
        return new ExtendDecision(ExtendOutcome.MAX_DEPTH_REACHED, checked);
    }
}
