package com.kubryan.sfutilitybridge.inscription;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.multiblock.AbstractSFUMultiblock;
import com.kubryan.sfutilitybridge.multiblock.BlockMatcher;
import com.kubryan.sfutilitybridge.multiblock.MultiblockStructure;
import com.kubryan.sfutilitybridge.multiblock.MultiblockValidator;
import com.kubryan.sfutilitybridge.slimefun.SfuGuideCategoryRegistry;
import io.github.thebusybiscuit.slimefun4.api.items.ItemGroup;
import io.github.thebusybiscuit.slimefun4.api.items.SlimefunItem;
import io.github.thebusybiscuit.slimefun4.api.items.SlimefunItemStack;
import io.github.thebusybiscuit.slimefun4.api.recipes.RecipeType;
import io.github.thebusybiscuit.slimefun4.core.attributes.EnergyNetComponent;
import io.github.thebusybiscuit.slimefun4.core.handlers.BlockBreakHandler;
import io.github.thebusybiscuit.slimefun4.core.handlers.BlockPlaceHandler;
import io.github.thebusybiscuit.slimefun4.core.handlers.BlockUseHandler;
import io.github.thebusybiscuit.slimefun4.core.networks.energy.EnergyNetComponentType;
import io.github.thebusybiscuit.slimefun4.implementation.SlimefunItems;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.type.SculkShrieker;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.jetbrains.annotations.NotNull;

import java.util.List;
import java.util.Optional;

/**
 * 鑄魂銘刻台 Slimefun 方塊與 3×3×2 多方塊結構註冊器（歸屬 {@code SfuSubCategory.LOGISTICS}）：
 * <ul>
 *     <li>{@code SFU_SOUL_FORGE_CORE}：中央供電核心（{@code SCULK_SHRIEKER}，{@code EnergyNetComponent: CONSUMER}，鎖定 {@code can_summon=false}）。</li>
 *     <li>{@code SFU_SOUL_INSCRIPTION_FORGE}：3×3×2 精巧鑄魂祭壇（繼承 {@link AbstractSFUMultiblock}，自動接通板手診斷、指南逐層圖與 Ponder 3D 動畫）。</li>
 * </ul>
 */
public final class SoulInscriptionSlimefunRegistry {

    private final SFUtilityBridge plugin;
    private final SoulInscriptionManager manager;
    private MultiblockStructure structure;
    private boolean registered = false;

    public SoulInscriptionSlimefunRegistry(SFUtilityBridge plugin, SoulInscriptionManager manager) {
        this.plugin = plugin;
        this.manager = manager;
    }

    public boolean isRegistered() {
        return registered;
    }

    public MultiblockStructure getStructure() {
        if (structure == null) {
            structure = buildForgeStructure();
        }
        return structure;
    }

    /**
     * 建構 3×3×2 精巧鑄魂祭壇結構定義（純靜態可離線測試）：
     * <ul>
     *     <li>第 1 層（Y+0）：四角哭泣黑曜石、四邊拋光黑石磚、中央靈魂土</li>
     *     <li>第 2 層（Y+1）：四角靈魂燈籠、四邊留空、中央觸發供電核心 {@code SFU_SOUL_FORGE_CORE}</li>
     * </ul>
     */
    public static MultiblockStructure buildForgeStructure() {
        return MultiblockStructure.builder()
                .layer(
                        "CBC",
                        "BSB",
                        "CBC"
                )
                .layer(
                        "L_L",
                        "_F_",
                        "L_L"
                )
                .key('C', BlockMatcher.material(Material.CRYING_OBSIDIAN, "哭泣的黑曜石"))
                .key('B', BlockMatcher.material(Material.POLISHED_BLACKSTONE_BRICKS, "拋光黑石磚"))
                .key('S', BlockMatcher.material(Material.SOUL_SOIL, "靈魂土"))
                .key('L', BlockMatcher.material(Material.SOUL_LANTERN, "靈魂燈籠"))
                .key('F', BlockMatcher.slimefun(
                        SoulInscriptionModels.FORGE_CORE_ID,
                        "鑄魂銘刻核心",
                        Material.SCULK_SHRIEKER
                ))
                .trigger('F')
                .build();
    }

    public void register() {
        if (registered) {
            return;
        }
        ItemGroup group = SfuGuideCategoryRegistry.getSubGroup(
                plugin,
                SfuGuideCategoryRegistry.SfuSubCategory.SOUL_FORGE
        );

        MultiblockStructure forgeStructure = getStructure();

        int totalEnergy = manager.getEnergyPerTick() * manager.getTotalProcessTicks();
        int durationSec = Math.max(1, manager.getTotalProcessTicks() / 2);

        SlimefunItemStack coreItem = new SlimefunItemStack(
                SoulInscriptionModels.FORGE_CORE_ID,
                Material.SCULK_SHRIEKER,
                "&3&l鑄魂銘刻核心",
                "&7鑄魂銘刻台（3×3×2 多方塊祭壇）的中央供電核心",
                "&7接入 Slimefun 能源網或通量輸出點即可供電",
                "&7單次銘刻：&b" + totalEnergy + " J &7｜ 約 &e" + durationSec + " 秒",
                "&8（已停用伏守者召喚機制，安全放置於基地）",
                "",
                "&e▸ 依指南組裝祭壇後右鍵核心開啟鑄魂介面"
        );

        applyItemModel(coreItem, "soul_forge_core");

        ItemStack[] coreRecipe = {
                SlimefunItems.REINFORCED_ALLOY_INGOT, new ItemStack(Material.SOUL_LANTERN), SlimefunItems.REINFORCED_ALLOY_INGOT,
                SlimefunItems.ADVANCED_CIRCUIT_BOARD, SlimefunItems.LARGE_CAPACITOR, SlimefunItems.ADVANCED_CIRCUIT_BOARD,
                new ItemStack(Material.CRYING_OBSIDIAN), new ItemStack(Material.ENDER_EYE), new ItemStack(Material.CRYING_OBSIDIAN)
        };

        new SoulForgeCoreBlock(group, coreItem, RecipeType.ENHANCED_CRAFTING_TABLE, coreRecipe)
                .register(plugin);

        SlimefunItemStack multiblockItem = new SlimefunItemStack(
                SoulInscriptionModels.FORGE_MULTIBLOCK_ID,
                Material.SOUL_LANTERN,
                "&3&l鑄魂銘刻台 &8(3×3×2 多方塊)",
                "&7消耗 1 件同部位 Slimefun 盔甲或原版鞘翅，銘刻至原版盔甲",
                "&7支援：&d原版胸甲 × 原版鞘翅滑翔融合&7（與黏液胸甲互斥）",
                "&7支援：全插件藥水／多重保護套裝（含無盡甲與頭顱擴充頭盔）",
                "&8（排除噴射裝／太空衣／彩虹裝／SlimeTinker／FoxyMachines／Obsidian-Armor）",
                "",
                "&b▸ 點擊查看逐層平面圖，或於 Ponder 觀看 3D 動畫教學"
        );

        applyItemModel(multiblockItem, "soul_inscription_forge");

        new SoulForgeMultiblock(plugin, group, multiblockItem, forgeStructure).register(plugin);
        registered = true;
    }

    private static void applyItemModel(ItemStack stack, String modelPath) {
        ItemMeta meta = stack.getItemMeta();
        if (meta != null) {
            meta.setItemModel(new NamespacedKey("sfutilitybridge", modelPath));
            stack.setItemMeta(meta);
        }
    }

    private final class SoulForgeCoreBlock extends SlimefunItem implements EnergyNetComponent {

        private SoulForgeCoreBlock(
                ItemGroup itemGroup,
                SlimefunItemStack item,
                RecipeType recipeType,
                ItemStack[] recipe
        ) {
            super(itemGroup, item, recipeType, recipe);

            addItemHandler(new BlockPlaceHandler(false) {
                @Override
                public void onPlayerPlace(@NotNull BlockPlaceEvent e) {
                    if (!manager.canPlaceCore(e.getPlayer(), e.getBlockPlaced())) {
                        e.setCancelled(true);
                        return;
                    }
                    disableWardenSummon(e.getBlockPlaced());
                }
            });

            addItemHandler(new BlockBreakHandler(false, false) {
                @Override
                public void onPlayerBreak(@NotNull BlockBreakEvent e, @NotNull ItemStack itemStack, @NotNull List<ItemStack> drops) {
                    if (!manager.canBreakCore(e.getPlayer(), e.getBlock())) {
                        e.setCancelled(true);
                        return;
                    }
                    manager.handleCoreBroken(e.getBlock(), e.getPlayer());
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
                manager.handleCoreInteract(e.getPlayer(), clicked.get());
            });
        }

        @Override
        public @NotNull EnergyNetComponentType getEnergyComponentType() {
            return EnergyNetComponentType.CONSUMER;
        }

        @Override
        public int getCapacity() {
            return manager.getCoreCapacity();
        }
    }

    private final class SoulForgeMultiblock extends AbstractSFUMultiblock {
        private SoulForgeMultiblock(
                SFUtilityBridge ownerPlugin,
                ItemGroup itemGroup,
                SlimefunItemStack item,
                MultiblockStructure structure
        ) {
            super(ownerPlugin, itemGroup, item, structure);
        }

        @Override
        public void onMultiblockInteract(
                org.bukkit.entity.Player player,
                Block triggerBlock,
                MultiblockValidator.MultiblockMatch match
        ) {
            manager.handleCoreInteract(player, triggerBlock);
        }
    }

    static void disableWardenSummon(Block block) {
        if (block == null) {
            return;
        }
        BlockData data = block.getBlockData();
        if (data instanceof SculkShrieker shrieker && shrieker.isCanSummon()) {
            shrieker.setCanSummon(false);
            block.setBlockData(shrieker, false);
        }
    }
}
