package com.kubryan.sfutilitybridge.chest;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PassThroughLabelLogicTest {

    @Test
    void recognizesSupportedVanillaContainersAndRejectsNonContainers() {
        assertTrue(PassThroughLabelLogic.isSupportedVanillaContainer("CHEST"));
        assertTrue(PassThroughLabelLogic.isSupportedVanillaContainer("trapped_chest"));
        assertTrue(PassThroughLabelLogic.isSupportedVanillaContainer("COPPER_CHEST"));
        assertTrue(PassThroughLabelLogic.isSupportedVanillaContainer("WAXED_OXIDIZED_COPPER_CHEST"));
        assertTrue(PassThroughLabelLogic.isSupportedVanillaContainer("BARREL"));
        assertTrue(PassThroughLabelLogic.isSupportedVanillaContainer("ENDER_CHEST"));
        assertTrue(PassThroughLabelLogic.isSupportedVanillaContainer("SHULKER_BOX"));
        assertTrue(PassThroughLabelLogic.isSupportedVanillaContainer("CYAN_SHULKER_BOX"));
        assertTrue(PassThroughLabelLogic.isSupportedVanillaContainer("FURNACE"));
        assertTrue(PassThroughLabelLogic.isSupportedVanillaContainer("BLAST_FURNACE"));
        assertTrue(PassThroughLabelLogic.isSupportedVanillaContainer("SMOKER"));
        assertTrue(PassThroughLabelLogic.isSupportedVanillaContainer("HOPPER"));
        assertTrue(PassThroughLabelLogic.isSupportedVanillaContainer("DISPENSER"));
        assertTrue(PassThroughLabelLogic.isSupportedVanillaContainer("DROPPER"));
        assertTrue(PassThroughLabelLogic.isSupportedVanillaContainer("CRAFTER"));

        assertFalse(PassThroughLabelLogic.isSupportedVanillaContainer("STONE"));
        assertFalse(PassThroughLabelLogic.isSupportedVanillaContainer("CRAFTING_TABLE"));
        assertFalse(PassThroughLabelLogic.isSupportedVanillaContainer("ANVIL"));
        assertFalse(PassThroughLabelLogic.isSupportedVanillaContainer("BEACON"));
        assertFalse(PassThroughLabelLogic.isSupportedVanillaContainer(""));
        assertFalse(PassThroughLabelLogic.isSupportedVanillaContainer(null));
    }

    @Test
    void distinguishesWallSignsFromStandingAndHangingSigns() {
        assertTrue(PassThroughLabelLogic.isWallSignMaterialName("OAK_WALL_SIGN"));
        assertTrue(PassThroughLabelLogic.isWallSignMaterialName("BAMBOO_WALL_SIGN"));
        assertTrue(PassThroughLabelLogic.isWallSignMaterialName("CRIMSON_WALL_SIGN"));

        assertFalse(PassThroughLabelLogic.isWallSignMaterialName("OAK_SIGN"));
        assertFalse(PassThroughLabelLogic.isWallSignMaterialName("OAK_WALL_HANGING_SIGN"));
        assertFalse(PassThroughLabelLogic.isWallSignMaterialName("OAK_HANGING_SIGN"));
        assertFalse(PassThroughLabelLogic.isWallSignMaterialName(null));
    }

    @Test
    void resolvesAttachedBlockOffsetsCorrectly() {
        assertArrayEquals(new int[]{0, 0, -1}, PassThroughLabelLogic.offsetForDirection("NORTH"));
        assertArrayEquals(new int[]{0, 0, 1}, PassThroughLabelLogic.offsetForDirection("SOUTH"));
        assertArrayEquals(new int[]{1, 0, 0}, PassThroughLabelLogic.offsetForDirection("EAST"));
        assertArrayEquals(new int[]{-1, 0, 0}, PassThroughLabelLogic.offsetForDirection("WEST"));
        assertArrayEquals(new int[]{0, 1, 0}, PassThroughLabelLogic.offsetForDirection("UP"));
        assertArrayEquals(new int[]{0, -1, 0}, PassThroughLabelLogic.offsetForDirection("DOWN"));
        assertNull(PassThroughLabelLogic.offsetForDirection("SELF"));

        // WallSign facing NORTH attaches to block SOUTH (+Z)
        assertArrayEquals(new int[]{0, 0, 1}, PassThroughLabelLogic.offsetOppositeDirection("NORTH"));
        assertArrayEquals(new int[]{-1, 0, 0}, PassThroughLabelLogic.offsetOppositeDirection("EAST"));
    }

    @Test
    void signPassThroughEnforcesAllExclusions() {
        // 正常穿透
        assertTrue(PassThroughLabelLogic.shouldPassThroughSign(
                true, true, true, false, false, false, false, true));

        // 蹲下保留編輯／上色／上蠟
        assertFalse(PassThroughLabelLogic.shouldPassThroughSign(
                true, true, true, true, false, false, false, true));
        // 快捷路牌排除
        assertFalse(PassThroughLabelLogic.shouldPassThroughSign(
                true, true, true, false, false, true, false, true));
        // 裝飾調整工具排除
        assertFalse(PassThroughLabelLogic.shouldPassThroughSign(
                true, true, true, false, false, false, true, true));
        // 旁觀者或靈魂出竅排除
        assertFalse(PassThroughLabelLogic.shouldPassThroughSign(
                true, true, true, false, true, false, false, true));
        // 個人開關關閉
        assertFalse(PassThroughLabelLogic.shouldPassThroughSign(
                true, false, true, false, false, false, false, true));
        // 後方非白名單容器
        assertFalse(PassThroughLabelLogic.shouldPassThroughSign(
                true, true, true, false, false, false, false, false));
    }

    @Test
    void itemFramePassThroughAllowsInsertingIntoEmptyFrameOnly() {
        // 框內已有展示物：無論手中是否持物皆穿透開箱
        assertTrue(PassThroughLabelLogic.shouldPassThroughItemFrame(
                true, true, true, false, false, false, true, true, true));
        assertTrue(PassThroughLabelLogic.shouldPassThroughItemFrame(
                true, true, true, false, false, false, true, false, true));

        // 空展示框 + 雙手皆空：穿透開箱
        assertTrue(PassThroughLabelLogic.shouldPassThroughItemFrame(
                true, true, true, false, false, false, false, false, true));

        // 空展示框 + 手持物品：不穿透，讓玩家放物品入框
        assertFalse(PassThroughLabelLogic.shouldPassThroughItemFrame(
                true, true, true, false, false, false, false, true, true));

        // 蹲下保留旋轉／裝飾編輯器
        assertFalse(PassThroughLabelLogic.shouldPassThroughItemFrame(
                true, true, true, true, false, false, true, false, true));
        // 裝飾調整工具排除
        assertFalse(PassThroughLabelLogic.shouldPassThroughItemFrame(
                true, true, true, false, false, true, true, false, true));
    }
}
