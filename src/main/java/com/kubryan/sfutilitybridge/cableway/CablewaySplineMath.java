package com.kubryan.sfutilitybridge.cableway;

import com.kubryan.sfutilitybridge.cableway.CablewayModels.CableStyle;
import com.kubryan.sfutilitybridge.cableway.CablewayModels.CablewayNode;

import java.util.ArrayList;
import java.util.List;

/**
 * 空中纜車純數學曲線與懸鏈線引擎（100% 離線可測）：
 * <ul>
 *     <li>支援自然懸鏈線拋物近似（{@code y(t) = lerp(y0, y1, t) - 4 * sag * t * (1 - t)}）與筆直高張力鋼索。</li>
 *     <li>提供精確分段弧長計算、等速弧長取樣（含切線 Yaw/Pitch）以及 3D 實體鋼索段清單生成。</li>
 * </ul>
 */
public final class CablewaySplineMath {

    private static final int ARC_SAMPLES_PER_SPAN = 16;

    private CablewaySplineMath() {
    }

    public record Vec3(double x, double y, double z) {
    }

    public record SplineSample(double x, double y, double z, float yawDeg, float pitchDeg, int spanIndex) {
    }

    public record WireSegment(
            double x1, double y1, double z1,
            double x2, double y2, double z2,
            double length
    ) {
    }

    /**
     * 沿線行駛規劃結果：支援雙向線與閉合環線跨端點無縫繞行（例如 120m → 180m 接回 0m）。
     */
    public record TravelPlan(int direction, double travelDistance, boolean wrapsAround) {
    }

    /**
     * 計算從 {@code currentDist} 前往 {@code targetDist} 的最佳行駛方向與實際路程：
     * <ul>
     *     <li>非環線：直接沿單一路徑前進或折返。</li>
     *     <li>閉合環線：若 {@code preferredDir != 0} 則沿指定方向繞行；若 {@code preferredDir == 0} 則取正向與反向之較短路徑。</li>
     * </ul>
     */
    public static TravelPlan computeTravelPlan(
            double currentDist,
            double targetDist,
            double totalLength,
            boolean loop,
            int preferredDir
    ) {
        if (totalLength <= 1e-6) {
            return new TravelPlan(1, 0.0, false);
        }
        if (!loop) {
            double c = Math.clamp(currentDist, 0.0, totalLength);
            double t = Math.clamp(targetDist, 0.0, totalLength);
            int dir = (t >= c) ? 1 : -1;
            return new TravelPlan(dir, Math.abs(t - c), false);
        }
        double c = modPositive(currentDist, totalLength);
        double t = modPositive(targetDist, totalLength);
        double forwardDist = modPositive(t - c, totalLength);
        double backwardDist = modPositive(c - t, totalLength);
        if (forwardDist <= 1e-6 || backwardDist <= 1e-6) {
            return new TravelPlan(preferredDir < 0 ? -1 : 1, 0.0, false);
        }
        int dir;
        if (preferredDir > 0) {
            dir = 1;
        } else if (preferredDir < 0) {
            dir = -1;
        } else {
            dir = (forwardDist <= backwardDist) ? 1 : -1;
        }
        if (dir > 0) {
            boolean wraps = t < c;
            return new TravelPlan(1, forwardDist, wraps);
        } else {
            boolean wraps = t > c;
            return new TravelPlan(-1, backwardDist, wraps);
        }
    }

    /**
     * 計算單跨距的自然懸鏈線中點下垂量（筆直模式固定回傳 0）。
     */
    public static double computeSag(double straightDist, CableStyle style) {
        if (style == CableStyle.STRAIGHT || straightDist < 4.0) {
            return 0.0;
        }
        return Math.clamp(straightDist * 0.045, 0.45, 4.5);
    }

    /**
     * 計算相鄰兩節點中心座標間的直線歐氏距離。
     */
    public static double straightDistance(CablewayNode a, CablewayNode b) {
        double dx = b.x() - a.x();
        double dy = b.y() - a.y();
        double dz = b.z() - a.z();
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    /**
     * 在單一跨段（a -> b）以 t ∈ [0, 1] 取樣鋼索掛點座標（節點方塊中心 +0.5）。
     */
    public static Vec3 sampleSpan(CablewayNode a, CablewayNode b, CableStyle style, double t) {
        double clamped = Math.clamp(t, 0.0, 1.0);
        double ax = a.x() + 0.5;
        double ay = a.y() + 0.5;
        double az = a.z() + 0.5;
        double bx = b.x() + 0.5;
        double by = b.y() + 0.5;
        double bz = b.z() + 0.5;

        double straight = straightDistance(a, b);
        double sag = computeSag(straight, style);

        double x = ax + (bx - ax) * clamped;
        double y = ay + (by - ay) * clamped - 4.0 * sag * clamped * (1.0 - clamped);
        double z = az + (bz - az) * clamped;
        return new Vec3(x, y, z);
    }

    /**
     * 以數值積分計算單跨段精確弧長（單位：格）。
     */
    public static double computeSpanArcLength(CablewayNode a, CablewayNode b, CableStyle style) {
        if (style == CableStyle.STRAIGHT) {
            return straightDistance(a, b);
        }
        double len = 0.0;
        Vec3 prev = sampleSpan(a, b, style, 0.0);
        for (int i = 1; i <= ARC_SAMPLES_PER_SPAN; i++) {
            double t = (double) i / ARC_SAMPLES_PER_SPAN;
            Vec3 cur = sampleSpan(a, b, style, t);
            double dx = cur.x - prev.x;
            double dy = cur.y - prev.y;
            double dz = cur.z - prev.z;
            len += Math.sqrt(dx * dx + dy * dy + dz * dz);
            prev = cur;
        }
        return len;
    }

    /**
     * 計算每個節點沿線路的累積弧長陣列（若為環線，陣列長度為 nodes.size() + 1，末項為完整閉合總長）。
     */
    public static double[] computeNodeCumulativeDistances(List<CablewayNode> nodes, boolean loop, CableStyle style) {
        if (nodes == null || nodes.size() < 2) {
            return new double[]{0.0};
        }
        int spanCount = loop ? nodes.size() : (nodes.size() - 1);
        double[] cum = new double[spanCount + 1];
        cum[0] = 0.0;
        for (int i = 0; i < spanCount; i++) {
            CablewayNode a = nodes.get(i);
            CablewayNode b = nodes.get((i + 1) % nodes.size());
            cum[i + 1] = cum[i] + computeSpanArcLength(a, b, style);
        }
        return cum;
    }

    public static double computeTotalArcLength(List<CablewayNode> nodes, boolean loop, CableStyle style) {
        double[] cum = computeNodeCumulativeDistances(nodes, loop, style);
        return cum[cum.length - 1];
    }

    /**
     * 計算整條路線所需「高張力鋼索捲軸」數量（每 16 格 1 捲，至少 1 捲）。
     */
    public static int computeRequiredCoils(double totalArcLength, int blocksPerCoil) {
        int step = Math.max(1, blocksPerCoil);
        return Math.max(1, (int) Math.ceil(totalArcLength / step));
    }

    /**
     * 依路線累積弧長 {@code distance} 進行等速取樣，回傳精確 3D 座標與行進方向 Yaw/Pitch。
     */
    public static SplineSample sampleAlongLine(
            List<CablewayNode> nodes,
            boolean loop,
            CableStyle style,
            double distance,
            int direction
    ) {
        if (nodes == null || nodes.isEmpty()) {
            return new SplineSample(0, 0, 0, 0f, 0f, 0);
        }
        if (nodes.size() == 1) {
            CablewayNode n = nodes.get(0);
            return new SplineSample(n.x() + 0.5, n.y() + 0.5, n.z() + 0.5, 0f, 0f, 0);
        }

        double[] cum = computeNodeCumulativeDistances(nodes, loop, style);
        double total = cum[cum.length - 1];
        if (total <= 1e-6) {
            CablewayNode n = nodes.get(0);
            return new SplineSample(n.x() + 0.5, n.y() + 0.5, n.z() + 0.5, 0f, 0f, 0);
        }

        double d = loop ? modPositive(distance, total) : Math.clamp(distance, 0.0, total);
        int spanCount = cum.length - 1;
        int spanIdx = spanCount - 1;
        for (int i = 0; i < spanCount; i++) {
            if (d <= cum[i + 1] + 1e-6) {
                spanIdx = i;
                break;
            }
        }

        double spanLen = Math.max(1e-6, cum[spanIdx + 1] - cum[spanIdx]);
        double localT = Math.clamp((d - cum[spanIdx]) / spanLen, 0.0, 1.0);
        CablewayNode a = nodes.get(spanIdx);
        CablewayNode b = nodes.get((spanIdx + 1) % nodes.size());

        Vec3 p = sampleSpan(a, b, style, localT);
        double eps = 0.02;
        double tNext = (direction >= 0) ? Math.min(1.0, localT + eps) : Math.max(0.0, localT - eps);
        double tPrev = (direction >= 0) ? Math.max(0.0, localT - eps) : Math.min(1.0, localT + eps);
        Vec3 pPrev = sampleSpan(a, b, style, tPrev);
        Vec3 pNext = sampleSpan(a, b, style, tNext);

        double dx = pNext.x - pPrev.x;
        double dy = pNext.y - pPrev.y;
        double dz = pNext.z - pPrev.z;
        double horiz = Math.sqrt(dx * dx + dz * dz);
        float yaw = (horiz > 1e-6) ? (float) Math.toDegrees(Math.atan2(-dx, dz)) : 0f;
        float pitch = (horiz > 1e-6 || Math.abs(dy) > 1e-6)
                ? (float) -Math.toDegrees(Math.atan2(dy, horiz))
                : 0f;

        return new SplineSample(p.x, p.y, p.z, yaw, pitch, spanIdx);
    }

    /**
     * 產生 3D 實體鋼索渲染段（極少量長條段：筆直每 16 格一段、懸鏈線每 ~10 格一段）。
     */
    public static List<WireSegment> buildWireSegments(List<CablewayNode> nodes, boolean loop, CableStyle style) {
        List<WireSegment> out = new ArrayList<>();
        if (nodes == null || nodes.size() < 2) {
            return out;
        }
        int spanCount = loop ? nodes.size() : (nodes.size() - 1);
        for (int i = 0; i < spanCount; i++) {
            CablewayNode a = nodes.get(i);
            CablewayNode b = nodes.get((i + 1) % nodes.size());
            double straight = straightDistance(a, b);
            int subSegs = (style == CableStyle.STRAIGHT)
                    ? Math.max(1, (int) Math.ceil(straight / 16.0))
                    : Math.clamp((int) Math.ceil(straight / 10.0), 2, 12);

            Vec3 prev = sampleSpan(a, b, style, 0.0);
            for (int s = 1; s <= subSegs; s++) {
                double t = (double) s / subSegs;
                Vec3 cur = sampleSpan(a, b, style, t);
                double dx = cur.x - prev.x;
                double dy = cur.y - prev.y;
                double dz = cur.z - prev.z;
                double segLen = Math.sqrt(dx * dx + dy * dy + dz * dz);
                if (segLen > 0.05) {
                    out.add(new WireSegment(prev.x, prev.y, prev.z, cur.x, cur.y, cur.z, segLen));
                }
                prev = cur;
            }
        }
        return out;
    }

    /**
     * 計算單趟貨運電費（基礎 100 J + 每格 1 J，超頻 2× 雙倍）。
     */
    public static int computeCargoTripEnergy(double totalArcLength, boolean overclock) {
        int base = 100 + Math.max(1, (int) Math.round(totalArcLength));
        return overclock ? base * 2 : base;
    }

    /**
     * 計算單趟預計行駛秒數（向上取整，至少 1 秒）。
     */
    public static int estimateTripSeconds(double distanceRemaining, double speedBlocksPerSec) {
        if (distanceRemaining <= 0.0) {
            return 0;
        }
        double speed = Math.max(0.5, speedBlocksPerSec);
        return Math.max(1, (int) Math.ceil(distanceRemaining / speed));
    }

    private static double modPositive(double value, double modulus) {
        double r = value % modulus;
        return r < 0 ? r + modulus : r;
    }
}
