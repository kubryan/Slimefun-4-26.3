package com.kubryan.sfutilitybridge.elevator;

import com.kubryan.sfutilitybridge.elevator.ElevatorModels.AccessMode;
import com.kubryan.sfutilitybridge.elevator.ElevatorModels.DoorFacing;
import com.kubryan.sfutilitybridge.elevator.ElevatorModels.ElevatorFloor;
import com.kubryan.sfutilitybridge.elevator.ElevatorModels.ShaftSize;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

/**
 * 平滑實體電梯純靜態運動與校驗引擎（零 Bukkit / Paper {@code Registry} 依賴）。
 * <p>
 * 包含：
 * <ul>
 *     <li>Smoothstep / Cubic Hermite S-curve 加減速行程剖析與取樣</li>
 *     <li>3×3 與 2×2（4 象限可調）井道中心點與淨空截面積計算</li>
 *     <li>樓層距離、高度、間距與上限校驗</li>
 *     <li>乘位偏移矩陣、權限矩陣、音樂門檻與耗電量純邏輯判定</li>
 * </ul>
 */
public final class ElevatorMotionMath {

    public static final double DEFAULT_ACCEL_SECONDS = 0.4;
    public static final double DEFAULT_DECEL_SECONDS = 0.5;

    private static final double[][] SEATS_3X3 = {
            {-0.55, -0.55},
            {0.55, -0.55},
            {-0.55, 0.55},
            {0.55, 0.55}
    };

    private static final double[][] SEATS_2X2 = {
            {-0.36, 0.0},
            {0.36, 0.0}
    };

    private ElevatorMotionMath() {
    }

    // ==================== 井道幾何與對齊 ====================

    /** 計算井道水平中心 X（3×3 為捲揚機正中心，2×2 依象限偏移對齊 2 格中心線） */
    public static double shaftCenterX(int pulleyX, ShaftSize size, int offsetX) {
        if (size == ShaftSize.COMPACT_2X2) {
            int ox = (offsetX < 0) ? -1 : 0;
            return pulleyX + ox + 1.0;
        }
        return pulleyX + 0.5;
    }

    /** 計算井道水平中心 Z */
    public static double shaftCenterZ(int pulleyZ, ShaftSize size, int offsetZ) {
        if (size == ShaftSize.COMPACT_2X2) {
            int oz = (offsetZ < 0) ? -1 : 0;
            return pulleyZ + oz + 1.0;
        }
        return pulleyZ + 0.5;
    }

    /**
     * 放置捲揚機時依玩家面朝 Yaw 自動推導 2×2 緊湊井道初始象限偏移 {@code {ox, oz}}（各為 {@code 0} 或 {@code -1}）。
     * Minecraft Yaw：0=+Z(南), 90=-X(西), 180/-180=-Z(北), -90/270=+X(東)。
     */
    public static int[] resolveInitialOffsetFromYaw(float playerYaw) {
        double rad = Math.toRadians(playerYaw);
        double lookX = -Math.sin(rad);
        double lookZ = Math.cos(rad);
        int ox = (lookX < 0.0) ? -1 : 0;
        int oz = (lookZ < 0.0) ? -1 : 0;
        return new int[]{ox, oz};
    }

    /** 循環切換 2×2 的 4 個象限（供管理選單微調） */
    public static int[] nextCompactQuadrant(int offsetX, int offsetZ) {
        int ox = (offsetX < 0) ? -1 : 0;
        int oz = (offsetZ < 0) ? -1 : 0;
        if (ox == 0 && oz == 0) return new int[]{-1, 0};
        if (ox == -1 && oz == 0) return new int[]{-1, -1};
        if (ox == -1 && oz == -1) return new int[]{0, -1};
        return new int[]{0, 0};
    }

    public static String describeQuadrant(int offsetX, int offsetZ) {
        String ns = (offsetZ < 0) ? "北" : "南";
        String ew = (offsetX < 0) ? "西" : "東";
        return ew + ns + "象限 (" + (offsetX < 0 ? "-1" : "+0") + ", " + (offsetZ < 0 ? "-1" : "+0") + ")";
    }

    /** 回傳井道淨空掃描所需的水平方塊座標集合（3×3 共 9 格，2×2 共 4 格） */
    public static List<int[]> shaftFootprintColumns(int pulleyX, int pulleyZ, ShaftSize size, int offsetX, int offsetZ) {
        List<int[]> cols = new ArrayList<>(size == ShaftSize.STANDARD_3X3 ? 9 : 4);
        if (size == ShaftSize.STANDARD_3X3) {
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    cols.add(new int[]{pulleyX + dx, pulleyZ + dz});
                }
            }
        } else {
            int ox = (offsetX < 0) ? -1 : 0;
            int oz = (offsetZ < 0) ? -1 : 0;
            for (int dx = 0; dx <= 1; dx++) {
                for (int dz = 0; dz <= 1; dz++) {
                    cols.add(new int[]{pulleyX + ox + dx, pulleyZ + oz + dz});
                }
            }
        }
        return cols;
    }

    /** 依樓層面板／出口座標相對於井道中心計算預設開門方向 */
    public static DoorFacing computeDoorFacing(double shaftCenterX, double shaftCenterZ, double targetX, double targetZ) {
        return DoorFacing.fromDelta(targetX - shaftCenterX, targetZ - shaftCenterZ);
    }

    /** 回傳乘位局部偏移陣列 {@code [dx, dz]} */
    public static double[][] seatOffsets(ShaftSize size) {
        return (size == ShaftSize.COMPACT_2X2) ? SEATS_2X2 : SEATS_3X3;
    }

    // ==================== S-curve 平滑加減速運動學 ====================

    /**
     * S-curve 行程時間剖析（Smoothstep 速度斜坡，C¹ 連續無頓挫）。
     * <p>
     * 當總行程 $H$ 足夠長時採「加速 {@code ta} → 等速巡航 {@code tc} → 減速 {@code td}」；
     * 當 $H$ 較短時等比縮放加減速時間與峰值速度，確保 3 格短程一樣平滑不超速震盪。
     */
    public record TripProfile(
            double distance,
            double peakSpeed,
            double accelSec,
            double cruiseSec,
            double decelSec,
            double totalSec
    ) {
    }

    public static TripProfile buildTripProfile(double distanceBlocks, double maxSpeedBlocksPerSec) {
        return buildTripProfile(distanceBlocks, maxSpeedBlocksPerSec, DEFAULT_ACCEL_SECONDS, DEFAULT_DECEL_SECONDS);
    }

    public static TripProfile buildTripProfile(
            double distanceBlocks,
            double maxSpeedBlocksPerSec,
            double accelSeconds,
            double decelSeconds
    ) {
        double h = Math.abs(distanceBlocks);
        double vMax = Math.max(0.5, maxSpeedBlocksPerSec);
        double ta = Math.max(0.05, accelSeconds);
        double td = Math.max(0.05, decelSeconds);
        if (h <= 1e-6) {
            return new TripProfile(0.0, 0.0, 0.0, 0.0, 0.0, 0.0);
        }
        // Smoothstep 速度斜坡之面積恰為 0.5 * vPeak * t
        double minRampDistance = 0.5 * vMax * (ta + td);
        if (h >= minRampDistance) {
            double cruiseDist = h - minRampDistance;
            double tc = cruiseDist / vMax;
            return new TripProfile(h, vMax, ta, tc, td, ta + tc + td);
        }
        // 短行程自動縮放加減速時間與峰值速度：0.5 * (k*vMax) * k*(ta+td) = H => k = sqrt(H / minRampDistance)
        double k = Math.sqrt(h / minRampDistance);
        double effTa = ta * k;
        double effTd = td * k;
        double effPeak = vMax * k;
        return new TripProfile(h, effPeak, effTa, 0.0, effTd, effTa + effTd);
    }

    /**
     * 依 Smoothstep 積分計算時間 {@code elapsedSec} 的歸一化行程進度 {@code [0.0, 1.0]}。
     * 起點恆為 {@code 0.0}、終點恆為 {@code 1.0}、單調遞增且速度於起終點皆為 0。
     */
    public static double sampleProgress(TripProfile profile, double elapsedSec) {
        if (profile.distance() <= 1e-6 || profile.totalSec() <= 1e-6) {
            return 1.0;
        }
        if (elapsedSec <= 0.0) {
            return 0.0;
        }
        if (elapsedSec >= profile.totalSec()) {
            return 1.0;
        }
        double ta = profile.accelSec();
        double tc = profile.cruiseSec();
        double td = profile.decelSec();
        double vPeak = profile.peakSpeed();
        double h = profile.distance();

        double traveled;
        if (elapsedSec <= ta) {
            double u = elapsedSec / ta;
            // ∫_0^u (3s^2 - 2s^3) ds = u^3 - 0.5 u^4
            traveled = vPeak * ta * (u * u * u - 0.5 * u * u * u * u);
        } else if (elapsedSec <= ta + tc) {
            traveled = 0.5 * vPeak * ta + vPeak * (elapsedSec - ta);
        } else {
            double u = (elapsedSec - ta - tc) / td;
            double w = Math.max(0.0, 1.0 - u);
            traveled = h - vPeak * td * (w * w * w - 0.5 * w * w * w * w);
        }
        return Math.max(0.0, Math.min(1.0, traveled / h));
    }

    /** 取樣當前電梯轎廂底板 Y 座標 */
    public static double sampleY(double startY, double endY, TripProfile profile, double elapsedSec) {
        double p = sampleProgress(profile, elapsedSec);
        return startY + (endY - startY) * p;
    }

    /** 估算單趟耗時秒數（向上取整，至少 1 秒） */
    public static int estimateTripSeconds(double distanceBlocks, double speedBlocksPerSec) {
        TripProfile p = buildTripProfile(distanceBlocks, speedBlocksPerSec);
        return Math.max(1, (int) Math.ceil(p.totalSec()));
    }

    /** 計算平滑滑門開度插值（Smoothstep 0..1） */
    public static double smoothstep(double t) {
        double u = Math.max(0.0, Math.min(1.0, t));
        return u * u * (3.0 - 2.0 * u);
    }

    // ==================== 樓層對齊與衝突驗證 ====================

    public enum FloorValidationError {
        NONE,
        MAX_FLOORS_REACHED,
        HORIZONTAL_OUT_OF_RANGE,
        ABOVE_PULLEY_LIMIT,
        EXCEEDS_MAX_TRAVEL_HEIGHT,
        FLOOR_GAP_TOO_SMALL,
        PANEL_ALREADY_BOUND
    }

    public record FloorValidationResult(FloorValidationError error, String detail) {
        public boolean isOk() { return error == FloorValidationError.NONE; }

        public static FloorValidationResult ok() {
            return new FloorValidationResult(FloorValidationError.NONE, "");
        }
    }

    /**
     * 校驗新增樓層呼叫面板是否符合井道水平距離、頂部淨空、最大行程與相鄰樓層間距約束。
     */
    public static FloorValidationResult validateNewFloor(
            int pulleyX,
            int pulleyY,
            int pulleyZ,
            ShaftSize size,
            int offsetX,
            int offsetZ,
            Collection<ElevatorFloor> existingFloors,
            int panelX,
            int panelY,
            int panelZ,
            int candidateFloorY,
            int maxFloors,
            int maxTravelHeight,
            int minFloorGap,
            int maxPanelHorizontalDistance
    ) {
        if (existingFloors.size() >= maxFloors) {
            return new FloorValidationResult(
                    FloorValidationError.MAX_FLOORS_REACHED,
                    "每部電梯最多僅支援 " + maxFloors + " 層樓。"
            );
        }
        for (ElevatorFloor existing : existingFloors) {
            if (existing.panelX() == panelX && existing.panelY() == panelY && existing.panelZ() == panelZ) {
                return new FloorValidationResult(
                        FloorValidationError.PANEL_ALREADY_BOUND,
                        "此呼叫面板已經綁定在此電梯上。"
                );
            }
        }
        double cx = shaftCenterX(pulleyX, size, offsetX);
        double cz = shaftCenterZ(pulleyZ, size, offsetZ);
        double hDist = Math.hypot((panelX + 0.5) - cx, (panelZ + 0.5) - cz);
        // 允許中心距離 <= maxPanelHorizontalDistance + 0.75（涵蓋 3×3 井道邊壁加 1~2 格面板擺位）
        if (hDist > maxPanelHorizontalDistance + 0.75) {
            return new FloorValidationResult(
                    FloorValidationError.HORIZONTAL_OUT_OF_RANGE,
                    String.format(java.util.Locale.ROOT,
                            "呼叫面板距離井道中心 %.1f 格，超出允許上限（%d 格）。", hDist, maxPanelHorizontalDistance)
            );
        }
        if (candidateFloorY > pulleyY - 3) {
            return new FloorValidationResult(
                    FloorValidationError.ABOVE_PULLEY_LIMIT,
                    "樓層高度 (Y=" + candidateFloorY + ") 必須低於捲揚機至少 3 格（上限 Y=" + (pulleyY - 3) + "）。"
            );
        }
        int drop = pulleyY - candidateFloorY;
        if (drop > maxTravelHeight) {
            return new FloorValidationResult(
                    FloorValidationError.EXCEEDS_MAX_TRAVEL_HEIGHT,
                    "樓層距離頂部捲揚機 " + drop + " 格，超出最大行程上限（" + maxTravelHeight + " 格）。"
            );
        }
        // 也檢查整部電梯最高與最低樓層跨度
        int minY = candidateFloorY;
        int maxY = candidateFloorY;
        for (ElevatorFloor existing : existingFloors) {
            if (Math.abs(existing.floorY() - candidateFloorY) < minFloorGap) {
                return new FloorValidationResult(
                        FloorValidationError.FLOOR_GAP_TOO_SMALL,
                        "與樓層「" + existing.floorName() + "」(Y=" + existing.floorY() + ") 間距不足 " + minFloorGap + " 格。"
                );
            }
            minY = Math.min(minY, existing.floorY());
            maxY = Math.max(maxY, existing.floorY());
        }
        if (maxY - minY > maxTravelHeight) {
            return new FloorValidationResult(
                    FloorValidationError.EXCEEDS_MAX_TRAVEL_HEIGHT,
                    "樓層總行程高度 " + (maxY - minY) + " 格，超出上限（" + maxTravelHeight + " 格）。"
            );
        }
        return FloorValidationResult.ok();
    }

    // ==================== 權限矩陣、音樂門檻與超頻耗電 ====================

    public static boolean canRide(
            AccessMode mode,
            UUID ownerUuid,
            @Nullable UUID playerUuid,
            boolean sameSquad,
            boolean isAdmin
    ) {
        if (playerUuid == null) return false;
        if (isAdmin || ownerUuid.equals(playerUuid)) return true;
        return switch (mode) {
            case PRIVATE -> false;
            case SQUAD -> sameSquad;
            case PUBLIC -> true;
        };
    }

    public static boolean shouldTriggerElevatorMusic(
            boolean musicEnabled,
            @Nullable String trackOrPlaylist,
            double travelBlocks,
            int minTravelBlocks
    ) {
        if (!musicEnabled) return false;
        if (trackOrPlaylist == null || trackOrPlaylist.isBlank()) return false;
        return Math.abs(travelBlocks) >= Math.max(0, minTravelBlocks);
    }

    public static int computeOverclockEnergyCost(double elapsedSeconds, int energyPerSecond) {
        if (elapsedSeconds <= 0.0 || energyPerSecond <= 0) return 0;
        return (int) Math.ceil(elapsedSeconds * energyPerSecond);
    }
}
