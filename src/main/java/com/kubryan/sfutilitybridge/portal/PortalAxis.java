package com.kubryan.sfutilitybridge.portal;

import java.util.Locale;

/**
 * 科技傳送門直立框架延伸軸向：
 * <ul>
 *     <li>{@link #X}：東西向延伸（門面沿 X 軸展開，法線為 Z 軸）。</li>
 *     <li>{@link #Z}：南北向延伸（門面沿 Z 軸展開，法線為 X 軸）。</li>
 * </ul>
 */
public enum PortalAxis {
    X,
    Z;

    public static PortalAxis fromNameOrDefault(String raw, PortalAxis fallback) {
        if (raw == null || raw.isBlank()) {
            return fallback != null ? fallback : X;
        }
        try {
            return valueOf(raw.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            return fallback != null ? fallback : X;
        }
    }
}
