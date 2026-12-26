package com.kubryan.sfutilitybridge.planner;

import org.bukkit.Material;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class PlannerAddonCompatTest {

    @Test
    void filtersNonCraftableAddonRecipeTypesWhileAllowingSingularityAndInfinityWorkbench() {
        // 必須過濾的 51 插件非合成取得來源
        assertTrue(PlannerAddonCompat.isNonCraftableRecipeTypeKey("exoticgarden", "exotic_garden"));
        assertTrue(PlannerAddonCompat.isNonCraftableRecipeTypeKey("gastronomicon", "gastronomicon_harvest"));
        assertTrue(PlannerAddonCompat.isNonCraftableRecipeTypeKey("slimetinker", "smeltery"));
        assertTrue(PlannerAddonCompat.isNonCraftableRecipeTypeKey("slimetinker", "part_builder"));
        assertTrue(PlannerAddonCompat.isNonCraftableRecipeTypeKey("souljars", "soul_jar"));
        assertTrue(PlannerAddonCompat.isNonCraftableRecipeTypeKey("spiritsunchained", "spirit"));
        assertTrue(PlannerAddonCompat.isNonCraftableRecipeTypeKey("slimytreetaps", "tree_tap"));
        assertTrue(PlannerAddonCompat.isNonCraftableRecipeTypeKey("infinityexpansion", "quarry"));
        assertTrue(PlannerAddonCompat.isNonCraftableRecipeTypeKey("infinityexpansion", "void_harvester"));

        // 必須放行的合法合成來源（包含無盡工作台與奇點壓縮機）
        assertFalse(PlannerAddonCompat.isNonCraftableRecipeTypeKey("slimefun", "enhanced_crafting_table"));
        assertFalse(PlannerAddonCompat.isNonCraftableRecipeTypeKey("infinityexpansion", "infinity_workbench"));
        assertFalse(PlannerAddonCompat.isNonCraftableRecipeTypeKey("infinityexpansion", "singularity_constructor"));
    }

    @Test
    void filtersDummyInstructionPlaceholdersWithoutFalsePositivesOnRealPaperOrBook() {
        assertTrue(PlannerAddonCompat.isDummyInstructionItem(Material.BARRIER, null, false));
        assertTrue(PlannerAddonCompat.isDummyInstructionItem(Material.PAPER, "How to obtain this item", false));
        assertTrue(PlannerAddonCompat.isDummyInstructionItem(Material.GRAY_STAINED_GLASS_PANE, "合成說明與提示", false));

        // 真正的原版紙張／書本（無自訂說明名稱）與 Slimefun 物品絕不可誤過濾
        assertFalse(PlannerAddonCompat.isDummyInstructionItem(Material.PAPER, null, false));
        assertFalse(PlannerAddonCompat.isDummyInstructionItem(Material.BOOK, "", false));
        assertFalse(PlannerAddonCompat.isDummyInstructionItem(Material.PAPER, "魔法卷軸", true));
    }

    @Test
    void appliesInfinitySingularityRealCostOverrideCleanly() {
        Map<MaterialKey, Long> merged = new LinkedHashMap<>();
        MaterialKey iron = MaterialKey.vanilla(Material.IRON_INGOT);
        merged.put(iron, 1L);

        PlannerAddonCompat.applySingularityOverride(merged, 1000);
        assertEquals(1000L, merged.get(iron));

        // 多原料正常配方不受覆寫影響
        merged.put(MaterialKey.vanilla(Material.GOLD_INGOT), 2L);
        PlannerAddonCompat.applySingularityOverride(merged, 5000);
        assertEquals(1000L, merged.get(iron));
        assertEquals(2L, merged.get(MaterialKey.vanilla(Material.GOLD_INGOT)));
    }

    @Test
    void deductsEquivalentVanillaAndSlimefunStockWithoutDoubleCounting() {
        MaterialKey vanillaCopper = MaterialKey.vanilla(Material.COPPER_INGOT);
        MaterialKey sfCopper = MaterialKey.slimefun("COPPER_INGOT");

        Map<MaterialKey, Long> stock = new HashMap<>();
        stock.put(vanillaCopper, 64L);

        var eqResolver = (java.util.function.Function<MaterialKey, List<MaterialKey>>) k -> {
            if (k.equals(vanillaCopper) || k.equals(sfCopper)) {
                return List.of(vanillaCopper, sfCopper);
            }
            return List.of();
        };

        // 第一筆需求：32 個黏液銅錠 -> 從原版銅錠扣除 32，剩餘 32
        long used1 = PlannerAddonCompat.deductAvailableWithEquivalence(sfCopper, 32L, stock, eqResolver);
        assertEquals(32L, used1);
        assertEquals(32L, stock.get(vanillaCopper));

        // 第二筆需求：40 個原版銅錠 -> 僅剩 32 可扣（絕不重複計算同一批銅錠！）
        long used2 = PlannerAddonCompat.deductAvailableWithEquivalence(vanillaCopper, 40L, stock, eqResolver);
        assertEquals(32L, used2);
        assertEquals(0L, stock.get(vanillaCopper));
    }
}
