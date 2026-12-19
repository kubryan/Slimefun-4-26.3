package com.kubryan.sfutilitybridge.elite;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.EntityType;

import java.util.Collections;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 對應 {@code gameplay/elite.yml} 的強型別設定模型。
 */
public final class EliteConfig {

    public enum LootMode {
        INDIVIDUAL,
        COOP_TOTAL;

        public static LootMode parse(String raw) {
            if (raw != null && raw.trim().equalsIgnoreCase("COOP_TOTAL")) {
                return COOP_TOTAL;
            }
            return INDIVIDUAL;
        }
    }

    private boolean enabled = true;
    private double naturalSpawnChance = 0.04;
    private long chunkGroupCooldownSeconds = 180L;
    private double entityDamageScale = 0.65;
    private double maxCombinedDamageMult = 3.20;
    private boolean oneShotGateEnabled = true;
    private double bossBarRange = 28.0;
    private int mcmmoXpCapPerElite = 500;
    private LootMode lootMode = LootMode.COOP_TOTAL;
    private double coopMinTotalRatio = 0.50;
    private double individualMinRatio = 0.35;
    private boolean invaderEnabled = false;

    private final Set<EntityType> naturalWhitelist = EnumSet.noneOf(EntityType.class);
    private final Map<String, Integer> worldTiers = new HashMap<>();
    private final Map<String, Integer> galactifunPlanetTiers = new HashMap<>();

    // Galactifun 距離公里分級門檻（由遠到近）
    private double distTier1Km = 1_000_000.0;
    private double distTier2Km = 500_000_000.0;
    private double distTier3Km = 1_200_000_000.0;

    public EliteConfig() {
        loadDefaults();
    }

    private void loadDefaults() {
        naturalWhitelist.clear();
        naturalWhitelist.addAll(Set.of(
                EntityType.ZOMBIE,
                EntityType.SKELETON,
                EntityType.SPIDER,
                EntityType.CAVE_SPIDER,
                EntityType.CREEPER,
                EntityType.HUSK,
                EntityType.STRAY,
                EntityType.DROWNED,
                EntityType.WITHER_SKELETON,
                EntityType.BLAZE,
                EntityType.PIGLIN_BRUTE,
                EntityType.ENDERMAN,
                EntityType.PILLAGER,
                EntityType.VINDICATOR,
                EntityType.BOGGED,
                EntityType.BREEZE
        ));
        worldTiers.clear();
        worldTiers.put("world", 0);
        worldTiers.put("world_nether", 1);
        worldTiers.put("world_the_end", 2);

        galactifunPlanetTiers.clear();
        galactifunPlanetTiers.put("the_moon", 1);
        galactifunPlanetTiers.put("mars", 2);
        galactifunPlanetTiers.put("venus", 2);
        galactifunPlanetTiers.put("io", 3);
        galactifunPlanetTiers.put("europa", 3);
        galactifunPlanetTiers.put("titan", 3);
    }

    public void load(FileConfiguration cfg) {
        loadDefaults();
        if (cfg == null) {
            return;
        }
        this.enabled = cfg.getBoolean("elite.enabled", true);
        this.naturalSpawnChance = Math.clamp(cfg.getDouble("elite.natural-spawn-chance", 0.04), 0.0, 1.0);
        this.chunkGroupCooldownSeconds = Math.max(0L, cfg.getLong("elite.chunk-group-cooldown-seconds", 180L));
        this.entityDamageScale = Math.clamp(cfg.getDouble("elite.entity-damage-scale", 0.65), 0.1, 2.0);
        this.maxCombinedDamageMult = Math.clamp(cfg.getDouble("elite.max-combined-damage-mult", 3.20), 1.0, 10.0);
        this.oneShotGateEnabled = cfg.getBoolean("elite.one-shot-gate", true);
        this.bossBarRange = Math.clamp(cfg.getDouble("elite.bossbar-range", 28.0), 8.0, 64.0);
        this.mcmmoXpCapPerElite = Math.max(0, cfg.getInt("elite.mcmmo-xp-cap", 500));
        this.lootMode = LootMode.parse(cfg.getString("elite.loot-attribution.mode", "COOP_TOTAL"));
        this.coopMinTotalRatio = Math.clamp(cfg.getDouble("elite.loot-attribution.coop-min-total-ratio", 0.50), 0.1, 1.0);
        this.individualMinRatio = Math.clamp(cfg.getDouble("elite.loot-attribution.individual-min-ratio", 0.35), 0.1, 1.0);
        this.invaderEnabled = cfg.getBoolean("elite.invader.enabled", false);

        List<String> wl = cfg.getStringList("elite.natural-whitelist");
        if (!wl.isEmpty()) {
            naturalWhitelist.clear();
            for (String raw : wl) {
                if (raw == null || raw.isBlank()) {
                    continue;
                }
                try {
                    naturalWhitelist.add(EntityType.valueOf(raw.trim().toUpperCase(Locale.ROOT)));
                } catch (IllegalArgumentException ignored) {
                }
            }
        }

        ConfigurationSection wt = cfg.getConfigurationSection("elite.world-tiers");
        if (wt != null) {
            for (String worldName : wt.getKeys(false)) {
                worldTiers.put(worldName.trim().toLowerCase(Locale.ROOT), Math.clamp(wt.getInt(worldName, 0), 0, 5));
            }
        }

        ConfigurationSection gf = cfg.getConfigurationSection("elite.galactifun.planet-tiers");
        if (gf != null) {
            for (String planetId : gf.getKeys(false)) {
                galactifunPlanetTiers.put(planetId.trim().toLowerCase(Locale.ROOT), Math.clamp(gf.getInt(planetId, 0), 0, 5));
            }
        }

        this.distTier1Km = Math.max(1.0, cfg.getDouble("elite.galactifun.distance-thresholds-km.tier1", 1_000_000.0));
        this.distTier2Km = Math.max(distTier1Km, cfg.getDouble("elite.galactifun.distance-thresholds-km.tier2", 500_000_000.0));
        this.distTier3Km = Math.max(distTier2Km, cfg.getDouble("elite.galactifun.distance-thresholds-km.tier3", 1_200_000_000.0));
    }

    public boolean isEnabled() {
        return enabled;
    }

    public double getNaturalSpawnChance() {
        return naturalSpawnChance;
    }

    public long getChunkGroupCooldownMillis() {
        return chunkGroupCooldownSeconds * 1000L;
    }

    public double getEntityDamageScale() {
        return entityDamageScale;
    }

    public double getMaxCombinedDamageMult() {
        return maxCombinedDamageMult;
    }

    public boolean isOneShotGateEnabled() {
        return oneShotGateEnabled;
    }

    public double getBossBarRange() {
        return bossBarRange;
    }

    public int getMcmmoXpCapPerElite() {
        return mcmmoXpCapPerElite;
    }

    public LootMode getLootMode() {
        return lootMode;
    }

    public double getCoopMinTotalRatio() {
        return coopMinTotalRatio;
    }

    public double getIndividualMinRatio() {
        return individualMinRatio;
    }

    public boolean isInvaderEnabled() {
        return invaderEnabled;
    }

    public Set<EntityType> getNaturalWhitelist() {
        return Collections.unmodifiableSet(naturalWhitelist);
    }

    public Integer getManualWorldTier(String worldName) {
        if (worldName == null) {
            return null;
        }
        return worldTiers.get(worldName.trim().toLowerCase(Locale.ROOT));
    }

    public Integer getGalactifunPlanetTier(String planetId) {
        if (planetId == null) {
            return null;
        }
        return galactifunPlanetTiers.get(planetId.trim().toLowerCase(Locale.ROOT));
    }

    public int resolveDistanceTierKm(double distanceKm) {
        if (distanceKm >= distTier3Km) {
            return 3;
        }
        if (distanceKm >= distTier2Km) {
            return 2;
        }
        if (distanceKm >= distTier1Km) {
            return 1;
        }
        return 0;
    }

    /**
     * 依規格計算縮放後的實體傷害倍率：{@code 1 + (rawMult - 1) * entityDamageScale}。
     */
    public double scaleDamageMultiplier(double rawMult) {
        return 1.0 + (Math.max(1.0, rawMult) - 1.0) * entityDamageScale;
    }
}
