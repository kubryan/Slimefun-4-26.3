package com.kubryan.sfutilitybridge.preferences;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import com.kubryan.sfutilitybridge.gui.GuiTheme;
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
 * 個人功能總控面板（54 格雙色鑲框整合介面）：
 * 集中管理全部個人生存／HUD／便利開關（含雙扇木門、工具防誤改、界伏盒免放置開啟），點擊即時切換並同步寫入資料庫。
 */
public final class PlayerPreferencesMenu extends BaseMenu {

    private static final int[] CARD_SLOTS = {
            10, 11, 12, 13, 14, 15, 16,
            19, 20, 21, 22, 23, 24, 25,
            28, 29, 30, 31, 32, 33, 34
    };

    private final PlayerPreferencesManager prefs;
    private final int page;

    public PlayerPreferencesMenu(SFUtilityBridge plugin, PlayerPreferencesManager prefs, Player viewer) {
        this(plugin, prefs, viewer, 0);
    }

    public PlayerPreferencesMenu(SFUtilityBridge plugin, PlayerPreferencesManager prefs, Player viewer, int page) {
        super(plugin, viewer, "gui.player-preferences-menu", "&8&lSFU 終端 &7| &b&l個人功能總控面板", 54);
        this.prefs = prefs;
        this.page = Math.max(0, page);
    }

    @Override
    protected void setupItems() {
        GuiTheme theme = GuiTheme.readFor(plugin, viewer);
        ItemStack topDiv = theme.createTopDividerPane(Material.CYAN_STAINED_GLASS_PANE);
        ItemStack bezel = theme.createBezelPane();
        ItemStack canvas = theme.createCanvasItem();
        for (int i = 0; i < 54; i++) {
            int row = i / 9;
            int col = i % 9;
            if (row == 0) {
                inventory.setItem(i, topDiv);
            } else if (row == 5 || row == 4 || col == 0 || col == 8) {
                inventory.setItem(i, bezel);
            } else {
                inventory.setItem(i, canvas);
            }
        }

        List<PreferenceKey> keys = prefs.getAvailableKeys();
        int totalPages = Math.max(1, (int) Math.ceil(keys.size() / (double) CARD_SLOTS.length));
        int safePage = Math.min(page, totalPages - 1);
        int start = safePage * CARD_SLOTS.length;
        int end = Math.min(start + CARD_SLOTS.length, keys.size());
        List<PreferenceKey> pageKeys = keys.subList(start, end);

        int enabledCount = 0;
        for (PreferenceKey key : keys) {
            if (prefs.get(viewer, key)) {
                enabledCount++;
            }
        }

        // Slot 4: 頂部總覽徽章（含視覺化進度條與光澤）
        ItemStack header = new ItemStack(Material.COMPARATOR);
        ItemMeta hm = header.getItemMeta();
        if (hm != null) {
            hm.displayName(colorizeItemText(totalPages > 1
                    ? "&b&l⚙ 個人功能總控面板 &7(" + (safePage + 1) + "/" + totalPages + ")"
                    : "&b&l⚙ 個人功能總控面板"));
            hm.lore(List.of(
                    colorizeItemText("&7已開啟：&a" + enabledCount + " &7/ &f" + keys.size() + " &7項個人開關"),
                    colorizeItemText(buildProgressBar(enabledCount, keys.size())),
                    colorizeItemText("&8所有變更皆會自動同步寫入資料庫")
            ));
            hm.setEnchantmentGlintOverride(true);
            hm.addItemFlags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_ENCHANTS);
            header.setItemMeta(hm);
        }
        inventory.setItem(4, header);

        // 3 排（每排 7 格），最後一排未滿 7 格時自動水平置中，維持視覺平衡
        int total = pageKeys.size();
        int fullRows = total / 7;
        int remainder = total % 7;
        int idx = 0;
        for (int r = 0; r < fullRows; r++) {
            for (int c = 0; c < 7; c++) {
                placePreferenceCard(CARD_SLOTS[r * 7 + c], pageKeys.get(idx++));
            }
        }
        if (remainder > 0) {
            int startCol = (7 - remainder) / 2;
            int rowBase = fullRows * 7;
            for (int c = 0; c < remainder; c++) {
                placePreferenceCard(CARD_SLOTS[rowBase + startCol + c], pageKeys.get(idx++));
            }
        }

        // 分頁翻頁按鈕（超出 21 項時自動顯示）
        if (safePage > 0) {
            ItemStack prev = new ItemStack(Material.ARROW);
            ItemMeta pm = prev.getItemMeta();
            if (pm != null) {
                pm.displayName(colorizeItemText("&e◀ 上一頁 &7(" + safePage + "/" + totalPages + ")"));
                prev.setItemMeta(pm);
            }
            inventory.setItem(45, prev);
            slotActions.put(45, "prev-page");
        }
        if (safePage + 1 < totalPages) {
            ItemStack next = new ItemStack(Material.ARROW);
            ItemMeta nm = next.getItemMeta();
            if (nm != null) {
                nm.displayName(colorizeItemText("&e下一頁 ▶ &7(" + (safePage + 2) + "/" + totalPages + ")"));
                next.setItemMeta(nm);
            }
            inventory.setItem(51, next);
            slotActions.put(51, "next-page");
        }

        // 快捷欄防誤丟鎖定入口按鈕（固定置於底部左中 Slot 47）
        var lockMgr = plugin.getSlotLockManager();
        if (lockMgr != null && lockMgr.isFeatureEnabled()) {
            int locked = lockMgr.countLocked(viewer);
            ItemStack lockBtn = new ItemStack(Material.TRIPWIRE_HOOK);
            ItemMeta lm = lockBtn.getItemMeta();
            if (lm != null) {
                lm.displayName(colorizeItemText("&6&l🔒 快捷欄防誤丟鎖定 &7(" + locked + "/10)"));
                lm.lore(List.of(
                        colorizeItemText("&7鎖定常用工具所在的快捷欄 1~9 與副手格位"),
                        colorizeItemText("&7背包內防丟棄、開箱時嚴格鎖死，防誤塞誤丟"),
                        colorizeItemText("&e▸ 點擊開啟鎖格設定介面（或輸入 /sl）")
                ));
                if (locked > 0) {
                    lm.setEnchantmentGlintOverride(true);
                }
                lockBtn.setItemMeta(lm);
            }
            inventory.setItem(47, lockBtn);
            slotActions.put(47, "open-slot-lock");
        }

        // 返回「個人設定」分頁 + 關閉按鈕
        ItemStack back = new ItemStack(Material.ARROW);
        ItemMeta bm = back.getItemMeta();
        if (bm != null) {
            bm.displayName(colorizeItemText("&e◀ 返回個人設定"));
            back.setItemMeta(bm);
        }
        inventory.setItem(49, back);
        slotActions.put(49, "back");

        ItemStack close = new ItemStack(Material.BARRIER);
        ItemMeta cm = close.getItemMeta();
        if (cm != null) {
            cm.displayName(colorizeItemText("&c&l關閉選單"));
            close.setItemMeta(cm);
        }
        inventory.setItem(53, close);
        slotActions.put(53, "close");
    }

    private static String buildProgressBar(int enabledCount, int total) {
        int bars = 12;
        int filled = (total <= 0) ? 0 : Math.round((enabledCount * bars) / (float) total);
        StringBuilder sb = new StringBuilder("&8[&a");
        for (int i = 0; i < bars; i++) {
            if (i == filled) {
                sb.append("&7");
            }
            sb.append('■');
        }
        sb.append("&8]");
        return sb.toString();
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

    @Override
    public void handleClick(InventoryClickEvent event) {
        String action = slotActions.get(event.getRawSlot());
        if (action == null) return;
        if ("prev-page".equals(action)) {
            playClickSound(viewer);
            new PlayerPreferencesMenu(plugin, prefs, viewer, Math.max(0, page - 1)).open();
            return;
        }
        if ("next-page".equals(action)) {
            playClickSound(viewer);
            new PlayerPreferencesMenu(plugin, prefs, viewer, page + 1).open();
            return;
        }
        if ("back".equals(action)) {
            playClickSound(viewer);
            new MainMenu(plugin, viewer, MainMenu.Category.SETTINGS).open();
            return;
        }
        if ("open-slot-lock".equals(action)) {
            playClickSound(viewer);
            var lockMgr = plugin.getSlotLockManager();
            if (lockMgr != null && lockMgr.isFeatureEnabled()) {
                lockMgr.openMenu(viewer);
            }
            return;
        }
        if ("close".equals(action)) {
            playClickSound(viewer);
            viewer.closeInventory();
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
