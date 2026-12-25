package com.kubryan.sfutilitybridge.cleanup;

import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class ItemCleanupPolicyTest {

    @Test
    void identifiesShulkerBoxesAndBundles() {
        assertTrue(ItemCleanupPolicy.isShulkerBoxMaterialName("SHULKER_BOX"));
        assertTrue(ItemCleanupPolicy.isShulkerBoxMaterialName("BLUE_SHULKER_BOX"));
        assertTrue(ItemCleanupPolicy.isShulkerBoxMaterialName("light_gray_shulker_box"));
        assertFalse(ItemCleanupPolicy.isShulkerBoxMaterialName("CHEST"));
        assertFalse(ItemCleanupPolicy.isShulkerBoxMaterialName(null));

        assertTrue(ItemCleanupPolicy.isBundleMaterialName("BUNDLE"));
        assertTrue(ItemCleanupPolicy.isBundleMaterialName("RED_BUNDLE"));
        assertFalse(ItemCleanupPolicy.isBundleMaterialName("LEATHER"));
    }

    @Test
    void protectsOnlyEssentialItemsUnderDefaultPolicy() {
        long now = 1_000_000L;

        // 普通掉落物且超過 10 秒 -> 可清除
        assertFalse(ItemCleanupPolicy.shouldProtectItem(
                200, 200, 0L, now,
                false, true,
                false, true,
                false, true,
                false, false,
                true, false,   // 命名預設不保護
                true, false,   // 附魔預設不保護
                "RARE", Set.of()
        ));

        // 落地未滿 10 秒 -> 保護
        assertTrue(ItemCleanupPolicy.shouldProtectItem(
                199, 200, 0L, now,
                false, true, false, true, false, true, false, false, false, false, false, false, null, Set.of()));

        // 死亡掉落物保護窗內 -> 保護；過期 -> 可清
        assertTrue(ItemCleanupPolicy.shouldProtectItem(
                500, 200, now + 1_000L, now,
                false, true, false, true, false, true, false, false, false, false, false, false, null, Set.of()));
        assertFalse(ItemCleanupPolicy.shouldProtectItem(
                500, 200, now - 1L, now,
                false, true, false, true, false, true, false, false, false, false, false, false, null, Set.of()));

        // 靈魂綁定／Slimefun 背包／界伏盒 -> 保護
        assertTrue(ItemCleanupPolicy.shouldProtectItem(
                500, 200, 0L, now,
                true, true, false, true, false, true, false, false, false, false, false, false, null, Set.of()));
        assertTrue(ItemCleanupPolicy.shouldProtectItem(
                500, 200, 0L, now,
                false, true, true, true, false, true, false, false, false, false, false, false, null, Set.of()));
        assertTrue(ItemCleanupPolicy.shouldProtectItem(
                500, 200, 0L, now,
                false, true, false, true, true, true, false, false, false, false, false, false, null, Set.of()));
    }

    @Test
    void respectsOptionalProtectionToggles() {
        long now = 1_000_000L;
        assertTrue(ItemCleanupPolicy.shouldProtectItem(
                500, 200, 0L, now,
                false, true, false, true, false, true, true, true, false, false, false, false, null, Set.of()));
        assertTrue(ItemCleanupPolicy.shouldProtectItem(
                500, 200, 0L, now,
                false, true, false, true, false, true, false, false, true, true, false, false, null, Set.of()));
        assertTrue(ItemCleanupPolicy.shouldProtectItem(
                500, 200, 0L, now,
                false, true, false, true, false, true, false, false, false, false, true, true, null, Set.of()));
        assertTrue(ItemCleanupPolicy.shouldProtectItem(
                500, 200, 0L, now,
                false, true, false, true, false, true, false, false, false, false, false, false, "MYTHIC", Set.of("EPIC", "MYTHIC")));
        assertFalse(ItemCleanupPolicy.shouldProtectItem(
                500, 200, 0L, now,
                false, true, false, true, false, true, false, false, false, false, false, false, "UNCOMMON", Set.of("EPIC", "MYTHIC")));
    }

    @Test
    void handlesArrowTridentAndExpOrbRules() {
        assertTrue(ItemCleanupPolicy.shouldRemoveArrow(true, false, 200, 200));
        assertFalse(ItemCleanupPolicy.shouldRemoveArrow(false, false, 500, 200));
        assertFalse(ItemCleanupPolicy.shouldRemoveArrow(true, true, 500, 200)); // 三叉戟永不清除
        assertFalse(ItemCleanupPolicy.shouldRemoveArrow(true, false, 199, 200));

        assertTrue(ItemCleanupPolicy.shouldRemoveExpOrb(200, 200));
        assertFalse(ItemCleanupPolicy.shouldRemoveExpOrb(199, 200));
    }

    @Test
    void formatsCountdownSoundsAndResultLineCorrectly() {
        assertEquals("05:00", ItemCleanupPolicy.formatCountdown(300));
        assertEquals("00:10", ItemCleanupPolicy.formatCountdown(10));
        assertEquals("00:00", ItemCleanupPolicy.formatCountdown(-5));

        assertEquals("&a", ItemCleanupPolicy.countdownColorCode(120));
        assertEquals("&e", ItemCleanupPolicy.countdownColorCode(30));
        assertEquals("&c&l", ItemCleanupPolicy.countdownColorCode(10));

        assertTrue(ItemCleanupPolicy.shouldSendActionBar(10, 10, false));
        assertTrue(ItemCleanupPolicy.shouldSendActionBar(1, 10, false));
        assertFalse(ItemCleanupPolicy.shouldSendActionBar(11, 10, false));
        assertFalse(ItemCleanupPolicy.shouldSendActionBar(5, 10, true));

        assertTrue(ItemCleanupPolicy.shouldPlayCountdownSound(10));
        assertTrue(ItemCleanupPolicy.shouldPlayCountdownSound(3));
        assertTrue(ItemCleanupPolicy.shouldPlayCountdownSound(1));
        assertFalse(ItemCleanupPolicy.shouldPlayCountdownSound(5));

        String line = ItemCleanupManager.formatChatResultLine(
                new ItemCleanupManager.CleanupResult(12, 3, 5, 2, 0L));
        assertTrue(line.contains("12"));
        assertTrue(line.contains("3"));
        assertTrue(line.contains("5"));
        assertTrue(line.contains("2"));
    }
}
