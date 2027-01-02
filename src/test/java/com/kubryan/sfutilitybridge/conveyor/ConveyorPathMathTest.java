package com.kubryan.sfutilitybridge.conveyor;

import com.kubryan.sfutilitybridge.conveyor.ConveyorModels.BlockPos;
import com.kubryan.sfutilitybridge.conveyor.ConveyorPathMath.PathSample;
import com.kubryan.sfutilitybridge.conveyor.ConveyorPathMath.ValidationResult;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ConveyorPathMathTest {

    @Test
    void acceptsHorizontalOrthogonalAnd45DegreeSlopes() {
        ValidationResult horizX = ConveyorPathMath.validateSegment(new BlockPos(0, 64, 0), new BlockPos(10, 64, 0), 20.0);
        assertTrue(horizX.valid());
        assertEquals(10.0, horizX.totalLength(), 1e-6);
        assertFalse(horizX.segments().get(0).isSlope());

        ValidationResult horizZ = ConveyorPathMath.validateSegment(new BlockPos(0, 64, 0), new BlockPos(0, 64, -15), 20.0);
        assertTrue(horizZ.valid());
        assertEquals(15.0, horizZ.totalLength(), 1e-6);

        ValidationResult upSlope = ConveyorPathMath.validateSegment(new BlockPos(0, 64, 0), new BlockPos(6, 70, 0), 20.0);
        assertTrue(upSlope.valid());
        assertTrue(upSlope.segments().get(0).isSlope());
        assertEquals(Math.sqrt(72.0), upSlope.totalLength(), 1e-6);

        ValidationResult downSlope = ConveyorPathMath.validateSegment(new BlockPos(0, 70, 0), new BlockPos(0, 65, 5), 20.0);
        assertTrue(downSlope.valid());
        assertTrue(downSlope.segments().get(0).isSlope());
    }

    @Test
    void rejectsDiagonalHorizontalNon45SlopesAndLimitViolations() {
        // 水平斜線（非正交）
        assertFalse(ConveyorPathMath.validateSegment(new BlockPos(0, 64, 0), new BlockPos(3, 64, 4), 20.0).valid());
        // 非 45° 斜坡（dx=4, dy=2）
        assertFalse(ConveyorPathMath.validateSegment(new BlockPos(0, 64, 0), new BlockPos(4, 66, 0), 20.0).valid());
        // 垂直直上（dx=0, dz=0, dy=4）
        assertFalse(ConveyorPathMath.validateSegment(new BlockPos(0, 64, 0), new BlockPos(0, 68, 0), 20.0).valid());
        // 重複同點
        assertFalse(ConveyorPathMath.validateSegment(new BlockPos(5, 64, 5), new BlockPos(5, 64, 5), 20.0).valid());
        // 單段超過 20 格
        assertFalse(ConveyorPathMath.validateSegment(new BlockPos(0, 64, 0), new BlockPos(21, 64, 0), 20.0).valid());
        // 45° 斜坡 15x15 => 21.21 格超過 20 格
        assertFalse(ConveyorPathMath.validateSegment(new BlockPos(0, 64, 0), new BlockPos(15, 79, 0), 20.0).valid());

        // 總長超過 64 格（4 段 × 20 格 = 80 格）
        List<BlockPos> tooLong = List.of(
                new BlockPos(0, 64, 0),
                new BlockPos(20, 64, 0),
                new BlockPos(20, 64, 20),
                new BlockPos(40, 64, 20),
                new BlockPos(40, 64, 40)
        );
        assertFalse(ConveyorPathMath.validatePath(tooLong, 20.0, 64.0, 8).valid());
    }

    @Test
    void samplesPolylineCoordinatesAndComputesTwoBlockTiling() {
        List<BlockPos> path = List.of(
                new BlockPos(0, 64, 0),
                new BlockPos(10, 64, 0),
                new BlockPos(10, 68, 4)
        );
        ValidationResult res = ConveyorPathMath.validatePath(path, 20.0, 64.0, 8);
        assertTrue(res.valid());
        assertEquals(2, res.segments().size());

        PathSample start = ConveyorPathMath.sample(res.segments(), 0.0);
        assertEquals(0.5, start.x(), 1e-6);
        assertEquals(64.0, start.y(), 1e-6);
        assertEquals(0.5, start.z(), 1e-6);

        PathSample midFirst = ConveyorPathMath.sample(res.segments(), 5.0);
        assertEquals(5.5, midFirst.x(), 1e-6);
        assertEquals(64.0, midFirst.y(), 1e-6);
        assertEquals(0.5, midFirst.z(), 1e-6);
        assertEquals(0, midFirst.segmentIndex());

        double slopeLen = Math.sqrt(32.0);
        PathSample midSecond = ConveyorPathMath.sample(res.segments(), 10.0 + slopeLen * 0.5);
        assertEquals(10.5, midSecond.x(), 1e-6);
        assertEquals(66.0, midSecond.y(), 1e-6);
        assertEquals(2.5, midSecond.z(), 1e-6);
        assertEquals(1, midSecond.segmentIndex());

        // 每 2 格分段數驗證
        assertEquals(5, ConveyorPathMath.tileCountForSegment(10.0, 2.0));
        assertEquals(3, ConveyorPathMath.tileCountForSegment(Math.sqrt(32.0), 2.0));
        assertEquals(1, ConveyorPathMath.tileCountForSegment(1.0, 2.0));
    }
}
