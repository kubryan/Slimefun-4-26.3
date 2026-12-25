package com.kubryan.sfutilitybridge.wool;

import org.bukkit.DyeColor;
import org.bukkit.Material;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.MultipleFacing;
import org.bukkit.block.data.Waterlogged;
import org.bukkit.block.data.type.Candle;
import org.bukkit.block.data.type.Slab;
import org.bukkit.block.data.type.Stairs;
import org.bukkit.inventory.EquipmentSlot;
import org.jetbrains.annotations.Nullable;

import java.util.EnumMap;
import java.util.Map;
import java.util.Set;

/**
 * 原地染色純邏輯對照表（支援 Paper 26.3 全 16 色）：
 * <ul>
 *     <li>{@link DyeCategory#WOOL}：完整羊毛、羊毛半磚、羊毛樓梯</li>
 *     <li>{@link DyeCategory#CARPET}：地毯</li>
 *     <li>{@link DyeCategory#GLASS}：染色玻璃／普通玻璃、染色玻璃片／普通玻璃片</li>
 *     <li>{@link DyeCategory#CANDLE}：染色蠟燭／原色蠟燭</li>
 * </ul>
 * 不含陶土、混凝土、混凝土粉末、床、旗幟、潛影盒與蠟燭蛋糕。
 */
public final class WoolDyeCatalog {

    public enum DyeCategory {
        WOOL("wool"),
        CARPET("carpet"),
        GLASS("glass"),
        CANDLE("candle");

        private final String configKey;

        DyeCategory(String configKey) {
            this.configKey = configKey;
        }

        public String configKey() {
            return configKey;
        }
    }

    public enum WoolShape {
        BLOCK(DyeCategory.WOOL),
        SLAB(DyeCategory.WOOL),
        STAIRS(DyeCategory.WOOL),
        CARPET(DyeCategory.CARPET),
        GLASS(DyeCategory.GLASS),
        GLASS_PANE(DyeCategory.GLASS),
        CANDLE(DyeCategory.CANDLE);

        private final DyeCategory category;

        WoolShape(DyeCategory category) {
            this.category = category;
        }

        public DyeCategory category() {
            return category;
        }
    }

    /** {@code color} 為 {@code null} 時代表未染色之原版基底方塊（普通玻璃／玻璃片／原色蠟燭）。 */
    public record WoolInfo(@Nullable DyeColor color, WoolShape shape) {
        public DyeCategory category() {
            return shape.category();
        }
    }

    public record DyeAction(EquipmentSlot hand, DyeColor targetColor, Material targetMaterial, DyeCategory category) {
    }

    private static final Map<Material, DyeColor> DYE_TO_COLOR = new EnumMap<>(Material.class);
    private static final Map<Material, WoolInfo> BLOCK_INFO = new EnumMap<>(Material.class);
    private static final Map<DyeColor, Map<WoolShape, Material>> TARGET_MAP = new EnumMap<>(DyeColor.class);

    static {
        for (DyeColor color : DyeColor.values()) {
            TARGET_MAP.put(color, new EnumMap<>(WoolShape.class));
        }
        registerColor(DyeColor.WHITE, Material.WHITE_DYE, Material.WHITE_WOOL, Material.WHITE_WOOL_SLAB, Material.WHITE_WOOL_STAIRS,
                Material.WHITE_CARPET, Material.WHITE_STAINED_GLASS, Material.WHITE_STAINED_GLASS_PANE, Material.WHITE_CANDLE);
        registerColor(DyeColor.ORANGE, Material.ORANGE_DYE, Material.ORANGE_WOOL, Material.ORANGE_WOOL_SLAB, Material.ORANGE_WOOL_STAIRS,
                Material.ORANGE_CARPET, Material.ORANGE_STAINED_GLASS, Material.ORANGE_STAINED_GLASS_PANE, Material.ORANGE_CANDLE);
        registerColor(DyeColor.MAGENTA, Material.MAGENTA_DYE, Material.MAGENTA_WOOL, Material.MAGENTA_WOOL_SLAB, Material.MAGENTA_WOOL_STAIRS,
                Material.MAGENTA_CARPET, Material.MAGENTA_STAINED_GLASS, Material.MAGENTA_STAINED_GLASS_PANE, Material.MAGENTA_CANDLE);
        registerColor(DyeColor.LIGHT_BLUE, Material.LIGHT_BLUE_DYE, Material.LIGHT_BLUE_WOOL, Material.LIGHT_BLUE_WOOL_SLAB, Material.LIGHT_BLUE_WOOL_STAIRS,
                Material.LIGHT_BLUE_CARPET, Material.LIGHT_BLUE_STAINED_GLASS, Material.LIGHT_BLUE_STAINED_GLASS_PANE, Material.LIGHT_BLUE_CANDLE);
        registerColor(DyeColor.YELLOW, Material.YELLOW_DYE, Material.YELLOW_WOOL, Material.YELLOW_WOOL_SLAB, Material.YELLOW_WOOL_STAIRS,
                Material.YELLOW_CARPET, Material.YELLOW_STAINED_GLASS, Material.YELLOW_STAINED_GLASS_PANE, Material.YELLOW_CANDLE);
        registerColor(DyeColor.LIME, Material.LIME_DYE, Material.LIME_WOOL, Material.LIME_WOOL_SLAB, Material.LIME_WOOL_STAIRS,
                Material.LIME_CARPET, Material.LIME_STAINED_GLASS, Material.LIME_STAINED_GLASS_PANE, Material.LIME_CANDLE);
        registerColor(DyeColor.PINK, Material.PINK_DYE, Material.PINK_WOOL, Material.PINK_WOOL_SLAB, Material.PINK_WOOL_STAIRS,
                Material.PINK_CARPET, Material.PINK_STAINED_GLASS, Material.PINK_STAINED_GLASS_PANE, Material.PINK_CANDLE);
        registerColor(DyeColor.GRAY, Material.GRAY_DYE, Material.GRAY_WOOL, Material.GRAY_WOOL_SLAB, Material.GRAY_WOOL_STAIRS,
                Material.GRAY_CARPET, Material.GRAY_STAINED_GLASS, Material.GRAY_STAINED_GLASS_PANE, Material.GRAY_CANDLE);
        registerColor(DyeColor.LIGHT_GRAY, Material.LIGHT_GRAY_DYE, Material.LIGHT_GRAY_WOOL, Material.LIGHT_GRAY_WOOL_SLAB, Material.LIGHT_GRAY_WOOL_STAIRS,
                Material.LIGHT_GRAY_CARPET, Material.LIGHT_GRAY_STAINED_GLASS, Material.LIGHT_GRAY_STAINED_GLASS_PANE, Material.LIGHT_GRAY_CANDLE);
        registerColor(DyeColor.CYAN, Material.CYAN_DYE, Material.CYAN_WOOL, Material.CYAN_WOOL_SLAB, Material.CYAN_WOOL_STAIRS,
                Material.CYAN_CARPET, Material.CYAN_STAINED_GLASS, Material.CYAN_STAINED_GLASS_PANE, Material.CYAN_CANDLE);
        registerColor(DyeColor.PURPLE, Material.PURPLE_DYE, Material.PURPLE_WOOL, Material.PURPLE_WOOL_SLAB, Material.PURPLE_WOOL_STAIRS,
                Material.PURPLE_CARPET, Material.PURPLE_STAINED_GLASS, Material.PURPLE_STAINED_GLASS_PANE, Material.PURPLE_CANDLE);
        registerColor(DyeColor.BLUE, Material.BLUE_DYE, Material.BLUE_WOOL, Material.BLUE_WOOL_SLAB, Material.BLUE_WOOL_STAIRS,
                Material.BLUE_CARPET, Material.BLUE_STAINED_GLASS, Material.BLUE_STAINED_GLASS_PANE, Material.BLUE_CANDLE);
        registerColor(DyeColor.BROWN, Material.BROWN_DYE, Material.BROWN_WOOL, Material.BROWN_WOOL_SLAB, Material.BROWN_WOOL_STAIRS,
                Material.BROWN_CARPET, Material.BROWN_STAINED_GLASS, Material.BROWN_STAINED_GLASS_PANE, Material.BROWN_CANDLE);
        registerColor(DyeColor.GREEN, Material.GREEN_DYE, Material.GREEN_WOOL, Material.GREEN_WOOL_SLAB, Material.GREEN_WOOL_STAIRS,
                Material.GREEN_CARPET, Material.GREEN_STAINED_GLASS, Material.GREEN_STAINED_GLASS_PANE, Material.GREEN_CANDLE);
        registerColor(DyeColor.RED, Material.RED_DYE, Material.RED_WOOL, Material.RED_WOOL_SLAB, Material.RED_WOOL_STAIRS,
                Material.RED_CARPET, Material.RED_STAINED_GLASS, Material.RED_STAINED_GLASS_PANE, Material.RED_CANDLE);
        registerColor(DyeColor.BLACK, Material.BLACK_DYE, Material.BLACK_WOOL, Material.BLACK_WOOL_SLAB, Material.BLACK_WOOL_STAIRS,
                Material.BLACK_CARPET, Material.BLACK_STAINED_GLASS, Material.BLACK_STAINED_GLASS_PANE, Material.BLACK_CANDLE);

        // 允許未染色的原版基底方塊直接染成 16 色
        BLOCK_INFO.put(Material.GLASS, new WoolInfo(null, WoolShape.GLASS));
        BLOCK_INFO.put(Material.GLASS_PANE, new WoolInfo(null, WoolShape.GLASS_PANE));
        BLOCK_INFO.put(Material.CANDLE, new WoolInfo(null, WoolShape.CANDLE));
    }

    private WoolDyeCatalog() {
    }

    private static void registerColor(
            DyeColor color,
            Material dye,
            Material wool,
            Material woolSlab,
            Material woolStairs,
            Material carpet,
            Material glass,
            Material glassPane,
            Material candle
    ) {
        DYE_TO_COLOR.put(dye, color);
        registerShape(color, WoolShape.BLOCK, wool);
        registerShape(color, WoolShape.SLAB, woolSlab);
        registerShape(color, WoolShape.STAIRS, woolStairs);
        registerShape(color, WoolShape.CARPET, carpet);
        registerShape(color, WoolShape.GLASS, glass);
        registerShape(color, WoolShape.GLASS_PANE, glassPane);
        registerShape(color, WoolShape.CANDLE, candle);
    }

    private static void registerShape(DyeColor color, WoolShape shape, Material mat) {
        BLOCK_INFO.put(mat, new WoolInfo(color, shape));
        TARGET_MAP.get(color).put(shape, mat);
    }

    public static @Nullable DyeColor dyeToColor(@Nullable Material material) {
        return material == null ? null : DYE_TO_COLOR.get(material);
    }

    public static @Nullable WoolInfo woolInfo(@Nullable Material material) {
        return material == null ? null : BLOCK_INFO.get(material);
    }

    public static @Nullable Material targetMaterial(@Nullable DyeColor color, @Nullable WoolShape shape) {
        if (color == null || shape == null) {
            return null;
        }
        Map<WoolShape, Material> byShape = TARGET_MAP.get(color);
        return byShape == null ? null : byShape.get(shape);
    }

    /**
     * 解析雙手右鍵染色行為（預設開啟全部分類）。
     */
    public static @Nullable DyeAction resolveInteraction(
            @Nullable Material blockType,
            @Nullable Material mainHandType,
            @Nullable Material offHandType,
            @Nullable EquipmentSlot eventHand
    ) {
        return resolveInteraction(blockType, mainHandType, offHandType, eventHand, Set.of(DyeCategory.values()));
    }

    /**
     * 解析雙手右鍵染色行為（支援分項分類開關、主手優先、副手備援、同色略過、未染色基底方塊直染）。
     */
    public static @Nullable DyeAction resolveInteraction(
            @Nullable Material blockType,
            @Nullable Material mainHandType,
            @Nullable Material offHandType,
            @Nullable EquipmentSlot eventHand,
            Set<DyeCategory> enabledCategories
    ) {
        if (eventHand != EquipmentSlot.HAND && eventHand != EquipmentSlot.OFF_HAND) {
            return null;
        }
        WoolInfo info = woolInfo(blockType);
        if (info == null || enabledCategories == null || !enabledCategories.contains(info.category())) {
            return null;
        }
        DyeColor mainDye = dyeToColor(mainHandType);
        DyeColor chosenDye;
        if (eventHand == EquipmentSlot.HAND) {
            chosenDye = mainDye;
        } else {
            if (mainDye != null) {
                return null;
            }
            chosenDye = dyeToColor(offHandType);
        }
        if (chosenDye == null || chosenDye == info.color()) {
            return null;
        }
        Material target = targetMaterial(chosenDye, info.shape());
        return target == null ? null : new DyeAction(eventHand, chosenDye, target, info.category());
    }

    /**
     * 將舊方塊的 BlockData 狀態完整套回目標顏色的新 BlockData：
     * <ul>
     *     <li>半磚：{@code type}、{@code waterlogged}</li>
     *     <li>樓梯：{@code facing}、{@code half}、{@code shape}、{@code waterlogged}</li>
     *     <li>玻璃片：{@code faces}（四向連接）與 {@code waterlogged}</li>
     *     <li>蠟燭：{@code candles}（根數）、{@code lit}（點燃）與 {@code waterlogged}</li>
     * </ul>
     */
    public static void applyPreservedState(BlockData oldData, BlockData newData) {
        if (oldData instanceof Slab oldSlab && newData instanceof Slab newSlab) {
            newSlab.setType(oldSlab.getType());
            newSlab.setWaterlogged(oldSlab.isWaterlogged());
        } else if (oldData instanceof Stairs oldStairs && newData instanceof Stairs newStairs) {
            newStairs.setFacing(oldStairs.getFacing());
            newStairs.setHalf(oldStairs.getHalf());
            newStairs.setShape(oldStairs.getShape());
            newStairs.setWaterlogged(oldStairs.isWaterlogged());
        } else if (oldData instanceof Candle oldCandle && newData instanceof Candle newCandle) {
            newCandle.setCandles(oldCandle.getCandles());
            newCandle.setLit(oldCandle.isLit());
            newCandle.setWaterlogged(oldCandle.isWaterlogged());
        } else if (oldData instanceof MultipleFacing oldMf && newData instanceof MultipleFacing newMf) {
            Set<BlockFace> activeFaces = oldMf.getFaces();
            for (BlockFace face : newMf.getAllowedFaces()) {
                newMf.setFace(face, activeFaces.contains(face));
            }
            if (oldData instanceof Waterlogged oldW && newData instanceof Waterlogged newW) {
                newW.setWaterlogged(oldW.isWaterlogged());
            }
        }
    }
}
