package com.kubryan.sfutilitybridge.slotlock;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import com.kubryan.sfutilitybridge.gui.GuiTheme;
import com.kubryan.sfutilitybridge.gui.MainMenu;
import com.kubryan.sfutilitybridge.preferences.PlayerPreferencesMenu;
import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.List;

/**
 * 快捷欄／副手防誤丟鎖定 Java 27 格設定介面：
 * <ul>
 *     <li>第一排（0..8）：即時預覽玩家快捷欄 1~9 物品，左鍵單點即可切換鎖定。</li>
 *     <li>第二排（9..17）：對應 1~9 格鎖定開關按鈕（綠鉤／灰染料）。</li>
 *     <li>第三排（18..26）：返回個人總控、副手（F）預覽與鎖定切換、規則總覽、全部解鎖與關閉。</li>
 * </ul>
 */
public final class SlotLockMenu extends BaseMenu {

    private final SlotLockManager manager;

    public SlotLockMenu(SFUtilityBridge plugin, SlotLockManager manager, Player viewer) {
        super(plugin, viewer, "gui.slot-lock-menu", "&8&lSFU 終端 &7| &6&l🔒 快捷欄防誤丟鎖定", 27);
        this.manager = manager;
    }

    @Override
    protected void setupItems() {
        GuiTheme theme = GuiTheme.readFor(plugin, viewer);
        ItemStack bezel = theme.createBezelPane();
        for (int i = 18; i < 27; i++) {
            inventory.setItem(i, bezel);
        }

        int mask = manager.getMask(viewer);
        int lockedCount = SlotLockLogic.countLocked(mask);

        // 第一排 (0..8) 快捷欄物品鏡像 + 第二排 (9..17) 鎖定開關
        for (int i = 0; i < SlotLockLogic.HOTBAR_SLOTS; i++) {
            boolean locked = SlotLockLogic.isBitLocked(mask, i);
            ItemStack held = viewer.getInventory().getItem(i);
            inventory.setItem(i, buildPreviewItem(held, "快捷欄 #" + (i + 1), locked));
            slotActions.put(i, "toggle:" + i);

            inventory.setItem(9 + i, buildToggleButton("快捷欄 #" + (i + 1), locked));
            slotActions.put(9 + i, "toggle:" + i);
        }

        // 第三排控制列
        ItemStack back = new ItemStack(Material.ARROW);
        ItemMeta backMeta = back.getItemMeta();
        if (backMeta != null) {
            backMeta.displayName(colorizeItemText("&e◀ 返回個人設定"));
            back.setItemMeta(backMeta);
        }
        inventory.setItem(18, back);
        slotActions.put(18, "back");

        boolean offhandLocked = SlotLockLogic.isBitLocked(mask, SlotLockLogic.OFFHAND_BIT);
        ItemStack offhandItem = viewer.getInventory().getItemInOffHand();
        inventory.setItem(20, buildPreviewItem(offhandItem, "副手 (F)", offhandLocked));
        slotActions.put(20, "toggle:" + SlotLockLogic.OFFHAND_BIT);

        inventory.setItem(21, buildToggleButton("副手 (F)", offhandLocked));
        slotActions.put(21, "toggle:" + SlotLockLogic.OFFHAND_BIT);

        ItemStack info = new ItemStack(Material.BOOK);
        ItemMeta infoMeta = info.getItemMeta();
        if (infoMeta != null) {
            infoMeta.displayName(colorizeItemText("&6&l🔒 鎖格保護總覽 &7(" + lockedCount + " / 10)"));
            infoMeta.lore(List.of(
                    colorizeItemText("&7• 自身背包（E 鍵）：允許自由整理換位，僅阻擋丟棄（Q／拖出窗外）"),
                    colorizeItemText("&7• 開啟外部容器（箱子／機器／交易）：嚴格鎖死，防誤塞誤丟"),
                    colorizeItemText("&7• 快捷指令：&e/sl hand &7鎖定手持格、&e/sl <1-9|offhand|clear>"),
                    colorizeItemText("&8※ 鎖格僅防誤丟誤塞，不會作為死亡防噴保護")
            ));
            infoMeta.setEnchantmentGlintOverride(lockedCount > 0);
            info.setItemMeta(infoMeta);
        }
        inventory.setItem(22, info);

        ItemStack clearBtn = new ItemStack(lockedCount > 0 ? Material.MILK_BUCKET : Material.GRAY_STAINED_GLASS_PANE);
        ItemMeta clearMeta = clearBtn.getItemMeta();
        if (clearMeta != null) {
            clearMeta.displayName(colorizeItemText(lockedCount > 0
                    ? "&c&l全部解鎖 &7(" + lockedCount + " 格)"
                    : "&7目前無任何鎖定格位"));
            clearMeta.lore(List.of(
                    colorizeItemText(lockedCount > 0
                            ? "&e▸ 點擊一鍵解除所有快捷欄與副手鎖定"
                            : "&8點擊上方格位即可鎖定常用工具")
            ));
            clearBtn.setItemMeta(clearMeta);
        }
        inventory.setItem(24, clearBtn);
        if (lockedCount > 0) {
            slotActions.put(24, "clear");
        }

        ItemStack close = new ItemStack(Material.BARRIER);
        ItemMeta closeMeta = close.getItemMeta();
        if (closeMeta != null) {
            closeMeta.displayName(colorizeItemText("&c&l關閉選單"));
            close.setItemMeta(closeMeta);
        }
        inventory.setItem(26, close);
        slotActions.put(26, "close");
    }

    private ItemStack buildPreviewItem(ItemStack source, String slotLabel, boolean locked) {
        ItemStack display;
        if (source != null && source.getType() != Material.AIR && source.getAmount() > 0) {
            display = source.clone();
            display.setAmount(Math.min(source.getAmount(), display.getMaxStackSize()));
        } else {
            display = new ItemStack(Material.LIGHT_GRAY_STAINED_GLASS_PANE);
        }
        ItemMeta meta = display.getItemMeta();
        if (meta != null) {
            if (source == null || source.getType() == Material.AIR) {
                meta.displayName(colorizeItemText("&7" + slotLabel + " &8（空）"));
            }
            List<Component> lore = meta.hasLore() && meta.lore() != null
                    ? new ArrayList<>(meta.lore())
                    : new ArrayList<>();
            if (!lore.isEmpty()) {
                lore.add(Component.empty());
            }
            lore.add(colorizeItemText("&7格位：&f" + slotLabel));
            lore.add(colorizeItemText("&7鎖定狀態：" + (locked ? "&a&l🔒 已鎖定" : "&7🔓 未鎖定")));
            lore.add(colorizeItemText("&e▸ 點擊切換鎖定"));
            meta.lore(lore);
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
            if (locked) {
                meta.setEnchantmentGlintOverride(true);
            }
            display.setItemMeta(meta);
        }
        return display;
    }

    private ItemStack buildToggleButton(String slotLabel, boolean locked) {
        ItemStack btn = new ItemStack(locked ? Material.TRIPWIRE_HOOK : Material.GRAY_DYE);
        ItemMeta meta = btn.getItemMeta();
        if (meta != null) {
            meta.displayName(colorizeItemText((locked ? "&a&l🔒 已鎖定：" : "&7🔓 未鎖定：") + slotLabel));
            meta.lore(List.of(
                    colorizeItemText(locked
                            ? "&7防止誤按 Q 丟棄與開箱誤轉移"
                            : "&8目前未受保護，可自由丟棄與轉移"),
                    colorizeItemText("&e▸ 點擊切換狀態")
            ));
            if (locked) {
                meta.setEnchantmentGlintOverride(true);
            }
            btn.setItemMeta(meta);
        }
        return btn;
    }

    @Override
    public void handleClick(InventoryClickEvent event) {
        // 僅接受一般點擊，濾除丟棄／數字鍵／副手鍵以杜絕複製與誤操作
        ClickType click = event.getClick();
        if (click == ClickType.DROP || click == ClickType.CONTROL_DROP
                || click == ClickType.NUMBER_KEY || click == ClickType.SWAP_OFFHAND) {
            return;
        }
        String action = slotActions.get(event.getRawSlot());
        if (action == null) {
            return;
        }
        if ("close".equals(action)) {
            playClickSound(viewer);
            viewer.closeInventory();
            return;
        }
        if ("back".equals(action)) {
            playClickSound(viewer);
            var prefs = plugin.getPlayerPreferencesManager();
            if (prefs != null) {
                new PlayerPreferencesMenu(plugin, prefs, viewer).open();
            } else {
                new MainMenu(plugin, viewer, MainMenu.Category.SETTINGS).open();
            }
            return;
        }
        if ("clear".equals(action)) {
            int cleared = manager.clearAll(viewer);
            playToggleSound(viewer, false);
            viewer.sendActionBar(colorizeItemText("&e已解除全部 " + cleared + " 個格位的防誤丟鎖定。"));
            refresh();
            return;
        }
        if (action.startsWith("toggle:")) {
            try {
                int bit = Integer.parseInt(action.substring(7));
                boolean nowLocked = manager.toggleBit(viewer, bit);
                playToggleSound(viewer, nowLocked);
                viewer.sendActionBar(colorizeItemText(
                        (nowLocked ? "&a🔒 已鎖定 " : "&e🔓 已解鎖 ") + "&f" + SlotLockLogic.formatBitLabel(bit)));
                refresh();
            } catch (NumberFormatException ignored) {
            }
        }
    }

    private void refresh() {
        inventory.clear();
        slotActions.clear();
        setupItems();
    }
}
