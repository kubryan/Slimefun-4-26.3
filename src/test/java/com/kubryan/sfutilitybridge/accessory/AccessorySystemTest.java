package com.kubryan.sfutilitybridge.accessory;

import com.kubryan.sfutilitybridge.affix.AffixType;
import com.kubryan.sfutilitybridge.affix.EquipCategory;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class AccessorySystemTest {

    @Test
    void threePagesHaveDistinctSlotLayoutsAndIsolation() {
        assertEquals(2, AccessoryPage.CHARM.slotCount());
        assertEquals(AccessorySlotType.CHARM, AccessoryPage.CHARM.slotTypeAt(0));
        assertEquals(AccessorySlotType.CHARM, AccessoryPage.CHARM.slotTypeAt(1));

        assertEquals(3, AccessoryPage.COMBAT.slotCount());
        assertEquals(AccessorySlotType.NECKLACE, AccessoryPage.COMBAT.slotTypeAt(0));
        assertEquals(AccessorySlotType.RING, AccessoryPage.COMBAT.slotTypeAt(1));
        assertEquals(AccessorySlotType.RING, AccessoryPage.COMBAT.slotTypeAt(2));

        assertEquals(3, AccessoryPage.RELIC.slotCount());
        assertEquals(AccessorySlotType.ARTIFACT, AccessoryPage.RELIC.slotTypeAt(0));
        assertEquals(AccessorySlotType.ARTIFACT, AccessoryPage.RELIC.slotTypeAt(1));
        assertEquals(AccessorySlotType.BRACELET, AccessoryPage.RELIC.slotTypeAt(2));
    }

    @Test
    void potionCharmBlacklistRejectsNegativeAndInstantEffects() {
        assertFalse(PotionCharmCodec.isEffectAllowed("minecraft:instant_health"));
        assertFalse(PotionCharmCodec.isEffectAllowed("minecraft:instant_damage"));
        assertFalse(PotionCharmCodec.isEffectAllowed("minecraft:bad_omen"));
        assertFalse(PotionCharmCodec.isEffectAllowed("minecraft:hero_of_the_village"));
        assertFalse(PotionCharmCodec.isEffectAllowed("poison"));
        assertFalse(PotionCharmCodec.isEffectAllowed("wither"));

        assertTrue(PotionCharmCodec.isEffectAllowed("minecraft:speed"));
        assertTrue(PotionCharmCodec.isEffectAllowed("minecraft:strength"));
        assertTrue(PotionCharmCodec.isEffectAllowed("minecraft:regeneration"));
        assertTrue(PotionCharmCodec.isEffectAllowed("minecraft:fire_resistance"));
    }

    @Test
    void featherCloakPausesDuringSneakGlideOrJetpack() {
        assertFalse(AccessoryEffectEngine.shouldPauseSlowFalling(false, false, false, true));
        assertTrue(AccessoryEffectEngine.shouldPauseSlowFalling(true, false, false, true));
        assertTrue(AccessoryEffectEngine.shouldPauseSlowFalling(false, true, false, true));
        assertTrue(AccessoryEffectEngine.shouldPauseSlowFalling(false, false, true, true));
        assertFalse(AccessoryEffectEngine.shouldPauseSlowFalling(false, true, false, false));
    }

    @Test
    void combatLockWindowEnforcesTenSecondCooldown() {
        long now = 100_000L;
        assertTrue(AccessoryEffectEngine.isInCombatLock(95_000L, now, true, 10_000L));
        assertFalse(AccessoryEffectEngine.isInCombatLock(89_000L, now, true, 10_000L));
        assertFalse(AccessoryEffectEngine.isInCombatLock(99_000L, now, false, 10_000L));
        assertFalse(AccessoryEffectEngine.isInCombatLock(null, now, true, 10_000L));
    }

    @Test
    void combatAccessoryCategoryHasFiveLightweightAffixesAndProfileTogglesWork() {
        assertTrue(AffixType.getEligibleTypes(EquipCategory.ACCESSORY, null).size() >= 5);

        AccessoryProfile profile = new AccessoryProfile(UUID.randomUUID());
        assertTrue(profile.isSlotEnabled(AccessoryPage.RELIC, 0));
        assertFalse(profile.toggleSlotEnabled(AccessoryPage.RELIC, 0));
        assertFalse(profile.isSlotEnabled(AccessoryPage.RELIC, 0));
        assertTrue(profile.toggleSlotEnabled(AccessoryPage.RELIC, 0));
    }

    @Test
    void accessoryPageSlotTypesNeverNullRegardlessOfEnumInitOrder() {
        // 先觸發 AccessorySlotType 類別初始化，驗證不會造成 AccessoryPage.slotTypeAt() 回傳 null
        assertNotNull(AccessorySlotType.CHARM.getPage());
        for (AccessoryPage page : AccessoryPage.values()) {
            assertTrue(page.slotCount() >= 2);
            for (int i = 0; i < page.slotCount(); i++) {
                AccessorySlotType slotType = page.slotTypeAt(i);
                assertNotNull(slotType, "slotType 不應為 null: " + page + "#" + i);
                assertEquals(page, slotType.getPage());
            }
            assertNull(page.slotTypeAt(-1));
            assertNull(page.slotTypeAt(page.slotCount()));
        }
    }

    @Test
    void potionCharmEffectDisplayNamesReturnTraditionalChinese() {
        assertEquals("速度", PotionCharmCodec.effectDisplayName("minecraft:speed"));
        assertEquals("抗火", PotionCharmCodec.effectDisplayName("fire_resistance"));
        assertEquals("夜視", PotionCharmCodec.effectDisplayName("NIGHT_VISION"));
        assertEquals("custom_effect", PotionCharmCodec.effectDisplayName("custom_effect"));
    }
}
