package com.kubryan.sfutilitybridge.storage;

import org.bukkit.Location;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Map;

/**
 * 儲存網路統一容器端點介面：
 * 同時抽象「一般多格容器（原版箱／雙箱／木桶／界伏盒／Slimefun 多格箱）」與
 * 「大容量單品虛擬計數桶（蓬鬆科技木桶／無盡擴充儲存單元／Networks 量子儲存）」。
 */
public interface StorageEndpoint {

    enum EndpointKind {
        VANILLA_INVENTORY,
        SLIMEFUN_CHEST,
        BULK_BARREL
    }

    EndpointKind kind();

    /** 人類可讀來源標籤（例如：原版容器、蓬鬆木桶、無盡儲存單元、網路量子儲存、黏液多格箱） */
    String displaySource();

    /**
     * 端點是否仍有效（區塊已載入且方塊尚未被破壞／變更）；供短暫拓撲快取防寫入已破壞容器使用。
     */
    default boolean isStillValid() {
        Location loc = location();
        if (loc == null || loc.getWorld() == null) {
            return true;
        }
        return loc.getWorld().isChunkLoaded(loc.getBlockX() >> 4, loc.getBlockZ() >> 4);
    }

    /** 端點位置（供領地 {@code LandFlag.CONTAINER} 權限檢查使用） */
    @Nullable Location location();

    /** 已使用格數（大桶有物計 1，無物計 0） */
    int usedSlots();

    /** 總格數（大桶計 1） */
    int totalSlots();

    /** 若為大容量虛擬桶，回傳最大容量；一般多格容器回傳 0 */
    default long bulkCapacity() {
        return 0L;
    }

    /** 彙整此端點內全部物品與精準 {@code long} 數量 */
    void collectItems(Map<ItemStack, Long> totals);

    /**
     * AE2 風格單趟快照：將此端點內容填入 {@code out}（使用不可變 {@link StorageItemKey} 減少拷貝）並同時回傳已使用格數。
     */
    default int collectKeySnapshot(Map<StorageItemKey, Long> out) {
        Map<ItemStack, Long> raw = new java.util.LinkedHashMap<>();
        collectItems(raw);
        for (Map.Entry<ItemStack, Long> e : raw.entrySet()) {
            long amt = e.getValue() != null ? e.getValue() : 0L;
            if (amt <= 0L) continue;
            StorageItemKey key = StorageItemKey.of(e.getKey());
            if (key != null) {
                out.merge(key, amt, Long::sum);
            }
        }
        return usedSlots();
    }

    /**
     * 以 {@link StorageItemKey} 提取物品（實作可搭配槽位提示做到 O(1) 直讀該格免複製整張背包陣列）。
     */
    default int extractByKey(StorageItemKey key, int requestedAmount, List<ItemStack> extractedOut) {
        if (key == null || requestedAmount <= 0) {
            return 0;
        }
        return extract(key.readOnlyTemplate(), requestedAmount, extractedOut);
    }

    /** 是否為「尚未放入任何物品的空大桶」 */
    default boolean isEmptyBulk() {
        return false;
    }

    /** 是否為「已存放同種物品且尚有剩餘安全容量（絕不觸發虛空銷毀）」的非空大桶 */
    default boolean matchesNonEmptyBulk(ItemStack candidate) {
        return false;
    }

    /**
     * 階段 1／2 寫入：
     * - 大桶端點：僅於「已存同種物品」時寫入，且嚴格限制在 {@code limit - stored} 內絕不銷毀溢出物品。
     * - 多格容器：僅合併進現有同類未滿堆疊。
     *
     * @return 無法存入的剩餘物品；若全數存入回傳 {@code null}
     */
    @Nullable ItemStack insertIntoExisting(ItemStack remaining);

    /**
     * 階段 3／4 寫入：
     * - 多格容器：放入空格。
     * - 大桶端點：僅於「完全空桶」時初始化並寫入（嚴格限制於容量內，拒絕界伏盒／背包等不可進桶物品）。
     *
     * @return 無法存入的剩餘物品；若全數存入回傳 {@code null}
     */
    @Nullable ItemStack insertIntoEmpty(ItemStack remaining);

    /**
     * 從端點取出最多 {@code requestedAmount} 個與 {@code template} 相符之物品並加入 {@code extractedOut}。
     *
     * @return 實際成功取出的總數量
     */
    int extract(ItemStack template, int requestedAmount, List<ItemStack> extractedOut);
}
