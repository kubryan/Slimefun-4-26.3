package com.kubryan.sfutilitybridge.jei;

import org.bukkit.event.inventory.InventoryType;
import org.jetbrains.annotations.Nullable;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * JEI 配方轉移容器安全白名單與槽位邊界檢查（純邏輯，零 Registry 依賴）：
 * <p>
 * 僅允許原版合成／加工容器（工作台、熔爐、釀造台、鍛造台、切石機等），
 * 嚴格禁止任何插件自訂箱子 GUI（{@code CHEST}）與輸出槽位，杜絕偽造封包偷按鈕或複製物品。
 */
public final class JeiContainerPolicy {

    private JeiContainerPolicy() {
    }

    public record SlotRange(int craftingMin, int craftingMax, int inventoryMin, int inventoryMax) {
        public boolean isCraftingSlot(int slot) {
            return slot >= craftingMin && slot <= craftingMax;
        }

        public boolean isInventorySlot(int slot) {
            return slot >= inventoryMin && slot <= inventoryMax;
        }
    }

    /**
     * 根據開啟的容器類型與上方容器格數回傳合法的原料格／背包格範圍；不支援的容器回傳 {@code null}。
     */
    public static @Nullable SlotRange resolveAllowedRange(@Nullable InventoryType type, int topSize) {
        return type == null ? null : resolveAllowedRange(type.name(), topSize);
    }

    /**
     * 純字串重載版本（不觸發 Paper {@code InventoryType}/{@code Registry} 靜態初始化，便於離線單元測試）。
     */
    public static @Nullable SlotRange resolveAllowedRange(@Nullable String inventoryTypeName, int topSize) {
        if (inventoryTypeName == null || inventoryTypeName.isBlank()) {
            return null;
        }
        return switch (inventoryTypeName) {
            case "WORKBENCH" -> topSize == 10 ? new SlotRange(1, 9, 10, 45) : null;
            case "CRAFTING" -> topSize == 5 ? new SlotRange(1, 4, 9, 44) : null;
            case "FURNACE", "BLAST_FURNACE", "SMOKER" -> topSize == 3 ? new SlotRange(0, 1, 3, 38) : null;
            case "BREWING" -> topSize == 5 ? new SlotRange(0, 4, 5, 40) : null;
            case "SMITHING" -> topSize == 4 ? new SlotRange(0, 2, 4, 39) : null;
            case "CARTOGRAPHY", "GRINDSTONE", "ANVIL" -> topSize == 3 ? new SlotRange(0, 1, 3, 38) : null;
            case "STONECUTTER" -> topSize == 2 ? new SlotRange(0, 0, 2, 37) : null;
            case "LOOM" -> topSize == 4 ? new SlotRange(0, 2, 4, 39) : null;
            case "ENCHANTING" -> topSize == 2 ? new SlotRange(0, 1, 2, 37) : null;
            default -> null;
        };
    }

    /**
     * 驗證封包內的所有槽位索引與轉移操作皆符合該容器的安全邊界且無重疊／重複。
     */
    public static boolean validateRequest(
            @Nullable SlotRange range,
            @Nullable JeiProtocolCodec.RecipeTransferRequest request,
            int totalViewSlots
    ) {
        if (range == null || request == null) {
            return false;
        }
        List<Integer> craftingSlots = request.craftingSlots();
        List<Integer> inventorySlots = request.inventorySlots();
        List<JeiProtocolCodec.TransferOperation> operations = request.transferOperations();
        if (craftingSlots.isEmpty() || inventorySlots.isEmpty() || operations.isEmpty() || operations.size() > 64) {
            return false;
        }

        Set<Integer> craftSet = new HashSet<>(craftingSlots.size() * 2);
        for (int slot : craftingSlots) {
            if (slot < 0 || slot >= totalViewSlots || !range.isCraftingSlot(slot)) {
                return false;
            }
            if (!craftSet.add(slot)) {
                return false;
            }
        }

        Set<Integer> invSet = new HashSet<>(inventorySlots.size() * 2);
        for (int slot : inventorySlots) {
            if (slot < 0 || slot >= totalViewSlots || !range.isInventorySlot(slot)) {
                return false;
            }
            if (craftSet.contains(slot) || !invSet.add(slot)) {
                return false;
            }
        }

        for (JeiProtocolCodec.TransferOperation op : operations) {
            if (!craftSet.contains(op.craftingSlotId())) {
                return false;
            }
            if (!invSet.contains(op.inventorySlotId()) && !craftSet.contains(op.inventorySlotId())) {
                return false;
            }
            if (op.count() < 1 || op.count() > JeiProtocolCodec.MAX_TRANSFER_COUNT) {
                return false;
            }
        }
        return true;
    }
}
