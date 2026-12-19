package com.kubryan.sfutilitybridge.portal;

import com.kubryan.sfutilitybridge.portal.PortalConfig.FrameLimits;
import com.kubryan.sfutilitybridge.portal.PortalFrameValidator.BlockRole;
import com.kubryan.sfutilitybridge.portal.PortalModels.BlockPos;
import com.kubryan.sfutilitybridge.portal.PortalModels.PortalFrameBounds;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

class PortalFrameValidatorTest {

    private static final FrameLimits DEFAULT_LIMITS = FrameLimits.defaults();
    private static final FrameLimits STRICT_CORNERS = new FrameLimits(1, 15, 2, 15, false);

    private static Map<BlockPos, BlockRole> buildRect(
            PortalAxis axis,
            int normal,
            int outerMin,
            int outerMax,
            int bottomY,
            int topY,
            int coreAxisOffset,
            boolean includeCorners
    ) {
        Map<BlockPos, BlockRole> grid = new HashMap<>();
        for (int y = bottomY; y <= topY; y++) {
            for (int a = outerMin; a <= outerMax; a++) {
                boolean isLeftOrRight = (a == outerMin || a == outerMax);
                boolean isBottomOrTop = (y == bottomY || y == topY);
                if (isLeftOrRight && isBottomOrTop && !includeCorners) {
                    continue;
                }
                BlockPos pos = (axis == PortalAxis.X) ? new BlockPos(a, y, normal) : new BlockPos(normal, y, a);
                if (isLeftOrRight || isBottomOrTop) {
                    grid.put(pos, BlockRole.FRAME);
                }
            }
        }
        BlockPos core = (axis == PortalAxis.X)
                ? new BlockPos(coreAxisOffset, bottomY, normal)
                : new BlockPos(normal, bottomY, coreAxisOffset);
        grid.put(core, BlockRole.CORE);
        return grid;
    }

    private static PortalFrameValidator.BlockRoleQuery queryFrom(Map<BlockPos, BlockRole> map) {
        return (x, y, z) -> map.getOrDefault(new BlockPos(x, y, z), BlockRole.AIR);
    }

    @Test
    void validatesMinimum1x2FrameWithAndWithoutCorners() {
        Map<BlockPos, BlockRole> noCorners = buildRect(PortalAxis.X, 0, 0, 2, 64, 67, 1, false);
        Optional<PortalFrameBounds> res = PortalFrameValidator.validate(queryFrom(noCorners), new BlockPos(1, 64, 0), DEFAULT_LIMITS);
        assertTrue(res.isPresent());
        assertEquals(PortalAxis.X, res.get().axis());
        assertEquals(1, res.get().innerWidth());
        assertEquals(2, res.get().innerHeight());
        assertEquals(2, res.get().getInnerBlockCoords().size());

        // 嚴格要求角落時缺角必須拒絕
        assertTrue(PortalFrameValidator.validate(queryFrom(noCorners), new BlockPos(1, 64, 0), STRICT_CORNERS).isEmpty());

        // 補滿四角後嚴格模式亦通過
        Map<BlockPos, BlockRole> withCorners = buildRect(PortalAxis.X, 0, 0, 2, 64, 67, 1, true);
        assertTrue(PortalFrameValidator.validate(queryFrom(withCorners), new BlockPos(1, 64, 0), STRICT_CORNERS).isPresent());
    }

    @Test
    void validatesClassic2x3AndNonCenteredCoreOnWideFrame() {
        Map<BlockPos, BlockRole> classic = buildRect(PortalAxis.X, 5, 10, 13, 60, 64, 11, true);
        Optional<PortalFrameBounds> r1 = PortalFrameValidator.validate(queryFrom(classic), new BlockPos(11, 60, 5), DEFAULT_LIMITS);
        assertTrue(r1.isPresent());
        assertEquals(2, r1.get().innerWidth());
        assertEquals(3, r1.get().innerHeight());

        // 寬 5 高 4，核心偏左放置於底樑最左側內徑格（x=11）
        Map<BlockPos, BlockRole> offCenter = buildRect(PortalAxis.X, 5, 10, 16, 60, 65, 11, false);
        Optional<PortalFrameBounds> r2 = PortalFrameValidator.validate(queryFrom(offCenter), new BlockPos(11, 60, 5), DEFAULT_LIMITS);
        assertTrue(r2.isPresent());
        assertEquals(5, r2.get().innerWidth());
        assertEquals(4, r2.get().innerHeight());
    }

    @Test
    void validatesMaximum15x15AndRejects16x15() {
        Map<BlockPos, BlockRole> maxFrame = buildRect(PortalAxis.Z, 12, 0, 16, 70, 86, 1, false);
        Optional<PortalFrameBounds> ok = PortalFrameValidator.validate(queryFrom(maxFrame), new BlockPos(12, 70, 1), DEFAULT_LIMITS);
        assertTrue(ok.isPresent());
        assertEquals(PortalAxis.Z, ok.get().axis());
        assertEquals(15, ok.get().innerWidth());
        assertEquals(15, ok.get().innerHeight());
        assertEquals(225, ok.get().getInnerBlockCoords().size());

        Map<BlockPos, BlockRole> oversized = buildRect(PortalAxis.Z, 12, 0, 17, 70, 86, 1, true);
        assertTrue(PortalFrameValidator.validate(queryFrom(oversized), new BlockPos(12, 70, 1), DEFAULT_LIMITS).isEmpty());
    }

    @Test
    void rejectsNonFrameSubstituteBlockedInteriorAndDualCore() {
        // 原版方塊混充頂樑
        Map<BlockPos, BlockRole> vanillaSub = buildRect(PortalAxis.X, 0, 0, 3, 64, 68, 1, true);
        vanillaSub.put(new BlockPos(2, 68, 0), BlockRole.OTHER);
        assertTrue(PortalFrameValidator.validate(queryFrom(vanillaSub), new BlockPos(1, 64, 0), DEFAULT_LIMITS).isEmpty());

        // 門洞內部非空氣
        Map<BlockPos, BlockRole> blockedInterior = buildRect(PortalAxis.X, 0, 0, 3, 64, 68, 1, true);
        blockedInterior.put(new BlockPos(2, 66, 0), BlockRole.OTHER);
        assertTrue(PortalFrameValidator.validate(queryFrom(blockedInterior), new BlockPos(1, 64, 0), DEFAULT_LIMITS).isEmpty());

        // 底樑誤放第二顆核心
        Map<BlockPos, BlockRole> dualCore = buildRect(PortalAxis.X, 0, 0, 3, 64, 68, 1, true);
        dualCore.put(new BlockPos(2, 64, 0), BlockRole.CORE);
        assertTrue(PortalFrameValidator.validate(queryFrom(dualCore), new BlockPos(1, 64, 0), DEFAULT_LIMITS).isEmpty());
    }

    @Test
    void excludesOptionalCornersFromRequiredBreakCheck() {
        PortalFrameBounds bounds = new PortalFrameBounds(PortalAxis.X, 0, 0, 3, 64, 68, new BlockPos(1, 64, 0));
        // 角落 (0, 64, 0) 在 allowMissingCorners=true 時不視為必要結構
        assertTrue(bounds.isFrameOrCoreBlock(0, 64, 0));
        assertFalse(bounds.isRequiredFrameOrCoreBlock(0, 64, 0, true));
        assertTrue(bounds.isRequiredFrameOrCoreBlock(0, 64, 0, false));
        // 直柱 (0, 66, 0) 與核心 (1, 64, 0) 無論如何皆屬必要結構
        assertTrue(bounds.isRequiredFrameOrCoreBlock(0, 66, 0, true));
        assertTrue(bounds.isRequiredFrameOrCoreBlock(1, 64, 0, true));
    }
}
