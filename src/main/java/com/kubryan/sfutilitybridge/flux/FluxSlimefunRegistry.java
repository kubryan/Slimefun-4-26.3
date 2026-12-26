package com.kubryan.sfutilitybridge.flux;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.flux.FluxModels.FluxNodeType;
import com.kubryan.sfutilitybridge.slimefun.SfuGuideCategoryRegistry;
import io.github.thebusybiscuit.slimefun4.api.items.ItemGroup;
import io.github.thebusybiscuit.slimefun4.api.items.SlimefunItem;
import io.github.thebusybiscuit.slimefun4.api.items.SlimefunItemStack;
import io.github.thebusybiscuit.slimefun4.api.recipes.RecipeType;
import io.github.thebusybiscuit.slimefun4.core.attributes.EnergyNetComponent;
import io.github.thebusybiscuit.slimefun4.core.attributes.EnergyNetProvider;
import io.github.thebusybiscuit.slimefun4.core.handlers.BlockBreakHandler;
import io.github.thebusybiscuit.slimefun4.core.handlers.BlockPlaceHandler;
import io.github.thebusybiscuit.slimefun4.core.handlers.BlockUseHandler;
import io.github.thebusybiscuit.slimefun4.core.networks.energy.EnergyNetComponentType;
import io.github.thebusybiscuit.slimefun4.implementation.SlimefunItems;
import me.mrCookieSlime.CSCoreLibPlugin.Configuration.Config;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.block.Block;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.jetbrains.annotations.NotNull;

import java.util.List;
import java.util.Optional;

/**
 * 通量無線電力三件套 Slimefun 方塊註冊器（歸屬 {@code SfuSubCategory.LOGISTICS}）：
 * <ul>
 *     <li>{@code SFU_FLUX_CONTROLLER}：通量總控制台（預設 {@code SCULK_CATALYST}）</li>
 *     <li>{@code SFU_FLUX_PLUG}：通量輸入點（預設 {@code WAXED_OXIDIZED_COPPER_BULB}，{@code EnergyNetComponent: CONSUMER}）</li>
 *     <li>{@code SFU_FLUX_POINT}：通量輸出點（預設 {@code WAXED_COPPER_BULB}，{@code EnergyNetProvider: GENERATOR}）</li>
 * </ul>
 */
public final class FluxSlimefunRegistry {

    private final SFUtilityBridge plugin;
    private final FluxEnergyManager manager;
    private boolean registered = false;

    public FluxSlimefunRegistry(SFUtilityBridge plugin, FluxEnergyManager manager) {
        this.plugin = plugin;
        this.manager = manager;
    }

    public boolean isRegistered() {
        return registered;
    }

    public void register() {
        if (registered || !manager.isFeatureEnabled()) {
            return;
        }
        ItemGroup group = SfuGuideCategoryRegistry.getSubGroup(
                plugin,
                SfuGuideCategoryRegistry.SfuSubCategory.FLUX_ENERGY
        );

        String maxRateLabel = FluxModels.formatRate(manager.getMaxTransferPerTick() * 2.0);
        String bufLabel = FluxModels.formatEnergy(manager.getNetworkBufferCapacity());

        SlimefunItemStack controllerItem = new SlimefunItemStack(
                FluxModels.CONTROLLER_ID,
                manager.getControllerMaterial(),
                "&c&l通量總控制台",
                "&7無線電力網路的強制運作核心（每條網路限綁定 1 座）",
                "&7跨世界 &a0% 損耗 &7｜ 緩衝電量池 &b" + bufLabel,
                "&7支援私人／統一小隊／密碼三種安全共享模式",
                "",
                "&e▸ 放置後右鍵建立網路或綁定既有網路"
        );

        SlimefunItemStack plugItem = new SlimefunItemStack(
                FluxModels.PLUG_ID,
                manager.getPlugMaterial(),
                "&a&l通量輸入點",
                "&7接入發電端 Slimefun 能源網，將電力抽入無線網路",
                "&7無能源調節器時自動啟用 &f6 面鄰接直抽發電機／電容",
                "&7單節點上限 &b" + maxRateLabel + " &7｜ 支援優先級與限流",
                "&7運作收電時自動點亮指示燈；拆下還原為可堆疊方塊",
                "",
                "&e▸ 放置後右鍵選擇目標無線電力網路"
        );

        SlimefunItemStack pointItem = new SlimefunItemStack(
                FluxModels.POINT_ID,
                manager.getPointMaterial(),
                "&b&l通量輸出點",
                "&7從無線網路提取電力供應 Slimefun 能源網",
                "&7無能源調節器時自動啟用 &f6 面鄰接單機直充",
                "&7單節點上限 &b" + maxRateLabel + " &7｜ 內建防同網迴路與防雙倍充電",
                "",
                "&e▸ 放置後右鍵選擇目標無線電力網路"
        );

        applyItemModel(controllerItem, "flux_controller");
        applyItemModel(plugItem, "flux_plug");
        applyItemModel(pointItem, "flux_point");

        ItemStack[] controllerRecipe = {
                SlimefunItems.REINFORCED_ALLOY_INGOT, new ItemStack(Material.ENDER_EYE), SlimefunItems.REINFORCED_ALLOY_INGOT,
                SlimefunItems.ADVANCED_CIRCUIT_BOARD, SlimefunItems.CARBONADO_EDGED_CAPACITOR, SlimefunItems.ADVANCED_CIRCUIT_BOARD,
                new ItemStack(Material.OBSIDIAN), new ItemStack(Material.REDSTONE_BLOCK), new ItemStack(Material.OBSIDIAN)
        };

        ItemStack[] plugRecipe = {
                SlimefunItems.REINFORCED_ALLOY_INGOT, new ItemStack(Material.REDSTONE_BLOCK), SlimefunItems.REINFORCED_ALLOY_INGOT,
                SlimefunItems.BASIC_CIRCUIT_BOARD, SlimefunItems.LARGE_CAPACITOR, SlimefunItems.BASIC_CIRCUIT_BOARD,
                new ItemStack(Material.OBSIDIAN), new ItemStack(Material.ENDER_PEARL), new ItemStack(Material.OBSIDIAN)
        };

        ItemStack[] pointRecipe = {
                SlimefunItems.REINFORCED_ALLOY_INGOT, new ItemStack(Material.GLOWSTONE), SlimefunItems.REINFORCED_ALLOY_INGOT,
                SlimefunItems.BASIC_CIRCUIT_BOARD, SlimefunItems.LARGE_CAPACITOR, SlimefunItems.BASIC_CIRCUIT_BOARD,
                new ItemStack(Material.OBSIDIAN), new ItemStack(Material.ENDER_PEARL), new ItemStack(Material.OBSIDIAN)
        };

        new FluxControllerBlock(group, controllerItem, RecipeType.ENHANCED_CRAFTING_TABLE, controllerRecipe)
                .register(plugin);
        new FluxPlugBlock(group, plugItem, RecipeType.ENHANCED_CRAFTING_TABLE, plugRecipe)
                .register(plugin);
        new FluxPointBlock(group, pointItem, RecipeType.ENHANCED_CRAFTING_TABLE, pointRecipe)
                .register(plugin);

        registered = true;
    }

    private static void applyItemModel(ItemStack stack, String modelPath) {
        ItemMeta meta = stack.getItemMeta();
        if (meta != null) {
            meta.setItemModel(new NamespacedKey("sfutilitybridge", modelPath));
            stack.setItemMeta(meta);
        }
    }

    private void attachCommonBlockHandlers(SlimefunItem item, FluxNodeType type) {
        item.addItemHandler(new BlockPlaceHandler(false) {
            @Override
            public void onPlayerPlace(@NotNull BlockPlaceEvent e) {
                if (!manager.canPlaceFluxBlock(e.getPlayer(), e.getBlockPlaced())) {
                    e.setCancelled(true);
                    return;
                }
                manager.registerPlacedNode(e.getPlayer(), e.getBlockPlaced(), type);
            }
        });

        item.addItemHandler(new BlockBreakHandler(false, false) {
            @Override
            public void onPlayerBreak(@NotNull BlockBreakEvent e, @NotNull ItemStack itemStack, @NotNull List<ItemStack> drops) {
                if (!manager.canBreakFluxBlock(e.getPlayer(), e.getBlock())) {
                    e.setCancelled(true);
                    return;
                }
                manager.unregisterBrokenNode(e.getBlock(), e.getPlayer());
            }
        });

        item.addItemHandler((BlockUseHandler) e -> {
            if (e.getPlayer().isSneaking()) {
                return;
            }
            e.cancel();
            Optional<Block> clicked = e.getClickedBlock();
            if (clicked.isEmpty()) {
                return;
            }
            manager.openBlockUi(e.getPlayer(), clicked.get());
        });
    }

    private final class FluxControllerBlock extends SlimefunItem {
        private FluxControllerBlock(
                ItemGroup itemGroup,
                SlimefunItemStack item,
                RecipeType recipeType,
                ItemStack[] recipe
        ) {
            super(itemGroup, item, recipeType, recipe);
            attachCommonBlockHandlers(this, FluxNodeType.CONTROLLER);
        }
    }

    private final class FluxPlugBlock extends SlimefunItem implements EnergyNetComponent {
        private FluxPlugBlock(
                ItemGroup itemGroup,
                SlimefunItemStack item,
                RecipeType recipeType,
                ItemStack[] recipe
        ) {
            super(itemGroup, item, recipeType, recipe);
            attachCommonBlockHandlers(this, FluxNodeType.PLUG);
        }

        @Override
        public @NotNull EnergyNetComponentType getEnergyComponentType() {
            return EnergyNetComponentType.CONSUMER;
        }

        @Override
        public int getCapacity() {
            return manager.getMaxTransferPerTick();
        }
    }

    private final class FluxPointBlock extends SlimefunItem implements EnergyNetProvider {
        private FluxPointBlock(
                ItemGroup itemGroup,
                SlimefunItemStack item,
                RecipeType recipeType,
                ItemStack[] recipe
        ) {
            super(itemGroup, item, recipeType, recipe);
            attachCommonBlockHandlers(this, FluxNodeType.POINT);
        }

        @Override
        public int getGeneratedOutput(@NotNull Location l, @NotNull Config data) {
            return manager.consumeEnergyNetOutput(l);
        }

        @Override
        public int getCapacity() {
            return 0;
        }
    }
}
