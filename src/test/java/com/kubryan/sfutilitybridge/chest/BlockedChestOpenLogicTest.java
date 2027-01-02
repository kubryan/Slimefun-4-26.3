package com.kubryan.sfutilitybridge.chest;

import com.kubryan.sfutilitybridge.chest.BlockedChestOpenManager.BlockKey;
import com.kubryan.sfutilitybridge.chest.BlockedChestOpenManager.ContainerKind;
import com.kubryan.sfutilitybridge.chest.BlockedChestOpenManager.EnderChestLidTracker;
import com.kubryan.sfutilitybridge.chest.BlockedChestOpenManager.RegisterResult;
import com.kubryan.sfutilitybridge.chest.BlockedChestOpenManager.ReleaseResult;
import org.bukkit.util.BoundingBox;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/**
 * {@link BlockedChestOpenManager} 純邏輯單元測試（零 Paper Registry 依賴）。
 */
class BlockedChestOpenLogicTest {

    @Test
    void classifiesAllSupportedChestAndShulkerMaterials() {
        assertEquals(ContainerKind.CHEST, BlockedChestOpenManager.classifyMaterialName("CHEST"));
        assertEquals(ContainerKind.TRAPPED_CHEST, BlockedChestOpenManager.classifyMaterialName("TRAPPED_CHEST"));
        assertEquals(ContainerKind.ENDER_CHEST, BlockedChestOpenManager.classifyMaterialName("ENDER_CHEST"));

        // 全 8 種銅箱（未上蠟／已上蠟 × 4 氧化階段）
        for (String copper : List.of(
                "COPPER_CHEST",
                "EXPOSED_COPPER_CHEST",
                "WEATHERED_COPPER_CHEST",
                "OXIDIZED_COPPER_CHEST",
                "WAXED_COPPER_CHEST",
                "WAXED_EXPOSED_COPPER_CHEST",
                "WAXED_WEATHERED_COPPER_CHEST",
                "WAXED_OXIDIZED_COPPER_CHEST"
        )) {
            assertEquals(ContainerKind.COPPER_CHEST, BlockedChestOpenManager.classifyMaterialName(copper), copper);
        }

        // 原色與 16 色界伏盒
        for (String shulker : List.of(
                "SHULKER_BOX", "WHITE_SHULKER_BOX", "ORANGE_SHULKER_BOX", "MAGENTA_SHULKER_BOX",
                "LIGHT_BLUE_SHULKER_BOX", "YELLOW_SHULKER_BOX", "LIME_SHULKER_BOX", "PINK_SHULKER_BOX",
                "GRAY_SHULKER_BOX", "LIGHT_GRAY_SHULKER_BOX", "CYAN_SHULKER_BOX", "PURPLE_SHULKER_BOX",
                "BLUE_SHULKER_BOX", "BROWN_SHULKER_BOX", "GREEN_SHULKER_BOX", "RED_SHULKER_BOX",
                "BLACK_SHULKER_BOX"
        )) {
            assertEquals(ContainerKind.SHULKER_BOX, BlockedChestOpenManager.classifyMaterialName(shulker), shulker);
        }

        // 大小寫與空白容錯
        assertEquals(ContainerKind.CHEST, BlockedChestOpenManager.classifyMaterialName(" chest "));
        assertEquals(ContainerKind.COPPER_CHEST, BlockedChestOpenManager.classifyMaterialName("waxed_copper_chest"));
    }

    @Test
    void rejectsUnsupportedAndLegacyMaterials() {
        for (String invalid : List.of(
                "", "   ", "BARREL", "HOPPER", "FURNACE", "DISPENSER",
                "CHEST_MINECART", "OAK_CHEST_BOAT", "BAMBOO_CHEST_RAFT",
                "DIAMOND_CHESTPLATE", "COPPER_CHESTPLATE",
                "SHULKER_SHELL", "SHULKER_SPAWN_EGG",
                "LEGACY_CHEST", "LEGACY_TRAPPED_CHEST", "LEGACY_ENDER_CHEST", "LEGACY_WHITE_SHULKER_BOX"
        )) {
            assertNull(BlockedChestOpenManager.classifyMaterialName(invalid), invalid);
        }
        assertNull(BlockedChestOpenManager.classifyMaterialName(null));
    }

    @Test
    void sneakWithAnyHeldItemYieldsToVanillaPlacement() {
        // 未蹲下：不論手持與否皆允許直接開啟
        assertFalse(BlockedChestOpenManager.shouldYieldToSneakItemUse(false, false, false));
        assertFalse(BlockedChestOpenManager.shouldYieldToSneakItemUse(false, true, false));
        assertFalse(BlockedChestOpenManager.shouldYieldToSneakItemUse(false, false, true));
        assertFalse(BlockedChestOpenManager.shouldYieldToSneakItemUse(false, true, true));

        // 蹲下且雙手皆空：原版可開箱，不禮讓
        assertFalse(BlockedChestOpenManager.shouldYieldToSneakItemUse(true, false, false));

        // 蹲下且任一手持有物品：維持貼箱放方塊／使用物品
        assertTrue(BlockedChestOpenManager.shouldYieldToSneakItemUse(true, true, false));
        assertTrue(BlockedChestOpenManager.shouldYieldToSneakItemUse(true, false, true));
        assertTrue(BlockedChestOpenManager.shouldYieldToSneakItemUse(true, true, true));
    }

    @Test
    void shulkerExpansionBoundsMatchSixFacingsAndSlabGeometry() {
        // 朝上：佔用上方格 y ∈ (0, 0.5)
        BoundingBox up = toBox(BlockedChestOpenManager.shulkerExpansionBounds("UP"));
        assertTrue(up.overlaps(new BoundingBox(0, 0, 0, 1, 1, 1)));       // 完整方塊 -> 阻擋
        assertTrue(up.overlaps(new BoundingBox(0, 0, 0, 1, 0.5, 1)));     // 下半磚 -> 阻擋
        assertFalse(up.overlaps(new BoundingBox(0, 0.5, 0, 1, 1, 1)));    // 上半磚 -> 不阻擋（與原版一致）

        // 朝下：佔用下方格 y ∈ (0.5, 1)
        BoundingBox down = toBox(BlockedChestOpenManager.shulkerExpansionBounds("DOWN"));
        assertTrue(down.overlaps(new BoundingBox(0, 0.5, 0, 1, 1, 1)));   // 上半磚 -> 阻擋
        assertFalse(down.overlaps(new BoundingBox(0, 0, 0, 1, 0.5, 1)));  // 下半磚 -> 不阻擋

        // 四水平方向皆具合法非空碰撞盒
        for (String dir : List.of("NORTH", "SOUTH", "WEST", "EAST")) {
            BoundingBox box = toBox(BlockedChestOpenManager.shulkerExpansionBounds(dir));
            assertTrue(box.overlaps(new BoundingBox(0, 0, 0, 1, 1, 1)), dir);
            assertTrue(box.getVolume() > 0.49 && box.getVolume() < 0.50, dir);
        }

        // 非正交方向回傳 null
        assertNull(BlockedChestOpenManager.shulkerExpansionBounds(null));
        assertNull(BlockedChestOpenManager.shulkerExpansionBounds(""));
        assertNull(BlockedChestOpenManager.shulkerExpansionBounds("SELF"));
        assertNull(BlockedChestOpenManager.shulkerExpansionBounds("NORTH_EAST"));
    }

    @Test
    void lockCheckRespectsLockedAndPredicateContainers() {
        // 未上鎖一律放行
        assertTrue(BlockedChestOpenManager.isLockSatisfied(false, "", null));
        assertTrue(BlockedChestOpenManager.isLockSatisfied(false, "secret", null));

        // 傳統文字鑰匙比對
        assertTrue(BlockedChestOpenManager.isLockSatisfied(true, "MasterKey", "MasterKey"));
        assertFalse(BlockedChestOpenManager.isLockSatisfied(true, "MasterKey", "WrongKey"));
        assertFalse(BlockedChestOpenManager.isLockSatisfied(true, "MasterKey", null));

        // MC 1.21.2+ ItemPredicate 鎖（isLocked=true 但舊字串 lockKey 為空）必須保守拒絕
        assertFalse(BlockedChestOpenManager.isLockSatisfied(true, "", "Anything"));
        assertFalse(BlockedChestOpenManager.isLockSatisfied(true, null, null));
    }

    @Test
    void enderChestTrackerHandlesMultiViewerRefCountingAndCleanup() {
        EnderChestLidTracker tracker = new EnderChestLidTracker();
        UUID p1 = UUID.randomUUID();
        UUID p2 = UUID.randomUUID();
        BlockKey chestA = new BlockKey("world", 10, 64, 20);
        BlockKey chestB = new BlockKey("world", 30, 64, 40);

        // 第一位開啟：0 -> 1
        RegisterResult r1 = tracker.registerViewer(p1, chestA);
        assertTrue(r1.openedNew());
        assertNull(r1.releasedPrevious());
        assertEquals(1, tracker.viewerCount(chestA));

        // 重複登錄同一顆為冪等操作
        RegisterResult r1Dup = tracker.registerViewer(p1, chestA);
        assertFalse(r1Dup.openedNew());
        assertNull(r1Dup.releasedPrevious());
        assertEquals(1, tracker.viewerCount(chestA));

        // 第二位開啟同一顆：1 -> 2（不重複觸發 0 -> 1）
        RegisterResult r2 = tracker.registerViewer(p2, chestA);
        assertFalse(r2.openedNew());
        assertEquals(2, tracker.viewerCount(chestA));

        // 第一位關閉：2 -> 1（尚有人觀看，不關蓋）
        ReleaseResult rel1 = tracker.unregisterViewer(p1);
        assertNotNull(rel1);
        assertEquals(chestA, rel1.key());
        assertFalse(rel1.becameEmpty());
        assertEquals(1, tracker.viewerCount(chestA));

        // 第二位未關窗直接切到終界箱 B：應同步釋放 A（歸零）並開啟 B
        RegisterResult switchRes = tracker.registerViewer(p2, chestB);
        assertTrue(switchRes.openedNew());
        assertNotNull(switchRes.releasedPrevious());
        assertEquals(chestA, switchRes.releasedPrevious().key());
        assertTrue(switchRes.releasedPrevious().becameEmpty());
        assertEquals(0, tracker.viewerCount(chestA));
        assertEquals(1, tracker.viewerCount(chestB));

        // 破壞方塊清除追蹤
        assertTrue(tracker.removeBlock(chestB));
        assertEquals(0, tracker.activeBlockCount());
        assertNull(tracker.unregisterViewer(p2));

        // clearAll 回傳所有開啟中的終界箱並清空狀態
        tracker.registerViewer(p1, chestA);
        tracker.registerViewer(p2, chestB);
        List<BlockKey> active = tracker.clearAll();
        assertEquals(2, active.size());
        assertTrue(active.contains(chestA));
        assertTrue(active.contains(chestB));
        assertEquals(0, tracker.activeBlockCount());
    }

    private static BoundingBox toBox(double[] bounds) {
        assertNotNull(bounds);
        assertEquals(6, bounds.length);
        return new BoundingBox(bounds[0], bounds[1], bounds[2], bounds[3], bounds[4], bounds[5]);
    }
}
