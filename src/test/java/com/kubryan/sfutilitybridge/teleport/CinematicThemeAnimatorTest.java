package com.kubryan.sfutilitybridge.teleport;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class CinematicThemeAnimatorTest {

    @Test
    void verifiesTenThemesPlusNoneAndContextualVariantFlags() {
        TeleportAnimationTheme[] all = TeleportAnimationTheme.values();
        assertEquals(11, all.length);

        assertTrue(TeleportAnimationTheme.DIMENSIONAL_RIFT.hasVariants());
        assertTrue(TeleportAnimationTheme.BLOSSOM_SHADOW_STEP.hasVariants());

        for (TeleportAnimationTheme t : all) {
            if (t != TeleportAnimationTheme.DIMENSIONAL_RIFT && t != TeleportAnimationTheme.BLOSSOM_SHADOW_STEP) {
                assertFalse(t.hasVariants(), "Unexpected variant flag on " + t);
            }
            assertEquals(t, TeleportAnimationTheme.fromId(t.id(), TeleportAnimationTheme.NONE));
        }
    }

    @Test
    void computesValidHexagramAndSpiralGeometry() {
        double[][] pts = CinematicThemeAnimator.computeHexagramPoints(1.75, 0.0);
        assertEquals(24, pts.length);
        for (double[] p : pts) {
            double dist = Math.hypot(p[0], p[1]);
            assertTrue(dist > 0.8 && dist <= 1.76, "Unexpected hexagram radius: " + dist);
        }

        double[] sp = CinematicThemeAnimator.computeSpiralOffset(0.5, 1.2, 2.0, 0.0);
        assertEquals(1.0, sp[1], 1e-6);
        assertEquals(1.2, Math.hypot(sp[0], sp[2]), 1e-6);
    }
}
