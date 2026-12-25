package com.kubryan.sfutilitybridge.cardboard;

import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.Arrays;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 方塊打包箱純邏輯政策與三態狀態機（100% 可於 JUnit 5 離線測試）：
 * {@code WRAPPED}（地上紙箱方塊） → {@code PACKED}（已打包物品） → {@code UNPACKED}（已還原容器）。
 */
public final class CardboardBoxPolicy {

    public enum Status {
        WRAPPED,
        PACKED,
        UNPACKED,
        ADMIN_RECOVERED;

        public static @Nullable Status parse(@Nullable String raw) {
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

    public record BlockKey(String world, int x, int y, int z) {
        public static BlockKey of(String world, int x, int y, int z) {
            return new BlockKey(world == null ? "" : world, x, y, z);
        }
    }

    private CardboardBoxPolicy() {
    }

    /**
     * 嚴格三態原子狀態轉換驗證（防止重複挖掘或雙份物品複製還原）。
     */
    public static boolean canTransition(Status from, Status to) {
        if (from == null || to == null) {
            return false;
        }
        return switch (from) {
            case WRAPPED -> to == Status.PACKED || to == Status.ADMIN_RECOVERED;
            case PACKED -> to == Status.UNPACKED || to == Status.ADMIN_RECOVERED;
            case UNPACKED, ADMIN_RECOVERED -> false;
        };
    }

    public static boolean isAllowedContainer(@Nullable Material material, Set<Material> whitelist) {
        return material != null && whitelist != null && whitelist.contains(material);
    }

    public static boolean isBlockedNestedMaterial(@Nullable Material material) {
        if (material == null) {
            return false;
        }
        String name = material.name();
        return name.equals("SHULKER_BOX") || name.endsWith("_SHULKER_BOX");
    }

    public static boolean isBlockedNestedSlimefunId(@Nullable String sfId, Set<String> extraBlocked) {
        if (sfId == null || sfId.isBlank()) {
            return false;
        }
        String norm = sfId.trim().toUpperCase(Locale.ROOT);
        if (extraBlocked != null && extraBlocked.contains(norm)) {
            return true;
        }
        return norm.contains("BACKPACK")
                || norm.contains("STORAGE_POUCH")
                || norm.contains("COOLER")
                || norm.equals("SFU_PACKED_CARDBOARD_BOX");
    }

    /**
     * 雙格大箱半邊切片輔助（27 格為單位），避免重複打包或遺失另一半。
     */
    public static ItemStack[] sliceChestHalf(ItemStack[] combined, boolean rightHalf) {
        if (combined == null) {
            return new ItemStack[0];
        }
        if (combined.length <= 27) {
            return Arrays.copyOf(combined, combined.length);
        }
        int from = rightHalf ? 27 : 0;
        int to = Math.min(combined.length, from + 27);
        return Arrays.copyOfRange(combined, from, to);
    }

    /**
     * 輕量 key=value 換行編碼（免額外 JSON 依賴，支援熔爐／釀造台／自訂名稱安全持久化）。
     */
    public static String encodeMetaMap(Map<String, String> meta) {
        if (meta == null || meta.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, String> e : meta.entrySet()) {
            if (e.getKey() == null || e.getValue() == null) continue;
            if (!sb.isEmpty()) {
                sb.append('\n');
            }
            sb.append(escape(e.getKey())).append('=').append(escape(e.getValue()));
        }
        return sb.toString();
    }

    public static Map<String, String> decodeMetaMap(@Nullable String encoded) {
        Map<String, String> map = new HashMap<>();
        if (encoded == null || encoded.isBlank()) {
            return map;
        }
        for (String line : encoded.split("\n")) {
            int eq = line.indexOf('=');
            if (eq <= 0) continue;
            String k = unescape(line.substring(0, eq));
            String v = unescape(line.substring(eq + 1));
            map.put(k, v);
        }
        return map;
    }

    private static String escape(String s) {
        return s.replace("\\", "\\\\").replace("\n", "\\n").replace("=", "\\e");
    }

    private static String unescape(String s) {
        StringBuilder out = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '\\' && i + 1 < s.length()) {
                char next = s.charAt(++i);
                switch (next) {
                    case 'n' -> out.append('\n');
                    case 'e' -> out.append('=');
                    case '\\' -> out.append('\\');
                    default -> out.append(next);
                }
            } else {
                out.append(c);
            }
        }
        return out.toString();
    }
}
