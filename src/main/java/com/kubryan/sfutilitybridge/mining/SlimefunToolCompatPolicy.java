package com.kubryan.sfutilitybridge.mining;

import org.jetbrains.annotations.Nullable;

import java.util.Locale;

/**
 * 連鎖挖礦、連鎖砍樹與林業管理器之 51 插件工具相容與樹液龍頭保護純邏輯策略（零 Bukkit Registry 依賴，支援離線 JUnit 5 測試）：
 * <ul>
 *     <li>排除 Slimefun 原生特殊鎬／斧及各大擴充神鎬神斧（FluffyMachines、ExtraTools、InfinityExpansion、SlimeTinker），
 *         避免與其內建 3×3／範圍／自訂耐久／經驗系統衝突或雙重扣耐。</li>
 *     <li>辨識 {@code SlimyTreeTaps} 樹液龍頭方塊，防止連鎖砍樹與自動化林業管理器連根拔除玩家的樹液採集裝置。</li>
 * </ul>
 */
public final class SlimefunToolCompatPolicy {

    private SlimefunToolCompatPolicy() {
    }

    /**
     * 判斷手持 Slimefun 鎬是否應排除於連鎖挖礦（VeinMiner）之外。
     */
    public static boolean shouldExcludePickaxeFromVeinMiner(
            @Nullable String sfId,
            @Nullable String addonName,
            @Nullable String className,
            boolean isExplosiveToolSubclass
    ) {
        if (isExplosiveToolSubclass) {
            return true;
        }
        String normAddon = normalize(addonName);
        String lowerCls = className != null ? className.toLowerCase(Locale.ROOT) : "";
        if (normAddon.equals("slimetinker") || lowerCls.contains("slimetinker")) {
            return true;
        }
        if (lowerCls.contains("explosive")
                || lowerCls.contains("hammer")
                || lowerCls.contains("paxel")
                || lowerCls.contains("veinmining")
                || lowerCls.contains("worldbreaker")) {
            return true;
        }
        if (sfId == null || sfId.isBlank()) {
            return false;
        }
        String id = sfId.trim().toUpperCase(Locale.ROOT);
        return id.equals("PICKAXE_OF_VEIN_MINING")
                || id.equals("SMELTERS_PICKAXE")
                || id.equals("PICKAXE_OF_CONTAINMENT")
                || id.equals("PICKAXE_OF_THE_SEEKER")
                || id.contains("EXPLOSIVE_PICKAXE")
                || id.contains("PAXEL")
                || id.contains("HAMMER")
                || id.contains("WORLD_BREAKER")
                || id.contains("INFINITY_PICKAXE")
                || id.contains("INFINITY_DRILL")
                || id.contains("VEIN_MIN");
    }

    /**
     * 判斷手持 Slimefun 斧是否應排除於連鎖砍樹（TreeChop）之外。
     */
    public static boolean shouldExcludeAxeFromTreeChop(
            @Nullable String sfId,
            @Nullable String addonName,
            @Nullable String className,
            boolean isExplosiveToolSubclass
    ) {
        if (isExplosiveToolSubclass) {
            return true;
        }
        String normAddon = normalize(addonName);
        String lowerCls = className != null ? className.toLowerCase(Locale.ROOT) : "";
        if (normAddon.equals("slimetinker") || lowerCls.contains("slimetinker")) {
            return true;
        }
        if (lowerCls.contains("lumberaxe")
                || lowerCls.contains("paxel")
                || lowerCls.contains("explosive")
                || lowerCls.contains("worldbreaker")) {
            return true;
        }
        if (sfId == null || sfId.isBlank()) {
            return false;
        }
        String id = sfId.trim().toUpperCase(Locale.ROOT);
        return id.contains("LUMBER_AXE")
                || id.contains("PAXEL")
                || id.contains("EXPLOSIVE")
                || id.contains("INFINITY_AXE")
                || id.contains("WORLD_BREAKER");
    }

    /**
     * 判斷某 Slimefun 方塊是否為 {@code SlimyTreeTaps} 樹液龍頭／樹液採集裝置。
     */
    public static boolean isTreeTapBlock(
            @Nullable String sfId,
            @Nullable String addonName,
            @Nullable String className
    ) {
        String normAddon = normalize(addonName);
        if (normAddon.equals("slimytreetaps")) {
            return true;
        }
        String lowerCls = className != null ? className.toLowerCase(Locale.ROOT) : "";
        if (lowerCls.contains("slimytreetaps") || lowerCls.contains("treetap")) {
            return true;
        }
        if (sfId == null || sfId.isBlank()) {
            return false;
        }
        String id = sfId.trim().toUpperCase(Locale.ROOT);
        return id.contains("TREE_TAP")
                || id.contains("TREETAP")
                || id.contains("RESIN_EXTRACTOR")
                || id.contains("SAP_TAP");
    }

    private static String normalize(@Nullable String raw) {
        if (raw == null || raw.isBlank()) {
            return "";
        }
        return raw.trim().toLowerCase(Locale.ROOT).replace("-", "").replace("_", "").replace(" ", "");
    }
}
