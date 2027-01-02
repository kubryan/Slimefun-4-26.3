package com.kubryan.sfutilitybridge.research;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.cableway.CablewayModels;
import com.kubryan.sfutilitybridge.elevator.ElevatorModels;
import com.kubryan.sfutilitybridge.crusher.CrushingMillModels;
import com.kubryan.sfutilitybridge.modular.ModularModels;
import com.kubryan.sfutilitybridge.kinetic.KineticModels;
import com.kubryan.sfutilitybridge.chunkdestroyer.ChunkDestroyerTier;
import com.kubryan.sfutilitybridge.chunkloader.ChunkLoaderManager;
import com.kubryan.sfutilitybridge.debugstick.DebugStickManager;
import com.kubryan.sfutilitybridge.farm.AgroMachineType;
import com.kubryan.sfutilitybridge.farm.FarmManagerService;
import com.kubryan.sfutilitybridge.fishing.FishingRodModule;
import com.kubryan.sfutilitybridge.fishing.FishingSlimefunRegistry;
import com.kubryan.sfutilitybridge.flux.FluxModels;
import com.kubryan.sfutilitybridge.inscription.SoulInscriptionModels;
import com.kubryan.sfutilitybridge.multiblock.MultiblockWrenchItem;
import com.kubryan.sfutilitybridge.portal.PortalFrameValidator;
import com.kubryan.sfutilitybridge.storage.StorageNodeType;
import io.github.thebusybiscuit.slimefun4.api.items.SlimefunItem;
import io.github.thebusybiscuit.slimefun4.api.researches.Research;
import org.bukkit.Bukkit;
import org.bukkit.NamespacedKey;
import org.bukkit.configuration.file.FileConfiguration;

import java.util.ArrayList;
import java.util.List;
import java.util.logging.Level;

/**
 * 集中註冊 SFUtilityBridge 自訂 Slimefun 機器與裝備的經驗研究（Research）。
 * <p>
 * 固定使用專屬研究 ID 區段 {@code 850001..850015}，避免與原版 Slimefun 或其他擴充衝突；
 * 不可合成之探索寶物、稀有魚餌與基礎魚鱗／魚油／魚料理刻意保留免研究。
 * 可透過 {@code gameplay/survival.yml} 的 {@code research.sfu-researches} 調整總開關或各研究等級消耗
 * （單項設為 {@code 0} 即免研究，重啟伺服器後生效）。
 */
public final class SfuResearchRegistry {

    public static final int BASE_RESEARCH_ID = 850001;

    private SfuResearchRegistry() {
    }

    public record ResearchSpec(
            String configKey,
            int researchId,
            String displayName,
            int defaultCost,
            List<String> itemIds
    ) {
    }

    /**
     * 回傳全部 15 項 SFU 主題研究定義（純資料、無 Bukkit 依賴，便於單元測試驗證）。
     */
    public static List<ResearchSpec> defaultSpecs() {
        List<String> allFishingModuleIds = new ArrayList<>();
        for (FishingRodModule mod : FishingRodModule.values()) {
            allFishingModuleIds.add(mod.slimefunId());
        }

        return List.of(
                // ===== 入門級（10～15 級） =====
                new ResearchSpec(
                        "multiblock_tools",
                        850001,
                        "多方塊建築藍圖",
                        10,
                        List.of(
                                MultiblockWrenchItem.SFU_WRENCH_ID,
                                MultiblockWrenchItem.SFU_DISMANTLE_WRENCH_ID
                        )
                ),
                new ResearchSpec(
                        "debug_stick",
                        850002,
                        "生存建築除錯",
                        12,
                        List.of(DebugStickManager.DEBUG_STICK_ID)
                ),
                new ResearchSpec(
                        "fishing_workshop",
                        850004,
                        "生態釣魚工坊",
                        12,
                        List.of(
                                FishingSlimefunRegistry.WORKBENCH_ID,
                                "SFU_FISHING_ROD_T1"
                        )
                ),
                new ResearchSpec(
                        "storage_network_basic",
                        850005,
                        "簡易儲物網路：基礎",
                        15,
                        List.of(
                                StorageNodeType.CONNECTOR_ID,
                                StorageNodeType.CABLE_ID,
                                StorageNodeType.STORAGE_TERMINAL_ID
                        )
                ),
                new ResearchSpec(
                        "agro_basic",
                        850006,
                        "自動化農牧：基礎",
                        15,
                        List.of(
                                AgroMachineType.CROP_HARVESTER.getSlimefunId(),
                                AgroMachineType.GREENHOUSE_SPRINKLER.getSlimefunId(),
                                AgroMachineType.AUTO_FISHER.getSlimefunId()
                        )
                ),

                // ===== 中階級（20～25 級） =====
                new ResearchSpec(
                        "storage_network_advanced",
                        850007,
                        "簡易儲物網路：進階",
                        22,
                        List.of(
                                StorageNodeType.WIRELESS_TRANSCEIVER_ID,
                                StorageNodeType.CRAFTING_TERMINAL_ID,
                                StorageNodeType.WIRELESS_STORAGE_TERMINAL_ID,
                                StorageNodeType.WIRELESS_CRAFTING_TERMINAL_ID
                        )
                ),
                new ResearchSpec(
                        "agro_advanced",
                        850008,
                        "自動化農牧：進階",
                        22,
                        List.of(
                                FarmManagerService.FARM_MANAGER_ID,
                                AgroMachineType.RANCH_COLLECTOR.getSlimefunId(),
                                AgroMachineType.TREE_FORESTER.getSlimefunId()
                        )
                ),
                new ResearchSpec(
                        "fishing_modules",
                        850011,
                        "生態釣魚：改裝模組",
                        25,
                        List.copyOf(allFishingModuleIds)
                ),
                new ResearchSpec(
                        "chunk_loader_basic",
                        850012,
                        "基礎區塊加載",
                        25,
                        List.of(ChunkLoaderManager.BASIC_LOADER_ID)
                ),

                // ===== 高階級（30～35 級） =====
                new ResearchSpec(
                        "chunk_loader_advanced",
                        850015,
                        "進階區塊加載",
                        35,
                        List.of(ChunkLoaderManager.ADVANCED_LOADER_ID)
                ),
                new ResearchSpec(
                        "portal_network",
                        850016,
                        "科技傳送門網路",
                        25,
                        List.of(
                                PortalFrameValidator.FRAME_ITEM_ID,
                                PortalFrameValidator.CORE_ITEM_ID
                        )
                ),
                new ResearchSpec(
                        "flux_wireless_energy",
                        850017,
                        "通量無線電力網路",
                        35,
                        List.of(
                                FluxModels.CONTROLLER_ID,
                                FluxModels.PLUG_ID,
                                FluxModels.POINT_ID
                        )
                ),
                new ResearchSpec(
                        "soul_inscription_forge",
                        850018,
                        "鑄魂銘刻台",
                        30,
                        List.of(
                                SoulInscriptionModels.FORGE_CORE_ID,
                                SoulInscriptionModels.FORGE_MULTIBLOCK_ID
                        )
                ),
                new ResearchSpec(
                        "heavy_mining_basic",
                        850019,
                        "重型採礦工坊：基礎 (T1～T2)",
                        25,
                        List.of(
                                ChunkDestroyerTier.T1.coreItemId(),
                                ChunkDestroyerTier.T1.multiblockItemId(),
                                ChunkDestroyerTier.T2.coreItemId(),
                                ChunkDestroyerTier.T2.multiblockItemId()
                        )
                ),
                new ResearchSpec(
                        "heavy_mining_advanced",
                        850020,
                        "重型採礦工坊：終局 (T3～T5)",
                        35,
                        List.of(
                                ChunkDestroyerTier.T3.coreItemId(),
                                ChunkDestroyerTier.T3.multiblockItemId(),
                                ChunkDestroyerTier.T4.coreItemId(),
                                ChunkDestroyerTier.T4.multiblockItemId(),
                                ChunkDestroyerTier.T5.coreItemId(),
                                ChunkDestroyerTier.T5.multiblockItemId()
                        )
                ),
                new ResearchSpec(
                        "sky_transit",
                        850021,
                        "空中交通工坊（空中纜車系統）",
                        20,
                        List.of(
                                CablewayModels.STATION_ID,
                                CablewayModels.PYLON_ID,
                                CablewayModels.CALL_PANEL_ID,
                                CablewayModels.LINKER_ID,
                                CablewayModels.CABLE_COIL_ID,
                                CablewayModels.GONDOLA_ITEM_ID,
                                CablewayModels.CARGO_BASKET_ITEM_ID
                        )
                ),
                new ResearchSpec(
                        "kinetic_green_power",
                        850022,
                        "動能綠能工坊（旋轉風車＆水車電廠）",
                        28,
                        List.of(
                                KineticModels.WINDMILL_CORE_ID,
                                KineticModels.WINDMILL_RIG_ID,
                                KineticModels.WATERWHEEL_CORE_ID,
                                KineticModels.WATERWHEEL_RIG_ID,
                                KineticModels.WIND_BLADE_ID,
                                KineticModels.WATER_BUCKET_ID,
                                KineticModels.GEARBOX_UPGRADE_ID,
                                KineticModels.TURBO_BEARING_UPGRADE_ID
                        )
                ),
                new ResearchSpec(
                        "heavy_crushing_mill",
                        850023,
                        "重工實景工廠（巨型雙齒輪粉碎磨坊）",
                        30,
                        List.of(
                                CrushingMillModels.CORE_ID,
                                CrushingMillModels.RIG_ID,
                                CrushingMillModels.UPGRADE_OVERCLOCK_ID,
                                CrushingMillModels.UPGRADE_FORTUNE_ID,
                                CrushingMillModels.UPGRADE_SMELTER_ID
                        )
                ),
                new ResearchSpec(
                        "modular_industry_basic",
                        850024,
                        "模塊化工業基礎（外殼、T1 倉室、組裝線、煉金槽、高爐與洗礦廠）",
                        18,
                        List.of(
                                ModularModels.CASING_ID,
                                ModularModels.GLASS_ID,
                                ModularModels.INPUT_BUS_T1,
                                ModularModels.OUTPUT_BUS_T1,
                                ModularModels.ENERGY_HATCH_T1,
                                ModularModels.FLUID_HATCH_T1,
                                ModularModels.ASSEMBLY_CONTROLLER_ID,
                                ModularModels.ASSEMBLY_RIG_ID,
                                ModularModels.ALCHEMY_CONTROLLER_ID,
                                ModularModels.ALCHEMY_RIG_ID,
                                ModularModels.BLAST_FURNACE_CONTROLLER_ID,
                                ModularModels.BLAST_FURNACE_RIG_ID,
                                ModularModels.WASHER_CONTROLLER_ID,
                                ModularModels.WASHER_RIG_ID
                        )
                ),
                new ResearchSpec(
                        "modular_industry_advanced",
                        850025,
                        "模塊化工業擴建（T2 進階倉室、2×／4× 並行倉與水培溫室）",
                        26,
                        List.of(
                                ModularModels.INPUT_BUS_T2,
                                ModularModels.OUTPUT_BUS_T2,
                                ModularModels.ENERGY_HATCH_T2,
                                ModularModels.FLUID_HATCH_T2,
                                ModularModels.PARALLEL_HATCH_T1,
                                ModularModels.PARALLEL_HATCH_T2,
                                ModularModels.GREENHOUSE_CONTROLLER_ID,
                                ModularModels.GREENHOUSE_RIG_ID
                        )
                ),
                new ResearchSpec(
                        "modular_industry_endgame",
                        850026,
                        "模塊化終局並行（T3 巨型倉室、8× 並行倉與靈魂模擬塔）",
                        35,
                        List.of(
                                ModularModels.INPUT_BUS_T3,
                                ModularModels.OUTPUT_BUS_T3,
                                ModularModels.ENERGY_HATCH_T3,
                                ModularModels.FLUID_HATCH_T3,
                                ModularModels.PARALLEL_HATCH_T3,
                                ModularModels.SOUL_SIMULATOR_CONTROLLER_ID,
                                ModularModels.SOUL_SIMULATOR_RIG_ID,
                                ModularModels.ME_INPUT_HATCH_ID,
                                ModularModels.ME_OUTPUT_HATCH_ID,
                                ModularModels.ME_PATTERN_HATCH_ID
                        )
                ),
                new ResearchSpec(
                        "furniture_carpentry",
                        850027,
                        "木工與室內裝潢",
                        12,
                        buildFurnitureResearchIds()
                ),
                new ResearchSpec(
                        "visual_conveyor",
                        850028,
                        "視覺輸送帶",
                        15,
                        List.of(com.kubryan.sfutilitybridge.conveyor.ConveyorModels.BELT_ITEM_ID)
                ),
                new ResearchSpec(
                        "sfu_elevator_system",
                        850029,
                        "平滑實體電梯系統",
                        25,
                        List.of(
                                ElevatorModels.PULLEY_ID,
                                ElevatorModels.CALL_PANEL_ID,
                                ElevatorModels.CABIN_KIT_ID,
                                ElevatorModels.WRENCH_ID
                        )
                )
        );
    }

    private static List<String> buildFurnitureResearchIds() {
        List<String> ids = new ArrayList<>();
        ids.add(com.kubryan.sfutilitybridge.furniture.FurnitureBuiltinDefinitions.WORKBENCH_SF_ID);
        ids.add(com.kubryan.sfutilitybridge.furniture.FurnitureBuiltinDefinitions.WRENCH_SF_ID);
        for (com.kubryan.sfutilitybridge.furniture.FurnitureDefinition def :
                com.kubryan.sfutilitybridge.furniture.FurnitureBuiltinDefinitions.createAllCatalogDefinitions()) {
            ids.add(def.slimefunId());
        }
        return List.copyOf(ids);
    }

    /**
     * 於所有 SFU Slimefun 物品註冊完成後統一綁定並向 Slimefun4 註冊研究。
     */
    public static void registerAll(SFUtilityBridge plugin) {
        if (plugin == null || !Bukkit.getPluginManager().isPluginEnabled("Slimefun")) {
            return;
        }
        FileConfiguration cfg = plugin.getConfig();
        if (!cfg.getBoolean("research.sfu-researches.enabled", true)) {
            plugin.getLogger().info("已依設定停用 SFU 自訂物品 Slimefun 經驗研究解鎖。");
            return;
        }

        int registeredCount = 0;
        int linkedItemCount = 0;
        for (ResearchSpec spec : defaultSpecs()) {
            int defaultCost = "sfu_elevator_system".equals(spec.configKey())
                    ? cfg.getInt("elevator.research-cost", spec.defaultCost())
                    : spec.defaultCost();
            int cost = cfg.getInt("research.sfu-researches.costs." + spec.configKey(), defaultCost);
            if (cost <= 0) {
                continue;
            }
            List<SlimefunItem> matched = new ArrayList<>();
            for (String itemId : spec.itemIds()) {
                SlimefunItem sfItem = SlimefunItem.getById(itemId);
                if (sfItem != null && !sfItem.isDisabled()) {
                    matched.add(sfItem);
                }
            }
            if (matched.isEmpty()) {
                continue;
            }
            try {
                NamespacedKey key = new NamespacedKey(plugin, "sfu_research_" + spec.configKey());
                Research research = new Research(key, spec.researchId(), spec.displayName(), cost);
                research.addItems(matched.toArray(new SlimefunItem[0]));
                research.register();
                registeredCount++;
                linkedItemCount += matched.size();
            } catch (Throwable ex) {
                plugin.getLogger().log(Level.WARNING,
                        "註冊 SFU 研究 [" + spec.configKey() + " / #" + spec.researchId() + "] 失敗", ex);
            }
        }
        plugin.getLogger().info("已向 Slimefun4 註冊 " + registeredCount + " 項 SFU 主題研究（涵蓋 " + linkedItemCount + " 件機器／裝備）。");
    }
}
