package com.kubryan.sfutilitybridge.fishing;

import org.bukkit.configuration.file.FileConfiguration;

import java.util.EnumMap;
import java.util.Map;

/**
 * 對應 {@code gameplay/fishing.yml} 的生態釣魚設定模型。
 */
public final class FishingConfig {

    private boolean enabled = true;
    private double vanillaTriggerChance = 0.35;
    private double[] customRodTriggerChances = {0.40, 0.45, 0.50, 0.55, 0.60};
    private double maxLegendaryRealChance = 0.008; // 0.80% 實得封頂
    private int beamTimeoutSeconds = 60;
    private int maxActiveBeams = 24;
    private double beamViewRange = 36.0;
    private int afkSameSpotThreshold = 150;
    private int afkLegendaryWindowMinutes = 30;
    private int luckPermsPrefixPriority = 10;
    private int guideTier = -94;

    private final Map<FishRarity, Double> baseWeights = new EnumMap<>(FishRarity.class);

    public FishingConfig() {
        loadDefaults();
    }

    private void loadDefaults() {
        for (FishRarity r : FishRarity.values()) {
            baseWeights.put(r, r.getDefaultWeight());
        }
    }

    public void load(FileConfiguration cfg) {
        loadDefaults();
        if (cfg == null) {
            return;
        }
        String p = "fishing";
        this.enabled = cfg.getBoolean(p + ".enabled", true);
        this.vanillaTriggerChance = Math.clamp(cfg.getDouble(p + ".trigger-chance.vanilla", 0.35), 0.0, 1.0);
        this.customRodTriggerChances = new double[]{
                Math.clamp(cfg.getDouble(p + ".trigger-chance.tier1", 0.40), 0.0, 1.0),
                Math.clamp(cfg.getDouble(p + ".trigger-chance.tier2", 0.45), 0.0, 1.0),
                Math.clamp(cfg.getDouble(p + ".trigger-chance.tier3", 0.50), 0.0, 1.0),
                Math.clamp(cfg.getDouble(p + ".trigger-chance.tier4", 0.55), 0.0, 1.0),
                Math.clamp(cfg.getDouble(p + ".trigger-chance.tier5", 0.60), 0.0, 1.0)
        };
        this.maxLegendaryRealChance = Math.clamp(cfg.getDouble(p + ".max-legendary-real-chance", 0.008), 0.0005, 0.05);
        this.beamTimeoutSeconds = Math.clamp(cfg.getInt(p + ".loot-beams.timeout-seconds", 60), 10, 300);
        this.maxActiveBeams = Math.clamp(cfg.getInt(p + ".loot-beams.max-active", 24), 4, 64);
        this.beamViewRange = Math.clamp(cfg.getDouble(p + ".loot-beams.view-range", 36.0), 12.0, 64.0);
        this.afkSameSpotThreshold = Math.max(30, cfg.getInt(p + ".afk-decay.same-spot-casts", 150));
        this.afkLegendaryWindowMinutes = Math.max(5, cfg.getInt(p + ".afk-decay.legendary-window-minutes", 30));
        this.luckPermsPrefixPriority = cfg.getInt(p + ".titles.luckperms-prefix-priority", 10);
        this.guideTier = cfg.getInt(p + ".guide-tier", -94);

        for (FishRarity r : FishRarity.values()) {
            baseWeights.put(r, Math.max(0.0, cfg.getDouble(p + ".rarity-weights." + r.getId(), r.getDefaultWeight())));
        }
    }

    public boolean isEnabled() { return enabled; }
    public double getVanillaTriggerChance() { return vanillaTriggerChance; }
    public double getCustomRodTriggerChance(int tier1to5) {
        return customRodTriggerChances[Math.clamp(tier1to5 - 1, 0, 4)];
    }
    public double getMaxLegendaryRealChance() { return maxLegendaryRealChance; }
    public int getBeamTimeoutSeconds() { return beamTimeoutSeconds; }
    public int getMaxActiveBeams() { return maxActiveBeams; }
    public double getBeamViewRange() { return beamViewRange; }
    public int getAfkSameSpotThreshold() { return afkSameSpotThreshold; }
    public int getAfkLegendaryWindowMinutes() { return afkLegendaryWindowMinutes; }
    public int getLuckPermsPrefixPriority() { return luckPermsPrefixPriority; }
    public int getGuideTier() { return guideTier; }

    public double getBaseWeight(FishRarity rarity) {
        return baseWeights.getOrDefault(rarity, rarity.getDefaultWeight());
    }

    /**
     * 純 Java 計算 AFK 傳說機率遞減係數（1.0 → 每多 50 竿遞減 25%，保底 0.10；或 30 分鐘內已釣過傳說降為 0.25）。
     */
    public double computeAfkLegendaryFactor(int sameSpotCasts, boolean caughtLegendaryRecently) {
        double factor = 1.0;
        if (sameSpotCasts >= afkSameSpotThreshold) {
            int excessBuckets = 1 + ((sameSpotCasts - afkSameSpotThreshold) / 50);
            factor = Math.max(0.10, 1.0 - excessBuckets * 0.25);
        }
        if (caughtLegendaryRecently) {
            factor = Math.min(factor, 0.25);
        }
        return factor;
    }
}
