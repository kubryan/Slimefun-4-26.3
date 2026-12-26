package com.kubryan.sfutilitybridge.kinetic;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.kinetic.KineticModels.KineticGeneratorType;
import com.kubryan.sfutilitybridge.multiblock.AbstractSFUMultiblock;
import com.kubryan.sfutilitybridge.multiblock.MultiblockStructure;
import com.kubryan.sfutilitybridge.multiblock.MultiblockValidator;
import com.kubryan.sfutilitybridge.slimefun.NotPlaceableSlimefunItem;
import com.kubryan.sfutilitybridge.slimefun.SfuGuideCategoryRegistry;
import io.github.thebusybiscuit.slimefun4.api.items.ItemGroup;
import io.github.thebusybiscuit.slimefun4.api.items.SlimefunItem;
import io.github.thebusybiscuit.slimefun4.api.items.SlimefunItemStack;
import io.github.thebusybiscuit.slimefun4.api.recipes.RecipeType;
import io.github.thebusybiscuit.slimefun4.core.attributes.EnergyNetProvider;
import io.github.thebusybiscuit.slimefun4.core.handlers.BlockBreakHandler;
import io.github.thebusybiscuit.slimefun4.core.handlers.BlockPlaceHandler;
import io.github.thebusybiscuit.slimefun4.core.handlers.BlockUseHandler;
import io.github.thebusybiscuit.slimefun4.core.handlers.ItemUseHandler;
import io.github.thebusybiscuit.slimefun4.implementation.SlimefunItems;
import me.mrCookieSlime.CSCoreLibPlugin.Configuration.Config;
import me.mrCookieSlime.Slimefun.api.BlockStorage;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.NotNull;

import java.util.List;
import java.util.Optional;

/**
 * 動能綠能工坊（第 12 子分類 {@code KINETIC_ENERGY}）Slimefun 物品、發電核心與 3×3×3 多方塊註冊器：
 * <ul>
 *     <li>2 座核心：{@code SFU_WINDMILL_CORE}（風力風車，實作 {@link EnergyNetProvider}）、{@code SFU_WATERWHEEL_CORE}（水力水車，實作 {@link EnergyNetProvider}）</li>
 *     <li>2 座 Ponder 3D 多方塊：{@code SFU_WINDMILL_RIG}、{@code SFU_WATERWHEEL_RIG}</li>
 *     <li>2 種模組化轉子：{@code SFU_WIND_BLADE}（1～8 枚，5m～15m）、{@code SFU_WATER_BUCKET_WHEEL}（1～8 枚，4m～10m）</li>
 *     <li>2 種進階升級模組：{@code SFU_KINETIC_GEARBOX}（+25% 出力與 +30% 轉速）、{@code SFU_KINETIC_TURBO_BEARING}（雨暴／瀑布大幅增幅）</li>
 * </ul>
 */
public final class KineticSlimefunRegistry {

    private final SFUtilityBridge plugin;
    private final KineticEnergyManager manager;

    private SlimefunItemStack windBladeStack;
    private SlimefunItemStack waterBucketStack;
    private SlimefunItemStack gearboxStack;
    private SlimefunItemStack turboBearingStack;
    private boolean registered = false;

    public KineticSlimefunRegistry(SFUtilityBridge plugin, KineticEnergyManager manager) {
        this.plugin = plugin;
        this.manager = manager;
    }

    public boolean isRegistered() {
        return registered;
    }

    public ItemStack createRotorItem(KineticGeneratorType type, int amount) {
        SlimefunItemStack base = (type == KineticGeneratorType.WATERWHEEL) ? waterBucketStack : windBladeStack;
        ItemStack out = (base != null) ? base.clone() : new ItemStack(Material.OAK_PLANKS);
        out.setAmount(Math.max(1, amount));
        return out;
    }

    public ItemStack createUpgradeItem(KineticModels.KineticUpgradeType upgrade) {
        if (upgrade == KineticModels.KineticUpgradeType.GEARBOX && gearboxStack != null) {
            return gearboxStack.clone();
        }
        if (upgrade == KineticModels.KineticUpgradeType.TURBO_BEARING && turboBearingStack != null) {
            return turboBearingStack.clone();
        }
        return null;
    }

    public void register() {
        if (registered || !manager.isFeatureEnabled()) {
            return;
        }
        ItemGroup group = SfuGuideCategoryRegistry.getSubGroup(
                plugin,
                SfuGuideCategoryRegistry.SfuSubCategory.KINETIC_ENERGY
        );

        // 1. 模組化轉子：風帆葉片 & 水車斗組（中後期造價）
        this.windBladeStack = new SlimefunItemStack(
                KineticModels.WIND_BLADE_ID,
                Material.WHITE_BANNER,
                "&f&l模組化風帆葉片",
                "&7裝入「風力發電機核心」決定真實 3D 旋轉尺寸與出力",
                "&7單座最多裝配 &e8 枚 &7（直徑 &b5m → 15m &7線性成長！）",
                "&8拆機或卸下時全額無損退還",
                "",
                "&e▸ 手持右鍵風車核心或於控制台內單擊裝配"
        );
        new NotPlaceableSlimefunItem(group, windBladeStack, RecipeType.ENHANCED_CRAFTING_TABLE, new ItemStack[]{
                new ItemStack(Material.WHITE_WOOL), SlimefunItems.STEEL_INGOT, new ItemStack(Material.WHITE_WOOL),
                new ItemStack(Material.WHITE_WOOL), SlimefunItems.REINFORCED_ALLOY_INGOT, new ItemStack(Material.WHITE_WOOL),
                new ItemStack(Material.OAK_LOG), SlimefunItems.COPPER_INGOT, new ItemStack(Material.OAK_LOG)
        }).register(plugin);

        this.waterBucketStack = new SlimefunItemStack(
                KineticModels.WATER_BUCKET_ID,
                Material.OAK_BOAT,
                "&3&l模組化水車斗組",
                "&7裝入「水力發電機核心」決定真實 3D 旋轉水輪尺寸與出力",
                "&7單座最多裝配 &e8 枚 &7（直徑 &b4m → 10m &7線性成長！）",
                "&8拆機或卸下時全額無損退還",
                "",
                "&e▸ 手持右鍵水車核心或於控制台內單擊裝配"
        );
        SlimefunItem waterBucketSf = new NotPlaceableSlimefunItem(group, waterBucketStack, RecipeType.ENHANCED_CRAFTING_TABLE, new ItemStack[]{
                new ItemStack(Material.OAK_PLANKS), SlimefunItems.STEEL_INGOT, new ItemStack(Material.OAK_PLANKS),
                new ItemStack(Material.BUCKET), SlimefunItems.REINFORCED_ALLOY_INGOT, new ItemStack(Material.BUCKET),
                new ItemStack(Material.OAK_PLANKS), SlimefunItems.COPPER_INGOT, new ItemStack(Material.OAK_PLANKS)
        });
        waterBucketSf.addItemHandler((ItemUseHandler) e -> {
            // 防止水車斗組（基底為橡木船）被誤右鍵放入水中變成原版橡木船
            if (e.getClickedBlock().map(b -> !BlockStorage.hasBlockInfo(b)).orElse(true)) {
                e.cancel();
            }
        });
        waterBucketSf.register(plugin);

        // 2. 進階升級模組：高速增速齒輪箱 & 暴風水力增幅軸承
        this.gearboxStack = new SlimefunItemStack(
                KineticModels.GEARBOX_UPGRADE_ID,
                Material.PISTON,
                "&6&l高速增速齒輪箱",
                "&7動能發電機進階升級模組（安裝於控制台升級槽）",
                "&a✦ +25% 發電出力 &8｜ &b+30% 視覺旋轉角速度",
                "&8拆機或卸下時全額無損退還"
        );
        new NotPlaceableSlimefunItem(group, gearboxStack, RecipeType.ENHANCED_CRAFTING_TABLE, new ItemStack[]{
                SlimefunItems.REINFORCED_ALLOY_INGOT, SlimefunItems.ELECTRIC_MOTOR, SlimefunItems.REINFORCED_ALLOY_INGOT,
                SlimefunItems.ADVANCED_CIRCUIT_BOARD, new ItemStack(Material.REDSTONE_BLOCK), SlimefunItems.ADVANCED_CIRCUIT_BOARD,
                SlimefunItems.REINFORCED_ALLOY_INGOT, SlimefunItems.ELECTRIC_MOTOR, SlimefunItems.REINFORCED_ALLOY_INGOT
        }).register(plugin);

        this.turboBearingStack = new SlimefunItemStack(
                KineticModels.TURBO_BEARING_UPGRADE_ID,
                Material.LIGHTNING_ROD,
                "&b&l暴風水力增幅軸承",
                "&7動能發電機進階升級模組（安裝於控制台升級槽）",
                "&b✦ 風車：雨雪 1.40× ／ 雷暴 1.80× 大幅增幅",
                "&3✦ 水車：瀑布落差 1.30× ／ 平流額外 +12% 增幅",
                "&8拆機或卸下時全額無損退還"
        );
        new NotPlaceableSlimefunItem(group, turboBearingStack, RecipeType.ENHANCED_CRAFTING_TABLE, new ItemStack[]{
                SlimefunItems.REINFORCED_ALLOY_INGOT, new ItemStack(Material.LIGHTNING_ROD), SlimefunItems.REINFORCED_ALLOY_INGOT,
                SlimefunItems.CARBON_CHUNK, new ItemStack(Material.HEART_OF_THE_SEA), SlimefunItems.CARBON_CHUNK,
                SlimefunItems.REINFORCED_ALLOY_INGOT, SlimefunItems.ADVANCED_CIRCUIT_BOARD, SlimefunItems.REINFORCED_ALLOY_INGOT
        }).register(plugin);

        // 3. 風力發電機核心（3×3×3 多方塊中央，EnergyNetProvider）
        SlimefunItemStack windmillCore = new SlimefunItemStack(
                KineticModels.WINDMILL_CORE_ID,
                KineticGeneratorType.WINDMILL.coreMaterial(),
                "&b&l風力發電機核心",
                "&73×3×3 大型旋轉風車機座之中央發電核心",
                "&724 小時免燃料綠能：&e64 ～ " + manager.getMaxOutputPerSec(KineticGeneratorType.WINDMILL) + " J/s",
                "&7吃高度（Y64→160）、天氣（雨雪／雷暴）與通暢度加成",
                "&7內建 4 套免費風格：荷蘭木帆／現代三葉／工業銅鐵／櫻花和風",
                "&8直連 Slimefun 電容、能源調節器與通量無線插頭",
                "",
                "&e▸ 依 /ponder 組裝 3×3×3 機座後右鍵核心開啟控制台"
        );
        new KineticCoreBlock(
                group,
                windmillCore,
                RecipeType.ENHANCED_CRAFTING_TABLE,
                new ItemStack[]{
                        SlimefunItems.REINFORCED_ALLOY_INGOT, SlimefunItems.ELECTRIC_MOTOR, SlimefunItems.REINFORCED_ALLOY_INGOT,
                        SlimefunItems.COPPER_INGOT, SlimefunItems.ADVANCED_CIRCUIT_BOARD, SlimefunItems.COPPER_INGOT,
                        SlimefunItems.CARBON_CHUNK, new ItemStack(Material.IRON_BLOCK), SlimefunItems.CARBON_CHUNK
                },
                KineticGeneratorType.WINDMILL
        ).register(plugin);

        // 4. 水力發電機核心（3×3×3 多方塊中央，EnergyNetProvider）
        SlimefunItemStack waterwheelCore = new SlimefunItemStack(
                KineticModels.WATERWHEEL_CORE_ID,
                KineticGeneratorType.WATERWHEEL.coreMaterial(),
                "&3&l水力發電機核心",
                "&73×3×3 大型旋轉水車機座之中央發電核心",
                "&724 小時免燃料綠能：&e96 ～ " + manager.getMaxOutputPerSec(KineticGeneratorType.WATERWHEEL) + " J/s",
                "&7吃真實水流接觸（流動水 1.5×）與瀑布落差（+15%），並排不扣尾流",
                "&7內建 4 套免費風格：古樸橡木／鍛鐵深板岩／工業銅輪／竹林和風",
                "&8直連 Slimefun 電容、能源調節器與通量無線插頭",
                "",
                "&e▸ 依 /ponder 組裝 3×3×3 機座後右鍵核心開啟控制台"
        );
        new KineticCoreBlock(
                group,
                waterwheelCore,
                RecipeType.ENHANCED_CRAFTING_TABLE,
                new ItemStack[]{
                        SlimefunItems.REINFORCED_ALLOY_INGOT, SlimefunItems.ELECTRIC_MOTOR, SlimefunItems.REINFORCED_ALLOY_INGOT,
                        SlimefunItems.COPPER_INGOT, SlimefunItems.ADVANCED_CIRCUIT_BOARD, SlimefunItems.COPPER_INGOT,
                        SlimefunItems.CARBON_CHUNK, new ItemStack(Material.SEA_LANTERN), SlimefunItems.CARBON_CHUNK
                },
                KineticGeneratorType.WATERWHEEL
        ).register(plugin);

        // 5. 註冊 2 座 3×3×3 多方塊（自動接軌 /ponder 3D 逐格教學、指南逐層圖與診斷扳手！）
        registerRigMultiblock(group, KineticGeneratorType.WINDMILL);
        registerRigMultiblock(group, KineticGeneratorType.WATERWHEEL);

        registered = true;
    }

    private void registerRigMultiblock(ItemGroup group, KineticGeneratorType type) {
        MultiblockStructure structure = KineticStructure.buildMultiblockStructure(type);
        SlimefunItemStack rigItem = new SlimefunItemStack(
                type.multiblockItemId(),
                type.rigIconMaterial(),
                type.displayName() + " &8(3×3×3 機座藍圖)",
                "&7點擊展開查看 3×3×3 逐層建造圖與材料清單",
                "&7亦可輸入 &b/ponder &7開啟 3D 逐格動態組裝教學！",
                "&8前方掛載 1～8 枚" + type.rotorLabel() + "即可啟動 3D 巨輪發電"
        );
        new KineticRigMultiblock(plugin, group, rigItem, structure, type).register(plugin);
    }

    private final class KineticCoreBlock extends SlimefunItem implements EnergyNetProvider {
        private final KineticGeneratorType type;

        private KineticCoreBlock(
                ItemGroup itemGroup,
                SlimefunItemStack item,
                RecipeType recipeType,
                ItemStack[] recipe,
                KineticGeneratorType type
        ) {
            super(itemGroup, item, recipeType, recipe);
            this.type = type;

            addItemHandler(new BlockPlaceHandler(false) {
                @Override
                public void onPlayerPlace(@NotNull BlockPlaceEvent event) {
                    if (!manager.canPlaceCore(event.getPlayer(), event.getBlockPlaced())) {
                        event.setCancelled(true);
                        return;
                    }
                    manager.handleCorePlaced(event.getPlayer(), event.getBlockPlaced(), type);
                }
            });

            addItemHandler(new BlockBreakHandler(false, false) {
                @Override
                public void onPlayerBreak(@NotNull BlockBreakEvent event, @NotNull ItemStack item, @NotNull List<ItemStack> drops) {
                    if (!manager.canBreakCore(event.getPlayer(), event.getBlock())) {
                        event.setCancelled(true);
                        return;
                    }
                    manager.handleCoreBroken(event.getBlock(), event.getPlayer());
                }
            });

            addItemHandler((BlockUseHandler) event -> {
                Player player = event.getPlayer();
                Optional<Block> opt = event.getClickedBlock();
                if (opt.isEmpty()) return;
                // 蹲下手持方塊（如接通量插頭、電容、箱子）放行原版放置
                if (player.isSneaking() && !manager.isKineticPartInHand(player)) {
                    return;
                }
                event.cancel();
                manager.handleCoreInteract(player, opt.get());
            });
        }

        @Override
        public int getGeneratedOutput(@NotNull Location l, @NotNull Config data) {
            return manager.getSlimefunTickOutput(l);
        }

        @Override
        public int getCapacity() {
            return 1024;
        }
    }

    private final class KineticRigMultiblock extends AbstractSFUMultiblock {
        private final KineticGeneratorType type;

        private KineticRigMultiblock(
                SFUtilityBridge plugin,
                ItemGroup itemGroup,
                SlimefunItemStack item,
                MultiblockStructure structure,
                KineticGeneratorType type
        ) {
            super(plugin, itemGroup, item, structure);
            this.type = type;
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
