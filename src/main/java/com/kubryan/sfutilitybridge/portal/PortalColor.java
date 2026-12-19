package com.kubryan.sfutilitybridge.portal;

import org.bukkit.Color;
import org.bukkit.Material;

import java.util.Locale;

/**
 * 科技傳送門 16 色自訂門膜列舉（預設 Mekanism 經典青藍色 {@link #CYAN}）。
 */
public enum PortalColor {
    WHITE("白色", Material.WHITE_STAINED_GLASS, Material.WHITE_DYE, 0xF9FFFE),
    ORANGE("橘色", Material.ORANGE_STAINED_GLASS, Material.ORANGE_DYE, 0xF9801D),
    MAGENTA("洋紅", Material.MAGENTA_STAINED_GLASS, Material.MAGENTA_DYE, 0xC74EBD),
    LIGHT_BLUE("淺藍", Material.LIGHT_BLUE_STAINED_GLASS, Material.LIGHT_BLUE_DYE, 0x3AB3DA),
    YELLOW("黃色", Material.YELLOW_STAINED_GLASS, Material.YELLOW_DYE, 0xFED83D),
    LIME("萊姆", Material.LIME_STAINED_GLASS, Material.LIME_DYE, 0x80C71F),
    PINK("粉紅", Material.PINK_STAINED_GLASS, Material.PINK_DYE, 0xF38BAA),
    GRAY("灰色", Material.GRAY_STAINED_GLASS, Material.GRAY_DYE, 0x474F52),
    LIGHT_GRAY("淺灰", Material.LIGHT_GRAY_STAINED_GLASS, Material.LIGHT_GRAY_DYE, 0x9D9D97),
    CYAN("青藍", Material.CYAN_STAINED_GLASS, Material.CYAN_DYE, 0x169C9C),
    PURPLE("紫色", Material.PURPLE_STAINED_GLASS, Material.PURPLE_DYE, 0x8932B8),
    BLUE("藍色", Material.BLUE_STAINED_GLASS, Material.BLUE_DYE, 0x3C44AA),
    BROWN("棕色", Material.BROWN_STAINED_GLASS, Material.BROWN_DYE, 0x835432),
    GREEN("綠色", Material.GREEN_STAINED_GLASS, Material.GREEN_DYE, 0x5E7C16),
    RED("紅色", Material.RED_STAINED_GLASS, Material.RED_DYE, 0xB02E26),
    BLACK("黑色", Material.BLACK_STAINED_GLASS, Material.BLACK_DYE, 0x1D1D21);

    private final String label;
    private final Material stainedGlass;
    private final Material dyeMaterial;
    private final int rgb;

    PortalColor(String label, Material stainedGlass, Material dyeMaterial, int rgb) {
        this.label = label;
        this.stainedGlass = stainedGlass;
        this.dyeMaterial = dyeMaterial;
        this.rgb = rgb;
    }

    public String getLabel() {
        return label;
    }

    public Material getStainedGlass() {
        return stainedGlass;
    }

    public Material getDyeMaterial() {
        return dyeMaterial;
    }

    public int getRgb() {
        return rgb;
    }

    public Color getDustColor() {
        return Color.fromRGB(rgb);
    }

    public static PortalColor fromNameOrDefault(String raw, PortalColor fallback) {
        if (raw == null || raw.isBlank()) {
            return fallback != null ? fallback : CYAN;
        }
        try {
            return valueOf(raw.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            return fallback != null ? fallback : CYAN;
        }
    }
}
