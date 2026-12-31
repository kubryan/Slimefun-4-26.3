package com.kubryan.sfutilitybridge.lightblock;

import java.util.List;
import java.util.Locale;
import java.util.OptionalInt;

/**
 * 生存光源方塊（SFU_LIGHT_BLOCK）純邏輯規則與常數（零 Paper Registry 依賴，可供離線 JUnit 5 單元測試）。
 */
public final class LightBlockPolicy {

    public static final String ITEM_ID = "SFU_LIGHT_BLOCK";

    public static final int MIN_LEVEL = 0;
    public static final int MAX_LEVEL = 15;
    public static final int DEFAULT_LEVEL = 15;
    public static final int CRAFT_OUTPUT_AMOUNT = 4;

    public static final int DEFAULT_VISION_RADIUS = 16;
    public static final int MIN_VISION_RADIUS = 4;
    public static final int MAX_VISION_RADIUS = 32;

    public static final int DEFAULT_VISION_VERTICAL_RADIUS = 12;
    public static final int MIN_VISION_VERTICAL_RADIUS = 4;
    public static final int MAX_VISION_VERTICAL_RADIUS = 24;

    public static final long DEFAULT_VISION_INTERVAL_TICKS = 15L;
    public static final long MIN_VISION_INTERVAL_TICKS = 5L;
    public static final long MAX_VISION_INTERVAL_TICKS = 60L;

    public static final int DEFAULT_MAX_MARKERS_PER_TICK = 256;
    public static final int MIN_MAX_MARKERS_PER_TICK = 32;
    public static final int MAX_MAX_MARKERS_PER_TICK = 1024;

    public static final long DEFAULT_INTERACT_COOLDOWN_MS = 150L;
    public static final double MAX_EDIT_DISTANCE_SQUARED = 8.5D * 8.5D;

    private LightBlockPolicy() {
    }

    public static int clampLevel(int level) {
        return Math.max(MIN_LEVEL, Math.min(MAX_LEVEL, level));
    }

    /**
     * 解析玩家輸入的亮度等級（嚴格限定 0–15 整數）。
     */
    public static OptionalInt parseLevel(String raw) {
        if (raw == null || raw.isBlank()) {
            return OptionalInt.empty();
        }
        String trimmed = raw.trim();
        try {
            int parsed = Integer.parseInt(trimmed);
            if (parsed < MIN_LEVEL || parsed > MAX_LEVEL) {
                return OptionalInt.empty();
            }
            return OptionalInt.of(parsed);
        } catch (NumberFormatException ex) {
            return OptionalInt.empty();
        }
    }

    public static int clampVisionRadius(int radius) {
        return Math.max(MIN_VISION_RADIUS, Math.min(MAX_VISION_RADIUS, radius));
    }

    public static int clampVisionVerticalRadius(int radius) {
        return Math.max(MIN_VISION_VERTICAL_RADIUS, Math.min(MAX_VISION_VERTICAL_RADIUS, radius));
    }

    public static long clampVisionIntervalTicks(long ticks) {
        return Math.max(MIN_VISION_INTERVAL_TICKS, Math.min(MAX_VISION_INTERVAL_TICKS, ticks));
    }

    public static int clampMaxMarkersPerTick(int max) {
        return Math.max(MIN_MAX_MARKERS_PER_TICK, Math.min(MAX_MAX_MARKERS_PER_TICK, max));
    }

    public static long clampInteractCooldownMs(long ms) {
        return Math.max(50L, Math.min(2000L, ms));
    }

    public static String colorCodeForLevel(int level) {
        int clamped = clampLevel(level);
        if (clamped == 0) {
            return "&8";
        }
        if (clamped <= 5) {
            return "&b";
        }
        if (clamped <= 10) {
            return "&e";
        }
        if (clamped <= 14) {
            return "&6";
        }
        return "&e&l";
    }

    /**
     * 基岩版粒子依亮度區分色階的 RGB（供 Particle.DustOptions 使用）。
     */
    public static int[] bedrockRgbForLevel(int level) {
        int clamped = clampLevel(level);
        if (clamped == 0) {
            return new int[]{110, 120, 135};
        }
        if (clamped <= 5) {
            return new int[]{85, 200, 255};
        }
        if (clamped <= 10) {
            return new int[]{255, 190, 60};
        }
        if (clamped <= 14) {
            return new int[]{255, 235, 95};
        }
        return new int[]{255, 255, 210};
    }

    public static String formatDisplayName(int level) {
        int clamped = clampLevel(level);
        return "&e&l光源方塊 &7[亮度 " + colorCodeForLevel(clamped) + clamped + "&7]";
    }

    public static List<String> buildLoreLines(int level) {
        int clamped = clampLevel(level);
        return List.of(
                "&7可於生存模式自由放置的隱形光源方塊（支援水下含水）",
                "&7預設放置亮度：" + colorCodeForLevel(clamped) + clamped + " &8/ 15 &7（不同亮度分開堆疊）",
                "",
                "&e▸ 右鍵方塊面：&f以目前預設亮度放置光源方塊",
                "&e▸ 右鍵空氣：&f開啟選單修改此疊預設亮度（0～15）",
                "&e▸ 點擊已放置光源：&f開啟編輯介面調整亮度或一鍵回收",
                "&e▸ 顯示周圍光源：&f輸入 &b/sfu light &f或透過 /sfu 選單切換",
                "&8※ 回收、被其他方塊覆蓋或遭外力破壞時，統一退還亮度 15 光源方塊"
        );
    }

    /**
     * 判斷某方塊覆蓋事件是否屬於「非光源方塊覆蓋既有光源方塊」，需退還預設光源方塊。
     */
    public static boolean shouldReturnOnOverwrite(String replacedMaterialName, String placedMaterialName) {
        if (replacedMaterialName == null || placedMaterialName == null) {
            return false;
        }
        String replaced = replacedMaterialName.trim().toUpperCase(Locale.ROOT);
        String placed = placedMaterialName.trim().toUpperCase(Locale.ROOT);
        return "LIGHT".equals(replaced)
                && !"LIGHT".equals(placed)
                && !"AIR".equals(placed)
                && !"CAVE_AIR".equals(placed)
                && !"VOID_AIR".equals(placed);
    }

    /**
     * 判斷流動液體是否會破壞（而非含水）光源方塊。
     */
    public static boolean isFluidDestroyerMaterialName(String materialName) {
        if (materialName == null) {
            return false;
        }
        return "LAVA".equalsIgnoreCase(materialName.trim());
    }

    /**
     * 判斷目標格材質名稱是否可作為光源方塊放置位置（空氣、水或其他一般可替換物；排除岩漿與傳送門）。
     */
    public static boolean isAllowedTargetMaterialName(String materialName, boolean replaceable) {
        if (materialName == null || materialName.isBlank()) {
            return false;
        }
        String upper = materialName.trim().toUpperCase(Locale.ROOT);
        if ("AIR".equals(upper) || "CAVE_AIR".equals(upper) || "VOID_AIR".equals(upper) || "WATER".equals(upper)) {
            return true;
        }
        if ("LAVA".equals(upper) || "LIGHT".equals(upper) || "NETHER_PORTAL".equals(upper) || "END_PORTAL".equals(upper)) {
            return false;
        }
        return replaceable;
    }
}
