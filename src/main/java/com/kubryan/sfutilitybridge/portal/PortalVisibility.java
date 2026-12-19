package com.kubryan.sfutilitybridge.portal;

import java.util.Locale;

/**
 * 科技傳送門頻率三層權限模型（4B）。
 */
public enum PortalVisibility {
    PRIVATE("私人"),
    TRUSTED("信任好友"),
    PUBLIC("公開");

    private final String label;

    PortalVisibility(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }

    public static PortalVisibility fromNameOrDefault(String raw, PortalVisibility fallback) {
        if (raw == null || raw.isBlank()) {
            return fallback != null ? fallback : PRIVATE;
        }
        try {
            return valueOf(raw.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            return fallback != null ? fallback : PRIVATE;
        }
    }
}
