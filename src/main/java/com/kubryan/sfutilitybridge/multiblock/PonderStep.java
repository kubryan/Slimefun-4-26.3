package com.kubryan.sfutilitybridge.multiblock;

import org.bukkit.Material;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Ponder 逐格組裝教學純邏輯模型（支援 125 格安全上限、逐格／整層／全顯三模式與離線單元測試）。
 */
public final class PonderStep {

    public static final int MAX_PONDER_CELLS = 125;

    public enum DisplayMode {
        SINGLE_BLOCK("逐格教學"),
        LAYER("顯示整層"),
        ALL("顯示全部");

        private final String label;

        DisplayMode(String label) {
            this.label = label;
        }

        public String label() {
            return label;
        }

        public DisplayMode next() {
            return switch (this) {
                case SINGLE_BLOCK -> LAYER;
                case LAYER -> ALL;
                case ALL -> SINGLE_BLOCK;
            };
        }
    }

    public record PonderEntry(
            String id,
            String displayName,
            String description,
            Material icon,
            MultiblockStructure structure,
            boolean builtinSlimefun
    ) {
    }

    public record StatusSnapshot(
            String entryName,
            int stepIndex,
            int totalSteps,
            int currentLayerY,
            int totalLayers,
            String currentBlockLabel,
            boolean playing,
            DisplayMode mode,
            MultiblockRotation rotation
    ) {
    }

    private PonderStep() {
    }

    /**
     * 將多方塊結構中的非空氣格子由下往上（Y → Z → X）排序，並強制套用 125 格安全上限。
     */
    public static List<MultiblockStructure.Cell> buildOrderedSteps(MultiblockStructure structure) {
        if (structure == null) {
            return List.of();
        }
        List<MultiblockStructure.Cell> ordered = new ArrayList<>();
        for (MultiblockStructure.Cell cell : structure.getCells()) {
            if (cell != null && cell.matcher() != null && !cell.matcher().isAirRule()) {
                ordered.add(cell);
            }
        }
        ordered.sort(Comparator.comparingInt(MultiblockStructure.Cell::layerY)
                .thenComparingInt(MultiblockStructure.Cell::rowZ)
                .thenComparingInt(MultiblockStructure.Cell::colX));
        if (ordered.size() > MAX_PONDER_CELLS) {
            return List.copyOf(ordered.subList(0, MAX_PONDER_CELLS));
        }
        return List.copyOf(ordered);
    }

    /**
     * 依顯示模式判定指定索引的格子是否應顯示投影。
     */
    public static boolean isCellVisible(
            int cellIndex,
            int cellLayerY,
            int activeStepIndex,
            int activeLayerY,
            DisplayMode mode
    ) {
        if (mode == null) {
            return cellIndex <= activeStepIndex;
        }
        return switch (mode) {
            case SINGLE_BLOCK -> cellIndex <= activeStepIndex;
            case LAYER -> cellLayerY <= activeLayerY;
            case ALL -> true;
        };
    }

    public static int clampStep(int step, int totalSteps) {
        if (totalSteps <= 0) {
            return 0;
        }
        return Math.clamp(step, 0, totalSteps - 1);
    }

    public static @Nullable String safeBlockLabel(@Nullable MultiblockStructure.Cell cell) {
        if (cell == null || cell.matcher() == null) {
            return "方塊";
        }
        return cell.matcher().displayName();
    }
}
