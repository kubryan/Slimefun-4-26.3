package com.kubryan.sfutilitybridge.accessory;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import io.github.thebusybiscuit.slimefun4.api.items.ItemGroup;
import io.github.thebusybiscuit.slimefun4.api.items.SlimefunItem;
import io.github.thebusybiscuit.slimefun4.api.items.SlimefunItemStack;
import io.github.thebusybiscuit.slimefun4.api.recipes.RecipeType;
import io.github.thebusybiscuit.slimefun4.implementation.SlimefunItems;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

/**
 * 飾品欄系統 Slimefun 物品註冊器（5 件探索寶物、2 件機能手鐲、2 件戰鬥飾品基底）。
 */
public final class AccessorySlimefunRegistry {

    private final SFUtilityBridge plugin;
    private final AccessoryConfig config;

    public AccessorySlimefunRegistry(SFUtilityBridge plugin, AccessoryConfig config) {
        this.plugin = plugin;
        this.config = config;
    }

    public void register() {
        ItemStack icon = new ItemStack(Material.TOTEM_OF_UNDYING);
        ItemMeta iconMeta = icon.getItemMeta();
        if (iconMeta != null) {
            iconMeta.displayName(BaseMenu.colorizeItemText("&d&l飾品與探索寶物"));
            iconMeta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
            icon.setItemMeta(iconMeta);
        }
        ItemGroup group = new ItemGroup(new NamespacedKey(plugin, "sfu_accessories"), icon, config.getGuideTier());

        // 1. 5 件不可合成探索寶物（來源：個人戰利品箱與菁英怪掉落）
        for (AccessoryType relic : AccessoryType.explorationRelics()) {
            SlimefunItemStack stack = new SlimefunItemStack(
                    relic.getSlimefunId(),
                    relic.getMaterial(),
                    "&b&l" + relic.getDisplayName(),
                    "&7欄位：&f" + relic.getSlotType().getLabel() + "（探索與機能頁）",
                    "&7效果：&e" + relic.getDescription(),
                    "&8▸ 不可合成；透過個人戰利品箱或菁英怪掉落取得",
                    "&8▸ 重複寶物可於飾品選單分解為詞綴寶石粉"
            );
            applyAccessoryModel(stack, relic);
            new SlimefunItem(group, stack, RecipeType.NULL, new ItemStack[9]).register(plugin);
        }

        // 2. 2 件可合成機能手鐲
        SlimefunItemStack xpBracelet = new SlimefunItemStack(
                AccessoryType.XP_RESONANCE_BRACELET.getSlimefunId(),
                AccessoryType.XP_RESONANCE_BRACELET.getMaterial(),
                "&a&l" + AccessoryType.XP_RESONANCE_BRACELET.getDisplayName(),
                "&7欄位：&f機能手鐲（探索與機能頁）",
                "&7效果：&e" + AccessoryType.XP_RESONANCE_BRACELET.getDescription()
        );
        applyAccessoryModel(xpBracelet, AccessoryType.XP_RESONANCE_BRACELET);
        new SlimefunItem(group, xpBracelet, RecipeType.ENHANCED_CRAFTING_TABLE, new ItemStack[]{
                new ItemStack(Material.LAPIS_BLOCK), SlimefunItems.MAGIC_LUMP_2, new ItemStack(Material.LAPIS_BLOCK),
                new ItemStack(Material.GOLD_INGOT), new ItemStack(Material.EXPERIENCE_BOTTLE), new ItemStack(Material.GOLD_INGOT),
                new ItemStack(Material.AMETHYST_SHARD), SlimefunItems.REINFORCED_ALLOY_INGOT, new ItemStack(Material.AMETHYST_SHARD)
        }).register(plugin);

        SlimefunItemStack restockBracelet = new SlimefunItemStack(
                AccessoryType.RESTOCK_AMP_BRACELET.getSlimefunId(),
                AccessoryType.RESTOCK_AMP_BRACELET.getMaterial(),
                "&a&l" + AccessoryType.RESTOCK_AMP_BRACELET.getDisplayName(),
                "&7欄位：&f機能手鐲（探索與機能頁）",
                "&7效果：&e" + AccessoryType.RESTOCK_AMP_BRACELET.getDescription()
        );
        applyAccessoryModel(restockBracelet, AccessoryType.RESTOCK_AMP_BRACELET);
        new SlimefunItem(group, restockBracelet, RecipeType.ENHANCED_CRAFTING_TABLE, new ItemStack[]{
                new ItemStack(Material.CHEST), SlimefunItems.STEEL_INGOT, new ItemStack(Material.CHEST),
                SlimefunItems.STEEL_INGOT, new ItemStack(Material.ENDER_CHEST), SlimefunItems.STEEL_INGOT,
                new ItemStack(Material.HOPPER), SlimefunItems.REINFORCED_ALLOY_INGOT, new ItemStack(Material.HOPPER)
        }).register(plugin);

        // 3. 2 件可合成戰鬥飾品基底（秘銀戒指、曜石項鍊，可送進詞綴重鑄台）
        SlimefunItemStack ring = new SlimefunItemStack(
                AccessoryType.MITHRIL_RING.getSlimefunId(),
                AccessoryType.MITHRIL_RING.getMaterial(),
                "&6&l" + AccessoryType.MITHRIL_RING.getDisplayName(),
                "&7欄位：&f戰鬥戒指（戰鬥飾品頁）",
                "&7效果：&e" + AccessoryType.MITHRIL_RING.getDescription()
        );
        applyAccessoryModel(ring, AccessoryType.MITHRIL_RING);
        new SlimefunItem(group, ring, RecipeType.ENHANCED_CRAFTING_TABLE, new ItemStack[]{
                null, SlimefunItems.SILVER_INGOT, null,
                SlimefunItems.SILVER_INGOT, new ItemStack(Material.DIAMOND), SlimefunItems.SILVER_INGOT,
                null, SlimefunItems.SILVER_INGOT, null
        }).register(plugin);

        SlimefunItemStack necklace = new SlimefunItemStack(
                AccessoryType.OBSIDIAN_NECKLACE.getSlimefunId(),
                AccessoryType.OBSIDIAN_NECKLACE.getMaterial(),
                "&5&l" + AccessoryType.OBSIDIAN_NECKLACE.getDisplayName(),
                "&7欄位：&f戰鬥項鍊（戰鬥飾品頁）",
                "&7效果：&e" + AccessoryType.OBSIDIAN_NECKLACE.getDescription()
        );
        applyAccessoryModel(necklace, AccessoryType.OBSIDIAN_NECKLACE);
        new SlimefunItem(group, necklace, RecipeType.ENHANCED_CRAFTING_TABLE, new ItemStack[]{
                new ItemStack(Material.IRON_INGOT), SlimefunItems.REINFORCED_ALLOY_INGOT, new ItemStack(Material.IRON_INGOT),
                new ItemStack(Material.OBSIDIAN), new ItemStack(Material.AMETHYST_SHARD), new ItemStack(Material.OBSIDIAN),
                null, SlimefunItems.MAGIC_LUMP_2, null
        }).register(plugin);
    }

    private static void applyAccessoryModel(ItemStack stack, AccessoryType type) {
        ItemMeta meta = stack.getItemMeta();
        if (meta != null) {
            meta.setItemModel(new NamespacedKey("sfutilitybridge", "accessory/" + type.getModelId()));
            stack.setItemMeta(meta);
        }
    }
}
