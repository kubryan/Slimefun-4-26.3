package com.kubryan.sfutilitybridge.portal;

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
 * 科技傳送門網路之 Slimefun 物品註冊器（獨立分類 {@code sfu_portal_network}）。
 * <p>
 * <ul>
 *     <li>{@value PortalFrameValidator#FRAME_ITEM_ID}：預設基底 {@code DEEPSLATE_BRICKS}，單次產出依 YAML（預設 6 塊）。</li>
 *     <li>{@value PortalFrameValidator#CORE_ITEM_ID}：預設基底 {@code LODESTONE}，配方吃入 {@link SlimefunItems#BATTERY}，不掛 {@code EnergyNetComponent}，免外部接線。</li>
 * </ul>
 */
public final class PortalSlimefunRegistry {

    private final SFUtilityBridge plugin;
    private final PortalModule portalModule;
    private boolean registered = false;

    public PortalSlimefunRegistry(SFUtilityBridge plugin, PortalModule portalModule) {
        this.plugin = plugin;
        this.portalModule = portalModule;
    }

    public boolean isRegistered() {
        return registered;
    }

    public void register() {
        if (registered) {
            return;
        }
        PortalConfig cfg = portalModule.getConfig();
        if (!cfg.isEnabled()) {
            return;
        }

        ItemStack groupIcon = new ItemStack(cfg.getCoreMaterial());
        ItemMeta iconMeta = groupIcon.getItemMeta();
        if (iconMeta != null) {
            iconMeta.displayName(BaseMenu.colorizeItemText("&b&l科技傳送門網路"));
            iconMeta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
            groupIcon.setItemMeta(iconMeta);
        }
        ItemGroup group = new ItemGroup(
                new NamespacedKey(plugin, "sfu_portal_network"),
                groupIcon,
                cfg.getGuideTier()
        );

        SlimefunItemStack frameStack = new SlimefunItemStack(
                PortalFrameValidator.FRAME_ITEM_ID,
                cfg.getFrameMaterial(),
                "&b科技傳送門框架",
                "&7用於構築直立矩形科技傳送門外框",
                "&7支援內徑 &f1×2 &7至 &f15×15&7（東西／南北雙軸）",
                "&7四個角落可選擇省略或補滿裝飾"
        );

        ItemStack frameOutput = frameStack.clone();
        frameOutput.setAmount(cfg.getCraftOutputAmount());

        ItemStack[] frameRecipe = {
                SlimefunItems.REINFORCED_ALLOY_INGOT, new ItemStack(Material.OBSIDIAN), SlimefunItems.REINFORCED_ALLOY_INGOT,
                new ItemStack(Material.OBSIDIAN), new ItemStack(Material.ENDER_PEARL), new ItemStack(Material.OBSIDIAN),
                SlimefunItems.REINFORCED_ALLOY_INGOT, new ItemStack(Material.OBSIDIAN), SlimefunItems.REINFORCED_ALLOY_INGOT
        };

        SlimefunItemStack coreStack = new SlimefunItemStack(
                PortalFrameValidator.CORE_ITEM_ID,
                cfg.getCoreMaterial(),
                "&3&l科技傳送門核心",
                "&7內建微反應爐，&a免接外部電網、無待機耗電",
                "&7嵌入傳送門底部框架任意位置即可自動驗證結構",
                "&7支援 Mekanism 風格 &f2/2 &7雙向頻率與 16 色自發光門膜",
                "",
                "&e▸ 放置後右鍵開啟頻率管理介面"
        );

        ItemStack[] coreRecipe = {
                SlimefunItems.REINFORCED_ALLOY_INGOT, new ItemStack(Material.ENDER_EYE), SlimefunItems.REINFORCED_ALLOY_INGOT,
                frameStack, SlimefunItems.BATTERY, frameStack,
                SlimefunItems.REINFORCED_ALLOY_INGOT, new ItemStack(Material.OBSIDIAN), SlimefunItems.REINFORCED_ALLOY_INGOT
        };

        new PortalFrameItem(group, frameStack, RecipeType.ENHANCED_CRAFTING_TABLE, frameRecipe, frameOutput)
                .register(plugin);
        new PortalCoreItem(group, coreStack, RecipeType.ENHANCED_CRAFTING_TABLE, coreRecipe)
                .register(plugin);

        registered = true;
    }

    private final class PortalFrameItem extends SlimefunItem {
        private PortalFrameItem(
                ItemGroup itemGroup,
                SlimefunItemStack item,
                RecipeType recipeType,
                ItemStack[] recipe,
                ItemStack recipeOutput
        ) {
            super(itemGroup, item, recipeType, recipe, recipeOutput);

            addItemHandler(new BlockPlaceHandler(false) {
                @Override
                public void onPlayerPlace(@NotNull BlockPlaceEvent e) {
                    if (!portalModule.canPlacePortalBlock(e.getPlayer(), e.getBlockPlaced(), false)) {
                        e.setCancelled(true);
                    }
                }
            });

            addItemHandler(new BlockBreakHandler(false, false) {
                @Override
                public void onPlayerBreak(@NotNull BlockBreakEvent e, @NotNull ItemStack item, @NotNull List<ItemStack> drops) {
                    portalModule.handlePortalBlockBroken(e.getBlock());
                }
            });
        }
    }

    private final class PortalCoreItem extends SlimefunItem {
        private PortalCoreItem(
                ItemGroup itemGroup,
                SlimefunItemStack item,
                RecipeType recipeType,
                ItemStack[] recipe
        ) {
            super(itemGroup, item, recipeType, recipe);

            addItemHandler(new BlockPlaceHandler(false) {
                @Override
                public void onPlayerPlace(@NotNull BlockPlaceEvent e) {
                    if (!portalModule.canPlacePortalBlock(e.getPlayer(), e.getBlockPlaced(), true)) {
                        e.setCancelled(true);
                        return;
                    }
                    portalModule.handleCorePlaced(e.getPlayer(), e.getBlockPlaced());
                }
            });

            addItemHandler(new BlockBreakHandler(false, false) {
                @Override
                public void onPlayerBreak(@NotNull BlockBreakEvent e, @NotNull ItemStack item, @NotNull List<ItemStack> drops) {
                    portalModule.handlePortalBlockBroken(e.getBlock());
                }
            });

            addItemHandler((BlockUseHandler) e -> {
                if (e.getPlayer().isSneaking()) {
                    return;
                }
                e.cancel();
                Optional<Block> clicked = e.getClickedBlock();
                if (clicked.isEmpty()) {
                    return;
                }
                portalModule.handleCoreInteract(e.getPlayer(), clicked.get());
            });
        }
    }
}
