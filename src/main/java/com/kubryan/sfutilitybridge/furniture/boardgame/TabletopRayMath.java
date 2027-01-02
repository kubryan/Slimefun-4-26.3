package com.kubryan.sfutilitybridge.furniture.boardgame;

import com.kubryan.sfutilitybridge.furniture.FurnitureDefinition.LocalVec3;
import com.kubryan.sfutilitybridge.furniture.FurniturePolicy;
import com.kubryan.sfutilitybridge.furniture.boardgame.BoardGameModels.GridCoord;

import java.util.List;

/**
 * 2×2 胡桃木棋盤桌純數學 3D 射線與局部座標映射工具（嚴禁引用 Bukkit / Paper API，供 JUnit 5 完整驗證）。
 * <p>
 * 座標基準與 {@link FurniturePolicy#transformLocalPoint} 完全一致：
 * anchor 方塊底部中心為 {@code (anchorX + 0.5, anchorY, anchorZ + 0.5)}；
 * 2×2 桌體局部佔據 {@code x ∈ [-0.5, +1.5]}、{@code z ∈ [-0.5, +1.5]}，中心位於 {@code (0.5, 0.83, 0.5)}。
 */
public final class TabletopRayMath {

    public static final float BOARD_CENTER_LOCAL_X = 0.50f;
    public static final float BOARD_CENTER_LOCAL_Z = 0.50f;
    public static final float BOARD_SURFACE_LOCAL_Y = 0.83f;
    public static final float BOARD_PLAYABLE_SPAN = 1.72f;
    public static final double MAX_RAY_DISTANCE = 6.2;
    public static final double MIN_RAY_DISTANCE = 0.10;

    /** 可點擊全息按鈕的局部幾何定義。 */
    public record HoloButtonBounds(
            String actionId,
            float localX,
            float localY,
            float localZ,
            float hitRadius
    ) {
    }

    private TabletopRayMath() {
    }

    /**
     * 計算指定格子中心在桌子局部座標系中的 {@code (lx, BOARD_SURFACE_LOCAL_Y, lz)}。
     */
    public static LocalVec3 cellCenterLocal(int row, int col, int rows, int cols) {
        float cellW = BOARD_PLAYABLE_SPAN / cols;
        float cellH = BOARD_PLAYABLE_SPAN / rows;
        float startX = BOARD_CENTER_LOCAL_X - BOARD_PLAYABLE_SPAN * 0.5f;
        float startZ = BOARD_CENTER_LOCAL_Z - BOARD_PLAYABLE_SPAN * 0.5f;
        float lx = startX + (col + 0.5f) * cellW;
        float lz = startZ + (row + 0.5f) * cellH;
        return new LocalVec3(lx, BOARD_SURFACE_LOCAL_Y, lz);
    }

    /**
     * 將桌子局部點轉換為世界座標（與 {@link FurniturePolicy#transformLocalPoint} 完全一致）。
     */
    public static double[] localToWorld(
            int anchorX,
            int anchorY,
            int anchorZ,
            float yawDegrees,
            float offsetX,
            float offsetY,
            float offsetZ,
            float localX,
            float localY,
            float localZ
    ) {
        LocalVec3 t = FurniturePolicy.transformLocalPoint(
                localX, localY, localZ, yawDegrees, offsetX, offsetY, offsetZ);
        return new double[]{
                anchorX + 0.5 + t.x(),
                anchorY + t.y(),
                anchorZ + 0.5 + t.z()
        };
    }

    /**
     * 將世界座標逆變換回桌子局部座標（{@link #localToWorld} 之精確逆運算）。
     */
    public static float[] worldToLocal(
            int anchorX,
            int anchorY,
            int anchorZ,
            float yawDegrees,
            float offsetX,
            float offsetY,
            float offsetZ,
            double worldX,
            double worldY,
            double worldZ
    ) {
        double dx = worldX - (anchorX + 0.5) - offsetX;
        double dy = worldY - anchorY - offsetY;
        double dz = worldZ - (anchorZ + 0.5) - offsetZ;

        // FurniturePolicy 正變換為 rotateY(-yaw)：
        // x' = x*cos - z*sin, z' = x*sin + z*cos
        // 其逆變換 rotateY(+yaw)：
        // x = x'*cos + z'*sin, z = -x'*sin + z'*cos
        double rad = Math.toRadians(FurniturePolicy.normalizeYaw(yawDegrees));
        double cos = Math.cos(rad);
        double sin = Math.sin(rad);
        double lx = dx * cos + dz * sin;
        double lz = -dx * sin + dz * cos;
        return new float[]{(float) lx, (float) dy, (float) lz};
    }

    /**
     * 計算玩家視線射線與 2×2 視覺桌面水平面的交點，並精準對應為棋盤格子座標 {@code (row, col)}。
     * 若視線未指向桌面有效棋盤範圍或超出距離，回傳 {@code null}。
     */
    public static GridCoord raycastBoardCell(
            double eyeX, double eyeY, double eyeZ,
            double dirX, double dirY, double dirZ,
            int anchorX, int anchorY, int anchorZ,
            float yawDegrees,
            float offsetX, float offsetY, float offsetZ,
            int rows, int cols
    ) {
        if (rows <= 0 || cols <= 0) {
            return null;
        }
        double dirLen = Math.sqrt(dirX * dirX + dirY * dirY + dirZ * dirZ);
        if (dirLen < 1e-6) {
            return null;
        }
        double ndx = dirX / dirLen;
        double ndy = dirY / dirLen;
        double ndz = dirZ / dirLen;

        // 必須由上方朝桌面看下
        if (ndy >= -1e-4) {
            return null;
        }

        double planeY = anchorY + offsetY + BOARD_SURFACE_LOCAL_Y;
        double t = (planeY - eyeY) / ndy;
        if (t < MIN_RAY_DISTANCE || t > MAX_RAY_DISTANCE) {
            return null;
        }

        double hitX = eyeX + ndx * t;
        double hitZ = eyeZ + ndz * t;

        float[] local = worldToLocal(
                anchorX, anchorY, anchorZ,
                yawDegrees, offsetX, offsetY, offsetZ,
                hitX, planeY, hitZ
        );
        float halfSpan = BOARD_PLAYABLE_SPAN * 0.5f;
        float relX = local[0] - (BOARD_CENTER_LOCAL_X - halfSpan);
        float relZ = local[2] - (BOARD_CENTER_LOCAL_Z - halfSpan);
        if (relX < 0f || relX >= BOARD_PLAYABLE_SPAN || relZ < 0f || relZ >= BOARD_PLAYABLE_SPAN) {
            return null;
        }

        int col = Math.min(cols - 1, Math.max(0, (int) Math.floor((relX / BOARD_PLAYABLE_SPAN) * cols)));
        int row = Math.min(rows - 1, Math.max(0, (int) Math.floor((relZ / BOARD_PLAYABLE_SPAN) * rows)));
        return new GridCoord(row, col);
    }

    /**
     * 計算玩家視線射線是否命中任一全息懸浮按鈕（取沿射線最近命中者；作為 Interaction 實體的雙保險備援）。
     */
    public static String raycastHoloButton(
            double eyeX, double eyeY, double eyeZ,
            double dirX, double dirY, double dirZ,
            int anchorX, int anchorY, int anchorZ,
            float yawDegrees,
            float offsetX, float offsetY, float offsetZ,
            List<HoloButtonBounds> buttons
    ) {
        if (buttons == null || buttons.isEmpty()) {
            return null;
        }
        double dirLen = Math.sqrt(dirX * dirX + dirY * dirY + dirZ * dirZ);
        if (dirLen < 1e-6) {
            return null;
        }
        double ndx = dirX / dirLen;
        double ndy = dirY / dirLen;
        double ndz = dirZ / dirLen;

        String bestId = null;
        double bestT = MAX_RAY_DISTANCE + 1.0;

        for (HoloButtonBounds btn : buttons) {
            double[] center = localToWorld(
                    anchorX, anchorY, anchorZ,
                    yawDegrees, offsetX, offsetY, offsetZ,
                    btn.localX(), btn.localY(), btn.localZ()
            );
            double ocX = center[0] - eyeX;
            double ocY = center[1] - eyeY;
            double ocZ = center[2] - eyeZ;
            double proj = ocX * ndx + ocY * ndy + ocZ * ndz;
            if (proj < MIN_RAY_DISTANCE || proj > MAX_RAY_DISTANCE) {
                continue;
            }
            double distSq = (ocX * ocX + ocY * ocY + ocZ * ocZ) - (proj * proj);
            double r = Math.max(0.08, btn.hitRadius());
            if (distSq <= r * r && proj < bestT) {
                bestT = proj;
                bestId = btn.actionId();
            }
        }
        return bestId;
    }
}
