package com.kubryan.sfutilitybridge.placement;

import org.bukkit.Axis;
import org.bukkit.Material;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.Bisected;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.Directional;
import org.bukkit.block.data.Orientable;
import org.bukkit.block.data.Waterlogged;
import org.bukkit.block.data.type.Comparator;
import org.bukkit.block.data.type.Repeater;
import org.bukkit.block.data.type.Slab;
import org.bukkit.block.data.type.Stairs;
import org.jetbrains.annotations.Nullable;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Set;

/**
 * Litematica Easy Place（V2 / V3）與 Carpet／Tweakeroo 精準方塊放置純邏輯解碼器與握手封包編碼器。
 * <p>
 * 完整對齊上游 {@code sakura-ryoko/litematica} 與 {@code gnembon/fabric-carpet} 26.x 協定規格，
 * 所有核心位元運算皆不依賴伺服器執行環境，可直接進行離線單元測試。
 */
public final class AccuratePlacementProtocol {

    public static final String CARPET_HELLO_CHANNEL = "carpet:hello";
    public static final String CARPET_HI_KEY = "69";
    public static final String CARPET_HELLO_KEY = "420";
    public static final String DEFAULT_CARPET_VERSION = "1.4.194";

    /**
     * Litematica V3 白名單屬性（依 NMS {@code Property#getName()} 對應）。
     * 故意排除 {@code waterlogged}、{@code powered}、{@code lit}、{@code persistent} 等可能影響生存平衡的狀態。
     */
    public static final Set<String> V3_WHITELISTED_PROPERTIES = Set.of(
            "inverted",
            "open",
            "attachment",
            "axis",
            "half",
            "face",
            "mode",
            "hinge",
            "facing",
            "orientation",
            "shape",
            "copper_golem_pose",
            "type",
            "delay",
            "note",
            "rotation"
    );

    /** 絕不允許透過精準放置強制寫入的黑名單屬性。 */
    public static final Set<String> V3_BLACKLISTED_PROPERTIES = Set.of(
            "waterlogged",
            "powered",
            "lit"
    );

    public enum ProtocolMode {
        AUTO,
        V3,
        V2;

        public static @Nullable ProtocolMode parse(@Nullable String raw) {
            if (raw == null || raw.isBlank()) return null;
            return switch (raw.trim().toLowerCase(java.util.Locale.ROOT)) {
                case "auto" -> AUTO;
                case "v3", "3" -> V3;
                case "v2", "2" -> V2;
                default -> null;
            };
        }
    }

    public record DecodedHitVec(
            int protocolValue,
            double clampedRelX,
            double clampedRelY,
            double clampedRelZ
    ) {
    }

    private AccuratePlacementProtocol() {
    }

    /**
     * 從 {@code ServerboundUseItemOnPacket} 的 {@code BlockHitResult} 偵測並抽取 V2 / V3 協定數值。
     * <p>
     * 當 {@code hitX - blockX >= 2.0} 時視為精準放置編碼封包，抽取 {@code protocolValue = floor(relX) - 2}，
     * 並將相對座標安全夾回 {@code [0.0, 1.0]} 以通過 Paper/Purpur 的 {@code 1.0000001} 邊界檢查。
     */
    public static @Nullable DecodedHitVec extractIfEncoded(
            int blockX,
            int blockY,
            int blockZ,
            double hitX,
            double hitY,
            double hitZ
    ) {
        double relX = hitX - (double) blockX;
        if (relX < 2.0) {
            return null;
        }
        int protocolValue = (int) Math.floor(relX) - 2;
        if (protocolValue < 0) {
            return null;
        }
        double clampedRelX = clamp01(relX - Math.floor(relX));
        double clampedRelY = clamp01(hitY - (double) blockY);
        double clampedRelZ = clamp01(hitZ - (double) blockZ);
        return new DecodedHitVec(protocolValue, clampedRelX, clampedRelY, clampedRelZ);
    }

    public static double clamp01(double value) {
        if (Double.isNaN(value) || value < 0.0) return 0.0;
        if (value > 1.0) return 1.0;
        return value;
    }

    /**
     * 等價於 NMS {@code Mth.log2(Mth.smallestEncompassingPowerOfTwo(size))}。
     */
    public static int requiredBitsForSize(int size) {
        if (size <= 1) return 0;
        return 32 - Integer.numberOfLeadingZeros(size - 1);
    }

    /**
     * 解析 3D Direction 編號（0=DOWN, 1=UP, 2=NORTH, 3=SOUTH, 4=WEST, 5=EAST）。
     */
    public static @Nullable BlockFace directionFrom3dValue(int index) {
        return switch (index) {
            case 0 -> BlockFace.DOWN;
            case 1 -> BlockFace.UP;
            case 2 -> BlockFace.NORTH;
            case 3 -> BlockFace.SOUTH;
            case 4 -> BlockFace.WEST;
            case 5 -> BlockFace.EAST;
            default -> null;
        };
    }

    /**
     * 從 V2 / V3 協定值低 4 位元抽取方向索引（0..5 為六向、6 代表反轉原方向）。
     */
    public static int decodeFacingIndex(int protocolValue) {
        return (protocolValue & 0xF) >> 1;
    }

    /**
     * 從 V2 協定值解析三軸向（0=X, 1=Y, 2=Z）。
     */
    public static Axis decodeV2Axis(int protocolValue) {
        int idx = ((protocolValue >> 1) & 0x3) % 3;
        return switch (idx) {
            case 0 -> Axis.X;
            case 1 -> Axis.Y;
            default -> Axis.Z;
        };
    }

    /**
     * 在自動模式下，依據目前方塊與協定數值做額外啟發式判斷：
     * 例如即使伺服器有 Servux（預設 V3），若玩家以 Tweakeroo 或手動 V2 放置中繼器（bit 6..7 有值且 bit 4 為 0），
     * 仍能正確辨識為 V2；而半磚帶有編碼封包時必為 V3（Litematica V2 不會編碼半磚 hitX）。
     */
    public static ProtocolMode resolvePacketProtocol(
            ProtocolMode playerDefaultMode,
            int protocolValue,
            Material material
    ) {
        if (playerDefaultMode == ProtocolMode.V2 || playerDefaultMode == ProtocolMode.V3) {
            return playerDefaultMode;
        }
        // AUTO 情況下由外部先決定基底模式；此處僅做明確特徵判定
        if (material == Material.REPEATER && (protocolValue >>> 5) >= 2 && (protocolValue & 0x10) == 0) {
            return ProtocolMode.V2;
        }
        return ProtocolMode.V3;
    }

    /**
     * 是否為不應透過精準放置強制變更的鐵質紅石門／活板門（避免生存無紅石憑空開門）。
     */
    public static boolean isIronOpenable(Material material) {
        return material == Material.IRON_DOOR || material == Material.IRON_TRAPDOOR;
    }

    /**
     * 是否為箱子（避免直接寫入 {@code type=left/right} 產生無配對半截箱子）。
     */
    public static boolean isChestMaterial(Material material) {
        return material == Material.CHEST || material == Material.TRAPPED_CHEST;
    }

    /**
     * 以純 Bukkit {@link BlockData} 套用 Carpet V2 精準放置協定。
     */
    public static BlockData applyV2(
            BlockData original,
            int protocolValue,
            BlockFace playerFacing,
            boolean wasWater
    ) {
        BlockData data = original.clone();
        int facingIndex = decodeFacingIndex(protocolValue);

        if (data instanceof Directional dir) {
            BlockFace targetFace = resolveFacing(dir.getFacing(), facingIndex, dir.getFaces(), playerFacing);
            if (targetFace != null && dir.getFaces().contains(targetFace)) {
                dir.setFacing(targetFace);
            }
        } else if (data instanceof Orientable orientable) {
            Axis axis = decodeV2Axis(protocolValue);
            if (orientable.getAxes().contains(axis)) {
                orientable.setAxis(axis);
            }
        }

        int extra = protocolValue >>> 5;
        if (extra > 0) {
            if (data instanceof Repeater repeater) {
                int delay = Math.max(repeater.getMinimumDelay(), Math.min(repeater.getMaximumDelay(), extra));
                repeater.setDelay(delay);
            } else if (data instanceof Comparator comparator) {
                comparator.setMode(Comparator.Mode.SUBTRACT);
            }
        }

        if (data instanceof Bisected bisected && !(data instanceof org.bukkit.block.data.type.Door)) {
            bisected.setHalf(extra > 0 ? Bisected.Half.TOP : Bisected.Half.BOTTOM);
        } else if (data instanceof Slab slab && slab.getType() != Slab.Type.DOUBLE) {
            slab.setType(extra > 0 ? Slab.Type.TOP : Slab.Type.BOTTOM);
        }

        enforceWaterloggedGuard(data, wasWater);
        return data;
    }

    public static @Nullable BlockFace resolveFacing(
            BlockFace currentFacing,
            int facingIndex,
            Set<BlockFace> allowedFaces,
            BlockFace playerFacing
    ) {
        if (facingIndex == 6) {
            BlockFace opposite = currentFacing.getOppositeFace();
            return allowedFaces.contains(opposite) ? opposite : currentFacing;
        }
        if (facingIndex >= 0 && facingIndex <= 5) {
            BlockFace requested = directionFrom3dValue(facingIndex);
            if (requested != null && allowedFaces.contains(requested)) {
                return requested;
            }
            BlockFace fallback = playerFacing.getOppositeFace();
            if (allowedFaces.contains(fallback)) {
                return fallback;
            }
        }
        return currentFacing;
    }

    public static void enforceWaterloggedGuard(BlockData data, boolean wasWater) {
        if (data instanceof Waterlogged wl) {
            wl.setWaterlogged(wasWater);
        }
    }

    /**
     * 依照原版 {@code StairBlock#getStairsShape} 規則重新計算樓梯的轉角形狀（STRAIGHT / INNER_* / OUTER_*）。
     * <p>V2 協定修改樓梯的 {@code facing} 或 {@code half} 後，原版在事件前算出的 {@code shape} 會變成舊方向的殘留值，
     * 必須以新方向重新對照四鄰樓梯計算正確形狀。</p>
     */
    public static Stairs.Shape computeStairsShape(
            BlockFace facing,
            Bisected.Half half,
            java.util.function.Function<BlockFace, @Nullable BlockData> neighborLookup
    ) {
        if (!isHorizontalCardinal(facing)) {
            return Stairs.Shape.STRAIGHT;
        }
        BlockFace ccw = counterClockWise(facing);

        BlockData frontData = neighborLookup.apply(facing);
        if (frontData instanceof Stairs frontStairs && frontStairs.getHalf() == half) {
            BlockFace frontFacing = frontStairs.getFacing();
            if (isPerpendicularHorizontal(frontFacing, facing)
                    && canStairTakeShape(facing, half, neighborLookup.apply(frontFacing.getOppositeFace()))) {
                return frontFacing == ccw ? Stairs.Shape.OUTER_LEFT : Stairs.Shape.OUTER_RIGHT;
            }
        }

        BlockData backData = neighborLookup.apply(facing.getOppositeFace());
        if (backData instanceof Stairs backStairs && backStairs.getHalf() == half) {
            BlockFace backFacing = backStairs.getFacing();
            if (isPerpendicularHorizontal(backFacing, facing)
                    && canStairTakeShape(facing, half, neighborLookup.apply(backFacing))) {
                return backFacing == ccw ? Stairs.Shape.INNER_LEFT : Stairs.Shape.INNER_RIGHT;
            }
        }

        return Stairs.Shape.STRAIGHT;
    }

    private static boolean canStairTakeShape(BlockFace facing, Bisected.Half half, @Nullable BlockData other) {
        return !(other instanceof Stairs otherStairs)
                || otherStairs.getFacing() != facing
                || otherStairs.getHalf() != half;
    }

    private static boolean isHorizontalCardinal(BlockFace face) {
        return face == BlockFace.NORTH || face == BlockFace.SOUTH
                || face == BlockFace.EAST || face == BlockFace.WEST;
    }

    private static boolean isPerpendicularHorizontal(BlockFace a, BlockFace b) {
        if (!isHorizontalCardinal(a) || !isHorizontalCardinal(b)) return false;
        boolean aNs = (a == BlockFace.NORTH || a == BlockFace.SOUTH);
        boolean bNs = (b == BlockFace.NORTH || b == BlockFace.SOUTH);
        return aNs != bNs;
    }

    private static BlockFace counterClockWise(BlockFace face) {
        return switch (face) {
            case NORTH -> BlockFace.WEST;
            case WEST -> BlockFace.SOUTH;
            case SOUTH -> BlockFace.EAST;
            case EAST -> BlockFace.NORTH;
            default -> face;
        };
    }

    /**
     * 建構 1.20.2+ 網路無名根 NBT 格式之 {@code carpet:hello} 握手封包：{@code {"69": version}}。
     */
    public static byte[] buildCarpetHelloPayload(String version) {
        String safeVersion = (version == null || version.isBlank()) ? DEFAULT_CARPET_VERSION : version;
        try {
            ByteArrayOutputStream baos = new ByteArrayOutputStream(32);
            DataOutputStream out = new DataOutputStream(baos);
            out.writeByte(0x0A); // TAG_Compound (unnamed network root)
            writeNbtStringEntry(out, CARPET_HI_KEY, safeVersion);
            out.writeByte(0x00); // TAG_End
            out.flush();
            return baos.toByteArray();
        } catch (IOException ex) {
            throw new IllegalStateException("Failed to encode carpet:hello payload", ex);
        }
    }

    /**
     * 建構 Carpet 規則同步封包，向 Carpet / Tweakeroo 客戶端宣告 {@code accurateBlockPlacement=true}。
     */
    public static byte[] buildCarpetAccuratePlacementRulePayload() {
        try {
            ByteArrayOutputStream baos = new ByteArrayOutputStream(96);
            DataOutputStream out = new DataOutputStream(baos);
            out.writeByte(0x0A); // root Compound

            out.writeByte(0x0A); // "Rules" Compound
            writeNbtString(out, "Rules");

            out.writeByte(0x0A); // "accurateBlockPlacement" Compound
            writeNbtString(out, "accurateBlockPlacement");
            writeNbtStringEntry(out, "Manager", "carpet");
            writeNbtStringEntry(out, "Rule", "accurateBlockPlacement");
            writeNbtStringEntry(out, "Value", "true");
            out.writeByte(0x00); // end rule compound

            out.writeByte(0x00); // end Rules compound
            out.writeByte(0x00); // end root compound
            out.flush();
            return baos.toByteArray();
        } catch (IOException ex) {
            throw new IllegalStateException("Failed to encode carpet rules payload", ex);
        }
    }

    private static void writeNbtStringEntry(DataOutputStream out, String name, String value) throws IOException {
        out.writeByte(0x08); // TAG_String
        writeNbtString(out, name);
        writeNbtString(out, value);
    }

    private static void writeNbtString(DataOutputStream out, String text) throws IOException {
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        out.writeShort(bytes.length);
        out.write(bytes);
    }
}
