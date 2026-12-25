package com.kubryan.sfutilitybridge.wool;

import org.bukkit.DyeColor;
import org.bukkit.Material;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.Bisected;
import org.bukkit.block.data.MultipleFacing;
import org.bukkit.block.data.Waterlogged;
import org.bukkit.block.data.type.Candle;
import org.bukkit.block.data.type.Slab;
import org.bukkit.block.data.type.Stairs;
import org.bukkit.inventory.EquipmentSlot;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class WoolDyeCatalogTest {

    @Test
    void mapsAllSixteenColorsAndSevenShapes() {
        for (DyeColor color : DyeColor.values()) {
            Material dye = Material.valueOf(color.name() + "_DYE");
            Material block = Material.valueOf(color.name() + "_WOOL");
            Material slab = Material.valueOf(color.name() + "_WOOL_SLAB");
            Material stairs = Material.valueOf(color.name() + "_WOOL_STAIRS");
            Material carpet = Material.valueOf(color.name() + "_CARPET");
            Material glass = Material.valueOf(color.name() + "_STAINED_GLASS");
            Material pane = Material.valueOf(color.name() + "_STAINED_GLASS_PANE");
            Material candle = Material.valueOf(color.name() + "_CANDLE");

            assertEquals(color, WoolDyeCatalog.dyeToColor(dye));
            assertEquals(new WoolDyeCatalog.WoolInfo(color, WoolDyeCatalog.WoolShape.BLOCK), WoolDyeCatalog.woolInfo(block));
            assertEquals(new WoolDyeCatalog.WoolInfo(color, WoolDyeCatalog.WoolShape.SLAB), WoolDyeCatalog.woolInfo(slab));
            assertEquals(new WoolDyeCatalog.WoolInfo(color, WoolDyeCatalog.WoolShape.STAIRS), WoolDyeCatalog.woolInfo(stairs));
            assertEquals(new WoolDyeCatalog.WoolInfo(color, WoolDyeCatalog.WoolShape.CARPET), WoolDyeCatalog.woolInfo(carpet));
            assertEquals(new WoolDyeCatalog.WoolInfo(color, WoolDyeCatalog.WoolShape.GLASS), WoolDyeCatalog.woolInfo(glass));
            assertEquals(new WoolDyeCatalog.WoolInfo(color, WoolDyeCatalog.WoolShape.GLASS_PANE), WoolDyeCatalog.woolInfo(pane));
            assertEquals(new WoolDyeCatalog.WoolInfo(color, WoolDyeCatalog.WoolShape.CANDLE), WoolDyeCatalog.woolInfo(candle));

            assertEquals(block, WoolDyeCatalog.targetMaterial(color, WoolDyeCatalog.WoolShape.BLOCK));
            assertEquals(slab, WoolDyeCatalog.targetMaterial(color, WoolDyeCatalog.WoolShape.SLAB));
            assertEquals(stairs, WoolDyeCatalog.targetMaterial(color, WoolDyeCatalog.WoolShape.STAIRS));
            assertEquals(carpet, WoolDyeCatalog.targetMaterial(color, WoolDyeCatalog.WoolShape.CARPET));
            assertEquals(glass, WoolDyeCatalog.targetMaterial(color, WoolDyeCatalog.WoolShape.GLASS));
            assertEquals(pane, WoolDyeCatalog.targetMaterial(color, WoolDyeCatalog.WoolShape.GLASS_PANE));
            assertEquals(candle, WoolDyeCatalog.targetMaterial(color, WoolDyeCatalog.WoolShape.CANDLE));
        }
    }

    @Test
    void allowsUncoloredGlassPaneAndCandleDirectDyeing() {
        assertEquals(
                new WoolDyeCatalog.DyeAction(EquipmentSlot.HAND, DyeColor.LIGHT_BLUE,
                        Material.LIGHT_BLUE_STAINED_GLASS, WoolDyeCatalog.DyeCategory.GLASS),
                WoolDyeCatalog.resolveInteraction(Material.GLASS, Material.LIGHT_BLUE_DYE, Material.AIR, EquipmentSlot.HAND)
        );
        assertEquals(
                new WoolDyeCatalog.DyeAction(EquipmentSlot.HAND, DyeColor.YELLOW,
                        Material.YELLOW_STAINED_GLASS_PANE, WoolDyeCatalog.DyeCategory.GLASS),
                WoolDyeCatalog.resolveInteraction(Material.GLASS_PANE, Material.YELLOW_DYE, Material.AIR, EquipmentSlot.HAND)
        );
        assertEquals(
                new WoolDyeCatalog.DyeAction(EquipmentSlot.OFF_HAND, DyeColor.PURPLE,
                        Material.PURPLE_CANDLE, WoolDyeCatalog.DyeCategory.CANDLE),
                WoolDyeCatalog.resolveInteraction(Material.CANDLE, Material.AIR, Material.PURPLE_DYE, EquipmentSlot.OFF_HAND)
        );
    }

    @Test
    void rejectsExcludedBlocksAndRespectsCategoryToggles() {
        assertNull(WoolDyeCatalog.woolInfo(Material.RED_TERRACOTTA));
        assertNull(WoolDyeCatalog.woolInfo(Material.RED_CONCRETE));
        assertNull(WoolDyeCatalog.woolInfo(Material.RED_CONCRETE_POWDER));
        assertNull(WoolDyeCatalog.woolInfo(Material.RED_BED));
        assertNull(WoolDyeCatalog.woolInfo(Material.RED_BANNER));
        assertNull(WoolDyeCatalog.woolInfo(Material.RED_SHULKER_BOX));
        assertNull(WoolDyeCatalog.woolInfo(Material.CANDLE_CAKE));
        assertNull(WoolDyeCatalog.woolInfo(Material.RED_CANDLE_CAKE));
        assertNull(WoolDyeCatalog.dyeToColor(Material.STICK));
        assertNull(WoolDyeCatalog.dyeToColor(Material.AIR));

        Set<WoolDyeCatalog.DyeCategory> onlyWoolAndCandle = Set.of(
                WoolDyeCatalog.DyeCategory.WOOL, WoolDyeCatalog.DyeCategory.CANDLE);
        assertNotNull(WoolDyeCatalog.resolveInteraction(
                Material.WHITE_WOOL, Material.RED_DYE, Material.AIR, EquipmentSlot.HAND, onlyWoolAndCandle));
        assertNotNull(WoolDyeCatalog.resolveInteraction(
                Material.CANDLE, Material.RED_DYE, Material.AIR, EquipmentSlot.HAND, onlyWoolAndCandle));
        assertNull(WoolDyeCatalog.resolveInteraction(
                Material.WHITE_CARPET, Material.RED_DYE, Material.AIR, EquipmentSlot.HAND, onlyWoolAndCandle));
        assertNull(WoolDyeCatalog.resolveInteraction(
                Material.GLASS, Material.RED_DYE, Material.AIR, EquipmentSlot.HAND, onlyWoolAndCandle));
    }

    @Test
    void enforcesMainHandPriorityOffHandFallbackAndSameColorSkip() {
        assertNull(WoolDyeCatalog.resolveInteraction(
                Material.RED_WOOL, Material.RED_DYE, Material.AIR, EquipmentSlot.HAND));
        assertNull(WoolDyeCatalog.resolveInteraction(
                Material.BLUE_CARPET, Material.BLUE_DYE, Material.AIR, EquipmentSlot.HAND));

        assertEquals(
                new WoolDyeCatalog.DyeAction(EquipmentSlot.HAND, DyeColor.RED, Material.RED_WOOL, WoolDyeCatalog.DyeCategory.WOOL),
                WoolDyeCatalog.resolveInteraction(Material.WHITE_WOOL, Material.RED_DYE, Material.BLUE_DYE, EquipmentSlot.HAND)
        );
        assertNull(WoolDyeCatalog.resolveInteraction(
                Material.WHITE_WOOL, Material.RED_DYE, Material.BLUE_DYE, EquipmentSlot.OFF_HAND));

        assertNull(WoolDyeCatalog.resolveInteraction(
                Material.WHITE_WOOL, Material.AIR, Material.CYAN_DYE, EquipmentSlot.HAND));
        assertEquals(
                new WoolDyeCatalog.DyeAction(EquipmentSlot.OFF_HAND, DyeColor.CYAN, Material.CYAN_WOOL, WoolDyeCatalog.DyeCategory.WOOL),
                WoolDyeCatalog.resolveInteraction(Material.WHITE_WOOL, Material.AIR, Material.CYAN_DYE, EquipmentSlot.OFF_HAND)
        );
    }

    @Test
    void preservesSlabStairsGlassPaneAndCandleBlockDataStates() {
        // 1. Slab
        Map<String, Object> oldSlabState = new HashMap<>(Map.of("type", Slab.Type.DOUBLE, "waterlogged", true));
        Map<String, Object> newSlabState = new HashMap<>(Map.of("type", Slab.Type.BOTTOM, "waterlogged", false));
        WoolDyeCatalog.applyPreservedState(mockBlockData(oldSlabState, Slab.class), mockBlockData(newSlabState, Slab.class));
        assertEquals(Slab.Type.DOUBLE, newSlabState.get("type"));
        assertEquals(true, newSlabState.get("waterlogged"));

        // 2. Stairs
        Map<String, Object> oldStairsState = new HashMap<>(Map.of(
                "facing", BlockFace.EAST, "half", Bisected.Half.TOP,
                "shape", Stairs.Shape.INNER_RIGHT, "waterlogged", true));
        Map<String, Object> newStairsState = new HashMap<>(Map.of(
                "facing", BlockFace.NORTH, "half", Bisected.Half.BOTTOM,
                "shape", Stairs.Shape.STRAIGHT, "waterlogged", false));
        WoolDyeCatalog.applyPreservedState(mockBlockData(oldStairsState, Stairs.class), mockBlockData(newStairsState, Stairs.class));
        assertEquals(BlockFace.EAST, newStairsState.get("facing"));
        assertEquals(Bisected.Half.TOP, newStairsState.get("half"));
        assertEquals(Stairs.Shape.INNER_RIGHT, newStairsState.get("shape"));
        assertEquals(true, newStairsState.get("waterlogged"));

        // 3. Candle (candles, lit, waterlogged)
        Map<String, Object> oldCandleState = new HashMap<>(Map.of("candles", 4, "lit", true, "waterlogged", false));
        Map<String, Object> newCandleState = new HashMap<>(Map.of("candles", 1, "lit", false, "waterlogged", true));
        WoolDyeCatalog.applyPreservedState(mockBlockData(oldCandleState, Candle.class), mockBlockData(newCandleState, Candle.class));
        assertEquals(4, newCandleState.get("candles"));
        assertEquals(true, newCandleState.get("lit"));
        assertEquals(false, newCandleState.get("waterlogged"));

        // 4. Glass Pane (MultipleFacing + Waterlogged)
        Set<BlockFace> allowed = Set.of(BlockFace.NORTH, BlockFace.SOUTH, BlockFace.EAST, BlockFace.WEST);
        Map<String, Object> oldPaneState = new HashMap<>(Map.of(
                "faces", new HashSet<>(Set.of(BlockFace.NORTH, BlockFace.EAST)),
                "allowedFaces", allowed,
                "waterlogged", true));
        Map<String, Object> newPaneState = new HashMap<>(Map.of(
                "faces", new HashSet<BlockFace>(),
                "allowedFaces", allowed,
                "waterlogged", false));
        WoolDyeCatalog.applyPreservedState(
                mockBlockData(oldPaneState, MultipleFacing.class, Waterlogged.class),
                mockBlockData(newPaneState, MultipleFacing.class, Waterlogged.class));
        assertEquals(Set.of(BlockFace.NORTH, BlockFace.EAST), newPaneState.get("faces"));
        assertEquals(true, newPaneState.get("waterlogged"));
    }

    @SuppressWarnings("unchecked")
    private static <T> T mockBlockData(Map<String, Object> state, Class<?>... interfaces) {
        return (T) Proxy.newProxyInstance(
                interfaces[0].getClassLoader(),
                interfaces,
                (proxy, method, args) -> switch (method.getName()) {
                    case "getType" -> state.get("type");
                    case "setType" -> { state.put("type", args[0]); yield null; }
                    case "getFacing" -> state.get("facing");
                    case "setFacing" -> { state.put("facing", args[0]); yield null; }
                    case "getHalf" -> state.get("half");
                    case "setHalf" -> { state.put("half", args[0]); yield null; }
                    case "getShape" -> state.get("shape");
                    case "setShape" -> { state.put("shape", args[0]); yield null; }
                    case "getCandles" -> state.get("candles");
                    case "setCandles" -> { state.put("candles", args[0]); yield null; }
                    case "isLit" -> state.get("lit");
                    case "setLit" -> { state.put("lit", args[0]); yield null; }
                    case "isWaterlogged" -> state.get("waterlogged");
                    case "setWaterlogged" -> { state.put("waterlogged", args[0]); yield null; }
                    case "getFaces" -> state.get("faces");
                    case "getAllowedFaces" -> state.get("allowedFaces");
                    case "setFace" -> {
                        Set<BlockFace> faces = (Set<BlockFace>) state.get("faces");
                        if (Boolean.TRUE.equals(args[1])) faces.add((BlockFace) args[0]);
                        else faces.remove((BlockFace) args[0]);
                        yield null;
                    }
                    default -> throw new UnsupportedOperationException(method.getName());
                }
        );
    }
}
