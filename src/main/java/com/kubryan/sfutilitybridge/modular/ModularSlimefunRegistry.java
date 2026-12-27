package com.kubryan.sfutilitybridge.modular;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.modular.ModularModels.HatchKind;
import com.kubryan.sfutilitybridge.modular.ModularModels.HatchTier;
import com.kubryan.sfutilitybridge.modular.ModularModels.MachineType;
import com.kubryan.sfutilitybridge.multiblock.AbstractSFUMultiblock;
import com.kubryan.sfutilitybridge.multiblock.MultiblockStructure;
import com.kubryan.sfutilitybridge.multiblock.MultiblockValidator;
import com.kubryan.sfutilitybridge.slimeae.SlimeAEBridge;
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
import io.github.thebusybiscuit.slimefun4.utils.ChestMenuUtils;
import me.mrCookieSlime.Slimefun.api.BlockStorage;
import me.mrCookieSlime.Slimefun.api.inventory.BlockMenu;
import me.mrCookieSlime.Slimefun.api.inventory.BlockMenuPreset;
import me.mrCookieSlime.Slimefun.api.item_transport.ItemTransportFlow;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.jetbrains.annotations.NotNull;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * 模塊化工業機械系統 Slimefun 物品註冊器（歸屬 {@code #13 HEAVY_INDUSTRY} 重工實景工廠）：
 * <ul>
 *     <li>2 款共用骨架：工業機械外殼（一次產 8 塊，EcoPower 前期友善）、強化工業觀察玻璃（一次產 8 塊）。</li>
 *     <li>5 類 × 3 階共 15 款通用倉室（輸入倉、輸出倉、能源倉、並行倉、流體／觸媒倉）。</li>
 *     <li>2 款旗艦控制器（多擴充自動組裝線控制器、工業煉金與發酵蒸餾槽控制器）＋ 2 座 {@code /ponder} 3D 藍圖。</li>
 * </ul>
 */
public final class ModularSlimefunRegistry {

    public static final int[] ME_PATTERN_INPUT_SLOTS = {0, 1, 2, 3, 4, 5, 6, 7, 8};
    public static final int[] ME_PATTERN_OUTPUT_SLOTS = {18, 19, 20, 21, 22, 23, 24, 25, 26};
    private static final int[] ME_PATTERN_BORDER_SLOTS = {9, 10, 11, 12, 14, 15, 16, 17};

    private final SFUtilityBridge plugin;
    private final ModularMachineryManager manager;
    private final Map<HatchTier, EnergyHatchBlock> energyHatchBlocks = new EnumMap<>(HatchTier.class);
    private boolean registered = false;

    public ModularSlimefunRegistry(SFUtilityBridge plugin, ModularMachineryManager manager) {
        this.plugin = plugin;
        this.manager = manager;
    }

    public boolean isRegistered() { return registered; }

    public int getEnergyCharge(HatchTier tier, Location loc) {
        EnergyHatchBlock blk = energyHatchBlocks.get(tier);
        if (blk == null || loc == null) return 0;
        try {
            return blk.getCharge(loc);
        } catch (Throwable ignored) {
            return 0;
        }
    }

    public void removeEnergyCharge(HatchTier tier, Location loc, int amount) {
        EnergyHatchBlock blk = energyHatchBlocks.get(tier);
        if (blk == null || loc == null || amount <= 0) return;
        try {
            blk.removeCharge(loc, amount);
        } catch (Throwable ignored) {
        }
    }

    public void register() {
        if (registered || !manager.isFeatureEnabled()) return;

        ItemGroup group = SfuGuideCategoryRegistry.getSubGroup(
                plugin,
                SfuGuideCategoryRegistry.SfuSubCategory.HEAVY_INDUSTRY
        );

        // ===== 1. 共用結構骨架（一次合成 8 塊） =====
        SlimefunItemStack casingStack = new SlimefunItemStack(
                ModularModels.CASING_ID,
                Material.DEEPSLATE_TILES,
                "&7&l🧱 工業機械外殼",
                "&7SFU 模塊化工業機械系統共用外牆方塊",
                "&7適用於自動組裝線、煉金發酵槽、電弧高爐與重型粉碎磨坊底座",
                "&a✦ 廠房非四角柱位置的任意外殼皆可自由換裝倉室"
        );
        applyOptionalItemModel(casingStack, "modular/casing");
        new SlimefunItem(
                group, casingStack, RecipeType.ENHANCED_CRAFTING_TABLE,
                new ItemStack[]{
                        SlimefunItems.STEEL_INGOT, new ItemStack(Material.DEEPSLATE_BRICKS), SlimefunItems.STEEL_INGOT,
                        new ItemStack(Material.DEEPSLATE_BRICKS), new ItemStack(Material.IRON_INGOT), new ItemStack(Material.DEEPSLATE_BRICKS),
                        SlimefunItems.STEEL_INGOT, new ItemStack(Material.DEEPSLATE_BRICKS), SlimefunItems.STEEL_INGOT
                },
                new SlimefunItemStack(casingStack, 8)
        ).register(plugin);

        SlimefunItemStack glassStack = new SlimefunItemStack(
                ModularModels.GLASS_ID,
                Material.LIGHT_GRAY_STAINED_GLASS,
                "&b&l🪟 強化工業觀察玻璃",
                "&7SFU 模塊化無塵觀察窗方塊",
                "&7透視內部核心工作台、3D 機械臂、變色液面與熔融鐵水池",
                "&7同時隔絕誤觸內部黏液工作台"
        );
        applyOptionalItemModel(glassStack, "modular/glass");
        new SlimefunItem(
                group, glassStack, RecipeType.ENHANCED_CRAFTING_TABLE,
                new ItemStack[]{
                        new ItemStack(Material.GLASS), SlimefunItems.STEEL_INGOT, new ItemStack(Material.GLASS),
                        SlimefunItems.STEEL_INGOT, new ItemStack(Material.GLASS), SlimefunItems.STEEL_INGOT,
                        new ItemStack(Material.GLASS), SlimefunItems.STEEL_INGOT, new ItemStack(Material.GLASS)
                },
                new SlimefunItemStack(glassStack, 8)
        ).register(plugin);

        // ===== 2. 物品輸入倉 T1 / T2 / T3（對齊 Slimefun 原版貨運節點／馬達／總管） =====
        registerBusHatch(group, HatchKind.INPUT_BUS, HatchTier.T1, Material.CHEST, "modular/hatch_input",
                "&a&l📥 物品輸入倉 &8[T1 基礎]",
                new String[]{
                        "&7模塊化通用倉室：&f9 格&7進料暫存（前置：Slimefun 貨運輸入節點）",
                        "&7可手動放料、接漏斗，或自動抽取旁貼箱子／蓬鬆木桶／無盡儲存",
                        "&8右鍵開啟倉室介面；任意外殼槽位皆可安裝"
                },
                new ItemStack[]{
                        casingStack, SlimefunItems.CARGO_INPUT_NODE, casingStack,
                        new ItemStack(Material.CHEST), SlimefunItems.BASIC_CIRCUIT_BOARD, new ItemStack(Material.CHEST),
                        casingStack, SlimefunItems.STEEL_INGOT, casingStack
                });

        SlimefunItemStack inBusT1Ref = new SlimefunItemStack(ModularModels.INPUT_BUS_T1, Material.CHEST, "&a&l📥 物品輸入倉 &8[T1 基礎]");
        applyItemModel(inBusT1Ref, "modular/hatch_input");
        registerBusHatch(group, HatchKind.INPUT_BUS, HatchTier.T2, Material.CHEST, "modular/hatch_input",
                "&b&l📥 物品輸入倉 &8[T2 進階]",
                new String[]{
                        "&7模塊化通用倉室：&f18 格&7進料暫存（前置：貨運馬達）",
                        "&7自動抽取旁貼原版箱／蓬鬆木桶／無盡儲存／量子儲存",
                        "&8直接替換原外殼或 T1 倉室，不需拆廠"
                },
                new ItemStack[]{
                        SlimefunItems.HARDENED_METAL_INGOT, SlimefunItems.CARGO_MOTOR, SlimefunItems.HARDENED_METAL_INGOT,
                        new ItemStack(Material.CHEST), inBusT1Ref, new ItemStack(Material.CHEST),
                        SlimefunItems.HARDENED_METAL_INGOT, SlimefunItems.ADVANCED_CIRCUIT_BOARD, SlimefunItems.HARDENED_METAL_INGOT
                });

        SlimefunItemStack inBusT2Ref = new SlimefunItemStack(ModularModels.INPUT_BUS_T2, Material.CHEST, "&b&l📥 物品輸入倉 &8[T2 進階]");
        applyItemModel(inBusT2Ref, "modular/hatch_input");
        registerBusHatch(group, HatchKind.INPUT_BUS, HatchTier.T3, Material.ENDER_CHEST, "modular/hatch_input",
                "&d&l📥 物品輸入倉 &8[T3 終局]",
                new String[]{
                        "&7模塊化通用倉室：&f27 格&7大容量進料暫存（前置：貨運總管）",
                        "&7自動抽取旁貼大型儲物端點，滿足終局多配方並行",
                        "&8直接替換原倉室原地升級"
                },
                new ItemStack[]{
                        SlimefunItems.REINFORCED_ALLOY_INGOT, SlimefunItems.CARGO_MANAGER, SlimefunItems.REINFORCED_ALLOY_INGOT,
                        SlimefunItems.CARBON_CHUNK, inBusT2Ref, SlimefunItems.CARBON_CHUNK,
                        SlimefunItems.REINFORCED_ALLOY_INGOT, SlimefunItems.ADVANCED_CIRCUIT_BOARD, SlimefunItems.REINFORCED_ALLOY_INGOT
                });

        // ===== 3. 物品輸出倉 T1 / T2 / T3（對齊 Slimefun 原版輸出節點／進階輸出／貨運總管） =====
        registerBusHatch(group, HatchKind.OUTPUT_BUS, HatchTier.T1, Material.BARREL, "modular/hatch_output",
                "&6&l📤 物品輸出倉 &8[T1 基礎]",
                new String[]{
                        "&7模塊化通用倉室：&f9 格&7成品輸出（前置：Slimefun 貨運輸出節點）",
                        "&7自動四階段安全推送至旁貼原版箱／蓬鬆木桶／無盡儲存",
                        "&8滿倉時控制器安全暫停，絕不吞料或虛空銷毀"
                },
                new ItemStack[]{
                        casingStack, SlimefunItems.STEEL_INGOT, casingStack,
                        new ItemStack(Material.BARREL), SlimefunItems.BASIC_CIRCUIT_BOARD, new ItemStack(Material.BARREL),
                        casingStack, SlimefunItems.CARGO_OUTPUT_NODE, casingStack
                });

        SlimefunItemStack outBusT1Ref = new SlimefunItemStack(ModularModels.OUTPUT_BUS_T1, Material.BARREL, "&6&l📤 物品輸出倉 &8[T1 基礎]");
        applyItemModel(outBusT1Ref, "modular/hatch_output");
        registerBusHatch(group, HatchKind.OUTPUT_BUS, HatchTier.T2, Material.BARREL, "modular/hatch_output",
                "&e&l📤 物品輸出倉 &8[T2 進階]",
                new String[]{
                        "&7模塊化通用倉室：&f18 格&7成品輸出（前置：進階貨運輸出節點）",
                        "&7高速安全推送至旁貼蓬鬆木桶／無盡儲存／量子儲存",
                        "&8直接替換原外殼或 T1 倉室，不需拆廠"
                },
                new ItemStack[]{
                        SlimefunItems.HARDENED_METAL_INGOT, SlimefunItems.ADVANCED_CIRCUIT_BOARD, SlimefunItems.HARDENED_METAL_INGOT,
                        new ItemStack(Material.BARREL), outBusT1Ref, new ItemStack(Material.BARREL),
                        SlimefunItems.HARDENED_METAL_INGOT, SlimefunItems.CARGO_OUTPUT_NODE_2, SlimefunItems.HARDENED_METAL_INGOT
                });

        SlimefunItemStack outBusT2Ref = new SlimefunItemStack(ModularModels.OUTPUT_BUS_T2, Material.BARREL, "&e&l📤 物品輸出倉 &8[T2 進階]");
        applyItemModel(outBusT2Ref, "modular/hatch_output");
        registerBusHatch(group, HatchKind.OUTPUT_BUS, HatchTier.T3, Material.SHULKER_BOX, "modular/hatch_output",
                "&c&l📤 物品輸出倉 &8[T3 終局]",
                new String[]{
                        "&7模塊化通用倉室：&f27 格&7大容量成品輸出（前置：貨運總管）",
                        "&7高速安全推送至旁貼大型儲物端點",
                        "&8直接替換原倉室原地升級"
                },
                new ItemStack[]{
                        SlimefunItems.REINFORCED_ALLOY_INGOT, SlimefunItems.ADVANCED_CIRCUIT_BOARD, SlimefunItems.REINFORCED_ALLOY_INGOT,
                        SlimefunItems.CARBON_CHUNK, outBusT2Ref, SlimefunItems.CARBON_CHUNK,
                        SlimefunItems.REINFORCED_ALLOY_INGOT, SlimefunItems.CARGO_MANAGER, SlimefunItems.REINFORCED_ALLOY_INGOT
                });

        // ===== 4. 能源輸入倉 T1 / T2 / T3（對齊能源連接器／各階電容／能源調節器） =====
        registerEnergyHatch(group, HatchTier.T1, Material.WAXED_COPPER_BULB, "modular/hatch_energy",
                "&e&l⚡ 能源輸入倉 &8[T1 低壓]",
                new String[]{
                        "&7原生接入 Slimefun 電網、EcoPower 發電與磁通輸出點",
                        "&a✦ 蓄電容量：&f2,048 J &8｜ &a最大供電：&f256 J/t",
                        "&7前置：Slimefun 能源連接器＋小型電容；可並聯累加供電上限"
                },
                new ItemStack[]{
                        casingStack, SlimefunItems.ENERGY_CONNECTOR, casingStack,
                        SlimefunItems.SMALL_CAPACITOR, SlimefunItems.BASIC_CIRCUIT_BOARD, SlimefunItems.SMALL_CAPACITOR,
                        casingStack, SlimefunItems.ELECTRIC_MOTOR, casingStack
                });

        SlimefunItemStack enT1Ref = new SlimefunItemStack(ModularModels.ENERGY_HATCH_T1, Material.WAXED_COPPER_BULB, "&e&l⚡ 能源輸入倉 &8[T1 低壓]");
        applyItemModel(enT1Ref, "modular/hatch_energy");
        registerEnergyHatch(group, HatchTier.T2, Material.REDSTONE_LAMP, "modular/hatch_energy",
                "&6&l⚡ 能源輸入倉 &8[T2 中壓]",
                new String[]{
                        "&7原生接入 Slimefun 電網與磁通輸出點",
                        "&b✦ 蓄電容量：&f16,384 J &8｜ &b最大供電：&f1,024 J/t",
                        "&7足以支撐 T1～T2 並行產線穩定運轉"
                },
                new ItemStack[]{
                        SlimefunItems.HARDENED_METAL_INGOT, SlimefunItems.MEDIUM_CAPACITOR, SlimefunItems.HARDENED_METAL_INGOT,
                        SlimefunItems.ADVANCED_CIRCUIT_BOARD, enT1Ref, SlimefunItems.ADVANCED_CIRCUIT_BOARD,
                        SlimefunItems.HARDENED_METAL_INGOT, SlimefunItems.ENERGY_CONNECTOR, SlimefunItems.HARDENED_METAL_INGOT
                });

        SlimefunItemStack enT2Ref = new SlimefunItemStack(ModularModels.ENERGY_HATCH_T2, Material.REDSTONE_LAMP, "&6&l⚡ 能源輸入倉 &8[T2 中壓]");
        applyItemModel(enT2Ref, "modular/hatch_energy");
        registerEnergyHatch(group, HatchTier.T3, Material.SEA_LANTERN, "modular/hatch_energy",
                "&b&l⚡ 能源輸入倉 &8[T3 高壓]",
                new String[]{
                        "&7終局高壓電源接入倉（前置：能源調節器＋大型電容）",
                        "&d✦ 蓄電容量：&f65,536 J &8｜ &d最大供電：&f4,096 J/t",
                        "&7專為 T3 8× 終局並行巨型工廠供電"
                },
                new ItemStack[]{
                        SlimefunItems.REINFORCED_ALLOY_INGOT, SlimefunItems.BIG_CAPACITOR, SlimefunItems.REINFORCED_ALLOY_INGOT,
                        SlimefunItems.CARBON_CHUNK, enT2Ref, SlimefunItems.CARBON_CHUNK,
                        SlimefunItems.REINFORCED_ALLOY_INGOT, SlimefunItems.ENERGY_REGULATOR, SlimefunItems.REINFORCED_ALLOY_INGOT
                });

        // ===== 5. 並行控制倉 T1 / T2 / T3（對齊貨運馬達／中高階電容） =====
        registerParallelHatch(group, HatchTier.T1, Material.IRON_BLOCK, "modular/hatch_parallel",
                "&a&l⚙ 並行控制倉 &8[T1 · 2×]",
                new String[]{
                        "&7單座工廠同時並行處理 &a2× &7組配方（單座限裝 1 個）",
                        "&c▪ 非線性熱損耗電係數：×2.2",
                        "&7支援自動組裝線、煉金發酵槽、電弧高爐與重型粉碎磨坊"
                },
                new ItemStack[]{
                        SlimefunItems.HARDENED_METAL_INGOT, SlimefunItems.CARGO_MOTOR, SlimefunItems.HARDENED_METAL_INGOT,
                        SlimefunItems.ADVANCED_CIRCUIT_BOARD, casingStack, SlimefunItems.ADVANCED_CIRCUIT_BOARD,
                        SlimefunItems.HARDENED_METAL_INGOT, SlimefunItems.ELECTRIC_MOTOR, SlimefunItems.HARDENED_METAL_INGOT
                });

        SlimefunItemStack parT1Ref = new SlimefunItemStack(ModularModels.PARALLEL_HATCH_T1, Material.IRON_BLOCK, "&a&l⚙ 並行控制倉 &8[T1 · 2×]");
        applyItemModel(parT1Ref, "modular/hatch_parallel");
        registerParallelHatch(group, HatchTier.T2, Material.GOLD_BLOCK, "modular/hatch_parallel",
                "&e&l⚙ 並行控制倉 &8[T2 · 4×]",
                new String[]{
                        "&7單座工廠同時並行處理 &e4× &7組配方（單座限裝 1 個）",
                        "&c▪ 非線性熱損耗電係數：×5.0",
                        "&7取代滿地堆疊 4 台單方塊機器，省空間且零卡服"
                },
                new ItemStack[]{
                        SlimefunItems.DAMASCUS_STEEL_INGOT, SlimefunItems.CARGO_MOTOR, SlimefunItems.DAMASCUS_STEEL_INGOT,
                        SlimefunItems.ADVANCED_CIRCUIT_BOARD, parT1Ref, SlimefunItems.ADVANCED_CIRCUIT_BOARD,
                        SlimefunItems.DAMASCUS_STEEL_INGOT, SlimefunItems.MEDIUM_CAPACITOR, SlimefunItems.DAMASCUS_STEEL_INGOT
                });

        SlimefunItemStack parT2Ref = new SlimefunItemStack(ModularModels.PARALLEL_HATCH_T2, Material.GOLD_BLOCK, "&e&l⚙ 並行控制倉 &8[T2 · 4×]");
        applyItemModel(parT2Ref, "modular/hatch_parallel");
        registerParallelHatch(group, HatchTier.T3, Material.DIAMOND_BLOCK, "modular/hatch_parallel",
                "&d&l⚙ 並行控制倉 &8[T3 · 8×]",
                new String[]{
                        "&7終局並行核心：單座同時並行處理 &d8× &7組配方（限裝 1 個）",
                        "&c▪ 非線性熱損耗電係數：×11.5（須搭高壓能源倉）",
                        "&7重型粉碎磨坊合併超頻上限鎖定於 16× 防破平衡"
                },
                new ItemStack[]{
                        SlimefunItems.REINFORCED_ALLOY_INGOT, SlimefunItems.LARGE_CAPACITOR, SlimefunItems.REINFORCED_ALLOY_INGOT,
                        SlimefunItems.CARBON_CHUNK, parT2Ref, SlimefunItems.CARBON_CHUNK,
                        SlimefunItems.REINFORCED_ALLOY_INGOT, SlimefunItems.BIG_CAPACITOR, SlimefunItems.REINFORCED_ALLOY_INGOT
                });

        // ===== 6. 流體／觸媒倉 T1 / T2 / T3（對齊流體泵／冷卻單元／加熱線圈） =====
        registerFluidHatch(group, HatchTier.T1, Material.CAULDRON, "modular/hatch_fluid",
                "&9&l💧 流體／觸媒倉 &8[T1 基礎]",
                new String[]{
                        "&7煉金槽必備＆電弧高爐選配助燃：&b8,000 mB &7液槽 ＋ &e3 格觸媒槽",
                        "&7支援水桶／水瓶／岩漿桶／牛奶桶／蜂蜜瓶／樹液灌注（前置：流體泵）",
                        "&7觸媒槽可放置烈焰粉、靈魂燈籠／靈魂營火等催化劑"
                },
                new ItemStack[]{
                        casingStack, SlimefunItems.FLUID_PUMP, casingStack,
                        new ItemStack(Material.GLASS), new ItemStack(Material.CAULDRON), new ItemStack(Material.GLASS),
                        casingStack, SlimefunItems.COPPER_INGOT, casingStack
                });

        SlimefunItemStack flT1Ref = new SlimefunItemStack(ModularModels.FLUID_HATCH_T1, Material.CAULDRON, "&9&l💧 流體／觸媒倉 &8[T1 基礎]");
        applyItemModel(flT1Ref, "modular/hatch_fluid");
        registerFluidHatch(group, HatchTier.T2, Material.CAULDRON, "modular/hatch_fluid",
                "&3&l💧 流體／觸媒倉 &8[T2 進階]",
                new String[]{
                        "&7進階流體倉：&b32,000 mB &7液槽 ＋ &e6 格觸媒槽（前置：冷卻單元）",
                        "&7支援大規模藥水釀造、酒液發酵與高爐岩漿助燃"
                },
                new ItemStack[]{
                        SlimefunItems.HARDENED_METAL_INGOT, SlimefunItems.COOLING_UNIT, SlimefunItems.HARDENED_METAL_INGOT,
                        glassStack, flT1Ref, glassStack,
                        SlimefunItems.HARDENED_METAL_INGOT, SlimefunItems.ADVANCED_CIRCUIT_BOARD, SlimefunItems.HARDENED_METAL_INGOT
                });

        SlimefunItemStack flT2Ref = new SlimefunItemStack(ModularModels.FLUID_HATCH_T2, Material.CAULDRON, "&3&l💧 流體／觸媒倉 &8[T2 進階]");
        applyItemModel(flT2Ref, "modular/hatch_fluid");
        registerFluidHatch(group, HatchTier.T3, Material.CAULDRON, "modular/hatch_fluid",
                "&b&l💧 流體／觸媒倉 &8[T3 終局]",
                new String[]{
                        "&7終局流體巨槽：&b128,000 mB &7液槽 ＋ &e9 格觸媒槽",
                        "&7滿足 T3 8× 並行煉金槽與電弧高爐長期無人值守運轉"
                },
                new ItemStack[]{
                        SlimefunItems.REINFORCED_ALLOY_INGOT, SlimefunItems.HEATING_COIL, SlimefunItems.REINFORCED_ALLOY_INGOT,
                        glassStack, flT2Ref, glassStack,
                        SlimefunItems.REINFORCED_ALLOY_INGOT, SlimefunItems.COOLING_UNIT, SlimefunItems.REINFORCED_ALLOY_INGOT
                });

        // ===== 7. 三座模塊化旗艦控制器（必吃對應黏液原版機器！） =====
        SlimefunItemStack assemblyCtrl = new SlimefunItemStack(
                ModularModels.ASSEMBLY_CONTROLLER_ID,
                Material.OBSERVER,
                "&b&l🤖 多擴充自動組裝線控制器",
                "&75×5×4 模塊化玻璃無塵自動組裝廠房之主控核心（前置：基礎自動合成機）",
                "&a✦ 中央 3×3×2 腔室須真實蓋出黏液科技工作台或電動加工機核心（專機專用）",
                "&7支援：原版工作台、增強型合成台、魔法工作台、裝甲鍛造台、高壓艙、",
                "&7古代祭壇、黏液原版＆51 擴充電動機器（繼承原階級速度與電費）",
                "&e✦ 成型觸發 Mekanism 風格掃描特效＋附加材質包 3D 裝甲覆膜",
                "&8放置於 5×5×4 前牆正中央（Y+0），右鍵開啟主控台"
        );
        applyOptionalItemModel(assemblyCtrl, "modular/controller_assembly");
        new ControllerBlock(
                group, assemblyCtrl, MachineType.ASSEMBLY_LINE,
                new ItemStack[]{
                        SlimefunItems.STEEL_INGOT, SlimefunItems.ELECTRIC_MOTOR, SlimefunItems.STEEL_INGOT,
                        SlimefunItems.BASIC_CIRCUIT_BOARD, SlimefunItems.VANILLA_AUTO_CRAFTER, SlimefunItems.BASIC_CIRCUIT_BOARD,
                        casingStack, SlimefunItems.COPPER_INGOT, casingStack
                }
        ).register(plugin);

        SlimefunItemStack alchemyCtrl = new SlimefunItemStack(
                ModularModels.ALCHEMY_CONTROLLER_ID,
                Material.BLAST_FURNACE,
                "&d&l⚗ 工業煉金與發酵蒸餾槽控制器",
                "&75×5×4 銅骨玻璃巨型反應蒸餾槽之主控核心（前置：自動釀藥機）",
                "&a✦ 3D 動態變色升降液面 ＋ 螺旋冷凝盤管 ＋ 材質包無縫裝甲覆膜",
                "&7整合：原版全藥水釀造、ExoticGarden／Gastronomicon 飲品、",
                "&7PotionExpansion／AlchimiaVitae、SlimyTreeTaps、BreweryMenu、靈魂轉化",
                "&e✦ 須安裝至少 1 個「流體／觸媒倉」，保留合理工藝時間不破壞平衡",
                "&8放置於 5×5×4 前牆正中央（Y+0），右鍵開啟主控台"
        );
        applyOptionalItemModel(alchemyCtrl, "modular/controller_alchemy");
        new ControllerBlock(
                group, alchemyCtrl, MachineType.ALCHEMY_VAT,
                new ItemStack[]{
                        SlimefunItems.COPPER_INGOT, SlimefunItems.FLUID_PUMP, SlimefunItems.COPPER_INGOT,
                        SlimefunItems.BASIC_CIRCUIT_BOARD, SlimefunItems.AUTO_BREWER, SlimefunItems.BASIC_CIRCUIT_BOARD,
                        casingStack, SlimefunItems.HEATING_COIL, casingStack
                }
        ).register(plugin);

        SlimefunItemStack blastCtrl = new SlimefunItemStack(
                ModularModels.BLAST_FURNACE_CONTROLLER_ID,
                Material.SMOKER,
                "&6&l🔥 工業電弧高爐控制器",
                "&75×5×5 煙囪式模塊化煉鋼與合金高爐之主控核心（前置：電動冶煉爐 I）",
                "&a✦ 3D 熾熱熔融鐵水池 ＋ 三電極放電棒 ＋ 煙囪火星 ＋ 材質包裝甲覆膜",
                "&7整合：Slimefun 全部 SMELTERY 合金、原版工業燒煉（1:1）、",
                "&7全服擴充合金與 SlimeTinker 熔鑄（原版↔黏液等價銅錠互通）",
                "&e✦ 選配流體倉灌岩漿：每批耗 100 mB 岩漿啟用 &61.5× 高溫助燃加速&e（沒岩漿也能純電開爐）",
                "&8放置於 5×5×5 前牆正中央（Y+0），右鍵開啟主控台"
        );
        applyOptionalItemModel(blastCtrl, "modular/controller_blast_furnace");
        new ControllerBlock(
                group, blastCtrl, MachineType.BLAST_FURNACE,
                new ItemStack[]{
                        SlimefunItems.HARDENED_METAL_INGOT, SlimefunItems.HEATING_COIL, SlimefunItems.HARDENED_METAL_INGOT,
                        SlimefunItems.BASIC_CIRCUIT_BOARD, SlimefunItems.ELECTRIC_SMELTERY, SlimefunItems.BASIC_CIRCUIT_BOARD,
                        casingStack, SlimefunItems.COOLING_UNIT, casingStack
                }
        ).register(plugin);

        // ===== 7b. 二期三座模塊化旗艦控制器（嚴格吃對應黏液原版機器前置！） =====
        SlimefunItemStack washerCtrl = new SlimefunItemStack(
                ModularModels.WASHER_CONTROLLER_ID,
                Material.CAULDRON,
                "&3&l🌊 工業離心洗礦廠控制器",
                "&75×5×4 高速水幕離心洗礦廠之主控核心（前置：電動洗礦機 I ＋ 電動淘金機 I）",
                "&a✦ 3D 高速旋轉銅鋼離心滾筒 ＋ 水霧粒子 ＋ 材質包無縫裝甲覆膜",
                "&7嚴格忠於 Slimefun 原版機率：篩礦→9種粉＋石塊、礫石→淘金盤、靈魂沙→地獄淘金盤",
                "&e✦ 須安裝流體倉灌清水（50 mB/批），主控台可選開「礫石直洗礦粉」兩段合一（2×水電）",
                "&8放置於 5×5×4 前牆正中央（Y+0），右鍵開啟主控台"
        );
        applyOptionalItemModel(washerCtrl, "modular/controller_washer");
        new ControllerBlock(
                group, washerCtrl, MachineType.ORE_WASHER,
                new ItemStack[]{
                        SlimefunItems.STEEL_INGOT, SlimefunItems.FLUID_PUMP, SlimefunItems.STEEL_INGOT,
                        SlimefunItems.ELECTRIC_DUST_WASHER, SlimefunItems.BASIC_CIRCUIT_BOARD, SlimefunItems.ELECTRIC_GOLD_PAN,
                        casingStack, SlimefunItems.ELECTRIC_MOTOR, casingStack
                }
        ).register(plugin);

        SlimefunItemStack greenhouseCtrl = new SlimefunItemStack(
                ModularModels.GREENHOUSE_CONTROLLER_ID,
                Material.MOSS_BLOCK,
                "&a&l🌱 巨型無塵水培溫室控制器",
                "&75×5×5 全採光天窗無塵水培溫室之主控核心（前置：作物生長加速器 I ＋ 流體泵）",
                "&a✦ 內建 4 格「栽培母株鎖定槽」（不消耗母株、同時收成全部已裝品種）",
                "&7深度整合 ExoticGarden 果樹／Gastronomicon 食材／FlowerPower 花朵／SlimyTreeTaps 樹液",
                "&e✦ 強制須裝流體倉灌清水（100 mB/株）；觸媒槽放骨粉享 &61.5× 生長加速",
                "&8放置於 5×5×5 前牆正中央（Y+0），右鍵開啟主控台"
        );
        applyOptionalItemModel(greenhouseCtrl, "modular/controller_greenhouse");
        new ControllerBlock(
                group, greenhouseCtrl, MachineType.HYDROPONIC_GREENHOUSE,
                new ItemStack[]{
                        SlimefunItems.HARDENED_METAL_INGOT, SlimefunItems.FLUID_PUMP, SlimefunItems.HARDENED_METAL_INGOT,
                        glassStack, SlimefunItems.CROP_GROWTH_ACCELERATOR, glassStack,
                        casingStack, SlimefunItems.ADVANCED_CIRCUIT_BOARD, casingStack
                }
        ).register(plugin);

        SlimefunItemStack soulCtrl = new SlimefunItemStack(
                ModularModels.SOUL_SIMULATOR_CONTROLLER_ID,
                Material.SOUL_LANTERN,
                "&5&l👻 電磁靈魂模擬塔控制器",
                "&75×5×5 零實體高壓電磁拘束模擬塔之主控核心（前置：修復刷怪籠 ＋ 強化合金）",
                "&a✦ 內建 1 格「靈魂核心鎖定槽」（不消耗，相容滿階 SoulJar 與電動／強化刷怪籠）",
                "&7中央懸浮 3D 全息怪物投影＋雙向電磁拘束環，零實體零卡服產出原版掉落與經驗瓶",
                "&c✦ 依怪物危險度分級收高額電費（220～1600 J/s），嚴格禁用 Boss 且不吃掠奪加成",
                "&8放置於 5×5×5 前牆正中央（Y+0），右鍵開啟主控台"
        );
        applyOptionalItemModel(soulCtrl, "modular/controller_soul_simulator");
        new ControllerBlock(
                group, soulCtrl, MachineType.SOUL_SIMULATOR,
                new ItemStack[]{
                        SlimefunItems.REINFORCED_ALLOY_INGOT, SlimefunItems.ADVANCED_CIRCUIT_BOARD, SlimefunItems.REINFORCED_ALLOY_INGOT,
                        SlimefunItems.CARBON_CHUNK, SlimefunItems.REPAIRED_SPAWNER, SlimefunItems.CARBON_CHUNK,
                        casingStack, SlimefunItems.BIG_CAPACITOR, casingStack
                }
        ).register(plugin);

        // ===== 8. 三座 /ponder 3D 教學藍圖 =====
        SlimefunItemStack assemblyRigStack = new SlimefunItemStack(
                ModularModels.ASSEMBLY_RIG_ID,
                Material.CRAFTING_TABLE,
                "&b&l🤖 模塊化自動組裝線 &8(5×5×4 參考藍圖)",
                "&7點擊展開查看 5×5×4 無塵廠房逐層建造圖",
                "&7輸入 &b/ponder &7開啟 3D 逐格動態組裝教學",
                "&a✦ 外牆非四角柱之機械外殼皆可自由替換為倉室！"
        );
        applyItemModel(assemblyRigStack, "modular/controller_assembly");
        new ModularRigMultiblock(
                plugin, group, assemblyRigStack,
                ModularStructureScanner.buildAssemblyMultiblockStructure()
        ).register(plugin);

        SlimefunItemStack alchemyRigStack = new SlimefunItemStack(
                ModularModels.ALCHEMY_RIG_ID,
                Material.BREWING_STAND,
                "&d&l⚗ 工業煉金與發酵蒸餾槽 &8(5×5×4 參考藍圖)",
                "&7點擊展開查看 5×5×4 銅骨玻璃巨槽逐層建造圖",
                "&7輸入 &b/ponder &7開啟 3D 逐格動態組裝教學",
                "&a✦ 外牆非四角柱之機械外殼皆可自由替換為倉室！"
        );
        applyItemModel(alchemyRigStack, "modular/controller_alchemy");
        new ModularRigMultiblock(
                plugin, group, alchemyRigStack,
                ModularStructureScanner.buildAlchemyMultiblockStructure()
        ).register(plugin);

        SlimefunItemStack blastRigStack = new SlimefunItemStack(
                ModularModels.BLAST_FURNACE_RIG_ID,
                Material.BLAST_FURNACE,
                "&6&l🔥 工業電弧高爐 &8(5×5×5 煙囪式參考藍圖)",
                "&7點擊展開查看 5×5×5 煙囪高爐逐層建造圖",
                "&7輸入 &b/ponder &7開啟 3D 逐格動態組裝教學",
                "&a✦ 流體倉選配（灌岩漿啟用 1.5× 高溫助燃），外牆外殼皆可自由換倉室！"
        );
        applyItemModel(blastRigStack, "modular/controller_blast_furnace");
        new ModularRigMultiblock(
                plugin, group, blastRigStack,
                ModularStructureScanner.buildBlastFurnaceMultiblockStructure()
        ).register(plugin);

        SlimefunItemStack washerRigStack = new SlimefunItemStack(
                ModularModels.WASHER_RIG_ID,
                Material.CAULDRON,
                "&3&l🌊 工業離心洗礦廠 &8(5×5×4 參考藍圖)",
                "&7點擊展開查看 5×5×4 高速離心洗礦廠逐層建造圖",
                "&7輸入 &b/ponder &7開啟 3D 逐格動態組裝教學",
                "&a✦ 必裝流體倉灌清水，外牆非四角柱之機械外殼皆可自由換倉室！"
        );
        applyItemModel(washerRigStack, "modular/controller_washer");
        new ModularRigMultiblock(
                plugin, group, washerRigStack,
                ModularStructureScanner.buildWasherMultiblockStructure()
        ).register(plugin);

        SlimefunItemStack greenhouseRigStack = new SlimefunItemStack(
                ModularModels.GREENHOUSE_RIG_ID,
                Material.MOSS_BLOCK,
                "&a&l🌱 巨型無塵水培溫室 &8(5×5×5 參考藍圖)",
                "&7點擊展開查看 5×5×5 全採光無塵溫室逐層建造圖",
                "&7輸入 &b/ponder &7開啟 3D 逐格動態組裝教學",
                "&a✦ 必裝流體倉灌水（免輸入倉，母株直接放控制器），外殼皆可自由換倉室！"
        );
        applyItemModel(greenhouseRigStack, "modular/controller_greenhouse");
        new ModularRigMultiblock(
                plugin, group, greenhouseRigStack,
                ModularStructureScanner.buildGreenhouseMultiblockStructure()
        ).register(plugin);

        SlimefunItemStack soulRigStack = new SlimefunItemStack(
                ModularModels.SOUL_SIMULATOR_RIG_ID,
                Material.SOUL_LANTERN,
                "&5&l👻 電磁靈魂模擬塔 &8(5×5×5 參考藍圖)",
                "&7點擊展開查看 5×5×5 高壓電磁拘束塔逐層建造圖",
                "&7輸入 &b/ponder &7開啟 3D 逐格動態組裝教學",
                "&a✦ 免輸入倉與流體倉，建議並聯多顆高壓能源倉支撐菁英生物模擬！"
        );
        applyItemModel(soulRigStack, "modular/controller_soul_simulator");
        new ModularRigMultiblock(
                plugin, group, soulRigStack,
                ModularStructureScanner.buildSoulSimulatorMultiblockStructure()
        ).register(plugin);

        // ===== 9. SlimeAE 專屬三款模塊化 ME 倉室（僅於伺服器安裝 SlimeAEPlugin 時註冊） =====
        if (SlimeAEBridge.isSlimeAEEnabled()) {
            registerSlimeAEMeHatches(group, casingStack);
        }

        registered = true;
    }

    private void registerSlimeAEMeHatches(ItemGroup group, SlimefunItemStack casingStack) {
        ItemStack meInterface = slimeAEOrFallback(SlimeAEBridge.ID_ME_INTERFACE, SlimefunItems.CARGO_MANAGER);
        ItemStack meImport = slimeAEOrFallback(SlimeAEBridge.ID_ME_IMPORT_BUS, SlimefunItems.CARGO_INPUT_NODE);
        ItemStack meExport = slimeAEOrFallback(SlimeAEBridge.ID_ME_EXPORT_BUS, SlimefunItems.CARGO_OUTPUT_NODE_2);
        ItemStack mePattern = slimeAEOrFallback(SlimeAEBridge.ID_ME_PATTERN_INTERFACE, SlimefunItems.CARGO_MANAGER);
        ItemStack allocator = slimeAEOrFallback(SlimeAEBridge.ID_COOKING_ALLOCATOR, SlimefunItems.CARGO_MOTOR);

        SlimefunItemStack meInStack = new SlimefunItemStack(
                ModularModels.ME_INPUT_HATCH_ID,
                Material.LIGHT_BLUE_CONCRETE,
                "&b&l📥 ME 輸入倉 &8[SlimeAE 智慧直連]",
                "&7模塊化專屬 AE2 倉室：裝在廠房牆上，外貼 ME 線纜／介面即直連 ME 硬碟",
                "&a✦ GTCEu 智慧按需拉料：開工時依記憶槽配方精準從 ME 抽剛好數量原料",
                "&7嚴格尊重 AE2：須連接具備真實存儲元件與控制器的活躍 ME 網路",
                "&8右鍵查看 ME 連線狀態與 9 格緩衝槽"
        );
        applyItemModel(meInStack, "modular/hatch_me_input");
        new GenericHatchBlock(group, meInStack, HatchKind.ME_INPUT_HATCH, HatchTier.T3, new ItemStack[]{
                SlimefunItems.REINFORCED_ALLOY_INGOT, meImport, SlimefunItems.REINFORCED_ALLOY_INGOT,
                casingStack, meInterface, casingStack,
                SlimefunItems.REINFORCED_ALLOY_INGOT, SlimefunItems.ADVANCED_CIRCUIT_BOARD, SlimefunItems.REINFORCED_ALLOY_INGOT
        }).register(plugin);

        SlimefunItemStack meOutStack = new SlimefunItemStack(
                ModularModels.ME_OUTPUT_HATCH_ID,
                Material.PURPLE_CONCRETE,
                "&d&l📤 ME 輸出倉 &8[SlimeAE 零延遲直寫]",
                "&7模塊化專屬 AE2 倉室：裝在廠房牆上，外貼 ME 線纜／介面即直連 ME 硬碟",
                "&d✦ 廠房所有產物直接秒寫入 ME 硬碟網，零中轉箱、不卡服",
                "&7ME 硬碟滿載或斷線時安全停留在 9 格保護緩衝槽，絕不吞料",
                "&8右鍵查看 ME 連線狀態與 9 格保護緩衝"
        );
        applyItemModel(meOutStack, "modular/hatch_me_output");
        new GenericHatchBlock(group, meOutStack, HatchKind.ME_OUTPUT_HATCH, HatchTier.T3, new ItemStack[]{
                SlimefunItems.REINFORCED_ALLOY_INGOT, meExport, SlimefunItems.REINFORCED_ALLOY_INGOT,
                casingStack, meInterface, casingStack,
                SlimefunItems.REINFORCED_ALLOY_INGOT, SlimefunItems.ADVANCED_CIRCUIT_BOARD, SlimefunItems.REINFORCED_ALLOY_INGOT
        }).register(plugin);

        SlimefunItemStack mePatStack = new SlimefunItemStack(
                ModularModels.ME_PATTERN_HATCH_ID,
                Material.CYAN_CONCRETE,
                "&3&l⚡ ME 樣板聯動倉 &8[SlimeAE 自動合成驅動]",
                "&7模塊化 AE2 自動合成核心：同時滿足輸入倉＋輸出倉資格！",
                "&b✦ 將 SlimeAE「ME 樣板供應器」＋「合成發料器（CookingAllocator）」指向此倉",
                "&a✦ 在 ME 終端下單合成 → 自動驅動電弧高爐／組裝線／煉金槽並行加工 → 成品自動回 ME！",
                "&8上排 9 格為進料 INSERT 槽、下排 9 格為成品 WITHDRAW 槽"
        );
        applyItemModel(mePatStack, "modular/hatch_me_pattern");
        new MEPatternHatchBlock(group, mePatStack, new ItemStack[]{
                SlimefunItems.REINFORCED_ALLOY_INGOT, mePattern, SlimefunItems.REINFORCED_ALLOY_INGOT,
                casingStack, allocator, casingStack,
                SlimefunItems.REINFORCED_ALLOY_INGOT, SlimefunItems.ADVANCED_CIRCUIT_BOARD, SlimefunItems.REINFORCED_ALLOY_INGOT
        }).register(plugin);
    }

    private static ItemStack slimeAEOrFallback(String slimeAEId, ItemStack fallback) {
        ItemStack found = SlimeAEBridge.createSlimeAEItem(slimeAEId, 1);
        return found != null ? found : fallback;
    }

    private void applyOptionalItemModel(ItemStack stack, String modelPath) {
        applyItemModel(stack, modelPath);
    }

    private static void applyItemModel(ItemStack stack, String modelPath) {
        ItemMeta meta = stack.getItemMeta();
        if (meta != null) {
            meta.setItemModel(new NamespacedKey("sfutilitybridge", modelPath));
            stack.setItemMeta(meta);
        }
    }

    private void registerBusHatch(
            ItemGroup group, HatchKind kind, HatchTier tier, Material mat, String modelPath,
            String name, String[] lore, ItemStack[] recipe
    ) {
        SlimefunItemStack stack = new SlimefunItemStack(ModularModels.hatchIdOf(kind, tier), mat, name, lore);
        applyOptionalItemModel(stack, modelPath);
        new GenericHatchBlock(group, stack, kind, tier, recipe).register(plugin);
    }

    private void registerParallelHatch(
            ItemGroup group, HatchTier tier, Material mat, String modelPath,
            String name, String[] lore, ItemStack[] recipe
    ) {
        SlimefunItemStack stack = new SlimefunItemStack(ModularModels.hatchIdOf(HatchKind.PARALLEL_HATCH, tier), mat, name, lore);
        applyOptionalItemModel(stack, modelPath);
        new GenericHatchBlock(group, stack, HatchKind.PARALLEL_HATCH, tier, recipe).register(plugin);
    }

    private void registerFluidHatch(
            ItemGroup group, HatchTier tier, Material mat, String modelPath,
            String name, String[] lore, ItemStack[] recipe
    ) {
        SlimefunItemStack stack = new SlimefunItemStack(ModularModels.hatchIdOf(HatchKind.FLUID_HATCH, tier), mat, name, lore);
        applyOptionalItemModel(stack, modelPath);
        new GenericHatchBlock(group, stack, HatchKind.FLUID_HATCH, tier, recipe).register(plugin);
    }

    private void registerEnergyHatch(
            ItemGroup group, HatchTier tier, Material mat, String modelPath,
            String name, String[] lore, ItemStack[] recipe
    ) {
        SlimefunItemStack stack = new SlimefunItemStack(ModularModels.hatchIdOf(HatchKind.ENERGY_HATCH, tier), mat, name, lore);
        applyOptionalItemModel(stack, modelPath);
        EnergyHatchBlock blk = new EnergyHatchBlock(group, stack, tier, recipe);
        blk.register(plugin);
        energyHatchBlocks.put(tier, blk);
    }

    private final class ControllerBlock extends SlimefunItem {
        private final MachineType machineType;

        private ControllerBlock(ItemGroup group, SlimefunItemStack item, MachineType machineType, ItemStack[] recipe) {
            super(group, item, RecipeType.ENHANCED_CRAFTING_TABLE, recipe);
            this.machineType = machineType;

            addItemHandler(new BlockPlaceHandler(false) {
                @Override
                public void onPlayerPlace(@NotNull BlockPlaceEvent event) {
                    if (!manager.canPlaceController(event.getPlayer(), event.getBlockPlaced(), machineType)) {
                        event.setCancelled(true);
                        return;
                    }
                    manager.handleControllerPlaced(event.getPlayer(), event.getBlockPlaced(), machineType);
                }
            });

            addItemHandler(new BlockBreakHandler(false, false) {
                @Override
                public void onPlayerBreak(@NotNull BlockBreakEvent event, @NotNull ItemStack item, @NotNull List<ItemStack> drops) {
                    if (!manager.canBreakController(event.getPlayer(), event.getBlock())) {
                        event.setCancelled(true);
                        return;
                    }
                    manager.handleControllerBroken(event.getBlock(), event.getPlayer());
                }
            });

            addItemHandler((BlockUseHandler) event -> {
                Player player = event.getPlayer();
                Optional<Block> opt = event.getClickedBlock();
                if (opt.isEmpty()) return;
                if (player.isSneaking()) return;
                event.cancel();
                manager.handleControllerInteract(player, opt.get());
            });
        }
    }

    private final class MEPatternHatchBlock extends SlimefunItem {
        private MEPatternHatchBlock(ItemGroup group, SlimefunItemStack item, ItemStack[] recipe) {
            super(group, item, RecipeType.ENHANCED_CRAFTING_TABLE, recipe);

            new BlockMenuPreset(ModularModels.ME_PATTERN_HATCH_ID, "&3&l⚡ ME 樣板聯動倉 &8(INSERT / WITHDRAW)") {
                @Override
                public void init() {
                    ItemStack sep = ChestMenuUtils.getBackground();
                    for (int s : ME_PATTERN_BORDER_SLOTS) {
                        addItem(s, sep, ChestMenuUtils.getEmptyClickHandler());
                    }
                    ItemStack info = new ItemStack(Material.CYAN_STAINED_GLASS_PANE);
                    ItemMeta meta = info.getItemMeta();
                    if (meta != null) {
                        meta.displayName(com.kubryan.sfutilitybridge.gui.BaseMenu.colorizeItemText("&b&l⚡ SlimeAE 樣板自動合成橋接"));
                        meta.lore(List.of(
                                "&7上排 9 格（0～8）：&aINSERT 進料槽（CookingAllocator 發料）",
                                "&7下排 9 格（18～26）：&dWITHDRAW 成品槽（自動回收至 ME 網）",
                                "&8不需於主控台預設記憶槽，自動匹配該廠房全部合法配方！"
                        ).stream().map(com.kubryan.sfutilitybridge.gui.BaseMenu::colorizeItemText).toList());
                        info.setItemMeta(meta);
                    }
                    addItem(13, info, ChestMenuUtils.getEmptyClickHandler());
                }

                @Override
                public boolean canOpen(@NotNull Block b, @NotNull Player p) {
                    ModularHatchRecord h = manager.getHatch(ModularModels.blockKey(b.getWorld().getName(), b.getX(), b.getY(), b.getZ()));
                    return h == null || manager.canOperate(p, h.ownerUuid(), b.getLocation());
                }

                @Override
                public int[] getSlotsAccessedByItemTransport(ItemTransportFlow flow) {
                    return flow == ItemTransportFlow.INSERT ? ME_PATTERN_INPUT_SLOTS : ME_PATTERN_OUTPUT_SLOTS;
                }
            };

            addItemHandler(new BlockPlaceHandler(false) {
                @Override
                public void onPlayerPlace(@NotNull BlockPlaceEvent event) {
                    if (!manager.canPlaceHatch(event.getPlayer(), event.getBlockPlaced())) {
                        event.setCancelled(true);
                        return;
                    }
                    manager.handleHatchPlaced(event.getPlayer(), event.getBlockPlaced(), HatchKind.ME_PATTERN_HATCH, HatchTier.T3);
                }
            });

            addItemHandler(new BlockBreakHandler(false, false) {
                @Override
                public void onPlayerBreak(@NotNull BlockBreakEvent event, @NotNull ItemStack broken, @NotNull List<ItemStack> drops) {
                    if (!manager.canBreakHatch(event.getPlayer(), event.getBlock())) {
                        event.setCancelled(true);
                        return;
                    }
                    BlockMenu menu = BlockStorage.getInventory(event.getBlock());
                    if (menu != null) {
                        menu.dropItems(event.getBlock().getLocation(), ME_PATTERN_INPUT_SLOTS);
                        menu.dropItems(event.getBlock().getLocation(), ME_PATTERN_OUTPUT_SLOTS);
                    }
                    manager.handleHatchBroken(event.getBlock(), event.getPlayer());
                }
            });
        }
    }

    private final class GenericHatchBlock extends SlimefunItem {
        private GenericHatchBlock(ItemGroup group, SlimefunItemStack item, HatchKind kind, HatchTier tier, ItemStack[] recipe) {
            super(group, item, RecipeType.ENHANCED_CRAFTING_TABLE, recipe);
            attachHatchHandlers(this, kind, tier);
        }
    }

    private final class EnergyHatchBlock extends SlimefunItem implements EnergyNetComponent {
        private final HatchTier tier;

        private EnergyHatchBlock(ItemGroup group, SlimefunItemStack item, HatchTier tier, ItemStack[] recipe) {
            super(group, item, RecipeType.ENHANCED_CRAFTING_TABLE, recipe);
            this.tier = tier;
            attachHatchHandlers(this, HatchKind.ENERGY_HATCH, tier);
        }

        @Override
        public @NotNull EnergyNetComponentType getEnergyComponentType() {
            return EnergyNetComponentType.CONSUMER;
        }

        @Override
        public int getCapacity() {
            return tier.energyCapacity();
        }
    }

    private void attachHatchHandlers(SlimefunItem item, HatchKind kind, HatchTier tier) {
        item.addItemHandler(new BlockPlaceHandler(false) {
            @Override
            public void onPlayerPlace(@NotNull BlockPlaceEvent event) {
                if (!manager.canPlaceHatch(event.getPlayer(), event.getBlockPlaced())) {
                    event.setCancelled(true);
                    return;
                }
                manager.handleHatchPlaced(event.getPlayer(), event.getBlockPlaced(), kind, tier);
            }
        });

        item.addItemHandler(new BlockBreakHandler(false, false) {
            @Override
            public void onPlayerBreak(@NotNull BlockBreakEvent event, @NotNull ItemStack broken, @NotNull List<ItemStack> drops) {
                if (!manager.canBreakHatch(event.getPlayer(), event.getBlock())) {
                    event.setCancelled(true);
                    return;
                }
                manager.handleHatchBroken(event.getBlock(), event.getPlayer());
            }
        });

        item.addItemHandler((BlockUseHandler) event -> {
            Player player = event.getPlayer();
            Optional<Block> opt = event.getClickedBlock();
            if (opt.isEmpty()) return;
            if (player.isSneaking()) return;
            event.cancel();
            manager.handleHatchInteract(player, opt.get());
        });
    }

    private final class ModularRigMultiblock extends AbstractSFUMultiblock {
        private ModularRigMultiblock(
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
            manager.handleControllerInteract(player, triggerBlock);
        }
    }
}
