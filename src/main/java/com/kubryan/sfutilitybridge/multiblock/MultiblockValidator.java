package com.kubryan.sfutilitybridge.multiblock;

import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 統一的多方塊結構驗證器（正式觸發與板手診斷共用完全相同的四方向座標轉換邏輯）。
 */
public final class MultiblockValidator {

    private MultiblockValidator() {
    }

    public record BlockMismatch(
            Block worldBlock,
            int layerY,
            BlockMatcher expected,
            Material actualMaterial
    ) {}

    public record MultiblockMatch(
            MultiblockStructure structure,
            Block triggerBlock,
            MultiblockRotation rotation,
            Map<Character, List<Block>> blocksBySymbol,
            List<Block> allStructureBlocks
    ) {
        public Block getFirstBlock(char symbol) {
            List<Block> list = blocksBySymbol.get(symbol);
            return (list == null || list.isEmpty()) ? null : list.get(0);
        }
    }

    public record ValidationResult(
            boolean valid,
            MultiblockRotation bestRotation,
            MultiblockMatch match,
            List<BlockMismatch> mismatches
    ) {}

    /**
     * 驗證以 {@code triggerBlock} 為觸發點的多方塊結構。
     * <ul>
     *     <li>依 {@code preferredFacing} 優先序測試東、南、西、北四方向。</li>
     *     <li>若有任一方向完全符合，立即回傳 {@code valid = true} 與對應 {@link MultiblockMatch}。</li>
     *     <li>若四方向皆不完整，回傳錯誤格數最少（最接近玩家建造方向）的錯誤清單供板手粒子標記。</li>
     * </ul>
     */
    public static ValidationResult validate(
            MultiblockStructure structure,
            Block triggerBlock,
            BlockFace preferredFacing
    ) {
        List<MultiblockRotation> candidates = MultiblockRotation.orderedCandidates(preferredFacing);
        MultiblockRotation bestRotation = candidates.get(0);
        List<BlockMismatch> fewestMismatches = null;

        for (MultiblockRotation rotation : candidates) {
            List<BlockMismatch> mismatches = new ArrayList<>();
            Map<Character, List<Block>> bySymbol = new LinkedHashMap<>();
            List<Block> allBlocks = new ArrayList<>(structure.getCells().size());

            for (MultiblockStructure.Cell cell : structure.getCells()) {
                Block worldBlock = rotation.resolveWorldBlock(triggerBlock, cell.relX(), cell.relY(), cell.relZ());
                allBlocks.add(worldBlock);
                if (!cell.matcher().matches(worldBlock)) {
                    mismatches.add(new BlockMismatch(worldBlock, cell.layerY(), cell.matcher(), worldBlock.getType()));
                } else {
                    bySymbol.computeIfAbsent(cell.symbol(), k -> new ArrayList<>()).add(worldBlock);
                }
            }

            if (mismatches.isEmpty()) {
                MultiblockMatch match = new MultiblockMatch(
                        structure,
                        triggerBlock,
                        rotation,
                        Collections.unmodifiableMap(bySymbol),
                        Collections.unmodifiableList(allBlocks)
                );
                return new ValidationResult(true, rotation, match, List.of());
            }

            if (fewestMismatches == null || mismatches.size() < fewestMismatches.size()) {
                fewestMismatches = mismatches;
                bestRotation = rotation;
            }
        }

        return new ValidationResult(
                false,
                bestRotation,
                null,
                fewestMismatches != null ? Collections.unmodifiableList(fewestMismatches) : List.of()
        );
    }
}
