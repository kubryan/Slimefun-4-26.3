package com.kubryan.sfutilitybridge.chest;

import org.jetbrains.annotations.Nullable;

import java.util.Locale;
import java.util.Set;

/**
 * 穿透標籤開箱（Pass-Through Labels）純邏輯工具：
 * 不呼叫任何 Paper Registry 或 Bukkit 執行期 API，供離線 JUnit 5 測試與執行期共用。
 */
public final class PassThroughLabelLogic {

    private static final Set<String> EXACT_SUPPORTED_CONTAINERS = Set.of(
            "CHEST",
            "TRAPPED_CHEST",
            "COPPER_CHEST",
            "BARREL",
            "ENDER_CHEST",
            "SHULKER_BOX",
            "FURNACE",
            "BLAST_FURNACE",
            "SMOKER",
            "HOPPER",
            "DISPENSER",
            "DROPPER",
            "CRAFTER"
    );

    private PassThroughLabelLogic() {
    }

    /**
     * 判斷方塊材質名稱是否為支援穿透開啟之原版容器白名單。
     * 包含普通箱、陷阱箱、全氧化／上蠟階段銅箱、木桶、終界箱、17 色界伏盒、熔爐／高爐／煙燻爐、漏斗、發射器、投擲器與合成器。
     */
    public static boolean isSupportedVanillaContainer(@Nullable String materialName) {
        if (materialName == null || materialName.isBlank()) {
            return false;
        }
        String upper = materialName.trim().toUpperCase(Locale.ROOT);
        if (EXACT_SUPPORTED_CONTAINERS.contains(upper)) {
            return true;
        }
        if (upper.endsWith("_SHULKER_BOX")) {
            return true;
        }
        return upper.endsWith("_COPPER_CHEST");
    }

    /**
     * 判斷方塊材質名稱是否為牆面貼附告示牌（排除站立式與懸掛式告示牌）。
     */
    public static boolean isWallSignMaterialName(@Nullable String materialName) {
        if (materialName == null || materialName.isBlank()) {
            return false;
        }
        String upper = materialName.trim().toUpperCase(Locale.ROOT);
        return upper.endsWith("_WALL_SIGN") && !upper.endsWith("_WALL_HANGING_SIGN");
    }

    /**
     * 根據方向名稱回傳位移向量 {@code [dx, dy, dz]}。
     * 適用於 {@code ItemFrame#getAttachedFace()}（直接指向依附的容器方塊）。
     */
    public static int @Nullable [] offsetForDirection(@Nullable String faceName) {
        if (faceName == null || faceName.isBlank()) {
            return null;
        }
        return switch (faceName.trim().toUpperCase(Locale.ROOT)) {
            case "NORTH" -> new int[]{0, 0, -1};
            case "SOUTH" -> new int[]{0, 0, 1};
            case "EAST" -> new int[]{1, 0, 0};
            case "WEST" -> new int[]{-1, 0, 0};
            case "UP" -> new int[]{0, 1, 0};
            case "DOWN" -> new int[]{0, -1, 0};
            default -> null;
        };
    }

    /**
     * 根據方向名稱回傳反方向位移向量 {@code [dx, dy, dz]}。
     * 適用於 {@code WallSign#getFacing()}（告示牌正面朝外，後方容器位於反方向）。
     */
    public static int @Nullable [] offsetOppositeDirection(@Nullable String facingName) {
        int[] dir = offsetForDirection(facingName);
        if (dir == null) {
            return null;
        }
        return new int[]{-dir[0], -dir[1], -dir[2]};
    }

    /**
     * 判斷點擊牆面告示牌是否應穿透開啟後方容器。
     * 規則：必須未蹲下、非路牌、未手持裝飾調整工具、個人與系統開關皆開啟且後方為白名單原版容器。
     */
    public static boolean shouldPassThroughSign(
            boolean featureEnabled,
            boolean playerPrefEnabled,
            boolean signsEnabled,
            boolean isSneaking,
            boolean isSpectatorOrSoul,
            boolean isSignWaypoint,
            boolean holdingDecorTool,
            boolean targetIsSupportedContainer
    ) {
        return featureEnabled
                && playerPrefEnabled
                && signsEnabled
                && !isSneaking
                && !isSpectatorOrSoul
                && !isSignWaypoint
                && !holdingDecorTool
                && targetIsSupportedContainer;
    }

    /**
     * 判斷點擊展示框／螢光展示框是否應穿透開啟後方容器。
     * 規則：空展示框且玩家任一手持有物品時不穿透（讓玩家直接放標籤物品入框）；其餘未蹲下點擊皆穿透開箱。
     */
    public static boolean shouldPassThroughItemFrame(
            boolean featureEnabled,
            boolean playerPrefEnabled,
            boolean framesEnabled,
            boolean isSneaking,
            boolean isSpectatorOrSoul,
            boolean holdingDecorTool,
            boolean frameHasItem,
            boolean playerHoldingItem,
            boolean targetIsSupportedContainer
    ) {
        if (!featureEnabled || !playerPrefEnabled || !framesEnabled) {
            return false;
        }
        if (isSneaking || isSpectatorOrSoul || holdingDecorTool || !targetIsSupportedContainer) {
            return false;
        }
        if (!frameHasItem && playerHoldingItem) {
            return false;
        }
        return true;
    }
}
