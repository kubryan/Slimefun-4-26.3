package com.kubryan.sfutilitybridge.storage;

/**
 * 簡易儲物網路（仿 Tom's Simple Storage）的 Slimefun 節點與道具 ID 常數。
 */
public final class StorageNodeType {

    private StorageNodeType() {
    }

    /** 核心：容器連接方塊 */
    public static final String CONNECTOR_ID = "SFU_STORAGE_CONNECTOR";

    /** 延伸：庫存線纜 */
    public static final String CABLE_ID = "SFU_STORAGE_CABLE";

    /** 無線基站：無線網路收發器 */
    public static final String WIRELESS_TRANSCEIVER_ID = "SFU_STORAGE_WIRELESS_TRANSCEIVER";

    /** 方塊終端 1：儲存終端（僅存取） */
    public static final String STORAGE_TERMINAL_ID = "SFU_STORAGE_TERMINAL";

    /** 方塊終端 2：合成終端（存取 + 3x3 合成） */
    public static final String CRAFTING_TERMINAL_ID = "SFU_CRAFTING_TERMINAL";

    /** 手持終端 3：無線儲存終端（綁定收發器遠端存取） */
    public static final String WIRELESS_STORAGE_TERMINAL_ID = "SFU_WIRELESS_STORAGE_TERMINAL";

    /** 手持終端 4：無線合成終端（綁定收發器遠端存取 + 合成） */
    public static final String WIRELESS_CRAFTING_TERMINAL_ID = "SFU_WIRELESS_CRAFTING_TERMINAL";

    /**
     * 判斷某 Slimefun 方塊 ID 是否可作為網路訊號傳導節點（用於終端／收發器尋找連接方塊）。
     */
    public static boolean isNetworkConductor(String sfId) {
        if (sfId == null) {
            return false;
        }
        return CONNECTOR_ID.equals(sfId)
                || CABLE_ID.equals(sfId)
                || STORAGE_TERMINAL_ID.equals(sfId)
                || CRAFTING_TERMINAL_ID.equals(sfId)
                || WIRELESS_TRANSCEIVER_ID.equals(sfId);
    }
}
