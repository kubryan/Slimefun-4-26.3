package com.kubryan.sfutilitybridge.slotlock;

import com.kubryan.sfutilitybridge.preferences.PreferencesRepository;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SlotLockLogicTest {

    @Test
    void bitmaskOperationsAndSlotMappingAreConsistent() {
        int mask = 0;
        assertEquals(0, SlotLockLogic.countLocked(mask));
        assertFalse(SlotLockLogic.isBitLocked(mask, 0));

        mask = SlotLockLogic.toggleBit(mask, 0);
        mask = SlotLockLogic.toggleBit(mask, SlotLockLogic.OFFHAND_BIT);
        assertEquals(0b10_0000_0001, mask);
        assertEquals(2, SlotLockLogic.countLocked(mask));
        assertTrue(SlotLockLogic.isPlayerSlotLocked(mask, 0));
        assertTrue(SlotLockLogic.isPlayerSlotLocked(mask, SlotLockLogic.PLAYER_OFFHAND_SLOT));
        assertFalse(SlotLockLogic.isPlayerSlotLocked(mask, 1));
        assertFalse(SlotLockLogic.isPlayerSlotLocked(mask, 15));

        assertEquals(0, SlotLockLogic.toBitIndex(0));
        assertEquals(8, SlotLockLogic.toBitIndex(8));
        assertEquals(9, SlotLockLogic.toBitIndex(40));
        assertEquals(-1, SlotLockLogic.toBitIndex(9));
        assertEquals(40, SlotLockLogic.toPlayerSlot(9));
        assertEquals(-1, SlotLockLogic.toPlayerSlot(10));

        // 高位元應自動遮罩清除
        assertEquals(SlotLockLogic.ALL_BITS_MASK, SlotLockLogic.sanitizeMask(0xFFFF));
        assertEquals(0, SlotLockLogic.clearAll());
    }

    @Test
    void parsesCommandSlotTokensAccurately() {
        assertEquals(0, SlotLockLogic.parseSlotToken("1"));
        assertEquals(8, SlotLockLogic.parseSlotToken("9"));
        assertEquals(SlotLockLogic.OFFHAND_BIT, SlotLockLogic.parseSlotToken("offhand"));
        assertEquals(SlotLockLogic.OFFHAND_BIT, SlotLockLogic.parseSlotToken("OFF"));
        assertEquals(SlotLockLogic.OFFHAND_BIT, SlotLockLogic.parseSlotToken("f"));
        assertEquals(SlotLockLogic.OFFHAND_BIT, SlotLockLogic.parseSlotToken("副手"));

        assertEquals(-1, SlotLockLogic.parseSlotToken("0"));
        assertEquals(-1, SlotLockLogic.parseSlotToken("10"));
        assertEquals(-1, SlotLockLogic.parseSlotToken("hand"));
        assertEquals(-1, SlotLockLogic.parseSlotToken(""));
        assertEquals(-1, SlotLockLogic.parseSlotToken(null));
    }

    @Test
    void distinguishesOwnInventoryFromExternalContainers() {
        assertFalse(SlotLockLogic.isExternalContainerType("CRAFTING"));
        assertFalse(SlotLockLogic.isExternalContainerType("CREATIVE"));
        assertFalse(SlotLockLogic.isExternalContainerType("PLAYER"));

        assertTrue(SlotLockLogic.isExternalContainerType("CHEST"));
        assertTrue(SlotLockLogic.isExternalContainerType("BARREL"));
        assertTrue(SlotLockLogic.isExternalContainerType("FURNACE"));
        assertTrue(SlotLockLogic.isExternalContainerType("MERCHANT"));
        assertTrue(SlotLockLogic.isExternalContainerType("WORKBENCH"));
        assertTrue(SlotLockLogic.isExternalContainerType("ANVIL"));
    }

    @Test
    void ownInventoryAllowsReorganizingButBlocksDrops() {
        int mask = SlotLockLogic.setBitLocked(0, 0, true); // 快捷欄 #1 鎖定

        // 世界按 Q 丟棄鎖定格：阻擋；若剛剛從非鎖定 GUI 格按 Q 放行則不誤攔
        assertTrue(SlotLockLogic.shouldBlockWorldDrop(mask, 0, false));
        assertFalse(SlotLockLogic.shouldBlockWorldDrop(mask, 0, true));
        assertFalse(SlotLockLogic.shouldBlockWorldDrop(mask, 1, false));

        // 自身背包（E 鍵）：按 Q / Ctrl+Q 丟棄鎖定格 → 阻擋
        assertTrue(SlotLockLogic.shouldBlockInventoryClick(
                false, true, 0, false, "DROP", -1, mask, false, false));
        assertTrue(SlotLockLogic.shouldBlockInventoryClick(
                false, true, 0, false, "CONTROL_DROP", -1, mask, false, false));

        // 自身背包（E 鍵）：左鍵拿起／換位整理／Shift 搬移 → 放行
        assertFalse(SlotLockLogic.shouldBlockInventoryClick(
                false, true, 0, false, "LEFT", -1, mask, false, false));
        assertFalse(SlotLockLogic.shouldBlockInventoryClick(
                false, true, 0, false, "SHIFT_LEFT", -1, mask, false, false));

        // 自身背包拖出窗外：若游標物品來自鎖定格 → 阻擋；來自非鎖定格 → 放行
        assertTrue(SlotLockLogic.shouldBlockInventoryClick(
                false, false, -1, true, "LEFT", -1, mask, true, false));
        assertFalse(SlotLockLogic.shouldBlockInventoryClick(
                false, false, -1, true, "LEFT", -1, mask, false, false));
    }

    @Test
    void externalContainerStrictlyLocksProtectedSlots() {
        int mask = SlotLockLogic.setBitLocked(0, 0, true); // 快捷欄 #1
        mask = SlotLockLogic.setBitLocked(mask, SlotLockLogic.OFFHAND_BIT, true); // 副手

        // 開箱時直接點擊、Shift 點擊鎖定格位 → 阻擋
        assertTrue(SlotLockLogic.shouldBlockInventoryClick(
                true, true, 0, false, "LEFT", -1, mask, false, false));
        assertTrue(SlotLockLogic.shouldBlockInventoryClick(
                true, true, 0, false, "SHIFT_LEFT", -1, mask, false, false));
        assertTrue(SlotLockLogic.shouldBlockInventoryClick(
                true, true, 40, false, "RIGHT", -1, mask, false, false));

        // 游標指在箱子上方，按數字鍵 1 (hotbarButton=0) 或按 F (SWAP_OFFHAND) → 阻擋
        assertTrue(SlotLockLogic.shouldBlockInventoryClick(
                true, false, -1, false, "NUMBER_KEY", 0, mask, false, false));
        assertTrue(SlotLockLogic.shouldBlockInventoryClick(
                true, false, -1, false, "SWAP_OFFHAND", -1, mask, false, false));

        // 游標指在箱子上方，按未鎖定快捷欄 2 (hotbarButton=1) → 放行
        assertFalse(SlotLockLogic.shouldBlockInventoryClick(
                true, false, -1, false, "NUMBER_KEY", 1, mask, false, false));

        // 雙擊聚集命中鎖定格位同類物品 → 阻擋；未命中 → 放行
        assertTrue(SlotLockLogic.shouldBlockInventoryClick(
                true, false, -1, false, "DOUBLE_CLICK", -1, mask, false, true));
        assertFalse(SlotLockLogic.shouldBlockInventoryClick(
                true, false, -1, false, "DOUBLE_CLICK", -1, mask, false, false));

        // 拖曳涉及鎖定格位：開箱時阻擋，自身背包放行
        assertTrue(SlotLockLogic.shouldBlockInventoryDrag(true, List.of(12, 0, 15), mask));
        assertFalse(SlotLockLogic.shouldBlockInventoryDrag(true, List.of(12, 1, 15), mask));
        assertFalse(SlotLockLogic.shouldBlockInventoryDrag(false, List.of(0, 40), mask));
    }

    @Test
    void preferencesRepositoryEncodesAndDecodesIntSlotLockMaskWithoutClobbering() {
        String encoded = PreferencesRepository.encodeData(Map.of(), Map.of(SlotLockLogic.PREF_INT_KEY, 513));
        assertEquals("slot_lock_mask=513", encoded);

        PreferencesRepository.PlayerPrefsData decoded = PreferencesRepository.decodeData("slot_lock_mask=513,invalid=abc");
        assertEquals(513, decoded.ints().get(SlotLockLogic.PREF_INT_KEY));
        assertFalse(decoded.ints().containsKey("invalid"));
    }
}
