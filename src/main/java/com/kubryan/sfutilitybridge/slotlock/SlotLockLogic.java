package com.kubryan.sfutilitybridge.slotlock;

import org.jetbrains.annotations.Nullable;

import java.util.Collection;
import java.util.Locale;

/**
 * 快捷欄／副手防誤丟鎖定（Slot Lock Guard）純邏輯工具：
 * <ul>
 *     <li>10 位元整數遮罩（bits 0..8 = 快捷欄 1~9；bit 9 = 副手）。</li>
 *     <li>背包內（無開啟外部容器）允許自由換位整理，僅阻擋丟棄（Q／Ctrl+Q／拖出窗外）。</li>
 *     <li>開啟任何外部容器（箱子、熔爐、機器、村民交易、合成台、鐵砧等）時一律嚴格鎖死，阻擋所有拿出、交換、Shift 轉移、數字鍵換位、副手交換、雙擊聚集與拖曳。</li>
 * </ul>
 */
public final class SlotLockLogic {

    /** 儲存在 {@code player_preferences.prefs_data} 中的整數鍵名。 */
    public static final String PREF_INT_KEY = "slot_lock_mask";
    public static final int HOTBAR_SLOTS = 9;
    public static final int OFFHAND_BIT = 9;
    public static final int PLAYER_OFFHAND_SLOT = 40;
    public static final int ALL_BITS_MASK = 0x3FF;

    private SlotLockLogic() {
    }

    public static int sanitizeMask(int mask) {
        return mask & ALL_BITS_MASK;
    }

    /**
     * 將 Bukkit {@code PlayerInventory} 格位索引（0..8 快捷欄、40 副手）轉換為遮罩位元（0..9）；非受保護格位回傳 -1。
     */
    public static int toBitIndex(int playerInventorySlot) {
        if (playerInventorySlot >= 0 && playerInventorySlot < HOTBAR_SLOTS) {
            return playerInventorySlot;
        }
        if (playerInventorySlot == PLAYER_OFFHAND_SLOT) {
            return OFFHAND_BIT;
        }
        return -1;
    }

    /**
     * 將遮罩位元（0..9）轉回 Bukkit {@code PlayerInventory} 格位索引（0..8 或 40）；無效位元回傳 -1。
     */
    public static int toPlayerSlot(int bitIndex) {
        if (bitIndex >= 0 && bitIndex < HOTBAR_SLOTS) {
            return bitIndex;
        }
        if (bitIndex == OFFHAND_BIT) {
            return PLAYER_OFFHAND_SLOT;
        }
        return -1;
    }

    public static boolean isBitLocked(int mask, int bitIndex) {
        if (bitIndex < 0 || bitIndex > OFFHAND_BIT) {
            return false;
        }
        return (mask & (1 << bitIndex)) != 0;
    }

    public static boolean isPlayerSlotLocked(int mask, int playerInventorySlot) {
        return isBitLocked(mask, toBitIndex(playerInventorySlot));
    }

    public static int toggleBit(int mask, int bitIndex) {
        if (bitIndex < 0 || bitIndex > OFFHAND_BIT) {
            return sanitizeMask(mask);
        }
        return sanitizeMask(mask ^ (1 << bitIndex));
    }

    public static int setBitLocked(int mask, int bitIndex, boolean locked) {
        if (bitIndex < 0 || bitIndex > OFFHAND_BIT) {
            return sanitizeMask(mask);
        }
        int bit = 1 << bitIndex;
        return sanitizeMask(locked ? (mask | bit) : (mask & ~bit));
    }

    public static int clearAll() {
        return 0;
    }

    public static int countLocked(int mask) {
        return Integer.bitCount(sanitizeMask(mask));
    }

    /**
     * 解析指令參數 {@code 1..9} 或 {@code offhand / off / f / 副手} 為位元索引（0..9）；無法識別回傳 -1。
     */
    public static int parseSlotToken(@Nullable String token) {
        if (token == null || token.isBlank()) {
            return -1;
        }
        String normalized = token.trim().toLowerCase(Locale.ROOT);
        if (normalized.equals("offhand") || normalized.equals("off")
                || normalized.equals("f") || normalized.equals("副手")) {
            return OFFHAND_BIT;
        }
        if (normalized.length() == 1 && normalized.charAt(0) >= '1' && normalized.charAt(0) <= '9') {
            return normalized.charAt(0) - '1';
        }
        return -1;
    }

    public static String formatBitLabel(int bitIndex) {
        if (bitIndex >= 0 && bitIndex < HOTBAR_SLOTS) {
            return "快捷欄 #" + (bitIndex + 1);
        }
        if (bitIndex == OFFHAND_BIT) {
            return "副手 (F)";
        }
        return "未知格位";
    }

    /**
     * 判斷頂部介面類型名稱是否屬於「外部容器」（開啟箱子、熔爐、機器、交易、工作台等）。
     * 玩家自身背包介面（CRAFTING / CREATIVE / PLAYER）回傳 {@code false}。
     */
    public static boolean isExternalContainerType(@Nullable String topInventoryTypeName) {
        if (topInventoryTypeName == null || topInventoryTypeName.isBlank()) {
            return false;
        }
        String upper = topInventoryTypeName.trim().toUpperCase(Locale.ROOT);
        return !upper.equals("CRAFTING")
                && !upper.equals("CREATIVE")
                && !upper.equals("PLAYER");
    }

    /**
     * 判斷世界中直接按 Q 丟棄手持物品是否應被攔截。
     */
    public static boolean shouldBlockWorldDrop(int mask, int heldHotbarSlot, boolean recentlyAllowedGuiDrop) {
        if (recentlyAllowedGuiDrop) {
            return false;
        }
        return isBitLocked(mask, heldHotbarSlot);
    }

    /**
     * 判斷一次 {@code InventoryClickEvent} 是否應被攔截（純邏輯版本）。
     *
     * @param isExternalContainerOpen    是否正開啟任何外部容器（非玩家自身背包）
     * @param clickedInPlayerInventory   點擊格位是否位於玩家背包（含快捷欄／副手）
     * @param clickedPlayerSlot          若 {@code clickedInPlayerInventory} 為真，為玩家背包格位索引（0..40），否則 -1
     * @param clickedOutsideWindow       是否點擊於視窗外（拖出丟棄）
     * @param clickTypeName              {@code ClickType#name()}
     * @param hotbarButton               若為 {@code NUMBER_KEY}，為目標快捷欄 0..8，否則 -1
     * @param mask                       玩家 10 位元鎖定遮罩
     * @param cursorFromLockedSlot       游標目前手持的物品是否來自鎖定格位（自身背包拖出防丟用）
     * @param doubleClickMatchesLocked   若為 {@code DOUBLE_CLICK}，是否有鎖定格位含有同類可聚集物品
     */
    public static boolean shouldBlockInventoryClick(
            boolean isExternalContainerOpen,
            boolean clickedInPlayerInventory,
            int clickedPlayerSlot,
            boolean clickedOutsideWindow,
            @Nullable String clickTypeName,
            int hotbarButton,
            int mask,
            boolean cursorFromLockedSlot,
            boolean doubleClickMatchesLocked
    ) {
        int cleanMask = sanitizeMask(mask);
        if (clickedOutsideWindow) {
            return cursorFromLockedSlot;
        }
        if (cleanMask == 0) {
            return false;
        }
        String click = clickTypeName == null ? "" : clickTypeName.trim().toUpperCase(Locale.ROOT);

        // 任何介面下對鎖定格位按 Q / Ctrl+Q 皆一律禁止丟棄
        if ((click.equals("DROP") || click.equals("CONTROL_DROP"))
                && clickedInPlayerInventory
                && isPlayerSlotLocked(cleanMask, clickedPlayerSlot)) {
            return true;
        }

        // 玩家自身背包（E 鍵）允許自由換位整理（已於上方攔截 Q 丟棄與窗外丟棄）
        if (!isExternalContainerOpen) {
            return false;
        }

        // 外部容器開啟時：任何直接點擊鎖定格位的操作皆阻擋
        if (clickedInPlayerInventory && isPlayerSlotLocked(cleanMask, clickedPlayerSlot)) {
            return true;
        }

        // 外部容器開啟時：按數字鍵 1~9 換位（即使游標指在箱子上方格位）
        if (click.equals("NUMBER_KEY") && isBitLocked(cleanMask, hotbarButton)) {
            return true;
        }

        // 外部容器開啟時：按 F 副手交換（即使游標指在箱子上方格位）
        if (click.equals("SWAP_OFFHAND") && isBitLocked(cleanMask, OFFHAND_BIT)) {
            return true;
        }

        // 外部容器開啟時：雙擊聚集若會把鎖定格位內的同類物品吸走，予以阻擋
        if (click.equals("DOUBLE_CLICK") && doubleClickMatchesLocked) {
            return true;
        }

        return false;
    }

    /**
     * 判斷 {@code InventoryDragEvent} 是否涉及鎖定格位（僅於開啟外部容器時阻擋）。
     */
    public static boolean shouldBlockInventoryDrag(
            boolean isExternalContainerOpen,
            @Nullable Collection<Integer> affectedPlayerSlots,
            int mask
    ) {
        if (!isExternalContainerOpen || affectedPlayerSlots == null || affectedPlayerSlots.isEmpty()) {
            return false;
        }
        int cleanMask = sanitizeMask(mask);
        if (cleanMask == 0) {
            return false;
        }
        for (Integer slot : affectedPlayerSlots) {
            if (slot != null && isPlayerSlotLocked(cleanMask, slot)) {
                return true;
            }
        }
        return false;
    }
}
