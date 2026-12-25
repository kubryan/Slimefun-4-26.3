package com.kubryan.sfutilitybridge.gourmet;

import org.bukkit.Material;

import java.util.Locale;

/**
 * 單一料理圖鑑條目（正規化唯一鍵 {@code SOURCE:ITEM_ID}）。
 */
public record GourmetEntry(
        String entryKey,
        GourmetSource source,
        String itemId,
        String displayName,
        Material iconMaterial
) {

    public static String buildKey(GourmetSource source, String itemId) {
        return source.name() + ":" + itemId.trim().toUpperCase(Locale.ROOT);
    }
}
