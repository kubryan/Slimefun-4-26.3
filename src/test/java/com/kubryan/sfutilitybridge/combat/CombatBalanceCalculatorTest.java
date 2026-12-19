package com.kubryan.sfutilitybridge.combat;

import com.kubryan.sfutilitybridge.affix.AffixConfig;
import com.kubryan.sfutilitybridge.affix.AffixType;
import com.kubryan.sfutilitybridge.elite.EliteTier;
import com.kubryan.sfutilitybridge.gui.StatsOverviewMenu;
import org.junit.jupiter.api.Test;

import java.util.EnumSet;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class CombatBalanceCalculatorTest {

    @Test
    void dampensEliteAndPersonalTierDamageAndEnforcesHardCap() {
        // 一般怪維持個人階級完整倍率
        assertEquals(1.75, CombatBalanceCalculator.computeIncomingMonsterDamageMult(false, 2.0, 1.75, 3.20), 1e-6);
        assertEquals(1.00, CombatBalanceCalculator.computeIncomingMonsterDamageMult(false, 1.0, 1.0, 3.20), 1e-6);

        // 菁英怪採溫和疊加：eliteScaled * (1 + (tier - 1) * 0.5)
        double expected = 2.0 * (1.0 + (1.75 - 1.0) * 0.5); // 2.0 * 1.375 = 2.75
        assertEquals(expected, CombatBalanceCalculator.computeIncomingMonsterDamageMult(true, 2.0, 1.75, 3.20), 1e-6);

        // 超過硬上限時截斷於 3.20
        assertEquals(3.20, CombatBalanceCalculator.computeIncomingMonsterDamageMult(true, 2.92, 1.75, 3.20), 1e-6);
    }

    @Test
    void clampsOutgoingMultiplierAndSharedLifestealCooldown() {
        assertEquals(2.50, CombatBalanceCalculator.clampPlayerOutgoingMultiplier(4.10, 2.50), 1e-6);
        assertEquals(1.35, CombatBalanceCalculator.clampPlayerOutgoingMultiplier(1.35, 2.50), 1e-6);
        assertEquals(0.10, CombatBalanceCalculator.clampPlayerOutgoingMultiplier(0.0, 2.50), 1e-6);

        assertEquals(6.0, CombatBalanceCalculator.clampLifestealHeal(12.0, 6.0), 1e-6);
        assertEquals(2.5, CombatBalanceCalculator.clampLifestealHeal(2.5, 6.0), 1e-6);
        assertEquals(0.0, CombatBalanceCalculator.clampLifestealHeal(-1.0, 6.0), 1e-6);

        UUID id = UUID.randomUUID();
        try {
            assertTrue(CombatBalanceCalculator.tryConsumeHealCooldown(id, 1000L, 400L));
            assertFalse(CombatBalanceCalculator.tryConsumeHealCooldown(id, 1200L, 400L));
            assertTrue(CombatBalanceCalculator.tryConsumeHealCooldown(id, 1400L, 400L));
        } finally {
            CombatBalanceCalculator.clearPlayerState(id);
        }
    }

    @Test
    void computesReaperEdgeMissingHpBonusWithCap() {
        // 一般怪 (20 HP, 剩 10 HP → 已損 10 * 3% = 0.3)
        assertEquals(0.3, CombatBalanceCalculator.computeMissingHpBonusDamage(10.0, 20.0, 0.03, 10.0), 1e-6);
        // 高血量王怪 (1000 HP, 剩 100 HP → 已損 900 * 3% = 27 → 上限 10.0)
        assertEquals(10.0, CombatBalanceCalculator.computeMissingHpBonusDamage(100.0, 1000.0, 0.03, 10.0), 1e-6);
        // PvP 上限 6.0
        assertEquals(6.0, CombatBalanceCalculator.computeMissingHpBonusDamage(0.0, 300.0, 0.03, 6.0), 1e-6);
        // 滿血目標為 0
        assertEquals(0.0, CombatBalanceCalculator.computeMissingHpBonusDamage(20.0, 20.0, 0.03, 10.0), 1e-6);
    }

    @Test
    void triggersOneShotGateOnlyAbove90PercentHpAndOffCooldown() {
        assertTrue(CombatBalanceCalculator.shouldTriggerOneShotGate(20.0, 20.0, 25.0, false));
        assertEquals(19.0, CombatBalanceCalculator.applyOneShotGate(20.0, 20.0, 25.0, false), 1e-6);

        // 血量低於 90% 不觸發
        assertFalse(CombatBalanceCalculator.shouldTriggerOneShotGate(17.0, 20.0, 25.0, false));
        assertEquals(25.0, CombatBalanceCalculator.applyOneShotGate(17.0, 20.0, 25.0, false), 1e-6);

        // 冷卻中不觸發
        assertFalse(CombatBalanceCalculator.shouldTriggerOneShotGate(20.0, 20.0, 25.0, true));

        // 非致命傷不觸發
        assertFalse(CombatBalanceCalculator.shouldTriggerOneShotGate(20.0, 20.0, 15.0, false));
    }

    @Test
    void verifiesExpandedCountsCapsAndStatsOverviewCoverage() {
        assertEquals(38, AffixType.values().length);

        // 預設 caps 完整涵蓋所有 38 種詞綴
        AffixConfig cfg = new AffixConfig();
        for (AffixType type : AffixType.values()) {
            double cap = cfg.getCap(type.getCapKey(), -1.0);
            assertTrue(cap > 0.0, "Missing default cap for " + type.name());
        }
        assertEquals(2.50, cfg.getMaxOutgoingMultiplier(), 1e-6);
        assertEquals(6.0, cfg.getMaxLifestealHeal(), 1e-6);
        assertEquals(400L, cfg.getLifestealCooldownMs());

        // StatsOverviewMenu 4 大分類覆蓋所有 38 種詞綴
        Set<AffixType> covered = EnumSet.noneOf(AffixType.class);
        for (AffixType t : StatsOverviewMenu.DEFENSE_TYPES) covered.add(t);
        for (AffixType t : StatsOverviewMenu.MELEE_TYPES) covered.add(t);
        for (AffixType t : StatsOverviewMenu.RANGED_MOBILITY_TYPES) covered.add(t);
        for (AffixType t : StatsOverviewMenu.UTILITY_TYPES) covered.add(t);
        assertEquals(AffixType.values().length, covered.size());

        // 菁英血量倍率平滑與 30 種菁英詞條、互斥對稱性與 500 次無衝突抽選檢查
        var eliteAffixes = com.kubryan.sfutilitybridge.elite.EliteAffix.values();
        assertEquals(30, eliteAffixes.length);
        assertNotNull(com.kubryan.sfutilitybridge.elite.EliteAffix.fromId("shielded"));
        assertNotNull(com.kubryan.sfutilitybridge.elite.EliteAffix.fromId("thunder_aura"));
        assertNotNull(com.kubryan.sfutilitybridge.elite.EliteAffix.fromId("war_cry"));
        assertNotNull(com.kubryan.sfutilitybridge.elite.EliteAffix.fromId("webber"));
        for (var a : eliteAffixes) {
            assertNotNull(a.getCategory(), "Missing category for " + a);
            assertNotNull(a.getDescription());
            assertFalse(a.getDescription().isBlank(), "Missing description for " + a);
            assertNotNull(a.getCounterHint());
            assertFalse(a.getCounterHint().isBlank(), "Missing counterHint for " + a);
            assertFalse(a.conflictsWith(a), "Affix must not conflict with itself: " + a);
            for (var b : eliteAffixes) {
                assertEquals(a.conflictsWith(b), b.conflictsWith(a),
                        "Asymmetric elite affix conflict: " + a + " vs " + b);
            }
        }
        assertTrue(com.kubryan.sfutilitybridge.elite.EliteAffix.IRON_SKIN.conflictsWith(
                com.kubryan.sfutilitybridge.elite.EliteAffix.BULWARK));
        assertTrue(com.kubryan.sfutilitybridge.elite.EliteAffix.GRAVITY.conflictsWith(
                com.kubryan.sfutilitybridge.elite.EliteAffix.REPEL));
        java.util.Random rng = new java.util.Random(42L);
        for (int i = 0; i < 500; i++) {
            var rolled = com.kubryan.sfutilitybridge.elite.EliteAffixHandler.rollCompatibleAffixes(3, rng);
            assertEquals(3, rolled.size());
            for (var a : rolled) {
                for (var b : rolled) {
                    assertFalse(a.conflictsWith(b), "Rolled conflicting affixes: " + a + " + " + b);
                }
            }
        }
        assertEquals(1.7, EliteTier.STAR_1.getHealthMultiplier(), 1e-6);
        assertEquals(2.5, EliteTier.STAR_2.getHealthMultiplier(), 1e-6);
        assertEquals(3.8, EliteTier.STAR_3.getHealthMultiplier(), 1e-6);
        assertEquals(5.2, EliteTier.STAR_4.getHealthMultiplier(), 1e-6);
    }
}
