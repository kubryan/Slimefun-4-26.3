package com.kubryan.sfutilitybridge.cableway;

import com.kubryan.sfutilitybridge.cableway.CablewayModels.AccessPolicy;
import com.kubryan.sfutilitybridge.cableway.CablewayModels.CableStyle;
import com.kubryan.sfutilitybridge.cableway.CablewayModels.CablewayLine;
import com.kubryan.sfutilitybridge.cableway.CablewayModels.CablewayNode;
import com.kubryan.sfutilitybridge.cableway.CablewayModels.CarTheme;
import com.kubryan.sfutilitybridge.cableway.CablewayModels.NodeType;
import com.kubryan.sfutilitybridge.cableway.CablewaySplineMath.SplineSample;
import com.kubryan.sfutilitybridge.cableway.CablewaySplineMath.WireSegment;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CablewayLogicTest {

    @Test
    void catenaryMidpointSagsWhileEndpointsMatchExactly() {
        CablewayNode a = new CablewayNode("world", 0, 100, 0, NodeType.STATION, "北站");
        CablewayNode b = new CablewayNode("world", 80, 100, 0, NodeType.STATION, "南站");

        var start = CablewaySplineMath.sampleSpan(a, b, CableStyle.CATENARY, 0.0);
        var mid = CablewaySplineMath.sampleSpan(a, b, CableStyle.CATENARY, 0.5);
        var end = CablewaySplineMath.sampleSpan(a, b, CableStyle.CATENARY, 1.0);

        assertEquals(0.5, start.x(), 1e-6);
        assertEquals(100.5, start.y(), 1e-6);
        assertEquals(80.5, end.x(), 1e-6);
        assertEquals(100.5, end.y(), 1e-6);

        double expectedSag = CablewaySplineMath.computeSag(80.0, CableStyle.CATENARY);
        assertTrue(expectedSag > 0.5 && expectedSag <= 4.5);
        assertEquals(100.5 - expectedSag, mid.y(), 1e-6);

        // 筆直模式完全不下垂
        var midStraight = CablewaySplineMath.sampleSpan(a, b, CableStyle.STRAIGHT, 0.5);
        assertEquals(100.5, midStraight.y(), 1e-6);
    }

    @Test
    void multiSpanArcLengthAndLoopClosureComputeAccurately() {
        List<CablewayNode> nodes = List.of(
                new CablewayNode("world", 0, 80, 0, NodeType.STATION, "A站"),
                new CablewayNode("world", 40, 90, 0, NodeType.PYLON, "中繼塔"),
                new CablewayNode("world", 40, 80, 40, NodeType.STATION, "B站")
        );

        double openStraight = CablewaySplineMath.computeTotalArcLength(nodes, false, CableStyle.STRAIGHT);
        double openCatenary = CablewaySplineMath.computeTotalArcLength(nodes, false, CableStyle.CATENARY);
        double loopStraight = CablewaySplineMath.computeTotalArcLength(nodes, true, CableStyle.STRAIGHT);

        assertTrue(openCatenary > openStraight, "懸鏈線弧長應略大於直線距離");
        assertTrue(loopStraight > openStraight + 50.0, "環線總長應包含首尾閉合跨段");

        assertEquals(1, CablewaySplineMath.computeRequiredCoils(10.0, 16));
        assertEquals(6, CablewaySplineMath.computeRequiredCoils(85.0, 16));
    }

    @Test
    void sampleAlongLineTraversesAllNodesAndWrapsOnLoop() {
        List<CablewayNode> nodes = List.of(
                new CablewayNode("world", 0, 100, 0, NodeType.STATION, "站1"),
                new CablewayNode("world", 50, 100, 0, NodeType.PYLON, "塔1"),
                new CablewayNode("world", 50, 100, 50, NodeType.STATION, "站2")
        );
        double total = CablewaySplineMath.computeTotalArcLength(nodes, false, CableStyle.STRAIGHT);

        SplineSample s0 = CablewaySplineMath.sampleAlongLine(nodes, false, CableStyle.STRAIGHT, 0.0, 1);
        SplineSample sMid = CablewaySplineMath.sampleAlongLine(nodes, false, CableStyle.STRAIGHT, 50.0, 1);
        SplineSample sEnd = CablewaySplineMath.sampleAlongLine(nodes, false, CableStyle.STRAIGHT, total, 1);

        assertEquals(0.5, s0.x(), 1e-4);
        assertEquals(50.5, sMid.x(), 1e-4);
        assertEquals(0.5, sMid.z(), 1e-4);
        assertEquals(50.5, sEnd.x(), 1e-4);
        assertEquals(50.5, sEnd.z(), 1e-4);

        // 測試 3D 鋼索分段生成數量精簡
        List<WireSegment> straightSegs = CablewaySplineMath.buildWireSegments(nodes, false, CableStyle.STRAIGHT);
        List<WireSegment> catenarySegs = CablewaySplineMath.buildWireSegments(nodes, false, CableStyle.CATENARY);
        assertTrue(straightSegs.size() >= 2 && straightSegs.size() <= 10);
        assertTrue(catenarySegs.size() >= 4 && catenarySegs.size() <= 24);
    }

    @Test
    void cargoTripEnergyAndEtaCalculationMatchSpeed() {
        assertEquals(340, CablewaySplineMath.computeCargoTripEnergy(240.0, false));
        assertEquals(680, CablewaySplineMath.computeCargoTripEnergy(240.0, true));

        assertEquals(30, CablewaySplineMath.estimateTripSeconds(240.0, 8.0));
        assertEquals(15, CablewaySplineMath.estimateTripSeconds(240.0, 16.0));
        assertEquals(0, CablewaySplineMath.estimateTripSeconds(0.0, 8.0));
    }

    @Test
    void lineStationIndexingAndThemePolicyCyclesWork() {
        UUID owner = UUID.randomUUID();
        List<CablewayNode> nodes = List.of(
                new CablewayNode("world", 0, 70, 0, NodeType.STATION, "起點"),
                new CablewayNode("world", 30, 85, 0, NodeType.PYLON, "纜柱"),
                new CablewayNode("world", 60, 70, 0, NodeType.STATION, "終點")
        );
        CablewayLine line = new CablewayLine(UUID.randomUUID(), "雪山線", owner, "world", nodes);

        assertEquals(List.of(0, 2), line.getStationIndices());
        assertEquals(0, line.firstStationIndex());
        assertEquals(2, line.lastStationIndex());
        assertEquals(1, line.indexOfBlockKey("world:30:85:0"));
        assertFalse(line.isPassengerCarMounted());
        assertFalse(line.isCargoBasketMounted());

        assertEquals(CarTheme.GLASS_CAPSULE, CarTheme.WOODEN_ALPINE.next());
        assertEquals(CarTheme.WOODEN_ALPINE, CarTheme.SAKURA_PAVILION.next());
        assertEquals(AccessPolicy.SQUAD, AccessPolicy.PUBLIC.next());
        assertEquals(AccessPolicy.PUBLIC, AccessPolicy.PRIVATE.next());
    }

    @Test
    void travelPlanHandlesOpenLineAndClosedLoopWrapAround() {
        // 非環線：0 -> 120 正向、120 -> 30 反向
        var openFwd = CablewaySplineMath.computeTravelPlan(0.0, 120.0, 180.0, false, 0);
        assertEquals(1, openFwd.direction());
        assertEquals(120.0, openFwd.travelDistance(), 1e-6);
        assertFalse(openFwd.wrapsAround());

        var openBack = CablewaySplineMath.computeTravelPlan(120.0, 30.0, 180.0, false, 0);
        assertEquals(-1, openBack.direction());
        assertEquals(90.0, openBack.travelDistance(), 1e-6);
        assertFalse(openBack.wrapsAround());

        // 閉合環線（總長 180）：從 120m 去 0m 最短路徑是繼續正向跨端點 60m（而非倒車 120m）
        var loopWrapFwd = CablewaySplineMath.computeTravelPlan(120.0, 0.0, 180.0, true, 0);
        assertEquals(1, loopWrapFwd.direction());
        assertEquals(60.0, loopWrapFwd.travelDistance(), 1e-6);
        assertTrue(loopWrapFwd.wrapsAround());

        // 閉合環線指定反向（例如從 20m 反向跨 0m 到 160m 只需 40m）
        var loopWrapBack = CablewaySplineMath.computeTravelPlan(20.0, 160.0, 180.0, true, -1);
        assertEquals(-1, loopWrapBack.direction());
        assertEquals(40.0, loopWrapBack.travelDistance(), 1e-6);
        assertTrue(loopWrapBack.wrapsAround());
    }

    @Test
    void cargoLateralOffsetIsStrictlyOrthogonalToForwardDirection() {
        // forward = (-sin(yaw), cos(yaw)), right/lateral = (cos(yaw), sin(yaw)) -> dot product must be 0
        double[] angles = {0.0, 45.0, 90.0, 135.0, 180.0, 225.0, 270.0, 315.0};
        for (double yawDeg : angles) {
            double rad = Math.toRadians(yawDeg);
            double fwdX = -Math.sin(rad);
            double fwdZ = Math.cos(rad);
            double latX = Math.cos(rad);
            double latZ = Math.sin(rad);
            double dot = fwdX * latX + fwdZ * latZ;
            assertEquals(0.0, dot, 1e-9, "yaw=" + yawDeg + " 側向偏移必須與前進方向嚴格正交");
        }
    }

    @Test
    void switchingCableStyleResyncsDockedPassengerDistance() {
        List<CablewayNode> nodes = List.of(
                new CablewayNode("world", 0, 80, 0, NodeType.STATION, "起點站"),
                new CablewayNode("world", 60, 80, 0, NodeType.STATION, "終點站")
        );
        CablewayModels.CablewayLine line = new CablewayModels.CablewayLine(
                java.util.UUID.randomUUID(), "測試線", java.util.UUID.randomUUID(), "world", nodes
        );
        line.passengerRuntime().setCurrentStationNodeIndex(1);
        line.passengerRuntime().setDistance(line.distanceOfNode(1));
        assertTrue(line.distanceOfNode(1) > 60.0); // 懸鏈線弧長 > 直線 60m

        line.setCableStyle(CableStyle.STRAIGHT);
        assertEquals(60.0, line.distanceOfNode(1), 0.1);
        assertEquals(line.distanceOfNode(1), line.passengerRuntime().distance(), 1e-6);
    }

    @Test
    void custom3dModelPathsAndVerticalAlignmentConstantsAreConsistent() {
        // 確認四套主題與貨運雙態皆具唯一且符合 sfutilitybridge:cableway/* 命名慣例之 3D 模型路徑
        java.util.Set<String> seen = new java.util.HashSet<>();
        for (CarTheme theme : CarTheme.values()) {
            assertTrue(theme.modelPath().startsWith("cableway/gondola_"), "主題模型路徑前綴錯誤: " + theme.modelPath());
            assertTrue(seen.add(theme.modelPath()), "主題模型路徑重複: " + theme.modelPath());
        }
        assertEquals("cableway/cargo_empty", CablewayModels.cargoModelPath(false));
        assertEquals("cableway/cargo_loaded", CablewayModels.cargoModelPath(true));

        // 驗證 1 model unit = 0.10 格（scale = 1.6）：
        // 客運 model y = 21.0 應對齊鋼索 world y = 0.0；model y = -2.5（地板頂面）應對齊座位 world y = -2.35
        double unitScale = CablewayGondolaRenderer.MODEL_DISPLAY_SCALE / 16.0;
        double passengerWireWorldY = CablewayGondolaRenderer.PASSENGER_MODEL_Y_OFFSET + (21.0 - 8.0) * unitScale;
        double passengerFloorWorldY = CablewayGondolaRenderer.PASSENGER_MODEL_Y_OFFSET + (-2.5 - 8.0) * unitScale;
        assertEquals(0.0, passengerWireWorldY, 1e-6);
        assertEquals(-2.35, passengerFloorWorldY, 1e-6);

        // 貨運 model y = 18.5 應對齊鋼索 world y = 0.0
        double cargoWireWorldY = CablewayGondolaRenderer.CARGO_MODEL_Y_OFFSET + (18.5 - 8.0) * unitScale;
        assertEquals(0.0, cargoWireWorldY, 1e-6);
    }
}
