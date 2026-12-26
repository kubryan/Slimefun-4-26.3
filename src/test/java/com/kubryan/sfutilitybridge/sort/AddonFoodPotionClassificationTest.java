package com.kubryan.sfutilitybridge.sort;

import com.kubryan.sfutilitybridge.gourmet.GourmetExternalBridge;
import com.kubryan.sfutilitybridge.gourmet.GourmetSource;
import org.bukkit.Material;
import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class AddonFoodPotionClassificationTest {

    @Test
    void gourmetClassifiesWildernetherGalactifunAlchimiaAndPotionExpansionFoods() {
        Set<String> available = Set.of("ExoticGarden", "Gastronomicon", "BreweryMenu");

        assertEquals(GourmetSource.EXOTIC_GARDEN,
                GourmetExternalBridge.classifyAddonFoodSource("ExoticGarden", false, true, false, available));
        assertEquals(GourmetSource.GASTRONOMICON,
                GourmetExternalBridge.classifyAddonFoodSource("Gastronomicon", false, true, false, available));
        assertEquals(GourmetSource.SLIMEFUN,
                GourmetExternalBridge.classifyAddonFoodSource("Wildernether", false, true, false, available));
        assertEquals(GourmetSource.SLIMEFUN,
                GourmetExternalBridge.classifyAddonFoodSource("Galactifun", false, true, false, available));
        assertEquals(GourmetSource.SLIMEFUN,
                GourmetExternalBridge.classifyAddonFoodSource("AlchimiaVitae", false, true, false, available));
        assertEquals(GourmetSource.SLIMEFUN,
                GourmetExternalBridge.classifyAddonFoodSource("PotionExpansion", false, true, false, available));
        assertNull(GourmetExternalBridge.classifyAddonFoodSource("Wildernether", false, false, false, available));
    }

    @Test
    void autoSortPlacesAddonHeadFoodsIntoFoodAndAddonPotionsIntoPotions() {
        // ExoticGarden / Gastronomicon 頭顱美食 -> FOOD
        assertEquals(SortCategory.FOOD,
                AutoSortManager.classifySlimefunAddonFoodOrPotion(
                        "SWEET_APPLE_PIE", "ExoticGarden", "io.github.thebusybiscuit.exoticgarden.items.CustomFood",
                        Material.PLAYER_HEAD, true));
        assertEquals(SortCategory.FOOD,
                AutoSortManager.classifySlimefunAddonFoodOrPotion(
                        "GN_RAMEN", "Gastronomicon", "io.github.schntgaispock.gastronomicon.core.slimefun.items.food.GastroFood",
                        Material.PLAYER_HEAD, false));

        // 灌木／果樹苗／廚房機器不應誤歸為食物
        assertNull(AutoSortManager.classifySlimefunAddonFoodOrPotion(
                "BLUEBERRY_BUSH", "ExoticGarden", "io.github.thebusybiscuit.exoticgarden.items.ExoticGardenFruit",
                Material.PLAYER_HEAD, false));

        // PotionExpansion / AlchimiaVitae 藥水 -> POTIONS
        assertEquals(SortCategory.POTIONS,
                AutoSortManager.classifySlimefunAddonFoodOrPotion(
                        "POTION_OF_LUCK", "PotionExpansion", "com.example.CustomPotion",
                        Material.POTION, false));
        assertEquals(SortCategory.POTIONS,
                AutoSortManager.classifySlimefunAddonFoodOrPotion(
                        "AV_BENEVOLENT_ELIXIR", "AlchimiaVitae", "me.apeiros.alchimiavitae.Elixir",
                        Material.HONEY_BOTTLE, false));
    }
}
