package com.kubryan.sfutilitybridge.chunkloader;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import io.github.thebusybiscuit.slimefun4.api.items.ItemGroup;
import io.github.thebusybiscuit.slimefun4.api.items.SlimefunItem;
import io.github.thebusybiscuit.slimefun4.api.items.SlimefunItemStack;
import io.github.thebusybiscuit.slimefun4.api.recipes.RecipeType;
import io.github.thebusybiscuit.slimefun4.core.handlers.BlockBreakHandler;
import io.github.thebusybiscuit.slimefun4.core.handlers.BlockPlaceHandler;
import io.github.thebusybiscuit.slimefun4.core.handlers.BlockUseHandler;
import io.github.thebusybiscuit.slimefun4.implementation.SlimefunItems;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.block.Block;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.jetbrains.annotations.NotNull;

import java.util.List;
import java.util.Optional;

/**
 * 區塊加載器與進階區塊加載器的 Slimefun 註冊器。
 */
public class ChunkLoaderSlimefunRegistry {

    private final SFUtilityBridge plugin;
    private final ChunkLoaderManager manager;

    public ChunkLoaderSlimefunRegistry(SFUtilityBridge plugin, ChunkLoaderManager manager) {
        this.plugin = plugin;
        this.manager = manager;
    }

    public void register() {
        ItemStack groupIcon = new ItemStack(Material.CRYING_OBSIDIAN);
        ItemMeta iconMeta = groupIcon.getItemMeta();
        if (iconMeta != null) {
            iconMeta.displayName(BaseMenu.colorizeItemText("&d&l區塊加載系統"));
            iconMeta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
            groupIcon.setItemMeta(iconMeta);
        }
        int tier = plugin.getConfig().getInt("chunk-loader.guide-tier", -97);
        ItemGroup group = new ItemGroup(new NamespacedKey(plugin, "sfu_chunk_loader"), groupIcon, tier);

        SlimefunItemStack basicLoaderItem = new SlimefunItemStack(
                ChunkLoaderManager.BASIC_LOADER_ID,
                Material.CRYING_OBSIDIAN,
                "&b&l區塊加載器",
                "&7固定保持自身所在 &f1×1（1 區塊）&7加載",
                "&7需投入煤炭、終界珍珠或原版食物作為燃料運作",
                "&7可由主人自由切換「總開關」與「離線運作」",
                "",
                "&e▸ 放置後右鍵開啟管理介面"
        );

        SlimefunItemStack advancedLoaderItem = new SlimefunItemStack(
                ChunkLoaderManager.ADVANCED_LOADER_ID,
                Material.REINFORCED_DEEPSLATE,
                "&d&l進階區塊加載器",
                "&7可自由切換 &f1×1 / 3×3 / 5×5（最多 25 區塊）&7加載範圍",
                "&7需投入煤炭、終界珍珠或原版食物作為燃料運作",
                "&7可由主人自由切換「總開關」與「離線運作」",
                "",
                "&e▸ 放置後右鍵開啟管理介面"
        );

        ItemStack[] basicRecipe = {
                new ItemStack(Material.OBSIDIAN), new ItemStack(Material.ENDER_EYE), new ItemStack(Material.OBSIDIAN),
                new ItemStack(Material.REDSTONE_BLOCK), new ItemStack(Material.LODESTONE), new ItemStack(Material.REDSTONE_BLOCK),
                new ItemStack(Material.OBSIDIAN), SlimefunItems.BASIC_CIRCUIT_BOARD, new ItemStack(Material.OBSIDIAN)
        };

        ItemStack[] advancedRecipe = {
                new ItemStack(Material.CRYING_OBSIDIAN), new ItemStack(Material.ENDER_EYE), new ItemStack(Material.CRYING_OBSIDIAN),
                new ItemStack(Material.DIAMOND_BLOCK), basicLoaderItem, new ItemStack(Material.DIAMOND_BLOCK),
                new ItemStack(Material.CRYING_OBSIDIAN), SlimefunItems.ADVANCED_CIRCUIT_BOARD, new ItemStack(Material.CRYING_OBSIDIAN)
        };

        new ChunkLoaderBlock(group, basicLoaderItem, RecipeType.ENHANCED_CRAFTING_TABLE, basicRecipe, false)
                .register(plugin);
        new ChunkLoaderBlock(group, advancedLoaderItem, RecipeType.ENHANCED_CRAFTING_TABLE, advancedRecipe, true)
                .register(plugin);
    }

    private final class ChunkLoaderBlock extends SlimefunItem {

        private final boolean advanced;

        private ChunkLoaderBlock(
                ItemGroup itemGroup,
                SlimefunItemStack item,
                RecipeType recipeType,
                ItemStack[] recipe,
                boolean advanced
        ) {
            super(itemGroup, item, recipeType, recipe);
            this.advanced = advanced;

            addItemHandler(new BlockPlaceHandler(false) {
                @Override
                public void onPlayerPlace(@NotNull BlockPlaceEvent e) {
                    if (!manager.canPlaceLoader(e.getPlayer(), e.getBlockPlaced(), advanced)) {
                        e.setCancelled(true);
                        return;
                    }
                    manager.registerPlacedLoader(e.getPlayer(), e.getBlockPlaced(), advanced);
                }
            });

            addItemHandler(new BlockBreakHandler(false, false) {
                @Override
                public void onPlayerBreak(@NotNull BlockBreakEvent e, @NotNull ItemStack item, @NotNull List<ItemStack> drops) {
                    manager.unregisterBrokenLoader(e.getBlock());
                }
            });

            addItemHandler((BlockUseHandler) e -> {
                if (e.getPlayer().isSneaking()) {
                    return;
                }
                e.cancel();
                Optional<Block> clickedOpt = e.getClickedBlock();
                if (clickedOpt.isEmpty()) {
                    return;
                }
                manager.openManagementMenu(e.getPlayer(), clickedOpt.get());
            });
        }
    }
}
