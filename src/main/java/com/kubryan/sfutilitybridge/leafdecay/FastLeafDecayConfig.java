package com.kubryan.sfutilitybridge.leafdecay;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;

/**
 * 樹葉快速腐爛設定。
 * minDelayTicks 強制至少 8 ticks，確保原版樹葉 distance（最長 7 ticks）傳播完成。
 */
public record FastLeafDecayConfig(
        boolean enabled,
        int minDelayTicks,
        int maxDelayTicks,
        int maxLeavesPerTick,
        int maxLeavesPerTree,
        int searchDepth,
        boolean playBreakEffect
) {

    public static final int VANILLA_DISTANCE_PROPAGATION_TICKS = 8;

    public FastLeafDecayConfig {
        minDelayTicks = Math.max(VANILLA_DISTANCE_PROPAGATION_TICKS, minDelayTicks);
        maxDelayTicks = Math.max(minDelayTicks, maxDelayTicks);
        maxLeavesPerTick = Math.max(1, maxLeavesPerTick);
        maxLeavesPerTree = Math.max(1, maxLeavesPerTree);
        searchDepth = Math.clamp(searchDepth, 1, 7);
    }

    public static FastLeafDecayConfig defaults() {
        return new FastLeafDecayConfig(
                true,
                20,   // 1 秒
                60,   // 3 秒
                16,   // 每 tick 最多處理 16 片
                512,  // 單棵樹候選上限
                6,    // 原版原木最大支撐曼哈頓距離為 6
                false // 原版腐爛靜默消失；需要破壞粒子可改 true
        );
    }

    public static FastLeafDecayConfig fromConfig(FileConfiguration config) {
        ConfigurationSection section = config.getConfigurationSection("fast-leaf-decay");
        if (section == null) {
            return defaults();
        }
        return new FastLeafDecayConfig(
                section.getBoolean("enabled", true),
                section.getInt("min-delay-ticks", 20),
                section.getInt("max-delay-ticks", 60),
                section.getInt("max-leaves-per-tick", 16),
                section.getInt("max-leaves-per-tree", 512),
                section.getInt("search-depth", 6),
                section.getBoolean("play-break-effect", false)
        );
    }
}