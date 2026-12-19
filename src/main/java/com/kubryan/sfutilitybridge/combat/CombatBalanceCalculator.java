package com.kubryan.sfutilitybridge.combat;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 戰鬥平衡核心計算器（純 Java、零 Paper Registry 依賴）：
 * <ul>
 *     <li>統一處理「菁英怪 × 個人世界階級」傷害溫和疊加與硬上限，徹底消除雙重疊乘炸傷。</li>
 *     <li>統一管控玩家單次詞綴增傷上限、共用吸血／汲魂上限與冷卻。</li>
 *     <li>提供「追命斬」已損生命值百分比傷害計算與上限保護。</li>
 *     <li>提供「滿血防一擊秒殺保護（One-Shot Gate）」。</li>
 * </ul>
 */
public final class CombatBalanceCalculator {

    public static final double DEFAULT_MAX_COMBINED_DAMAGE_MULT = 3.20;
    public static final double DEFAULT_MAX_OUTGOING_MULT = 2.50;
    public static final double DEFAULT_MAX_LIFESTEAL_HEAL = 6.0;
    public static final long DEFAULT_LIFESTEAL_COOLDOWN_MS = 400L;

    public static final double ONE_SHOT_MIN_HP_RATIO = 0.90;
    public static final long ONE_SHOT_COOLDOWN_MS = 60_000L;

    public static final double REAPER_EDGE_MISSING_HP_RATIO = 0.03;
    public static final double REAPER_EDGE_MAX_PVE_BONUS = 10.0;
    public static final double REAPER_EDGE_MAX_PVP_BONUS = 6.0;

    private static final Map<UUID, Long> LAST_HEAL_TRIGGER_MS = new ConcurrentHashMap<>();

    private CombatBalanceCalculator() {
    }

    /**
     * 計算怪物對玩家的最終傷害倍率：
     * <ul>
     *     <li>一般怪：直接套用個人世界階級倍率（受 {@code maxCombinedMult} 保護）。</li>
     *     <li>菁英怪：採溫和疊加 {@code eliteScaledMult × (1 + (personalTierMult - 1) × 0.5)}，並受硬上限管制。</li>
     * </ul>
     */
    public static double computeIncomingMonsterDamageMult(
            boolean isElite,
            double eliteScaledMult,
            double personalTierMult,
            double maxCombinedMult
    ) {
        double cap = Math.max(1.0, maxCombinedMult);
        double safeTier = Math.max(1.0, personalTierMult);
        if (!isElite) {
            return Math.min(safeTier, cap);
        }
        double safeElite = Math.max(1.0, eliteScaledMult);
        double dampenedTier = 1.0 + (safeTier - 1.0) * 0.5;
        return Math.min(safeElite * dampenedTier, cap);
    }

    /**
     * 限制單次玩家詞綴總增傷倍率。
     */
    public static double clampPlayerOutgoingMultiplier(double rawMultiplier, double maxMultiplier) {
        double cap = Math.max(1.0, maxMultiplier);
        return Math.clamp(rawMultiplier, 0.1, cap);
    }

    /**
     * 限制單次吸血／汲魂回復血量。
     */
    public static double clampLifestealHeal(double rawHeal, double maxSingleHeal) {
        if (rawHeal <= 0.0 || maxSingleHeal <= 0.0) {
            return 0.0;
        }
        return Math.min(rawHeal, maxSingleHeal);
    }

    /**
     * 共用吸血／汲魂冷卻檢查與消費（原子操作）。
     *
     * @return {@code true} 表示允許觸發並已寫入本次冷卻時間戳；{@code false} 表示尚在冷卻中。
     */
    public static boolean tryConsumeHealCooldown(UUID playerId, long nowMs, long cooldownMs) {
        if (playerId == null) {
            return false;
        }
        long safeCd = Math.max(0L, cooldownMs);
        if (safeCd == 0L) {
            return true;
        }
        boolean[] allowed = {false};
        LAST_HEAL_TRIGGER_MS.compute(playerId, (k, last) -> {
            if (last == null || (nowMs - last) >= safeCd) {
                allowed[0] = true;
                return nowMs;
            }
            return last;
        });
        return allowed[0];
    }

    /**
     * 清理離線玩家的吸血冷卻快取。
     */
    public static void clearPlayerState(UUID playerId) {
        if (playerId != null) {
            LAST_HEAL_TRIGGER_MS.remove(playerId);
        }
    }

    /**
     * 計算「追命斬」已損生命值額外傷害（含上限保護，避免高血量 Boss 被過度融化）。
     */
    public static double computeMissingHpBonusDamage(double currentHp, double maxHp, double ratio, double maxBonus) {
        if (maxHp <= 0.0 || ratio <= 0.0 || maxBonus <= 0.0) {
            return 0.0;
        }
        double missing = Math.max(0.0, maxHp - Math.max(0.0, currentHp));
        return Math.min(missing * ratio, maxBonus);
    }

    /**
     * 判斷是否觸發滿血防一擊秒殺保護（One-Shot Gate）。
     */
    public static boolean shouldTriggerOneShotGate(
            double currentHp,
            double maxHp,
            double incomingFinalDamage,
            boolean onCooldown
    ) {
        if (onCooldown || maxHp <= 2.0 || currentHp <= 1.0) {
            return false;
        }
        return (currentHp / maxHp) >= ONE_SHOT_MIN_HP_RATIO && incomingFinalDamage >= currentHp;
    }

    /**
     * 套用滿血防一擊秒殺保護：觸發時將傷害壓制至保留 {@code 1.0 HP}（半顆心）。
     */
    public static double applyOneShotGate(
            double currentHp,
            double maxHp,
            double incomingFinalDamage,
            boolean onCooldown
    ) {
        if (!shouldTriggerOneShotGate(currentHp, maxHp, incomingFinalDamage, onCooldown)) {
            return incomingFinalDamage;
        }
        return Math.max(0.0, currentHp - 1.0);
    }
}
