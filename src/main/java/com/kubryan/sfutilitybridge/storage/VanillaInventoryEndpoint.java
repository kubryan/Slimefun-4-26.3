package com.kubryan.sfutilitybridge.storage;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.DoubleChest;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 將既有原版 Bukkit {@link Inventory} 包裝為統一 {@link StorageEndpoint}（100% 保留原有防刷、防界伏盒套娃與逐格寫入邏輯）。
 */
public final class VanillaInventoryEndpoint implements StorageEndpoint {

    private final Inventory inventory;
    private final @Nullable Block sourceBlock;
    /** AE2 風格槽位提示快取：記錄每種物品最近命中的容器格位，實現 O(1) 直讀該格、免每次複製整張 54 格陣列 */
    private final Map<StorageItemKey, Integer> lastMatchedSlots = new HashMap<>();

    public VanillaInventoryEndpoint(Inventory inventory) {
        this(inventory, null);
    }

    public VanillaInventoryEndpoint(Inventory inventory, @Nullable Block sourceBlock) {
        this.inventory = inventory;
        this.sourceBlock = sourceBlock;
    }

    public Inventory inventory() {
        return inventory;
    }

    @Override
    public boolean isStillValid() {
        if (inventory == null) {
            return false;
        }
        if (sourceBlock != null) {
            if (sourceBlock.getWorld() == null
                    || !sourceBlock.getWorld().isChunkLoaded(sourceBlock.getX() >> 4, sourceBlock.getZ() >> 4)) {
                return false;
            }
            return VanillaContainerAdapter.isSupportedVanillaStorageMaterial(sourceBlock.getType());
        }
        Location loc = inventory.getLocation();
        if (loc == null || loc.getWorld() == null) {
            return true;
        }
        if (!loc.getWorld().isChunkLoaded(loc.getBlockX() >> 4, loc.getBlockZ() >> 4)) {
            return false;
        }
        return VanillaContainerAdapter.isSupportedVanillaStorageMaterial(loc.getBlock().getType());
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
    public int collectKeySnapshot(Map<StorageItemKey, Long> out) {
        if (inventory == null) return 0;
        int used = 0;
        ItemStack lastMetaRaw = null;
        StorageItemKey lastMetaKey = null;
        ItemStack[] contents = inventory.getStorageContents();
        for (int slot = 0; slot < contents.length; slot++) {
            ItemStack stack = contents[slot];
            if (stack == null) continue;
            Material mat = stack.getType();
            if (mat.isAir() || stack.getAmount() <= 0) continue;
            used++;
            StorageItemKey key;
            if (!stack.hasItemMeta()) {
                key = StorageItemKey.ofPlain(mat);
            } else if (lastMetaRaw != null && mat == lastMetaRaw.getType() && stack.isSimilar(lastMetaRaw)) {
                key = lastMetaKey;
            } else {
                key = StorageItemKey.of(stack);
                if (key == null) continue;
                lastMetaRaw = stack;
                lastMetaKey = key;
            }
            out.merge(key, (long) stack.getAmount(), Long::sum);
            // 由前往後覆寫，天然讓最後一個同類槽位成為槽位提示（與由後往前提取順序一致）
            lastMatchedSlots.put(key, slot);
        }
        return used;
    }

    @Override
    public int extractByKey(StorageItemKey key, int requestedAmount, List<ItemStack> extractedOut) {
        if (!isStillValid() || key == null || requestedAmount <= 0) {
            return 0;
        }
        int remaining = requestedAmount;
        int extractedTotal = 0;

        // 1. O(1) 槽位提示快路徑：直讀最近命中的單一槽位，避免複製整張 54 格陣列
        Integer hintSlot = lastMatchedSlots.get(key);
        int checkedHintSlot = -1;
        if (hintSlot != null && hintSlot >= 0 && hintSlot < inventory.getSize()) {
            checkedHintSlot = hintSlot;
            ItemStack cur = inventory.getItem(hintSlot);
            if (cur != null && cur.getAmount() > 0 && key.matches(cur)) {
                int take = Math.min(remaining, cur.getAmount());
                ItemStack taken = cur.clone();
                taken.setAmount(take);
                extractedOut.add(taken);
                int left = cur.getAmount() - take;
                if (left <= 0) {
                    inventory.setItem(hintSlot, null);
                    lastMatchedSlots.remove(key);
                } else {
                    cur.setAmount(left);
                    inventory.setItem(hintSlot, cur);
                }
                remaining -= take;
                extractedTotal += take;
                if (remaining <= 0) {
                    return extractedTotal;
                }
            } else {
                lastMatchedSlots.remove(key);
            }
        }

        // 2. 提示槽不足或未命中時，由後往前掃描其餘槽位並更新槽位提示
        ItemStack[] contents = inventory.getStorageContents();
        int nextHintSlot = -1;
        for (int slot = contents.length - 1; slot >= 0 && remaining > 0; slot--) {
            if (slot == checkedHintSlot) continue;
            ItemStack cur = contents[slot];
            if (cur == null || cur.getAmount() <= 0 || !key.matches(cur)) continue;
            int take = Math.min(remaining, cur.getAmount());
            ItemStack taken = cur.clone();
            taken.setAmount(take);
            extractedOut.add(taken);
            int left = cur.getAmount() - take;
            if (left <= 0) {
                inventory.setItem(slot, null);
            } else {
                cur.setAmount(left);
                inventory.setItem(slot, cur);
                nextHintSlot = slot;
            }
            remaining -= take;
            extractedTotal += take;
        }
        if (nextHintSlot >= 0) {
            lastMatchedSlots.put(key, nextHintSlot);
        }
        return extractedTotal;
    }

    @Override
    public @Nullable ItemStack insertIntoExisting(ItemStack remaining) {
        if (!isStillValid() || remaining == null || remaining.getType().isAir() || remaining.getAmount() <= 0) {
            return remaining;
        }
        if (!canAccept(remaining)) return remaining;
        ItemStack left = remaining.clone();
        Material targetType = left.getType();
        int maxStack = Math.max(1, Math.min(inventory.getMaxStackSize(), left.getMaxStackSize()));
        ItemStack[] contents = inventory.getStorageContents();
        for (int slot = 0; slot < contents.length && left.getAmount() > 0; slot++) {
            ItemStack cur = contents[slot];
            if (cur == null || cur.getType() != targetType) continue;
            if (cur.getAmount() >= maxStack || !cur.isSimilar(left)) continue;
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
        if (!isStillValid() || remaining == null || remaining.getType().isAir() || remaining.getAmount() <= 0) {
            return remaining;
        }
        if (!canAccept(remaining)) return remaining;
        ItemStack left = remaining.clone();
        int maxStack = Math.max(1, Math.min(inventory.getMaxStackSize(), left.getMaxStackSize()));
        ItemStack[] contents = inventory.getStorageContents();
        for (int slot = 0; slot < contents.length && left.getAmount() > 0; slot++) {
            ItemStack cur = contents[slot];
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
        if (!isStillValid() || template == null || template.getType().isAir() || requestedAmount <= 0) {
            return 0;
        }
        Material targetType = template.getType();
        int remaining = requestedAmount;
        int extractedTotal = 0;
        ItemStack[] contents = inventory.getStorageContents();
        for (int slot = contents.length - 1; slot >= 0 && remaining > 0; slot--) {
            ItemStack cur = contents[slot];
            if (cur == null || cur.getType() != targetType || cur.getAmount() <= 0) continue;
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
