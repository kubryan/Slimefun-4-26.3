package com.kubryan.sfutilitybridge.storage;

import org.bukkit.Location;
import org.bukkit.block.DoubleChest;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Map;

/**
 * 將既有原版 Bukkit {@link Inventory} 包裝為統一 {@link StorageEndpoint}（100% 保留原有防刷、防界伏盒套娃與逐格寫入邏輯）。
 */
public final class VanillaInventoryEndpoint implements StorageEndpoint {

    private final Inventory inventory;

    public VanillaInventoryEndpoint(Inventory inventory) {
        this.inventory = inventory;
    }

    public Inventory inventory() {
        return inventory;
    }

    @Override
    public EndpointKind kind() {
        return EndpointKind.VANILLA_INVENTORY;
    }

    @Override
    public String displaySource() {
        return "原版容器";
    }

    @Override
    public @Nullable Location location() {
        return inventory != null ? inventory.getLocation() : null;
    }

    @Override
    public int usedSlots() {
        if (inventory == null) return 0;
        int used = 0;
        for (ItemStack s : inventory.getStorageContents()) {
            if (s != null && !s.getType().isAir() && s.getAmount() > 0) used++;
        }
        return used;
    }

    @Override
    public int totalSlots() {
        return inventory != null ? inventory.getStorageContents().length : 0;
    }

    @Override
    public void collectItems(Map<ItemStack, Long> totals) {
        if (inventory == null) return;
        for (ItemStack stack : inventory.getStorageContents()) {
            if (stack == null || stack.getType().isAir() || stack.getAmount() <= 0) continue;
            totals.merge(stack.asOne(), (long) stack.getAmount(), Long::sum);
        }
    }

    @Override
    public @Nullable ItemStack insertIntoExisting(ItemStack remaining) {
        if (inventory == null || remaining == null || remaining.getType().isAir() || remaining.getAmount() <= 0) {
            return remaining;
        }
        if (!canAccept(remaining)) return remaining;
        ItemStack left = remaining.clone();
        int maxStack = Math.max(1, Math.min(inventory.getMaxStackSize(), left.getMaxStackSize()));
        int size = inventory.getStorageContents().length;
        for (int slot = 0; slot < size && left.getAmount() > 0; slot++) {
            ItemStack cur = inventory.getItem(slot);
            if (cur == null || cur.getType().isAir()) continue;
            if (!cur.isSimilar(left) || cur.getAmount() >= maxStack) continue;
            int add = Math.min(maxStack - cur.getAmount(), left.getAmount());
            ItemStack merged = cur.clone();
            merged.setAmount(cur.getAmount() + add);
            inventory.setItem(slot, merged);
            left.setAmount(left.getAmount() - add);
        }
        return left.getAmount() > 0 ? left : null;
    }

    @Override
    public @Nullable ItemStack insertIntoEmpty(ItemStack remaining) {
        if (inventory == null || remaining == null || remaining.getType().isAir() || remaining.getAmount() <= 0) {
            return remaining;
        }
        if (!canAccept(remaining)) return remaining;
        ItemStack left = remaining.clone();
        int maxStack = Math.max(1, Math.min(inventory.getMaxStackSize(), left.getMaxStackSize()));
        int size = inventory.getStorageContents().length;
        for (int slot = 0; slot < size && left.getAmount() > 0; slot++) {
            ItemStack cur = inventory.getItem(slot);
            if (cur != null && !cur.getType().isAir()) continue;
            int place = Math.min(maxStack, left.getAmount());
            ItemStack placed = left.clone();
            placed.setAmount(place);
            inventory.setItem(slot, placed);
            left.setAmount(left.getAmount() - place);
        }
        return left.getAmount() > 0 ? left : null;
    }

    @Override
    public int extract(ItemStack template, int requestedAmount, List<ItemStack> extractedOut) {
        if (inventory == null || template == null || template.getType().isAir() || requestedAmount <= 0) {
            return 0;
        }
        int remaining = requestedAmount;
        int extractedTotal = 0;
        int size = inventory.getStorageContents().length;
        for (int slot = size - 1; slot >= 0 && remaining > 0; slot--) {
            ItemStack cur = inventory.getItem(slot);
            if (cur == null || cur.getType().isAir() || cur.getAmount() <= 0) continue;
            if (!cur.isSimilar(template)) continue;
            int take = Math.min(remaining, cur.getAmount());
            ItemStack taken = cur.clone();
            taken.setAmount(take);
            extractedOut.add(taken);
            int left = cur.getAmount() - take;
            if (left <= 0) {
                inventory.setItem(slot, null);
            } else {
                ItemStack updated = cur.clone();
                updated.setAmount(left);
                inventory.setItem(slot, updated);
            }
            remaining -= take;
            extractedTotal += take;
        }
        return extractedTotal;
    }

    private boolean canAccept(ItemStack item) {
        return !(inventory.getType() == InventoryType.SHULKER_BOX && StorageNetworkManager.isShulkerBoxItem(item));
    }

    /** 供雙箱權限檢查使用：若底層為雙箱則回傳左右兩側座標，否則回傳單一座標。 */
    public List<Location> accessCheckLocations() {
        if (inventory == null) return List.of();
        InventoryHolder holder = inventory.getHolder();
        if (holder instanceof DoubleChest dc) {
            Location left = (dc.getLeftSide() != null && dc.getLeftSide().getInventory() != null)
                    ? dc.getLeftSide().getInventory().getLocation() : null;
            Location right = (dc.getRightSide() != null && dc.getRightSide().getInventory() != null)
                    ? dc.getRightSide().getInventory().getLocation() : null;
            if (left != null && right != null) return List.of(left, right);
            if (left != null) return List.of(left);
            if (right != null) return List.of(right);
        }
        Location loc = inventory.getLocation();
        return loc != null ? List.of(loc) : List.of();
    }
}
