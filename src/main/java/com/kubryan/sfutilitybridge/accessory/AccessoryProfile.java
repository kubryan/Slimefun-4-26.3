package com.kubryan.sfutilitybridge.accessory;

import org.bukkit.inventory.ItemStack;

import java.util.EnumMap;
import java.util.Map;
import java.util.UUID;

/**
 * 單一玩家的三頁飾品槽位與單件啟用／暫停開關狀態（執行緒安全快照）。
 */
public final class AccessoryProfile {

    private final UUID playerId;
    private final Map<AccessoryPage, ItemStack[]> itemsByPage = new EnumMap<>(AccessoryPage.class);
    private final Map<AccessoryPage, boolean[]> enabledByPage = new EnumMap<>(AccessoryPage.class);

    public AccessoryProfile(UUID playerId) {
        this.playerId = playerId;
        for (AccessoryPage page : AccessoryPage.values()) {
            int count = page.slotCount();
            itemsByPage.put(page, new ItemStack[count]);
            boolean[] flags = new boolean[count];
            for (int i = 0; i < count; i++) {
                flags[i] = true;
            }
            enabledByPage.put(page, flags);
        }
    }

    public UUID getPlayerId() {
        return playerId;
    }

    public synchronized ItemStack getItem(AccessoryPage page, int slot) {
        ItemStack[] arr = itemsByPage.get(page);
        if (arr == null || slot < 0 || slot >= arr.length) {
            return null;
        }
        return arr[slot];
    }

    public synchronized void setItem(AccessoryPage page, int slot, ItemStack item) {
        ItemStack[] arr = itemsByPage.get(page);
        if (arr == null || slot < 0 || slot >= arr.length) {
            return;
        }
        arr[slot] = (item == null || item.getType().isAir()) ? null : item.clone();
    }

    public synchronized boolean isSlotEnabled(AccessoryPage page, int slot) {
        boolean[] flags = enabledByPage.get(page);
        if (flags == null || slot < 0 || slot >= flags.length) {
            return false;
        }
        return flags[slot];
    }

    public synchronized void setSlotEnabled(AccessoryPage page, int slot, boolean enabled) {
        boolean[] flags = enabledByPage.get(page);
        if (flags == null || slot < 0 || slot >= flags.length) {
            return;
        }
        flags[slot] = enabled;
    }

    public synchronized boolean toggleSlotEnabled(AccessoryPage page, int slot) {
        boolean next = !isSlotEnabled(page, slot);
        setSlotEnabled(page, slot, next);
        return next;
    }

    public synchronized AccessoryProfile deepCopy() {
        AccessoryProfile copy = new AccessoryProfile(playerId);
        for (AccessoryPage page : AccessoryPage.values()) {
            for (int i = 0; i < page.slotCount(); i++) {
                ItemStack it = getItem(page, i);
                copy.setItem(page, i, it != null ? it.clone() : null);
                copy.setSlotEnabled(page, i, isSlotEnabled(page, i));
            }
        }
        return copy;
    }
}
