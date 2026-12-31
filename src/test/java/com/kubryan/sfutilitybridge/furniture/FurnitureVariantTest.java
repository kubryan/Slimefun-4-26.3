package com.kubryan.sfutilitybridge.furniture;

import com.kubryan.sfutilitybridge.furniture.FurnitureModelPart.MaterialRole;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class FurnitureVariantTest {

    @Test
    void woodTypesHaveValidMaterialKeysAndParseRoundTrip() {
        assertEquals(11, FurnitureWoodType.values().length);
        for (FurnitureWoodType w : FurnitureWoodType.values()) {
            assertTrue(w.planksMaterial().endsWith("_PLANKS"));
            assertNotNull(w.logMaterial());
            assertFalse(w.displayName().isBlank());
            assertEquals(w, FurnitureWoodType.parseOrDefault(w.id(), FurnitureWoodType.OAK));
            assertEquals(w, FurnitureWoodType.parseOrDefault(w.name(), FurnitureWoodType.OAK));
        }
        assertEquals(FurnitureWoodType.SPRUCE, FurnitureWoodType.parseOrDefault("invalid", FurnitureWoodType.SPRUCE));
    }

    @Test
    void dyeColorsHaveAllSixteenColorsAndResolveLampCore() {
        assertEquals(16, FurnitureDyeColor.values().length);
        for (FurnitureDyeColor d : FurnitureDyeColor.values()) {
            assertTrue(d.dyeMaterial().endsWith("_DYE"));
            assertTrue(d.woolMaterial().endsWith("_WOOL"));
            assertTrue(d.carpetMaterial().endsWith("_CARPET"));
            assertTrue(d.glassMaterial().endsWith("_STAINED_GLASS"));
            assertTrue(d.terracottaMaterial().endsWith("_TERRACOTTA"));
            assertEquals(d, FurnitureDyeColor.parseOrDefault(d.id(), FurnitureDyeColor.WHITE));
        }

        FurnitureModelPart lampPart = FurnitureModelPart.lampCore(0f, 0.5f, 0f, 0.2f, 0.2f, 0.2f);
        assertEquals("OCHRE_FROGLIGHT", lampPart.resolveMaterialName(FurnitureWoodType.OAK, FurnitureDyeColor.CYAN, true));
        assertEquals("CYAN_STAINED_GLASS", lampPart.resolveMaterialName(FurnitureWoodType.OAK, FurnitureDyeColor.CYAN, false));

        FurnitureModelPart woodPart = FurnitureModelPart.dynamic(MaterialRole.WOOD_PLANKS, 0f, 0.5f, 0f, 1f, 1f, 1f);
        assertEquals("CHERRY_PLANKS", woodPart.resolveMaterialName(FurnitureWoodType.CHERRY, FurnitureDyeColor.PINK, false));
    }
}
