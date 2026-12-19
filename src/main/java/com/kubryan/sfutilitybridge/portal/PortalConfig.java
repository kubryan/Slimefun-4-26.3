package com.kubryan.sfutilitybridge.portal;

import org.bukkit.Material;
import org.bukkit.configuration.file.FileConfiguration;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * 科技傳送門網路設定快照（對應 {@code gameplay/portal.yml} 的 {@code portal.*} 區塊）。
 */
public final class PortalConfig {

    public static final String DEFAULT_DUNGEON_WORLD = "sfb_dungeon";

    /** 框架驗證所需之純數值上下限（無 Bukkit 依賴，便於單元測試）。 */
    public record FrameLimits(
            int minInnerWidth,
            int maxInnerWidth,
            int minInnerHeight,
            int maxInnerHeight,
            boolean allowMissingCorners
    ) {
        public static FrameLimits defaults() {
            return new FrameLimits(1, 15, 2, 15, true);
        }
    }

    private final boolean enabled;
    private final Set<String> allowedWorlds;
    private final Material frameMaterial;
    private final Material coreMaterial;
    private final int guideTier;
    private final FrameLimits frameLimits;
    private final int craftOutputAmount;
    private final int maxFrequenciesPerPlayer;
    private final int maxTrustedPerFrequency;
    private final PortalColor defaultColor;
    private final int cooldownSeconds;
    private final int checkIntervalTicks;
    private final boolean bringTamedPets;
    private final boolean bringLeashedPeacefulMobs;
    private final double companionRadius;
    private final double bedrockParticleScale;

    public PortalConfig(
            boolean enabled,
            Set<String> allowedWorlds,
            Material frameMaterial,
            Material coreMaterial,
            int guideTier,
            FrameLimits frameLimits,
            int craftOutputAmount,
            int maxFrequenciesPerPlayer,
            int maxTrustedPerFrequency,
            PortalColor defaultColor,
            int cooldownSeconds,
            int checkIntervalTicks,
            boolean bringTamedPets,
            boolean bringLeashedPeacefulMobs,
            double companionRadius,
            double bedrockParticleScale
    ) {
        this.enabled = enabled;
        this.allowedWorlds = Set.copyOf(allowedWorlds);
        this.frameMaterial = frameMaterial != null ? frameMaterial : Material.DEEPSLATE_BRICKS;
        this.coreMaterial = coreMaterial != null ? coreMaterial : Material.LODESTONE;
        this.guideTier = guideTier;
        this.frameLimits = frameLimits != null ? frameLimits : FrameLimits.defaults();
        this.craftOutputAmount = Math.max(4, Math.min(8, craftOutputAmount));
        this.maxFrequenciesPerPlayer = Math.max(1, maxFrequenciesPerPlayer);
        this.maxTrustedPerFrequency = Math.max(1, maxTrustedPerFrequency);
        this.defaultColor = defaultColor != null ? defaultColor : PortalColor.CYAN;
        this.cooldownSeconds = Math.max(0, cooldownSeconds);
        this.checkIntervalTicks = Math.max(1, checkIntervalTicks);
        this.bringTamedPets = bringTamedPets;
        this.bringLeashedPeacefulMobs = bringLeashedPeacefulMobs;
        this.companionRadius = Math.max(0.0, companionRadius);
        this.bedrockParticleScale = Math.max(0.0, Math.min(1.0, bedrockParticleScale));
    }

    public static PortalConfig fromConfig(FileConfiguration cfg) {
        boolean enabled = cfg.getBoolean("portal.enabled", false);

        List<String> rawWorlds = cfg.getStringList("portal.allowed-worlds");
        Set<String> worlds = new LinkedHashSet<>();
        if (rawWorlds.isEmpty()) {
            worlds.add("world");
            worlds.add("world_nether");
            worlds.add("world_the_end");
        } else {
            for (String w : rawWorlds) {
                if (w != null && !w.isBlank()) {
                    worlds.add(w.trim().toLowerCase(Locale.ROOT));
                }
            }
        }

        Material frameMat = parseBlockMaterial(cfg.getString("portal.items.frame-material"), Material.DEEPSLATE_BRICKS);
        Material coreMat = parseBlockMaterial(cfg.getString("portal.items.core-material"), Material.LODESTONE);
        int guideTier = cfg.getInt("portal.items.guide-tier", -96);

        int minW = Math.max(1, cfg.getInt("portal.frame.min-inner-width", 1));
        int maxW = Math.max(minW, Math.min(31, cfg.getInt("portal.frame.max-inner-width", 15)));
        int minH = Math.max(2, cfg.getInt("portal.frame.min-inner-height", 2));
        int maxH = Math.max(minH, Math.min(31, cfg.getInt("portal.frame.max-inner-height", 15)));
        boolean allowMissingCorners = cfg.getBoolean("portal.frame.allow-missing-corners", true);
        int craftOutput = cfg.getInt("portal.frame.craft-output-amount", 6);

        int maxFreq = cfg.getInt("portal.frequency.max-per-player", 10);
        int maxTrusted = cfg.getInt("portal.frequency.max-trusted-per-frequency", 15);
        PortalColor defaultColor = PortalColor.fromNameOrDefault(
                cfg.getString("portal.frequency.default-color"), PortalColor.CYAN);

        int cooldownSec = cfg.getInt("portal.teleport.cooldown-seconds", 4);
        int intervalTicks = cfg.getInt("portal.teleport.check-interval-ticks", 4);
        boolean bringPets = cfg.getBoolean("portal.teleport.bring-tamed-pets", true);
        boolean bringLeashed = cfg.getBoolean("portal.teleport.bring-leashed-peaceful-mobs", true);
        double compRadius = cfg.getDouble("portal.teleport.companion-radius", 5.0);
        double bedrockScale = cfg.getDouble("portal.teleport.bedrock-particle-scale", 0.4);

        return new PortalConfig(
                enabled,
                worlds,
                frameMat,
                coreMat,
                guideTier,
                new FrameLimits(minW, maxW, minH, maxH, allowMissingCorners),
                craftOutput,
                maxFreq,
                maxTrusted,
                defaultColor,
                cooldownSec,
                intervalTicks,
                bringPets,
                bringLeashed,
                compRadius,
                bedrockScale
        );
    }

    private static Material parseBlockMaterial(String raw, Material fallback) {
        if (raw == null || raw.isBlank()) {
            return fallback;
        }
        Material mat = Material.matchMaterial(raw.trim());
        return (mat != null && mat.isBlock()) ? mat : fallback;
    }

    public boolean isEnabled() {
        return enabled;
    }

    public Set<String> getAllowedWorlds() {
        return allowedWorlds;
    }

    /** 判斷指定世界是否允許放置與連入科技傳送門（硬封鎖地牢世界）。 */
    public boolean isWorldAllowed(String worldName, String dungeonWorldName) {
        if (worldName == null || worldName.isBlank()) {
            return false;
        }
        String key = worldName.trim().toLowerCase(Locale.ROOT);
        if (key.equals(DEFAULT_DUNGEON_WORLD)) {
            return false;
        }
        if (dungeonWorldName != null && key.equals(dungeonWorldName.trim().toLowerCase(Locale.ROOT))) {
            return false;
        }
        return allowedWorlds.contains(key);
    }

    public Material getFrameMaterial() {
        return frameMaterial;
    }

    public Material getCoreMaterial() {
        return coreMaterial;
    }

    public int getGuideTier() {
        return guideTier;
    }

    public FrameLimits getFrameLimits() {
        return frameLimits;
    }

    public int getCraftOutputAmount() {
        return craftOutputAmount;
    }

    public int getMaxFrequenciesPerPlayer() {
        return maxFrequenciesPerPlayer;
    }

    public int getMaxTrustedPerFrequency() {
        return maxTrustedPerFrequency;
    }

    public PortalColor getDefaultColor() {
        return defaultColor;
    }

    public int getCooldownSeconds() {
        return cooldownSeconds;
    }

    public int getCheckIntervalTicks() {
        return checkIntervalTicks;
    }

    public boolean isBringTamedPets() {
        return bringTamedPets;
    }

    public boolean isBringLeashedPeacefulMobs() {
        return bringLeashedPeacefulMobs;
    }

    public double getCompanionRadius() {
        return companionRadius;
    }

    public double getBedrockParticleScale() {
        return bedrockParticleScale;
    }
}
