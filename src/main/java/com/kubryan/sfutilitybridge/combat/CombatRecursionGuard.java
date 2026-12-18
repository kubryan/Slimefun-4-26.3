package com.kubryan.sfutilitybridge.combat;

/**
 * 全域戰鬥遞迴防護（ThreadLocal）：
 * 供詞綴系統（吸血、濺射、斬殺、反傷等）與菁英怪系統（反傷、吸血、自爆等）共用，
 * 避免觸發二次傷害事件時引發無限遞迴或 StackOverflowError。
 */
public final class CombatRecursionGuard {

    private static final int MAX_DEPTH = 4;
    private static final ThreadLocal<Integer> DEPTH = ThreadLocal.withInitial(() -> 0);

    private CombatRecursionGuard() {
    }

    /**
     * 目前執行緒是否正處於任何衍生戰鬥傷害／效果的執行區段內。
     */
    public static boolean isInGuardedDamage() {
        return DEPTH.get() > 0;
    }

    /**
     * 取得目前遞迴深度（主要供單元測試驗證）。
     */
    public static int currentDepth() {
        return DEPTH.get();
    }

    /**
     * 嘗試進入防護區段並執行動作；若已達重入上限則直接略過。
     *
     * @param allowNested 是否允許在未超過 {@link #MAX_DEPTH} 時巢狀進入；
     *                    設為 {@code false} 時只要深度 &gt; 0 即拒絕執行（多數反傷／吸血建議 {@code false}）。
     * @return 若本次有實際執行回傳 {@code true}，若被防護擋下回傳 {@code false}。
     */
    public static boolean runGuarded(boolean allowNested, Runnable action) {
        if (action == null) {
            return false;
        }
        int depth = DEPTH.get();
        if ((!allowNested && depth > 0) || depth >= MAX_DEPTH) {
            return false;
        }
        DEPTH.set(depth + 1);
        try {
            action.run();
            return true;
        } finally {
            int next = DEPTH.get() - 1;
            if (next <= 0) {
                DEPTH.remove();
            } else {
                DEPTH.set(next);
            }
        }
    }

    /**
     * 最常用的非巢狀防護入口：已在衍生傷害中時直接略過。
     */
    public static boolean runOnce(Runnable action) {
        return runGuarded(false, action);
    }
}
