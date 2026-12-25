package com.kubryan.sfutilitybridge.storage;

import com.kubryan.sfutilitybridge.storage.StorageNetworkManager.CategoryFilter;
import org.bukkit.Material;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class StorageCategoryFilterTest {

    @Test
    void classifiesVanillaBlocksAndExcludesSlimefunBlocks() {
        assertTrue(StorageNetworkManager.matchesCategory(Material.STONE, true, false, false, false, CategoryFilter.VANILLA_BLOCKS));
        assertTrue(StorageNetworkManager.matchesCategory(Material.OAK_PLANKS, true, false, false, false, CategoryFilter.VANILLA_BLOCKS));
        // Slimefun 頭顱方塊不應混入原版方塊分類，應歸在 SLIMEFUN
        assertFalse(StorageNetworkManager.matchesCategory(Material.PLAYER_HEAD, true, false, true, false, CategoryFilter.VANILLA_BLOCKS));
        assertTrue(StorageNetworkManager.matchesCategory(Material.PLAYER_HEAD, true, false, true, false, CategoryFilter.SLIMEFUN));
        // 蛋糕屬於食物，不歸類為原版建築方塊
        assertFalse(StorageNetworkManager.matchesCategory(Material.CAKE, true, false, false, false, CategoryFilter.VANILLA_BLOCKS));
        assertTrue(StorageNetworkManager.matchesCategory(Material.CAKE, true, false, false, false, CategoryFilter.FOOD));
    }

    @Test
    void classifiesEquipmentAndFoodCorrectly() {
        assertTrue(StorageNetworkManager.matchesCategory(Material.DIAMOND_PICKAXE, false, false, false, false, CategoryFilter.EQUIPMENT));
        assertTrue(StorageNetworkManager.matchesCategory(Material.NETHERITE_CHESTPLATE, false, false, false, false, CategoryFilter.EQUIPMENT));
        assertTrue(StorageNetworkManager.matchesCategory(Material.ELYTRA, false, false, false, false, CategoryFilter.EQUIPMENT));
        assertTrue(StorageNetworkManager.matchesCategory(Material.ENCHANTED_BOOK, false, false, false, false, CategoryFilter.EQUIPMENT));
        assertTrue(StorageNetworkManager.matchesCategory(Material.BOW, false, false, true, false, CategoryFilter.EQUIPMENT));
        assertTrue(StorageNetworkManager.matchesCategory(Material.BOW, false, false, true, false, CategoryFilter.SLIMEFUN));

        assertTrue(StorageNetworkManager.matchesCategory(Material.COOKED_BEEF, false, true, false, false, CategoryFilter.FOOD));
        assertTrue(StorageNetworkManager.matchesCategory(Material.POTION, false, false, false, false, CategoryFilter.FOOD));
        assertTrue(StorageNetworkManager.matchesCategory(Material.HONEY_BOTTLE, false, false, false, false, CategoryFilter.FOOD));
        // 黏液／外掛自訂料理（例如 ExoticGarden 頭顱食物或生態魚料理）
        assertTrue(StorageNetworkManager.matchesCategory(Material.PLAYER_HEAD, true, false, true, true, CategoryFilter.FOOD));
        assertTrue(StorageNetworkManager.matchesCategory(Material.PLAYER_HEAD, true, false, true, true, CategoryFilter.SLIMEFUN));
        assertFalse(StorageNetworkManager.matchesCategory(Material.REDSTONE, false, false, false, false, CategoryFilter.FOOD));
        assertFalse(StorageNetworkManager.matchesCategory(Material.REDSTONE, false, false, false, false, CategoryFilter.EQUIPMENT));
    }

    @Test
    void allFilterMatchesEverythingAndCyclesCleanly() {
        assertTrue(StorageNetworkManager.matchesCategory(Material.REDSTONE, false, false, false, false, CategoryFilter.ALL));
        assertTrue(StorageNetworkManager.matchesCategory(Material.PLAYER_HEAD, true, false, true, false, CategoryFilter.ALL));

        assertEquals(CategoryFilter.VANILLA_BLOCKS, CategoryFilter.ALL.next());
        assertEquals(CategoryFilter.SLIMEFUN, CategoryFilter.VANILLA_BLOCKS.next());
        assertEquals(CategoryFilter.EQUIPMENT, CategoryFilter.SLIMEFUN.next());
        assertEquals(CategoryFilter.FOOD, CategoryFilter.EQUIPMENT.next());
        assertEquals(CategoryFilter.ALL, CategoryFilter.FOOD.next());
    }
}
