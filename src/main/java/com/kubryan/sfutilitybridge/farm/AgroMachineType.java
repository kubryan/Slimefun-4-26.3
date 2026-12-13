package com.kubryan.sfutilitybridge.farm;

import org.bukkit.Material;

/**
 * 自動化農牧系統擴充的 5 台機器類型定義（全部共用「自動化農牧系統」分類）。
 */
public enum AgroMachineType {

    CROP_HARVESTER(
            "SFU_CROP_HARVESTER",
            "SFU 農田管理器",
            Material.COMPOSTER,
            true,
            false,
            true,
            false
    ),
    RANCH_COLLECTOR(
            "SFU_RANCH_COLLECTOR",
            "SFU 牧場採集機",
            Material.LOOM,
            false,
            true,
            true,
            false
    ),
    TREE_FORESTER(
            "SFU_TREE_FORESTER",
            "SFU 林業管理器",
            Material.FLETCHING_TABLE,
            true,
            false,
            true,
            false
    ),
    GREENHOUSE_SPRINKLER(
            "SFU_GREENHOUSE_SPRINKLER",
            "SFU 溫室灑水器",
            Material.COPPER_GRATE,
            false,
            true,
            false,
            false
    ),
    AUTO_FISHER(
            "SFU_AUTO_FISHER",
            "SFU 自動漁網",
            Material.DRIED_KELP_BLOCK,
            true,
            false,
            true,
            true
    );

    private final String slimefunId;
    private final String displayName;
    private final Material blockMaterial;
    private final boolean hasToolSlot;
    private final boolean hasInputSlots;
    private final boolean hasOutputSlots;
    private final boolean hasExpTank;

    AgroMachineType(
            String slimefunId,
            String displayName,
            Material blockMaterial,
            boolean hasToolSlot,
            boolean hasInputSlots,
            boolean hasOutputSlots,
            boolean hasExpTank
    ) {
        this.slimefunId = slimefunId;
        this.displayName = displayName;
        this.blockMaterial = blockMaterial;
        this.hasToolSlot = hasToolSlot;
        this.hasInputSlots = hasInputSlots;
        this.hasOutputSlots = hasOutputSlots;
        this.hasExpTank = hasExpTank;
    }

    public String getSlimefunId() { return slimefunId; }
    public String getDisplayName() { return displayName; }
    public Material getBlockMaterial() { return blockMaterial; }
    public boolean hasToolSlot() { return hasToolSlot; }
    public boolean hasInputSlots() { return hasInputSlots; }
    public boolean hasOutputSlots() { return hasOutputSlots; }
    public boolean hasExpTank() { return hasExpTank; }

    public static AgroMachineType fromId(String id) {
        if (id == null || id.isBlank()) {
            return null;
        }
        for (AgroMachineType t : values()) {
            if (t.slimefunId.equalsIgnoreCase(id) || t.name().equalsIgnoreCase(id)) {
                return t;
            }
        }
        return null;
    }
}
