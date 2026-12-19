package com.kubryan.sfutilitybridge.affix;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;

import java.util.Collections;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 對應 {@code gameplay/affix.yml} 的強型別設定模型。
 */
public final class AffixConfig {

    private boolean enabled = true;
    private double globalMultiplier = 0.45;
    private boolean bedrockCompactLore = true;
    private int guideTier = -95;

    private final Set<String> slimefunWhitelist = new HashSet<>();
    private final Map<String, Double> caps = new HashMap<>();
    private final Map<AffixRarity, Integer> rarityWeights = new EnumMap<>(AffixRarity.class);
    private final Map<String, Integer> customModelData = new HashMap<>();

    // 重鑄三檔消耗設定（青金石數量、經驗等級、寶石粉數量、詞綴精華階級與數量、稀有度加權乘數）
    private int[] reforgeLapisCost = new int[]{2, 5, 10};
    private int[] reforgeLevelCost = new int[]{3, 8, 16};
    private int[] reforgeGemDustCost = new int[]{0, 2, 5};
    private AffixEssenceTier[] reforgeEssenceTier = new AffixEssenceTier[]{null, AffixEssenceTier.LOW, AffixEssenceTier.MID};
    private int[] reforgeEssenceCost = new int[]{0, 2, 2};
    private double[] reforgeRarityBias = new double[]{1.0, 1.8, 3.0};
    private boolean salvageEnabled = true;
    private final Map<AffixRarity, Integer> salvageYieldByRarity = new EnumMap<>(AffixRarity.class);
    private double sourceEnchantTableChance = 0.20;
    private double sourceEnchantTableMaxChance = 0.50;
    private double sourceCraftChance = 0.12;
    private double sourceMobDropGearChance = 0.03;
    private double sourceMobDropEssenceChance = 0.05;
    private double sourceFishingAffixChance = 0.05;
    private double maxOutgoingMultiplier = 2.50;
    private double maxLifestealHeal = 6.0;
    private long lifestealCooldownMs = 400L;
    private int socketAddLevelCost = 10;
    private int socketRemoveLevelCost = 5;

    public AffixConfig() {
        loadDefaults();
    }

    private void loadDefaults() {
        for (AffixRarity r : AffixRarity.values()) {
            rarityWeights.put(r, r.getDefaultWeight());
            salvageYieldByRarity.put(r, AffixEssenceTier.defaultYieldForRarity(r));
        }
        caps.put("attack_damage", 10.0);
        caps.put("attack_speed", 40.0);
        caps.put("max_health", 20.0);
        caps.put("armor", 12.0);
        caps.put("armor_toughness", 8.0);
        caps.put("knockback_resistance", 60.0);
        caps.put("movement_speed", 25.0);
        caps.put("mining_efficiency", 60.0);
        caps.put("block_reach", 2.5);
        caps.put("crit_chance", 45.0);
        caps.put("lifesteal", 15.0);
        caps.put("execute_bonus", 45.0);
        caps.put("cleave_ratio", 45.0);
        caps.put("armor_pierce", 35.0);
        caps.put("ranged_damage", 40.0);
        caps.put("multishot_chance", 35.0);
        caps.put("sniper_bonus", 45.0);
        caps.put("dodge_chance", 25.0);
        caps.put("thorns_reflect", 30.0);
        caps.put("shield_bash", 10.0);
        caps.put("aegis_ward", 35.0);
        caps.put("exp_bonus", 60.0);
        caps.put("fortune_touch", 30.0);
        caps.put("durable_edge", 45.0);
        caps.put("attack_reach", 1.5);
        caps.put("swim_speed", 75.0);
        caps.put("oxygen_bonus", 5.0);
        caps.put("step_height", 0.6);
        caps.put("jump_power", 35.0);
        caps.put("boss_slayer", 35.0);
        caps.put("first_strike", 40.0);
        caps.put("arrow_velocity", 35.0);
        caps.put("soul_harvest", 6.0);
        caps.put("fire_ward", 50.0);
        caps.put("projectile_ward", 45.0);
        caps.put("blast_ward", 50.0);
        caps.put("regen_aura", 2.0);
        caps.put("debuff_resist", 60.0);
    }

    public void load(FileConfiguration cfg) {
        loadDefaults();
        slimefunWhitelist.clear();
        customModelData.clear();
        if (cfg == null) {
            return;
        }
        this.enabled = cfg.getBoolean("affix.enabled", true);
        this.globalMultiplier = Math.clamp(cfg.getDouble("affix.global-multiplier", 0.45), 0.05, 3.0);
        this.bedrockCompactLore = cfg.getBoolean("affix.bedrock-compact-lore", true);
        this.guideTier = cfg.getInt("affix.guide-tier", -95);

        List<String> wl = cfg.getStringList("affix.slimefun-whitelist");
        for (String id : wl) {
            if (id != null && !id.isBlank()) {
                slimefunWhitelist.add(id.trim().toUpperCase(Locale.ROOT));
            }
        }

        ConfigurationSection capSec = cfg.getConfigurationSection("affix.caps");
        if (capSec != null) {
            for (String key : capSec.getKeys(false)) {
                double val = capSec.getDouble(key, -1.0);
                if (val > 0.0) {
                    caps.put(key.toLowerCase(Locale.ROOT), val);
                }
            }
        }

        ConfigurationSection weightSec = cfg.getConfigurationSection("affix.rarity-weights");
        if (weightSec != null) {
            for (AffixRarity r : AffixRarity.values()) {
                int w = weightSec.getInt(r.getId(), r.getDefaultWeight());
                rarityWeights.put(r, Math.max(0, w));
            }
        }

        ConfigurationSection reforgeSec = cfg.getConfigurationSection("affix.reforge");
        if (reforgeSec != null) {
            reforgeLapisCost = new int[]{
                    Math.max(0, reforgeSec.getInt("tier1.lapis", 2)),
                    Math.max(0, reforgeSec.getInt("tier2.lapis", 5)),
                    Math.max(0, reforgeSec.getInt("tier3.lapis", 10))
            };
            reforgeLevelCost = new int[]{
                    Math.max(0, reforgeSec.getInt("tier1.levels", 3)),
                    Math.max(0, reforgeSec.getInt("tier2.levels", 8)),
                    Math.max(0, reforgeSec.getInt("tier3.levels", 16))
            };
            reforgeGemDustCost = new int[]{
                    Math.max(0, reforgeSec.getInt("tier1.gem-dust", 0)),
                    Math.max(0, reforgeSec.getInt("tier2.gem-dust", 2)),
                    Math.max(0, reforgeSec.getInt("tier3.gem-dust", 5))
            };
            reforgeEssenceTier = new AffixEssenceTier[]{
                    AffixEssenceTier.fromId(reforgeSec.getString("tier1.essence-tier", "none")),
                    AffixEssenceTier.fromId(reforgeSec.getString("tier2.essence-tier", "low")),
                    AffixEssenceTier.fromId(reforgeSec.getString("tier3.essence-tier", "mid"))
            };
            reforgeEssenceCost = new int[]{
                    Math.max(0, reforgeSec.getInt("tier1.essence-cost", 0)),
                    Math.max(0, reforgeSec.getInt("tier2.essence-cost", 2)),
                    Math.max(0, reforgeSec.getInt("tier3.essence-cost", 2))
            };
            reforgeRarityBias = new double[]{
                    Math.max(0.1, reforgeSec.getDouble("tier1.rarity-bias", 1.0)),
                    Math.max(0.1, reforgeSec.getDouble("tier2.rarity-bias", 1.8)),
                    Math.max(0.1, reforgeSec.getDouble("tier3.rarity-bias", 3.0))
            };
        }

        this.salvageEnabled = cfg.getBoolean("affix.salvage.enabled", true);
        ConfigurationSection salvageYieldSec = cfg.getConfigurationSection("affix.salvage.yield-by-rarity");
        if (salvageYieldSec != null) {
            for (AffixRarity r : AffixRarity.values()) {
                int y = salvageYieldSec.getInt(r.getId(), AffixEssenceTier.defaultYieldForRarity(r));
                salvageYieldByRarity.put(r, Math.max(1, y));
            }
        }

        ConfigurationSection srcSec = cfg.getConfigurationSection("affix.sources");
        if (srcSec != null) {
            this.sourceEnchantTableChance = Math.clamp(srcSec.getDouble("enchant-table-chance", 0.20), 0.0, 1.0);
            this.sourceEnchantTableMaxChance = Math.clamp(
                    srcSec.getDouble("enchant-table-max-chance", 0.50),
                    this.sourceEnchantTableChance,
                    1.0
            );
            this.sourceCraftChance = Math.clamp(srcSec.getDouble("craft-chance", 0.12), 0.0, 1.0);
            this.sourceMobDropGearChance = Math.clamp(srcSec.getDouble("mob-drop-gear-chance", 0.03), 0.0, 1.0);
            this.sourceMobDropEssenceChance = Math.clamp(srcSec.getDouble("mob-drop-essence-chance", 0.05), 0.0, 1.0);
            this.sourceFishingAffixChance = Math.clamp(srcSec.getDouble("fishing-affix-chance", 0.05), 0.0, 1.0);
        }

        ConfigurationSection balSec = cfg.getConfigurationSection("affix.balance");
        if (balSec != null) {
            this.maxOutgoingMultiplier = Math.clamp(balSec.getDouble("max-outgoing-multiplier", 2.50), 1.0, 10.0);
            this.maxLifestealHeal = Math.clamp(balSec.getDouble("max-lifesteal-heal", 6.0), 0.5, 40.0);
            this.lifestealCooldownMs = Math.max(0L, balSec.getLong("lifesteal-cooldown-ms", 400L));
        }

        this.socketAddLevelCost = Math.max(0, cfg.getInt("affix.socket.add-slot-levels", 10));
        this.socketRemoveLevelCost = Math.max(0, cfg.getInt("affix.socket.remove-gem-levels", 5));

        ConfigurationSection cmdSec = cfg.getConfigurationSection("affix.custom-model-data");
        if (cmdSec != null) {
            for (String key : cmdSec.getKeys(false)) {
                int val = cmdSec.getInt(key, 0);
                if (val > 0) {
                    customModelData.put(key.toLowerCase(Locale.ROOT), val);
                }
            }
        }
    }

    public boolean isEnabled() {
        return enabled;
    }

    public double getGlobalMultiplier() {
        return globalMultiplier;
    }

    public boolean isBedrockCompactLore() {
        return bedrockCompactLore;
    }

    public int getGuideTier() {
        return guideTier;
    }

    public Set<String> getSlimefunWhitelist() {
        return Collections.unmodifiableSet(slimefunWhitelist);
    }

    public double getCap(String capKey, double fallback) {
        if (capKey == null) {
            return fallback;
        }
        return caps.getOrDefault(capKey.toLowerCase(Locale.ROOT), fallback);
    }

    public double clampToCap(AffixType type, double value) {
        if (type == null) {
            return Math.max(0.0, value);
        }
        double cap = getCap(type.getCapKey(), Double.MAX_VALUE);
        return Math.min(Math.max(0.0, value), cap);
    }

    public int getRarityWeight(AffixRarity rarity) {
        return rarityWeights.getOrDefault(rarity, rarity.getDefaultWeight());
    }

    public int getReforgeLapisCost(int tierIndex) {
        return reforgeLapisCost[Math.clamp(tierIndex, 0, 2)];
    }

    public int getReforgeLevelCost(int tierIndex) {
        return reforgeLevelCost[Math.clamp(tierIndex, 0, 2)];
    }

    public int getReforgeGemDustCost(int tierIndex) {
        return reforgeGemDustCost[Math.clamp(tierIndex, 0, 2)];
    }

    public AffixEssenceTier getReforgeEssenceTier(int tierIndex) {
        return reforgeEssenceTier[Math.clamp(tierIndex, 0, 2)];
    }

    public int getReforgeEssenceCost(int tierIndex) {
        return reforgeEssenceCost[Math.clamp(tierIndex, 0, 2)];
    }

    public boolean isSalvageEnabled() {
        return enabled && salvageEnabled;
    }

    public int getSalvageYield(AffixRarity rarity) {
        return rarity == null ? 1 : salvageYieldByRarity.getOrDefault(rarity, AffixEssenceTier.defaultYieldForRarity(rarity));
    }

    public double getSourceEnchantTableChance() { return sourceEnchantTableChance; }
    public double getSourceEnchantTableMaxChance() { return sourceEnchantTableMaxChance; }
    public double getSourceCraftChance() { return sourceCraftChance; }
    public double getSourceMobDropGearChance() { return sourceMobDropGearChance; }
    public double getSourceMobDropEssenceChance() { return sourceMobDropEssenceChance; }
    public double getSourceFishingAffixChance() { return sourceFishingAffixChance; }
    public double getMaxOutgoingMultiplier() { return maxOutgoingMultiplier; }
    public double getMaxLifestealHeal() { return maxLifestealHeal; }
    public long getLifestealCooldownMs() { return lifestealCooldownMs; }

    public double getReforgeRarityBias(int tierIndex) {
        return reforgeRarityBias[Math.clamp(tierIndex, 0, 2)];
    }

    public int getSocketAddLevelCost() {
        return socketAddLevelCost;
    }

    public int getSocketRemoveLevelCost() {
        return socketRemoveLevelCost;
    }

    public int getCustomModelData(String key) {
        if (key == null) {
            return 0;
        }
        return customModelData.getOrDefault(key.toLowerCase(Locale.ROOT), 0);
    }
}
