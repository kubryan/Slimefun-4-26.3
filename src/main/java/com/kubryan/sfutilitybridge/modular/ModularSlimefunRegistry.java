package com.kubryan.sfutilitybridge.modular;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.modular.ModularModels.HatchKind;
import com.kubryan.sfutilitybridge.modular.ModularModels.HatchTier;
import com.kubryan.sfutilitybridge.modular.ModularModels.MachineType;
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
import org.bukkit.Location;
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
 * 模塊化工業機械系統 Slimefun 物品註冊器（歸屬 {@code #13 HEAVY_INDUSTRY} 重工實景工廠）：
 * <ul>
 *     <li>2 款共用骨架：工業機械外殼（一次產 8 塊，EcoPower 前期友善）、強化工業觀察玻璃（一次產 8 塊）。</li>
 *     <li>5 類 × 3 階共 15 款通用倉室（輸入倉、輸出倉、能源倉、並行倉、流體／觸媒倉）。</li>
 *     <li>2 款旗艦控制器（多擴充自動組裝線控制器、工業煉金與發酵蒸餾槽控制器）＋ 2 座 {@code /ponder} 3D 藍圖。</li>
 * </ul>
 */
public final class ModularSlimefunRegistry {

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

        // ===== 1. 共用結構骨架（一次合成 8 塊，讓 2 人服電力前期順手蓋廠房） =====
        SlimefunItemStack casingStack = new SlimefunItemStack(
                ModularModels.CASING_ID,
                Material.DEEPSLATE_TILES,
                "&7&l🧱 工業機械外殼",
                "&7SFU 模塊化工業機械系統共用外牆方塊",
                "&7適用於自動組裝線、煉金發酵槽與重型粉碎磨坊底座",
                "&a✦ 廠房非四角柱位置的任意外殼皆可自由換裝倉室"
        );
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
                "&7透視內部核心工作台、3D 機械臂與變色液面動畫",
                "&7同時隔絕誤觸內部黏液工作台"
        );
        new SlimefunItem(
                group, glassStack, RecipeType.ENHANCED_CRAFTING_TABLE,
                new ItemStack[]{
                        new ItemStack(Material.GLASS), SlimefunItems.STEEL_INGOT, new ItemStack(Material.GLASS),
                        SlimefunItems.STEEL_INGOT, new ItemStack(Material.GLASS), SlimefunItems.STEEL_INGOT,
                        new ItemStack(Material.GLASS), SlimefunItems.STEEL_INGOT, new ItemStack(Material.GLASS)
                },
                new SlimefunItemStack(glassStack, 8)
        ).register(plugin);

        // ===== 2. 物品輸入倉 T1 / T2 / T3 =====
        registerBusHatch(group, HatchKind.INPUT_BUS, HatchTier.T1, Material.CHEST,
                "&a&l📥 物品輸入倉 &8[T1 基礎]",
                new String[]{
                        "&7模塊化通用倉室：&f9 格&7進料暫存",
                        "&7可手動放料、接漏斗，或自動抽取旁貼箱子／蓬鬆木桶／無盡儲存",
                        "&8右鍵開啟倉室介面；任意外殼槽位皆可安裝"
                },
                new ItemStack[]{
                        casingStack, new ItemStack(Material.HOPPER), casingStack,
                        new ItemStack(Material.CHEST), SlimefunItems.BASIC_CIRCUIT_BOARD, new ItemStack(Material.CHEST),
                        casingStack, SlimefunItems.STEEL_INGOT, casingStack
                });

        SlimefunItemStack inBusT1Ref = new SlimefunItemStack(ModularModels.INPUT_BUS_T1, Material.CHEST, "&a&l📥 物品輸入倉 &8[T1 基礎]");
        registerBusHatch(group, HatchKind.INPUT_BUS, HatchTier.T2, Material.CHEST,
                "&b&l📥 物品輸入倉 &8[T2 進階]",
                new String[]{
                        "&7模塊化通用倉室：&f18 格&7進料暫存",
                        "&7自動抽取旁貼原版箱／蓬鬆木桶／無盡儲存／量子儲存",
                        "&8直接替換原外殼或 T1 倉室，不需拆廠"
                },
                new ItemStack[]{
                        SlimefunItems.HARDENED_METAL_INGOT, new ItemStack(Material.HOPPER), SlimefunItems.HARDENED_METAL_INGOT,
                        new ItemStack(Material.CHEST), inBusT1Ref, new ItemStack(Material.CHEST),
                        SlimefunItems.HARDENED_METAL_INGOT, SlimefunItems.ADVANCED_CIRCUIT_BOARD, SlimefunItems.HARDENED_METAL_INGOT
                });

        SlimefunItemStack inBusT2Ref = new SlimefunItemStack(ModularModels.INPUT_BUS_T2, Material.CHEST, "&b&l📥 物品輸入倉 &8[T2 進階]");
        registerBusHatch(group, HatchKind.INPUT_BUS, HatchTier.T3, Material.ENDER_CHEST,
                "&d&l📥 物品輸入倉 &8[T3 終局]",
                new String[]{
                        "&7模塊化通用倉室：&f27 格&7大容量進料暫存",
                        "&7自動抽取旁貼大型儲物端點，滿足終局多配方並行",
                        "&8直接替換原倉室原地升級"
                },
                new ItemStack[]{
                        SlimefunItems.REINFORCED_ALLOY_INGOT, SlimefunItems.ELECTRO_MAGNET, SlimefunItems.REINFORCED_ALLOY_INGOT,
                        SlimefunItems.CARBON_CHUNK, inBusT2Ref, SlimefunItems.CARBON_CHUNK,
                        SlimefunItems.REINFORCED_ALLOY_INGOT, SlimefunItems.ADVANCED_CIRCUIT_BOARD, SlimefunItems.REINFORCED_ALLOY_INGOT
                });

        // ===== 3. 物品輸出倉 T1 / T2 / T3 =====
        registerBusHatch(group, HatchKind.OUTPUT_BUS, HatchTier.T1, Material.BARREL,
                "&6&l📤 物品輸出倉 &8[T1 基礎]",
                new String[]{
                        "&7模塊化通用倉室：&f9 格&7成品輸出",
                        "&7自動四階段安全推送至旁貼原版箱／蓬鬆木桶／無盡儲存",
                        "&8滿倉時控制器安全暫停，絕不吞料或虛空銷毀"
                },
                new ItemStack[]{
                        casingStack, SlimefunItems.STEEL_INGOT, casingStack,
                        new ItemStack(Material.BARREL), SlimefunItems.BASIC_CIRCUIT_BOARD, new ItemStack(Material.BARREL),
                        casingStack, new ItemStack(Material.HOPPER), casingStack
                });

        SlimefunItemStack outBusT1Ref = new SlimefunItemStack(ModularModels.OUTPUT_BUS_T1, Material.BARREL, "&6&l📤 物品輸出倉 &8[T1 基礎]");
        registerBusHatch(group, HatchKind.OUTPUT_BUS, HatchTier.T2, Material.BARREL,
                "&e&l📤 物品輸出倉 &8[T2 進階]",
                new String[]{
                        "&7模塊化通用倉室：&f18 格&7成品輸出",
                        "&7高速安全推送至旁貼蓬鬆木桶／無盡儲存／量子儲存",
                        "&8直接替換原外殼或 T1 倉室，不需拆廠"
                },
                new ItemStack[]{
                        SlimefunItems.HARDENED_METAL_INGOT, SlimefunItems.ADVANCED_CIRCUIT_BOARD, SlimefunItems.HARDENED_METAL_INGOT,
                        new ItemStack(Material.BARREL), outBusT1Ref, new ItemStack(Material.BARREL),
                        SlimefunItems.HARDENED_METAL_INGOT, new ItemStack(Material.HOPPER), SlimefunItems.HARDENED_METAL_INGOT
                });

        SlimefunItemStack outBusT2Ref = new SlimefunItemStack(ModularModels.OUTPUT_BUS_T2, Material.BARREL, "&e&l📤 物品輸出倉 &8[T2 進階]");
        registerBusHatch(group, HatchKind.OUTPUT_BUS, HatchTier.T3, Material.SHULKER_BOX,
                "&c&l📤 物品輸出倉 &8[T3 終局]",
                new String[]{
                        "&7模塊化通用倉室：&f27 格&7大容量成品輸出",
                        "&7高速安全推送至旁貼大型儲物端點",
                        "&8直接替換原倉室原地升級"
                },
                new ItemStack[]{
                        SlimefunItems.REINFORCED_ALLOY_INGOT, SlimefunItems.ADVANCED_CIRCUIT_BOARD, SlimefunItems.REINFORCED_ALLOY_INGOT,
                        SlimefunItems.CARBON_CHUNK, outBusT2Ref, SlimefunItems.CARBON_CHUNK,
                        SlimefunItems.REINFORCED_ALLOY_INGOT, SlimefunItems.ELECTRO_MAGNET, SlimefunItems.REINFORCED_ALLOY_INGOT
                });

        // ===== 4. 能源輸入倉 T1 / T2 / T3（原生 EnergyNetComponent CONSUMER） =====
        registerEnergyHatch(group, HatchTier.T1, Material.WAXED_COPPER_BULB,
                "&e&l⚡ 能源輸入倉 &8[T1 低壓]",
                new String[]{
                        "&7原生接入 Slimefun 電網、EcoPower 發電與磁通輸出點",
                        "&a✦ 蓄電容量：&f2,048 J &8｜ &a最大供電：&f256 J/t",
                        "&7可並聯多顆能源倉累加供電上限"
                },
                new ItemStack[]{
                        casingStack, SlimefunItems.COPPER_INGOT, casingStack,
                        SlimefunItems.SMALL_CAPACITOR, SlimefunItems.BASIC_CIRCUIT_BOARD, SlimefunItems.SMALL_CAPACITOR,
                        casingStack, SlimefunItems.ELECTRIC_MOTOR, casingStack
                });

        SlimefunItemStack enT1Ref = new SlimefunItemStack(ModularModels.ENERGY_HATCH_T1, Material.WAXED_COPPER_BULB, "&e&l⚡ 能源輸入倉 &8[T1 低壓]");
        registerEnergyHatch(group, HatchTier.T2, Material.REDSTONE_LAMP,
                "&6&l⚡ 能源輸入倉 &8[T2 中壓]",
                new String[]{
                        "&7原生接入 Slimefun 電網與磁通輸出點",
                        "&b✦ 蓄電容量：&f16,384 J &8｜ &b最大供電：&f1,024 J/t",
                        "&7足以支撐 T1～T2 並行產線穩定運轉"
                },
                new ItemStack[]{
                        SlimefunItems.HARDENED_METAL_INGOT, SlimefunItems.MEDIUM_CAPACITOR, SlimefunItems.HARDENED_METAL_INGOT,
                        SlimefunItems.ADVANCED_CIRCUIT_BOARD, enT1Ref, SlimefunItems.ADVANCED_CIRCUIT_BOARD,
                        SlimefunItems.HARDENED_METAL_INGOT, SlimefunItems.ELECTRIC_MOTOR, SlimefunItems.HARDENED_METAL_INGOT
                });

        SlimefunItemStack enT2Ref = new SlimefunItemStack(ModularModels.ENERGY_HATCH_T2, Material.REDSTONE_LAMP, "&6&l⚡ 能源輸入倉 &8[T2 中壓]");
        registerEnergyHatch(group, HatchTier.T3, Material.SEA_LANTERN,
                "&b&l⚡ 能源輸入倉 &8[T3 高壓]",
                new String[]{
                        "&7終局高壓電源接入倉（原生 EnergyNet + 磁通網路）",
                        "&d✦ 蓄電容量：&f65,536 J &8｜ &d最大供電：&f4,096 J/t",
                        "&7專為 T3 8× 終局並行巨型工廠供電"
                },
                new ItemStack[]{
                        SlimefunItems.REINFORCED_ALLOY_INGOT, SlimefunItems.BIG_CAPACITOR, SlimefunItems.REINFORCED_ALLOY_INGOT,
                        SlimefunItems.CARBON_CHUNK, enT2Ref, SlimefunItems.CARBON_CHUNK,
                        SlimefunItems.REINFORCED_ALLOY_INGOT, SlimefunItems.ELECTRIC_MOTOR, SlimefunItems.REINFORCED_ALLOY_INGOT
                });

        // ===== 5. 並行控制倉 T1 / T2 / T3（單座限裝 1 個，非線性電費溢價） =====
        registerParallelHatch(group, HatchTier.T1, Material.IRON_BLOCK,
                "&a&l⚙ 並行控制倉 &8[T1 · 2×]",
                new String[]{
                        "&7單座工廠同時並行處理 &a2× &7組配方（單座限裝 1 個）",
                        "&c▪ 非線性熱損耗電係數：×2.2",
                        "&7支援自動組裝線、煉金發酵槽與重型粉碎磨坊"
                },
                new ItemStack[]{
                        SlimefunItems.HARDENED_METAL_INGOT, SlimefunItems.ELECTRIC_MOTOR, SlimefunItems.HARDENED_METAL_INGOT,
                        SlimefunItems.ADVANCED_CIRCUIT_BOARD, casingStack, SlimefunItems.ADVANCED_CIRCUIT_BOARD,
                        SlimefunItems.HARDENED_METAL_INGOT, SlimefunItems.ELECTRO_MAGNET, SlimefunItems.HARDENED_METAL_INGOT
                });

        SlimefunItemStack parT1Ref = new SlimefunItemStack(ModularModels.PARALLEL_HATCH_T1, Material.IRON_BLOCK, "&a&l⚙ 並行控制倉 &8[T1 · 2×]");
        registerParallelHatch(group, HatchTier.T2, Material.GOLD_BLOCK,
                "&e&l⚙ 並行控制倉 &8[T2 · 4×]",
                new String[]{
                        "&7單座工廠同時並行處理 &e4× &7組配方（單座限裝 1 個）",
                        "&c▪ 非線性熱損耗電係數：×5.0",
                        "&7取代滿地堆疊 4 台單方塊機器，省空間且零卡服"
                },
                new ItemStack[]{
                        SlimefunItems.DAMASCUS_STEEL_INGOT, SlimefunItems.ADVANCED_CIRCUIT_BOARD, SlimefunItems.DAMASCUS_STEEL_INGOT,
                        SlimefunItems.ELECTRO_MAGNET, parT1Ref, SlimefunItems.ELECTRO_MAGNET,
                        SlimefunItems.DAMASCUS_STEEL_INGOT, SlimefunItems.MEDIUM_CAPACITOR, SlimefunItems.DAMASCUS_STEEL_INGOT
                });

        SlimefunItemStack parT2Ref = new SlimefunItemStack(ModularModels.PARALLEL_HATCH_T2, Material.GOLD_BLOCK, "&e&l⚙ 並行控制倉 &8[T2 · 4×]");
        registerParallelHatch(group, HatchTier.T3, Material.DIAMOND_BLOCK,
                "&d&l⚙ 並行控制倉 &8[T3 · 8×]",
                new String[]{
                        "&7終局並行核心：單座同時並行處理 &d8× &7組配方（限裝 1 個）",
                        "&c▪ 非線性熱損耗電係數：×11.5（須搭高壓能源倉）",
                        "&7重型粉碎磨坊合併超頻上限鎖定於 16× 防破平衡"
                },
                new ItemStack[]{
                        SlimefunItems.REINFORCED_ALLOY_INGOT, SlimefunItems.CARBON_CHUNK, SlimefunItems.REINFORCED_ALLOY_INGOT,
                        SlimefunItems.BIG_CAPACITOR, parT2Ref, SlimefunItems.BIG_CAPACITOR,
                        SlimefunItems.REINFORCED_ALLOY_INGOT, SlimefunItems.ADVANCED_CIRCUIT_BOARD, SlimefunItems.REINFORCED_ALLOY_INGOT
                });

        // ===== 6. 流體／觸媒倉 T1 / T2 / T3 =====
        registerFluidHatch(group, HatchTier.T1, Material.CAULDRON,
                "&9&l💧 流體／觸媒倉 &8[T1 基礎]",
                new String[]{
                        "&7工業煉金發酵槽必備倉室：&b8,000 mB &7液槽 ＋ &e3 格觸媒槽",
                        "&7支援水桶／水瓶／岩漿桶／牛奶桶／蜂蜜瓶／樹液灌注（自動退空桶）",
                        "&7觸媒槽可放置烈焰粉、靈魂燈籠／靈魂營火等催化劑"
                },
                new ItemStack[]{
                        casingStack, new ItemStack(Material.BUCKET), casingStack,
                        new ItemStack(Material.GLASS), new ItemStack(Material.CAULDRON), new ItemStack(Material.GLASS),
                        casingStack, SlimefunItems.COPPER_INGOT, casingStack
                });

        SlimefunItemStack flT1Ref = new SlimefunItemStack(ModularModels.FLUID_HATCH_T1, Material.CAULDRON, "&9&l💧 流體／觸媒倉 &8[T1 基礎]");
        registerFluidHatch(group, HatchTier.T2, Material.CAULDRON,
                "&3&l💧 流體／觸媒倉 &8[T2 進階]",
                new String[]{
                        "&7工業煉金發酵槽進階倉室：&b32,000 mB &7液槽 ＋ &e6 格觸媒槽",
                        "&7支援大規模連續藥水釀造、酒液發酵與樹液提煉"
                },
                new ItemStack[]{
                        SlimefunItems.HARDENED_METAL_INGOT, new ItemStack(Material.CAULDRON), SlimefunItems.HARDENED_METAL_INGOT,
                        glassStack, flT1Ref, glassStack,
                        SlimefunItems.HARDENED_METAL_INGOT, SlimefunItems.ADVANCED_CIRCUIT_BOARD, SlimefunItems.HARDENED_METAL_INGOT
                });

        SlimefunItemStack flT2Ref = new SlimefunItemStack(ModularModels.FLUID_HATCH_T2, Material.CAULDRON, "&3&l💧 流體／觸媒倉 &8[T2 進階]");
        registerFluidHatch(group, HatchTier.T3, Material.CAULDRON,
                "&b&l💧 流體／觸媒倉 &8[T3 終局]",
                new String[]{
                        "&7工業煉金發酵槽終局巨槽：&b128,000 mB &7液槽 ＋ &e9 格觸媒槽",
                        "&7滿足 T3 8× 並行煉金化工廠長期無人值守運轉"
                },
                new ItemStack[]{
                        SlimefunItems.REINFORCED_ALLOY_INGOT, SlimefunItems.CARBON_CHUNK, SlimefunItems.REINFORCED_ALLOY_INGOT,
                        glassStack, flT2Ref, glassStack,
                        SlimefunItems.REINFORCED_ALLOY_INGOT, SlimefunItems.ADVANCED_CIRCUIT_BOARD, SlimefunItems.REINFORCED_ALLOY_INGOT
                });

        // ===== 7. 兩大全新旗艦控制器 =====
        SlimefunItemStack assemblyCtrl = new SlimefunItemStack(
                ModularModels.ASSEMBLY_CONTROLLER_ID,
                Material.OBSERVER,
                "&b&l🤖 多擴充自動組裝線控制器",
                "&75×5×4 模塊化玻璃無塵自動組裝廠房之主控核心",
                "&a✦ 中央 3×3×2 腔室須真實蓋出黏液科技工作台核心（專機專用）",
                "&7支援：原版工作台、增強型合成台、魔法工作台、裝甲鍛造台、",
                "&7高壓艙、古代祭壇、黏液電動加工機（如電力碎礦機／碳壓機／",
                "&7電動冶煉爐，繼承原階級速度與電費）與擴充單方塊工作台",
                "&e✦ 內建 9 格配方記憶槽、原版↔黏液等價料、3D 機械臂／符文動畫",
                "&8放置於 5×5×4 前牆正中央（Y+0），右鍵開啟主控台"
        );
        new ControllerBlock(
                group, assemblyCtrl, MachineType.ASSEMBLY_LINE,
                new ItemStack[]{
                        SlimefunItems.STEEL_INGOT, SlimefunItems.ELECTRIC_MOTOR, SlimefunItems.STEEL_INGOT,
                        SlimefunItems.BASIC_CIRCUIT_BOARD, new ItemStack(Material.CRAFTING_TABLE), SlimefunItems.BASIC_CIRCUIT_BOARD,
                        casingStack, SlimefunItems.COPPER_INGOT, casingStack
                }
        ).register(plugin);

        SlimefunItemStack alchemyCtrl = new SlimefunItemStack(
                ModularModels.ALCHEMY_CONTROLLER_ID,
                Material.BLAST_FURNACE,
                "&d&l⚗ 工業煉金與發酵蒸餾槽控制器",
                "&75×5×4 銅骨玻璃巨型反應蒸餾槽之主控核心",
                "&a✦ 3D 動態變色升降液面 ＋ 螺旋冷凝盤管動畫",
                "&7整合：原版全藥水釀造、ExoticGarden／Gastronomicon 飲品、",
                "&7PotionExpansion／AlchimiaVitae、SlimyTreeTaps、BreweryMenu、靈魂轉化",
                "&e✦ 須安裝至少 1 個「流體／觸媒倉」，保留合理工藝時間不破壞平衡",
                "&8放置於 5×5×4 前牆正中央（Y+0），右鍵開啟主控台"
        );
        new ControllerBlock(
                group, alchemyCtrl, MachineType.ALCHEMY_VAT,
                new ItemStack[]{
                        SlimefunItems.COPPER_INGOT, new ItemStack(Material.BREWING_STAND), SlimefunItems.COPPER_INGOT,
                        SlimefunItems.BASIC_CIRCUIT_BOARD, new ItemStack(Material.CAULDRON), SlimefunItems.BASIC_CIRCUIT_BOARD,
                        casingStack, SlimefunItems.HEATING_COIL, casingStack
                }
        ).register(plugin);

        // ===== 8. 兩座 /ponder 3D 教學藍圖 =====
        SlimefunItemStack assemblyRigStack = new SlimefunItemStack(
                ModularModels.ASSEMBLY_RIG_ID,
                Material.CRAFTING_TABLE,
                "&b&l🤖 模塊化自動組裝線 &8(5×5×4 參考藍圖)",
                "&7點擊展開查看 5×5×4 無塵廠房逐層建造圖",
                "&7輸入 &b/ponder &7開啟 3D 逐格動態組裝教學",
                "&a✦ 外牆非四角柱之機械外殼皆可自由替換為倉室！"
        );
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
        new ModularRigMultiblock(
                plugin, group, alchemyRigStack,
                ModularStructureScanner.buildAlchemyMultiblockStructure()
        ).register(plugin);

        registered = true;
    }

    private void registerBusHatch(
            ItemGroup group, HatchKind kind, HatchTier tier, Material mat,
            String name, String[] lore, ItemStack[] recipe
    ) {
        SlimefunItemStack stack = new SlimefunItemStack(ModularModels.hatchIdOf(kind, tier), mat, name, lore);
        new GenericHatchBlock(group, stack, kind, tier, recipe).register(plugin);
    }

    private void registerParallelHatch(
            ItemGroup group, HatchTier tier, Material mat,
            String name, String[] lore, ItemStack[] recipe
    ) {
        SlimefunItemStack stack = new SlimefunItemStack(ModularModels.hatchIdOf(HatchKind.PARALLEL_HATCH, tier), mat, name, lore);
        new GenericHatchBlock(group, stack, HatchKind.PARALLEL_HATCH, tier, recipe).register(plugin);
    }

    private void registerFluidHatch(
            ItemGroup group, HatchTier tier, Material mat,
            String name, String[] lore, ItemStack[] recipe
    ) {
        SlimefunItemStack stack = new SlimefunItemStack(ModularModels.hatchIdOf(HatchKind.FLUID_HATCH, tier), mat, name, lore);
        new GenericHatchBlock(group, stack, HatchKind.FLUID_HATCH, tier, recipe).register(plugin);
    }

    private void registerEnergyHatch(
            ItemGroup group, HatchTier tier, Material mat,
            String name, String[] lore, ItemStack[] recipe
    ) {
        SlimefunItemStack stack = new SlimefunItemStack(ModularModels.hatchIdOf(HatchKind.ENERGY_HATCH, tier), mat, name, lore);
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
