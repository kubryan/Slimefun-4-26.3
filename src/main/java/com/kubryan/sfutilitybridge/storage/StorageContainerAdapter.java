package com.kubryan.sfutilitybridge.storage;

import org.bukkit.block.Block;
import org.bukkit.inventory.Inventory;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 儲存網路容器適配器介面（擴充基底）。
 * <p>
 * 支援一般原版多格容器（{@link VanillaContainerAdapter}）以及 Slimefun／擴充插件之
 * 大容量虛擬計數桶與純儲物多格箱（{@link SlimefunAddonStorageAdapter}）。
 */
public interface StorageContainerAdapter {

    /**
     * 單次解析結果：同時包含標準化去重鍵與端點清單，避免對同一方塊重複呼叫 {@code BlockStorage} 或 {@code Block#getState}。
     */
    record ResolvedContainer(String canonicalKey, List<StorageEndpoint> endpoints) {
    }

    /**
     * 適配器唯一識別名稱（用於除錯與日誌）。
     */
    String getAdapterId();

    /**
     * 一次完成支援檢查、去重鍵計算與端點建立；不支援時回傳 {@code null}。
     */
    default @org.jetbrains.annotations.Nullable ResolvedContainer resolve(Block block) {
        if (!supports(block)) {
            return null;
        }
        List<StorageEndpoint> endpoints = getEndpoints(block);
        if (endpoints == null || endpoints.isEmpty()) {
            return null;
        }
        return new ResolvedContainer(getCanonicalKey(block), endpoints);
    }

    /**
     * 判斷指定方塊是否可由本適配器納入儲存網路。
     * 注意：功能性方塊（如熔爐、漏斗、發射器、加工機器等）應回傳 {@code false}。
     */
    boolean supports(Block block);

    /**
     * 取得該方塊對應的實際底層 {@link Inventory} 列表（傳統原版容器實作）。
     */
    default List<Inventory> getInventories(Block block) {
        return Collections.emptyList();
    }

    /**
     * 取得該方塊對應的統一 {@link StorageEndpoint} 端點列表（同時支援原版容器、Slimefun 多格箱與大容量虛擬桶）。
     */
    default List<StorageEndpoint> getEndpoints(Block block) {
        List<Inventory> invs = getInventories(block);
        if (invs == null || invs.isEmpty()) {
            return Collections.emptyList();
        }
        List<StorageEndpoint> out = new ArrayList<>(invs.size());
        for (Inventory inv : invs) {
            if (inv != null) {
                out.add(new VanillaInventoryEndpoint(inv));
            }
        }
        return out;
    }

    /**
     * 取得該容器的去重鍵值（例如雙箱的左右兩半應回傳相同的標準化鍵值，避免重複計算與掃描）。
     */
    String getCanonicalKey(Block block);
}
