package com.kubryan.sfutilitybridge.fishing;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import io.github.thebusybiscuit.slimefun4.api.items.SlimefunItem;
import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;

/**
 * 釣魚工作台 GUI：
 * <ul>
 *     <li>手持自訂釣竿（T1～T5）開啟後，可一鍵升階至下一階（保留全部附魔與已安裝模組）。</li>
 *     <li>點擊背包中的釣竿模組可直接安裝（槽位階梯 1→1→2→2→3）；點擊上方已裝模組槽可安全拆回。</li>
 * </ul>
 */
public final class FishingWorkbenchGui extends BaseMenu {

    private static final int ROD_SLOT = 13;
    private static final int UPGRADE_SLOT = 22;
    private static final int[] MODULE_SLOTS = {29, 31, 33};
    private static final int CLOSE_SLOT = 49;

    public FishingWorkbenchGui(SFUtilityBridge plugin, Player viewer) {
        super(plugin, viewer, "gui.fishing-workbench", "&8&lSFU 終端 &7| &3&l釣魚工作台", 54);
    }

    @Override
    public void open() {
        var bedrock = plugin.getBedrockFormManager();
        if (bedrock != null && bedrock.isAvailableFor(viewer) && bedrock.openFishingWorkbenchForm(viewer)) {
            return;
        }
        super.open();
    }

    @Override
    protected void setupItems() {
        ItemStack bg = makeItem(Material.BLACK_STAINED_GLASS_PANE, " ", List.of());
        for (int i = 0; i < inventory.getSize(); i++) {
            inventory.setItem(i, bg);
        }

        ItemStack rod = viewer.getInventory().getItemInMainHand();
        int tier = FishingRodModule.readRodTier(plugin, rod);
        if (tier <= 0) {
            inventory.setItem(ROD_SLOT, makeItem(
                    Material.FISHING_ROD,
                    "&e&l請手持 SFU 生態釣竿（T1～T5）",
                    List.of(
                            "&7請先於 Slimefun 指南「生態釣魚工坊」合成 T1 生態釣竿",
                            "&7手持釣竿右鍵本工作台即可升階並安裝模組"
                    )
            ));
            inventory.setItem(UPGRADE_SLOT, makeItem(Material.GRAY_DYE, "&7升階釣竿（未手持生態釣竿）", List.of()));
            for (int s : MODULE_SLOTS) {
                inventory.setItem(s, makeItem(Material.LIGHT_GRAY_STAINED_GLASS_PANE, "&7模組槽（未偵測釣竿）", List.of()));
            }
        } else {
            inventory.setItem(ROD_SLOT, rod.clone());
            int maxSlots = FishingRodModule.slotsForRodTier(tier);
            List<FishingRodModule> installed = FishingRodModule.readRodModules(plugin, rod);

            if (tier >= 5) {
                inventory.setItem(UPGRADE_SLOT, makeItem(
                        Material.NETHER_STAR,
                        "&6&l✔ 已達最高階（T5 傳說生態釣竿）",
                        List.of("&7槽位已達最高上限：3 格", "&7所有模組與附魔皆已完整保留")
                ));
            } else {
                int nextTier = tier + 1;
                int scaleCost = nextTier * 4;
                int oilCost = nextTier * 2;
                int lvlCost = nextTier * 5;
                inventory.setItem(UPGRADE_SLOT, makeItem(
                        Material.ANVIL,
                        "&b&l⬆ 升階至 T" + nextTier + " 生態釣竿",
                        List.of(
                                "&7升階後槽位：&f" + FishingRodModule.slotsForRodTier(nextTier) + " 格（保留所有附魔與模組）",
                                "&7消耗：&f魚鱗 x" + scaleCost + " &7＋ &e精煉魚油 x" + oilCost + " &7＋ &a" + lvlCost + " 級經驗",
                                "&e▸ 點擊立即升階"
                        )
                ));
            }

            for (int i = 0; i < 3; i++) {
                if (i < installed.size()) {
                    FishingRodModule m = installed.get(i);
                    inventory.setItem(MODULE_SLOTS[i], makeItem(
                            Material.PRISMARINE_CRYSTALS,
                            "&b&l" + m.getDisplayName(),
                            List.of("&7" + m.getDescription(), "", "&e▸ 點擊安全拆回背包")
                    ));
                } else if (i < maxSlots) {
                    inventory.setItem(MODULE_SLOTS[i], makeItem(
                            Material.LIME_STAINED_GLASS_PANE,
                            "&a◇ 空模組槽 #" + (i + 1),
                            List.of("&7點擊下方背包內的釣竿模組即可安裝")
                    ));
                } else {
                    inventory.setItem(MODULE_SLOTS[i], makeItem(
                            Material.RED_STAINED_GLASS_PANE,
                            "&8✖ 鎖定槽位 #" + (i + 1),
                            List.of("&7請先將釣竿升階以解鎖更多槽位（1→1→2→2→3）")
                    ));
                }
            }
        }

        inventory.setItem(CLOSE_SLOT, makeItem(Material.BARRIER, "&c關閉工作台", List.of()));
    }

    @Override
    public void handleBottomClick(InventoryClickEvent event) {
        ItemStack rod = viewer.getInventory().getItemInMainHand();
        int tier = FishingRodModule.readRodTier(plugin, rod);
        if (tier <= 0) {
            return;
        }
        int clickedSlot = event.getSlot();
        ItemStack clicked = viewer.getInventory().getItem(clickedSlot);
        if (clicked == null || clicked.getType().isAir()) {
            return;
        }
        SlimefunItem sf = SlimefunItem.getByItem(clicked);
        if (sf == null || !sf.getId().startsWith("SFU_ROD_MODULE_")) {
            return;
        }
        String modName = sf.getId().substring("SFU_ROD_MODULE_".length());
        FishingRodModule mod = FishingRodModule.fromId(modName);
        if (mod == null) {
            return;
        }

        List<FishingRodModule> installed = FishingRodModule.readRodModules(plugin, rod);
        int maxSlots = FishingRodModule.slotsForRodTier(tier);
        if (installed.size() >= maxSlots) {
            viewer.sendMessage(colorizeItemText("&c[釣魚] 釣竿模組槽已滿（目前 " + maxSlots + " 格）。"));
            return;
        }
        if (installed.contains(mod)) {
            viewer.sendMessage(colorizeItemText("&e[釣魚] 此釣竿已安裝相同的「" + mod.getDisplayName() + "」。"));
            return;
        }

        // 扣除 1 個模組並寫入釣竿
        if (clicked.getAmount() <= 1) {
            viewer.getInventory().setItem(clickedSlot, null);
        } else {
            clicked.setAmount(clicked.getAmount() - 1);
            viewer.getInventory().setItem(clickedSlot, clicked);
        }
        installed.add(mod);
        FishingRodModule.writeRodData(plugin, rod, tier, installed);
        FishingSlimefunRegistry.refreshRodLoreAndName(plugin, rod, tier, installed);
        viewer.getInventory().setItemInMainHand(rod);
        viewer.playSound(viewer.getLocation(), Sound.BLOCK_AMETHYST_BLOCK_CHIME, 0.9f, 1.3f);
        viewer.sendMessage(colorizeItemText("&a[釣魚] 已安裝模組：" + mod.getDisplayName() + "！"));
        refresh();
    }

    @Override
    public void handleClick(InventoryClickEvent event) {
        int raw = event.getRawSlot();
        if (raw == CLOSE_SLOT) {
            viewer.closeInventory();
            return;
        }
        ItemStack rod = viewer.getInventory().getItemInMainHand();
        int tier = FishingRodModule.readRodTier(plugin, rod);
        if (tier <= 0) {
            return;
        }
        if (raw == UPGRADE_SLOT && tier < 5) {
            attemptUpgradeRod(rod, tier);
            return;
        }
        for (int i = 0; i < MODULE_SLOTS.length; i++) {
            if (raw == MODULE_SLOTS[i]) {
                removeModuleAt(rod, tier, i);
                return;
            }
        }
    }

    private void attemptUpgradeRod(ItemStack rod, int currentTier) {
        int nextTier = currentTier + 1;
        int scaleCost = nextTier * 4;
        int oilCost = nextTier * 2;
        int lvlCost = nextTier * 5;

        if (viewer.getLevel() < lvlCost) {
            viewer.sendMessage(colorizeItemText("&c[釣魚] 經驗等級不足（需要 " + lvlCost + " 級）。"));
            return;
        }
        if (countSfItem(viewer, FishingSlimefunRegistry.FISH_SCALES_ID) < scaleCost) {
            viewer.sendMessage(colorizeItemText("&c[釣魚] 魚鱗數量不足（需要 " + scaleCost + " 個）。"));
            return;
        }
        if (countSfItem(viewer, FishingSlimefunRegistry.FISH_OIL_ID) < oilCost) {
            viewer.sendMessage(colorizeItemText("&c[釣魚] 精煉魚油數量不足（需要 " + oilCost + " 個）。"));
            return;
        }

        consumeSfItem(viewer, FishingSlimefunRegistry.FISH_SCALES_ID, scaleCost);
        consumeSfItem(viewer, FishingSlimefunRegistry.FISH_OIL_ID, oilCost);
        viewer.setLevel(Math.max(0, viewer.getLevel() - lvlCost));

        List<FishingRodModule> modules = FishingRodModule.readRodModules(plugin, rod);
        FishingRodModule.writeRodData(plugin, rod, nextTier, modules);
        FishingSlimefunRegistry.refreshRodLoreAndName(plugin, rod, nextTier, modules);
        viewer.getInventory().setItemInMainHand(rod);
        viewer.playSound(viewer.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.8f, 1.2f);
        viewer.sendMessage(colorizeItemText("&a[釣魚] 釣竿已成功升階至 T" + nextTier + "（保留所有附魔與模組）！"));
        refresh();
    }

    private void removeModuleAt(ItemStack rod, int tier, int index) {
        List<FishingRodModule> installed = FishingRodModule.readRodModules(plugin, rod);
        if (index < 0 || index >= installed.size()) {
            return;
        }
        FishingRodModule removed = installed.remove(index);
        FishingRodModule.writeRodData(plugin, rod, tier, installed);
        FishingSlimefunRegistry.refreshRodLoreAndName(plugin, rod, tier, installed);
        viewer.getInventory().setItemInMainHand(rod);

        SlimefunItem modItem = SlimefunItem.getById(removed.slimefunId());
        if (modItem != null) {
            var overflow = viewer.getInventory().addItem(modItem.getItem().clone());
            for (ItemStack extra : overflow.values()) {
                viewer.getWorld().dropItemNaturally(viewer.getLocation(), extra);
            }
        }
        viewer.playSound(viewer.getLocation(), Sound.BLOCK_GRINDSTONE_USE, 0.8f, 1.2f);
        viewer.sendMessage(colorizeItemText("&a[釣魚] 已拆下模組：" + removed.getDisplayName() + "。"));
        refresh();
    }

    private static int countSfItem(Player player, String sfId) {
        int total = 0;
        for (ItemStack s : player.getInventory().getStorageContents()) {
            if (s != null && !s.getType().isAir()) {
                SlimefunItem sf = SlimefunItem.getByItem(s);
                if (sf != null && sfId.equals(sf.getId())) {
                    total += s.getAmount();
                }
            }
        }
        return total;
    }

    private static void consumeSfItem(Player player, String sfId, int amount) {
        int remaining = amount;
        ItemStack[] contents = player.getInventory().getStorageContents();
        for (int i = 0; i < contents.length && remaining > 0; i++) {
            ItemStack s = contents[i];
            if (s == null || s.getType().isAir()) continue;
            SlimefunItem sf = SlimefunItem.getByItem(s);
            if (sf == null || !sfId.equals(sf.getId())) continue;
            int take = Math.min(remaining, s.getAmount());
            remaining -= take;
            if (s.getAmount() <= take) contents[i] = null;
            else s.setAmount(s.getAmount() - take);
        }
        player.getInventory().setStorageContents(contents);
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
