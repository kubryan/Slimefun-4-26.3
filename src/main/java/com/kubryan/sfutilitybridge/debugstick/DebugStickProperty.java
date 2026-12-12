package com.kubryan.sfutilitybridge.debugstick;

import org.bukkit.block.BlockFace;
import org.bukkit.block.data.Bisected;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.Directional;
import org.bukkit.block.data.FaceAttachable;
import org.bukkit.block.data.Hangable;
import org.bukkit.block.data.Lightable;
import org.bukkit.block.data.MultipleFacing;
import org.bukkit.block.data.Openable;
import org.bukkit.block.data.Orientable;
import org.bukkit.block.data.Rail;
import org.bukkit.block.data.Rotatable;
import org.bukkit.block.data.type.Door;
import org.bukkit.block.data.type.Slab;
import org.bukkit.block.data.type.Stairs;
import org.bukkit.block.data.type.Wall;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Function;

/**
 * 生存安全方塊狀態屬性封裝：
 * 僅收錄純建築外觀屬性（朝向、軸向、樓梯形狀、半磚上下、柵欄／牆連接、開合、亮滅、懸掛、16 方向旋轉、鐵軌形狀），
 * 嚴格排除任何可能造成刷物或破壞平衡的屬性（雙層半磚、農作物年齡、含水、紅石充能、蠟燭數量、蛋糕等）。
 */
public final class DebugStickProperty {

    private static final List<BlockFace> HORIZONTAL_FACES = List.of(
            BlockFace.NORTH, BlockFace.EAST, BlockFace.SOUTH, BlockFace.WEST
    );

    private static final List<BlockFace> ROTATABLE_16_FACES = List.of(
            BlockFace.SOUTH, BlockFace.SOUTH_SOUTH_WEST, BlockFace.SOUTH_WEST, BlockFace.WEST_SOUTH_WEST,
            BlockFace.WEST, BlockFace.WEST_NORTH_WEST, BlockFace.NORTH_WEST, BlockFace.NORTH_NORTH_WEST,
            BlockFace.NORTH, BlockFace.NORTH_NORTH_EAST, BlockFace.NORTH_EAST, BlockFace.EAST_NORTH_EAST,
            BlockFace.EAST, BlockFace.EAST_SOUTH_EAST, BlockFace.SOUTH_EAST, BlockFace.SOUTH_SOUTH_EAST
    );

    private final String id;
    private final String displayName;
    private final Function<BlockData, String> valueFormatter;
    private final BiConsumer<BlockData, Boolean> cycler;

    private DebugStickProperty(
            String id,
            String displayName,
            Function<BlockData, String> valueFormatter,
            BiConsumer<BlockData, Boolean> cycler
    ) {
        this.id = id;
        this.displayName = displayName;
        this.valueFormatter = valueFormatter;
        this.cycler = cycler;
    }

    public String id() { return id; }
    public String displayName() { return displayName; }
    public String formatValue(BlockData data) { return valueFormatter.apply(data); }
    public void cycle(BlockData data, boolean reverse) { cycler.accept(data, reverse); }

    /**
     * 解析指定 {@link BlockData} 所有安全可調的建築外觀屬性清單。
     */
    public static List<DebugStickProperty> resolveSafeProperties(BlockData data) {
        List<DebugStickProperty> list = new ArrayList<>();
        if (data == null) {
            return list;
        }

        // 1. 朝向 (Directional)
        if (data instanceof Directional dir) {
            List<BlockFace> faces = new ArrayList<>(dir.getFaces());
            faces.sort(Comparator.comparingInt(Enum::ordinal));
            if (faces.size() > 1) {
                list.add(new DebugStickProperty(
                        "facing",
                        "朝向",
                        d -> translateFace(((Directional) d).getFacing()),
                        (d, rev) -> {
                            Directional target = (Directional) d;
                            int idx = faces.indexOf(target.getFacing());
                            int next = stepIndex(idx, faces.size(), rev);
                            target.setFacing(faces.get(next));
                        }
                ));
            }
        }

        // 2. 軸向 (Orientable: 原木、柱子、玄武岩等)
        if (data instanceof Orientable orient) {
            List<org.bukkit.Axis> axes = new ArrayList<>(orient.getAxes());
            axes.sort(Comparator.comparingInt(Enum::ordinal));
            if (axes.size() > 1) {
                list.add(new DebugStickProperty(
                        "axis",
                        "軸向",
                        d -> ((Orientable) d).getAxis().name(),
                        (d, rev) -> {
                            Orientable target = (Orientable) d;
                            int idx = axes.indexOf(target.getAxis());
                            target.setAxis(axes.get(stepIndex(idx, axes.size(), rev)));
                        }
                ));
            }
        }

        // 3. 樓梯形狀 (Stairs.Shape)
        if (data instanceof Stairs) {
            Stairs.Shape[] shapes = Stairs.Shape.values();
            list.add(new DebugStickProperty(
                    "shape",
                    "樓梯形狀",
                    d -> translateStairShape(((Stairs) d).getShape()),
                    (d, rev) -> {
                        Stairs target = (Stairs) d;
                        target.setShape(shapes[stepIndex(target.getShape().ordinal(), shapes.length, rev)]);
                    }
            ));
        }

        // 4. 上下半部 (Bisected：樓梯、活板門；排除雙格門)
        if (data instanceof Bisected && !(data instanceof Door)) {
            list.add(new DebugStickProperty(
                    "half",
                    "上下位置",
                    d -> ((Bisected) d).getHalf() == Bisected.Half.TOP ? "上半部 (TOP)" : "下半部 (BOTTOM)",
                    (d, rev) -> {
                        Bisected target = (Bisected) d;
                        target.setHalf(target.getHalf() == Bisected.Half.TOP ? Bisected.Half.BOTTOM : Bisected.Half.TOP);
                    }
            ));
        }

        // 5. 半磚上下（嚴格禁止切換成 DOUBLE 防刷半磚！）
        if (data instanceof Slab slab && slab.getType() != Slab.Type.DOUBLE) {
            list.add(new DebugStickProperty(
                    "slab_type",
                    "半磚位置",
                    d -> ((Slab) d).getType() == Slab.Type.TOP ? "上半磚 (TOP)" : "下半磚 (BOTTOM)",
                    (d, rev) -> {
                        Slab target = (Slab) d;
                        if (target.getType() != Slab.Type.DOUBLE) {
                            target.setType(target.getType() == Slab.Type.TOP ? Slab.Type.BOTTOM : Slab.Type.TOP);
                        }
                    }
            ));
        }

        // 6. 開啟／關閉 (Openable：活板門、柵欄門)
        if (data instanceof Openable && !(data instanceof Door)) {
            list.add(new DebugStickProperty(
                    "open",
                    "開合狀態",
                    d -> ((Openable) d).isOpen() ? "開啟" : "關閉",
                    (d, rev) -> {
                        Openable target = (Openable) d;
                        target.setOpen(!target.isOpen());
                    }
            ));
        }

        // 7. 亮起／熄滅 (Lightable：營火、紅石燈、蠟燭火焰)
        if (data instanceof Lightable) {
            list.add(new DebugStickProperty(
                    "lit",
                    "點亮狀態",
                    d -> ((Lightable) d).isLit() ? "已點亮" : "已熄滅",
                    (d, rev) -> {
                        Lightable target = (Lightable) d;
                        target.setLit(!target.isLit());
                    }
            ));
        }

        // 8. 懸掛狀態 (Hangable：燈籠、靈魂燈籠)
        if (data instanceof Hangable) {
            list.add(new DebugStickProperty(
                    "hanging",
                    "懸掛狀態",
                    d -> ((Hangable) d).isHanging() ? "懸掛中" : "放置地面",
                    (d, rev) -> {
                        Hangable target = (Hangable) d;
                        target.setHanging(!target.isHanging());
                    }
            ));
        }

        // 9. 附著面 (FaceAttachable：按鈕、拉桿、砂輪)
        if (data instanceof FaceAttachable) {
            FaceAttachable.AttachedFace[] faces = FaceAttachable.AttachedFace.values();
            list.add(new DebugStickProperty(
                    "attached_face",
                    "附著面",
                    d -> switch (((FaceAttachable) d).getAttachedFace()) {
                        case FLOOR -> "地面 (FLOOR)";
                        case WALL -> "牆面 (WALL)";
                        case CEILING -> "天花板 (CEILING)";
                    },
                    (d, rev) -> {
                        FaceAttachable target = (FaceAttachable) d;
                        target.setAttachedFace(faces[stepIndex(target.getAttachedFace().ordinal(), faces.length, rev)]);
                    }
            ));
        }

        // 10. 16 方向旋轉 (Rotatable：告示牌、旗幟、頭顱)
        if (data instanceof Rotatable) {
            list.add(new DebugStickProperty(
                    "rotation",
                    "旋轉角度",
                    d -> ((Rotatable) d).getRotation().name(),
                    (d, rev) -> {
                        Rotatable target = (Rotatable) d;
                        int idx = ROTATABLE_16_FACES.indexOf(target.getRotation());
                        target.setRotation(ROTATABLE_16_FACES.get(stepIndex(idx, ROTATABLE_16_FACES.size(), rev)));
                    }
            ));
        }

        // 11. 鐵軌形狀 (Rail)
        if (data instanceof Rail rail) {
            List<Rail.Shape> shapes = new ArrayList<>(rail.getShapes());
            shapes.sort(Comparator.comparingInt(Enum::ordinal));
            if (shapes.size() > 1) {
                list.add(new DebugStickProperty(
                        "rail_shape",
                        "鐵軌形狀",
                        d -> ((Rail) d).getShape().name(),
                        (d, rev) -> {
                            Rail target = (Rail) d;
                            int idx = shapes.indexOf(target.getShape());
                            target.setShape(shapes.get(stepIndex(idx, shapes.size(), rev)));
                        }
                ));
            }
        }

        // 12. 牆壁各方向高度與中心柱 (Wall)
        if (data instanceof Wall) {
            list.add(new DebugStickProperty(
                    "wall_up",
                    "中心柱 (UP)",
                    d -> ((Wall) d).isUp() ? "顯示" : "隱藏",
                    (d, rev) -> {
                        Wall w = (Wall) d;
                        w.setUp(!w.isUp());
                    }
            ));
            Wall.Height[] heights = Wall.Height.values();
            for (BlockFace face : HORIZONTAL_FACES) {
                list.add(new DebugStickProperty(
                        "wall_" + face.name().toLowerCase(),
                        translateFace(face) + "側牆面",
                        d -> ((Wall) d).getHeight(face).name(),
                        (d, rev) -> {
                            Wall w = (Wall) d;
                            w.setHeight(face, heights[stepIndex(w.getHeight(face).ordinal(), heights.length, rev)]);
                        }
                ));
            }
        }

        // 13. 多面連接 (MultipleFacing：柵欄、鐵欄杆、玻璃片、蘑菇方塊等)
        if (data instanceof MultipleFacing mf) {
            for (BlockFace face : List.of(BlockFace.NORTH, BlockFace.EAST, BlockFace.SOUTH, BlockFace.WEST, BlockFace.UP, BlockFace.DOWN)) {
                if (!mf.getAllowedFaces().contains(face)) {
                    continue;
                }
                list.add(new DebugStickProperty(
                        "face_" + face.name().toLowerCase(),
                        translateFace(face) + "側連接",
                        d -> ((MultipleFacing) d).hasFace(face) ? "已連接" : "未連接",
                        (d, rev) -> {
                            MultipleFacing target = (MultipleFacing) d;
                            target.setFace(face, !target.hasFace(face));
                        }
                ));
            }
        }

        return list;
    }

    private static int stepIndex(int current, int size, boolean reverse) {
        if (size <= 0) return 0;
        int base = current < 0 ? 0 : current;
        return reverse ? (base - 1 + size) % size : (base + 1) % size;
    }

    private static String translateFace(BlockFace face) {
        return switch (face) {
            case NORTH -> "北";
            case SOUTH -> "南";
            case EAST -> "東";
            case WEST -> "西";
            case UP -> "上";
            case DOWN -> "下";
            default -> face.name();
        };
    }

    private static String translateStairShape(Stairs.Shape shape) {
        return switch (shape) {
            case STRAIGHT -> "直線";
            case INNER_LEFT -> "內轉角(左)";
            case INNER_RIGHT -> "內轉角(右)";
            case OUTER_LEFT -> "外轉角(左)";
            case OUTER_RIGHT -> "外轉角(右)";
        };
    }
}
