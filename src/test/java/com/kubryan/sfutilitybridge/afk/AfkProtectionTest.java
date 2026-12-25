package com.kubryan.sfutilitybridge.afk;

import org.bukkit.event.entity.EntityDamageEvent;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class AfkProtectionTest {

    @Test
    void enforcesCombatGraceDelayBeforeProtectionStarts() {
        long graceMs = 15_000L;
        long afkSince = 100_000L;

        // 未處於 AFK
        assertFalse(AfkProtectionManager.isProtectedNow(0L, 0L, 120_000L, graceMs));

        // AFK 且無近期戰鬥 -> 立刻保護
        assertTrue(AfkProtectionManager.isProtectedNow(afkSince, 0L, 100_000L, graceMs));
        assertEquals(0, AfkProtectionManager.remainingGraceSeconds(0L, 100_000L, graceMs));

        // 剛結束戰鬥 5 秒 -> 仍需等待 10 秒，禁止秒無敵逃戰
        assertFalse(AfkProtectionManager.isProtectedNow(afkSince, 95_000L, 100_000L, graceMs));
        assertEquals(10, AfkProtectionManager.remainingGraceSeconds(95_000L, 100_000L, graceMs));

        // 滿 15 秒 -> 啟動保護
        assertTrue(AfkProtectionManager.isProtectedNow(afkSince, 95_000L, 110_000L, graceMs));
        assertEquals(0, AfkProtectionManager.remainingGraceSeconds(95_000L, 110_000L, graceMs));
    }

    @Test
    void detectsExistingAfkTagToAvoidDuplication() {
        assertTrue(AfkProtectionManager.hasAfkTag("[AFK] Steve"));
        assertTrue(AfkProtectionManager.hasAfkTag("§7[afk] §fAlex"));
        assertFalse(AfkProtectionManager.hasAfkTag("Steve"));
        assertFalse(AfkProtectionManager.hasAfkTag(null));
    }

    @Test
    void throttlesAutoReplyWithCooldown() {
        long cooldownMs = 30_000L;
        assertTrue(AfkProtectionManager.canSendAutoReply(null, 100_000L, cooldownMs));
        assertFalse(AfkProtectionManager.canSendAutoReply(90_000L, 110_000L, cooldownMs));
        assertTrue(AfkProtectionManager.canSendAutoReply(90_000L, 120_000L, cooldownMs));
    }

    @Test
    void checksFallbackIdleTimeoutAndProtectedDamageCauses() {
        assertFalse(AfkProtectionManager.isFallbackIdleExpired(100_000L, 399_999L, 300_000L));
        assertTrue(AfkProtectionManager.isFallbackIdleExpired(100_000L, 400_000L, 300_000L));

        assertTrue(AfkProtectionManager.isProtectedDamageCause(EntityDamageEvent.DamageCause.LAVA));
        assertTrue(AfkProtectionManager.isProtectedDamageCause(EntityDamageEvent.DamageCause.FIRE));
        assertTrue(AfkProtectionManager.isProtectedDamageCause(EntityDamageEvent.DamageCause.FIRE_TICK));
        assertTrue(AfkProtectionManager.isProtectedDamageCause(EntityDamageEvent.DamageCause.HOT_FLOOR));
        assertTrue(AfkProtectionManager.isProtectedDamageCause(EntityDamageEvent.DamageCause.SUFFOCATION));
        assertFalse(AfkProtectionManager.isProtectedDamageCause(EntityDamageEvent.DamageCause.VOID));
        assertFalse(AfkProtectionManager.isProtectedDamageCause(EntityDamageEvent.DamageCause.ENTITY_ATTACK));
        assertFalse(AfkProtectionManager.isProtectedDamageCause(EntityDamageEvent.DamageCause.FALL));
    }

    @Test
    void formatsAfkDurationReadably() {
        long base = 100_000L;
        assertEquals("剛剛", AfkProtectionManager.formatAfkDuration(0L, 10_000L));
        assertEquals("未滿 1 分鐘", AfkProtectionManager.formatAfkDuration(base, base + 35_000L));
        assertEquals("5 分鐘", AfkProtectionManager.formatAfkDuration(base, base + 300_000L));
        assertEquals("1 小時", AfkProtectionManager.formatAfkDuration(base, base + 3_600_000L));
        assertEquals("1 小時 12 分鐘", AfkProtectionManager.formatAfkDuration(base, base + (60 + 12) * 60_000L));
    }
}
