package com.kubryan.sfutilitybridge.multiblock;

import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;

import java.util.ArrayList;
import java.util.List;

/**
 * 四個水平方向旋轉（北／東／南／西，不左右鏡像）的座標轉換工具。
 * 基準座標系（NORTH）：
 * - localX（圖案由左到右）對應 +X（東）
 * - localZ（圖案由上到下）對應 +Z（南）
 * - localY（圖案由底層往上層）對應 +Y（上）
 */
public enum MultiblockRotation {

    NORTH("北", BlockFace.NORTH),
    EAST("東", BlockFace.EAST),
    SOUTH("南", BlockFace.SOUTH),
    WEST("西", BlockFace.WEST);

    private final String label;
    private final BlockFace blockFace;

    MultiblockRotation(String label, BlockFace blockFace) {
        this.label = label;
        this.blockFace = blockFace;
    }

    public String label() {
        return label;
    }

    public BlockFace blockFace() {
        return blockFace;
    }

    public int transformX(int relX, int relZ) {
        return switch (this) {
            case NORTH -> relX;
            case EAST -> -relZ;
            case SOUTH -> -relX;
            case WEST -> relZ;
        };
    }

    public int transformZ(int relX, int relZ) {
        return switch (this) {
            case NORTH -> relZ;
            case EAST -> relX;
            case SOUTH -> -relZ;
            case WEST -> -relX;
        };
    }

    public Block resolveWorldBlock(Block triggerBlock, int relX, int relY, int relZ) {
        int wx = transformX(relX, relZ);
        int wz = transformZ(relX, relZ);
        return triggerBlock.getRelative(wx, relY, wz);
    }

    public static MultiblockRotation fromBlockFace(BlockFace face) {
        if (face == null) {
            return NORTH;
        }
        return switch (face) {
            case EAST -> EAST;
            case SOUTH -> SOUTH;
            case WEST -> WEST;
            default -> NORTH;
        };
    }

    /**
     * 依優先方向回傳 4 個候選旋轉順序（優先測試指定朝向，其餘依 N/E/S/W 固定順序，確保多方向同時合法時行為一致）。
     */
    public static List<MultiblockRotation> orderedCandidates(BlockFace preferred) {
        MultiblockRotation first = fromBlockFace(preferred);
        List<MultiblockRotation> list = new ArrayList<>(4);
        list.add(first);
        for (MultiblockRotation r : values()) {
            if (r != first) {
                list.add(r);
            }
        }
        return list;
    }
}
