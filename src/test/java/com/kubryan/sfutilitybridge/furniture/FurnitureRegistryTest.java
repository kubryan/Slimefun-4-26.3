package com.kubryan.sfutilitybridge.furniture;

import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class FurnitureRegistryTest {

    @Test
    void builtinCatalogContains22UniquePiecesAcrossAllFiveCategories() {
        FurnitureRegistry reg = new FurnitureRegistry();
        assertNotNull(reg.workbenchDefinition());
        assertTrue(reg.workbenchDefinition().workbench());

        List<FurnitureDefinition> catalog = reg.catalogDefinitions();
        assertEquals(23, catalog.size(), "內建精選目錄應為 23 件（含胡桃木棋盤桌）");

        FurnitureDefinition boardTable = reg.getById(FurnitureBuiltinDefinitions.BOARD_GAME_TABLE_ID);
        assertNotNull(boardTable);
        assertTrue(boardTable.boardGameTable());
        assertEquals(4, boardTable.footprintCells().size(), "胡桃木棋盤桌應為 2x2 四格佔位");
        assertEquals(FurnitureWoodType.DARK_OAK, boardTable.defaultWood());

        Set<String> ids = new HashSet<>();
        Set<String> sfIds = new HashSet<>();
        for (FurnitureDefinition def : catalog) {
            assertTrue(ids.add(def.id()), "重複的傢俱 ID: " + def.id());
            assertTrue(sfIds.add(def.slimefunId()), "重複的 Slimefun ID: " + def.slimefunId());
            assertFalse(def.parts().isEmpty(), "內建傢俱不得缺少幾何組件: " + def.id());
            assertFalse(def.recipeIngredients().isEmpty(), "目錄傢俱不得缺少配方: " + def.id());
            assertFalse(def.footprintCells().isEmpty(), "傢俱不得缺少 footprint: " + def.id());
            if (def.placementType().usesLightBlock()) {
                assertNotNull(def.lightCellOffset(), "發光佔位類型須定義 lightCellOffset: " + def.id());
                assertTrue(def.lightLevel() > 0 && def.lightLevel() <= 15, "亮度範圍應為 1..15: " + def.id());
            }
        }

        // 五大分類皆有完整收錄
        assertEquals(6, reg.catalogByCategory(FurnitureCategory.LIVING_ROOM).size());
        assertEquals(4, reg.catalogByCategory(FurnitureCategory.DINING).size());
        assertEquals(5, reg.catalogByCategory(FurnitureCategory.STUDY_LEISURE).size());
        assertEquals(4, reg.catalogByCategory(FurnitureCategory.LIGHTING).size());
        assertEquals(4, reg.catalogByCategory(FurnitureCategory.GARDEN).size());
    }

    @Test
    void yamlModelOverrideAndCustomFurnitureWorkCorrectly() {
        YamlConfiguration cfg = new YamlConfiguration();
        cfg.set("furniture.model-overrides.armchair.item-model", "sfutilitybridge:furniture/armchair_3d");
        cfg.set("furniture.model-overrides.armchair.scale", 1.25);
        cfg.set("furniture.custom-furniture.oak_stool.name", "圓木矮凳");
        cfg.set("furniture.custom-furniture.oak_stool.category", "living_room");
        cfg.set("furniture.custom-furniture.oak_stool.icon", "OAK_SLAB");
        cfg.set("furniture.custom-furniture.oak_stool.placement", "SOLID_BARRIER");
        cfg.set("furniture.custom-furniture.oak_stool.supports-wood", true);

        FurnitureRegistry reg = new FurnitureRegistry();
        reg.reloadFromSection(cfg.getConfigurationSection("furniture"));

        FurnitureDefinition armchair = reg.getById("armchair");
        assertNotNull(armchair);
        assertTrue(armchair.hasCustomItemModel());
        assertEquals("sfutilitybridge:furniture/armchair_3d", armchair.itemModelOverride());
        assertEquals(1.25f, armchair.itemModelScale(), 1e-4f);

        FurnitureDefinition stool = reg.getById("oak_stool");
        assertNotNull(stool);
        assertEquals("SFU_FURN_CUSTOM_OAK_STOOL", stool.slimefunId());
        assertEquals("圓木矮凳", stool.displayName());
        assertEquals(24, reg.catalogDefinitions().size());
    }
}
