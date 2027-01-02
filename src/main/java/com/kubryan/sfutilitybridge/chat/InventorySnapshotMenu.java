package com.kubryan.sfutilitybridge.chat;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

/**
 * 聊天室 {@code [inv]} 唯讀背包快照檢視介面（54 格：上方裝備欄＋副手、中間 27 格主背包、最底 9 格快捷欄）。
 */
public final class InventorySnapshotMenu extends BaseMenu {

    private final ChatItemShowcaseManager.InventorySnapshot snapshot;

    public InventorySnapshotMenu(SFUtilityBridge plugin, Player viewer, ChatItemShowcaseManager.InventorySnapshot snapshot) {
        super(plugin, viewer, "gui.inv-snapshot-menu", "&8&lSFU 終端 &7| &6&l" + snapshot.ownerName() + " 背包快照", 54);
        this.snapshot = snapshot;
    }

    @Override
    protected void setupItems() {
        ItemStack pane = new ItemStack(Material.GRAY_STAINED_GLASS_PANE);
        ItemMeta pm = pane.getItemMeta();
        if (pm != null) {
            pm.displayName(Component.text(" "));
            pane.setItemMeta(pm);
        }
        for (int i = 0; i < 18; i++) {
            inventory.setItem(i, pane);
        }

        // 第 1 排：頭盔(1)、胸甲(2)、護腿(3)、靴子(4)、副手(6)、關閉(8)
        ItemStack[] armor = snapshot.armor();
        if (armor.length >= 4) {
            setIfPresent(1, armor[3]);
            setIfPresent(2, armor[2]);
            setIfPresent(3, armor[1]);
            setIfPresent(4, armor[0]);
        }
        setIfPresent(6, snapshot.offhand());

        ItemStack close = new ItemStack(Material.BARRIER);
        ItemMeta cm = close.getItemMeta();
        if (cm != null) {
            cm.displayName(colorizeItemText("&c&l關閉檢視"));
            close.setItemMeta(cm);
        }
        inventory.setItem(8, close);
        slotActions.put(8, "close");

        // 第 3～5 排（18..44）：主背包 9..35
        ItemStack[] storage = snapshot.storage();
        for (int i = 9; i < Math.min(36, storage.length); i++) {
            setIfPresent(9 + i, storage[i]);
        }
        // 第 6 排（45..53）：快捷欄 0..8
        for (int i = 0; i < Math.min(9, storage.length); i++) {
            setIfPresent(45 + i, storage[i]);
        }
    }

    private void setIfPresent(int slot, ItemStack item) {
        if (item != null && !item.getType().isAir()) {
            inventory.setItem(slot, item.clone());
        } else if (slot >= 18) {
            inventory.setItem(slot, null);
        }
        slotActions.put(slot, "noop");
    }

    @Override
    public void handleClick(InventoryClickEvent event) {
        if ("close".equals(slotActions.get(event.getRawSlot()))) {
            playClickSound(viewer);
            viewer.closeInventory();
        }
    }
}
