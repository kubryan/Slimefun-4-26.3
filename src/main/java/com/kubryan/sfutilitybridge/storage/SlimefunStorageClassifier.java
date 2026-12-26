package com.kubryan.sfutilitybridge.storage;

import org.jetbrains.annotations.Nullable;

import java.util.Locale;
import java.util.Set;

/**
 * 黏液科技＆擴充插件儲物容器純邏輯分類與防誤掃守衛（零 Bukkit Registry 依賴，支援離線 JUnit 5 單元測試）。
 * <ul>
 *     <li>嚴格辨識 4 大儲物體系：蓬鬆木桶（FluffyMachines）、無盡儲存單元（InfinityExpansion）、網路量子儲存（Networks）、以及純儲物多格箱（SimpleStorage / Slimefun）。</li>
 *     <li>嚴格攔截一切工作機器、發電機、垃圾桶、合成台、背包、通量節點與本插件自訂機台，絕不把機器原料槽或 GUI 裝飾玻璃當儲物掃進網路。</li>
 *     <li>強制安全容量計算：永遠只允許寫入 {@code max(0, capacity - stored)}，絕不觸發桶內 Void Excess 靜默銷毀玩家手動存入的物品。</li>
 * </ul>
 */
public final class SlimefunStorageClassifier {

    public enum SlimefunStorageKind {
        NONE,
        FLUFFY_BARREL,
        INFINITY_STORAGE,
        NETWORKS_QUANTUM,
        SLIMEFUN_MULTI_CHEST
    }

    private static final Set<String> KNOWN_SAFE_CHEST_IDS = Set.of(
            "CARGO_STORAGE_UNIT",
            "IRON_CHEST",
            "GOLD_CHEST",
            "DIAMOND_CHEST",
            "NETHERITE_CHEST",
            "ANGEL_CHEST",
            "ANGEL_CHEST_2",
            "ANGEL_CHEST_3",
            "MINI_CHEST",
            "LARGE_CHEST",
            "BIG_CHEST",
            "HUGE_CHEST",
            "ENORMOUS_CHEST",
            "STORAGE_CRATE",
            "WOODEN_CRATE",
            "IRON_CRATE",
            "GOLD_CRATE",
            "DIAMOND_CRATE"
    );

    private SlimefunStorageClassifier() {
    }

    /**
     * 計算大容量虛擬桶在「強制防溢出銷毀」模式下的最大安全可寫入數量。
     */
    public static int computeSafeBulkInsertAmount(long currentStored, long maxCapacity, int requestedAmount) {
        if (requestedAmount <= 0 || maxCapacity <= 0L) {
            return 0;
        }
        long free = maxCapacity - Math.max(0L, currentStored);
        if (free <= 0L) {
            return 0;
        }
        return (int) Math.min(requestedAmount, free);
    }

    /**
     * 判斷某個 Slimefun 方塊所屬的儲物整合類型。
     */
    public static SlimefunStorageKind classify(
            @Nullable String sfId,
            @Nullable String addonName,
            @Nullable String className,
            boolean isEnergyComponent,
            boolean isRecipeDisplayItem,
            boolean enableFluffy,
            boolean enableInfinity,
            boolean enableNetworksQuantum,
            boolean enableSlimefunChests,
            @Nullable Set<String> extraChestIds
    ) {
        if (sfId == null || sfId.isBlank()) {
            return SlimefunStorageKind.NONE;
        }
        String upperId = sfId.trim().toUpperCase(Locale.ROOT);
        String cls = (className != null) ? className : "";
        String lowerCls = cls.toLowerCase(Locale.ROOT);
        String lowerAddon = (addonName != null) ? addonName.toLowerCase(Locale.ROOT) : "";

        // 1. 嚴格排除一切絕對不可當儲物容器的危險方塊（垃圾桶、本服自訂機器、能源組件、加工配方機）
        if (upperId.startsWith("SFU_") || upperId.contains("TRASH") || lowerCls.contains("trashcan")) {
            return SlimefunStorageKind.NONE;
        }
        if (isEnergyComponent) {
            return SlimefunStorageKind.NONE;
        }

        // 2. 蓬鬆科技（FluffyMachines）大木桶
        if (enableFluffy && (lowerCls.contains("fluffymachines.items.barrel")
                || lowerCls.endsWith(".fluffybarrel")
                || (lowerAddon.contains("fluffy") && upperId.endsWith("_FLUFFY_BARREL")))) {
            return SlimefunStorageKind.FLUFFY_BARREL;
        }

        // 3. 無盡擴充（InfinityExpansion）儲存單元
        if (enableInfinity && (lowerCls.contains("infinityexpansion.items.storage.storageunit")
                || (lowerAddon.contains("infinity") && upperId.endsWith("_STORAGE") && !upperId.contains("FORGE")))) {
            return SlimefunStorageKind.INFINITY_STORAGE;
        }

        // 4. 網路（Networks / NetworksExpansion）量子儲存
        if (enableNetworksQuantum && (lowerCls.contains("networks.slimefun.network.networkquantumstorage")
                || (lowerAddon.contains("network") && upperId.startsWith("NTW_QUANTUM_STORAGE")))) {
            return SlimefunStorageKind.NETWORKS_QUANTUM;
        }

        // 5. SimpleStorage 與 Slimefun4 純儲物多格箱（絕不納入含 RecipeDisplayItem 的加工機器！）
        if (!enableSlimefunChests || isRecipeDisplayItem) {
            return SlimefunStorageKind.NONE;
        }
        if (lowerCls.contains("machine") || lowerCls.contains("generator")
                || lowerCls.contains("crafter") || lowerCls.contains("furnace")
                || lowerCls.contains("smeltery") || lowerCls.contains("altar")
                || lowerCls.contains("spawner") || lowerCls.contains("workbench")
                || lowerCls.contains("grid") || lowerCls.contains("terminal")
                || lowerCls.contains("pusher") || lowerCls.contains("grabber")
                || lowerCls.contains("controller")) {
            return SlimefunStorageKind.NONE;
        }

        if (extraChestIds != null && extraChestIds.contains(upperId)) {
            return SlimefunStorageKind.SLIMEFUN_MULTI_CHEST;
        }
        if (KNOWN_SAFE_CHEST_IDS.contains(upperId)) {
            return SlimefunStorageKind.SLIMEFUN_MULTI_CHEST;
        }
        if (lowerAddon.contains("simplestorage")
                && (upperId.endsWith("_CHEST") || upperId.endsWith("_CRATE") || upperId.endsWith("_BARREL"))) {
            return SlimefunStorageKind.SLIMEFUN_MULTI_CHEST;
        }
        return SlimefunStorageKind.NONE;
    }

    /**
     * 計算 Slimefun 多格箱的安全儲物格交集（同時允許 INSERT 與 WITHDRAW 的格位，徹底排除 GUI 邊框玻璃與功能按鈕）。
     */
    public static int[] intersectTransportSlots(@Nullable int[] insertSlots, @Nullable int[] withdrawSlots) {
        if (insertSlots == null || insertSlots.length == 0 || withdrawSlots == null || withdrawSlots.length == 0) {
            return new int[0];
        }
        java.util.LinkedHashSet<Integer> out = new java.util.LinkedHashSet<>();
        java.util.HashSet<Integer> wSet = new java.util.HashSet<>();
        for (int s : withdrawSlots) wSet.add(s);
        for (int s : insertSlots) {
            if (s >= 0 && wSet.contains(s)) {
                out.add(s);
            }
        }
        return out.stream().mapToInt(Integer::intValue).toArray();
    }
}
