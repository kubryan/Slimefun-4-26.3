package com.kubryan.sfutilitybridge.accessory;

/**
 * 飾品欄位型別（嚴格隔離三頁可裝入物品）。
 */
public enum AccessorySlotType {
    CHARM("藥水護符", AccessoryPage.CHARM),
    NECKLACE("戰鬥項鍊", AccessoryPage.COMBAT),
    RING("戰鬥戒指", AccessoryPage.COMBAT),
    ARTIFACT("探索寶物", AccessoryPage.RELIC),
    BRACELET("機能手鐲", AccessoryPage.RELIC);

    private final String label;
    private final AccessoryPage page;

    AccessorySlotType(String label, AccessoryPage page) {
        this.label = label;
        this.page = page;
    }

    public String getLabel() { return label; }
    public AccessoryPage getPage() { return page; }
}
