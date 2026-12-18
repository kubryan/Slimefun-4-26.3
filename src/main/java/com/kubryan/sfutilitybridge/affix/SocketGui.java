package com.kubryan.sfutilitybridge.affix;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;

/**
 * 寶石鑲嵌台 GUI（鏡像鎖格）：
 * <ul>
 *     <li>點擊下方背包中的裝備 → 鎖定並顯示現有寶石槽位（最多 3 槽）。</li>
 *     <li>點擊下方背包中的寶石 → 直接鑲入空槽。</li>
 *     <li>點擊上方已鑲嵌寶石槽 → 花費經驗等級安全拆回背包。</li>
 *     <li>點擊「擴充寶石槽」→ 花費經驗等級＋紫水晶塊為裝備增加 1 格槽位（上限 3 格）。</li>
 * </ul>
 */
public final class SocketGui extends BaseMenu {

    private static final int EQUIP_SLOT = 13;
    private static final int[] GEM_SLOTS = {29, 31, 33};
    private static final int ADD_SOCKET_SLOT = 40;
    private static final int CLOSE_SLOT = 49;

    private final AffixManager manager;
    private int lockedInventorySlot = -1;

    public SocketGui(SFUtilityBridge plugin, Player viewer, AffixManager manager) {
        super(plugin, viewer, "gui.affix-socket", "&b&l◆ SFU 寶石鑲嵌台", 54);
        this.manager = manager;
    }

    @Override
    protected void setupItems() {
        fillBackground(Material.BLACK_STAINED_GLASS_PANE);

        ItemStack target = resolveLockedItem();
        if (target == null) {
            inventory.setItem(EQUIP_SLOT, createSimpleItem(
                    Material.GRINDSTONE,
                    "&e&l請先點擊下方背包中的裝備",
                    List.of(
                            "&71. 點擊目標裝備鎖定於鑲嵌台",
                            "&72. 點擊背包中的寶石即可鑲入空槽",
                            "&73. 點擊上方已鑲嵌槽位可安全拆回寶石"
                    )
            ));
            for (int i = 0; i < 3; i++) {
                inventory.setItem(GEM_SLOTS[i], createSimpleItem(
                        Material.LIGHT_GRAY_STAINED_GLASS_PANE,
                        "&7寶石槽 #" + (i + 1) + "（未選擇裝備）",
                        List.of()
                ));
            }
            inventory.setItem(ADD_SOCKET_SLOT, createSimpleItem(
                    Material.AMETHYST_BLOCK,
                    "&7擴充寶石槽（請先選擇裝備）",
                    List.of()
            ));
        } else {
            inventory.setItem(EQUIP_SLOT, target.clone());
            AffixData data = manager.getCodec().read(target);
            int sockets = data != null ? data.socketCount() : 0;
            List<AffixData.SocketedGem> gems = data != null ? data.gems() : List.of();
            EquipCategory cat = EquipCategory.fromMaterial(target.getType());

            for (int i = 0; i < 3; i++) {
                if (i < gems.size()) {
                    AffixData.SocketedGem g = gems.get(i);
                    AffixType affix = g.type().resolveAffixFor(cat);
                    double val = g.type().computeValue(cat, g.purity(), manager.getConfig().getGlobalMultiplier());
                    int removeCost = manager.getConfig().getSocketRemoveLevelCost();
                    inventory.setItem(GEM_SLOTS[i], createSimpleItem(
                            g.type().getMaterial(),
                            g.purity().getColorCode() + "【" + g.purity().getDisplayName() + "】"
                                    + g.type().getColorCode() + g.type().getDisplayName(),
                            List.of(
                                    "&7目前效果：&f" + affix.formatValueText(val),
                                    "&8&m────────────────────",
                                    "&e▸ 點擊花費 &a" + removeCost + " 級經驗 &e安全拆回背包"
                            )
                    ));
                } else if (i < sockets) {
                    inventory.setItem(GEM_SLOTS[i], createSimpleItem(
                            Material.LIME_STAINED_GLASS_PANE,
                            "&a◇ 空寶石槽 #" + (i + 1),
                            List.of("&7直接點擊下方背包中的詞綴寶石即可鑲入")
                    ));
                } else {
                    inventory.setItem(GEM_SLOTS[i], createSimpleItem(
                            Material.RED_STAINED_GLASS_PANE,
                            "&8✖ 未開啟槽位 #" + (i + 1),
                            List.of("&7請先透過重鑄或下方「擴充寶石槽」開啟")
                    ));
                }
            }

            int addCost = manager.getConfig().getSocketAddLevelCost();
            if (sockets >= 3) {
                inventory.setItem(ADD_SOCKET_SLOT, createSimpleItem(
                        Material.AMETHYST_BLOCK,
                        "&6✔ 已達最大寶石槽上限（3 格）",
                        List.of("&7此裝備已擁有全部 3 格寶石槽")
                ));
            } else {
                inventory.setItem(ADD_SOCKET_SLOT, createSimpleItem(
                        Material.AMETHYST_BLOCK,
                        "&d&l＋ 擴充 1 格寶石槽 &8(" + sockets + "/3)",
                        List.of(
                                "&7消耗：&a" + addCost + " 級經驗 &7＋ &d1 個紫水晶塊",
                                "&e▸ 點擊立即為目標裝備開槽"
                        )
                ));
            }
        }

        inventory.setItem(CLOSE_SLOT, createSimpleItem(Material.BARRIER, "&c關閉寶石鑲嵌台", List.of("&7解鎖裝備並離開")));
    }

    @Override
    public void handleBottomClick(InventoryClickEvent event) {
        int slot = event.getSlot();
        ItemStack clicked = viewer.getInventory().getItem(slot);
        if (clicked == null || clicked.getType().isAir()) {
            return;
        }

        // 若點擊的是寶石，且已鎖定裝備 → 直接鑲嵌
        if (manager.getGemCodec().isGem(clicked)) {
            if (lockedInventorySlot < 0) {
                viewer.sendMessage(colorizeItemText("&e[詞綴] 請先點擊要鑲嵌的裝備，再點擊寶石。"));
                return;
            }
            String err = manager.socketGemFromSlot(viewer, lockedInventorySlot, slot);
            if (err != null) {
                viewer.sendMessage(colorizeItemText("&c[詞綴] " + err));
                viewer.playSound(viewer.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
                return;
            }
            viewer.playSound(viewer.getLocation(), Sound.BLOCK_AMETHYST_BLOCK_CHIME, 1.0f, 1.2f);
            viewer.sendMessage(colorizeItemText("&a[詞綴] 寶石鑲嵌成功！"));
            refresh();
            return;
        }

        // 否則嘗試鎖定裝備
        if (manager.getAttributeManager().isInsuredBroken(clicked)) {
            viewer.sendMessage(colorizeItemText("&c[詞綴] 此裝備處於「耐久保險・待修復」狀態，請先修復後再操作寶石。"));
            viewer.playSound(viewer.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
            return;
        }
        EquipCategory cat = EquipCategory.classify(clicked, manager.getConfig().getSlimefunWhitelist());
        if (cat == null) {
            viewer.sendMessage(colorizeItemText("&c[詞綴] 此物品不支援寶石鑲嵌。"));
            viewer.playSound(viewer.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
            return;
        }
        this.lockedInventorySlot = slot;
        manager.getLockedSlots().lock(viewer.getUniqueId(), slot);
        viewer.playSound(viewer.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 1.2f);
        refresh();
    }

    @Override
    public void handleClick(InventoryClickEvent event) {
        int slot = event.getRawSlot();
        if (slot == CLOSE_SLOT) {
            viewer.closeInventory();
            return;
        }
        if (lockedInventorySlot < 0) {
            return;
        }
        if (slot == ADD_SOCKET_SLOT) {
            String err = manager.addSocketSlot(viewer, lockedInventorySlot);
            if (err != null) {
                viewer.sendMessage(colorizeItemText("&c[詞綴] " + err));
                viewer.playSound(viewer.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
                return;
            }
            viewer.playSound(viewer.getLocation(), Sound.BLOCK_ENCHANTMENT_TABLE_USE, 0.9f, 1.3f);
            viewer.sendMessage(colorizeItemText("&a[詞綴] 已成功擴充 1 格寶石槽！"));
            refresh();
            return;
        }
        for (int i = 0; i < GEM_SLOTS.length; i++) {
            if (slot == GEM_SLOTS[i]) {
                String err = manager.unsocketGem(viewer, lockedInventorySlot, i);
                if (err != null) {
                    viewer.sendMessage(colorizeItemText("&c[詞綴] " + err));
                    viewer.playSound(viewer.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
                    return;
                }
                viewer.playSound(viewer.getLocation(), Sound.BLOCK_GRINDSTONE_USE, 0.8f, 1.2f);
                viewer.sendMessage(colorizeItemText("&a[詞綴] 已安全拆下寶石並放回背包！"));
                refresh();
                return;
            }
        }
    }

    @Override
    public void handleClose(InventoryCloseEvent event) {
        manager.getLockedSlots().unlock(viewer.getUniqueId());
        this.lockedInventorySlot = -1;
    }

    private ItemStack resolveLockedItem() {
        if (lockedInventorySlot < 0) {
            return null;
        }
        ItemStack item = viewer.getInventory().getItem(lockedInventorySlot);
        return (item == null || item.getType().isAir()) ? null : item;
    }

    private void fillBackground(Material mat) {
        ItemStack pane = createSimpleItem(mat, " ", List.of());
        for (int i = 0; i < inventory.getSize(); i++) {
            inventory.setItem(i, pane);
        }
    }

    private void refresh() {
        inventory.clear();
        setupItems();
    }

    private static ItemStack createSimpleItem(Material mat, String name, List<String> loreLines) {
        ItemStack stack = new ItemStack(mat, 1);
        var meta = stack.getItemMeta();
        if (meta != null) {
            meta.displayName(colorizeItemText(name));
            if (loreLines != null && !loreLines.isEmpty()) {
                List<net.kyori.adventure.text.Component> lore = new ArrayList<>(loreLines.size());
                for (String line : loreLines) {
                    lore.add(colorizeItemText(line));
                }
                meta.lore(lore);
            }
            meta.addItemFlags(org.bukkit.inventory.ItemFlag.HIDE_ATTRIBUTES);
            stack.setItemMeta(meta);
        }
        return stack;
    }
}
