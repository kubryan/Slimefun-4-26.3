package com.kubryan.sfutilitybridge.dungeon;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.dungeon.DungeonModels.BossDef;
import com.kubryan.sfutilitybridge.dungeon.DungeonModels.BossSkillDef;
import com.kubryan.sfutilitybridge.dungeon.DungeonModels.BossSkillType;
import com.kubryan.sfutilitybridge.dungeon.DungeonModels.DifficultyDef;
import com.kubryan.sfutilitybridge.dungeon.DungeonModels.LootBias;
import com.kubryan.sfutilitybridge.dungeon.DungeonModels.RoomCategory;
import com.kubryan.sfutilitybridge.dungeon.DungeonModels.RoomTemplateDef;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.EntityType;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.logging.Level;

/**
 * 集中載入 {@code gameplay/dungeon.yml}、{@code dungeons/rooms.yml} 與 {@code dungeons/bosses.yml}。
 */
public final class DungeonConfig {

    public static final String DUNGEON_PATH = "gameplay/dungeon.yml";
    public static final String ROOMS_PATH = "dungeons/rooms.yml";
    public static final String BOSSES_PATH = "dungeons/bosses.yml";

    private boolean enabled = false;
    private String worldName = "sfb_dungeon";
    private int maxConcurrentInstances = 6;
    private int instanceSpacing = 256;
    private int roomsPerRun = 3;
    private int timeoutMinutes = 25;
    private int cooldownSeconds = 120;
    private int maxRevives = 3;
    private int reconnectGraceSeconds = 120;
    private int maxMobsPerInstance = 24;

    private Material entryKeyMaterial = Material.AMETHYST_SHARD;
    private int entryKeyAmount = 2;
    private String entryKeyDisplayName = "紫水晶碎片";

    private Material markerSpawnMob = Material.RED_WOOL;
    private Material markerLootChest = Material.YELLOW_WOOL;
    private Material markerBossSpawn = Material.PURPLE_WOOL;
    private Material markerEntranceSpawn = Material.LIME_WOOL;
    private Material markerExitPortal = Material.CYAN_WOOL;
    private Material markerGateSeal = Material.ORANGE_WOOL;
    private Set<Material> markerWhitelist = Collections.emptySet();

    private final Map<String, DifficultyDef> difficulties = new LinkedHashMap<>();
    private final Map<String, RoomTemplateDef> rooms = new LinkedHashMap<>();
    private final Map<String, BossDef> bosses = new LinkedHashMap<>();

    public void load(SFUtilityBridge plugin) {
        if (plugin == null) {
            return;
        }
        FileConfiguration cfg = plugin.getConfig();
        String p = "dungeon";
        this.enabled = cfg.getBoolean(p + ".enabled", false);
        this.worldName = cfg.getString(p + ".world-name", "sfb_dungeon");
        this.maxConcurrentInstances = Math.clamp(cfg.getInt(p + ".max-concurrent-instances", 6), 1, 32);
        this.instanceSpacing = Math.clamp(cfg.getInt(p + ".instance-spacing", 256), 128, 1024);
        this.roomsPerRun = Math.clamp(cfg.getInt(p + ".rooms-per-run", 3), 1, 6);
        this.timeoutMinutes = Math.clamp(cfg.getInt(p + ".timeout-minutes", 25), 5, 120);
        this.cooldownSeconds = Math.clamp(cfg.getInt(p + ".cooldown-seconds", 120), 0, 3600);
        this.maxRevives = Math.clamp(cfg.getInt(p + ".max-revives", 3), 0, 10);
        this.reconnectGraceSeconds = Math.clamp(cfg.getInt(p + ".reconnect-grace-seconds", 120), 15, 600);
        this.maxMobsPerInstance = Math.clamp(cfg.getInt(p + ".max-mobs-per-instance", 24), 4, 60);

        this.entryKeyMaterial = parseMaterial(cfg.getString(p + ".entry-key.material"), Material.AMETHYST_SHARD);
        this.entryKeyAmount = Math.max(0, cfg.getInt(p + ".entry-key.amount", 2));
        this.entryKeyDisplayName = cfg.getString(p + ".entry-key.display-name", "紫水晶碎片");

        this.markerSpawnMob = parseMaterial(cfg.getString(p + ".markers.spawn-mob"), Material.RED_WOOL);
        this.markerLootChest = parseMaterial(cfg.getString(p + ".markers.loot-chest"), Material.YELLOW_WOOL);
        this.markerBossSpawn = parseMaterial(cfg.getString(p + ".markers.boss-spawn"), Material.PURPLE_WOOL);
        this.markerEntranceSpawn = parseMaterial(cfg.getString(p + ".markers.entrance-spawn"), Material.LIME_WOOL);
        this.markerExitPortal = parseMaterial(cfg.getString(p + ".markers.exit-portal"), Material.CYAN_WOOL);
        this.markerGateSeal = parseMaterial(cfg.getString(p + ".markers.gate-seal"), Material.ORANGE_WOOL);
        this.markerWhitelist = EnumSet.of(
                markerSpawnMob, markerLootChest, markerBossSpawn,
                markerEntranceSpawn, markerExitPortal, markerGateSeal
        );

        loadDifficulties(cfg.getConfigurationSection(p + ".difficulties"));
        loadRooms(plugin, ensureResource(plugin, ROOMS_PATH));
        loadBosses(plugin, ensureResource(plugin, BOSSES_PATH));
    }

    private File ensureResource(SFUtilityBridge plugin, String path) {
        File file = new File(plugin.getDataFolder(), path);
        if (!file.exists()) {
            File parent = file.getParentFile();
            if (parent != null && !parent.exists()) {
                parent.mkdirs();
            }
            if (plugin.getResource(path) != null) {
                plugin.saveResource(path, false);
            }
        }
        return file;
    }

    private void loadDifficulties(ConfigurationSection sec) {
        difficulties.clear();
        if (sec != null) {
            for (String id : sec.getKeys(false)) {
                ConfigurationSection d = sec.getConfigurationSection(id);
                if (d == null) continue;
                difficulties.put(id.toLowerCase(Locale.ROOT), new DifficultyDef(
                        id.toLowerCase(Locale.ROOT),
                        d.getString("label", id),
                        Math.max(0.2, d.getDouble("mob-health-mult", 1.0)),
                        Math.max(0.2, d.getDouble("mob-damage-mult", 1.0)),
                        Math.max(0.2, d.getDouble("boss-health-mult", 1.0)),
                        Math.clamp(d.getDouble("elite-chance", 0.2), 0.0, 1.0),
                        Math.max(0, d.getInt("loot-tier-bonus", 0)),
                        Math.max(0, d.getInt("key-amount", entryKeyAmount))
                ));
            }
        }
        if (difficulties.isEmpty()) {
            difficulties.put("normal", DifficultyDef.defaultNormal());
        }
    }

    private void loadRooms(SFUtilityBridge plugin, File file) {
        rooms.clear();
        if (!file.exists()) return;
        YamlConfiguration yml = YamlConfiguration.loadConfiguration(file);
        ConfigurationSection sec = yml.getConfigurationSection("rooms");
        if (sec == null) return;
        for (String id : sec.getKeys(false)) {
            ConfigurationSection r = sec.getConfigurationSection(id);
            if (r == null) continue;
            try {
                RoomCategory cat = RoomCategory.valueOf(r.getString("category", "COMBAT").toUpperCase(Locale.ROOT));
                List<EntityType> mobPool = new ArrayList<>();
                for (String rawMob : r.getStringList("mob-pool")) {
                    try {
                        mobPool.add(EntityType.valueOf(rawMob.trim().toUpperCase(Locale.ROOT)));
                    } catch (IllegalArgumentException ignored) {
                    }
                }
                rooms.put(id, new RoomTemplateDef(
                        id,
                        cat,
                        r.getString("display-name", id),
                        Math.clamp(r.getInt("width", 15), 5, 31),
                        Math.clamp(r.getInt("height", 8), 5, 16),
                        Math.clamp(r.getInt("length", 15), 5, 31),
                        Math.max(0, r.getInt("weight", 1)),
                        Math.max(0, r.getInt("waves", 1)),
                        r.getBoolean("enabled", true),
                        r.getString("boss-id", ""),
                        List.copyOf(mobPool)
                ));
            } catch (Exception ex) {
                plugin.getLogger().log(Level.WARNING, "解析地牢房間模板失敗: " + id, ex);
            }
        }
    }

    private void loadBosses(SFUtilityBridge plugin, File file) {
        bosses.clear();
        if (!file.exists()) return;
        YamlConfiguration yml = YamlConfiguration.loadConfiguration(file);
        ConfigurationSection sec = yml.getConfigurationSection("bosses");
        if (sec == null) return;
        for (String id : sec.getKeys(false)) {
            ConfigurationSection b = sec.getConfigurationSection(id);
            if (b == null) continue;
            try {
                EntityType entityType = EntityType.valueOf(
                        b.getString("entity-type", "WITHER_SKELETON").toUpperCase(Locale.ROOT));
                LootBias bias;
                try {
                    bias = LootBias.valueOf(b.getString("loot-bias", "MELEE").toUpperCase(Locale.ROOT));
                } catch (IllegalArgumentException ex) {
                    bias = LootBias.MELEE;
                }
                List<BossSkillDef> skills = new ArrayList<>();
                for (Map<?, ?> map : b.getMapList("skills")) {
                    Object rawType = map.get("type");
                    if (rawType == null) continue;
                    BossSkillType type;
                    try {
                        type = BossSkillType.valueOf(rawType.toString().toUpperCase(Locale.ROOT));
                    } catch (IllegalArgumentException ex) {
                        continue;
                    }
                    EntityType summon = EntityType.SKELETON;
                    if (map.get("summon-type") != null) {
                        try {
                            summon = EntityType.valueOf(map.get("summon-type").toString().toUpperCase(Locale.ROOT));
                        } catch (IllegalArgumentException ignored) {
                        }
                    }
                    skills.add(new BossSkillDef(
                            type,
                            toInt(map.get("phase"), 1),
                            Math.max(3, toInt(map.get("cooldown-seconds"), 10)),
                            Math.clamp(toInt(map.get("windup-ticks"), 30), 20, 60),
                            Math.max(1.5, toDouble(map.get("radius"), 4.5)),
                            Math.max(1.0, toDouble(map.get("damage"), 6.0)),
                            Math.max(1, toInt(map.get("summon-count"), toInt(map.get("projectile-count"), 2))),
                            summon,
                            map.get("hazard-kind") != null ? map.get("hazard-kind").toString().toUpperCase(Locale.ROOT) : "POISON",
                            map.get("warning") != null ? map.get("warning").toString() : "&c⚠ Boss 技能前搖！"
                    ));
                }
                bosses.put(id, new BossDef(
                        id,
                        b.getString("display-name", id),
                        entityType,
                        Math.max(40.0, b.getDouble("max-health", 200.0)),
                        Math.clamp(b.getDouble("damage-cap-percent", 0.09), 0.02, 1.0),
                        bias,
                        Math.clamp(b.getDouble("phase-two-threshold", 0.5), 0.1, 0.9),
                        b.getString("bossbar-color", "PURPLE").toUpperCase(Locale.ROOT),
                        List.copyOf(skills)
                ));
            } catch (Exception ex) {
                plugin.getLogger().log(Level.WARNING, "解析地牢 Boss 設定失敗: " + id, ex);
            }
        }
    }

    private static Material parseMaterial(String raw, Material fallback) {
        if (raw == null || raw.isBlank()) return fallback;
        Material m = Material.matchMaterial(raw.trim());
        return m != null ? m : fallback;
    }

    private static int toInt(Object val, int fallback) {
        if (val instanceof Number n) return n.intValue();
        try {
            return val != null ? Integer.parseInt(val.toString().trim()) : fallback;
        } catch (NumberFormatException ex) {
            return fallback;
        }
    }

    private static double toDouble(Object val, double fallback) {
        if (val instanceof Number n) return n.doubleValue();
        try {
            return val != null ? Double.parseDouble(val.toString().trim()) : fallback;
        } catch (NumberFormatException ex) {
            return fallback;
        }
    }

    public boolean isEnabled() { return enabled; }
    public String getWorldName() { return worldName; }
    public int getMaxConcurrentInstances() { return maxConcurrentInstances; }
    public int getInstanceSpacing() { return instanceSpacing; }
    public int getRoomsPerRun() { return roomsPerRun; }
    public int getTimeoutMinutes() { return timeoutMinutes; }
    public long getTimeoutMillis() { return timeoutMinutes * 60_000L; }
    public int getCooldownSeconds() { return cooldownSeconds; }
    public int getMaxRevives() { return maxRevives; }
    public int getReconnectGraceSeconds() { return reconnectGraceSeconds; }
    public int getMaxMobsPerInstance() { return maxMobsPerInstance; }
    public Material getEntryKeyMaterial() { return entryKeyMaterial; }
    public int getEntryKeyAmount() { return entryKeyAmount; }
    public String getEntryKeyDisplayName() { return entryKeyDisplayName; }
    public Material getMarkerSpawnMob() { return markerSpawnMob; }
    public Material getMarkerLootChest() { return markerLootChest; }
    public Material getMarkerBossSpawn() { return markerBossSpawn; }
    public Material getMarkerEntranceSpawn() { return markerEntranceSpawn; }
    public Material getMarkerExitPortal() { return markerExitPortal; }
    public Material getMarkerGateSeal() { return markerGateSeal; }
    public Set<Material> getMarkerWhitelist() { return markerWhitelist; }
    public Map<String, DifficultyDef> getDifficulties() { return difficulties; }
    public DifficultyDef getDifficulty(String id) {
        if (id == null) return difficulties.values().iterator().next();
        return difficulties.getOrDefault(id.toLowerCase(Locale.ROOT), difficulties.values().iterator().next());
    }
    public Map<String, RoomTemplateDef> getRooms() { return rooms; }
    public Map<String, BossDef> getBosses() { return bosses; }
    public BossDef getBoss(String id) { return bosses.get(id); }
}
