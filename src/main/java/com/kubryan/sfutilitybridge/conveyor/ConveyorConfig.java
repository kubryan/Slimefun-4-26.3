package com.kubryan.sfutilitybridge.conveyor;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;

/**
 * 視覺輸送帶設定紀錄（對應 {@code gameplay/visual-conveyor.yml} 的 {@code visual-conveyor} 區段）。
 */
public record ConveyorConfig(
        boolean enabled,
        int maxPerPlayer,
        double maxSegmentLengthBlocks,
        double maxTotalLengthBlocks,
        int maxRelayNodes,
        double visualActiveRadius,
        int maxTotalDisplayEntities,
        int maxActiveBelts,
        int activeFlowPrioritySeconds,
        int sampleIntervalTicks,
        int maxItemsPerBelt,
        int minSpawnIntervalTicks,
        boolean renderRails,
        boolean renderMovingSlats,
        boolean bedrockFriendlyMode
) {

    public static ConveyorConfig fromConfig(FileConfiguration root) {
        ConfigurationSection sec = root != null ? root.getConfigurationSection("visual-conveyor") : null;
        if (sec == null) {
            return defaults();
        }
        return new ConveyorConfig(
                sec.getBoolean("enabled", true),
                Math.max(1, sec.getInt("max-per-player", 16)),
                Math.max(2.0, sec.getDouble("max-segment-length-blocks", 20.0)),
                Math.max(4.0, sec.getDouble("max-total-length-blocks", 64.0)),
                Math.max(0, sec.getInt("max-relay-nodes", 8)),
                Math.max(8.0, sec.getDouble("visual-active-radius", 48.0)),
                Math.max(64, sec.getInt("max-total-display-entities", 1500)),
                Math.max(1, sec.getInt("max-active-belts", 80)),
                Math.max(5, sec.getInt("active-flow-priority-seconds", 60)),
                Math.max(2, sec.getInt("sample-interval-ticks", 10)),
                Math.max(1, sec.getInt("max-items-per-belt", 12)),
                Math.max(1, sec.getInt("min-spawn-interval-ticks", 4)),
                sec.getBoolean("render-rails", true),
                sec.getBoolean("render-moving-slats", true),
                sec.getBoolean("bedrock-friendly-mode", true)
        );
    }

    public static ConveyorConfig defaults() {
        return new ConveyorConfig(
                true, 16, 20.0, 64.0, 8, 48.0,
                1500, 80, 60, 10, 12, 4,
                true, true, true
        );
    }

    public double visualActiveRadiusSquared() {
        return visualActiveRadius * visualActiveRadius;
    }

    public long activeFlowPriorityTicks() {
        return activeFlowPrioritySeconds * 20L;
    }
}
