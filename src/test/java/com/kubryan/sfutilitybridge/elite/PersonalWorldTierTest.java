package com.kubryan.sfutilitybridge.elite;

import com.kubryan.sfutilitybridge.affix.AffixRarity;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class PersonalWorldTierTest {

    @Test
    void mergesPersonalAndWorldBaseTierWithMax() {
        assertEquals(0, PersonalWorldTier.mergeEffectiveTier(0, 0));
        assertEquals(2, PersonalWorldTier.mergeEffectiveTier(0, 2)); // 主世界 T0 進終界至少 T2
        assertEquals(4, PersonalWorldTier.mergeEffectiveTier(4, 1)); // 地獄 T1 但個人開 T4 → T4
        assertEquals(3, PersonalWorldTier.mergeEffectiveTier(3, 3));
    }

    @Test
    void computesGearUnlockMilestonesCorrectly() {
        assertEquals(0, PersonalWorldTier.computeGearUnlockedMaxTier(List.of()));
        assertEquals(0, PersonalWorldTier.computeGearUnlockedMaxTier(List.of(AffixRarity.COMMON)));
        assertEquals(1, PersonalWorldTier.computeGearUnlockedMaxTier(List.of(AffixRarity.UNCOMMON)));
        assertEquals(2, PersonalWorldTier.computeGearUnlockedMaxTier(List.of(AffixRarity.RARE, AffixRarity.RARE)));
        assertEquals(3, PersonalWorldTier.computeGearUnlockedMaxTier(List.of(AffixRarity.EPIC, AffixRarity.EPIC, AffixRarity.EPIC)));
        assertEquals(3, PersonalWorldTier.computeGearUnlockedMaxTier(List.of(AffixRarity.EPIC, AffixRarity.EPIC, AffixRarity.EPIC, AffixRarity.EPIC)));
        assertEquals(4, PersonalWorldTier.computeGearUnlockedMaxTier(List.of(AffixRarity.MYTHIC, AffixRarity.EPIC, AffixRarity.EPIC, AffixRarity.EPIC)));
    }

    @Test
    void managesUnlockBitmaskCleanly() {
        int mask = 1;
        assertTrue(PersonalWorldTier.isTierUnlocked(mask, 0));
        assertFalse(PersonalWorldTier.isTierUnlocked(mask, 1));

        mask = PersonalWorldTier.unlockUpTo(mask, 3);
        assertTrue(PersonalWorldTier.isTierUnlocked(mask, 0));
        assertTrue(PersonalWorldTier.isTierUnlocked(mask, 1));
        assertTrue(PersonalWorldTier.isTierUnlocked(mask, 2));
        assertTrue(PersonalWorldTier.isTierUnlocked(mask, 3));
        assertFalse(PersonalWorldTier.isTierUnlocked(mask, 4));
    }
}
