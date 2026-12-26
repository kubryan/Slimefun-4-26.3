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
        return isBlockedNestedSlimefunItem(sfId, null, null, extraBlocked);
    }

    /**
     * 紙箱打包防套娃檢查（涵蓋原版背包／儲物袋／保冷箱／已打包紙箱，以及 51 插件重型 NBT 與攜帶容器：
     * {@code SlimeAEPlugin} ME 儲存元件、{@code DynaTech} 野餐籃／維度之家、{@code FluffyMachines} 攜帶容器）。
     */
    public static boolean isBlockedNestedSlimefunItem(
            @Nullable String sfId,
            @Nullable String addonName,
            @Nullable String className,
            @Nullable Set<String> extraBlocked
    ) {
        if (sfId != null && !sfId.isBlank()) {
            String norm = sfId.trim().toUpperCase(Locale.ROOT);
            if (extraBlocked != null && extraBlocked.contains(norm)) {
                return true;
            }
            if (norm.contains("BACKPACK")
                    || norm.contains("STORAGE_POUCH")
                    || norm.contains("COOLER")
                    || isBlockedHeavyOrPortableAddonId(norm)) {
                return true;
            }
        }
        return isBlockedHeavyOrPortableAddonClass(addonName, className);
    }

    /**
     * 界伏盒（手持免放置開啟＆已放置界伏盒）防套娃與防 NBT 爆表檢查：
     * 封鎖已打包紙箱（{@code SFU_PACKED_CARDBOARD_BOX}）、{@code SlimeAEPlugin} ME 儲存元件／攜帶元件、
     * {@code DynaTech} 野餐籃／維度之家與 {@code FluffyMachines} 攜帶式容器（Slimefun 一般背包維持原有放行策略）。
     */
    public static boolean isBlockedInShulkerSlimefunItem(
            @Nullable String sfId,
            @Nullable String addonName,
            @Nullable String className
    ) {
        if (sfId != null && !sfId.isBlank()) {
            String norm = sfId.trim().toUpperCase(Locale.ROOT);
            if (isBlockedHeavyOrPortableAddonId(norm)) {
                return true;
            }
        }
        return isBlockedHeavyOrPortableAddonClass(addonName, className);
    }

    private static boolean isBlockedHeavyOrPortableAddonId(String upperId) {
        return upperId.equals("SFU_PACKED_CARDBOARD_BOX")
                || upperId.contains("STORAGE_CELL")
                || upperId.contains("PORTABLE_CELL")
                || upperId.contains("SPATIAL_CELL")
                || upperId.contains("PICNIC_BASKET")
                || upperId.contains("DIMENSIONAL_HOME")
                || upperId.contains("PORTABLE_CHEST")
                || upperId.contains("PORTABLE_STORAGE")
                || upperId.contains("CARGO_STORAGE_UNIT");
    }

    private static boolean isBlockedHeavyOrPortableAddonClass(@Nullable String addonName, @Nullable String className) {
        String lowerCls = className != null ? className.toLowerCase(Locale.ROOT) : "";
        if (lowerCls.isEmpty()) {
            return false;
        }
        if (lowerCls.contains("storagecell") || lowerCls.contains("portablecell") || lowerCls.contains("mecell")) {
            return true;
        }
        if (lowerCls.contains("picnicbasket") || lowerCls.contains("dimensionalhome")) {
            return true;
        }
        String normAddon = addonName != null
                ? addonName.trim().toLowerCase(Locale.ROOT).replace("-", "").replace("_", "").replace(" ", "")
                : "";
        return (normAddon.equals("fluffymachines") || lowerCls.contains("fluffymachines"))
                && (lowerCls.contains("portablechest") || lowerCls.contains("portablestorage"));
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
