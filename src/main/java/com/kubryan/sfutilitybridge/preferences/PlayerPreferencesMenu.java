package com.kubryan.sfutilitybridge.preferences;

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
 * 個人功能總控面板（54 格單頁整合介面）：
 * 集中管理全部 16 項個人生存／HUD／便利開關，點擊即時切換並同步寫入資料庫。
 */
public final class PlayerPreferencesMenu extends BaseMenu {

    private static final int[] CARD_SLOTS = {
            10, 11, 12, 13, 14, 15, 16,
            19, 20, 21, 22, 23, 24, 25,
            28, 29, 30, 31, 32, 33, 34
    };

    private final PlayerPreferencesManager prefs;

    public PlayerPreferencesMenu(SFUtilityBridge plugin, PlayerPreferencesManager prefs, Player viewer) {
        super(plugin, viewer, "gui.player-preferences-menu", "&b&l個人功能總控面板", 54);
        this.prefs = prefs;
    }

    @Override
    protected void setupItems() {
        ItemStack pane = new ItemStack(Material.GRAY_STAINED_GLASS_PANE);
        ItemMeta pm = pane.getItemMeta();
        if (pm != null) {
            pm.displayName(Component.text(" "));
            pane.setItemMeta(pm);
        }
        for (int i = 0; i < 54; i++) {
            inventory.setItem(i, pane);
        }

        List<PreferenceKey> keys = prefs.getAvailableKeys();
        for (int i = 0; i < keys.size() && i < CARD_SLOTS.length; i++) {
            PreferenceKey key = keys.get(i);
            boolean on = prefs.get(viewer, key);
            int slot = CARD_SLOTS[i];

            ItemStack icon = new ItemStack(key.icon());
            ItemMeta meta = icon.getItemMeta();
            if (meta != null) {
                meta.displayName(colorizeItemText((on ? "&a&l✔ " : "&c&l✖ ") + key.displayName()));
                List<Component> lore = new ArrayList<>();
                lore.add(colorizeItemText("&7" + key.description()));
                lore.add(Component.empty());
                lore.add(colorizeItemText("&7目前狀態：" + (on ? "&a已開啟" : "&c已關閉")));
                lore.add(colorizeItemText("&e▸ 點擊切換開關（自動同步存檔）"));
                meta.lore(lore);
                meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
                if (on) {
                    meta.setEnchantmentGlintOverride(true);
                }
                icon.setItemMeta(meta);
            }
            inventory.setItem(slot, icon);
            slotActions.put(slot, "toggle:" + key.id());
        }

        // 返回主選單
        ItemStack back = new ItemStack(Material.ARROW);
        ItemMeta bm = back.getItemMeta();
        if (bm != null) {
            bm.displayName(colorizeItemText("&e◀ 返回實用橋接終端"));
            back.setItemMeta(bm);
        }
        inventory.setItem(49, back);
        slotActions.put(49, "back");
    }

    @Override
    public void handleClick(InventoryClickEvent event) {
        String action = slotActions.get(event.getRawSlot());
        if (action == null) return;
        if ("back".equals(action)) {
            playClickSound(viewer);
            new MainMenu(plugin, viewer, MainMenu.Category.SURVIVAL).open();
            return;
        }
        if (action.startsWith("toggle:")) {
            PreferenceKey key = PreferenceKey.fromId(action.substring(7));
            if (key != null) {
                boolean next = prefs.toggle(viewer, key);
                playToggleSound(viewer, next);
                viewer.sendActionBar(colorizeItemText(
                        (next ? "&a已開啟 " : "&e已關閉 ") + "&f" + key.displayName()));
                inventory.clear();
                slotActions.clear();
                setupItems();
            }
        }
    }
}
