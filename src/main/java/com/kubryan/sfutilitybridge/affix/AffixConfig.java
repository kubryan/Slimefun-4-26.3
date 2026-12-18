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

    // 重鑄三檔消耗設定（青金石數量、經驗等級、寶石粉數量、稀有度加權乘數）
    private int[] reforgeLapisCost = new int[]{2, 5, 10};
    private int[] reforgeLevelCost = new int[]{3, 8, 16};
    private int[] reforgeGemDustCost = new int[]{0, 2, 5};
    private double[] reforgeRarityBias = new double[]{1.0, 1.8, 3.0};
    private int socketAddLevelCost = 10;
    private int socketRemoveLevelCost = 5;

    public AffixConfig() {
        loadDefaults();
    }

    private void loadDefaults() {
        for (AffixRarity r : AffixRarity.values()) {
            rarityWeights.put(r, r.getDefaultWeight());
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
            reforgeRarityBias = new double[]{
                    Math.max(0.1, reforgeSec.getDouble("tier1.rarity-bias", 1.0)),
                    Math.max(0.1, reforgeSec.getDouble("tier2.rarity-bias", 1.8)),
                    Math.max(0.1, reforgeSec.getDouble("tier3.rarity-bias", 3.0))
            };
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
