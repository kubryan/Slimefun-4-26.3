package com.kubryan.sfutilitybridge.chunkdestroyer;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.multiblock.AbstractSFUMultiblock;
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
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.NotNull;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * 區塊破壞器（Chunk Destroyer）T1～T5 五階核心與 5×5×4 多方塊結構註冊器（歸屬第 10 子分類 {@code HEAVY_MINING}「重型採礦工坊」）。
 * <p>
 * 合成採用終局高門檻逐階吞噬舊核心路線：
 * <ul>
 *     <li>T1：原版工業挖礦機＋強化合金板 ×4＋電動馬達＋進階電路板 ×2＋大型電容</li>
 *     <li>T2：T1 核心＋原版進階工業挖礦機＋強化合金板 ×2＋能量水晶＋貨運馬達 ×2＋加熱線圈 ×2</li>
 *     <li>T3：T2 核心＋黑金剛石 ×2＋機器人記憶體核心＋合成馬達 ×2＋防凋零玻璃 ×2＋黑金剛石電容</li>
 *     <li>T4：T3 核心＋防凋零黑曜石 ×2＋起泡錠 60%＋鈽 ×2＋能量水晶 ×2＋濃縮下界冰</li>
 *     <li>T5：T4 核心＋起泡錠 100% ×2＋GPS 傳送器 T4＋強化鈾 ×2＋獄髓塊 ×2＋充能電容</li>
 * </ul>
 */
public final class ChunkDestroyerSlimefunRegistry {

    private final SFUtilityBridge plugin;
    private final ChunkDestroyerManager manager;
    private final Map<ChunkDestroyerTier, SlimefunItemStack> coreStacks = new EnumMap<>(ChunkDestroyerTier.class);
    private boolean registered = false;

    public ChunkDestroyerSlimefunRegistry(SFUtilityBridge plugin, ChunkDestroyerManager manager) {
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
                SfuGuideCategoryRegistry.SfuSubCategory.HEAVY_MINING
        );

        // 先建構 T1～T5 核心 SlimefunItemStack（便於後續高階配方直接吞噬前一階核心）
        for (ChunkDestroyerTier tier : ChunkDestroyerTier.values()) {
            int speedPerSec = manager.getBlocksPerBatch(tier) * 2;
            int costPerBlock = manager.getEnergyPerBlock(tier);
            int cap = manager.getCapacity(tier);

            SlimefunItemStack coreStack = new SlimefunItemStack(
                    tier.coreItemId(),
                    tier.coreBlockMaterial(),
                    tier.coreDisplayName(),
                    "&75×5×4 重型龍門鑽井架之中央供電核心（固定 1×1 區塊）",
                    "&7挖掘速率：&e" + speedPerSec + " 格/秒 &8｜ &7耗電：&b" + costPerBlock + " J/格 &8｜ &7電容：&b" + cap + " J",
                    "&7專屬主材：&f" + tier.pillarLabel() + " &8＋ &f" + tier.frameLabel() + " &8＋ &f" + tier.trussLabel(),
                    "&7該階特色：&a" + tier.unlockSummary(),
                    "&8相容 Slimefun 能源網與通量無線電力 6 面直充",
                    "",
                    "&e▸ 依 /ponder 組裝 5×5×4 結構後右鍵核心開啟控制台"
            );
            coreStacks.put(tier, coreStack);
        }

        // 註冊 T1～T5 核心與對應 5×5×4 多方塊（自動接通 Ponder 3D 教學、板手診斷與指南逐層圖）
        for (ChunkDestroyerTier tier : ChunkDestroyerTier.values()) {
            SlimefunItemStack coreStack = coreStacks.get(tier);
            ItemStack[] recipe = buildEndgameRecipe(tier);
            new DestroyerCoreBlock(group, coreStack, RecipeType.ENHANCED_CRAFTING_TABLE, recipe, tier)
                    .register(plugin);

            MultiblockStructure structure = ChunkDestroyerStructure.buildMultiblockStructure(tier);
            SlimefunItemStack rigItem = new SlimefunItemStack(
                    tier.multiblockItemId(),
                    tier.pillarMaterial(),
                    tier.rigDisplayName(),
                    "&75×5×4 重型龍門鑽井架（4 顆朝上律動活塞＋垂直雷射束）",
                    "&7固定範圍：&f本機所在 1×1 區塊（16×16）",
                    "&7該階特色：&a" + tier.unlockSummary(),
                    "&8不限領地但嚴格跳過他人領地、容器與黏液機器",
                    "",
                    "&b▸ 點擊查看逐層平面圖，或輸入 /ponder 觀看 3D 動畫教學"
            );
            new DestroyerRigMultiblock(plugin, group, rigItem, structure).register(plugin);
        }

        registered = true;
    }

    private ItemStack[] buildEndgameRecipe(ChunkDestroyerTier tier) {
        return switch (tier) {
            case T1 -> new ItemStack[]{
                    SlimefunItems.REINFORCED_PLATE, SlimefunItems.ELECTRIC_MOTOR, SlimefunItems.REINFORCED_PLATE,
                    SlimefunItems.ADVANCED_CIRCUIT_BOARD, SlimefunItems.INDUSTRIAL_MINER, SlimefunItems.ADVANCED_CIRCUIT_BOARD,
                    SlimefunItems.REINFORCED_PLATE, SlimefunItems.LARGE_CAPACITOR, SlimefunItems.REINFORCED_PLATE
            };
            case T2 -> new ItemStack[]{
                    SlimefunItems.REINFORCED_PLATE, SlimefunItems.POWER_CRYSTAL, SlimefunItems.REINFORCED_PLATE,
                    SlimefunItems.CARGO_MOTOR, coreStacks.get(ChunkDestroyerTier.T1), SlimefunItems.CARGO_MOTOR,
                    SlimefunItems.HEATING_COIL, SlimefunItems.ADVANCED_INDUSTRIAL_MINER, SlimefunItems.HEATING_COIL
            };
            case T3 -> new ItemStack[]{
                    SlimefunItems.CARBONADO, SlimefunItems.ANDROID_MEMORY_CORE, SlimefunItems.CARBONADO,
                    SlimefunItems.CRAFTING_MOTOR, coreStacks.get(ChunkDestroyerTier.T2), SlimefunItems.CRAFTING_MOTOR,
                    SlimefunItems.WITHER_PROOF_GLASS, SlimefunItems.CARBONADO_EDGED_CAPACITOR, SlimefunItems.WITHER_PROOF_GLASS
            };
            case T4 -> new ItemStack[]{
                    SlimefunItems.WITHER_PROOF_OBSIDIAN, SlimefunItems.BLISTERING_INGOT_2, SlimefunItems.WITHER_PROOF_OBSIDIAN,
                    SlimefunItems.PLUTONIUM, coreStacks.get(ChunkDestroyerTier.T3), SlimefunItems.PLUTONIUM,
                    SlimefunItems.POWER_CRYSTAL, SlimefunItems.ENRICHED_NETHER_ICE, SlimefunItems.POWER_CRYSTAL
            };
            case T5 -> new ItemStack[]{
                    SlimefunItems.BLISTERING_INGOT_3, SlimefunItems.GPS_TRANSMITTER_4, SlimefunItems.BLISTERING_INGOT_3,
                    SlimefunItems.BOOSTED_URANIUM, coreStacks.get(ChunkDestroyerTier.T4), SlimefunItems.BOOSTED_URANIUM,
                    new ItemStack(Material.NETHERITE_BLOCK), SlimefunItems.ENERGIZED_CAPACITOR, new ItemStack(Material.NETHERITE_BLOCK)
            };
        };
    }

    private final class DestroyerCoreBlock extends SlimefunItem implements EnergyNetComponent {

        private final ChunkDestroyerTier tier;

        private DestroyerCoreBlock(
                ItemGroup itemGroup,
                SlimefunItemStack item,
                RecipeType recipeType,
                ItemStack[] recipe,
                ChunkDestroyerTier tier
        ) {
            super(itemGroup, item, recipeType, recipe);
            this.tier = tier;

            addItemHandler(new BlockPlaceHandler(false) {
                @Override
                public void onPlayerPlace(@NotNull BlockPlaceEvent e) {
                    if (!manager.canPlaceCore(e.getPlayer(), e.getBlockPlaced())) {
                        e.setCancelled(true);
                        return;
                    }
                    manager.handleCorePlaced(e.getPlayer(), e.getBlockPlaced(), tier);
                }
            });

            addItemHandler(new BlockBreakHandler(false, false) {
                @Override
                public void onPlayerBreak(
                        @NotNull BlockBreakEvent e,
                        @NotNull ItemStack itemStack,
                        @NotNull List<ItemStack> drops
                ) {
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
            return manager.getCapacity(tier);
        }
    }

    private final class DestroyerRigMultiblock extends AbstractSFUMultiblock {

        private DestroyerRigMultiblock(
                SFUtilityBridge ownerPlugin,
                ItemGroup itemGroup,
                SlimefunItemStack item,
                MultiblockStructure structure
        ) {
            super(ownerPlugin, itemGroup, item, structure);
        }

        @Override
        public void onMultiblockInteract(
                Player player,
                Block triggerBlock,
                MultiblockValidator.MultiblockMatch match
        ) {
            manager.handleCoreInteract(player, triggerBlock);
        }
    }
}
