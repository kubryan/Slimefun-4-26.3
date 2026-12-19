package com.kubryan.sfutilitybridge.xp;

import org.bukkit.inventory.EquipmentSlot;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class XpOrbLogicTest {

    @Test
    void mergesExperienceOrbsUpToConfiguredCap() {
        var r1 = XpOrbManager.computeMergedExperience(50, 70, 2000);
        assertEquals(120, r1.newExistingXp());
        assertEquals(0, r1.leftoverIncomingXp());

        var r2 = XpOrbManager.computeMergedExperience(1950, 120, 2000);
        assertEquals(2000, r2.newExistingXp());
        assertEquals(70, r2.leftoverIncomingXp());

        var r3 = XpOrbManager.computeMergedExperience(2000, 30, 2000);
        assertEquals(2000, r3.newExistingXp());
        assertEquals(30, r3.leftoverIncomingXp());

        assertEquals("&a✦ &f120 XP", XpOrbManager.formatOrbLabel(120));
    }

    @Test
    void smartMendingPrioritizesLowestRatioAndReturnsLeftoverXp() {
        var candidates = List.of(
                new XpOrbManager.MendingCandidate(EquipmentSlot.HAND, 10, 100),   // 90% remaining
                new XpOrbManager.MendingCandidate(EquipmentSlot.CHEST, 80, 100),  // 20% remaining (lowest!)
                new XpOrbManager.MendingCandidate(EquipmentSlot.HEAD, 1, 50)      // 98% remaining (odd damage = 1 XP)
        );

        var plan = XpOrbManager.computeSmartMendingPlan(candidates, 60);
        assertEquals(3, plan.steps().size());
        // 1st: CHEST (needs 40 XP for 80 dmg)
        assertEquals(EquipmentSlot.CHEST, plan.steps().get(0).slot());
        assertEquals(80, plan.steps().get(0).repairedDurability());
        assertEquals(40, plan.steps().get(0).xpSpent());
        // 2nd: HAND (needs 5 XP for 10 dmg)
        assertEquals(EquipmentSlot.HAND, plan.steps().get(1).slot());
        assertEquals(10, plan.steps().get(1).repairedDurability());
        assertEquals(5, plan.steps().get(1).xpSpent());
        // 3rd: HEAD (needs 1 XP for 1 dmg)
        assertEquals(EquipmentSlot.HEAD, plan.steps().get(2).slot());
        assertEquals(1, plan.steps().get(2).repairedDurability());
        assertEquals(1, plan.steps().get(2).xpSpent());

        assertEquals(46, plan.totalXpSpent());
        assertEquals(14, plan.remainingXp());
    }

    @Test
    void smartMendingStopsCleanlyWhenXpExhausted() {
        var candidates = List.of(
                new XpOrbManager.MendingCandidate(EquipmentSlot.HAND, 100, 100),
                new XpOrbManager.MendingCandidate(EquipmentSlot.LEGS, 50, 100)
        );
        var plan = XpOrbManager.computeSmartMendingPlan(candidates, 15);
        assertEquals(1, plan.steps().size());
        assertEquals(EquipmentSlot.HAND, plan.steps().get(0).slot());
        assertEquals(30, plan.steps().get(0).repairedDurability());
        assertEquals(15, plan.totalXpSpent());
        assertEquals(0, plan.remainingXp());
    }
}
