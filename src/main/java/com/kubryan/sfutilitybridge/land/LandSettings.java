package com.kubryan.sfutilitybridge.land;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.logging.Level;

/**
 * 負責讀取、合併預設值與驗證專用設定檔 land.yml。
 */
public final class LandSettings {

    private final SFUtilityBridge plugin;
    private final File file;

    private boolean enabled;
    private boolean allowAllWorlds;
    private Set<String> allowedWorlds = Set.of();
    private Set<String> blockedWorlds = Set.of("sfb_dungeon");

    private int initialArea;
    private int areaPerHour;
    private int maxArea;

    private int maxClaimsPerPlayer;
    private int maxBannedPerClaim = 30;
    private int minWidth;
    private int minDepth;
    private int teleportCooldownSeconds = 5;
    private Claim.MessageChannel defaultMessageChannel = Claim.MessageChannel.ACTIONBAR;

    private int idleTimeoutMinutes;
    private boolean importVanillaPlaytimeOnFirstUse;

    private Material selectionToolMaterial;
    private String selectionToolName;
    private List<String> selectionToolLore;

    private Particle boundaryParticle;
    private double boundarySpacing;
    private int boundaryDurationSeconds;
    private int boundaryUpdateIntervalTicks;

    private final EnumMap<LandFlag, Boolean> defaultFlags = new EnumMap<>(LandFlag.class);

    public LandSettings(SFUtilityBridge plugin) {
        this.plugin = Objects.requireNonNull(plugin, "plugin");
        this.file = new File(plugin.getDataFolder(), "gameplay/land.yml");
        reload();
    }

    public void reload() {
        if (!file.exists()) {
            if (!plugin.getDataFolder().exists()) {
                plugin.getDataFolder().mkdirs();
            }
            if (plugin.getResource("gameplay/land.yml") != null) {
                plugin.saveResource("gameplay/land.yml", false);
            }
        }

        YamlConfiguration cfg = YamlConfiguration.loadConfiguration(file);
        mergeDefaults(cfg);

        this.enabled = cfg.getBoolean("enabled", true);

        List<String> rawWorlds = cfg.getStringList("allowed-worlds");
        Set<String> normalizedWorlds = new HashSet<>();
        boolean wildcard = rawWorlds.isEmpty();
        for (String w : rawWorlds) {
            if (w == null || w.isBlank()) {
                continue;
            }
            String trimmed = w.trim();
            if ("*".equals(trimmed)) {
                wildcard = true;
            } else {
                normalizedWorlds.add(trimmed.toLowerCase(Locale.ROOT));
            }
        }
        this.allowAllWorlds = wildcard;
        this.allowedWorlds = Set.copyOf(normalizedWorlds);

        Set<String> blocked = new HashSet<>();
        blocked.add("sfb_dungeon");
        for (String w : cfg.getStringList("blocked-worlds")) {
            if (w != null && !w.isBlank()) {
                blocked.add(w.trim().toLowerCase(Locale.ROOT));
            }
        }
        this.blockedWorlds = Set.copyOf(blocked);

        this.initialArea = Math.max(25, cfg.getInt("area.initial", 400));
        this.areaPerHour = Math.max(0, cfg.getInt("area.per-hour", 50));
        this.maxArea = Math.max(this.initialArea, cfg.getInt("area.maximum", 10000));

        this.maxClaimsPerPlayer = Math.max(1, cfg.getInt("limits.max-claims-per-player", 5));
        this.maxBannedPerClaim = Math.max(1, cfg.getInt("limits.max-banned-per-claim", 30));
        this.minWidth = Math.max(1, cfg.getInt("limits.minimum-width", 5));
        this.minDepth = Math.max(1, cfg.getInt("limits.minimum-depth", 5));
        this.teleportCooldownSeconds = Math.max(0, cfg.getInt("teleport.cooldown-seconds", 5));
        this.defaultMessageChannel = Claim.MessageChannel.fromString(cfg.getString("messages-channel.default-channel", "ACTIONBAR"));

        this.idleTimeoutMinutes = Math.max(1, cfg.getInt("playtime.idle-timeout-minutes", 5));
        this.importVanillaPlaytimeOnFirstUse = cfg.getBoolean("playtime.import-vanilla-playtime-on-first-use", true);

        this.selectionToolMaterial = parseMaterial(cfg.getString("selection-tool.material", "GOLDEN_SHOVEL"), Material.GOLDEN_SHOVEL);
        this.selectionToolName = cfg.getString("selection-tool.name", "&6&l領地圈選工具");
        List<String> lore = cfg.getStringList("selection-tool.lore");
        this.selectionToolLore = lore.isEmpty()
                ? List.of("&7右鍵點擊方塊設定領地第一點與第二點")
                : List.copyOf(lore);

        this.boundaryParticle = parseParticle(cfg.getString("boundary.particle", "END_ROD"), Particle.END_ROD);
        this.boundarySpacing = Math.clamp(cfg.getDouble("boundary.spacing", 1.0), 0.5, 4.0);
        this.boundaryDurationSeconds = Math.clamp(cfg.getInt("boundary.duration-seconds", 10), 2, 60);
        this.boundaryUpdateIntervalTicks = Math.clamp(cfg.getInt("boundary.update-interval-ticks", 10), 2, 40);

        defaultFlags.clear();
        for (LandFlag flag : LandFlag.values()) {
            boolean val = cfg.getBoolean("default-flags." + flag.key(), flag.fallbackDefault());
            defaultFlags.put(flag, val);
        }
    }

    private void mergeDefaults(YamlConfiguration cfg) {
        try (InputStream stream = plugin.getResource("gameplay/land.yml")) {
            if (stream == null) {
                return;
            }
            YamlConfiguration defaults = YamlConfiguration.loadConfiguration(
                    new InputStreamReader(stream, StandardCharsets.UTF_8)
            );
            boolean modified = false;
            for (String key : defaults.getKeys(true)) {
                if (defaults.isConfigurationSection(key)) {
                    continue;
                }
                if (!cfg.contains(key)) {
                    cfg.set(key, defaults.get(key));
                    modified = true;
                }
            }
            if (modified) {
                cfg.save(file);
            }
        } catch (IOException e) {
            plugin.getLogger().log(Level.WARNING, "合併 land.yml 預設設定時發生錯誤", e);
        }
    }

    private Material parseMaterial(String raw, Material fallback) {
        if (raw == null || raw.isBlank()) {
            return fallback;
        }
        Material mat = Material.matchMaterial(raw.trim());
        return (mat != null && !mat.isAir()) ? mat : fallback;
    }

    private Particle parseParticle(String raw, Particle fallback) {
        if (raw == null || raw.isBlank()) {
            return fallback;
        }
        try {
            return Particle.valueOf(raw.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ignored) {
            return fallback;
        }
    }

    public boolean isEnabled() { return enabled; }

    public boolean isWorldAllowed(String worldName) {
        String dungeonWorld = (plugin.getDungeonManager() != null)
                ? plugin.getDungeonManager().getConfig().getWorldName()
                : "sfb_dungeon";
        return isWorldAllowed(worldName, allowAllWorlds, allowedWorlds, blockedWorlds, dungeonWorld);
    }

    /** 純邏輯世界白名單與硬封鎖檢查（無視 allowed-worlds: ["*"]，便於 JUnit 5 單元測試）。 */
    public static boolean isWorldAllowed(
            String worldName,
            boolean allowAll,
            Set<String> allowed,
            Set<String> blocked,
            String dungeonWorldName
    ) {
        if (worldName == null || worldName.isBlank()) {
            return false;
        }
        String key = worldName.trim().toLowerCase(Locale.ROOT);
        if ("sfb_dungeon".equals(key)) {
            return false;
        }
        if (dungeonWorldName != null && key.equals(dungeonWorldName.trim().toLowerCase(Locale.ROOT))) {
            return false;
        }
        if (blocked != null && blocked.contains(key)) {
            return false;
        }
        return allowAll || (allowed != null && allowed.contains(key));
    }

    public int initialArea() { return initialArea; }
    public int areaPerHour() { return areaPerHour; }
    public int maxArea() { return maxArea; }
    public int maxClaimsPerPlayer() { return maxClaimsPerPlayer; }
    public int maxBannedPerClaim() { return maxBannedPerClaim; }
    public int minWidth() { return minWidth; }
    public int minDepth() { return minDepth; }
    public int teleportCooldownSeconds() { return teleportCooldownSeconds; }
    public Claim.MessageChannel defaultMessageChannel() { return defaultMessageChannel; }
    public int idleTimeoutMinutes() { return idleTimeoutMinutes; }
    public boolean importVanillaPlaytimeOnFirstUse() { return importVanillaPlaytimeOnFirstUse; }
    public Material selectionToolMaterial() { return selectionToolMaterial; }
    public String selectionToolName() { return selectionToolName; }
    public List<String> selectionToolLore() { return selectionToolLore; }
    public Particle boundaryParticle() { return boundaryParticle; }
    public double boundarySpacing() { return boundarySpacing; }
    public int boundaryDurationSeconds() { return boundaryDurationSeconds; }
    public int boundaryUpdateIntervalTicks() { return boundaryUpdateIntervalTicks; }

    public boolean getDefaultFlag(LandFlag flag) {
        return defaultFlags.getOrDefault(flag, flag.fallbackDefault());
    }

    public Map<LandFlag, Boolean> getDefaultFlagsView() {
        return Map.copyOf(defaultFlags);
    }
}