package com.kubryan.sfutilitybridge.logistics;

import com.kubryan.sfutilitybridge.logistics.FurnaceIngredientGuardManager.FeedDirection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 熔爐原料格守衛與共用物流檢查純邏輯單元測試。
 */
class FurnaceIngredientGuardTest {

    @Test
    void feedDirectionDistinguishesTopIngredientSideFuelAndBottom() {
        int fx = 10, fy = 64, fz = 20;

        // Top hopper / dropper feeding ingredient slot
        assertEquals(FeedDirection.TOP_INGREDIENT,
                FurnaceIngredientGuardManager.classifyFeedDirection(fx, fy + 1, fz, fx, fy, fz));

        // 4 horizontal sides feeding fuel slot
        assertEquals(FeedDirection.SIDE_FUEL,
                FurnaceIngredientGuardManager.classifyFeedDirection(fx + 1, fy, fz, fx, fy, fz));
        assertEquals(FeedDirection.SIDE_FUEL,
                FurnaceIngredientGuardManager.classifyFeedDirection(fx - 1, fy, fz, fx, fy, fz));
        assertEquals(FeedDirection.SIDE_FUEL,
                FurnaceIngredientGuardManager.classifyFeedDirection(fx, fy, fz + 1, fx, fy, fz));
        assertEquals(FeedDirection.SIDE_FUEL,
                FurnaceIngredientGuardManager.classifyFeedDirection(fx, fy, fz - 1, fx, fy, fz));

        // Bottom
        assertEquals(FeedDirection.BOTTOM,
                FurnaceIngredientGuardManager.classifyFeedDirection(fx, fy - 1, fz, fx, fy, fz));

        // Diagonal / non-adjacent -> unknown
        assertEquals(FeedDirection.UNKNOWN,
                FurnaceIngredientGuardManager.classifyFeedDirection(fx + 1, fy + 1, fz, fx, fy, fz));
    }

    @Test
    void smeltabilityGuardsSlimefunCustomItemsUnlessExactRecipeExists() {
        // Normal vanilla smeltable item
        assertTrue(FurnaceIngredientGuardManager.evaluateSmeltability(true, false, false));
        // Normal vanilla non-smeltable junk
        assertFalse(FurnaceIngredientGuardManager.evaluateSmeltability(false, false, false));
        // Slimefun item with base material like COBBLESTONE / RAW_IRON, no exact recipe -> blocked!
        assertFalse(FurnaceIngredientGuardManager.evaluateSmeltability(true, false, true));
        // Slimefun item with explicit registered ExactChoice recipe -> allowed!
        assertTrue(FurnaceIngredientGuardManager.evaluateSmeltability(false, true, true));
    }

    @Test
    void skipAheadSkipsSlot0JunkAndMatchesExistingSmeltingStack() {
        Set<String> blastable = Set.of("RAW_IRON", "RAW_GOLD");

        // Slot 0 junk, furnace empty -> picks slot 1 RAW_GOLD
        String[] mixed = {"DIRT", "RAW_GOLD", "RAW_IRON"};
        assertEquals(1, FurnaceIngredientGuardManager.selectSkipAheadSlot(
                mixed, null, 0, 64, blastable::contains));

        // Slot 0 junk, furnace already smelting RAW_IRON -> skips RAW_GOLD, picks slot 2 RAW_IRON
        assertEquals(2, FurnaceIngredientGuardManager.selectSkipAheadSlot(
                mixed, "RAW_IRON", 12, 64, blastable::contains));

        // Furnace ingredient slot full (64) -> returns -1
        assertEquals(-1, FurnaceIngredientGuardManager.selectSkipAheadSlot(
                mixed, "RAW_IRON", 64, 64, blastable::contains));

        // Only junk -> returns -1
        assertEquals(-1, FurnaceIngredientGuardManager.selectSkipAheadSlot(
                new String[]{"DIRT", "COBBLESTONE", "COAL"}, null, 0, 64, blastable::contains));
    }

    @Test
    void hopperCooldownEnforcesVanilla8TickRate() {
        assertTrue(LogisticsTransferHelper.isCooldownReady(null, 100L, 8L));
        assertFalse(LogisticsTransferHelper.isCooldownReady(100L, 107L, 8L));
        assertTrue(LogisticsTransferHelper.isCooldownReady(100L, 108L, 8L));
    }

    @Test
    void paperDisableMoveEventYamlDetectionWorks() {
        YamlConfiguration enabledCfg = new YamlConfiguration();
        enabledCfg.set("hopper.disable-move-event", true);
        assertTrue(HopperMoveEventGuardCheck.isDisableMoveEventEnabled(enabledCfg));

        YamlConfiguration disabledCfg = new YamlConfiguration();
        disabledCfg.set("hopper.disable-move-event", false);
        assertFalse(HopperMoveEventGuardCheck.isDisableMoveEventEnabled(disabledCfg));

        assertFalse(HopperMoveEventGuardCheck.isDisableMoveEventEnabled(new YamlConfiguration()));
    }
}
