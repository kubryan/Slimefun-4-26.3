package com.kubryan.sfutilitybridge.furniture;

import com.kubryan.sfutilitybridge.furniture.FurnitureDefinition.DisplaySlotSpec;
import com.kubryan.sfutilitybridge.furniture.FurnitureDefinition.GridOffset;
import com.kubryan.sfutilitybridge.furniture.FurnitureDefinition.LocalVec3;
import com.kubryan.sfutilitybridge.furniture.FurnitureDefinition.RecipeIngredient;
import com.kubryan.sfutilitybridge.furniture.FurnitureModelPart.MaterialRole;

import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * 內建 1 件「木工傢俱工作台」＋ 22 件五主題精選實戰傢俱的複合幾何藍圖與配方定義。
 * <p>
 * 座標系：主格底部中心為 {@code (0, 0, 0)}，正面朝向 {@code +Z}（yaw = 0）。
 */
public final class FurnitureBuiltinDefinitions {

    public static final String WORKBENCH_ID = "furniture_workbench";
    public static final String WORKBENCH_SF_ID = "SFU_FURNITURE_WORKBENCH";
    public static final String WRENCH_SF_ID = "SFU_FURNITURE_WRENCH";
    public static final String BOARD_GAME_TABLE_ID = "board_game_table";
    public static final String BOARD_GAME_TABLE_SF_ID = "SFU_FURN_BOARD_GAME_TABLE";
    public static final String WORKBENCH_ICON_MODEL_PATH = "furniture/furniture_workbench";
    public static final String WRENCH_ICON_MODEL_PATH = "furniture/furniture_wrench";

    private static final Set<String> BUILTIN_ICON_IDS = Set.of(
            WORKBENCH_ID,
            "armchair", "sofa", "coffee_table", "board_game_table", "fireplace", "woven_rug",
            "dining_chair", "dining_table", "bar_stool", "display_cabinet",
            "study_desk", "study_chair", "grandfather_clock", "gramophone", "wall_shelf",
            "table_lamp", "floor_lamp", "wall_sconce", "chandelier",
            "garden_bench", "picnic_table", "large_planter", "stone_lantern"
    );

    /**
     * 回傳內建傢俱的專屬資源包 2D 物品圖示模型路徑（不含 {@code sfutilitybridge:} 命名空間），
     * 僅供背包、GUI 與指南書使用，不影響世界內複合 3D Display Entity 渲染。
     * 自訂 YAML 傢俱回傳 {@code null} 以安全保留原版材質。
     */
    public static String defaultIconModelPath(String furnitureId) {
        if (furnitureId == null || furnitureId.isBlank()) {
            return null;
        }
        String norm = furnitureId.trim().toLowerCase(Locale.ROOT);
        return BUILTIN_ICON_IDS.contains(norm) ? "furniture/" + norm : null;
    }

    private static final List<GridOffset> CELL_1X1 = List.of(new GridOffset(0, 0, 0));
    private static final List<GridOffset> CELL_1X2 = List.of(new GridOffset(0, 0, 0), new GridOffset(0, 1, 0));
    private static final List<GridOffset> CELL_2X1 = List.of(new GridOffset(0, 0, 0), new GridOffset(1, 0, 0));
    private static final List<GridOffset> CELL_2X2 = List.of(
            new GridOffset(0, 0, 0),
            new GridOffset(1, 0, 0),
            new GridOffset(0, 0, 1),
            new GridOffset(1, 0, 1)
    );

    private FurnitureBuiltinDefinitions() {
    }

    /** 木工傢俱工作台本身也以複合 Display Entity 渲染（於增強工作台合成）。 */
    public static FurnitureDefinition workbenchDefinition() {
        return new FurnitureDefinition(
                WORKBENCH_ID,
                WORKBENCH_SF_ID,
                "木工傢俱工作台",
                FurnitureCategory.STUDY_LEISURE,
                "CRAFTING_TABLE",
                "點擊開啟雙端分類傢俱製作介面，消耗原版與 Slimefun 材料打造各式裝潢傢俱",
                FurniturePlacementType.SOLID_BARRIER,
                CELL_1X1,
                null,
                0,
                false,
                List.of(),
                List.of(),
                true,
                false,
                false,
                false,
                false,
                true,
                false,
                FurnitureWoodType.SPRUCE,
                FurnitureDyeColor.BROWN,
                List.of(
                        // 四根實木桌腳
                        FurnitureModelPart.dynamic(MaterialRole.WOOD_LOG, -0.38f, 0.38f, -0.38f, 0.14f, 0.76f, 0.14f),
                        FurnitureModelPart.dynamic(MaterialRole.WOOD_LOG, 0.38f, 0.38f, -0.38f, 0.14f, 0.76f, 0.14f),
                        FurnitureModelPart.dynamic(MaterialRole.WOOD_LOG, -0.38f, 0.38f, 0.38f, 0.14f, 0.76f, 0.14f),
                        FurnitureModelPart.dynamic(MaterialRole.WOOD_LOG, 0.38f, 0.38f, 0.38f, 0.14f, 0.76f, 0.14f),
                        // 下層收納橫板
                        FurnitureModelPart.dynamic(MaterialRole.WOOD_PLANKS, 0f, 0.22f, 0f, 0.80f, 0.08f, 0.72f),
                        // 厚實木工桌面
                        FurnitureModelPart.dynamic(MaterialRole.WOOD_PLANKS, 0f, 0.82f, 0f, 0.98f, 0.14f, 0.94f),
                        // 桌面側邊工具夾具與紙質設計藍圖
                        FurnitureModelPart.block("IRON_BLOCK", -0.46f, 0.82f, 0.18f, 0.08f, 0.16f, 0.26f),
                        FurnitureModelPart.block("LIGHT_BLUE_CARPET", 0.16f, 0.90f, 0.05f, 0.44f, 0.02f, 0.36f),
                        // 桌面木工鐵斧裝飾
                        FurnitureModelPart.item("IRON_AXE", -0.22f, 0.92f, -0.14f, 0.45f, 0.45f, 0.45f, 90f, 25f, 0f)
                ),
                null,
                1.0f,
                List.of()
        );
    }

    /** 回傳全部 23 件五主題內建傢俱定義（保序）。 */
    public static List<FurnitureDefinition> createAllCatalogDefinitions() {
        return List.of(
                // ======================== 客廳 (6) ========================
                armchair(),
                sofa(),
                coffeeTable(),
                boardGameTable(),
                fireplace(),
                wovenRug(),
                // ======================== 餐廳 (4) ========================
                diningChair(),
                diningTable(),
                barStool(),
                displayCabinet(),
                // ======================== 書房與娛樂 (5) ========================
                studyDesk(),
                studyChair(),
                grandfatherClock(),
                gramophone(),
                wallShelf(),
                // ======================== 照明 (4) ========================
                tableLamp(),
                floorLamp(),
                wallSconce(),
                chandelier(),
                // ======================== 庭院與綠植 (4) ========================
                gardenBench(),
                picnicTable(),
                largePlanter(),
                stoneLantern()
        );
    }

    // ==================== 客廳 (5) ====================

    private static FurnitureDefinition armchair() {
        return new FurnitureDefinition(
                "armchair",
                "SFU_FURN_ARMCHAIR",
                "木質扶手椅",
                FurnitureCategory.LIVING_ROOM,
                "OAK_STAIRS",
                "溫潤木框搭配厚實軟墊的單人扶手椅，點擊即可入座",
                FurniturePlacementType.SOLID_BARRIER,
                CELL_1X1,
                null, 0, false,
                List.of(new LocalVec3(0f, 0.45f, 0.04f)),
                List.of(),
                false, false, false, false, false,
                true, true, FurnitureWoodType.OAK, FurnitureDyeColor.RED,
                List.of(
                        // 四腳
                        FurnitureModelPart.dynamic(MaterialRole.WOOD_LOG, -0.34f, 0.16f, -0.32f, 0.10f, 0.32f, 0.10f),
                        FurnitureModelPart.dynamic(MaterialRole.WOOD_LOG, 0.34f, 0.16f, -0.32f, 0.10f, 0.32f, 0.10f),
                        FurnitureModelPart.dynamic(MaterialRole.WOOD_LOG, -0.34f, 0.16f, 0.32f, 0.10f, 0.32f, 0.10f),
                        FurnitureModelPart.dynamic(MaterialRole.WOOD_LOG, 0.34f, 0.16f, 0.32f, 0.10f, 0.32f, 0.10f),
                        // 木框座底與布面軟墊
                        FurnitureModelPart.dynamic(MaterialRole.WOOD_PLANKS, 0f, 0.34f, 0f, 0.80f, 0.10f, 0.76f),
                        FurnitureModelPart.dynamic(MaterialRole.DYE_WOOL, 0f, 0.44f, 0.04f, 0.64f, 0.14f, 0.64f),
                        // 椅背與靠墊
                        FurnitureModelPart.dynamic(MaterialRole.WOOD_PLANKS, 0f, 0.78f, -0.32f, 0.80f, 0.72f, 0.12f),
                        FurnitureModelPart.dynamic(MaterialRole.DYE_WOOL, 0f, 0.78f, -0.22f, 0.64f, 0.56f, 0.12f),
                        // 左右扶手
                        FurnitureModelPart.dynamic(MaterialRole.WOOD_PLANKS, -0.36f, 0.56f, 0.02f, 0.12f, 0.32f, 0.72f),
                        FurnitureModelPart.dynamic(MaterialRole.WOOD_PLANKS, 0.36f, 0.56f, 0.02f, 0.12f, 0.32f, 0.72f)
                ),
                null, 1.0f,
                List.of(
                        RecipeIngredient.vanilla("OAK_PLANKS", "任意木板（橡木）", 6),
                        RecipeIngredient.vanilla("WHITE_WOOL", "羊毛", 2),
                        RecipeIngredient.vanilla("STICK", "木棒", 4)
                )
        );
    }

    private static FurnitureDefinition sofa() {
        return new FurnitureDefinition(
                "sofa",
                "SFU_FURN_SOFA",
                "雙人布面沙發",
                FurnitureCategory.LIVING_ROOM,
                "RED_WOOL",
                "寬敞舒適的雙格布面沙發，可供兩位玩家並肩同坐",
                FurniturePlacementType.SOLID_BARRIER,
                CELL_2X1,
                null, 0, false,
                List.of(new LocalVec3(0.08f, 0.45f, 0.06f), new LocalVec3(0.92f, 0.45f, 0.06f)),
                List.of(),
                false, false, false, false, false,
                true, true, FurnitureWoodType.DARK_OAK, FurnitureDyeColor.BROWN,
                List.of(
                        // 四角落木腳（橫跨 x = -0.45 .. +1.45）
                        FurnitureModelPart.dynamic(MaterialRole.WOOD_LOG, -0.38f, 0.12f, -0.34f, 0.12f, 0.24f, 0.12f),
                        FurnitureModelPart.dynamic(MaterialRole.WOOD_LOG, 1.38f, 0.12f, -0.34f, 0.12f, 0.24f, 0.12f),
                        FurnitureModelPart.dynamic(MaterialRole.WOOD_LOG, -0.38f, 0.12f, 0.34f, 0.12f, 0.24f, 0.12f),
                        FurnitureModelPart.dynamic(MaterialRole.WOOD_LOG, 1.38f, 0.12f, 0.34f, 0.12f, 0.24f, 0.12f),
                        // 沙發木底座
                        FurnitureModelPart.dynamic(MaterialRole.WOOD_PLANKS, 0.50f, 0.28f, 0f, 1.92f, 0.12f, 0.84f),
                        // 左右獨立座墊
                        FurnitureModelPart.dynamic(MaterialRole.DYE_WOOL, 0.06f, 0.42f, 0.06f, 0.80f, 0.20f, 0.70f),
                        FurnitureModelPart.dynamic(MaterialRole.DYE_WOOL, 0.94f, 0.42f, 0.06f, 0.80f, 0.20f, 0.70f),
                        // 寬大靠背與兩個靠枕
                        FurnitureModelPart.dynamic(MaterialRole.DYE_WOOL, 0.50f, 0.72f, -0.30f, 1.88f, 0.68f, 0.22f),
                        // 左右扶手
                        FurnitureModelPart.dynamic(MaterialRole.DYE_WOOL, -0.38f, 0.54f, 0.04f, 0.18f, 0.40f, 0.78f),
                        FurnitureModelPart.dynamic(MaterialRole.DYE_WOOL, 1.38f, 0.54f, 0.04f, 0.18f, 0.40f, 0.78f)
                ),
                null, 1.0f,
                List.of(
                        RecipeIngredient.vanilla("OAK_PLANKS", "橡木木板", 8),
                        RecipeIngredient.vanilla("WHITE_WOOL", "羊毛", 6),
                        RecipeIngredient.vanilla("STRING", "線", 4)
                )
        );
    }

    private static FurnitureDefinition coffeeTable() {
        return new FurnitureDefinition(
                "coffee_table",
                "SFU_FURN_COFFEE_TABLE",
                "實木茶几",
                FurnitureCategory.LIVING_ROOM,
                "OAK_SLAB",
                "兩格寬低矮客廳茶几，桌面支援擺放 2 件物品展示（可切直立／平放）",
                FurniturePlacementType.SOLID_BARRIER,
                CELL_2X1,
                null, 0, false,
                List.of(),
                List.of(
                        new DisplaySlotSpec("茶几左側", 0.08f, 0.56f, 0f, 0.42f, true),
                        new DisplaySlotSpec("茶几右側", 0.92f, 0.56f, 0f, 0.42f, true)
                ),
                false, false, false, false, false,
                true, false, FurnitureWoodType.SPRUCE, FurnitureDyeColor.WHITE,
                List.of(
                        FurnitureModelPart.dynamic(MaterialRole.WOOD_LOG, -0.34f, 0.22f, -0.28f, 0.10f, 0.44f, 0.10f),
                        FurnitureModelPart.dynamic(MaterialRole.WOOD_LOG, 1.34f, 0.22f, -0.28f, 0.10f, 0.44f, 0.10f),
                        FurnitureModelPart.dynamic(MaterialRole.WOOD_LOG, -0.34f, 0.22f, 0.28f, 0.10f, 0.44f, 0.10f),
                        FurnitureModelPart.dynamic(MaterialRole.WOOD_LOG, 1.34f, 0.22f, 0.28f, 0.10f, 0.44f, 0.10f),
                        // 下層置物板與桌面
                        FurnitureModelPart.dynamic(MaterialRole.WOOD_PLANKS, 0.50f, 0.18f, 0f, 1.72f, 0.06f, 0.56f),
                        FurnitureModelPart.dynamic(MaterialRole.WOOD_PLANKS, 0.50f, 0.48f, 0f, 1.88f, 0.10f, 0.72f)
                ),
                null, 1.0f,
                List.of(
                        RecipeIngredient.vanilla("OAK_PLANKS", "橡木木板", 8),
                        RecipeIngredient.vanilla("STICK", "木棒", 4)
                )
        );
    }

    private static FurnitureDefinition boardGameTable() {
        return new FurnitureDefinition(
                BOARD_GAME_TABLE_ID,
                BOARD_GAME_TABLE_SF_ID,
                "胡桃木棋盤桌",
                FurnitureCategory.LIVING_ROOM,
                "DARK_OAK_SLAB",
                "2×2 可圍觀實體客廳棋盤桌！內建九路五子棋、8×8 黑白棋與 4×4 記憶翻牌，附全息懸浮大廳與本桌連勝牌坊",
                FurniturePlacementType.SOLID_BARRIER,
                CELL_2X2,
                null, 0, false,
                List.of(),
                List.of(),
                false, false, false, false, false,
                true,
                true, false, FurnitureWoodType.DARK_OAK, FurnitureDyeColor.BROWN,
                List.of(
                        // 四根厚實胡桃木桌腳（涵蓋 2×2：x,z ∈ [-0.5, +1.5]，中心 0.5）
                        FurnitureModelPart.dynamic(MaterialRole.WOOD_LOG, -0.34f, 0.36f, -0.34f, 0.14f, 0.72f, 0.14f),
                        FurnitureModelPart.dynamic(MaterialRole.WOOD_LOG, 1.34f, 0.36f, -0.34f, 0.14f, 0.72f, 0.14f),
                        FurnitureModelPart.dynamic(MaterialRole.WOOD_LOG, -0.34f, 0.36f, 1.34f, 0.14f, 0.72f, 0.14f),
                        FurnitureModelPart.dynamic(MaterialRole.WOOD_LOG, 1.34f, 0.36f, 1.34f, 0.14f, 0.72f, 0.14f),
                        // 下層十字承重橫撐與棋盒收納板
                        FurnitureModelPart.dynamic(MaterialRole.WOOD_PLANKS, 0.50f, 0.24f, 0.50f, 1.62f, 0.06f, 0.20f),
                        FurnitureModelPart.dynamic(MaterialRole.WOOD_PLANKS, 0.50f, 0.24f, 0.50f, 0.20f, 0.06f, 1.62f),
                        FurnitureModelPart.dynamic(MaterialRole.WOOD_SLAB, 0.50f, 0.29f, 0.50f, 0.76f, 0.06f, 0.76f),
                        // 寬敞 2×2 實木厚框桌面（頂面位於 localY = 0.82）
                        FurnitureModelPart.dynamic(MaterialRole.WOOD_PLANKS, 0.50f, 0.77f, 0.50f, 1.94f, 0.10f, 1.94f),
                        // 內嵌淺木紋溫潤棋盤底座（有效棋盤區域 1.72 × 1.72，頂面 localY = 0.83）
                        FurnitureModelPart.block("STRIPPED_BIRCH_WOOD", 0.50f, 0.820f, 0.50f, 1.74f, 0.02f, 1.74f),
                        // 桌框四角黃銅鑲飾
                        FurnitureModelPart.block("GOLD_BLOCK", -0.43f, 0.822f, -0.43f, 0.10f, 0.025f, 0.10f),
                        FurnitureModelPart.block("GOLD_BLOCK", 1.43f, 0.822f, -0.43f, 0.10f, 0.025f, 0.10f),
                        FurnitureModelPart.block("GOLD_BLOCK", -0.43f, 0.822f, 1.43f, 0.10f, 0.025f, 0.10f),
                        FurnitureModelPart.block("GOLD_BLOCK", 1.43f, 0.822f, 1.43f, 0.10f, 0.025f, 0.10f),
                        // 桌旁小木質連勝牌坊底座
                        FurnitureModelPart.dynamic(MaterialRole.WOOD_LOG, 1.38f, 0.92f, -0.36f, 0.08f, 0.22f, 0.08f),
                        FurnitureModelPart.block("GOLD_BLOCK", 1.38f, 1.04f, -0.36f, 0.11f, 0.03f, 0.11f)
                ),
                null, 1.0f,
                List.of(
                        RecipeIngredient.vanilla("DARK_OAK_PLANKS", "深色橡木木板", 12),
                        RecipeIngredient.vanilla("STRIPPED_DARK_OAK_LOG", "剝皮深色橡木原木", 4),
                        RecipeIngredient.vanilla("SMOOTH_QUARTZ", "平滑石英塊", 2),
                        RecipeIngredient.vanilla("POLISHED_BLACKSTONE", "拋光黑石", 2),
                        RecipeIngredient.vanilla("GOLD_INGOT", "金錠", 2)
                )
        );
    }

    private static FurnitureDefinition fireplace() {
        return new FurnitureDefinition(
                "fireplace",
                "SFU_FURN_FIREPLACE",
                "經典石砌壁爐",
                FurnitureCategory.LIVING_ROOM,
                "CAMPFIRE",
                "點擊點火或熄滅爐火，燃燒時釋放溫暖火焰粒子、柴火劈啪聲與真實亮度 14 光源",
                FurniturePlacementType.SOLID_WITH_LIGHT,
                CELL_1X2,
                new GridOffset(0, 1, 0), 14, true,
                List.of(),
                List.of(),
                false, false, true, false, false,
                true, false, FurnitureWoodType.DARK_OAK, FurnitureDyeColor.ORANGE,
                List.of(
                        // 爐底石台與左右壁柱
                        FurnitureModelPart.block("STONE_BRICKS", 0f, 0.10f, 0f, 0.98f, 0.20f, 0.88f),
                        FurnitureModelPart.block("BRICKS", -0.38f, 0.62f, 0f, 0.22f, 0.86f, 0.78f),
                        FurnitureModelPart.block("BRICKS", 0.38f, 0.62f, 0f, 0.22f, 0.86f, 0.78f),
                        FurnitureModelPart.block("DEEPSLATE_BRICKS", 0f, 0.62f, -0.32f, 0.74f, 0.86f, 0.16f),
                        // 爐頂石楣與實木壁爐架
                        FurnitureModelPart.block("STONE_BRICKS", 0f, 1.12f, 0f, 0.98f, 0.20f, 0.84f),
                        FurnitureModelPart.dynamic(MaterialRole.WOOD_PLANKS, 0f, 1.26f, 0.04f, 1.06f, 0.10f, 0.92f),
                        // 上方煙囪收束段
                        FurnitureModelPart.block("BRICKS", 0f, 1.62f, -0.10f, 0.64f, 0.64f, 0.54f),
                        // 爐膛內柴火
                        FurnitureModelPart.blockRot("OAK_LOG", -0.06f, 0.26f, 0.02f, 0.42f, 0.12f, 0.12f, 0f, 22f, 0f),
                        FurnitureModelPart.blockRot("OAK_LOG", 0.06f, 0.26f, 0.02f, 0.42f, 0.12f, 0.12f, 0f, -24f, 0f),
                        // 點火時亮起的熾熱餘燼與火芯
                        FurnitureModelPart.activeOnlyBlock("MAGMA_BLOCK", 0f, 0.30f, 0.02f, 0.38f, 0.10f, 0.28f),
                        FurnitureModelPart.activeOnlyBlock("OCHRE_FROGLIGHT", 0f, 0.44f, 0.02f, 0.22f, 0.24f, 0.22f)
                ),
                null, 1.0f,
                List.of(
                        RecipeIngredient.vanilla("BRICKS", "紅磚塊", 8),
                        RecipeIngredient.vanilla("STONE_BRICKS", "石磚", 6),
                        RecipeIngredient.vanilla("CAMPFIRE", "營火", 1),
                        RecipeIngredient.vanilla("OAK_PLANKS", "橡木木板", 4)
                )
        );
    }

    private static FurnitureDefinition wovenRug() {
        return new FurnitureDefinition(
                "woven_rug",
                "SFU_FURN_WOVEN_RUG",
                "手工編織地毯",
                FurnitureCategory.LIVING_ROOM,
                "RED_CARPET",
                "無碰撞寬幅編織地毯，支援 16 色換色、微調與任意角度旋轉而不阻擋移動",
                FurniturePlacementType.NON_SOLID_ANCHOR,
                CELL_1X1,
                null, 0, false,
                List.of(),
                List.of(),
                false, false, false, false, false,
                false, true, FurnitureWoodType.OAK, FurnitureDyeColor.RED,
                List.of(
                        // 外框編織毯面（略寬於單格，形成柔和客廳地毯）
                        FurnitureModelPart.dynamic(MaterialRole.DYE_WOOL, 0f, 0.015f, 0f, 1.65f, 0.03f, 1.25f),
                        // 內層流蘇與淺色內框
                        FurnitureModelPart.block("WHITE_CARPET", 0f, 0.022f, 0f, 1.38f, 0.025f, 0.98f),
                        FurnitureModelPart.dynamic(MaterialRole.DYE_CARPET, 0f, 0.028f, 0f, 1.12f, 0.025f, 0.72f)
                ),
                null, 1.0f,
                List.of(
                        RecipeIngredient.vanilla("WHITE_WOOL", "羊毛", 6),
                        RecipeIngredient.vanilla("STRING", "線", 4)
                )
        );
    }

    // ==================== 餐廳 (4) ====================

    private static FurnitureDefinition diningChair() {
        return new FurnitureDefinition(
                "dining_chair",
                "SFU_FURN_DINING_CHAIR",
                "經典餐椅",
                FurnitureCategory.DINING,
                "SPRUCE_STAIRS",
                "俐落簡約的實木高背餐椅，適合搭配長條餐桌成組擺放",
                FurniturePlacementType.SOLID_BARRIER,
                CELL_1X1,
                null, 0, false,
                List.of(new LocalVec3(0f, 0.48f, 0.02f)),
                List.of(),
                false, false, false, false, false,
                true, true, FurnitureWoodType.SPRUCE, FurnitureDyeColor.WHITE,
                List.of(
                        FurnitureModelPart.dynamic(MaterialRole.WOOD_LOG, -0.26f, 0.22f, -0.24f, 0.08f, 0.44f, 0.08f),
                        FurnitureModelPart.dynamic(MaterialRole.WOOD_LOG, 0.26f, 0.22f, -0.24f, 0.08f, 0.44f, 0.08f),
                        FurnitureModelPart.dynamic(MaterialRole.WOOD_LOG, -0.26f, 0.22f, 0.24f, 0.08f, 0.44f, 0.08f),
                        FurnitureModelPart.dynamic(MaterialRole.WOOD_LOG, 0.26f, 0.22f, 0.24f, 0.08f, 0.44f, 0.08f),
                        FurnitureModelPart.dynamic(MaterialRole.WOOD_PLANKS, 0f, 0.46f, 0f, 0.62f, 0.08f, 0.58f),
                        FurnitureModelPart.dynamic(MaterialRole.DYE_CARPET, 0f, 0.52f, 0.02f, 0.52f, 0.06f, 0.48f),
                        // 雙直柱＋雙橫條椅背
                        FurnitureModelPart.dynamic(MaterialRole.WOOD_LOG, -0.26f, 0.80f, -0.24f, 0.08f, 0.64f, 0.08f),
                        FurnitureModelPart.dynamic(MaterialRole.WOOD_LOG, 0.26f, 0.80f, -0.24f, 0.08f, 0.64f, 0.08f),
                        FurnitureModelPart.dynamic(MaterialRole.WOOD_PLANKS, 0f, 0.96f, -0.24f, 0.52f, 0.14f, 0.07f),
                        FurnitureModelPart.dynamic(MaterialRole.WOOD_PLANKS, 0f, 0.72f, -0.24f, 0.52f, 0.10f, 0.07f)
                ),
                null, 1.0f,
                List.of(
                        RecipeIngredient.vanilla("OAK_PLANKS", "橡木木板", 4),
                        RecipeIngredient.vanilla("STICK", "木棒", 4),
                        RecipeIngredient.vanilla("WHITE_WOOL", "羊毛", 1)
                )
        );
    }

    private static FurnitureDefinition diningTable() {
        return new FurnitureDefinition(
                "dining_table",
                "SFU_FURN_DINING_TABLE",
                "長條餐桌",
                FurnitureCategory.DINING,
                "DARK_OAK_PLANKS",
                "兩格寬厚實長條餐桌，桌面提供 3 格展示位可擺放佳餚與餐具",
                FurniturePlacementType.SOLID_BARRIER,
                CELL_2X1,
                null, 0, false,
                List.of(),
                List.of(
                        new DisplaySlotSpec("桌面左位", -0.05f, 0.94f, 0f, 0.44f, true),
                        new DisplaySlotSpec("桌面中位", 0.50f, 0.94f, 0f, 0.44f, false),
                        new DisplaySlotSpec("桌面右位", 1.05f, 0.94f, 0f, 0.44f, true)
                ),
                false, false, false, false, false,
                true, false, FurnitureWoodType.OAK, FurnitureDyeColor.WHITE,
                List.of(
                        FurnitureModelPart.dynamic(MaterialRole.WOOD_LOG, -0.36f, 0.40f, -0.34f, 0.12f, 0.80f, 0.12f),
                        FurnitureModelPart.dynamic(MaterialRole.WOOD_LOG, 1.36f, 0.40f, -0.34f, 0.12f, 0.80f, 0.12f),
                        FurnitureModelPart.dynamic(MaterialRole.WOOD_LOG, -0.36f, 0.40f, 0.34f, 0.12f, 0.80f, 0.12f),
                        FurnitureModelPart.dynamic(MaterialRole.WOOD_LOG, 1.36f, 0.40f, 0.34f, 0.12f, 0.80f, 0.12f),
                        // 桌裙橫樑與寬大桌面
                        FurnitureModelPart.dynamic(MaterialRole.WOOD_LOG, 0.50f, 0.74f, 0f, 1.72f, 0.10f, 0.68f),
                        FurnitureModelPart.dynamic(MaterialRole.WOOD_PLANKS, 0.50f, 0.86f, 0f, 1.96f, 0.12f, 0.92f)
                ),
                null, 1.0f,
                List.of(
                        RecipeIngredient.vanilla("OAK_PLANKS", "橡木木板", 10),
                        RecipeIngredient.vanilla("OAK_LOG", "橡木原木", 4)
                )
        );
    }

    private static FurnitureDefinition barStool() {
        return new FurnitureDefinition(
                "bar_stool",
                "SFU_FURN_BAR_STOOL",
                "高腳吧台椅",
                FurnitureCategory.DINING,
                "BAMBOO_FENCE",
                "搭配吧台與中島的高腳圓凳，坐姿略高於一般餐椅",
                FurniturePlacementType.SOLID_BARRIER,
                CELL_1X1,
                null, 0, false,
                List.of(new LocalVec3(0f, 0.68f, 0f)),
                List.of(),
                false, false, false, false, false,
                true, true, FurnitureWoodType.DARK_OAK, FurnitureDyeColor.BLACK,
                List.of(
                        FurnitureModelPart.dynamic(MaterialRole.WOOD_LOG, -0.20f, 0.32f, -0.20f, 0.07f, 0.64f, 0.07f),
                        FurnitureModelPart.dynamic(MaterialRole.WOOD_LOG, 0.20f, 0.32f, -0.20f, 0.07f, 0.64f, 0.07f),
                        FurnitureModelPart.dynamic(MaterialRole.WOOD_LOG, -0.20f, 0.32f, 0.20f, 0.07f, 0.64f, 0.07f),
                        FurnitureModelPart.dynamic(MaterialRole.WOOD_LOG, 0.20f, 0.32f, 0.20f, 0.07f, 0.64f, 0.07f),
                        // 腳踏橫撐
                        FurnitureModelPart.block("IRON_BLOCK", 0f, 0.24f, 0f, 0.44f, 0.04f, 0.44f),
                        // 椅盤與軟墊
                        FurnitureModelPart.dynamic(MaterialRole.WOOD_PLANKS, 0f, 0.66f, 0f, 0.54f, 0.08f, 0.54f),
                        FurnitureModelPart.dynamic(MaterialRole.DYE_WOOL, 0f, 0.74f, 0f, 0.46f, 0.10f, 0.46f)
                ),
                null, 1.0f,
                List.of(
                        RecipeIngredient.vanilla("OAK_PLANKS", "橡木木板", 3),
                        RecipeIngredient.vanilla("STICK", "木棒", 4),
                        RecipeIngredient.vanilla("IRON_INGOT", "鐵錠", 1),
                        RecipeIngredient.vanilla("WHITE_WOOL", "羊毛", 1)
                )
        );
    }

    private static FurnitureDefinition displayCabinet() {
        return new FurnitureDefinition(
                "display_cabinet",
                "SFU_FURN_DISPLAY_CABINET",
                "橡木展示置物架",
                FurnitureCategory.DINING,
                "BARREL",
                "兩格高三層實木展示架，可陳列 3 件珍藏物品或料理並獨立切換姿勢",
                FurniturePlacementType.SOLID_BARRIER,
                CELL_1X2,
                null, 0, false,
                List.of(),
                List.of(
                        new DisplaySlotSpec("下層展示格", 0f, 0.46f, 0.04f, 0.44f, false),
                        new DisplaySlotSpec("中層展示格", 0f, 0.98f, 0.04f, 0.44f, false),
                        new DisplaySlotSpec("上層展示格", 0f, 1.50f, 0.04f, 0.44f, false)
                ),
                false, false, false, false, false,
                true, false, FurnitureWoodType.OAK, FurnitureDyeColor.WHITE,
                List.of(
                        // 左右側板與背板
                        FurnitureModelPart.dynamic(MaterialRole.WOOD_PLANKS, -0.44f, 0.96f, 0f, 0.10f, 1.92f, 0.56f),
                        FurnitureModelPart.dynamic(MaterialRole.WOOD_PLANKS, 0.44f, 0.96f, 0f, 0.10f, 1.92f, 0.56f),
                        FurnitureModelPart.dynamic(MaterialRole.WOOD_LOG, 0f, 0.96f, -0.24f, 0.86f, 1.90f, 0.08f),
                        // 四片水平層板（底、下、中、頂）
                        FurnitureModelPart.dynamic(MaterialRole.WOOD_PLANKS, 0f, 0.16f, 0f, 0.88f, 0.10f, 0.56f),
                        FurnitureModelPart.dynamic(MaterialRole.WOOD_PLANKS, 0f, 0.68f, 0f, 0.84f, 0.08f, 0.52f),
                        FurnitureModelPart.dynamic(MaterialRole.WOOD_PLANKS, 0f, 1.20f, 0f, 0.84f, 0.08f, 0.52f),
                        FurnitureModelPart.dynamic(MaterialRole.WOOD_PLANKS, 0f, 1.88f, 0f, 0.96f, 0.12f, 0.62f)
                ),
                null, 1.0f,
                List.of(
                        RecipeIngredient.vanilla("OAK_PLANKS", "橡木木板", 10),
                        RecipeIngredient.vanilla("GLASS_PANE", "玻璃片", 4)
                )
        );
    }

    // ==================== 書房與娛樂 (5) ====================

    private static FurnitureDefinition studyDesk() {
        return new FurnitureDefinition(
                "study_desk",
                "SFU_FURN_STUDY_DESK",
                "書房寫字桌",
                FurnitureCategory.STUDY_LEISURE,
                "LECTERN",
                "右側附抽屜櫃的雙格書房寫字桌，桌面提供 2 格展示位擺放書籍或文具",
                FurniturePlacementType.SOLID_BARRIER,
                CELL_2X1,
                null, 0, false,
                List.of(),
                List.of(
                        new DisplaySlotSpec("桌面左位", 0.05f, 0.94f, 0f, 0.44f, true),
                        new DisplaySlotSpec("桌面右位", 0.95f, 0.94f, -0.05f, 0.44f, false)
                ),
                false, false, false, false, false,
                true, false, FurnitureWoodType.DARK_OAK, FurnitureDyeColor.BROWN,
                List.of(
                        // 左側桌腳
                        FurnitureModelPart.dynamic(MaterialRole.WOOD_LOG, -0.36f, 0.40f, -0.32f, 0.12f, 0.80f, 0.12f),
                        FurnitureModelPart.dynamic(MaterialRole.WOOD_LOG, -0.36f, 0.40f, 0.32f, 0.12f, 0.80f, 0.12f),
                        // 右側抽屜櫃主體＋銅把裝飾
                        FurnitureModelPart.dynamic(MaterialRole.WOOD_PLANKS, 1.12f, 0.40f, 0f, 0.64f, 0.80f, 0.78f),
                        FurnitureModelPart.block("GOLD_BLOCK", 1.12f, 0.58f, 0.40f, 0.18f, 0.05f, 0.04f),
                        FurnitureModelPart.block("GOLD_BLOCK", 1.12f, 0.28f, 0.40f, 0.18f, 0.05f, 0.04f),
                        // 寬大寫字桌面與後方擋書條
                        FurnitureModelPart.dynamic(MaterialRole.WOOD_PLANKS, 0.50f, 0.85f, 0f, 1.94f, 0.10f, 0.86f),
                        FurnitureModelPart.dynamic(MaterialRole.WOOD_LOG, 0.50f, 0.94f, -0.38f, 1.92f, 0.08f, 0.08f)
                ),
                null, 1.0f,
                List.of(
                        RecipeIngredient.vanilla("OAK_PLANKS", "橡木木板", 10),
                        RecipeIngredient.vanilla("CHEST", "箱子", 1),
                        RecipeIngredient.vanilla("GOLD_NUGGET", "金粒", 4)
                )
        );
    }

    private static FurnitureDefinition studyChair() {
        return new FurnitureDefinition(
                "study_chair",
                "SFU_FURN_STUDY_CHAIR",
                "高背書房椅",
                FurnitureCategory.STUDY_LEISURE,
                "DARK_OAK_STAIRS",
                "具優雅高背與軟墊的單人書房椅，適合搭配書桌使用",
                FurniturePlacementType.SOLID_BARRIER,
                CELL_1X1,
                null, 0, false,
                List.of(new LocalVec3(0f, 0.48f, 0.04f)),
                List.of(),
                false, false, false, false, false,
                true, true, FurnitureWoodType.DARK_OAK, FurnitureDyeColor.GREEN,
                List.of(
                        // 十字底座與中心氣壓柱
                        FurnitureModelPart.block("DEEPSLATE_TILES", 0f, 0.06f, 0f, 0.64f, 0.08f, 0.14f),
                        FurnitureModelPart.block("DEEPSLATE_TILES", 0f, 0.06f, 0f, 0.14f, 0.08f, 0.64f),
                        FurnitureModelPart.block("IRON_BLOCK", 0f, 0.24f, 0f, 0.12f, 0.34f, 0.12f),
                        // 椅座與高背軟墊
                        FurnitureModelPart.dynamic(MaterialRole.WOOD_PLANKS, 0f, 0.44f, 0f, 0.66f, 0.08f, 0.62f),
                        FurnitureModelPart.dynamic(MaterialRole.DYE_WOOL, 0f, 0.52f, 0.02f, 0.60f, 0.10f, 0.56f),
                        FurnitureModelPart.dynamic(MaterialRole.WOOD_PLANKS, 0f, 0.96f, -0.28f, 0.62f, 0.88f, 0.10f),
                        FurnitureModelPart.dynamic(MaterialRole.DYE_WOOL, 0f, 0.96f, -0.21f, 0.52f, 0.78f, 0.08f)
                ),
                null, 1.0f,
                List.of(
                        RecipeIngredient.vanilla("OAK_PLANKS", "橡木木板", 5),
                        RecipeIngredient.vanilla("IRON_INGOT", "鐵錠", 2),
                        RecipeIngredient.vanilla("WHITE_WOOL", "羊毛", 2)
                )
        );
    }

    private static FurnitureDefinition grandfatherClock() {
        return new FurnitureDefinition(
                "grandfather_clock",
                "SFU_FURN_GRANDFATHER_CLOCK",
                "古典落地鐘",
                FurnitureCategory.STUDY_LEISURE,
                "CLOCK",
                "兩格高古典實木落地鐘，點擊播報當前遊戲時間與晝夜階段，整點發出清脆報時鐘聲",
                FurniturePlacementType.SOLID_BARRIER,
                CELL_1X2,
                null, 0, true,
                List.of(),
                List.of(),
                false, false, false, true, false,
                true, false, FurnitureWoodType.DARK_OAK, FurnitureDyeColor.YELLOW,
                List.of(
                        // 底座
                        FurnitureModelPart.dynamic(MaterialRole.WOOD_LOG, 0f, 0.22f, 0f, 0.72f, 0.44f, 0.58f),
                        // 中段鐘身與黃銅鐘擺
                        FurnitureModelPart.dynamic(MaterialRole.WOOD_PLANKS, 0f, 0.88f, -0.04f, 0.56f, 0.94f, 0.42f),
                        FurnitureModelPart.block("GOLD_BLOCK", 0f, 0.92f, 0.18f, 0.06f, 0.56f, 0.04f),
                        FurnitureModelPart.block("GOLD_BLOCK", 0f, 0.62f, 0.18f, 0.18f, 0.18f, 0.06f),
                        // 上段鐘頭與原版指針時鐘錶面
                        FurnitureModelPart.dynamic(MaterialRole.WOOD_LOG, 0f, 1.56f, 0f, 0.68f, 0.50f, 0.52f),
                        FurnitureModelPart.dynamic(MaterialRole.WOOD_PLANKS, 0f, 1.88f, 0f, 0.76f, 0.14f, 0.58f),
                        FurnitureModelPart.item("CLOCK", 0f, 1.56f, 0.27f, 0.44f, 0.44f, 0.44f, 0f, 0f, 0f)
                ),
                null, 1.0f,
                List.of(
                        RecipeIngredient.vanilla("OAK_PLANKS", "橡木木板", 8),
                        RecipeIngredient.vanilla("CLOCK", "時鐘", 1),
                        RecipeIngredient.vanilla("GOLD_INGOT", "金錠", 2)
                )
        );
    }

    private static FurnitureDefinition gramophone() {
        return new FurnitureDefinition(
                "gramophone",
                "SFU_FURN_GRAMOPHONE",
                "復古留聲機",
                FurnitureCategory.STUDY_LEISURE,
                "JUKEBOX",
                "深度整合伺服器音樂系統（MusicModule）：點擊切換播放或開啟選曲面板，為半徑內玩家播放音樂",
                FurniturePlacementType.SOLID_BARRIER,
                CELL_1X1,
                null, 0, false,
                List.of(),
                List.of(),
                false, false, false, false, true,
                true, false, FurnitureWoodType.SPRUCE, FurnitureDyeColor.YELLOW,
                List.of(
                        // 實木音箱底座
                        FurnitureModelPart.dynamic(MaterialRole.WOOD_PLANKS, 0f, 0.22f, 0f, 0.68f, 0.44f, 0.68f),
                        FurnitureModelPart.dynamic(MaterialRole.WOOD_LOG, 0f, 0.04f, 0f, 0.76f, 0.08f, 0.76f),
                        // 黑膠唱片轉盤
                        FurnitureModelPart.block("BLACK_CONCRETE", 0f, 0.47f, 0.02f, 0.48f, 0.05f, 0.48f),
                        FurnitureModelPart.block("RED_CONCRETE", 0f, 0.50f, 0.02f, 0.14f, 0.04f, 0.14f),
                        // 黃銅彎管與大喇叭
                        FurnitureModelPart.block("GOLD_BLOCK", 0f, 0.64f, -0.22f, 0.10f, 0.36f, 0.10f),
                        FurnitureModelPart.blockRot("RAW_GOLD_BLOCK", 0f, 0.84f, -0.02f, 0.38f, 0.36f, 0.34f, -20f, 0f, 0f)
                ),
                null, 1.0f,
                List.of(
                        RecipeIngredient.vanilla("JUKEBOX", "唱片機", 1),
                        RecipeIngredient.vanilla("GOLD_INGOT", "金錠", 3),
                        RecipeIngredient.vanilla("OAK_PLANKS", "橡木木板", 4)
                )
        );
    }

    private static FurnitureDefinition wallShelf() {
        return new FurnitureDefinition(
                "wall_shelf",
                "SFU_FURN_WALL_SHELF",
                "壁掛裝飾架",
                FurnitureCategory.STUDY_LEISURE,
                "OAK_TRAPDOOR",
                "不擋路的懸空實木壁掛層架，支援 2 格展示位可擺放小物與紀念品",
                FurniturePlacementType.NON_SOLID_ANCHOR,
                CELL_1X1,
                null, 0, false,
                List.of(),
                List.of(
                        new DisplaySlotSpec("層架左格", -0.24f, 0.72f, -0.18f, 0.38f, false),
                        new DisplaySlotSpec("層架右格", 0.24f, 0.72f, -0.18f, 0.38f, false)
                ),
                false, false, false, false, false,
                true, false, FurnitureWoodType.OAK, FurnitureDyeColor.WHITE,
                List.of(
                        // 懸空壁板與左右鐵托架
                        FurnitureModelPart.dynamic(MaterialRole.WOOD_PLANKS, 0f, 0.56f, -0.22f, 0.96f, 0.08f, 0.38f),
                        FurnitureModelPart.block("IRON_BLOCK", -0.34f, 0.44f, -0.34f, 0.06f, 0.20f, 0.12f),
                        FurnitureModelPart.block("IRON_BLOCK", 0.34f, 0.44f, -0.34f, 0.06f, 0.20f, 0.12f)
                ),
                null, 1.0f,
                List.of(
                        RecipeIngredient.vanilla("OAK_SLAB", "橡木半磚", 3),
                        RecipeIngredient.vanilla("IRON_NUGGET", "鐵粒", 4)
                )
        );
    }

    // ==================== 照明 (4) ====================

    private static FurnitureDefinition tableLamp() {
        return new FurnitureDefinition(
                "table_lamp",
                "SFU_FURN_TABLE_LAMP",
                "復古檯燈",
                FurnitureCategory.LIGHTING,
                "LANTERN",
                "溫馨布面燈罩檯燈，點擊開關真實亮度 12 光源與燈罩暖光",
                FurniturePlacementType.LIGHT_ANCHOR,
                CELL_1X1,
                new GridOffset(0, 0, 0), 12, true,
                List.of(),
                List.of(),
                false, false, false, false, false,
                true, true, FurnitureWoodType.OAK, FurnitureDyeColor.YELLOW,
                List.of(
                        FurnitureModelPart.dynamic(MaterialRole.WOOD_LOG, 0f, 0.06f, 0f, 0.34f, 0.10f, 0.34f),
                        FurnitureModelPart.block("GOLD_BLOCK", 0f, 0.24f, 0f, 0.08f, 0.30f, 0.08f),
                        // 燈芯（開關切換發光材質）與外層布面燈罩
                        FurnitureModelPart.lampCore(0f, 0.48f, 0f, 0.24f, 0.24f, 0.24f),
                        FurnitureModelPart.dynamic(MaterialRole.DYE_GLASS, 0f, 0.50f, 0f, 0.44f, 0.30f, 0.44f)
                ),
                null, 1.0f,
                List.of(
                        RecipeIngredient.vanilla("OAK_PLANKS", "橡木木板", 2),
                        RecipeIngredient.vanilla("GLOWSTONE_DUST", "螢石粉", 2),
                        RecipeIngredient.vanilla("WHITE_WOOL", "羊毛", 1)
                )
        );
    }

    private static FurnitureDefinition floorLamp() {
        return new FurnitureDefinition(
                "floor_lamp",
                "SFU_FURN_FLOOR_LAMP",
                "歐式落地燈",
                FurnitureCategory.LIGHTING,
                "REDSTONE_LAMP",
                "兩格高優雅落地燈，點擊開關真實亮度 14 光源，適合擺放於沙發或書桌旁",
                FurniturePlacementType.SOLID_WITH_LIGHT,
                CELL_1X2,
                new GridOffset(0, 1, 0), 14, true,
                List.of(),
                List.of(),
                false, false, false, false, false,
                true, true, FurnitureWoodType.DARK_OAK, FurnitureDyeColor.WHITE,
                List.of(
                        FurnitureModelPart.dynamic(MaterialRole.WOOD_LOG, 0f, 0.06f, 0f, 0.46f, 0.12f, 0.46f),
                        FurnitureModelPart.dynamic(MaterialRole.WOOD_FENCE, 0f, 0.78f, 0f, 0.10f, 1.38f, 0.10f),
                        FurnitureModelPart.lampCore(0f, 1.56f, 0f, 0.30f, 0.34f, 0.30f),
                        FurnitureModelPart.dynamic(MaterialRole.DYE_GLASS, 0f, 1.58f, 0f, 0.54f, 0.44f, 0.54f)
                ),
                null, 1.0f,
                List.of(
                        RecipeIngredient.vanilla("OAK_PLANKS", "橡木木板", 4),
                        RecipeIngredient.vanilla("STICK", "木棒", 4),
                        RecipeIngredient.vanilla("GLOWSTONE", "螢石", 1),
                        RecipeIngredient.vanilla("WHITE_WOOL", "羊毛", 2)
                )
        );
    }

    private static FurnitureDefinition wallSconce() {
        return new FurnitureDefinition(
                "wall_sconce",
                "SFU_FURN_WALL_SCONCE",
                "鐵藝壁燈",
                FurnitureCategory.LIGHTING,
                "SOUL_LANTERN",
                "懸掛於牆面的鍛鐵壁燈，不擋路且可點擊開關真實亮度 13 光源",
                FurniturePlacementType.LIGHT_ANCHOR,
                CELL_1X1,
                new GridOffset(0, 0, 0), 13, true,
                List.of(),
                List.of(),
                false, false, false, false, false,
                false, true, FurnitureWoodType.OAK, FurnitureDyeColor.ORANGE,
                List.of(
                        FurnitureModelPart.block("DEEPSLATE_TILES", 0f, 0.54f, -0.44f, 0.24f, 0.36f, 0.08f),
                        FurnitureModelPart.block("IRON_BLOCK", 0f, 0.46f, -0.28f, 0.08f, 0.08f, 0.28f),
                        FurnitureModelPart.lampCore(0f, 0.62f, -0.18f, 0.18f, 0.24f, 0.18f),
                        FurnitureModelPart.dynamic(MaterialRole.DYE_GLASS, 0f, 0.62f, -0.18f, 0.28f, 0.32f, 0.28f)
                ),
                null, 1.0f,
                List.of(
                        RecipeIngredient.vanilla("IRON_INGOT", "鐵錠", 2),
                        RecipeIngredient.vanilla("LANTERN", "燈籠", 1)
                )
        );
    }

    private static FurnitureDefinition chandelier() {
        return new FurnitureDefinition(
                "chandelier",
                "SFU_FURN_CHANDELIER",
                "水晶吊燈",
                FurnitureCategory.LIGHTING,
                "END_ROD",
                "懸吊於天花板的華麗四臂水晶吊燈，點擊開關真實亮度 15 全室照明",
                FurniturePlacementType.LIGHT_ANCHOR,
                CELL_1X1,
                new GridOffset(0, 0, 0), 15, true,
                List.of(),
                List.of(),
                false, false, false, false, false,
                false, true, FurnitureWoodType.OAK, FurnitureDyeColor.LIGHT_BLUE,
                List.of(
                        // 頂部吊鍊與中央金屬主幹
                        FurnitureModelPart.block("GOLD_BLOCK", 0f, 0.80f, 0f, 0.10f, 0.40f, 0.10f),
                        FurnitureModelPart.block("GOLD_BLOCK", 0f, 0.52f, 0f, 0.96f, 0.07f, 0.08f),
                        FurnitureModelPart.block("GOLD_BLOCK", 0f, 0.52f, 0f, 0.08f, 0.07f, 0.96f),
                        // 四臂燭光燈芯與水晶垂墜
                        FurnitureModelPart.lampCore(-0.44f, 0.62f, 0f, 0.14f, 0.18f, 0.14f),
                        FurnitureModelPart.lampCore(0.44f, 0.62f, 0f, 0.14f, 0.18f, 0.14f),
                        FurnitureModelPart.lampCore(0f, 0.62f, -0.44f, 0.14f, 0.18f, 0.14f),
                        FurnitureModelPart.lampCore(0f, 0.62f, 0.44f, 0.14f, 0.18f, 0.14f),
                        FurnitureModelPart.dynamic(MaterialRole.DYE_GLASS, 0f, 0.36f, 0f, 0.24f, 0.26f, 0.24f)
                ),
                null, 1.0f,
                List.of(
                        RecipeIngredient.vanilla("GOLD_INGOT", "金錠", 4),
                        RecipeIngredient.vanilla("AMETHYST_SHARD", "紫水晶碎片", 4),
                        RecipeIngredient.vanilla("GLOWSTONE", "螢石", 2)
                )
        );
    }

    // ==================== 庭院與綠植 (4) ====================

    private static FurnitureDefinition gardenBench() {
        return new FurnitureDefinition(
                "garden_bench",
                "SFU_FURN_GARDEN_BENCH",
                "庭園木長椅",
                FurnitureCategory.GARDEN,
                "OAK_FENCE",
                "鐵藝腳架與實木條板組成的戶外雙人長椅，適合公園與花園步道",
                FurniturePlacementType.SOLID_BARRIER,
                CELL_2X1,
                null, 0, false,
                List.of(new LocalVec3(0.10f, 0.44f, 0.05f), new LocalVec3(0.90f, 0.44f, 0.05f)),
                List.of(),
                false, false, false, false, false,
                true, false, FurnitureWoodType.SPRUCE, FurnitureDyeColor.BROWN,
                List.of(
                        // 左右鍛鐵支腳
                        FurnitureModelPart.block("DEEPSLATE_TILES", -0.34f, 0.24f, 0f, 0.10f, 0.48f, 0.64f),
                        FurnitureModelPart.block("DEEPSLATE_TILES", 1.34f, 0.24f, 0f, 0.10f, 0.48f, 0.64f),
                        // 雙條實木座板
                        FurnitureModelPart.dynamic(MaterialRole.WOOD_PLANKS, 0.50f, 0.46f, 0.12f, 1.88f, 0.08f, 0.24f),
                        FurnitureModelPart.dynamic(MaterialRole.WOOD_PLANKS, 0.50f, 0.46f, -0.14f, 1.88f, 0.08f, 0.24f),
                        // 雙條斜向靠背
                        FurnitureModelPart.dynamicRot(MaterialRole.WOOD_PLANKS, 0.50f, 0.72f, -0.30f, 1.88f, 0.16f, 0.08f, -12f, 0f, 0f),
                        FurnitureModelPart.dynamicRot(MaterialRole.WOOD_PLANKS, 0.50f, 0.94f, -0.34f, 1.88f, 0.16f, 0.08f, -12f, 0f, 0f)
                ),
                null, 1.0f,
                List.of(
                        RecipeIngredient.vanilla("OAK_PLANKS", "橡木木板", 8),
                        RecipeIngredient.vanilla("IRON_INGOT", "鐵錠", 2)
                )
        );
    }

    private static FurnitureDefinition picnicTable() {
        return new FurnitureDefinition(
                "picnic_table",
                "SFU_FURN_PICNIC_TABLE",
                "戶外野餐桌",
                FurnitureCategory.GARDEN,
                "CAMPFIRE",
                "結合桌面 2 格食物展示與前後雙人座位的戶外實木野餐桌",
                FurniturePlacementType.SOLID_BARRIER,
                CELL_2X1,
                null, 0, false,
                List.of(new LocalVec3(0.50f, 0.44f, 0.56f), new LocalVec3(0.50f, 0.44f, -0.56f)),
                List.of(
                        new DisplaySlotSpec("桌面左位", 0.10f, 0.88f, 0f, 0.42f, true),
                        new DisplaySlotSpec("桌面右位", 0.90f, 0.88f, 0f, 0.42f, true)
                ),
                false, false, false, false, false,
                true, false, FurnitureWoodType.OAK, FurnitureDyeColor.WHITE,
                List.of(
                        // A 字形支架
                        FurnitureModelPart.dynamicRot(MaterialRole.WOOD_LOG, -0.22f, 0.40f, 0f, 0.10f, 0.82f, 0.12f, 22f, 0f, 0f),
                        FurnitureModelPart.dynamicRot(MaterialRole.WOOD_LOG, -0.22f, 0.40f, 0f, 0.10f, 0.82f, 0.12f, -22f, 0f, 0f),
                        FurnitureModelPart.dynamicRot(MaterialRole.WOOD_LOG, 1.22f, 0.40f, 0f, 0.10f, 0.82f, 0.12f, 22f, 0f, 0f),
                        FurnitureModelPart.dynamicRot(MaterialRole.WOOD_LOG, 1.22f, 0.40f, 0f, 0.10f, 0.82f, 0.12f, -22f, 0f, 0f),
                        // 桌面與前後兩側長條坐板
                        FurnitureModelPart.dynamic(MaterialRole.WOOD_PLANKS, 0.50f, 0.80f, 0f, 1.90f, 0.10f, 0.72f),
                        FurnitureModelPart.dynamic(MaterialRole.WOOD_PLANKS, 0.50f, 0.42f, 0.56f, 1.86f, 0.08f, 0.28f),
                        FurnitureModelPart.dynamic(MaterialRole.WOOD_PLANKS, 0.50f, 0.42f, -0.56f, 1.86f, 0.08f, 0.28f)
                ),
                null, 1.0f,
                List.of(
                        RecipeIngredient.vanilla("OAK_PLANKS", "橡木木板", 12),
                        RecipeIngredient.vanilla("OAK_LOG", "橡木原木", 4)
                )
        );
    }

    private static FurnitureDefinition largePlanter() {
        return new FurnitureDefinition(
                "large_planter",
                "SFU_FURN_LARGE_PLANTER",
                "典雅大花盆",
                FurnitureCategory.GARDEN,
                "FLOWER_POT",
                "可插入任意原版花朵、樹苗、蕨類或菌類並即時立體呈現的大型裝飾花盆",
                FurniturePlacementType.SOLID_BARRIER,
                CELL_1X1,
                null, 0, false,
                List.of(),
                List.of(new DisplaySlotSpec("花盆植栽", 0f, 0.58f, 0f, 0.75f, false)),
                false, true, false, false, false,
                true, true, FurnitureWoodType.OAK, FurnitureDyeColor.ORANGE,
                List.of(
                        // 陶土盆身與木質外飾邊框
                        FurnitureModelPart.dynamic(MaterialRole.DYE_TERRACOTTA, 0f, 0.28f, 0f, 0.66f, 0.56f, 0.66f),
                        FurnitureModelPart.dynamic(MaterialRole.WOOD_PLANKS, 0f, 0.56f, 0f, 0.76f, 0.10f, 0.76f),
                        // 盆內土壤
                        FurnitureModelPart.block("PODZOL", 0f, 0.54f, 0f, 0.56f, 0.08f, 0.56f)
                ),
                null, 1.0f,
                List.of(
                        RecipeIngredient.vanilla("TERRACOTTA", "陶土", 4),
                        RecipeIngredient.vanilla("DIRT", "泥土", 2),
                        RecipeIngredient.vanilla("OAK_PLANKS", "橡木木板", 2)
                )
        );
    }

    private static FurnitureDefinition stoneLantern() {
        return new FurnitureDefinition(
                "stone_lantern",
                "SFU_FURN_STONE_LANTERN",
                "庭院石燈籠",
                FurnitureCategory.GARDEN,
                "STONE_BRICKS",
                "日式石雕庭園燈籠，點擊開關真實亮度 12 暖光與微光粒子",
                FurniturePlacementType.SOLID_WITH_LIGHT,
                CELL_1X2,
                new GridOffset(0, 1, 0), 12, true,
                List.of(),
                List.of(),
                false, false, false, false, false,
                false, true, FurnitureWoodType.OAK, FurnitureDyeColor.YELLOW,
                List.of(
                        // 石底座、立柱與燈台
                        FurnitureModelPart.block("MOSSY_STONE_BRICKS", 0f, 0.10f, 0f, 0.64f, 0.20f, 0.64f),
                        FurnitureModelPart.block("STONE_BRICKS", 0f, 0.50f, 0f, 0.30f, 0.64f, 0.30f),
                        FurnitureModelPart.block("STONE_BRICKS", 0f, 0.88f, 0f, 0.56f, 0.12f, 0.56f),
                        // 燈室與四小角柱
                        FurnitureModelPart.lampCore(0f, 1.12f, 0f, 0.34f, 0.36f, 0.34f),
                        FurnitureModelPart.block("DEEPSLATE_BRICKS", -0.18f, 1.12f, -0.18f, 0.08f, 0.38f, 0.08f),
                        FurnitureModelPart.block("DEEPSLATE_BRICKS", 0.18f, 1.12f, -0.18f, 0.08f, 0.38f, 0.08f),
                        FurnitureModelPart.block("DEEPSLATE_BRICKS", -0.18f, 1.12f, 0.18f, 0.08f, 0.38f, 0.08f),
                        FurnitureModelPart.block("DEEPSLATE_BRICKS", 0.18f, 1.12f, 0.18f, 0.08f, 0.38f, 0.08f),
                        // 石笠屋頂與寶珠
                        FurnitureModelPart.block("MOSSY_STONE_BRICKS", 0f, 1.38f, 0f, 0.78f, 0.16f, 0.78f),
                        FurnitureModelPart.block("STONE_BRICKS", 0f, 1.52f, 0f, 0.44f, 0.12f, 0.44f),
                        FurnitureModelPart.block("STONE_BRICKS", 0f, 1.63f, 0f, 0.18f, 0.12f, 0.18f)
                ),
                null, 1.0f,
                List.of(
                        RecipeIngredient.vanilla("STONE_BRICKS", "石磚", 8),
                        RecipeIngredient.vanilla("LANTERN", "燈籠", 1)
                )
        );
    }
}
