package com.kubryan.sfutilitybridge.apotheosis;

import com.kubryan.sfutilitybridge.affix.GemPurity;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.EntityType;

import java.util.Collections;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 對應 {@code gameplay/apotheosis-expansion.yml} 的強型別設定模型。
 */
public final class ApotheosisConfig {

    private boolean enabled = true;
    private boolean spawnerModdingEnabled = true;
    private boolean enchantingStatsEnabled = true;
    private boolean potionCharmsEnabled = false;
    private boolean instancedLootEnabled = true;
    private boolean invaderAnnounceEnabled = false;
    private boolean rogueSpawnersEnabled = true;
    private boolean gemCrushingEnabled = true;

    // 1. 刷怪籠改造參數
    private int spawnerMaxNearbyEntities = 16;
    private int spawnerMaxPerChunk = 2;
    private int spawnerMaxPerLand = 8;
    private int spawnerPersistentCap = 16;
    private int spawnerMaxSpeedUp = 8;
    private int spawnerMaxSlowDown = 8;
    private int spawnerMaxCountUp = 4;
    private int spawnerMaxRangeUp = 4;
    private final Set<EntityType> spawnerEggWhitelist = EnumSet.noneOf(EntityType.class);

    // 2. 附魔台屬性化參數
    private int enchantingMaxPower = 50;
    private int enchantingSpecialUnlockPower = 30;
    private boolean overCapEnabled = true;
    private int overCapExtraLevels = 2;
    private int overCapHardMaxLevel = 8;
    private int overCapTableMinPower = 40;
    private int overCapTableMinCost = 35;
    private double overCapTableBaseChance = 0.10;
    private double overCapTableMaxChance = 0.35;
    private int overCapAnvilExtraCostPerLevel = 10;

    // 4. 個人化戰利品箱參數
    private double instancedLootAffixChance = 0.25;
    private double instancedLootGemChance = 0.30;
    private double instancedLootParticleRange = 16.0;

    // 6. 野外流氓刷怪籠參數
    private double rogueSpawnerChance = 0.005;
    private boolean rogueUseChunkLoadFallback = false;
    private int rogueMaxChunksPerTick = 2;
    private final Set<String> rogueWorlds = new HashSet<>();

    // 7. 寶石粉參數
    private int gemDustCustomModelData = 0;
    private final Map<GemPurity, Integer> dustYieldByPurity = new EnumMap<>(GemPurity.class);

    public ApotheosisConfig() {
        loadDefaults();
    }

    private void loadDefaults() {
        spawnerEggWhitelist.clear();
        spawnerEggWhitelist.addAll(Set.of(
                EntityType.ZOMBIE,
                EntityType.SKELETON,
                EntityType.SPIDER,
                EntityType.CAVE_SPIDER,
                EntityType.CREEPER,
                EntityType.HUSK,
                EntityType.STRAY,
                EntityType.DROWNED,
                EntityType.BLAZE,
                EntityType.SLIME,
                EntityType.MAGMA_CUBE,
                EntityType.ENDERMAN
        ));

        rogueWorlds.clear();
        rogueWorlds.add("world");

        dustYieldByPurity.clear();
        dustYieldByPurity.put(GemPurity.CRACKED, 1);
        dustYieldByPurity.put(GemPurity.FLAWED, 2);
        dustYieldByPurity.put(GemPurity.NORMAL, 4);
        dustYieldByPurity.put(GemPurity.FLAWLESS, 8);
        dustYieldByPurity.put(GemPurity.PERFECT, 16);
    }

    public void load(FileConfiguration cfg) {
        loadDefaults();
        if (cfg == null) {
            return;
        }
        String root = "apotheosis-expansion";
        this.enabled = cfg.getBoolean(root + ".enabled", true);
        this.spawnerModdingEnabled = cfg.getBoolean(root + ".spawner-modding", true);
        this.enchantingStatsEnabled = cfg.getBoolean(root + ".enchanting-stats", true);
        this.potionCharmsEnabled = cfg.getBoolean(root + ".potion-charms", false);
        this.instancedLootEnabled = cfg.getBoolean(root + ".instanced-loot", true);
        this.invaderAnnounceEnabled = cfg.getBoolean(root + ".invader-announce", false);
        this.rogueSpawnersEnabled = cfg.getBoolean(root + ".rogue-spawners", true);
        this.gemCrushingEnabled = cfg.getBoolean(root + ".gem-crushing", true);

        this.spawnerMaxNearbyEntities = Math.clamp(cfg.getInt(root + ".spawner.max-nearby-entities", 16), 4, 32);
        this.spawnerMaxPerChunk = Math.clamp(cfg.getInt(root + ".spawner.max-per-chunk", 2), 1, 8);
        this.spawnerMaxPerLand = Math.clamp(cfg.getInt(root + ".spawner.max-per-land", 8), 1, 64);
        this.spawnerPersistentCap = Math.clamp(cfg.getInt(root + ".spawner.persistent-cap", 16), 1, 32);
        this.spawnerMaxSpeedUp = Math.clamp(cfg.getInt(root + ".spawner.max-speed-up", 8), 1, 16);
        this.spawnerMaxSlowDown = Math.clamp(cfg.getInt(root + ".spawner.max-slow-down", 8), 1, 16);
        this.spawnerMaxCountUp = Math.clamp(cfg.getInt(root + ".spawner.max-count-up", 4), 1, 8);
        this.spawnerMaxRangeUp = Math.clamp(cfg.getInt(root + ".spawner.max-range-up", 4), 1, 8);

        List<String> eggList = cfg.getStringList(root + ".spawner.egg-whitelist");
        if (!eggList.isEmpty()) {
            spawnerEggWhitelist.clear();
            for (String raw : eggList) {
                if (raw == null || raw.isBlank()) {
                    continue;
                }
                try {
                    spawnerEggWhitelist.add(EntityType.valueOf(raw.trim().toUpperCase(Locale.ROOT)));
                } catch (IllegalArgumentException ignored) {
                }
            }
        }

        this.enchantingMaxPower = Math.clamp(cfg.getInt(root + ".enchanting.max-power", 50), 30, 60);
        this.enchantingSpecialUnlockPower = Math.clamp(cfg.getInt(root + ".enchanting.special-unlock-power", 30), 15, 50);

        String overCap = root + ".enchanting.over-cap";
        this.overCapEnabled = cfg.getBoolean(overCap + ".enabled", true);
        this.overCapExtraLevels = Math.clamp(cfg.getInt(overCap + ".extra-levels", 2), 0, 10);
        this.overCapHardMaxLevel = Math.clamp(cfg.getInt(overCap + ".hard-max-level", 8), 2, 10);
        this.overCapTableMinPower = Math.clamp(cfg.getInt(overCap + ".table-min-power", 40), 30, 60);
        this.overCapTableMinCost = Math.clamp(cfg.getInt(overCap + ".table-min-cost", 35), 1, 60);
        this.overCapTableBaseChance = Math.clamp(cfg.getDouble(overCap + ".table-base-chance", 0.10), 0.0, 1.0);
        this.overCapTableMaxChance = Math.clamp(
                cfg.getDouble(overCap + ".table-max-chance", 0.35),
                this.overCapTableBaseChance,
                1.0
        );
        this.overCapAnvilExtraCostPerLevel = Math.clamp(cfg.getInt(overCap + ".anvil-extra-cost-per-over-level", 10), 0, 100);

        this.instancedLootAffixChance = Math.clamp(cfg.getDouble(root + ".instanced-loot-options.affix-chance", 0.25), 0.0, 1.0);
        this.instancedLootGemChance = Math.clamp(cfg.getDouble(root + ".instanced-loot-options.gem-chance", 0.30), 0.0, 1.0);
        this.instancedLootParticleRange = Math.clamp(cfg.getDouble(root + ".instanced-loot-options.particle-range", 16.0), 4.0, 32.0);

        this.rogueSpawnerChance = Math.clamp(cfg.getDouble(root + ".rogue-spawner.chance", 0.005), 0.0, 0.25);
        this.rogueUseChunkLoadFallback = cfg.getBoolean(root + ".rogue-spawner.use-chunk-load-fallback", false);
        this.rogueMaxChunksPerTick = Math.clamp(cfg.getInt(root + ".rogue-spawner.max-chunks-per-tick", 2), 1, 5);
        List<String> worlds = cfg.getStringList(root + ".rogue-spawner.worlds");
        if (!worlds.isEmpty()) {
            rogueWorlds.clear();
            for (String w : worlds) {
                if (w != null && !w.isBlank()) {
                    rogueWorlds.add(w.trim().toLowerCase(Locale.ROOT));
                }
            }
        }

        this.gemDustCustomModelData = Math.max(0, cfg.getInt(root + ".gem-dust.custom-model-data", 0));
        ConfigurationSection yieldSec = cfg.getConfigurationSection(root + ".gem-dust.yield");
        if (yieldSec != null) {
            for (GemPurity p : GemPurity.values()) {
                int y = yieldSec.getInt(p.getId(), dustYieldByPurity.getOrDefault(p, 1));
                dustYieldByPurity.put(p, Math.max(1, y));
            }
        }
    }

    public boolean isEnabled() { return enabled; }
    public boolean isSpawnerModdingEnabled() { return enabled && spawnerModdingEnabled; }
    public boolean isEnchantingStatsEnabled() { return enabled && enchantingStatsEnabled; }
    public boolean isPotionCharmsEnabled() { return enabled && potionCharmsEnabled; }
    public boolean isInstancedLootEnabled() { return enabled && instancedLootEnabled; }
    public boolean isInvaderAnnounceEnabled() { return enabled && invaderAnnounceEnabled; }
    public boolean isRogueSpawnersEnabled() { return enabled && rogueSpawnersEnabled; }
    public boolean isGemCrushingEnabled() { return enabled && gemCrushingEnabled; }

    public int getSpawnerMaxNearbyEntities() { return spawnerMaxNearbyEntities; }
    public int getSpawnerMaxPerChunk() { return spawnerMaxPerChunk; }
    public int getSpawnerMaxPerLand() { return spawnerMaxPerLand; }
    public int getSpawnerPersistentCap() { return spawnerPersistentCap; }
    public int getSpawnerMaxSpeedUp() { return spawnerMaxSpeedUp; }
    public int getSpawnerMaxSlowDown() { return spawnerMaxSlowDown; }
    public int getSpawnerMaxCountUp() { return spawnerMaxCountUp; }
    public int getSpawnerMaxRangeUp() { return spawnerMaxRangeUp; }
    public Set<EntityType> getSpawnerEggWhitelist() { return Collections.unmodifiableSet(spawnerEggWhitelist); }

    public int getEnchantingMaxPower() { return enchantingMaxPower; }
    public int getEnchantingSpecialUnlockPower() { return enchantingSpecialUnlockPower; }
    public boolean isOverCapEnabled() { return enabled && overCapEnabled; }
    public int getOverCapExtraLevels() { return overCapExtraLevels; }
    public int getOverCapHardMaxLevel() { return overCapHardMaxLevel; }
    public int getOverCapTableMinPower() { return overCapTableMinPower; }
    public int getOverCapTableMinCost() { return overCapTableMinCost; }
    public double getOverCapTableBaseChance() { return overCapTableBaseChance; }
    public double getOverCapTableMaxChance() { return overCapTableMaxChance; }
    public int getOverCapAnvilExtraCostPerLevel() { return overCapAnvilExtraCostPerLevel; }

    public double getInstancedLootAffixChance() { return instancedLootAffixChance; }
    public double getInstancedLootGemChance() { return instancedLootGemChance; }
    public double getInstancedLootParticleRange() { return instancedLootParticleRange; }

    public double getRogueSpawnerChance() { return rogueSpawnerChance; }
    public boolean isRogueUseChunkLoadFallback() { return rogueUseChunkLoadFallback; }
    public int getRogueMaxChunksPerTick() { return rogueMaxChunksPerTick; }
    public boolean isRogueWorldAllowed(String worldName) {
        return worldName != null && rogueWorlds.contains(worldName.trim().toLowerCase(Locale.ROOT));
    }

    public int getGemDustCustomModelData() { return gemDustCustomModelData; }

    public int getDustYield(GemPurity purity) {
        return purity == null ? 1 : dustYieldByPurity.getOrDefault(purity, 1);
    }
}
