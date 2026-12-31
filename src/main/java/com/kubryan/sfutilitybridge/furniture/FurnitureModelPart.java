package com.kubryan.sfutilitybridge.furniture;

import java.util.Locale;

/**
 * 複合 Display Entity 傢俱模型的單一組件藍圖（純資料，與 Bukkit Registry 解耦）。
 * <p>
 * 座標基準：以傢俱主格中心底部 {@code (0, 0, 0)} 為原點，{@code +Y} 朝上、{@code +Z} 為預設正面（yaw = 0）。
 * 對於 {@link PartKind#BLOCK}，系統會自動把縮放後盒體以中心對齊至 {@code (tx, ty, tz)}，撰寫藍圖更直覺。
 */
public record FurnitureModelPart(
        PartKind kind,
        MaterialRole role,
        String fixedMaterial,
        String itemModelKey,
        float tx,
        float ty,
        float tz,
        float sx,
        float sy,
        float sz,
        float rxDeg,
        float ryDeg,
        float rzDeg,
        boolean brightWhenActive,
        boolean onlyWhenActive
) {

    public enum PartKind {
        BLOCK,
        ITEM
    }

    public enum MaterialRole {
        FIXED,
        WOOD_PLANKS,
        WOOD_LOG,
        WOOD_SLAB,
        WOOD_TRAPDOOR,
        WOOD_FENCE,
        DYE_WOOL,
        DYE_CARPET,
        DYE_GLASS,
        DYE_TERRACOTTA,
        LAMP_CORE;

        public static MaterialRole parseOrDefault(String raw, MaterialRole fallback) {
            if (raw == null || raw.isBlank()) {
                return fallback;
            }
            String norm = raw.trim().toUpperCase(Locale.ROOT);
            for (MaterialRole value : values()) {
                if (value.name().equals(norm)) {
                    return value;
                }
            }
            return fallback;
        }
    }

    /** 建立固定方塊材質組件。 */
    public static FurnitureModelPart block(
            String material,
            float tx, float ty, float tz,
            float sx, float sy, float sz
    ) {
        return new FurnitureModelPart(PartKind.BLOCK, MaterialRole.FIXED, material, null, tx, ty, tz, sx, sy, sz, 0f, 0f, 0f, false, false);
    }

    /** 建立固定方塊材質組件（帶局部旋轉）。 */
    public static FurnitureModelPart blockRot(
            String material,
            float tx, float ty, float tz,
            float sx, float sy, float sz,
            float rxDeg, float ryDeg, float rzDeg
    ) {
        return new FurnitureModelPart(PartKind.BLOCK, MaterialRole.FIXED, material, null, tx, ty, tz, sx, sy, sz, rxDeg, ryDeg, rzDeg, false, false);
    }

    /** 建立隨木種或顏色變化的動態方塊組件。 */
    public static FurnitureModelPart dynamic(
            MaterialRole role,
            float tx, float ty, float tz,
            float sx, float sy, float sz
    ) {
        return new FurnitureModelPart(PartKind.BLOCK, role, "OAK_PLANKS", null, tx, ty, tz, sx, sy, sz, 0f, 0f, 0f, false, false);
    }

    /** 建立隨木種或顏色變化的動態方塊組件（帶局部旋轉）。 */
    public static FurnitureModelPart dynamicRot(
            MaterialRole role,
            float tx, float ty, float tz,
            float sx, float sy, float sz,
            float rxDeg, float ryDeg, float rzDeg
    ) {
        return new FurnitureModelPart(PartKind.BLOCK, role, "OAK_PLANKS", null, tx, ty, tz, sx, sy, sz, rxDeg, ryDeg, rzDeg, false, false);
    }

    /** 建立燈芯組件（開啟時切換為發光材質與全亮亮度）。 */
    public static FurnitureModelPart lampCore(
            float tx, float ty, float tz,
            float sx, float sy, float sz
    ) {
        return new FurnitureModelPart(PartKind.BLOCK, MaterialRole.LAMP_CORE, "OCHRE_FROGLIGHT", null, tx, ty, tz, sx, sy, sz, 0f, 0f, 0f, true, false);
    }

    /** 建立僅在開啟（點火／啟動）時顯示的特效方塊組件。 */
    public static FurnitureModelPart activeOnlyBlock(
            String material,
            float tx, float ty, float tz,
            float sx, float sy, float sz
    ) {
        return new FurnitureModelPart(PartKind.BLOCK, MaterialRole.FIXED, material, null, tx, ty, tz, sx, sy, sz, 0f, 0f, 0f, true, true);
    }

    /** 建立固定物品顯示組件（如時鐘、唱片、火把等）。 */
    public static FurnitureModelPart item(
            String material,
            float tx, float ty, float tz,
            float sx, float sy, float sz,
            float rxDeg, float ryDeg, float rzDeg
    ) {
        return new FurnitureModelPart(PartKind.ITEM, MaterialRole.FIXED, material, null, tx, ty, tz, sx, sy, sz, rxDeg, ryDeg, rzDeg, false, false);
    }

    /**
     * 依實例的木種、配色與開關狀態，解析最終原版材質名稱（純字串）。
     */
    public String resolveMaterialName(FurnitureWoodType wood, FurnitureDyeColor dye, boolean active) {
        FurnitureWoodType w = wood != null ? wood : FurnitureWoodType.OAK;
        FurnitureDyeColor d = dye != null ? dye : FurnitureDyeColor.WHITE;
        return switch (role) {
            case FIXED -> fixedMaterial != null && !fixedMaterial.isBlank() ? fixedMaterial : "OAK_PLANKS";
            case WOOD_PLANKS -> w.planksMaterial();
            case WOOD_LOG -> w.logMaterial();
            case WOOD_SLAB -> w.slabMaterial();
            case WOOD_TRAPDOOR -> w.trapdoorMaterial();
            case WOOD_FENCE -> w.fenceMaterial();
            case DYE_WOOL -> d.woolMaterial();
            case DYE_CARPET -> d.carpetMaterial();
            case DYE_GLASS -> d.glassMaterial();
            case DYE_TERRACOTTA -> d.terracottaMaterial();
            case LAMP_CORE -> active
                    ? (fixedMaterial != null && !fixedMaterial.isBlank() ? fixedMaterial : "OCHRE_FROGLIGHT")
                    : d.glassMaterial();
        };
    }
}
