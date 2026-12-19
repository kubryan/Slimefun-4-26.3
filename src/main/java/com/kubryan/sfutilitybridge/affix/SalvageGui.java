package com.kubryan.sfutilitybridge.affix;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.apotheosis.GemDustCodec;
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
 * SFU 詞綴拆解台 GUI（安全兩段式：點選預覽 → 點確認拆解；自動退回已鑲嵌寶石；內建寶石拆粉與 4 合 1 精華升階）。
 */
public final class SalvageGui extends BaseMenu {

    private static final int PREVIEW_SLOT = 13;
    private static final int CONFIRM_SLOT = 22;
    private static final int UPGRADE_LOW_SLOT = 38;
    private static final int UPGRADE_MID_SLOT = 40;
    private static final int OPEN_REFORGE_SLOT = 45;
    private static final int CLOSE_SLOT = 49;

    private final AffixManager manager;
    private int lockedInventorySlot = -1;

    public SalvageGui(SFUtilityBridge plugin, Player viewer, AffixManager manager) {
        super(plugin, viewer, "gui.affix-salvage", "&6&l✦ SFU 詞綴拆解台", 54);
        this.manager = manager;
    }

    @Override
    protected void setupItems() {
        fillBackground(Material.BLACK_STAINED_GLASS_PANE);

        ItemStack target = resolveLockedItem();
        if (target == null) {
            inventory.setItem(PREVIEW_SLOT, createSimpleItem(
                    Material.STONECUTTER,
                    "&e&l請點擊下方背包中的物品",
                    List.of(
                            "&7支援拆解：",
                            "&f• 任意詞綴裝備 &7→ 對應階級詞綴材料",
                            "&f• 任意詞綴寶石 &7→ 詞綴寶石粉（整組拆解）",
                            "&8▸ 已鑲嵌的寶石會自動安全退回背包",
                            "&8▸ 已鎖定／待修復裝備無法拆解"
                    )
            ));
            inventory.setItem(CONFIRM_SLOT, createSimpleItem(
                    Material.GRAY_DYE,
                    "&7確認拆解（尚未選取物品）",
                    List.of("&8請先點擊下方背包內的詞綴裝或寶石")
            ));
        } else {
            inventory.setItem(PREVIEW_SLOT, target.clone());
            AffixData.SocketedGem gem = manager.getGemCodec().readGem(target);
            if (gem != null) {
                int yield = (plugin.getApotheosisManager() != null)
                        ? GemDustCodec.computeTotalYield(gem.purity(), target.getAmount(), plugin.getApotheosisManager().getConfig())
                        : target.getAmount();
                inventory.setItem(CONFIRM_SLOT, createSimpleItem(
                        Material.LIME_CONCRETE,
                        "&a&l確認拆解寶石（×" + target.getAmount() + "）",
                        List.of(
                                "&7預計產出：&d" + yield + " 份 詞綴寶石粉",
                                "&c⚠ 點擊後將銷毀選取槽位的整組寶石",
                                "",
                                "&e▸ 點擊確認拆解"
                        )
                ));
            } else {
                AffixData data = manager.getCodec().read(target);
                if (data != null) {
                    AffixEssenceTier tier = AffixEssenceTier.forRarity(data.rarity());
                    int yield = manager.getConfig().getSalvageYield(data.rarity());
                    List<String> lore = new ArrayList<>();
                    lore.add("&7裝備品質：" + data.rarity().getColoredName());
                    lore.add("&7預計產出：" + tier.getDisplayName() + " &f×" + yield);
                    if (!data.gems().isEmpty()) {
                        lore.add("&b✔ 自動退回已鑲嵌寶石：&f" + data.gems().size() + " 顆");
                    }
                    var sem = plugin.getSpecialEnchantManager();
                    int specialCount = (sem != null && sem.isFeatureEnabled()) ? sem.getUtil().getEnchants(target).size() : 0;
                    int overCapCount = com.kubryan.sfutilitybridge.enchant.SpecialEnchantUtil.countOverCapVanillaEnchants(target);
                    boolean hasEnchantRisk = specialCount > 0 || overCapCount > 0;
                    if (specialCount > 0) {
                        lore.add("&d⚠ 注意：此裝備帶有 &f" + specialCount + " &d條特殊附魔！");
                    }
                    if (overCapCount > 0) {
                        lore.add("&6⚠ 注意：此裝備帶有 &f" + overCapCount + " &6條超上限原版附魔！");
                    }
                    if (hasEnchantRisk) {
                        lore.add("&e▸ 建議先至「SFU 祛魔機」無損抽出後再拆解");
                    }
                    lore.add("&c⚠ 點擊後將銷毀此裝備");
                    lore.add("");
                    lore.add(hasEnchantRisk ? "&6▸ 仍要拆解請再次點擊確認" : "&e▸ 點擊確認拆解");
                    inventory.setItem(CONFIRM_SLOT, createSimpleItem(
                            hasEnchantRisk ? Material.ORANGE_CONCRETE : Material.LIME_CONCRETE,
                            hasEnchantRisk ? "&6&l確認拆解詞綴裝備（含稀有附魔）" : "&a&l確認拆解詞綴裝備",
                            lore
                    ));
                }
            }
        }

        // 4 合 1 精華升階按鈕
        int lowOwned = manager.getEssenceCodec().countInInventory(viewer, AffixEssenceTier.LOW);
        int midOwned = manager.getEssenceCodec().countInInventory(viewer, AffixEssenceTier.MID);
        int ratio = AffixEssenceTier.UPGRADE_RATIO;

        inventory.setItem(UPGRADE_LOW_SLOT, createSimpleItem(
                AffixEssenceTier.MID.getMaterial(),
                "&9升階：4× 凡品碎屑 → 1× 秘法結晶",
                List.of(
                        "&7目前持有凡品碎屑：" + (lowOwned >= ratio ? "&a" : "&c") + lowOwned + " &7/ " + ratio,
                        lowOwned >= ratio ? "&e▸ 點擊立即合成 1 個秘法結晶" : "&c✖ 材料不足"
                )
        ));
        inventory.setItem(UPGRADE_MID_SLOT, createSimpleItem(
                AffixEssenceTier.HIGH.getMaterial(),
                "&6升階：4× 秘法結晶 → 1× 神話餘燼",
                List.of(
                        "&7目前持有秘法結晶：" + (midOwned >= ratio ? "&a" : "&c") + midOwned + " &7/ " + ratio,
                        midOwned >= ratio ? "&e▸ 點擊立即合成 1 個神話餘燼" : "&c✖ 材料不足"
                )
        ));

        inventory.setItem(OPEN_REFORGE_SLOT, createSimpleItem(
                Material.SMITHING_TABLE,
                "&5前往詞綴重鑄台",
                List.of("&7解鎖目前物品並開啟重鑄台介面")
        ));
        inventory.setItem(CLOSE_SLOT, createSimpleItem(Material.BARRIER, "&c關閉拆解台", List.of("&7解鎖物品並離開")));
    }

    @Override
    public void handleBottomClick(InventoryClickEvent event) {
        int slot = event.getSlot();
        ItemStack clicked = viewer.getInventory().getItem(slot);
        if (clicked == null || clicked.getType().isAir()) {
            return;
        }
        if (manager.getAttributeManager().isInsuredBroken(clicked)) {
            viewer.sendMessage(colorizeItemText("&c[拆解] 此裝備處於「耐久保險・待修復」狀態，無法拆解。"));
            viewer.playSound(viewer.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
            return;
        }
        boolean isGem = manager.getGemCodec().readGem(clicked) != null;
        AffixData data = manager.getCodec().read(clicked);
        if (!isGem && data == null) {
            viewer.sendMessage(colorizeItemText("&c[拆解] 僅支援拆解帶有詞綴的裝備或詞綴寶石。"));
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
        if (slot == OPEN_REFORGE_SLOT) {
            manager.getLockedSlots().unlock(viewer.getUniqueId());
            this.lockedInventorySlot = -1;
            manager.openReforgeTable(viewer);
            return;
        }
        if (slot == UPGRADE_LOW_SLOT) {
            executeUpgrade(AffixEssenceTier.LOW);
            return;
        }
        if (slot == UPGRADE_MID_SLOT) {
            executeUpgrade(AffixEssenceTier.MID);
            return;
        }
        if (slot == CONFIRM_SLOT) {
            executeSalvage();
        }
    }

    @Override
    public void handleClose(InventoryCloseEvent event) {
        manager.getLockedSlots().unlock(viewer.getUniqueId());
        this.lockedInventorySlot = -1;
    }

    private void executeUpgrade(AffixEssenceTier from) {
        String err = manager.upgradeEssence(viewer, from);
        if (err != null) {
            viewer.sendMessage(colorizeItemText("&c[拆解] " + err));
            viewer.playSound(viewer.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
            return;
        }
        viewer.playSound(viewer.getLocation(), Sound.BLOCK_AMETHYST_BLOCK_CHIME, 0.9f, 1.2f);
        viewer.sendMessage(colorizeItemText("&a[拆解] 已將 4× " + from.getDisplayName() + " &a升階為 1× " + from.nextTier().getDisplayName() + "&a！"));
        refresh();
    }

    private void executeSalvage() {
        if (lockedInventorySlot < 0) {
            return;
        }
        String result = manager.performSalvage(viewer, lockedInventorySlot);
        if (result == null) {
            viewer.playSound(viewer.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
            return;
        }
        if (result.startsWith("ERR:")) {
            viewer.sendMessage(colorizeItemText("&c[拆解] " + result.substring(4)));
            viewer.playSound(viewer.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
            return;
        }
        manager.getLockedSlots().unlock(viewer.getUniqueId());
        this.lockedInventorySlot = -1;
        viewer.playSound(viewer.getLocation(), Sound.UI_STONECUTTER_TAKE_RESULT, 0.9f, 1.0f);
        viewer.sendMessage(colorizeItemText("&a[拆解] " + result));
        refresh();
    }

    private ItemStack resolveLockedItem() {
        if (lockedInventorySlot < 0) {
            return null;
        }
        ItemStack stack = viewer.getInventory().getItem(lockedInventorySlot);
        if (stack == null || stack.getType().isAir()) {
            lockedInventorySlot = -1;
            return null;
        }
        return stack;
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
