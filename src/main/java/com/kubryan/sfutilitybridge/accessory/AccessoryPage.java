package com.kubryan.sfutilitybridge.accessory;

import java.util.Locale;

/**
 * 飾品欄三大職責單一子頁面（Curios 式分頁架構）。
 */
public enum AccessoryPage {
    CHARM("charm", "藥水護符頁", "&d", 2),
    COMBAT("combat", "戰鬥飾品頁", "&c", 3),
    RELIC("relic", "探索與機能頁", "&b", 3);

    private final String id;
    private final String displayName;
    private final String colorCode;
    private final int slotCount;

    AccessoryPage(String id, String displayName, String colorCode, int slotCount) {
        this.id = id;
        this.displayName = displayName;
        this.colorCode = colorCode;
        this.slotCount = slotCount;
    }

    public String getId() { return id; }
    public String getDisplayName() { return displayName; }
    public String getColorCode() { return colorCode; }
    public int slotCount() { return slotCount; }

    public AccessorySlotType slotTypeAt(int index) {
        return switch (this) {
            case CHARM -> (index == 0 || index == 1) ? AccessorySlotType.CHARM : null;
            case COMBAT -> switch (index) {
                case 0 -> AccessorySlotType.NECKLACE;
                case 1, 2 -> AccessorySlotType.RING;
                default -> null;
            };
            case RELIC -> switch (index) {
                case 0, 1 -> AccessorySlotType.ARTIFACT;
                case 2 -> AccessorySlotType.BRACELET;
                default -> null;
            };
        };
    }

    public static AccessoryPage fromId(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String key = raw.trim().toLowerCase(Locale.ROOT);
        for (AccessoryPage p : values()) {
            if (p.id.equals(key) || p.name().equalsIgnoreCase(key)) {
                return p;
            }
        }
        return null;
    }
}
