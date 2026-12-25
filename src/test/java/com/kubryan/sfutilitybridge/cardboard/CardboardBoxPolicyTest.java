package com.kubryan.sfutilitybridge.cardboard;

import org.bukkit.Material;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class CardboardBoxPolicyTest {

    @Test
    void enforcesStrictThreeStageStateMachine() {
        assertTrue(CardboardBoxPolicy.canTransition(CardboardBoxPolicy.Status.WRAPPED, CardboardBoxPolicy.Status.PACKED));
        assertTrue(CardboardBoxPolicy.canTransition(CardboardBoxPolicy.Status.PACKED, CardboardBoxPolicy.Status.UNPACKED));
        assertTrue(CardboardBoxPolicy.canTransition(CardboardBoxPolicy.Status.WRAPPED, CardboardBoxPolicy.Status.ADMIN_RECOVERED));
        assertTrue(CardboardBoxPolicy.canTransition(CardboardBoxPolicy.Status.PACKED, CardboardBoxPolicy.Status.ADMIN_RECOVERED));

        // 嚴格防複製與跳階
        assertFalse(CardboardBoxPolicy.canTransition(CardboardBoxPolicy.Status.WRAPPED, CardboardBoxPolicy.Status.UNPACKED));
        assertFalse(CardboardBoxPolicy.canTransition(CardboardBoxPolicy.Status.PACKED, CardboardBoxPolicy.Status.PACKED));
        assertFalse(CardboardBoxPolicy.canTransition(CardboardBoxPolicy.Status.UNPACKED, CardboardBoxPolicy.Status.PACKED));
        assertFalse(CardboardBoxPolicy.canTransition(CardboardBoxPolicy.Status.UNPACKED, CardboardBoxPolicy.Status.UNPACKED));
        assertFalse(CardboardBoxPolicy.canTransition(CardboardBoxPolicy.Status.ADMIN_RECOVERED, CardboardBoxPolicy.Status.UNPACKED));
    }

    @Test
    void enforcesStrictContainerWhitelist() {
        Set<Material> whitelist = CardboardBoxConfig.defaultAllowedMaterials();
        assertTrue(CardboardBoxPolicy.isAllowedContainer(Material.CHEST, whitelist));
        assertTrue(CardboardBoxPolicy.isAllowedContainer(Material.TRAPPED_CHEST, whitelist));
        assertTrue(CardboardBoxPolicy.isAllowedContainer(Material.BARREL, whitelist));
        assertTrue(CardboardBoxPolicy.isAllowedContainer(Material.FURNACE, whitelist));
        assertTrue(CardboardBoxPolicy.isAllowedContainer(Material.HOPPER, whitelist));
        assertTrue(CardboardBoxPolicy.isAllowedContainer(Material.BREWING_STAND, whitelist));
        assertTrue(CardboardBoxPolicy.isAllowedContainer(Material.CHISELED_BOOKSHELF, whitelist));

        assertFalse(CardboardBoxPolicy.isAllowedContainer(Material.SHULKER_BOX, whitelist));
        assertFalse(CardboardBoxPolicy.isAllowedContainer(Material.ENDER_CHEST, whitelist));
        assertFalse(CardboardBoxPolicy.isAllowedContainer(Material.SPAWNER, whitelist));
        assertFalse(CardboardBoxPolicy.isAllowedContainer(Material.COMMAND_BLOCK, whitelist));
        assertFalse(CardboardBoxPolicy.isAllowedContainer(Material.BEACON, whitelist));
    }

    @Test
    void blocksNestedShulkerBoxesAndSlimefunBackpacks() {
        assertTrue(CardboardBoxPolicy.isBlockedNestedMaterial(Material.SHULKER_BOX));
        assertTrue(CardboardBoxPolicy.isBlockedNestedMaterial(Material.RED_SHULKER_BOX));
        assertFalse(CardboardBoxPolicy.isBlockedNestedMaterial(Material.CHEST));

        Set<String> extra = Set.of("CUSTOM_BAG");
        assertTrue(CardboardBoxPolicy.isBlockedNestedSlimefunId("GOLD_BACKPACK", extra));
        assertTrue(CardboardBoxPolicy.isBlockedNestedSlimefunId("COOLER", extra));
        assertTrue(CardboardBoxPolicy.isBlockedNestedSlimefunId("SFU_PACKED_CARDBOARD_BOX", extra));
        assertTrue(CardboardBoxPolicy.isBlockedNestedSlimefunId("CUSTOM_BAG", extra));
        assertFalse(CardboardBoxPolicy.isBlockedNestedSlimefunId("IRON_INGOT", extra));
    }

    @Test
    void encodesAndDecodesContainerMetaSafely() {
        Map<String, String> original = Map.of(
                "name", "§6礦坑箱=A\\B\nLine2",
                "burn", "200",
                "cook", "45"
        );
        String encoded = CardboardBoxPolicy.encodeMetaMap(original);
        Map<String, String> decoded = CardboardBoxPolicy.decodeMetaMap(encoded);
        assertEquals(original, decoded);
        assertTrue(CardboardBoxPolicy.decodeMetaMap("").isEmpty());
    }
}
