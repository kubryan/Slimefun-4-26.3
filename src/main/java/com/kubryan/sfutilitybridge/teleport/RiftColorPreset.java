package com.kubryan.sfutilitybridge.teleport;

import org.bukkit.Color;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;

/**
 * 「次元裂隙（奇異博士傳送門）」的四種配色預設。
 */
public enum RiftColorPreset {

    GOLD_SPARK(
            "GOLD_SPARK",
            "經典金橘火花",
            Material.BLAZE_POWDER,
            Color.fromRGB(255, 145, 25),
            Color.fromRGB(255, 215, 85),
            Particle.FLAME,
            Particle.PORTAL
    ),
    VOID_PURPLE(
            "VOID_PURPLE",
            "終界紫黑裂隙",
            Material.AMETHYST_SHARD,
            Color.fromRGB(165, 55, 255),
            Color.fromRGB(60, 15, 95),
            Particle.REVERSE_PORTAL,
            Particle.PORTAL
    ),
    CYBER_CYAN(
            "CYBER_CYAN",
            "科技青藍電弧",
            Material.PRISMARINE_CRYSTALS,
            Color.fromRGB(0, 225, 255),
            Color.fromRGB(160, 250, 255),
            Particle.ELECTRIC_SPARK,
            Particle.END_ROD
    ),
    CRIMSON_CHAOS(
            "CRIMSON_CHAOS",
            "緋紅混沌黑焰",
            Material.REDSTONE,
            Color.fromRGB(225, 25, 45),
            Color.fromRGB(95, 10, 20),
            Particle.SOUL_FIRE_FLAME,
            Particle.CRIMSON_SPORE
    );

    private final String id;
    private final String displayName;
    private final Material icon;
    private final Color primaryColor;
    private final Color secondaryColor;
    private final Particle sparkParticle;
    private final Particle coreParticle;

    RiftColorPreset(
            String id,
            String displayName,
            Material icon,
            Color primaryColor,
            Color secondaryColor,
            Particle sparkParticle,
            Particle coreParticle
    ) {
        this.id = id;
        this.displayName = displayName;
        this.icon = icon;
        this.primaryColor = primaryColor;
        this.secondaryColor = secondaryColor;
        this.sparkParticle = sparkParticle;
        this.coreParticle = coreParticle;
    }

    public @NotNull String id() {
        return id;
    }

    public @NotNull String displayName() {
        return displayName;
    }

    public @NotNull Material icon() {
        return icon;
    }

    public @NotNull Particle.DustOptions primaryDust(float size) {
        return new Particle.DustOptions(primaryColor, size);
    }

    public @NotNull Particle.DustOptions secondaryDust(float size) {
        return new Particle.DustOptions(secondaryColor, size);
    }

    public @NotNull Particle sparkParticle() {
        return sparkParticle;
    }

    public @NotNull Particle coreParticle() {
        return coreParticle;
    }

    public static @NotNull RiftColorPreset fromId(@Nullable String raw, @NotNull RiftColorPreset fallback) {
        if (raw == null || raw.isBlank()) {
            return fallback;
        }
        String normalized = raw.trim().toUpperCase(Locale.ROOT).replace('-', '_');
        for (RiftColorPreset preset : values()) {
            if (preset.id.equals(normalized) || preset.name().equals(normalized)) {
                return preset;
            }
        }
        return fallback;
    }
}
