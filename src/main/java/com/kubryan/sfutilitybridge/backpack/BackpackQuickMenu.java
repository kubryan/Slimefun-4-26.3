package com.kubryan.sfutilitybridge.backpack;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import com.kubryan.sfutilitybridge.gui.MainMenu;
import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.List;

/**
 * 黏液科技背包快速管理介面（當物品欄內有多個黏液背包時顯示，點擊即可免放快捷欄直接開啟）。
 */
public final class BackpackQuickMenu extends BaseMenu {

    private final List<BackpackQuickService.FoundBackpack> backpacks;

    public BackpackQuickMenu(
            SFUtilityBridge plugin,
            Player viewer,
            List<BackpackQuickService.FoundBackpack> backpacks
    ) {
        super(plugin, viewer, "gui.backpack-quick-menu", "&8&lSFU 終端 &7| &6&l快速黏液背包", 36);
        this.backpacks = backpacks != null ? backpacks : List.of();
    }

    @Override
    protected void setupItems() {
        int limit = Math.min(backpacks.size(), 27);
        for (int i = 0; i < limit; i++) {
            BackpackQuickService.FoundBackpack bp = backpacks.get(i);
            ItemStack icon = bp.previewItem().clone();
            icon.setAmount(1);
            ItemMeta meta = icon.getItemMeta();
            if (meta != null) {
                List<Component> lore = meta.lore() != null ? new ArrayList<>(meta.lore()) : new ArrayList<>();
                lore.add(Component.empty());
                lore.add(colorizeItemText("&8&m────────────────"));
                lore.add(colorizeItemText("&7容量大小：&e" + bp.size() + " 格"));
                lore.add(colorizeItemText("&7所在位置：&b" + bp.slotLabel()));
                lore.add(colorizeItemText("&a▸ 點擊直接開啟此黏液背包"));
                meta.lore(lore);
                meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
                icon.setItemMeta(meta);
            }
            inventory.setItem(i, icon);
            slotActions.put(i, "open:" + bp.slot());
        }

        registerButton(null, "back-main", 30, Material.ARROW, "&7&l返回主選單", List.of());
        registerButton(null, "close", 32, Material.BARRIER, "&c&l關閉選單", List.of());
        fillBackground();
    }

    @Override
    public void handleClick(InventoryClickEvent event) {
        String action = slotActions.get(event.getSlot());
        if (action == null) {
            return;
        }
        if (action.startsWith("open:")) {
            int slot = Integer.parseInt(action.substring(5));
            playClickSound(viewer);
            BackpackQuickService.openSpecificSlot(plugin, viewer, slot);
            return;
        }
        switch (action) {
            case "back-main" -> {
                playClickSound(viewer);
                new MainMenu(plugin, viewer).open();
            }
            case "close" -> {
                playClickSound(viewer);
                viewer.closeInventory();
            }
            default -> {
            }
        }
    }
}
