package com.kubryan.sfutilitybridge.furniture;

import java.util.Locale;

/**
 * 支援的 16 種原版染料配色變體（供布料、燈罩、玻璃、陶土與花盆配色切換）。
 */
public enum FurnitureDyeColor {
    WHITE("white", "純白", "WHITE_DYE", "WHITE_WOOL", "WHITE_CARPET", "WHITE_STAINED_GLASS", "WHITE_TERRACOTTA"),
    LIGHT_GRAY("light_gray", "淺灰", "LIGHT_GRAY_DYE", "LIGHT_GRAY_WOOL", "LIGHT_GRAY_CARPET", "LIGHT_GRAY_STAINED_GLASS", "LIGHT_GRAY_TERRACOTTA"),
    GRAY("gray", "深灰", "GRAY_DYE", "GRAY_WOOL", "GRAY_CARPET", "GRAY_STAINED_GLASS", "GRAY_TERRACOTTA"),
    BLACK("black", "炭黑", "BLACK_DYE", "BLACK_WOOL", "BLACK_CARPET", "BLACK_STAINED_GLASS", "BLACK_TERRACOTTA"),
    BROWN("brown", "胡桃棕", "BROWN_DYE", "BROWN_WOOL", "BROWN_CARPET", "BROWN_STAINED_GLASS", "BROWN_TERRACOTTA"),
    RED("red", "緋紅", "RED_DYE", "RED_WOOL", "RED_CARPET", "RED_STAINED_GLASS", "RED_TERRACOTTA"),
    ORANGE("orange", "暖橘", "ORANGE_DYE", "ORANGE_WOOL", "ORANGE_CARPET", "ORANGE_STAINED_GLASS", "ORANGE_TERRACOTTA"),
    YELLOW("yellow", "鵝黃", "YELLOW_DYE", "YELLOW_WOOL", "YELLOW_CARPET", "YELLOW_STAINED_GLASS", "YELLOW_TERRACOTTA"),
    LIME("lime", "嫩綠", "LIME_DYE", "LIME_WOOL", "LIME_CARPET", "LIME_STAINED_GLASS", "LIME_TERRACOTTA"),
    GREEN("green", "森綠", "GREEN_DYE", "GREEN_WOOL", "GREEN_CARPET", "GREEN_STAINED_GLASS", "GREEN_TERRACOTTA"),
    CYAN("cyan", "青藍", "CYAN_DYE", "CYAN_WOOL", "CYAN_CARPET", "CYAN_STAINED_GLASS", "CYAN_TERRACOTTA"),
    LIGHT_BLUE("light_blue", "天藍", "LIGHT_BLUE_DYE", "LIGHT_BLUE_WOOL", "LIGHT_BLUE_CARPET", "LIGHT_BLUE_STAINED_GLASS", "LIGHT_BLUE_TERRACOTTA"),
    BLUE("blue", "深藍", "BLUE_DYE", "BLUE_WOOL", "BLUE_CARPET", "BLUE_STAINED_GLASS", "BLUE_TERRACOTTA"),
    PURPLE("purple", "典雅紫", "PURPLE_DYE", "PURPLE_WOOL", "PURPLE_CARPET", "PURPLE_STAINED_GLASS", "PURPLE_TERRACOTTA"),
    MAGENTA("magenta", "洋紅", "MAGENTA_DYE", "MAGENTA_WOOL", "MAGENTA_CARPET", "MAGENTA_STAINED_GLASS", "MAGENTA_TERRACOTTA"),
    PINK("pink", "櫻粉", "PINK_DYE", "PINK_WOOL", "PINK_CARPET", "PINK_STAINED_GLASS", "PINK_TERRACOTTA");

    private final String id;
    private final String displayName;
    private final String dyeMaterial;
    private final String woolMaterial;
    private final String carpetMaterial;
    private final String glassMaterial;
    private final String terracottaMaterial;

    FurnitureDyeColor(
            String id,
            String displayName,
            String dyeMaterial,
            String woolMaterial,
            String carpetMaterial,
            String glassMaterial,
            String terracottaMaterial
    ) {
        this.id = id;
        this.displayName = displayName;
        this.dyeMaterial = dyeMaterial;
        this.woolMaterial = woolMaterial;
        this.carpetMaterial = carpetMaterial;
        this.glassMaterial = glassMaterial;
        this.terracottaMaterial = terracottaMaterial;
    }

    public String id() {
        return id;
    }

    public String displayName() {
        return displayName;
    }

    public String dyeMaterial() {
        return dyeMaterial;
    }

    public String woolMaterial() {
        return woolMaterial;
    }

    public String carpetMaterial() {
        return carpetMaterial;
    }

    public String glassMaterial() {
        return glassMaterial;
    }

    public String terracottaMaterial() {
        return terracottaMaterial;
    }

    public static FurnitureDyeColor parseOrDefault(String raw, FurnitureDyeColor fallback) {
        if (raw == null || raw.isBlank()) {
            return fallback;
        }
        String norm = raw.trim().toLowerCase(Locale.ROOT);
        for (FurnitureDyeColor value : values()) {
            if (value.id.equals(norm) || value.name().equalsIgnoreCase(norm)) {
                return value;
            }
        }
        return fallback;
    }
}
