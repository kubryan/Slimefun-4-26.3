package com.kubryan.sfutilitybridge.teleport;

import org.bukkit.Material;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;

/**
 * 玩家可切換的傳送動畫主題。
 */
public enum TeleportAnimationTheme {

    TECH_ANCHOR(
            "TECH_ANCHOR",
            "科技錨點（GTA 升空俯衝）",
            "高空鏡頭垂直升空、淡出切場、俯衝降落（經典預設）",
            Material.RECOVERY_COMPASS
    ),
    DIMENSIONAL_RIFT(
            "DIMENSIONAL_RIFT",
            "次元裂隙（奇異博士傳送門）",
            "面前展開旋轉切線火花門，走入即傳、不動 2.5 秒自動吸入",
            Material.FIRE_CHARGE
    ),
    BLOSSOM_SHADOW_STEP(
            "BLOSSOM_SHADOW_STEP",
            "櫻花忍術／暗影瞬身",
            "1.2 秒極速瞬移，炸開花瓣或暗影煙霧並留 0.8 秒殘影",
            Material.CHERRY_SAPLING
    ),
    QUANTUM_BEAM(
            "QUANTUM_BEAM",
            "星艦量子分解",
            "2.2 秒科幻掃描光環上下分解，終點由下而上重組現身",
            Material.BEACON
    ),
    NONE(
            "NONE",
            "關閉傳送動畫",
            "停用所有傳送演出，改走一般直接傳送流程",
            Material.BARRIER
    );

    private final String id;
    private final String displayName;
    private final String description;
    private final Material icon;

    TeleportAnimationTheme(String id, String displayName, String description, Material icon) {
        this.id = id;
        this.displayName = displayName;
        this.description = description;
        this.icon = icon;
    }

    public @NotNull String id() {
        return id;
    }

    public @NotNull String displayName() {
        return displayName;
    }

    public @NotNull String description() {
        return description;
    }

    public @NotNull Material icon() {
        return icon;
    }

    public static @NotNull TeleportAnimationTheme fromId(@Nullable String raw, @NotNull TeleportAnimationTheme fallback) {
        if (raw == null || raw.isBlank()) {
            return fallback;
        }
        String normalized = raw.trim().toUpperCase(Locale.ROOT).replace('-', '_');
        for (TeleportAnimationTheme theme : values()) {
            if (theme.id.equals(normalized) || theme.name().equals(normalized)) {
                return theme;
            }
        }
        return fallback;
    }
}
