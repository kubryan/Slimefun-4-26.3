package com.kubryan.sfutilitybridge.teleport;

import org.bukkit.Color;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;

/**
 * 「櫻花忍術／暗影瞬身」的兩種風格預設。
 */
public enum StepStylePreset {

    BLOSSOM(
            "BLOSSOM",
            "櫻花飛舞（粉白花瓣）",
            Material.PINK_PETALS,
            Particle.CHERRY_LEAVES,
            Color.fromRGB(255, 165, 205),
            Color.fromRGB(255, 235, 245)
    ),
    SHADOW(
            "SHADOW",
            "暗影瞬身（紫黑煙霧）",
            Material.ENDER_PEARL,
            Particle.SQUID_INK,
            Color.fromRGB(85, 25, 130),
            Color.fromRGB(25, 12, 38)
    );

    private final String id;
    private final String displayName;
    private final Material icon;
    private final Particle mainParticle;
    private final Color primaryColor;
    private final Color secondaryColor;

    StepStylePreset(
            String id,
            String displayName,
            Material icon,
            Particle mainParticle,
            Color primaryColor,
            Color secondaryColor
    ) {
        this.id = id;
        this.displayName = displayName;
        this.icon = icon;
        this.mainParticle = mainParticle;
        this.primaryColor = primaryColor;
        this.secondaryColor = secondaryColor;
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

    public @NotNull Particle mainParticle() {
        return mainParticle;
    }

    public @NotNull Particle.DustOptions primaryDust(float size) {
        return new Particle.DustOptions(primaryColor, size);
    }

    public @NotNull Particle.DustOptions secondaryDust(float size) {
        return new Particle.DustOptions(secondaryColor, size);
    }

    public @NotNull Sound castSound() {
        return switch (this) {
            case BLOSSOM -> Sound.ITEM_TRIDENT_RIPTIDE_1;
            case SHADOW -> Sound.ENTITY_PHANTOM_FLAP;
        };
    }

    public @NotNull Sound arriveSound() {
        return switch (this) {
            case BLOSSOM -> Sound.BLOCK_CHERRY_LEAVES_STEP;
            case SHADOW -> Sound.ENTITY_ENDERMAN_TELEPORT;
        };
    }

    public static @NotNull StepStylePreset fromId(@Nullable String raw, @NotNull StepStylePreset fallback) {
        if (raw == null || raw.isBlank()) {
            return fallback;
        }
        String normalized = raw.trim().toUpperCase(Locale.ROOT).replace('-', '_');
        for (StepStylePreset preset : values()) {
            if (preset.id.equals(normalized) || preset.name().equals(normalized)) {
                return preset;
            }
        }
        return fallback;
    }
}
