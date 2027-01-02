package com.kubryan.sfutilitybridge.nether;

import com.kubryan.sfutilitybridge.nether.PortalCalcLogic.CalcResult;
import com.kubryan.sfutilitybridge.nether.PortalCalcLogic.DimensionKind;
import com.kubryan.sfutilitybridge.nether.PortalCalcLogic.ParsedArgs;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PortalCalcLogicTest {

    @Test
    void overworldToNetherUsesFloorDivForNegativeQuadrants() {
        CalcResult pos = PortalCalcLogic.calculate(DimensionKind.NORMAL, 800, 64, -160);
        assertTrue(pos.supported());
        assertEquals(DimensionKind.NETHER, pos.targetDimension());
        assertEquals(100, pos.targetX());
        assertEquals(64, pos.targetY());
        assertEquals(-20, pos.targetZ());
        assertFalse(pos.yClamped());

        // 負座標邊界：-1 -> -1、-8 -> -1、-9 -> -2
        assertEquals(-1, PortalCalcLogic.calculate(DimensionKind.NORMAL, -1, 64, -8).targetX());
        assertEquals(-1, PortalCalcLogic.calculate(DimensionKind.NORMAL, -1, 64, -8).targetZ());
        assertEquals(-2, PortalCalcLogic.calculate(DimensionKind.NORMAL, -9, 64, -9).targetX());
        assertEquals(-2, PortalCalcLogic.calculate(DimensionKind.NORMAL, -9, 64, -9).targetZ());
    }

    @Test
    void netherToOverworldMultipliesByEight() {
        CalcResult res = PortalCalcLogic.calculate(DimensionKind.NETHER, -12, 70, 25);
        assertTrue(res.supported());
        assertEquals(DimensionKind.NORMAL, res.targetDimension());
        assertEquals(-96, res.targetX());
        assertEquals(70, res.targetY());
        assertEquals(200, res.targetZ());
        assertFalse(res.yClamped());
    }

    @Test
    void clampsYCoordinateWithinSafeDimensionBounds() {
        // 主世界 Y=200 -> 地獄上限 120；主世界 Y=-50 -> 地獄下限 5
        CalcResult highNether = PortalCalcLogic.calculate(DimensionKind.NORMAL, 80, 200, 80);
        assertTrue(highNether.supported());
        assertEquals(120, highNether.targetY());
        assertTrue(highNether.yClamped());

        CalcResult lowNether = PortalCalcLogic.calculate(DimensionKind.NORMAL, 80, -50, 80);
        assertTrue(lowNether.supported());
        assertEquals(5, lowNether.targetY());
        assertTrue(lowNether.yClamped());

        // 地獄 Y=400 -> 主世界 315；地獄 Y=-100 -> 主世界 -60
        CalcResult highOverworld = PortalCalcLogic.calculate(DimensionKind.NETHER, 10, 400, 10);
        assertEquals(315, highOverworld.targetY());
        assertTrue(highOverworld.yClamped());

        CalcResult lowOverworld = PortalCalcLogic.calculate(DimensionKind.NETHER, 10, -100, 10);
        assertEquals(-60, lowOverworld.targetY());
        assertTrue(lowOverworld.yClamped());
    }

    @Test
    void rejectsUnsupportedDimensionsAndOutOfBoundsCoords() {
        assertEquals(DimensionKind.UNSUPPORTED, PortalCalcLogic.parseEnvironmentName("THE_END"));
        assertEquals(DimensionKind.UNSUPPORTED, PortalCalcLogic.parseEnvironmentName("CUSTOM"));
        assertEquals(DimensionKind.NORMAL, PortalCalcLogic.parseEnvironmentName("NORMAL"));
        assertEquals(DimensionKind.NETHER, PortalCalcLogic.parseEnvironmentName("NETHER"));

        CalcResult endRes = PortalCalcLogic.calculate(DimensionKind.UNSUPPORTED, 0, 64, 0);
        assertFalse(endRes.supported());
        assertNotNull(endRes.errorMessage());

        // 輸入超界
        assertFalse(PortalCalcLogic.calculate(DimensionKind.NORMAL, 30_000_000, 64, 0).supported());
        // 地獄 ×8 後超界
        assertFalse(PortalCalcLogic.calculate(DimensionKind.NETHER, 4_000_000, 64, 0).supported());
    }

    @Test
    void parsesAllCommandArgVariantsAndCounterpartWorlds() {
        // 無參數
        ParsedArgs empty = PortalCalcLogic.parseArgs(new String[0], 10, 64, -20);
        assertTrue(empty.valid());
        assertFalse(empty.createWaypoint());
        assertFalse(empty.hasExplicitCoords());
        assertEquals(10, empty.x());
        assertEquals(64, empty.y());
        assertEquals(-20, empty.z());

        // x z
        ParsedArgs xz = PortalCalcLogic.parseArgs(new String[]{"800", "-160"}, 0, 72, 0);
        assertTrue(xz.valid());
        assertTrue(xz.hasExplicitCoords());
        assertEquals(800, xz.x());
        assertEquals(72, xz.y());
        assertEquals(-160, xz.z());

        // x y z
        ParsedArgs xyz = PortalCalcLogic.parseArgs(new String[]{"100", "90", "200"}, 0, 64, 0);
        assertTrue(xyz.valid());
        assertEquals(90, xyz.y());

        // wp 模式多種組合
        ParsedArgs wpSelf = PortalCalcLogic.parseArgs(new String[]{"wp"}, 16, 64, 32);
        assertTrue(wpSelf.valid());
        assertTrue(wpSelf.createWaypoint());
        assertNull(wpSelf.customName());

        ParsedArgs wpNamedSelf = PortalCalcLogic.parseArgs(new String[]{"wp", "主城門"}, 16, 64, 32);
        assertTrue(wpNamedSelf.valid());
        assertTrue(wpNamedSelf.createWaypoint());
        assertEquals("主城門", wpNamedSelf.customName());

        ParsedArgs wpFull = PortalCalcLogic.parseArgs(new String[]{"wp", "800", "70", "-160", "冰雪", "基地"}, 0, 64, 0);
        assertTrue(wpFull.valid());
        assertTrue(wpFull.createWaypoint());
        assertEquals(800, wpFull.x());
        assertEquals(70, wpFull.y());
        assertEquals(-160, wpFull.z());
        assertEquals("冰雪 基地", wpFull.customName());

        ParsedArgs wpXzNamed = PortalCalcLogic.parseArgs(new String[]{"wp", "800", "-160", "礦場"}, 0, 65, 0);
        assertTrue(wpXzNamed.valid());
        assertEquals(65, wpXzNamed.y());
        assertEquals("礦場", wpXzNamed.customName());

        // 非法參數
        assertFalse(PortalCalcLogic.parseArgs(new String[]{"abc", "123"}, 0, 64, 0).valid());
        assertFalse(PortalCalcLogic.parseArgs(new String[]{"100"}, 0, 64, 0).valid());
        assertFalse(PortalCalcLogic.parseArgs(new String[]{"wp", "100"}, 0, 64, 0).valid());

        // 目標世界解析與預設名稱
        assertEquals("world_nether", PortalCalcLogic.resolveCounterpartWorldName(
                "world", DimensionKind.NETHER, List.of("other_nether", "world_nether")));
        assertEquals("world", PortalCalcLogic.resolveCounterpartWorldName(
                "world_nether", DimensionKind.NORMAL, List.of("resource", "world")));
        assertNull(PortalCalcLogic.resolveCounterpartWorldName("world", DimensionKind.NETHER, List.of()));
        assertEquals("地獄門 (10,-20)", PortalCalcLogic.defaultWaypointName(DimensionKind.NETHER, 10, -20));
        assertEquals("主世界門 (80,-160)", PortalCalcLogic.defaultWaypointName(DimensionKind.NORMAL, 80, -160));
    }
}
