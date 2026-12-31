package com.kubryan.sfutilitybridge.furniture;

import java.util.Locale;

/**
 * 支援的 11 種原版木種變體（純字串材質鍵值，供渲染替換與「耗 1 木板切換木種」驗證）。
 */
public enum FurnitureWoodType {
    OAK("oak", "橡木", "OAK_PLANKS", "STRIPPED_OAK_LOG", "OAK_SLAB", "OAK_TRAPDOOR", "OAK_FENCE"),
    SPRUCE("spruce", "雲杉木", "SPRUCE_PLANKS", "STRIPPED_SPRUCE_LOG", "SPRUCE_SLAB", "SPRUCE_TRAPDOOR", "SPRUCE_FENCE"),
    BIRCH("birch", "白樺木", "BIRCH_PLANKS", "STRIPPED_BIRCH_LOG", "BIRCH_SLAB", "BIRCH_TRAPDOOR", "BIRCH_FENCE"),
    JUNGLE("jungle", "叢林木", "JUNGLE_PLANKS", "STRIPPED_JUNGLE_LOG", "JUNGLE_SLAB", "JUNGLE_TRAPDOOR", "JUNGLE_FENCE"),
    ACACIA("acacia", "相思木", "ACACIA_PLANKS", "STRIPPED_ACACIA_LOG", "ACACIA_SLAB", "ACACIA_TRAPDOOR", "ACACIA_FENCE"),
    DARK_OAK("dark_oak", "黑橡木", "DARK_OAK_PLANKS", "STRIPPED_DARK_OAK_LOG", "DARK_OAK_SLAB", "DARK_OAK_TRAPDOOR", "DARK_OAK_FENCE"),
    MANGROVE("mangrove", "紅樹林木", "MANGROVE_PLANKS", "STRIPPED_MANGROVE_LOG", "MANGROVE_SLAB", "MANGROVE_TRAPDOOR", "MANGROVE_FENCE"),
    CHERRY("cherry", "櫻花木", "CHERRY_PLANKS", "STRIPPED_CHERRY_LOG", "CHERRY_SLAB", "CHERRY_TRAPDOOR", "CHERRY_FENCE"),
    BAMBOO("bamboo", "竹材", "BAMBOO_PLANKS", "STRIPPED_BAMBOO_BLOCK", "BAMBOO_SLAB", "BAMBOO_TRAPDOOR", "BAMBOO_FENCE"),
    CRIMSON("crimson", "緋紅蕈木", "CRIMSON_PLANKS", "STRIPPED_CRIMSON_STEM", "CRIMSON_SLAB", "CRIMSON_TRAPDOOR", "CRIMSON_FENCE"),
    WARPED("warped", "扭曲蕈木", "WARPED_PLANKS", "STRIPPED_WARPED_STEM", "WARPED_SLAB", "WARPED_TRAPDOOR", "WARPED_FENCE");

    private final String id;
    private final String displayName;
    private final String planksMaterial;
    private final String logMaterial;
    private final String slabMaterial;
    private final String trapdoorMaterial;
    private final String fenceMaterial;

    FurnitureWoodType(
            String id,
            String displayName,
            String planksMaterial,
            String logMaterial,
            String slabMaterial,
            String trapdoorMaterial,
            String fenceMaterial
    ) {
        this.id = id;
        this.displayName = displayName;
        this.planksMaterial = planksMaterial;
        this.logMaterial = logMaterial;
        this.slabMaterial = slabMaterial;
        this.trapdoorMaterial = trapdoorMaterial;
        this.fenceMaterial = fenceMaterial;
    }

    public String id() {
        return id;
    }

    public String displayName() {
        return displayName;
    }

    public String planksMaterial() {
        return planksMaterial;
    }

    public String logMaterial() {
        return logMaterial;
    }

    public String slabMaterial() {
        return slabMaterial;
    }

    public String trapdoorMaterial() {
        return trapdoorMaterial;
    }

    public String fenceMaterial() {
        return fenceMaterial;
    }

    public static FurnitureWoodType parseOrDefault(String raw, FurnitureWoodType fallback) {
        if (raw == null || raw.isBlank()) {
            return fallback;
        }
        String norm = raw.trim().toLowerCase(Locale.ROOT);
        for (FurnitureWoodType value : values()) {
            if (value.id.equals(norm) || value.name().equalsIgnoreCase(norm)) {
                return value;
            }
        }
        return fallback;
    }
}
