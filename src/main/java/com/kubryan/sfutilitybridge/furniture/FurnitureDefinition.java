package com.kubryan.sfutilitybridge.furniture;

import java.util.List;

/**
 * 單種傢俱的完整靜態規格定義（不可變資料結構，同時支援內建 22 件套組與 YAML 自訂擴充）。
 */
public record FurnitureDefinition(
        String id,
        String slimefunId,
        String displayName,
        FurnitureCategory category,
        String iconMaterial,
        String description,
        FurniturePlacementType placementType,
        List<GridOffset> footprintCells,
        GridOffset lightCellOffset,
        int lightLevel,
        boolean defaultActive,
        List<LocalVec3> seatOffsets,
        List<DisplaySlotSpec> displaySlots,
        boolean workbench,
        boolean flowerPot,
        boolean fireplace,
        boolean clock,
        boolean musicPlayer,
        boolean boardGameTable,
        boolean supportsWood,
        boolean supportsDye,
        FurnitureWoodType defaultWood,
        FurnitureDyeColor defaultDye,
        List<FurnitureModelPart> parts,
        String itemModelOverride,
        float itemModelScale,
        List<RecipeIngredient> recipeIngredients
) {

    /** 向後相容建構子（既有 22 件非棋盤桌家具預設 boardGameTable = false）。 */
    public FurnitureDefinition(
            String id,
            String slimefunId,
            String displayName,
            FurnitureCategory category,
            String iconMaterial,
            String description,
            FurniturePlacementType placementType,
            List<GridOffset> footprintCells,
            GridOffset lightCellOffset,
            int lightLevel,
            boolean defaultActive,
            List<LocalVec3> seatOffsets,
            List<DisplaySlotSpec> displaySlots,
            boolean workbench,
            boolean flowerPot,
            boolean fireplace,
            boolean clock,
            boolean musicPlayer,
            boolean supportsWood,
            boolean supportsDye,
            FurnitureWoodType defaultWood,
            FurnitureDyeColor defaultDye,
            List<FurnitureModelPart> parts,
            String itemModelOverride,
            float itemModelScale,
            List<RecipeIngredient> recipeIngredients
    ) {
        this(
                id, slimefunId, displayName, category, iconMaterial, description,
                placementType, footprintCells, lightCellOffset, lightLevel, defaultActive,
                seatOffsets, displaySlots, workbench, flowerPot, fireplace, clock, musicPlayer,
                false, supportsWood, supportsDye, defaultWood, defaultDye, parts,
                itemModelOverride, itemModelScale, recipeIngredients
        );
    }

    /** 局部佔位格偏移（基準為 anchor = (0,0,0)）。 */
    public record GridOffset(int dx, int dy, int dz) {
    }

    /** 局部三維座標偏移（單位：格，以 anchor 中心底部為原點）。 */
    public record LocalVec3(float x, float y, float z) {
    }

    /** 展示架／桌面單一展示格定義。 */
    public record DisplaySlotSpec(String label, float x, float y, float z, float scale, boolean defaultFlat) {
    }

    /** 木工台合成配方材料項目（僅原版材料或 Slimefun ID，嚴禁金錢成本）。 */
    public record RecipeIngredient(boolean slimefunItem, String key, String displayLabel, int amount) {
        public static RecipeIngredient vanilla(String materialName, String displayLabel, int amount) {
            return new RecipeIngredient(false, materialName, displayLabel, amount);
        }

        public static RecipeIngredient slimefun(String slimefunId, String displayLabel, int amount) {
            return new RecipeIngredient(true, slimefunId, displayLabel, amount);
        }
    }

    public boolean isLightToggleable() {
        return lightLevel > 0 && !fireplace;
    }

    public boolean isSeat() {
        return seatOffsets != null && !seatOffsets.isEmpty();
    }

    public boolean hasDisplaySlots() {
        return displaySlots != null && !displaySlots.isEmpty();
    }

    public boolean hasCustomItemModel() {
        return itemModelOverride != null && !itemModelOverride.isBlank();
    }

    /** 建立替換資源包 3D item_model 覆蓋後的副本。 */
    public FurnitureDefinition withItemModelOverride(String newItemModel, float scale) {
        return new FurnitureDefinition(
                id, slimefunId, displayName, category, iconMaterial, description,
                placementType, footprintCells, lightCellOffset, lightLevel, defaultActive,
                seatOffsets, displaySlots, workbench, flowerPot, fireplace, clock, musicPlayer,
                boardGameTable, supportsWood, supportsDye, defaultWood, defaultDye, parts,
                newItemModel, scale > 0f ? scale : 1.0f, recipeIngredients
        );
    }
}
