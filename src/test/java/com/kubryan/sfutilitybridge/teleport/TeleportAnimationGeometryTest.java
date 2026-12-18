package com.kubryan.sfutilitybridge.teleport;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TeleportAnimationGeometryTest {

    @Test
    void enumParsingSupportsAliasesAndFallbacks() {
        assertEquals(TeleportAnimationTheme.DIMENSIONAL_RIFT,
                TeleportAnimationTheme.fromId("dimensional-rift", TeleportAnimationTheme.TECH_ANCHOR));
        assertEquals(TeleportAnimationTheme.TECH_ANCHOR,
                TeleportAnimationTheme.fromId("unknown_theme", TeleportAnimationTheme.TECH_ANCHOR));

        assertEquals(RiftColorPreset.CYBER_CYAN,
                RiftColorPreset.fromId("cyber-cyan", RiftColorPreset.GOLD_SPARK));
        assertEquals(RiftColorPreset.GOLD_SPARK,
                RiftColorPreset.fromId(null, RiftColorPreset.GOLD_SPARK));

        assertEquals(StepStylePreset.SHADOW,
                StepStylePreset.fromId("shadow", StepStylePreset.BLOSSOM));
        assertEquals(StepStylePreset.BLOSSOM,
                StepStylePreset.fromId("", StepStylePreset.BLOSSOM));
    }

    @Test
    void basisFromYawProducesOrthonormalAxes() {
        float[] yaws = {0f, 45f, 90f, 135f, 180f, -60f, 270f};
        for (float yaw : yaws) {
            RiftPortalGeometry.Basis b = RiftPortalGeometry.basisFromYaw(yaw);
            assertEquals(1.0, b.forward().length(), 1e-6);
            assertEquals(1.0, b.right().length(), 1e-6);
            assertEquals(1.0, b.up().length(), 1e-6);
            assertEquals(0.0, b.forward().dot(b.right()), 1e-6);
            assertEquals(0.0, b.forward().dot(b.up()), 1e-6);
            assertEquals(0.0, b.right().dot(b.up()), 1e-6);
        }
    }

    @Test
    void ringTangentIsPerpendicularToRadiusAndForward() {
        RiftPortalGeometry.Basis basis = RiftPortalGeometry.basisFromYaw(37.5f);
        for (int i = 0; i < 12; i++) {
            double angle = i * Math.PI / 6.0;
            RiftPortalGeometry.Vec3 offset = RiftPortalGeometry.ringOffset(basis, 1.45, angle);
            RiftPortalGeometry.Vec3 tangent = RiftPortalGeometry.ringTangent(basis, angle);
            assertEquals(1.45, offset.length(), 1e-6);
            assertEquals(1.0, tangent.length(), 1e-6);
            assertEquals(0.0, offset.dot(tangent), 1e-6);
            assertEquals(0.0, basis.forward().dot(tangent), 1e-6);
        }
    }

    @Test
    void openAndCloseRadiusInterpolationMatchBounds() {
        assertEquals(RiftPortalGeometry.MIN_RADIUS, RiftPortalGeometry.interpolateOpenRadius(0.0), 1e-6);
        assertEquals(RiftPortalGeometry.MAX_RADIUS, RiftPortalGeometry.interpolateOpenRadius(1.0), 1e-6);
        assertTrue(RiftPortalGeometry.interpolateOpenRadius(0.5) > RiftPortalGeometry.MIN_RADIUS);

        assertEquals(RiftPortalGeometry.MAX_RADIUS, RiftPortalGeometry.interpolateCloseRadius(0.0), 1e-6);
        assertEquals(0.08, RiftPortalGeometry.interpolateCloseRadius(1.0), 1e-6);
    }

    @Test
    void walkInAndTooFarDetectionsWorkAccurately() {
        RiftPortalGeometry.Basis basis = RiftPortalGeometry.basisFromYaw(0f); // forward = (0, 0, +1)
        RiftPortalGeometry.Vec3 portalCenter = new RiftPortalGeometry.Vec3(10.0, 65.35, 12.2);

        // 站在起點 (10, 65, 10) -> 尚未走入門內，但也未超過 6 格
        RiftPortalGeometry.Vec3 standing = new RiftPortalGeometry.Vec3(10.0, 65.0, 10.0);
        assertFalse(RiftPortalGeometry.isPlayerInsidePortal(standing, portalCenter, basis));
        assertFalse(RiftPortalGeometry.isTooFarFromPortal(standing, portalCenter));

        // 往前走入門平面中心 (10.3, 65.4, 12.0) -> 命中走入門內
        RiftPortalGeometry.Vec3 steppedIn = new RiftPortalGeometry.Vec3(10.3, 65.4, 12.0);
        assertTrue(RiftPortalGeometry.isPlayerInsidePortal(steppedIn, portalCenter, basis));

        // 遠離 7 格 -> 超過取消距離
        RiftPortalGeometry.Vec3 farAway = new RiftPortalGeometry.Vec3(10.0, 65.0, 5.0);
        assertTrue(RiftPortalGeometry.isTooFarFromPortal(farAway, portalCenter));
    }
}
