package com.kubryan.sfutilitybridge.furniture;

import java.util.Locale;

/**
 * 傢俱系統五大主題分類（純資料，無 Paper Registry 靜態依賴）。
 */
public enum FurnitureCategory {
    LIVING_ROOM("living_room", "客廳", "RED_WOOL", "&6&l客廳傢俱", "扶手椅、沙發、茶几、壁爐與地毯"),
    DINING("dining", "餐廳", "OAK_STAIRS", "&e&l餐廳傢俱", "餐椅、長條餐桌、吧台椅與展示置物架"),
    STUDY_LEISURE("study_leisure", "書房與娛樂", "BOOKSHELF", "&b&l書房與娛樂", "書桌、高背椅、落地鐘、留聲機與壁掛架"),
    LIGHTING("lighting", "照明", "LANTERN", "&d&l室內照明", "檯燈、落地燈、壁燈與水晶吊燈"),
    GARDEN("garden", "庭院與綠植", "FLOWER_POT", "&a&l庭院與綠植", "庭園長椅、野餐桌、大花盆與石燈籠");

    private final String id;
    private final String plainName;
    private final String iconMaterialName;
    private final String coloredTitle;
    private final String description;

    FurnitureCategory(String id, String plainName, String iconMaterialName, String coloredTitle, String description) {
        this.id = id;
        this.plainName = plainName;
        this.iconMaterialName = iconMaterialName;
        this.coloredTitle = coloredTitle;
        this.description = description;
    }

    public String id() {
        return id;
    }

    public String plainName() {
        return plainName;
    }

    public String iconMaterialName() {
        return iconMaterialName;
    }

    public String coloredTitle() {
        return coloredTitle;
    }

    public String description() {
        return description;
    }

    public static FurnitureCategory parseOrDefault(String raw, FurnitureCategory fallback) {
        if (raw == null || raw.isBlank()) {
            return fallback;
        }
        String norm = raw.trim().toLowerCase(Locale.ROOT);
        for (FurnitureCategory value : values()) {
            if (value.id.equals(norm) || value.name().equalsIgnoreCase(norm)) {
                return value;
            }
        }
        return fallback;
    }
}
