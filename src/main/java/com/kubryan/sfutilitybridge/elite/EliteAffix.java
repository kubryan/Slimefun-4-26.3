package com.kubryan.sfutilitybridge.elite;

import java.util.Locale;

/**
 * 8 種菁英怪詞綴。
 */
public enum EliteAffix {
    SWIFT("swift", "迅捷", "&b"),
    TANK("tank", "重甲", "&7"),
    BERSERK("berserk", "狂暴", "&c"),
    THORNS("thorns", "反傷", "&2"),
    LIFESTEAL("lifesteal", "嗜血", "&4"),
    VENOM("venom", "劇毒", "&a"),
    VOLATILE("volatile", "爆裂", "&6"),
    SUMMONER("summoner", "召喚", "&d");

    private final String id;
    private final String displayName;
    private final String colorCode;

    EliteAffix(String id, String displayName, String colorCode) {
        this.id = id;
        this.displayName = displayName;
        this.colorCode = colorCode;
    }

    public String getId() {
        return id;
    }

    public String getDisplayName() {
        return displayName;
    }

    public String getColorCode() {
        return colorCode;
    }

    public static EliteAffix fromId(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String key = raw.trim().toLowerCase(Locale.ROOT);
        for (EliteAffix a : values()) {
            if (a.id.equals(key) || a.name().equalsIgnoreCase(key)) {
                return a;
            }
        }
        return null;
    }
}
