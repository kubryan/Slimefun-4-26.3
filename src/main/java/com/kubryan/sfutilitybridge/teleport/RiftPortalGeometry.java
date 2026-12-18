package com.kubryan.sfutilitybridge.teleport;

/**
 * 次元裂隙傳送門的純幾何與向量數學工具（不依賴 Bukkit 實例，供 JUnit 5 直接測試）。
 */
final class RiftPortalGeometry {

    static final double DEFAULT_FORWARD_DISTANCE = 2.2;
    static final double MIN_FORWARD_DISTANCE = 1.2;
    static final double PORTAL_CENTER_Y_OFFSET = 1.35;
    static final double MIN_RADIUS = 0.20;
    static final double MAX_RADIUS = 1.45;
    static final double WALK_IN_RADIUS = 1.25;
    static final double WALK_IN_PLANE_THICKNESS = 0.75;
    static final double MAX_CANCEL_DISTANCE = 6.0;

    record Vec3(double x, double y, double z) {
        double dot(Vec3 other) {
            return x * other.x + y * other.y + z * other.z;
        }

        double length() {
            return Math.sqrt(x * x + y * y + z * z);
        }

        Vec3 scale(double s) {
            return new Vec3(x * s, y * s, z * s);
        }

        Vec3 add(Vec3 other) {
            return new Vec3(x + other.x, y + other.y, z + other.z);
        }
    }

    /**
     * 傳送門平面的正交基底：
     * {@code forward} 為門面法線（玩家面向的水平單位向量），
     * {@code right} 為門面水平切軸，{@code up} 為垂直向上軸 (0, 1, 0)。
     */
    record Basis(Vec3 forward, Vec3 right, Vec3 up) {}

    private RiftPortalGeometry() {}

    /**
     * 依據 Minecraft 玩家水平視角 {@code yawDegrees} 建立傳送門平面的正交基底。
     * Minecraft 慣例：forward = (-sin(yaw), 0, cos(yaw))。
     */
    static Basis basisFromYaw(float yawDegrees) {
        double rad = Math.toRadians(yawDegrees);
        double fx = -Math.sin(rad);
        double fz = Math.cos(rad);
        Vec3 forward = new Vec3(fx, 0.0, fz);
        // right = forward × up = (-fz, 0, fx)
        Vec3 right = new Vec3(-fz, 0.0, fx);
        Vec3 up = new Vec3(0.0, 1.0, 0.0);
        return new Basis(forward, right, up);
    }

    /**
     * 計算傳送門圓周上角度 {@code angleRad} 對應的相對偏移向量（未加圓心）。
     */
    static Vec3 ringOffset(Basis basis, double radius, double angleRad) {
        double cos = Math.cos(angleRad);
        double sin = Math.sin(angleRad);
        return basis.right().scale(radius * cos).add(basis.up().scale(radius * sin));
    }

    /**
     * 計算圓周上角度 {@code angleRad} 的切線單位向量（垂直於半徑向量，用於火花切線噴射）。
     */
    static Vec3 ringTangent(Basis basis, double angleRad) {
        double dCos = -Math.sin(angleRad);
        double dSin = Math.cos(angleRad);
        return basis.right().scale(dCos).add(basis.up().scale(dSin));
    }

    /**
     * 開門平滑半徑插值（progress ∈ [0, 1]）。
     */
    static double interpolateOpenRadius(double progress) {
        double t = clamp01(progress);
        // ease-out cubic
        double eased = 1.0 - Math.pow(1.0 - t, 3.0);
        return MIN_RADIUS + (MAX_RADIUS - MIN_RADIUS) * eased;
    }

    /**
     * 關門平滑半徑插值（progress ∈ [0, 1]）。
     */
    static double interpolateCloseRadius(double progress) {
        double t = clamp01(progress);
        double eased = t * t;
        return MAX_RADIUS * (1.0 - eased) + 0.08 * eased;
    }

    /**
     * 判斷玩家是否已「走入」傳送門平面範圍內（支援半互動主動走門）。
     */
    static boolean isPlayerInsidePortal(
            Vec3 playerBodyCenter,
            Vec3 portalCenter,
            Basis basis
    ) {
        Vec3 rel = new Vec3(
                playerBodyCenter.x() - portalCenter.x(),
                playerBodyCenter.y() - portalCenter.y(),
                playerBodyCenter.z() - portalCenter.z()
        );
        double normalDist = Math.abs(rel.dot(basis.forward()));
        if (normalDist > WALK_IN_PLANE_THICKNESS) {
            return false;
        }
        double u = rel.dot(basis.right());
        double v = rel.dot(basis.up());
        return (u * u + v * v) <= (WALK_IN_RADIUS * WALK_IN_RADIUS);
    }

    /**
     * 判斷玩家是否已遠離傳送門超過取消距離（6 格）。
     */
    static boolean isTooFarFromPortal(Vec3 playerPos, Vec3 portalCenter) {
        double dx = playerPos.x() - portalCenter.x();
        double dy = playerPos.y() - portalCenter.y();
        double dz = playerPos.z() - portalCenter.z();
        return (dx * dx + dy * dy + dz * dz) > (MAX_CANCEL_DISTANCE * MAX_CANCEL_DISTANCE);
    }

    private static double clamp01(double v) {
        return Math.max(0.0, Math.min(1.0, v));
    }
}
