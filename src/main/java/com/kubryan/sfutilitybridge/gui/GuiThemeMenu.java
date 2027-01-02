package com.kubryan.sfutilitybridge.gui;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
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
 * 個人選單外觀主題選擇器（27 格即時預覽介面）：
 * 點擊任一主題立即儲存至玩家 PDC 並原地重繪，當場預覽邊框、分隔線與畫布效果。
 */
public final class GuiThemeMenu extends BaseMenu {

    private static final int[] THEME_SLOTS = {11, 12, 13, 14, 15};

    public GuiThemeMenu(SFUtilityBridge plugin, Player viewer) {
        super(plugin, viewer, "gui.gui-theme-menu", GuiTitleFormatter.format("&d&l選單外觀主題"), 27);
    }

    @Override
    protected void setupItems() {
        GuiTheme active = GuiTheme.readFor(plugin, viewer);
        ItemStack topDiv = active.createTopDividerPane(Material.MAGENTA_STAINED_GLASS_PANE);
        ItemStack bezel = active.createBezelPane();
        ItemStack canvas = active.createCanvasItem();

        // Row 0: 頂部主題分隔條 + 說明徽章
        for (int i = 0; i < 9; i++) {
            inventory.setItem(i, topDiv);
        }
        inventory.setItem(4, buildIcon(
                active.icon(),
                "&d&l✦ 目前主題：" + active.displayName(),
                List.of(
                        "&7" + active.description(),
                        "&8套用範圍：主選單、便利指南、個人總控、畫作切換、漏斗過濾與計數器"
                ),
                true
        ));

        // Row 1: 左右邊框 + 5 套置中主題卡片
        inventory.setItem(9, bezel);
        inventory.setItem(17, bezel);
        for (int i = 10; i <= 16; i++) {
            inventory.setItem(i, canvas);
        }

        GuiTheme[] themes = GuiTheme.values();
        for (int i = 0; i < themes.length && i < THEME_SLOTS.length; i++) {
            GuiTheme t = themes[i];
            boolean selected = (t == active);
            List<String> lore = new ArrayList<>();
            lore.add("&7" + t.description());
            lore.add("");
            lore.add(selected ? "&a✔ 目前使用中" : "&e▸ 點擊立即套用並預覽");

            inventory.setItem(THEME_SLOTS[i], buildIcon(
                    t.icon(),
                    (selected ? "&a&l★ " : "") + t.displayName(),
                    lore,
                    selected
            ));
            slotActions.put(THEME_SLOTS[i], "theme:" + t.id());
        }

        // Row 2: 底部邊框 + 返回 + 關閉
        for (int i = 18; i < 27; i++) {
            inventory.setItem(i, bezel);
        }
        inventory.setItem(22, buildIcon(
                Material.ARROW,
                "&e◀ 返回生活與裝潢",
                List.of("&7回到 SFUtilityBridge 主選單「生活與裝潢」"),
                false
        ));
        slotActions.put(22, "back");

        inventory.setItem(26, buildIcon(
                Material.BARRIER,
                "&c&l關閉選單",
                List.of(),
                false
        ));
        slotActions.put(26, "close");
    }

    @Override
    public void handleClick(InventoryClickEvent event) {
        String action = slotActions.get(event.getRawSlot());
        if (action == null) {
            return;
        }
        if ("back".equals(action)) {
            playClickSound(viewer);
            new MainMenu(plugin, viewer, MainMenu.Category.LIFESTYLE).open();
            return;
        }
        if ("close".equals(action)) {
            playClickSound(viewer);
            viewer.closeInventory();
            return;
        }
        if (action.startsWith("theme:")) {
            GuiTheme chosen = GuiTheme.fromId(action.substring(6));
            GuiTheme.saveFor(plugin, viewer, chosen);
            playToggleSound(viewer, true);
            viewer.sendActionBar(colorizeItemText("&d[選單主題] &7已套用外觀：" + chosen.displayName()));
            inventory.clear();
            slotActions.clear();
            setupItems();
        }
    }

    private static ItemStack buildIcon(Material mat, String name, List<String> loreLines, boolean glint) {
        ItemStack item = new ItemStack(mat);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.displayName(colorizeItemText(name));
            if (loreLines != null && !loreLines.isEmpty()) {
                List<Component> lore = new ArrayList<>(loreLines.size());
                for (String line : loreLines) {
                    lore.add(colorizeItemText(line));
                }
                meta.lore(lore);
            }
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_ENCHANTS);
            if (glint) {
                meta.setEnchantmentGlintOverride(true);
            }
            item.setItemMeta(meta);
        }
        return item;
    }
}
