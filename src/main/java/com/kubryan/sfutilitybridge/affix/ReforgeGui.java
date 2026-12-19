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
 * 詞綴重鑄台 GUI（Apotheosis 風格 3 選 1 決定性預覽 + 鏡像鎖格，絕不吃裝）。
 * 玩家點擊下方背包內可詞綴裝備鎖定後，上方顯示 1x / 2x / 3x 三檔預覽結果與消耗，點擊確認即可重鑄。
 */
public final class ReforgeGui extends BaseMenu {

    private static final int PREVIEW_SLOT = 13;
    private static final int[] OPTION_SLOTS = {29, 31, 33};
    private static final int OPEN_SALVAGE_SLOT = 45;
    private static final int CLOSE_SLOT = 49;

    private final AffixManager manager;
    private int lockedInventorySlot = -1;

    public ReforgeGui(SFUtilityBridge plugin, Player viewer, AffixManager manager) {
        super(plugin, viewer, "gui.affix-reforge", "&5&l✦ SFU 詞綴重鑄台", 54);
        this.manager = manager;
    }

    @Override
    protected void setupItems() {
        fillBackground(Material.BLACK_STAINED_GLASS_PANE);

        ItemStack target = resolveLockedItem();
        if (target == null) {
            inventory.setItem(PREVIEW_SLOT, createSimpleItem(
                    Material.ANVIL,
                    "&e&l請點擊下方背包中的裝備",
                    List.of(
                            "&7支援原版武器、護甲、工具、盾牌",
                            "&7以及白名單中的 Slimefun 裝備",
                            "&8▸ 裝備全程鎖定於原背包槽位，斷線不遺失",
                            "&8▸ 寶石粉取得：寶石丟地以鐵砧砸碎，或至 /acc 分解重複寶物"
                    )
            ));
            for (int i = 0; i < 3; i++) {
                inventory.setItem(OPTION_SLOTS[i], createSimpleItem(
                        Material.GRAY_DYE,
                        "&7檔位 " + (i + 1) + "（尚未選擇裝備）",
                        List.of("&8請先點擊下方背包內的目標裝備")
                ));
            }
        } else {
            inventory.setItem(PREVIEW_SLOT, target.clone());
            EquipCategory cat = EquipCategory.classify(target, manager.getConfig().getSlimefunWhitelist());
            int worldTier = resolveWorldTier();
            long baseSeed = manager.getSeedStore().getOrCreateSeed(viewer.getUniqueId());
            int lapisOwned = countMaterial(viewer, Material.LAPIS_LAZULI);
            int levelOwned = viewer.getLevel();
            int dustOwned = (plugin.getApotheosisManager() != null)
                    ? plugin.getApotheosisManager().getGemDustCodec().countInInventory(viewer)
                    : 0;
            boolean dustActive = plugin.getApotheosisManager() != null
                    && plugin.getApotheosisManager().getConfig().isGemCrushingEnabled();

            for (int tier = 0; tier < 3; tier++) {
                long optionSeed = computeOptionSeed(baseSeed, target.getType(), tier);
                double bias = manager.getConfig().getReforgeRarityBias(tier);
                AffixData preview = AffixItemCodec.rollDeterministic(
                        optionSeed, cat, target.getType(), manager.getConfig(), bias, worldTier
                );
                int lapisCost = manager.getConfig().getReforgeLapisCost(tier);
                int levelCost = manager.getConfig().getReforgeLevelCost(tier);
                int dustCost = dustActive ? manager.getConfig().getReforgeGemDustCost(tier) : 0;
                AffixEssenceTier essenceTier = manager.getConfig().getReforgeEssenceTier(tier);
                int essenceCost = (manager.getConfig().isSalvageEnabled() && essenceTier != null)
                        ? manager.getConfig().getReforgeEssenceCost(tier)
                        : 0;
                int essenceOwned = (essenceCost > 0)
                        ? manager.getEssenceCodec().countInInventory(viewer, essenceTier)
                        : 0;
                boolean canAfford = lapisOwned >= lapisCost
                        && levelOwned >= levelCost
                        && dustOwned >= dustCost
                        && essenceOwned >= essenceCost;

                List<String> lore = new ArrayList<>();
                lore.add("&7預期品質：" + preview.rarity().getColoredName());
                lore.add("&7詞綴條數：&f" + preview.rolls().size() + " 條 &8| &7寶石槽：&f" + preview.socketCount() + " 格");
                lore.add("&8&m────────────────────");
                for (AffixRoll roll : preview.rolls()) {
                    lore.add("&7• " + preview.rarity().getColorCode() + roll.type().getDisplayName()
                            + " &f" + roll.type().formatValueText(roll.value()));
                }
                lore.add("&8&m────────────────────");
                lore.add("&b消耗青金石：" + (lapisOwned >= lapisCost ? "&a" : "&c") + lapisCost + " &7（持有 " + lapisOwned + "）");
                lore.add("&a消耗經驗等級：" + (levelOwned >= levelCost ? "&a" : "&c") + levelCost + " 級 &7（目前 " + levelOwned + " 級）");
                if (dustCost > 0) {
                    lore.add("&d消耗寶石粉：" + (dustOwned >= dustCost ? "&a" : "&c") + dustCost + " &7（持有 " + dustOwned + "）");
                    if (dustOwned < dustCost) {
                        lore.add("&8  ▸ 寶石丟地用鐵砧砸碎，或至拆解台分解寶石");
                    }
                }
                if (essenceCost > 0) {
                    lore.add("&e消耗詞綴材料：" + essenceTier.getDisplayName() + " "
                            + (essenceOwned >= essenceCost ? "&a" : "&c") + "×" + essenceCost + " &7（持有 " + essenceOwned + "）");
                    if (essenceOwned < essenceCost) {
                        lore.add("&8  ▸ 點擊左下「前往拆解台」分解多餘詞綴裝或 4 合 1 升階");
                    }
                }
                if (worldTier > 0) {
                    lore.add("&d世界階級加成：&fTier +" + worldTier);
                }
                lore.add("");
                lore.add(canAfford ? "&e▸ 點擊套用此檔位重鑄（保留既有寶石）" : "&c✖ 材料或經驗等級不足");

                Material icon = switch (tier) {
                    case 0 -> Material.LAPIS_LAZULI;
                    case 1 -> Material.AMETHYST_SHARD;
                    default -> Material.NETHER_STAR;
                };
                inventory.setItem(OPTION_SLOTS[tier], createSimpleItem(
                        icon,
                        "&d&l重鑄檔位 " + (tier + 1) + " &8（" + preview.rarity().getColoredName() + "&8）",
                        lore
                ));
            }
        }

        if (manager.getConfig().isSalvageEnabled()) {
            inventory.setItem(OPEN_SALVAGE_SLOT, createSimpleItem(
                    Material.STONECUTTER,
                    "&6前往詞綴拆解台",
                    List.of("&7分解多餘詞綴裝／寶石換取材料，並支援 4 合 1 升階")
            ));
        }
        inventory.setItem(CLOSE_SLOT, createSimpleItem(Material.BARRIER, "&c關閉重鑄台", List.of("&7解鎖裝備並離開")));
    }

    @Override
    public void handleBottomClick(InventoryClickEvent event) {
        int slot = event.getSlot();
        ItemStack clicked = viewer.getInventory().getItem(slot);
        if (clicked == null || clicked.getType().isAir()) {
            return;
        }
        if (manager.getAttributeManager().isInsuredBroken(clicked)) {
            viewer.sendMessage(colorizeItemText("&c[詞綴] 此裝備處於「耐久保險・待修復」狀態，請先修復後再重鑄。"));
            viewer.playSound(viewer.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
            return;
        }
        EquipCategory cat = EquipCategory.classify(clicked, manager.getConfig().getSlimefunWhitelist());
        if (cat == null) {
            viewer.sendMessage(colorizeItemText("&c[詞綴] 此物品不支援裝備詞綴（或不在 Slimefun 白名單內）。"));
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
        if (slot == OPEN_SALVAGE_SLOT && manager.getConfig().isSalvageEnabled()) {
            manager.getLockedSlots().unlock(viewer.getUniqueId());
            this.lockedInventorySlot = -1;
            manager.openSalvageTable(viewer);
            return;
        }
        for (int tier = 0; tier < 3; tier++) {
            if (slot == OPTION_SLOTS[tier]) {
                executeReforge(tier);
                return;
            }
        }
    }

    @Override
    public void handleClose(InventoryCloseEvent event) {
        manager.getLockedSlots().unlock(viewer.getUniqueId());
        this.lockedInventorySlot = -1;
    }

    private void executeReforge(int tier) {
        ItemStack target = resolveLockedItem();
        if (target == null) {
            return;
        }
        String error = manager.performReforge(viewer, lockedInventorySlot, tier, resolveWorldTier());
        if (error != null) {
            viewer.sendMessage(colorizeItemText("&c[詞綴] " + error));
            viewer.playSound(viewer.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
            return;
        }
        viewer.playSound(viewer.getLocation(), Sound.BLOCK_SMITHING_TABLE_USE, 0.9f, 1.15f);
        viewer.sendMessage(colorizeItemText("&a[詞綴] 重鑄成功！裝備屬性與 Lore 已同步更新。"));
        refresh();
    }

    private ItemStack resolveLockedItem() {
        if (lockedInventorySlot < 0) {
            return null;
        }
        ItemStack item = viewer.getInventory().getItem(lockedInventorySlot);
        if (item == null || item.getType().isAir()) {
            return null;
        }
        return item;
    }

    private int resolveWorldTier() {
        if (plugin.getEliteManager() != null) {
            return plugin.getEliteManager().resolveEffectiveTier(viewer);
        }
        return 0;
    }

    public static long computeOptionSeed(long baseSeed, Material material, int tier) {
        long matHash = material != null ? material.name().hashCode() : 0L;
        return baseSeed ^ (matHash * 31L) ^ ((tier + 1L) * 0x9E3779B97F4A7C15L);
    }

    static int countMaterial(Player player, Material material) {
        int total = 0;
        for (ItemStack stack : player.getInventory().getStorageContents()) {
            if (stack != null && stack.getType() == material && !stack.hasItemMeta()) {
                total += stack.getAmount();
            }
        }
        return total;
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
