package com.kubryan.sfutilitybridge.furniture;

import java.util.Locale;

/**
 * 傢俱在世界中的分級佔位與點擊承接策略：
 * <ul>
 *     <li>{@link #SOLID_BARRIER}：大型實體傢俱，佔用格放置 {@code BARRIER} 承接碰撞與點擊。</li>
 *     <li>{@link #SOLID_WITH_LIGHT}：高型或發光實體傢俱（如壁爐、落地燈、石燈籠），底座放 {@code BARRIER}、上格或光源格放 {@code LIGHT}。</li>
 *     <li>{@link #LIGHT_ANCHOR}：輕型發光燈具（檯燈、壁燈、吊燈），放 {@code LIGHT} 並搭配隱形小型互動錨點 {@code ArmorStand}。</li>
 *     <li>{@link #NON_SOLID_ANCHOR}：無碰撞裝飾（地毯、壁掛架），不改動實心方塊，搭配隱形小型互動錨點 {@code ArmorStand}。</li>
 * </ul>
 */
public enum FurniturePlacementType {
    SOLID_BARRIER,
    SOLID_WITH_LIGHT,
    LIGHT_ANCHOR,
    NON_SOLID_ANCHOR;

    public boolean usesBarrier() {
        return this == SOLID_BARRIER || this == SOLID_WITH_LIGHT;
    }

    public boolean usesLightBlock() {
        return this == SOLID_WITH_LIGHT || this == LIGHT_ANCHOR;
    }

    public boolean usesEntityAnchor() {
        return this == LIGHT_ANCHOR || this == NON_SOLID_ANCHOR;
    }

    public static FurniturePlacementType parseOrDefault(String raw, FurniturePlacementType fallback) {
        if (raw == null || raw.isBlank()) {
            return fallback;
        }
        String norm = raw.trim().toUpperCase(Locale.ROOT);
        for (FurniturePlacementType value : values()) {
            if (value.name().equals(norm)) {
                return value;
            }
        }
        return fallback;
    }
}
