package com.kubryan.sfutilitybridge.conveyor;

import com.kubryan.sfutilitybridge.conveyor.ConveyorModels.BlockPos;

import java.util.ArrayList;
import java.util.List;

/**
 * Create 風格純靜態幾何引擎（零 Bukkit/Paper Registry 依賴，供 JUnit 5 完整單元測試）：
 * <ul>
 *     <li>每段嚴格限定為「水平正交直線」或「45° 上下斜坡」。</li>
 *     <li>單段上限、總長上限與中繼點數上限皆於此統一驗證。</li>
 *     <li>提供 $O(k)$ 折線距離採樣與每 2 格分段數計算。</li>
 * </ul>
 */
public final class ConveyorPathMath {

    public static final double DEFAULT_TILE_LENGTH_BLOCKS = 2.0;
    private static final double EPS = 1e-6;

    private ConveyorPathMath() {
    }

    public record PathSegment(
            double startX,
            double startY,
            double startZ,
            double endX,
            double endY,
            double endZ,
            double length,
            double startDistance,
            float yaw,
            float pitch,
            boolean isSlope
    ) {
        public double endDistance() {
            return startDistance + length;
        }
    }

    public record PathSample(
            double x,
            double y,
            double z,
            float yaw,
            float pitch,
            boolean isSlope,
            int segmentIndex
    ) {
    }

    public record ValidationResult(
            boolean valid,
            String errorMessage,
            double totalLength,
            List<PathSegment> segments
    ) {
        public static ValidationResult ok(double totalLength, List<PathSegment> segments) {
            return new ValidationResult(true, "", totalLength, List.copyOf(segments));
        }

        public static ValidationResult fail(String message) {
            return new ValidationResult(false, message, 0.0, List.of());
        }
    }

    /** 驗證單一相鄰線段是否符合 Create 正交或 45° 上下斜坡約束與長度限制。 */
    public static ValidationResult validateSegment(BlockPos a, BlockPos b, double maxSegmentLength) {
        if (a == null || b == null) {
            return ValidationResult.fail("節點座標不可為空。");
        }
        int dx = b.x() - a.x();
        int dy = b.y() - a.y();
        int dz = b.z() - a.z();
        double length = Math.sqrt((double) dx * dx + (double) dy * dy + (double) dz * dz);
        if (length < 1.0 - EPS) {
            return ValidationResult.fail("相鄰節點距離必須至少為 1 格（不可重複點選同一座標）。");
        }

        boolean horizontalOrtho = (dy == 0) && (dx == 0 || dz == 0);
        boolean slope45 = (dy != 0) && ((dz == 0 && Math.abs(dy) == Math.abs(dx))
                || (dx == 0 && Math.abs(dy) == Math.abs(dz)));

        if (!horizontalOrtho && !slope45) {
            return ValidationResult.fail(
                    "每段輸送帶僅支援「水平正交直線（東西或南北對齊）」或「45° 上下斜坡（單軸水平位移等於垂直高度差）」；"
                            + "目前偏移為 (" + dx + ", " + dy + ", " + dz + ")，請調整節點對齊方向。"
            );
        }

        if (maxSegmentLength > 0.0 && length > maxSegmentLength + EPS) {
            return ValidationResult.fail(
                    String.format(java.util.Locale.ROOT,
                            "單段輸送帶長度（%.1f 格）超出上限 %.1f 格，請在中間加裝中繼物流連接節點（CARGO_NODE）。",
                            length, maxSegmentLength)
            );
        }

        PathSegment seg = buildSegment(a, b, 0.0, length, slope45);
        return ValidationResult.ok(length, List.of(seg));
    }

    /** 驗證整條輸送帶折線（起點 -> 0..N 中繼點 -> 終點）並建立採樣線段表。 */
    public static ValidationResult validatePath(
            List<BlockPos> waypoints,
            double maxSegmentLength,
            double maxTotalLength,
            int maxRelayNodes
    ) {
        if (waypoints == null || waypoints.size() < 2) {
            return ValidationResult.fail("輸送帶至少需要起點與終點 2 個節點。");
        }
        int relayCount = waypoints.size() - 2;
        if (maxRelayNodes >= 0 && relayCount > maxRelayNodes) {
            return ValidationResult.fail("中繼物流連接節點數量（" + relayCount + "）超過上限 " + maxRelayNodes + " 個。");
        }

        BlockPos first = waypoints.get(0);
        BlockPos last = waypoints.get(waypoints.size() - 1);
        if (first.equals(last)) {
            return ValidationResult.fail("起點與終點不可為同一座標。");
        }

        List<PathSegment> segments = new ArrayList<>(waypoints.size() - 1);
        double accumulated = 0.0;
        for (int i = 0; i < waypoints.size() - 1; i++) {
            BlockPos a = waypoints.get(i);
            BlockPos b = waypoints.get(i + 1);
            ValidationResult segRes = validateSegment(a, b, maxSegmentLength);
            if (!segRes.valid()) {
                return ValidationResult.fail("第 " + (i + 1) + " 段不合法：" + segRes.errorMessage());
            }
            PathSegment single = segRes.segments().get(0);
            PathSegment shifted = new PathSegment(
                    single.startX(), single.startY(), single.startZ(),
                    single.endX(), single.endY(), single.endZ(),
                    single.length(), accumulated,
                    single.yaw(), single.pitch(), single.isSlope()
            );
            segments.add(shifted);
            accumulated += single.length();
            if (maxTotalLength > 0.0 && accumulated > maxTotalLength + EPS) {
                return ValidationResult.fail(
                        String.format(java.util.Locale.ROOT,
                                "輸送帶總長度（%.1f 格）超過上限 %.1f 格。", accumulated, maxTotalLength)
                );
            }
        }
        return ValidationResult.ok(accumulated, segments);
    }

    /** 直接由已存路徑建立採樣線段（忽略上限，供載入歷史資料時安全渲染）。 */
    public static List<PathSegment> buildSegmentsUnchecked(List<BlockPos> waypoints) {
        if (waypoints == null || waypoints.size() < 2) {
            return List.of();
        }
        List<PathSegment> segments = new ArrayList<>(waypoints.size() - 1);
        double accumulated = 0.0;
        for (int i = 0; i < waypoints.size() - 1; i++) {
            BlockPos a = waypoints.get(i);
            BlockPos b = waypoints.get(i + 1);
            double dx = b.x() - a.x();
            double dy = b.y() - a.y();
            double dz = b.z() - a.z();
            double len = Math.sqrt(dx * dx + dy * dy + dz * dz);
            if (len < EPS) {
                continue;
            }
            segments.add(buildSegment(a, b, accumulated, len, Math.abs(dy) > EPS));
            accumulated += len;
        }
        return segments;
    }

    public static double totalLength(List<PathSegment> segments) {
        if (segments == null || segments.isEmpty()) {
            return 0.0;
        }
        PathSegment last = segments.get(segments.size() - 1);
        return last.endDistance();
    }

    /**
     * 依行進距離沿折線 $O(k)$ 插值採樣，回傳中心 XZ 與節點基準方塊 Y（渲染器可再疊加台階頂面高度偏移）。
     */
    public static PathSample sample(List<PathSegment> segments, double distance) {
        if (segments == null || segments.isEmpty()) {
            return new PathSample(0.0, 0.0, 0.0, 0.0f, 0.0f, false, 0);
        }
        double total = totalLength(segments);
        double clamped = Math.max(0.0, Math.min(total, distance));
        for (int i = 0; i < segments.size(); i++) {
            PathSegment seg = segments.get(i);
            if (clamped <= seg.endDistance() + EPS || i == segments.size() - 1) {
                double t = seg.length() <= EPS ? 0.0 : (clamped - seg.startDistance()) / seg.length();
                t = Math.max(0.0, Math.min(1.0, t));
                double x = seg.startX() + (seg.endX() - seg.startX()) * t;
                double y = seg.startY() + (seg.endY() - seg.startY()) * t;
                double z = seg.startZ() + (seg.endZ() - seg.startZ()) * t;
                return new PathSample(x, y, z, seg.yaw(), seg.pitch(), seg.isSlope(), i);
            }
        }
        PathSegment last = segments.get(segments.size() - 1);
        return new PathSample(last.endX(), last.endY(), last.endZ(),
                last.yaw(), last.pitch(), last.isSlope(), segments.size() - 1);
    }

    /** 計算單段以每 2 格分段拼接時所需的底板塊數（避免深板岩與銅條貼圖過度拉伸）。 */
    public static int tileCountForSegment(double segmentLength, double tileLength) {
        double safeTile = tileLength <= 0.1 ? DEFAULT_TILE_LENGTH_BLOCKS : tileLength;
        return Math.max(1, (int) Math.ceil((segmentLength - EPS) / safeTile));
    }

    /** 計算整條輸送帶的軸對齊包圍盒：{minX, minY, minZ, maxX, maxY, maxZ} */
    public static int[] computeBoundingBox(List<BlockPos> waypoints) {
        if (waypoints == null || waypoints.isEmpty()) {
            return new int[]{0, 0, 0, 0, 0, 0};
        }
        int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE, maxY = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
        for (BlockPos p : waypoints) {
            if (p.x() < minX) minX = p.x();
            if (p.y() < minY) minY = p.y();
            if (p.z() < minZ) minZ = p.z();
            if (p.x() > maxX) maxX = p.x();
            if (p.y() > maxY) maxY = p.y();
            if (p.z() > maxZ) maxZ = p.z();
        }
        return new int[]{minX, minY, minZ, maxX, maxY, maxZ};
    }

    /** 計算點到方塊包圍盒（含整格 +1 範圍）的最短距離平方。 */
    public static double distanceSquaredToBox(double px, double py, double pz, int[] box) {
        double dx = axisDistance(px, box[0], box[3] + 1.0);
        double dy = axisDistance(py, box[1], box[4] + 1.0);
        double dz = axisDistance(pz, box[2], box[5] + 1.0);
        return dx * dx + dy * dy + dz * dz;
    }

    private static double axisDistance(double p, double min, double max) {
        if (p < min) return min - p;
        if (p > max) return p - max;
        return 0.0;
    }

    private static PathSegment buildSegment(BlockPos a, BlockPos b, double startDist, double length, boolean isSlope) {
        double sx = a.x() + 0.5;
        double sy = a.y();
        double sz = a.z() + 0.5;
        double ex = b.x() + 0.5;
        double ey = b.y();
        double ez = b.z() + 0.5;

        double dx = ex - sx;
        double dy = ey - sy;
        double dz = ez - sz;
        double horiz = Math.hypot(dx, dz);

        // Minecraft yaw: +Z=0, -X=90, -Z=180, +X=-90
        float yaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
        // Minecraft pitch: upward negative, downward positive
        float pitch = (float) Math.toDegrees(-Math.atan2(dy, horiz));

        return new PathSegment(sx, sy, sz, ex, ey, ez, length, startDist, yaw, pitch, isSlope);
    }
}
