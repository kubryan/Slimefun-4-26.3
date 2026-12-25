package com.kubryan.sfutilitybridge.squad;

import java.util.Locale;

/**
 * 可綁定至小隊的跨模組資源類型。
 */
public enum SquadLinkModule {
    LAND("領地"),
    WAYPOINT("路徑點"),
    PORTAL("傳送門");

    private final String displayName;

    SquadLinkModule(String displayName) {
        this.displayName = displayName;
    }

    public String displayName() {
        return displayName;
    }

    public static SquadLinkModule fromString(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return valueOf(raw.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }
}
