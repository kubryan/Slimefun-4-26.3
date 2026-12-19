package com.kubryan.sfutilitybridge.accessory;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.affix.AffixConfig;
import com.kubryan.sfutilitybridge.affix.AffixManager;
import com.kubryan.sfutilitybridge.affix.AffixType;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * 單一飾品子頁 GUI（職責單一，僅顯示單一分類 2～3 格）：
 * <ul>
 *     <li>左鍵下方背包飾品 → 放入對應空位；左鍵上方格位 → 取回背包。</li>
 *     <li>右鍵上方格位 → 即時切換單件「啟用／暫停開關」（不佔背包）。</li>
 *     <li>戰鬥飾品頁上方提供全身 {@code caps} 當前占用／上限總覽。</li>
 *     <li>支援管理員唯讀檢視模式（{@code readOnly = true}）。</li>
 * </ul>
 */
public final class AccessoryPageMenu extends BaseMenu {

    private static final int[] TWO_SLOTS = {12, 14};
    private static final int[] THREE_SLOTS = {11, 13, 15};
    private static final int CAPS_SUMMARY_SLOT = 4;
    private static final int BACK_SLOT = 22;

    private final AccessoryManager manager;
    private final UUID targetOwnerId;
    private final AccessoryPage page;
    private final boolean readOnly;

    public AccessoryPageMenu(
            SFUtilityBridge plugin,
            Player viewer,
            AccessoryManager manager,
            UUID targetOwnerId,
            AccessoryPage page,
            boolean readOnly
    ) {
        super(plugin, viewer, "gui.accessory-page",
                page.getColorCode() + "&l" + page.getDisplayName() + (readOnly ? " &8[唯讀]" : ""), 27);
        this.manager = manager;
        this.targetOwnerId = targetOwnerId;
        this.page = page;
        this.readOnly = readOnly;
    }

    private int[] guiSlots() {
        return page.slotCount() == 2 ? TWO_SLOTS : THREE_SLOTS;
    }

    @Override
    protected void setupItems() {
        ItemStack bg = makeItem(Material.BLACK_STAINED_GLASS_PANE, " ", List.of());
        for (int i = 0; i < inventory.getSize(); i++) {
            inventory.setItem(i, bg);
        }

        // 戰鬥飾品頁顯示全身 caps 總覽
        if (page == AccessoryPage.COMBAT) {
            inventory.setItem(CAPS_SUMMARY_SLOT, buildCapsOverviewItem());
        }

        AccessoryProfile profile = manager.getRepository().getOrLoad(targetOwnerId);
        int[] slots = guiSlots();
        for (int i = 0; i < page.slotCount(); i++) {
            AccessorySlotType slotType = page.slotTypeAt(i);
            ItemStack equipped = profile.getItem(page, i);
            boolean enabled = profile.isSlotEnabled(page, i);

            if (equipped == null || equipped.getType().isAir()) {
                inventory.setItem(slots[i], makeItem(
                        Material.LIGHT_GRAY_STAINED_GLASS_PANE,
                        "&7◇ 空槽位：" + slotType.getLabel(),
                        List.of(
                                readOnly ? "&8（管理員唯讀檢視）" : "&e▸ 左鍵點擊下方背包中的「" + slotType.getLabel() + "」即可裝入"
                        )
                ));
            } else {
                ItemStack display = equipped.clone();
                var meta = display.getItemMeta();
                if (meta != null) {
                    List<Component> lore = meta.lore() != null ? new ArrayList<>(meta.lore()) : new ArrayList<>();
                    lore.add(colorizeItemText("&8&m────────────────────"));
                    lore.add(colorizeItemText("&7狀態：" + (enabled ? "&a✔ 啟用中" : "&c⏸ 已暫停")));
                    if (!readOnly) {
                        lore.add(colorizeItemText("&e▸ 左鍵取回背包 &8| &b右鍵切換啟用／暫停"));
                    }
                    meta.lore(lore);
                    display.setItemMeta(meta);
                }
                inventory.setItem(slots[i], display);
            }
        }

        inventory.setItem(BACK_SLOT, makeItem(
                Material.ARROW,
                readOnly ? "&c關閉檢視" : "&e← 返回飾品分類選單",
                List.of()
        ));
    }

    private ItemStack buildCapsOverviewItem() {
        List<String> lore = new ArrayList<>();
        AffixManager affixMgr = plugin.getAffixManager();
        if (affixMgr == null) {
            lore.add("&8詞綴系統未啟用");
        } else {
            AffixConfig cfg = affixMgr.getConfig();
            Player targetOnline = plugin.getServer().getPlayer(targetOwnerId);
            Map<AffixType, Double> active = (targetOnline != null)
                    ? affixMgr.getCombatListener().collectActiveBonuses(targetOnline)
                    : Map.of();
            AffixType[] tracked = {
                    AffixType.VITALITY, AffixType.TOUGH_SKIN, AffixType.STRIDE,
                    AffixType.CRIT_CHANCE, AffixType.EXP_HUNTER
            };
            lore.add("&7全身裝備＋戰鬥飾品當前總量／上限：");
            for (AffixType t : tracked) {
                double cur = active.getOrDefault(t, 0.0);
                double cap = cfg.getCap(t.getCapKey(), 0.0);
                String unit = t.isPercentage() ? "%" : "";
                lore.add("&7• " + t.getDisplayName() + "：&f"
                        + String.format(Locale.ROOT, "%.1f", cur) + unit
                        + " &8/ &e" + String.format(Locale.ROOT, "%.1f", cap) + unit);
            }
        }
        return makeItem(Material.BOOK, "&6&l📊 全身詞綴 caps 總覽", lore);
    }

    @Override
    public void handleBottomClick(InventoryClickEvent event) {
        if (readOnly) {
            return;
        }
        if (manager.getEffectEngine().isBlockedFromAccessoryUi(viewer, true)) {
            viewer.closeInventory();
            return;
        }
        int invSlot = event.getSlot();
        ItemStack clicked = viewer.getInventory().getItem(invSlot);
        if (clicked == null || clicked.getType().isAir()) {
            return;
        }
        String err = manager.equipFromInventory(viewer, page, invSlot);
        if (err != null) {
            viewer.sendMessage(colorizeItemText("&c[飾品] " + err));
            viewer.playSound(viewer.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
            return;
        }
        viewer.playSound(viewer.getLocation(), Sound.ITEM_ARMOR_EQUIP_DIAMOND, 0.8f, 1.2f);
        refresh();
    }

    @Override
    public void handleClick(InventoryClickEvent event) {
        int raw = event.getRawSlot();
        if (raw == BACK_SLOT) {
            if (readOnly) {
                viewer.closeInventory();
            } else {
                manager.releaseOpenLock(viewer.getUniqueId());
                new AccessoryHubMenu(plugin, viewer, manager).open();
            }
            return;
        }
        if (readOnly) {
            return;
        }
        if (manager.getEffectEngine().isBlockedFromAccessoryUi(viewer, true)) {
            viewer.closeInventory();
            return;
        }
        int[] slots = guiSlots();
        for (int i = 0; i < slots.length; i++) {
            if (raw == slots[i]) {
                if (event.getClick() == ClickType.RIGHT || event.getClick() == ClickType.SHIFT_RIGHT) {
                    boolean next = manager.toggleSlot(viewer, page, i);
                    viewer.playSound(viewer.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, next ? 1.3f : 0.8f);
                    viewer.sendMessage(colorizeItemText(
                            next ? "&a[飾品] 已啟用該格飾品效果。" : "&7[飾品] 已暫停該格飾品效果（保留於飾品欄）。"
                    ));
                } else {
                    String err = manager.unequipToInventory(viewer, page, i);
                    if (err != null) {
                        viewer.sendMessage(colorizeItemText("&c[飾品] " + err));
                    } else {
                        viewer.playSound(viewer.getLocation(), Sound.ITEM_ARMOR_EQUIP_GENERIC, 0.8f, 1.0f);
                    }
                }
                refresh();
                return;
            }
        }
    }

    @Override
    public void handleClose(InventoryCloseEvent event) {
        manager.releaseOpenLock(viewer.getUniqueId());
    }

    private void refresh() {
        inventory.clear();
        setupItems();
    }

    private static ItemStack makeItem(Material mat, String name, List<String> loreLines) {
        ItemStack s = new ItemStack(mat, 1);
        var meta = s.getItemMeta();
        if (meta != null) {
            meta.displayName(colorizeItemText(name));
            if (!loreLines.isEmpty()) {
                List<Component> comps = new ArrayList<>(loreLines.size());
                for (String line : loreLines) comps.add(colorizeItemText(line));
                meta.lore(comps);
            }
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
            s.setItemMeta(meta);
        }
        return s;
    }
}
