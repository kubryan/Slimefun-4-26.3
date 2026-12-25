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
        ItemStack bezel = plainPane(Material.BLACK_STAINED_GLASS_PANE);
        ItemStack canvas = plainPane(Material.GRAY_STAINED_GLASS_PANE);
        for (int i = 0; i < 54; i++) {
            int row = i / 9;
            int col = i % 9;
            boolean isBorder = (row == 0 || row == 5 || col == 0 || col == 8 || row == 4);
            inventory.setItem(i, isBorder ? bezel : canvas);
        }

        List<PreferenceKey> keys = prefs.getAvailableKeys();
        int enabledCount = 0;
        for (PreferenceKey key : keys) {
            if (prefs.get(viewer, key)) {
                enabledCount++;
            }
        }

        // Slot 4: 頂部總覽徽章
        ItemStack header = new ItemStack(Material.COMPARATOR);
        ItemMeta hm = header.getItemMeta();
        if (hm != null) {
            hm.displayName(colorizeItemText("&b&l⚙ 個人功能總控面板"));
            hm.lore(List.of(
                    colorizeItemText("&7已開啟：&a" + enabledCount + " &7/ &f" + keys.size() + " &7項個人開關"),
                    colorizeItemText("&7所有變更皆會自動同步寫入資料庫")
            ));
            hm.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
            header.setItemMeta(hm);
        }
        inventory.setItem(4, header);

        // 3 排（每排 7 格），最後一排未滿 7 格時自動水平置中，維持視覺平衡
        int total = Math.min(keys.size(), CARD_SLOTS.length);
        int fullRows = total / 7;
        int remainder = total % 7;
        int idx = 0;
        for (int r = 0; r < fullRows; r++) {
            for (int c = 0; c < 7; c++) {
                placePreferenceCard(CARD_SLOTS[r * 7 + c], keys.get(idx++));
            }
        }
        if (remainder > 0) {
            int startCol = (7 - remainder) / 2;
            int rowBase = fullRows * 7;
            for (int c = 0; c < remainder; c++) {
                placePreferenceCard(CARD_SLOTS[rowBase + startCol + c], keys.get(idx++));
            }
        }

        // 返回「個人設定」分頁
        ItemStack back = new ItemStack(Material.ARROW);
        ItemMeta bm = back.getItemMeta();
        if (bm != null) {
            bm.displayName(colorizeItemText("&e◀ 返回個人設定"));
            back.setItemMeta(bm);
        }
        inventory.setItem(49, back);
        slotActions.put(49, "back");
    }

    private void placePreferenceCard(int slot, PreferenceKey key) {
        boolean on = prefs.get(viewer, key);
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

    private static ItemStack plainPane(Material mat) {
        ItemStack pane = new ItemStack(mat);
        ItemMeta pm = pane.getItemMeta();
        if (pm != null) {
            pm.displayName(Component.text(" "));
            pane.setItemMeta(pm);
        }
        return pane;
    }

    @Override
    public void handleClick(InventoryClickEvent event) {
        String action = slotActions.get(event.getRawSlot());
        if (action == null) return;
        if ("back".equals(action)) {
            playClickSound(viewer);
            new MainMenu(plugin, viewer, MainMenu.Category.SETTINGS).open();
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
