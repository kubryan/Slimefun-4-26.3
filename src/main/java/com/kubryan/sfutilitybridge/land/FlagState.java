package com.kubryan.sfutilitybridge.land;

import java.util.Locale;

/**
 * 領地 Flag 三態：允許、拒絕、繼承上層／預設值。
 */
public enum FlagState {
    ALLOW,
    DENY,
    INHERIT;

    public static FlagState fromString(String raw) {
        if (raw == null || raw.isBlank()) {
            return INHERIT;
        }
        return switch (raw.trim().toUpperCase(Locale.ROOT)) {
            case "ALLOW", "TRUE", "YES" -> ALLOW;
            case "DENY", "FALSE", "NO" -> DENY;
            default -> INHERIT;
        };
    }
}