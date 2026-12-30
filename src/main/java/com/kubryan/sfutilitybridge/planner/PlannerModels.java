package com.kubryan.sfutilitybridge.planner;

import java.util.List;
import java.util.Map;

/**
 * 製作材料規劃器的不可變資料模型（Java 與基岩版共用）。
 */
public final class PlannerModels {

    private PlannerModels() {
    }

    public enum PlanMode {
        DIRECT("直接材料", "僅顯示第一層配方所需材料"),
        BASE("基礎材料", "遞迴拆解至基礎原料（智慧扣除背包已有中間產物）");

        private final String label;
        private final String description;

        PlanMode(String label, String description) {
            this.label = label;
            this.description = description;
        }

        public String label() {
            return label;
        }

        public String description() {
            return description;
        }

        public PlanMode toggle() {
            return this == DIRECT ? BASE : DIRECT;
        }
    }

    public enum ResearchStatus {
        UNLOCKED("&a✔ 已解鎖研究", "§a已解鎖"),
        LOCKED("&c✖ 未解鎖研究", "§c未解鎖"),
        NONE("&7○ 無研究需求", "§7無研究需求");

        private final String javaBadge;
        private final String bedrockBadge;

        ResearchStatus(String javaBadge, String bedrockBadge) {
            this.javaBadge = javaBadge;
            this.bedrockBadge = bedrockBadge;
        }

        public String javaBadge() {
            return javaBadge;
        }

        public String bedrockBadge() {
            return bedrockBadge;
        }
    }

    public record MaterialLine(
            MaterialKey key,
            long required,
            long owned,
            long missing,
            boolean unresolvable,
            String unresolvableReason,
            ResearchStatus researchStatus
    ) {}

    public record PlanResult(
            String targetId,
            String targetName,
            int targetAmount,
            PlanMode mode,
            boolean targetUnresolvable,
            String targetUnresolvableReason,
            ResearchStatus targetResearchStatus,
            List<MaterialLine> materials,
            Map<MaterialKey, Long> deductedIntermediates
    ) {}

    public record SavedPlan(
            String planId,
            String targetId,
            int targetAmount,
            PlanMode mode,
            long savedAtMs
    ) {}

    public record WebCartEntry(
            String targetId,
            int targetAmount,
            PlanMode mode,
            long addedAtMs
    ) {}

    public enum CartUpsertResult {
        ADDED,
        UPDATED,
        FULL,
        INVALID
    }
}
