package com.kubryan.sfutilitybridge.durability;

import org.jetbrains.annotations.Nullable;

import java.util.Locale;

/**
 * 工具耐久防爆保護純邏輯門檻策略（零 Bukkit Registry 靜態依賴，支援離線 JUnit 5 單元測試）。
 * <p>
 * 針對 Slimefun4 與擴充插件之多格同時扣耐工具（如 3×3×3 爆炸鎬一次最多扣 27 點耐久，且
 * {@code DamageableItem.damageItem} 直接修改耐久並刪除物品而不觸發 {@code PlayerItemDamageEvent}），
 * 計算前置安全攔截門檻與爆炸事件保護判定，徹底杜絕多格爆發扣耐擊穿防爆保護。
 */
public final class DurabilityGuardPolicy {

    public static final int DEFAULT_SINGLE_TOOL_THRESHOLD = 1;
    public static final int EXPLOSIVE_3X3X3_THRESHOLD = 27;
    public static final int MULTI_LOG_OR_VEIN_THRESHOLD = 16;
    public static final int HAMMER_3X3_THRESHOLD = 10;
    public static final int SLIMEFUN_DAMAGEABLE_MIN_THRESHOLD = 2;

    private DurabilityGuardPolicy() {
    }

    /**
     * 計算指定工具在挖掘方塊前的「安全防爆攔截門檻」：
     * 當工具剩餘耐久 {@code <= threshold} 時，於 {@code BlockBreakEvent (LOWEST)} 階段提前攔截，
     * 防止單次多格爆發扣耐直接把工具扣到 0 爆裝。
     */
    public static int computeSafeBlockThreshold(
            @Nullable String slimefunId,
            @Nullable String slimefunClassName,
            boolean isSlimefunDamageableItem,
            boolean isExplosiveToolSubclass
    ) {
        if (isExplosiveToolSubclass) {
            return EXPLOSIVE_3X3X3_THRESHOLD;
        }
        if (slimefunId == null || slimefunId.isBlank()) {
            return DEFAULT_SINGLE_TOOL_THRESHOLD;
        }
        String id = slimefunId.trim().toUpperCase(Locale.ROOT);
        String cls = (slimefunClassName != null) ? slimefunClassName.toLowerCase(Locale.ROOT) : "";

        // 1. 3×3×3 爆炸類工具（Slimefun 爆炸鎬／爆炸鏟、FluffyMachines 升級爆炸鎬／升級爆炸鏟）
        if (cls.contains("explosivetool")
                || cls.contains("explosivepickaxe")
                || cls.contains("explosiveshovel")
                || id.contains("EXPLOSIVE_PICKAXE")
                || id.contains("EXPLOSIVE_SHOVEL")) {
            return EXPLOSIVE_3X3X3_THRESHOLD;
        }

        // 2. 多格砍樹／連鎖挖礦類 Slimefun 工具（伐木斧、升級伐木斧、連鎖礦脈鎬）
        if (id.contains("LUMBER_AXE")
                || id.contains("PICKAXE_OF_VEIN_MINING")
                || cls.contains("lumberaxe")
                || cls.contains("pickaxeofveinmining")) {
            return MULTI_LOG_OR_VEIN_THRESHOLD;
        }

        // 3. 3×3 範圍槌／複合萬用工具（ExtraTools Hammer、FluffyMachines Paxel、SlimeTinker 槌／鏟／伐木斧）
        if (id.contains("HAMMER")
                || id.contains("EXCAVATOR")
                || id.contains("PAXEL")
                || cls.contains("hammer")
                || cls.contains("paxel")) {
            return HAMMER_3X3_THRESHOLD;
        }

        // 4. 其他實作 Slimefun DamageableItem 的耐久工具（預留 2 點避免原版 1 點＋Slimefun 1 點雙重扣耐）
        if (isSlimefunDamageableItem) {
            return SLIMEFUN_DAMAGEABLE_MIN_THRESHOLD;
        }

        return DEFAULT_SINGLE_TOOL_THRESHOLD;
    }

    /**
     * 針對 {@code ExplosiveToolBreakBlocksEvent} 的精準二次防爆判定：
     * 即使遇上 5×5×5（125 格）等更大爆炸半徑工具，只要剩餘耐久不足以承受本次實際炸開的格數即刻攔截。
     */
    public static boolean shouldBlockExplosion(int remainingDurability, int additionalBlocksCount) {
        int worstCaseCost = 1 + Math.max(0, additionalBlocksCount);
        return remainingDurability <= worstCaseCost;
    }

    /**
     * 判斷工具在扣耐後是否應立即發出低耐久警告（支援多格工具安全門檻與百分比門檻）。
     */
    public static boolean shouldWarnLowDurability(
            int remainingAfter,
            int maxDurability,
            int warnThresholdPercent,
            int safeBlockThreshold
    ) {
        if (remainingAfter <= 0 || maxDurability <= 0) {
            return false;
        }
        if (remainingAfter <= Math.max(1, safeBlockThreshold)) {
            return true;
        }
        double ratioPercent = (remainingAfter * 100.0) / maxDurability;
        return ratioPercent <= warnThresholdPercent;
    }
}
