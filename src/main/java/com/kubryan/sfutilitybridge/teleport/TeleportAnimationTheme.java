package com.kubryan.sfutilitybridge.teleport;

import org.bukkit.Material;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;

/**
 * 玩家可切換的傳送動畫主題（共 10 種主題 + 關閉）。
 */
public enum TeleportAnimationTheme {

    TECH_ANCHOR(
            "TECH_ANCHOR",
            "科技錨點（GTA 升空俯衝）",
            "高空鏡頭垂直升空、淡出切場、俯衝降落（經典預設）",
            Material.RECOVERY_COMPASS,
            false
    ),
    DIMENSIONAL_RIFT(
            "DIMENSIONAL_RIFT",
            "次元裂隙（奇異博士傳送門）",
            "面前展開旋轉切線火花門，走入即傳、不動 2.5 秒自動吸入",
            Material.FIRE_CHARGE,
            true
    ),
    BLOSSOM_SHADOW_STEP(
            "BLOSSOM_SHADOW_STEP",
            "櫻花忍術／暗影瞬身",
            "1.2 秒極速瞬移，炸開花瓣或暗影煙霧並留 0.8 秒殘影",
            Material.CHERRY_SAPLING,
            true
    ),
    QUANTUM_BEAM(
            "QUANTUM_BEAM",
            "星艦量子分解",
            "2.2 秒科幻掃描光環上下分解，終點由下而上重組現身",
            Material.BEACON,
            false
    ),
    THUNDER_STRIKE_TP(
            "THUNDER_STRIKE_TP",
            "⚡ 雷霆躍遷",
            "1.3 秒展開電弧環並降下無傷視覺落雷，終點再落一雷現身",
            Material.LIGHTNING_ROD,
            false
    ),
    METEOR_FALL(
            "METEOR_FALL",
            "☄ 隕星天降",
            "1.8 秒烈焰螺旋捲入消失，終點拖尾流星墜落炸開衝擊環",
            Material.MAGMA_CREAM,
            false
    ),
    FROST_CRYSTAL(
            "FROST_CRYSTAL",
            "❄ 霜結晶結",
            "1.7 秒六芒雪花冰陣升起並脆響碎裂，終點雪花凝結重組",
            Material.BLUE_ICE,
            false
    ),
    ARCANE_CIRCLE(
            "ARCANE_CIRCLE",
            "🜂 煉金魔法陣",
            "2.0 秒雙層反向旋轉六芒星法陣匯聚符文光柱後閃白傳送",
            Material.ENCHANTING_TABLE,
            false
    ),
    VOID_ECLIPSE(
            "VOID_ECLIPSE",
            "🌑 虛空蝕界",
            "1.8 秒紫黑黑洞渦流向內坍塌吸入，終點向外噴發重現身形",
            Material.DRAGON_BREATH,
            false
    ),
    ABYSS_TIDE(
            "ABYSS_TIDE",
            "🌊 潮汐漩渦",
            "1.6 秒雙層水柱螺旋湧起包覆化作水霧，終點水環綻放現身",
            Material.HEART_OF_THE_SEA,
            false
    ),
    NONE(
            "NONE",
            "關閉傳送動畫",
            "停用所有傳送演出，改走一般直接傳送流程",
            Material.BARRIER,
            false
    );

    private final String id;
    private final String displayName;
    private final String description;
    private final Material icon;
    private final boolean hasVariants;

    TeleportAnimationTheme(String id, String displayName, String description, Material icon, boolean hasVariants) {
        this.id = id;
        this.displayName = displayName;
        this.description = description;
        this.icon = icon;
        this.hasVariants = hasVariants;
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

    /**
     * 此主題是否提供額外顏色／風格子選項（僅 true 時才會於選單動態顯示子選項列）。
     */
    public boolean hasVariants() {
        return hasVariants;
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
