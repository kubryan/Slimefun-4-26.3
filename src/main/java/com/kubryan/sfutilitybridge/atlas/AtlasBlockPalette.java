package com.kubryan.sfutilitybridge.atlas;

import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Dynmap 風格高清方塊色彩調色盤、生態域草木染色、水深漸層與西北光照坡度陰影（100% 純邏輯，零 Paper Registry 依賴）。
 */
public final class AtlasBlockPalette {

    private AtlasBlockPalette() {
    }

    private static final Map<String, Integer> EXACT_COLORS = buildExactColors();

    /**
     * 判斷方塊在俯視渲染時是否應視為「完全透明／忽略不遮擋下方方塊」（空氣、玻璃片、細植被、火把等）。
     */
    public static boolean isTransparentForTopDown(@Nullable String materialName) {
        if (materialName == null || materialName.isBlank()) {
            return true;
        }
        String u = materialName.trim().toUpperCase(Locale.ROOT);
        return switch (u) {
            case "AIR", "CAVE_AIR", "VOID_AIR", "LIGHT", "BARRIER", "STRUCTURE_VOID",
                 "SHORT_GRASS", "TALL_GRASS", "FERN", "LARGE_FERN", "DEAD_BUSH",
                 "VINE", "GLOW_LICHEN", "HANGING_ROOTS", "TRIPWIRE", "STRING",
                 "TORCH", "WALL_TORCH", "SOUL_TORCH", "SOUL_WALL_TORCH",
                 "REDSTONE_TORCH", "REDSTONE_WALL_TORCH", "REDSTONE_WIRE",
                 "RAIL", "POWERED_RAIL", "DETECTOR_RAIL", "ACTIVATOR_RAIL",
                 "COBWEB", "LADDER", "LEVER", "SNOW", "PINK_PETALS", "LEAF_LITTER",
                 "WILDFLOWERS", "BUSH", "FIREFLY_BUSH", "SHORT_DRY_GRASS", "TALL_DRY_GRASS",
                 "DANDELION", "POPPY", "BLUE_ORCHID", "ALLIUM", "AZURE_BLUET",
                 "OXEYE_DAISY", "CORNFLOWER", "LILY_OF_THE_VALLEY", "WITHER_ROSE",
                 "BROWN_MUSHROOM", "RED_MUSHROOM", "CRIMSON_ROOTS", "WARPED_ROOTS", "NETHER_SPROUTS" -> true;
            default -> u.endsWith("_BUTTON")
                    || u.endsWith("_PRESSURE_PLATE")
                    || u.endsWith("_SIGN")
                    || u.endsWith("_HANGING_SIGN")
                    || u.endsWith("_BANNER")
                    || u.endsWith("_WALL_BANNER")
                    || u.endsWith("_SAPLING")
                    || u.endsWith("_TULIP")
                    || u.endsWith("_GLASS_PANE");
        };
    }

    public static boolean isWaterMaterial(@Nullable String materialName) {
        if (materialName == null) return false;
        String u = materialName.trim().toUpperCase(Locale.ROOT);
        return u.equals("WATER") || u.equals("BUBBLE_COLUMN")
                || u.equals("KELP") || u.equals("KELP_PLANT")
                || u.equals("SEAGRASS") || u.equals("TALL_SEAGRASS");
    }

    /**
     * 取得指定方塊在指定生態域下的基礎 RGB 色彩（0xRRGGBB）。
     */
    public static int resolveSurfaceRgb(@Nullable String materialName, @Nullable String biomeKey) {
        if (materialName == null || materialName.isBlank()) {
            return 0x7A7A7A;
        }
        String u = materialName.trim().toUpperCase(Locale.ROOT);
        String b = LivingAtlasPolicy.normalizeBiomeKey(biomeKey);

        // 草地與樹葉套用生態域特色染色（讓草原、櫻花林、紅樹林、沼澤、雪林、蒼白花園一眼分明）
        if (u.equals("GRASS_BLOCK")) {
            return biomeGrassColor(b);
        }
        if (u.equals("CHERRY_LEAVES")) {
            return 0xE7A4BE;
        }
        if (u.equals("AZALEA_LEAVES") || u.equals("FLOWERING_AZALEA_LEAVES")) {
            return u.startsWith("FLOWERING") ? 0x9479A8 : 0x5D823A;
        }
        if (u.equals("PALE_OAK_LEAVES")) {
            return 0x7A837C;
        }
        if (u.equals("SPRUCE_LEAVES")) {
            return 0x4A6B4A;
        }
        if (u.equals("BIRCH_LEAVES")) {
            return 0x6D9448;
        }
        if (u.equals("MANGROVE_LEAVES")) {
            return 0x5D7B3B;
        }
        if (u.endsWith("_LEAVES")) {
            return biomeFoliageColor(b);
        }

        Integer exact = EXACT_COLORS.get(u);
        if (exact != null) {
            return exact;
        }

        // 依材質字尾／家族自動歸類，涵蓋所有階梯、半磚、牆、柵欄、屋瓦、木頭、銅塊、混凝土、陶瓦與羊毛
        if (u.contains("COPPER")) {
            if (u.contains("OXIDIZED")) return 0x4FA087;
            if (u.contains("WEATHERED")) return 0x649E7A;
            if (u.contains("EXPOSED")) return 0xA27D66;
            return 0xC26D4C;
        }
        if (u.contains("PRISMARINE")) return u.contains("DARK") ? 0x335B4B : 0x63A096;
        if (u.contains("DEEPSLATE")) return 0x515157;
        if (u.contains("BLACKSTONE")) return 0x2E2930;
        if (u.contains("BASALT")) return 0x535157;
        if (u.contains("TUFF")) return 0x6D6E67;
        if (u.contains("ANDESITE")) return 0x868786;
        if (u.contains("DIORITE")) return 0xC4C4C4;
        if (u.contains("GRANITE")) return 0x9B6E5B;
        if (u.contains("CALCITE")) return 0xDFE0DC;
        if (u.contains("QUARTZ")) return 0xE7E2D8;
        if (u.contains("RED_SANDSTONE")) return 0xB45E2B;
        if (u.contains("SANDSTONE")) return 0xD9CB99;
        if (u.contains("NETHER_BRICK")) return u.contains("RED") ? 0x4A1D21 : 0x311B20;
        if (u.contains("MUD_BRICK")) return 0x896852;
        if (u.contains("END_STONE")) return 0xDBDF9E;
        if (u.contains("PURPUR")) return 0xA87AA8;
        if (u.contains("STONE") || u.contains("COBBLESTONE")) return 0x7E7E7E;
        if (u.contains("BRICK")) return 0x9A5948;

        // 11 種木頭色系
        if (u.contains("CHERRY_")) return 0xDCA3AE;
        if (u.contains("PALE_OAK")) return 0xD5CFC5;
        if (u.contains("DARK_OAK")) return 0x4B321C;
        if (u.contains("SPRUCE")) return 0x735535;
        if (u.contains("BIRCH")) return 0xC8B986;
        if (u.contains("JUNGLE")) return 0xA67855;
        if (u.contains("ACACIA")) return 0xAE5D36;
        if (u.contains("MANGROVE")) return 0x7B3832;
        if (u.contains("BAMBOO")) return 0xC2AD52;
        if (u.contains("CRIMSON")) return 0x73314B;
        if (u.contains("WARPED")) return 0x2F7B75;
        if (u.contains("OAK")) return 0xA68652;

        // 16 色染材（羊毛、混凝土、陶瓦、地毯、玻璃、界伏盒、床）
        Integer dyed = resolveDyedColor(u);
        if (dyed != null) {
            if (u.contains("TERRACOTTA")) {
                return blendRgb(dyed, 0x965E46, 0.45);
            }
            return dyed;
        }

        if (u.contains("ICE")) return u.contains("BLUE") ? 0x75A8F6 : 0x96BDF8;
        if (u.contains("SNOW")) return 0xEFF6F7;
        if (u.contains("AMETHYST")) return 0x8F65C4;
        if (u.contains("SCULK")) return 0x0E2832;
        if (u.contains("GLASS")) return 0xC8E0E8;
        if (u.contains("ORE")) return 0x74767A;
        if (u.contains("IRON")) return 0xD2D2D2;
        if (u.contains("GOLD")) return 0xE7C542;
        if (u.contains("DIAMOND")) return 0x5AD6CE;
        if (u.contains("EMERALD")) return 0x3BC46B;

        return 0x857D73;
    }

    /**
     * 依水深（方塊數）與生態域計算 Dynmap 風格水體色彩（淺灘青綠 -> 深海湛藍）。
     */
    public static int resolveWaterRgb(int depth, @Nullable String biomeKey) {
        String b = LivingAtlasPolicy.normalizeBiomeKey(biomeKey);
        int shallow;
        int deep;
        if (b.contains("warm_ocean")) {
            shallow = 0x45C4C9;
            deep = 0x217294;
        } else if (b.contains("lukewarm_ocean")) {
            shallow = 0x3FAAC4;
            deep = 0x1E5E8A;
        } else if (b.contains("swamp")) {
            shallow = 0x58765B;
            deep = 0x384E3C;
        } else if (b.contains("cold_ocean") || b.contains("frozen")) {
            shallow = 0x3A6E9E;
            deep = 0x1D3962;
        } else {
            shallow = 0x408AC4;
            deep = 0x1E467A;
        }
        double t = Math.min(1.0, Math.max(0.0, (depth - 1) / 14.0));
        return blendRgb(shallow, deep, t);
    }

    /**
     * 套用西北光照立體坡度陰影（Hillshade）：
     * 西側或北側較低（面向左上光源）→ 提亮；較高（背光陰影）→ 壓暗，產生銳利山脈與建築立體感。
     */
    public static int applyHillshade(int rgb, int deltaWest, int deltaNorth) {
        int slope = Math.max(-4, Math.min(4, deltaWest + deltaNorth));
        double factor;
        if (slope > 0) {
            factor = 1.0 + slope * 0.045; // 最多 +18%
        } else if (slope < 0) {
            factor = 1.0 + slope * 0.055; // 最多 -22%
        } else {
            return rgb;
        }
        int r = clampByte((int) Math.round(((rgb >> 16) & 0xFF) * factor));
        int g = clampByte((int) Math.round(((rgb >> 8) & 0xFF) * factor));
        int b = clampByte((int) Math.round((rgb & 0xFF) * factor));
        return (r << 16) | (g << 8) | b;
    }

    public static int blendRgb(int rgbA, int rgbB, double t) {
        double k = Math.max(0.0, Math.min(1.0, t));
        int r = clampByte((int) Math.round(((rgbA >> 16) & 0xFF) * (1.0 - k) + ((rgbB >> 16) & 0xFF) * k));
        int g = clampByte((int) Math.round(((rgbA >> 8) & 0xFF) * (1.0 - k) + ((rgbB >> 8) & 0xFF) * k));
        int b = clampByte((int) Math.round((rgbA & 0xFF) * (1.0 - k) + (rgbB & 0xFF) * k));
        return (r << 16) | (g << 8) | b;
    }

    private static int biomeGrassColor(String b) {
        if (b.contains("cherry")) return 0x8AC76A;
        if (b.contains("swamp")) return 0x627345;
        if (b.contains("pale_garden")) return 0x7A8478;
        if (b.contains("dark_forest")) return 0x54783A;
        if (b.contains("savanna") || b.contains("desert")) return 0xAEAE55;
        if (b.contains("badlands")) return 0x97864D;
        if (b.contains("jungle")) return 0x58B43C;
        if (b.contains("taiga") || b.contains("snowy") || b.contains("grove") || b.contains("frozen") || b.contains("ice")) return 0x779D78;
        if (b.contains("meadow")) return 0x77B86A;
        if (b.contains("mushroom")) return 0x62B64A;
        return 0x7DB054;
    }

    private static int biomeFoliageColor(String b) {
        if (b.contains("swamp")) return 0x4E6134;
        if (b.contains("pale_garden")) return 0x747E74;
        if (b.contains("savanna") || b.contains("desert")) return 0x92943C;
        if (b.contains("badlands")) return 0x88763C;
        if (b.contains("jungle")) return 0x3D9E28;
        if (b.contains("dark_forest")) return 0x42662B;
        if (b.contains("taiga") || b.contains("snowy")) return 0x567B52;
        return 0x5A8D3A;
    }

    private static @Nullable Integer resolveDyedColor(String u) {
        if (u.startsWith("LIGHT_BLUE_")) return 0x5FA8DC;
        if (u.startsWith("LIGHT_GRAY_")) return 0x9B9B96;
        if (u.startsWith("WHITE_")) return 0xE6E8E8;
        if (u.startsWith("ORANGE_")) return 0xE47B2B;
        if (u.startsWith("MAGENTA_")) return 0xBD4BB6;
        if (u.startsWith("YELLOW_")) return 0xE8C83E;
        if (u.startsWith("LIME_")) return 0x77BE2A;
        if (u.startsWith("PINK_")) return 0xE08BA8;
        if (u.startsWith("GRAY_")) return 0x4A4E52;
        if (u.startsWith("CYAN_")) return 0x268996;
        if (u.startsWith("PURPLE_")) return 0x7F39AE;
        if (u.startsWith("BLUE_")) return 0x374CA6;
        if (u.startsWith("BROWN_")) return 0x7A4F2E;
        if (u.startsWith("GREEN_")) return 0x546E2A;
        if (u.startsWith("RED_")) return 0xAD322C;
        if (u.startsWith("BLACK_")) return 0x242327;
        return null;
    }

    private static int clampByte(int v) {
        return Math.max(0, Math.min(255, v));
    }

    private static Map<String, Integer> buildExactColors() {
        Map<String, Integer> m = new HashMap<>();
        m.put("DIRT", 0x8B6342);
        m.put("COARSE_DIRT", 0x7D583B);
        m.put("ROOTED_DIRT", 0x8E6749);
        m.put("PODZOL", 0x6D4A28);
        m.put("MYCELIUM", 0x7C6B73);
        m.put("DIRT_PATH", 0xB09356);
        m.put("FARMLAND", 0x6B4729);
        m.put("MUD", 0x3D3A3E);
        m.put("PACKED_MUD", 0x8E6B4F);
        m.put("CLAY", 0x9EA4B0);
        m.put("SAND", 0xDED39E);
        m.put("SUSPICIOUS_SAND", 0xD8CD98);
        m.put("RED_SAND", 0xBE6527);
        m.put("GRAVEL", 0x878380);
        m.put("MOSS_BLOCK", 0x5A7B2E);
        m.put("MOSS_CARPET", 0x5A7B2E);
        m.put("PALE_MOSS_BLOCK", 0x78827A);
        m.put("TERRACOTTA", 0x9A5E45);
        m.put("SNOW_BLOCK", 0xEFF6F7);
        m.put("POWDER_SNOW", 0xF1F7F8);
        m.put("LAVA", 0xE6641A);
        m.put("MAGMA_BLOCK", 0x9E431B);
        m.put("OBSIDIAN", 0x1D1628);
        m.put("CRYING_OBSIDIAN", 0x351B54);
        m.put("BEDROCK", 0x4A4A4A);
        m.put("NETHERRACK", 0x6B2D2D);
        m.put("CRIMSON_NYLIUM", 0x8A2A32);
        m.put("WARPED_NYLIUM", 0x2B7C74);
        m.put("SOUL_SAND", 0x564234);
        m.put("SOUL_SOIL", 0x4D3B2E);
        m.put("GLOWSTONE", 0xDDBB6C);
        m.put("SHROOMLIGHT", 0xEB9E4C);
        m.put("NETHER_WART_BLOCK", 0x7B1218);
        m.put("WARPED_WART_BLOCK", 0x1D7B7B);
        m.put("WHEAT", 0xC9A93D);
        m.put("CARROTS", 0x4C8C2A);
        m.put("POTATOES", 0x52942F);
        m.put("BEETROOTS", 0x688C34);
        m.put("SUGAR_CANE", 0x89C462);
        m.put("BAMBOO", 0x6A9E34);
        m.put("CACTUS", 0x507C2D);
        m.put("PUMPKIN", 0xC97622);
        m.put("MELON", 0x7EA42B);
        m.put("HAY_BLOCK", 0xC2A334);
        m.put("SLIME_BLOCK", 0x7BC45A);
        m.put("HONEY_BLOCK", 0xE6A435);
        m.put("DRIPSTONE_BLOCK", 0x846D5C);
        m.put("SEA_LANTERN", 0xB8DEDB);
        m.put("CHEST", 0xA87634);
        m.put("BARREL", 0x846038);
        m.put("CAMPFIRE", 0x9C6332);
        return m;
    }
}
