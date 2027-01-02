package com.kubryan.sfutilitybridge.furniture.boardgame;

import com.kubryan.sfutilitybridge.furniture.FurnitureDefinition.LocalVec3;
import com.kubryan.sfutilitybridge.furniture.boardgame.BoardGameModels.GridCoord;
import com.kubryan.sfutilitybridge.furniture.boardgame.TabletopRayMath.HoloButtonBounds;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class TabletopRayMathTest {

    @Test
    void localToWorldAndWorldToLocalAreExactInversesAcrossRotations() {
        float[] yaws = {0f, 30f, 90f, 135f, 180f, 270f, 315f};
        for (float yaw : yaws) {
            double[] world = TabletopRayMath.localToWorld(
                    10, 64, -20, yaw, 0.125f, -0.0625f, 0.25f,
                    0.83f, 0.83f, 0.17f
            );
            float[] back = TabletopRayMath.worldToLocal(
                    10, 64, -20, yaw, 0.125f, -0.0625f, 0.25f,
                    world[0], world[1], world[2]
            );
            assertEquals(0.83f, back[0], 1e-4f, "yaw=" + yaw);
            assertEquals(0.83f, back[1], 1e-4f, "yaw=" + yaw);
            assertEquals(0.17f, back[2], 1e-4f, "yaw=" + yaw);
        }
    }

    @Test
    void raycastBoardCellHitsExactTargetCellForAllGridSizesAndRotations() {
        float[] yaws = {0f, 45f, 90f, 180f, 270f};
        int[] gridSizes = {9, 8, 4};

        for (float yaw : yaws) {
            for (int size : gridSizes) {
                int[][] samples = {{0, 0}, {0, size - 1}, {size / 2, size / 2}, {size - 1, 0}, {size - 1, size - 1}};
                for (int[] s : samples) {
                    LocalVec3 cellLocal = TabletopRayMath.cellCenterLocal(s[0], s[1], size, size);
                    double[] targetWorld = TabletopRayMath.localToWorld(
                            100, 70, 200, yaw, 0.0625f, 0f, -0.125f,
                            cellLocal.x(), cellLocal.y(), cellLocal.z()
                    );
                    // 模擬站在桌旁上方 (eye) 望向該格中心
                    double eyeX = targetWorld[0] + 0.9;
                    double eyeY = targetWorld[1] + 1.4;
                    double eyeZ = targetWorld[2] - 0.7;
                    GridCoord hit = TabletopRayMath.raycastBoardCell(
                            eyeX, eyeY, eyeZ,
                            targetWorld[0] - eyeX, targetWorld[1] - eyeY, targetWorld[2] - eyeZ,
                            100, 70, 200, yaw, 0.0625f, 0f, -0.125f,
                            size, size
                    );
                    assertEquals(new GridCoord(s[0], s[1]), hit,
                            "yaw=" + yaw + ", size=" + size + ", expected=(" + s[0] + "," + s[1] + ")");
                }
            }
        }
    }

    @Test
    void raycastRejectsUpwardAndOffBoardRays() {
        assertNull(TabletopRayMath.raycastBoardCell(
                0.5, 66.0, 0.5,
                0.0, 0.5, 0.0,
                0, 64, 0, 0f, 0f, 0f, 0f, 9, 9
        ), "朝上看應回傳 null");

        assertNull(TabletopRayMath.raycastBoardCell(
                5.0, 66.0, 5.0,
                0.0, -1.0, 0.0,
                0, 64, 0, 0f, 0f, 0f, 0f, 9, 9
        ), "落點在桌面外應回傳 null");
    }

    @Test
    void raycastHoloButtonPicksAimedButton() {
        List<HoloButtonBounds> buttons = List.of(
                new HoloButtonBounds("select:gomoku", -0.14f, 1.78f, 0.50f, 0.24f),
                new HoloButtonBounds("select:reversi", 0.50f, 1.78f, 0.50f, 0.24f),
                new HoloButtonBounds("select:memory", 1.14f, 1.78f, 0.50f, 0.24f)
        );
        double[] target = TabletopRayMath.localToWorld(0, 64, 0, 90f, 0f, 0f, 0f, 0.50f, 1.78f, 0.50f);
        double eyeX = target[0] + 1.5;
        double eyeY = target[1];
        double eyeZ = target[2];

        String hit = TabletopRayMath.raycastHoloButton(
                eyeX, eyeY, eyeZ,
                target[0] - eyeX, target[1] - eyeY, target[2] - eyeZ,
                0, 64, 0, 90f, 0f, 0f, 0f, buttons
        );
        assertEquals("select:reversi", hit);
    }
}
