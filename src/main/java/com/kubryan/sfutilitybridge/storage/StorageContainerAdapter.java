package com.kubryan.sfutilitybridge.storage;

import org.bukkit.block.Block;
import org.bukkit.inventory.Inventory;

import java.util.List;

/**
 * 儲存網路容器適配器介面（擴充基底）。
 * <p>
 * 目前預設實作為 {@link VanillaContainerAdapter}（原版純儲物容器），
 * 未來欲支援黏液科技儲物方塊（例如 Slimefun 儲物桶、貨運儲物箱等）時，
 * 只需新增實作類並呼叫 {@link StorageNetworkManager#registerAdapter(StorageContainerAdapter)}
 * 即可無縫接入，不需修改網路掃描與終端核心邏輯。
 */
public interface StorageContainerAdapter {

    /**
     * 適配器唯一識別名稱（用於除錯與日誌）。
     */
    String getAdapterId();

    /**
     * 判斷指定方塊是否可由本適配器納入儲存網路。
     * 注意：功能性方塊（如熔爐、漏斗、發射器等）應回傳 {@code false}。
     */
    boolean supports(Block block);

    /**
     * 取得該方塊對應的實際底層 {@link Inventory} 列表。
     * 若該方塊無有效儲物空間則回傳空列表。
     */
    List<Inventory> getInventories(Block block);

    /**
     * 取得該容器的去重鍵值（例如雙箱的左右兩半應回傳相同的標準化鍵值，避免重複計算與掃描）。
     */
    String getCanonicalKey(Block block);
}
