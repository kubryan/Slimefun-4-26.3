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

        // 51 插件重型 NBT 與攜帶容器防套娃（SlimeAEPlugin ME 儲存元件、DynaTech 野餐籃／維度之家、FluffyMachines 攜帶容器）
        assertTrue(CardboardBoxPolicy.isBlockedNestedSlimefunItem("ME_ITEM_STORAGE_CELL_64K", "SlimeAEPlugin", "me.ddggdd135.slimeae.core.items.MEStorageCell", Set.of()));
        assertTrue(CardboardBoxPolicy.isBlockedNestedSlimefunItem("PICNIC_BASKET", "DynaTech", "me.profelements.dynatech.items.backpacks.PicnicBasket", Set.of()));
        assertTrue(CardboardBoxPolicy.isBlockedNestedSlimefunItem("DIMENSIONAL_HOME", "DynaTech", "me.profelements.dynatech.items.misc.DimensionalHome", Set.of()));
        assertTrue(CardboardBoxPolicy.isBlockedNestedSlimefunItem("PORTABLE_CHEST", "FluffyMachines", "io.ncbpfluffybear.fluffymachines.items.PortableChest", Set.of()));

        // 界伏盒防套娃：攔截已打包紙箱／ME 元件／野餐籃／維度之家，但不誤攔一般 Slimefun 背包與一般素材
        assertTrue(CardboardBoxPolicy.isBlockedInShulkerSlimefunItem("SFU_PACKED_CARDBOARD_BOX", "SFUtilityBridge", "com.kubryan.CardboardBox"));
        assertTrue(CardboardBoxPolicy.isBlockedInShulkerSlimefunItem("ME_ITEM_STORAGE_CELL_16K", "SlimeAEPlugin", "me.ddggdd135.slimeae.MEStorageCell"));
        assertTrue(CardboardBoxPolicy.isBlockedInShulkerSlimefunItem("PICNIC_BASKET", "DynaTech", "me.profelements.dynatech.PicnicBasket"));
        assertTrue(CardboardBoxPolicy.isBlockedInShulkerSlimefunItem("DIMENSIONAL_HOME", "DynaTech", "me.profelements.dynatech.DimensionalHome"));
        assertFalse(CardboardBoxPolicy.isBlockedInShulkerSlimefunItem("GOLD_BACKPACK", "Slimefun", "io.github.SlimefunBackpack"));
        assertFalse(CardboardBoxPolicy.isBlockedInShulkerSlimefunItem("REINFORCED_ALLOY_INGOT", "Slimefun", "io.github.SlimefunItem"));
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
