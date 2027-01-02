package com.kubryan.sfutilitybridge;

import com.kubryan.sfutilitybridge.afk.AfkEssentialsHook;
import com.kubryan.sfutilitybridge.afk.AfkProtectionListener;
import com.kubryan.sfutilitybridge.afk.AfkProtectionManager;
import com.kubryan.sfutilitybridge.gourmet.GourmetCodexManager;
import com.kubryan.sfutilitybridge.cardboard.CardboardBoxModule;
import com.kubryan.sfutilitybridge.compass.BiomeCompassManager;
import com.kubryan.sfutilitybridge.music.MusicCommand;
import com.kubryan.sfutilitybridge.music.MusicModule;
import com.kubryan.sfutilitybridge.alchemy.SoulFireAlchemyManager;
import com.kubryan.sfutilitybridge.portal.PortalModule;
import com.kubryan.sfutilitybridge.flux.FluxCommand;
import com.kubryan.sfutilitybridge.flux.FluxEnergyManager;
import com.kubryan.sfutilitybridge.inscription.SoulInscriptionManager;
import com.kubryan.sfutilitybridge.anvil.AnvilPenaltyManager;
import com.kubryan.sfutilitybridge.anvil.RepairCostCommand;
import com.kubryan.sfutilitybridge.bedrock.BedrockFormManager;
import com.kubryan.sfutilitybridge.beehive.BeehiveInfoManager;
import com.kubryan.sfutilitybridge.chat.ChatItemShowcaseManager;
import com.kubryan.sfutilitybridge.chop.TreeChopManager;
import com.kubryan.sfutilitybridge.cableway.CablewayCommand;
import com.kubryan.sfutilitybridge.cableway.CablewayManager;
import com.kubryan.sfutilitybridge.elevator.ElevatorCommand;
import com.kubryan.sfutilitybridge.elevator.ElevatorManager;
import com.kubryan.sfutilitybridge.crusher.CrushingMillCommand;
import com.kubryan.sfutilitybridge.crusher.CrushingMillManager;
import com.kubryan.sfutilitybridge.modular.ModularCommand;
import com.kubryan.sfutilitybridge.modular.ModularMachineryManager;
import com.kubryan.sfutilitybridge.kinetic.KineticCommand;
import com.kubryan.sfutilitybridge.kinetic.KineticEnergyManager;
import com.kubryan.sfutilitybridge.chunkdestroyer.ChunkDestroyerManager;
import com.kubryan.sfutilitybridge.chunkloader.ChunkLoaderManager;
import com.kubryan.sfutilitybridge.command.LandCommand;
import com.kubryan.sfutilitybridge.command.LinkedInventoryCommand;
import com.kubryan.sfutilitybridge.command.MainCommand;
import com.kubryan.sfutilitybridge.command.MenuCommand;
import com.kubryan.sfutilitybridge.command.OffhandCommand;
import com.kubryan.sfutilitybridge.command.SoulCommand;
import com.kubryan.sfutilitybridge.command.TopCommand;
import com.kubryan.sfutilitybridge.config.CommentPreservingYamlMerger;
import com.kubryan.sfutilitybridge.config.ConfigManager;
import com.kubryan.sfutilitybridge.cooldown.CooldownManager;
import com.kubryan.sfutilitybridge.copper.CopperOxidationManager;
import com.kubryan.sfutilitybridge.database.DatabaseManager;
import com.kubryan.sfutilitybridge.debugstick.DebugStickManager;
import com.kubryan.sfutilitybridge.decor.DecorEditorManager;
import com.kubryan.sfutilitybridge.decor.DecorToolManager;
import com.kubryan.sfutilitybridge.lightblock.LightBlockManager;
import com.kubryan.sfutilitybridge.logistics.FurnaceIngredientGuardManager;
import com.kubryan.sfutilitybridge.logistics.HopperCounterManager;
import com.kubryan.sfutilitybridge.logistics.HopperFilterManager;
import com.kubryan.sfutilitybridge.decor.GlassDisplayManager;
import com.kubryan.sfutilitybridge.atlas.AtlasCommand;
import com.kubryan.sfutilitybridge.atlas.LivingAtlasManager;
import com.kubryan.sfutilitybridge.chest.BlockedChestOpenManager;
import com.kubryan.sfutilitybridge.chest.PassThroughLabelManager;
import com.kubryan.sfutilitybridge.concrete.BulkConcreteManager;
import com.kubryan.sfutilitybridge.enchanting.PersistentEnchantingManager;
import com.kubryan.sfutilitybridge.ladder.LadderQolManager;
import com.kubryan.sfutilitybridge.slotlock.SlotLockCommand;
import com.kubryan.sfutilitybridge.slotlock.SlotLockManager;
import com.kubryan.sfutilitybridge.door.DoubleDoorSyncManager;
import com.kubryan.sfutilitybridge.jei.JeiBridgeModule;
import com.kubryan.sfutilitybridge.discord.DiscordBridgeManager;
import com.kubryan.sfutilitybridge.durability.DurabilityGuardManager;
import com.kubryan.sfutilitybridge.durability.HeadEquipGuardManager;
import com.kubryan.sfutilitybridge.farm.AgroMachineDisplayManager;
import com.kubryan.sfutilitybridge.farm.AgroMachineService;
import com.kubryan.sfutilitybridge.farm.FarmManagerService;
import com.kubryan.sfutilitybridge.filter.TrashFilterManager;
import com.kubryan.sfutilitybridge.fishing.FishingManager;
import com.kubryan.sfutilitybridge.food.FoodTooltipManager;
import com.kubryan.sfutilitybridge.gui.LinkedInventoryMenu;
import com.kubryan.sfutilitybridge.harvest.RightClickHarvestManager;
import com.kubryan.sfutilitybridge.hud.JadeHudManager;
import com.kubryan.sfutilitybridge.hud.SidebarInfoManager;
import com.kubryan.sfutilitybridge.input.ChatInputManager;
import com.kubryan.sfutilitybridge.land.BoundaryDisplayManager;
import com.kubryan.sfutilitybridge.land.Claim;
import com.kubryan.sfutilitybridge.land.ClaimManager;
import com.kubryan.sfutilitybridge.land.LandFlag;
import com.kubryan.sfutilitybridge.land.LandProtectionListener;
import com.kubryan.sfutilitybridge.land.SelectionManager;
import com.kubryan.sfutilitybridge.land.SlimefunLandProtectionModule;
import com.kubryan.sfutilitybridge.leafdecay.FastLeafDecayManager;
import com.kubryan.sfutilitybridge.leash.LeashEnhancementManager;
import com.kubryan.sfutilitybridge.listener.GUIListener;
import com.kubryan.sfutilitybridge.listener.MenuShortcutListener;
import com.kubryan.sfutilitybridge.manager.AccountLinkManager;
import com.kubryan.sfutilitybridge.manager.LinkedInventoryManager;
import com.kubryan.sfutilitybridge.mcmmo.McMmoBridgeManager;
import com.kubryan.sfutilitybridge.mining.VeinMinerManager;
import com.kubryan.sfutilitybridge.module.ModuleRegistry;
import com.kubryan.sfutilitybridge.multiblock.MultiblockHologramManager;
import com.kubryan.sfutilitybridge.multiblock.MultiblockManager;
import com.kubryan.sfutilitybridge.naming.SpecialNamingManager;
import com.kubryan.sfutilitybridge.nether.NetherRoofPassManager;
import com.kubryan.sfutilitybridge.nether.PortalCalcCommand;
import com.kubryan.sfutilitybridge.phantom.PhantomCommand;
import com.kubryan.sfutilitybridge.phantom.PhantomControlManager;
import com.kubryan.sfutilitybridge.planner.MaterialPlannerManager;
import com.kubryan.sfutilitybridge.pose.PoseCommand;
import com.kubryan.sfutilitybridge.pose.PoseManager;
import com.kubryan.sfutilitybridge.preferences.PlayerPreferencesManager;
import com.kubryan.sfutilitybridge.quest.QuestManager;
import com.kubryan.sfutilitybridge.quiz.AmmoQuizManager;
import com.kubryan.sfutilitybridge.research.ResearchSyncManager;
import com.kubryan.sfutilitybridge.research.SfuResearchRegistry;
import com.kubryan.sfutilitybridge.resourcepack.ResourcePackManager;
import com.kubryan.sfutilitybridge.restock.AutoRestockManager;
import com.kubryan.sfutilitybridge.service.ServiceManager;
import com.kubryan.sfutilitybridge.shulker.ShulkerOpenInHandManager;
import com.kubryan.sfutilitybridge.signwaypoint.SignWaypointCommand;
import com.kubryan.sfutilitybridge.signwaypoint.SignWaypointManager;
import com.kubryan.sfutilitybridge.slimeae.SlimeAECrystalGrowthManager;
import com.kubryan.sfutilitybridge.slimefun.MultiblockBatchListener;
import com.kubryan.sfutilitybridge.slimefun.RecipeEquivalenceManager;
import com.kubryan.sfutilitybridge.slimefun.SlimefunRegistry;
import com.kubryan.sfutilitybridge.sort.AutoSortManager;
import com.kubryan.sfutilitybridge.soul.SoulProjectionManager;
import com.kubryan.sfutilitybridge.storage.StorageNetworkManager;
import com.kubryan.sfutilitybridge.storage.StorageTerminalDisplayManager;
import com.kubryan.sfutilitybridge.system.AutoRestartManager;
import com.kubryan.sfutilitybridge.teleport.HomeTeleportAnimationManager;
import com.kubryan.sfutilitybridge.tool.AutoBestToolManager;
import com.kubryan.sfutilitybridge.tool.BestToolCommand;
import com.kubryan.sfutilitybridge.tool.ToolTransformGuardManager;
import com.kubryan.sfutilitybridge.vehicle.VehicleQoLManager;
import com.kubryan.sfutilitybridge.tpa.EssentialsTpaListener;
import com.kubryan.sfutilitybridge.tpa.TpaRequestManager;
import com.kubryan.sfutilitybridge.tutorial.TutorialManager;
import com.kubryan.sfutilitybridge.villager.VillagerInventoryManager;
import com.kubryan.sfutilitybridge.villager.VillagerTradeCommand;
import com.kubryan.sfutilitybridge.villager.VillagerTradeCycleManager;
import com.kubryan.sfutilitybridge.wool.WoolDyeInPlaceManager;
import com.kubryan.sfutilitybridge.workbench.PersistentWorkbenchManager;
import com.kubryan.sfutilitybridge.placement.AccurateBlockPlacementManager;
import com.kubryan.sfutilitybridge.waypoint.WaypointManager;
import com.kubryan.sfutilitybridge.xp.XpBankManager;
import com.kubryan.sfutilitybridge.xp.XpOrbManager;
import org.bukkit.command.PluginCommand;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.PluginManager;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.logging.Level;

/**
 * 插件生命週期協調器（同套件 package-private）：
 * 集中管理啟動初始化、事件監聽器註冊、指令註冊、模組熱重載與分階段安全關閉，
 * 嚴格維持原有相依初始化順序與單模組防爆關閉保護。
 */
final class PluginLifecycleCoordinator {

    private final SFUtilityBridge plugin;

    PluginLifecycleCoordinator(SFUtilityBridge plugin) {
        this.plugin = plugin;
    }

    // =========================================================================
    // 啟動流程（4 階段）
    // =========================================================================

    void enableAll() {
        plugin.saveDefaultConfig();
        mergeDefaultConfig();

        initCoreInfrastructure();
        initGameplayManagers();

        PluginManager pm = plugin.getServer().getPluginManager();
        registerAllListeners(pm);
        registerAllCommands();

        // 僅於開服時向 Slimefun4 註冊一次指南入口
        new SlimefunRegistry(plugin).register();
        if (plugin.portalModule != null) {
            plugin.portalModule.registerSlimefunItems();
        }
        if (plugin.fluxEnergyManager != null) {
            plugin.fluxEnergyManager.registerSlimefunItems();
        }
        if (plugin.soulInscriptionManager != null) {
            plugin.soulInscriptionManager.registerSlimefunItems();
        }
        if (plugin.chunkDestroyerManager != null) {
            plugin.chunkDestroyerManager.registerSlimefunItems();
        }
        if (plugin.cablewayManager != null) {
            plugin.cablewayManager.registerSlimefunItems();
        }
        if (plugin.elevatorManager != null) {
            plugin.elevatorManager.registerSlimefunItems();
        }
        if (plugin.kineticEnergyManager != null) {
            plugin.kineticEnergyManager.registerSlimefunItems();
        }
        if (plugin.crushingMillManager != null) {
            plugin.crushingMillManager.registerSlimefunItems();
        }
        if (plugin.modularMachineryManager != null) {
            plugin.modularMachineryManager.registerSlimefunItems();
        }
        startScheduledModules();
        // 所有 SFU Slimefun 物品註冊完成後，統一掛載 Slimefun 經驗研究解鎖
        SfuResearchRegistry.registerAll(plugin);
    }

    /** 階段 1：核心設定、資料庫、服務與共用基礎設施 */
    private void initCoreInfrastructure() {
        plugin.configManager = new ConfigManager(plugin);
        plugin.databaseManager = new DatabaseManager(plugin);
        plugin.discordBridgeManager = new DiscordBridgeManager(plugin);
        plugin.autoRestartManager = new AutoRestartManager(plugin);
        plugin.foodTooltipManager = new FoodTooltipManager(plugin);

        plugin.serviceManager = new ServiceManager(plugin);
        plugin.chatInputManager = new ChatInputManager(plugin);
        plugin.cooldownManager = new CooldownManager(plugin);
        plugin.guiListener = new GUIListener();
    }

    /** 階段 2：各業務領域 Manager（嚴格保持原有初始化相依順序） */
    private void initGameplayManagers() {
        // 介面、探索與基礎生存
        plugin.jadeHudManager = new JadeHudManager(plugin);
        plugin.sidebarInfoManager = new SidebarInfoManager(plugin);
        plugin.fastLeafDecayManager = new FastLeafDecayManager(plugin);
        plugin.treeChopManager = new TreeChopManager(plugin);
        plugin.veinMinerManager = new VeinMinerManager(plugin);
        plugin.autoRestockManager = new AutoRestockManager(plugin);
        plugin.autoSortManager = new AutoSortManager(plugin);
        plugin.rightClickHarvestManager = new RightClickHarvestManager(plugin);
        plugin.homeTeleportAnimationManager = new HomeTeleportAnimationManager(plugin);
        plugin.waypointManager = new WaypointManager(plugin);
        plugin.questManager = new QuestManager(plugin);
        plugin.trashFilterManager = new TrashFilterManager(plugin);
        plugin.durabilityGuardManager = new DurabilityGuardManager(plugin);
        plugin.tpaRequestManager = new TpaRequestManager(plugin);
        plugin.bedrockFormManager = new BedrockFormManager(plugin);
        plugin.researchSyncManager = new ResearchSyncManager(plugin);
        plugin.xpBankManager = new XpBankManager(plugin);
        plugin.headEquipGuardManager = new HeadEquipGuardManager(plugin);
        plugin.accountLinkManager = new AccountLinkManager(plugin);
        plugin.linkedInventoryManager = new LinkedInventoryManager(plugin, plugin.researchSyncManager);

        // 領地保護系統
        plugin.claimManager = new ClaimManager(plugin);
        plugin.boundaryDisplayManager = new BoundaryDisplayManager(plugin, plugin.claimManager.settings());
        plugin.selectionManager = new SelectionManager(plugin, plugin.claimManager, plugin.boundaryDisplayManager);
        plugin.landProtectionListener = new LandProtectionListener(plugin, plugin.claimManager, plugin.selectionManager);

        // 掛載領地保護至右鍵收割（避免訪客右鍵偷菜）
        plugin.rightClickHarvestManager.setRegionHarvestChecker((player, block) -> {
            if (!plugin.claimManager.settings().isEnabled()) {
                return true;
            }
            Claim claim = plugin.claimManager.getClaimAt(block.getLocation());
            return claim == null || plugin.claimManager.flagResolver().isAllowed(player, claim, LandFlag.DESTROY);
        });

        // 系統互動、Slimefun 機器與自動化農牧
        plugin.ammoQuizManager = new AmmoQuizManager(plugin);
        plugin.soulProjectionManager = new SoulProjectionManager(plugin);
        plugin.resourcePackManager = new ResourcePackManager(plugin);
        plugin.storageNetworkManager = new StorageNetworkManager(plugin);
        plugin.storageTerminalDisplayManager = new StorageTerminalDisplayManager(plugin);
        plugin.chunkTicketRegistry = new com.kubryan.sfutilitybridge.chunkloader.PluginChunkTicketRegistry(plugin);
        plugin.chunkLoaderManager = new ChunkLoaderManager(plugin);
        plugin.tutorialManager = new TutorialManager(plugin);
        plugin.materialPlannerManager = new MaterialPlannerManager(plugin);
        plugin.multiblockManager = new MultiblockManager(plugin);
        plugin.debugStickManager = new DebugStickManager(plugin);
        plugin.leashEnhancementManager = new LeashEnhancementManager(plugin);
        plugin.farmManagerService = new FarmManagerService(plugin);
        plugin.agroMachineService = new AgroMachineService(plugin);
        plugin.agroMachineDisplayManager = new AgroMachineDisplayManager(plugin);
        plugin.playerPreferencesManager = new PlayerPreferencesManager(plugin);
        plugin.chatItemShowcaseManager = new ChatItemShowcaseManager(plugin);
        plugin.multiblockHologramManager = new MultiblockHologramManager(plugin);

        // 分模組熱重載註冊表（先初始化空表，待下方所有核心模組實例化後再統一呼叫 registerManagedModules）
        plugin.moduleRegistry = new ModuleRegistry();

        // 世界便利功能與外部軟依賴橋接
        plugin.villagerInventoryManager = new VillagerInventoryManager(plugin);
        plugin.villagerTradeCycleManager = new VillagerTradeCycleManager(plugin);
        plugin.specialNamingManager = new SpecialNamingManager(plugin);
        plugin.copperOxidationManager = new CopperOxidationManager(plugin);
        plugin.beehiveInfoManager = new BeehiveInfoManager(plugin);
        plugin.autoBestToolManager = new AutoBestToolManager(plugin);
        plugin.netherRoofPassManager = new NetherRoofPassManager(plugin);
        plugin.phantomControlManager = new PhantomControlManager(plugin);
        plugin.anvilPenaltyManager = new AnvilPenaltyManager(plugin);
        plugin.decorEditorManager = new DecorEditorManager(plugin);
        plugin.poseManager = new PoseManager(plugin);
        plugin.mcMmoBridgeManager = new McMmoBridgeManager(plugin);
        plugin.fishingManager = new FishingManager(plugin);
        plugin.soulFireAlchemyManager = new SoulFireAlchemyManager(plugin);
        plugin.xpOrbManager = new XpOrbManager(plugin);
        plugin.terminalShortcutStore = new com.kubryan.sfutilitybridge.gui.TerminalShortcutStore(plugin);
        plugin.portalModule = new PortalModule(plugin);
        plugin.portalModule.initializeDatabase();
        plugin.fluxEnergyManager = new FluxEnergyManager(plugin);
        plugin.fluxEnergyManager.initializeDatabase();
        plugin.soulInscriptionManager = new SoulInscriptionManager(plugin);
        plugin.soulInscriptionManager.initializeDatabase();
        plugin.chunkDestroyerManager = new ChunkDestroyerManager(plugin);
        plugin.chunkDestroyerManager.initializeDatabase();
        plugin.cablewayManager = new CablewayManager(plugin);
        plugin.cablewayManager.initializeDatabase();
        plugin.elevatorManager = new ElevatorManager(plugin);
        plugin.elevatorManager.initializeDatabase();
        plugin.kineticEnergyManager = new KineticEnergyManager(plugin);
        plugin.kineticEnergyManager.initializeDatabase();
        plugin.crushingMillManager = new CrushingMillManager(plugin);
        plugin.crushingMillManager.initializeDatabase();
        plugin.modularMachineryManager = new ModularMachineryManager(plugin);
        plugin.modularMachineryManager.initializeDatabase();
        // 所有核心模組（含 Portal / Flux / SoulForge / ChunkDestroyer / Cableway / KineticEnergy / CrushingMill）已實例化，統一註冊進熱重載表
        registerManagedModules();
        plugin.squadModule = new com.kubryan.sfutilitybridge.squad.SquadModule(plugin);
        plugin.squadModule.initializeDatabase();
        plugin.moduleRegistry.register(plugin.squadModule);
        plugin.itemCleanupManager = new com.kubryan.sfutilitybridge.cleanup.ItemCleanupManager(plugin);
        plugin.moduleRegistry.register(plugin.itemCleanupManager);
        plugin.legacyItemRollbackService = new com.kubryan.sfutilitybridge.cleanup.LegacyItemRollbackService(plugin);
        plugin.woolDyeInPlaceManager = new WoolDyeInPlaceManager(plugin);
        plugin.afkProtectionManager = new AfkProtectionManager(plugin);
        plugin.moduleRegistry.register(plugin.afkProtectionManager);
        plugin.gourmetCodexManager = new GourmetCodexManager(plugin);
        plugin.gourmetCodexManager.initializeDatabase();
        plugin.moduleRegistry.register(plugin.gourmetCodexManager);
        plugin.cardboardBoxModule = new CardboardBoxModule(plugin);
        plugin.cardboardBoxModule.initializeDatabase();
        plugin.moduleRegistry.register(plugin.cardboardBoxModule);
        plugin.biomeCompassManager = new BiomeCompassManager(plugin);
        plugin.moduleRegistry.register(plugin.biomeCompassManager);
        plugin.musicModule = new MusicModule(plugin);
        plugin.musicModule.initializeDatabase();
        plugin.musicModule.registerContextProvider(
                new com.kubryan.sfutilitybridge.music.provider.LandMusicProvider(plugin.claimManager));
        plugin.musicModule.registerContextProvider(
                new com.kubryan.sfutilitybridge.music.provider.CablewayMusicProvider(
                        plugin.cablewayManager, () -> plugin.musicModule.config()));
        plugin.musicModule.registerContextProvider(
                new com.kubryan.sfutilitybridge.music.provider.ElevatorMusicProvider(plugin.elevatorManager));
        plugin.moduleRegistry.register(plugin.musicModule);
        plugin.glassDisplayManager = new GlassDisplayManager(plugin);
        plugin.moduleRegistry.register(plugin.glassDisplayManager);
        plugin.jeiBridgeModule = new JeiBridgeModule(plugin);
        plugin.moduleRegistry.register(plugin.jeiBridgeModule);
        plugin.doubleDoorSyncManager = new DoubleDoorSyncManager(plugin);
        plugin.moduleRegistry.register(plugin.doubleDoorSyncManager);
        plugin.blockedChestOpenManager = new BlockedChestOpenManager(plugin);
        plugin.moduleRegistry.register(plugin.blockedChestOpenManager);
        plugin.passThroughLabelManager = new PassThroughLabelManager(plugin);
        plugin.moduleRegistry.register(plugin.passThroughLabelManager);
        plugin.slotLockManager = new SlotLockManager(plugin);
        plugin.moduleRegistry.register(plugin.slotLockManager);
        plugin.ladderQolManager = new LadderQolManager(plugin);
        plugin.moduleRegistry.register(plugin.ladderQolManager);
        plugin.bulkConcreteManager = new BulkConcreteManager(plugin);
        plugin.moduleRegistry.register(plugin.bulkConcreteManager);
        plugin.persistentEnchantingManager = new PersistentEnchantingManager(plugin);
        plugin.persistentEnchantingManager.initializeDatabase();
        plugin.moduleRegistry.register(plugin.persistentEnchantingManager);
        plugin.toolTransformGuardManager = new ToolTransformGuardManager(plugin);
        plugin.moduleRegistry.register(plugin.toolTransformGuardManager);
        plugin.shulkerOpenInHandManager = new ShulkerOpenInHandManager(plugin);
        plugin.moduleRegistry.register(plugin.shulkerOpenInHandManager);
        plugin.decorToolManager = new DecorToolManager(plugin);
        plugin.moduleRegistry.register(plugin.decorToolManager);
        plugin.lightBlockManager = new LightBlockManager(plugin);
        plugin.moduleRegistry.register(plugin.lightBlockManager);
        plugin.furnaceIngredientGuardManager = new FurnaceIngredientGuardManager(plugin);
        plugin.moduleRegistry.register(plugin.furnaceIngredientGuardManager);
        plugin.persistentWorkbenchManager = new PersistentWorkbenchManager(plugin);
        plugin.persistentWorkbenchManager.initializeDatabase();
        plugin.moduleRegistry.register(plugin.persistentWorkbenchManager);
        plugin.accurateBlockPlacementManager = new AccurateBlockPlacementManager(plugin);
        plugin.accurateBlockPlacementManager.start();
        plugin.moduleRegistry.register(plugin.accurateBlockPlacementManager);
        plugin.hopperFilterManager = new HopperFilterManager(plugin);
        plugin.moduleRegistry.register(plugin.hopperFilterManager);
        plugin.hopperCounterManager = new HopperCounterManager(plugin);
        plugin.moduleRegistry.register(plugin.hopperCounterManager);
        plugin.vehicleQoLManager = new VehicleQoLManager(plugin);
        plugin.moduleRegistry.register(plugin.vehicleQoLManager);
        plugin.signWaypointManager = new SignWaypointManager(plugin);
        plugin.moduleRegistry.register(plugin.signWaypointManager);
        plugin.furnitureManager = new com.kubryan.sfutilitybridge.furniture.FurnitureManager(plugin);
        plugin.moduleRegistry.register(plugin.furnitureManager);
        plugin.conveyorManager = new com.kubryan.sfutilitybridge.conveyor.ConveyorManager(plugin);
        plugin.conveyorManager.initializeDatabase();
        plugin.moduleRegistry.register(plugin.conveyorManager);
        plugin.livingAtlasManager = new LivingAtlasManager(plugin);
        plugin.livingAtlasManager.initializeDatabase();
        plugin.moduleRegistry.register(plugin.livingAtlasManager);
    }

    /** 階段 3：顯式註冊所有事件監聽器（維持既有優先順序） */
    private void registerAllListeners(PluginManager pm) {
        if (pm.isPluginEnabled("Slimefun")) {
            plugin.recipeEquivalenceManager = new RecipeEquivalenceManager(plugin);
            pm.registerEvents(plugin.recipeEquivalenceManager, plugin);
            plugin.slimeAECrystalGrowthManager = new SlimeAECrystalGrowthManager(plugin);
            pm.registerEvents(plugin.slimeAECrystalGrowthManager, plugin);
            plugin.multiblockBatchListener = new MultiblockBatchListener(plugin);
            pm.registerEvents(plugin.multiblockBatchListener, plugin);
            pm.registerEvents(plugin.questManager, plugin);
            pm.registerEvents(plugin.discordBridgeManager.getEventNotifier().createSlimefunListener(), plugin);
            pm.registerEvents(plugin.landProtectionListener.createSlimefunListener(), plugin);
            pm.registerEvents(plugin.foodTooltipManager, plugin);
            pm.registerEvents(plugin.multiblockManager, plugin);
            pm.registerEvents(plugin.debugStickManager, plugin);
            scheduleSlimefunProtectionRegistration(pm, 1);
        }

        pm.registerEvents(plugin.discordBridgeManager.getChatListener(), plugin);
        pm.registerEvents(plugin.discordBridgeManager.getEventNotifier(), plugin);
        pm.registerEvents(plugin.ammoQuizManager, plugin);
        pm.registerEvents(plugin.soulProjectionManager, plugin);
        pm.registerEvents(plugin.resourcePackManager, plugin);
        pm.registerEvents(plugin.sidebarInfoManager, plugin);
        // 耐久防爆保護必須早於連鎖砍樹與連鎖挖礦註冊，確保同優先級下優先攔截 1 耐久工具
        pm.registerEvents(plugin.durabilityGuardManager, plugin);
        pm.registerEvents(plugin.treeChopManager, plugin);
        pm.registerEvents(plugin.veinMinerManager, plugin);
        pm.registerEvents(plugin.autoRestockManager, plugin);
        pm.registerEvents(plugin.autoSortManager, plugin);
        pm.registerEvents(plugin.rightClickHarvestManager, plugin);
        pm.registerEvents(plugin.homeTeleportAnimationManager, plugin);
        pm.registerEvents(plugin.waypointManager, plugin);
        pm.registerEvents(plugin.headEquipGuardManager, plugin);
        pm.registerEvents(plugin.researchSyncManager, plugin);
        pm.registerEvents(plugin.linkedInventoryManager, plugin);
        pm.registerEvents(plugin.chunkLoaderManager, plugin);
        pm.registerEvents(plugin.fluxEnergyManager, plugin);
        pm.registerEvents(plugin.soulInscriptionManager, plugin);
        pm.registerEvents(plugin.soulInscriptionManager.getEffectListener(), plugin);
        pm.registerEvents(plugin.chunkDestroyerManager, plugin);
        pm.registerEvents(plugin.cablewayManager, plugin);
        pm.registerEvents(plugin.elevatorManager, plugin);
        pm.registerEvents(plugin.kineticEnergyManager, plugin);
        pm.registerEvents(plugin.crushingMillManager, plugin);
        pm.registerEvents(plugin.modularMachineryManager, plugin);
        pm.registerEvents(plugin.tutorialManager, plugin);
        pm.registerEvents(plugin.leashEnhancementManager, plugin);
        pm.registerEvents(plugin.farmManagerService, plugin);
        pm.registerEvents(plugin.agroMachineService, plugin);
        if (plugin.agroMachineDisplayManager != null) {
            pm.registerEvents(plugin.agroMachineDisplayManager, plugin);
            plugin.agroMachineDisplayManager.scheduleInitialWorldScan();
        }
        pm.registerEvents(plugin.playerPreferencesManager, plugin);
        pm.registerEvents(plugin.chatItemShowcaseManager, plugin);
        pm.registerEvents(plugin.multiblockHologramManager, plugin);
        pm.registerEvents(plugin.villagerInventoryManager, plugin);
        pm.registerEvents(plugin.villagerTradeCycleManager, plugin);
        pm.registerEvents(plugin.specialNamingManager, plugin);
        pm.registerEvents(plugin.copperOxidationManager, plugin);
        pm.registerEvents(plugin.beehiveInfoManager, plugin);
        pm.registerEvents(plugin.autoBestToolManager, plugin);
        pm.registerEvents(plugin.netherRoofPassManager, plugin);
        pm.registerEvents(plugin.phantomControlManager, plugin);
        pm.registerEvents(plugin.anvilPenaltyManager, plugin);
        pm.registerEvents(plugin.decorEditorManager, plugin);
        pm.registerEvents(plugin.poseManager, plugin);
        plugin.mcMmoBridgeManager.registerEvents(pm);
        plugin.fishingManager.registerEvents(pm);
        pm.registerEvents(plugin.soulFireAlchemyManager, plugin);
        pm.registerEvents(plugin.xpOrbManager, plugin);
        if (plugin.squadModule != null) {
            plugin.squadModule.registerEvents(pm);
        }
        if (plugin.itemCleanupManager != null) {
            pm.registerEvents(plugin.itemCleanupManager, plugin);
        }
        if (plugin.legacyItemRollbackService != null) {
            pm.registerEvents(plugin.legacyItemRollbackService, plugin);
        }
        if (plugin.woolDyeInPlaceManager != null) {
            pm.registerEvents(plugin.woolDyeInPlaceManager, plugin);
        }
        if (plugin.afkProtectionManager != null) {
            pm.registerEvents(new AfkProtectionListener(plugin.afkProtectionManager), plugin);
        }
        if (plugin.gourmetCodexManager != null) {
            pm.registerEvents(plugin.gourmetCodexManager, plugin);
        }
        if (plugin.cardboardBoxModule != null) {
            pm.registerEvents(plugin.cardboardBoxModule, plugin);
        }
        if (plugin.biomeCompassManager != null) {
            pm.registerEvents(plugin.biomeCompassManager, plugin);
        }
        if (plugin.musicModule != null) {
            pm.registerEvents(plugin.musicModule, plugin);
        }
        if (plugin.glassDisplayManager != null) {
            pm.registerEvents(plugin.glassDisplayManager, plugin);
        }
        if (plugin.doubleDoorSyncManager != null) {
            pm.registerEvents(plugin.doubleDoorSyncManager, plugin);
        }
        if (plugin.blockedChestOpenManager != null) {
            pm.registerEvents(plugin.blockedChestOpenManager, plugin);
        }
        if (plugin.passThroughLabelManager != null) {
            pm.registerEvents(plugin.passThroughLabelManager, plugin);
        }
        if (plugin.slotLockManager != null) {
            pm.registerEvents(plugin.slotLockManager, plugin);
        }
        if (plugin.ladderQolManager != null) {
            pm.registerEvents(plugin.ladderQolManager, plugin);
        }
        if (plugin.bulkConcreteManager != null) {
            pm.registerEvents(plugin.bulkConcreteManager, plugin);
        }
        if (plugin.persistentEnchantingManager != null) {
            pm.registerEvents(plugin.persistentEnchantingManager, plugin);
        }
        if (plugin.toolTransformGuardManager != null) {
            pm.registerEvents(plugin.toolTransformGuardManager, plugin);
        }
        if (plugin.shulkerOpenInHandManager != null) {
            pm.registerEvents(plugin.shulkerOpenInHandManager, plugin);
        }
        if (plugin.decorToolManager != null) {
            pm.registerEvents(plugin.decorToolManager, plugin);
        }
        if (plugin.lightBlockManager != null) {
            pm.registerEvents(plugin.lightBlockManager, plugin);
        }
        if (plugin.furnaceIngredientGuardManager != null) {
            pm.registerEvents(plugin.furnaceIngredientGuardManager, plugin);
        }
        if (plugin.persistentWorkbenchManager != null) {
            pm.registerEvents(plugin.persistentWorkbenchManager, plugin);
        }
        if (plugin.accurateBlockPlacementManager != null) {
            pm.registerEvents(plugin.accurateBlockPlacementManager, plugin);
        }
        if (plugin.storageTerminalDisplayManager != null) {
            pm.registerEvents(plugin.storageTerminalDisplayManager, plugin);
            plugin.storageTerminalDisplayManager.scheduleInitialWorldScan();
        }
        if (plugin.hopperFilterManager != null) {
            pm.registerEvents(plugin.hopperFilterManager, plugin);
        }
        if (plugin.hopperCounterManager != null) {
            pm.registerEvents(plugin.hopperCounterManager, plugin);
        }
        if (plugin.vehicleQoLManager != null) {
            pm.registerEvents(plugin.vehicleQoLManager, plugin);
        }
        if (plugin.signWaypointManager != null) {
            pm.registerEvents(plugin.signWaypointManager, plugin);
        }
        if (plugin.furnitureManager != null) {
            pm.registerEvents(new com.kubryan.sfutilitybridge.furniture.FurnitureListener(plugin.furnitureManager), plugin);
            pm.registerEvents(new com.kubryan.sfutilitybridge.furniture.boardgame.BoardGameListener(plugin.furnitureManager), plugin);
            pm.registerEvents(plugin.furnitureManager.getSeatManager(), plugin);
        }
        if (plugin.conveyorManager != null) {
            pm.registerEvents(plugin.conveyorManager, plugin);
        }
        if (plugin.livingAtlasManager != null) {
            pm.registerEvents(plugin.livingAtlasManager, plugin);
        }
        if (pm.isPluginEnabled("Slimefun")) {
            plugin.fishingManager.registerSlimefunItems();
            if (plugin.cardboardBoxModule != null) {
                plugin.cardboardBoxModule.registerSlimefunItems();
            }
            if (plugin.biomeCompassManager != null) {
                plugin.biomeCompassManager.registerSlimefunItems();
            }
            if (plugin.decorToolManager != null) {
                plugin.decorToolManager.registerSlimefunItems();
            }
            if (plugin.lightBlockManager != null) {
                plugin.lightBlockManager.registerSlimefunItems();
            }
            if (plugin.hopperFilterManager != null) {
                plugin.hopperFilterManager.registerSlimefunItems();
            }
            if (plugin.hopperCounterManager != null) {
                plugin.hopperCounterManager.registerSlimefunItems();
            }
            if (plugin.furnitureManager != null) {
                plugin.furnitureManager.registerSlimefunItems();
            }
            if (plugin.conveyorManager != null) {
                plugin.conveyorManager.registerSlimefunItems();
            }
        }
        pm.registerEvents(new LinkedInventoryMenu.MenuListener(plugin, plugin.linkedInventoryManager), plugin);

        pm.registerEvents(plugin.guiListener, plugin);
        pm.registerEvents(plugin.chatInputManager, plugin);
        pm.registerEvents(plugin.jadeHudManager, plugin);
        pm.registerEvents(plugin.trashFilterManager, plugin);
        pm.registerEvents(plugin.tpaRequestManager, plugin);
        pm.registerEvents(new MenuShortcutListener(plugin), plugin);
        pm.registerEvents(plugin.claimManager.playtimeManager(), plugin);
        pm.registerEvents(plugin.selectionManager, plugin);
        plugin.landProtectionListener.registerAll(pm);

        if (pm.isPluginEnabled("Essentials")) {
            if (plugin.afkProtectionManager != null) {
                AfkEssentialsHook afkHook = new AfkEssentialsHook(plugin.afkProtectionManager);
                plugin.afkProtectionManager.attachEssentialsHook(afkHook);
                pm.registerEvents(afkHook, plugin);
            }
            pm.registerEvents(new EssentialsTpaListener(plugin.tpaRequestManager, plugin.afkProtectionManager), plugin);
        } else {
            plugin.getLogger().warning("未偵測到 EssentialsX，已略過 TPA 事件監聽器註冊（智慧 AFK 保護將自動啟用內建閒置備援）。");
        }
    }

    /** 階段 4：註冊所有指令與 TabCompleter */
    private void registerAllCommands() {
        if (plugin.getCommand("sfu") != null) {
            plugin.getCommand("sfu").setExecutor(new MenuCommand(plugin));
        }

        PluginCommand command = plugin.getCommand("sfbridge");
        if (command != null) {
            MainCommand mainCommand = new MainCommand(plugin);
            command.setExecutor(mainCommand);
            command.setTabCompleter(mainCommand);
        } else {
            plugin.getLogger().warning("找不到指令 'sfbridge'，請確認 plugin.yml 是否已正確註冊。");
        }
        PluginCommand linvCommand = plugin.getCommand("linv");
        if (linvCommand != null) {
            LinkedInventoryCommand linvCmd = new LinkedInventoryCommand(plugin.researchSyncManager, plugin.linkedInventoryManager);
            linvCommand.setExecutor(linvCmd);
            linvCommand.setTabCompleter(linvCmd);
        } else {
            plugin.getLogger().warning("找不到指令 'linv'，請確認 plugin.yml 是否已正確註冊。");
        }
        PluginCommand soulCommand = plugin.getCommand("soul");
        if (soulCommand != null) {
            SoulCommand soulCmd = new SoulCommand(plugin);
            soulCommand.setExecutor(soulCmd);
            soulCommand.setTabCompleter(soulCmd);
        } else {
            plugin.getLogger().warning("找不到指令 'soul'，請確認 plugin.yml 是否已正確註冊。");
        }
        PluginCommand landCommand = plugin.getCommand("land");
        if (landCommand != null) {
            LandCommand landCmd = new LandCommand(plugin);
            landCommand.setExecutor(landCmd);
            landCommand.setTabCompleter(landCmd);
        } else {
            plugin.getLogger().warning("找不到指令 'land'，請確認 plugin.yml 是否已正確註冊。");
        }
        PluginCommand btCommand = plugin.getCommand("bt");
        if (btCommand != null) {
            btCommand.setExecutor(new BestToolCommand(plugin));
        } else {
            plugin.getLogger().warning("找不到指令 'bt'，請確認 plugin.yml 是否已正確註冊。");
        }
        PluginCommand ptCommand = plugin.getCommand("pt");
        if (ptCommand != null) {
            PhantomCommand ptCmd = new PhantomCommand(plugin);
            ptCommand.setExecutor(ptCmd);
            ptCommand.setTabCompleter(ptCmd);
        } else {
            plugin.getLogger().warning("找不到指令 'pt'，請確認 plugin.yml 是否已正確註冊。");
        }
        PluginCommand rctCommand = plugin.getCommand("rct");
        if (rctCommand != null) {
            rctCommand.setExecutor(new RepairCostCommand(plugin));
        } else {
            plugin.getLogger().warning("找不到指令 'rct'，請確認 plugin.yml 是否已正確註冊。");
        }
        PoseCommand poseCommand = new PoseCommand(plugin);
        PluginCommand sitCommand = plugin.getCommand("sit");
        if (sitCommand != null) {
            sitCommand.setExecutor(poseCommand);
        }
        PluginCommand crawlCommand = plugin.getCommand("crawl");
        if (crawlCommand != null) {
            crawlCommand.setExecutor(poseCommand);
        }
        PluginCommand offhandCommand = plugin.getCommand("offhand");
        if (offhandCommand != null) {
            offhandCommand.setExecutor(new OffhandCommand());
        }
        PluginCommand topCommand = plugin.getCommand("top");
        if (topCommand != null) {
            topCommand.setExecutor(new TopCommand(plugin));
        }
        PluginCommand squadCommand = plugin.getCommand("squad");
        com.kubryan.sfutilitybridge.squad.SquadCommand sqCmd = new com.kubryan.sfutilitybridge.squad.SquadCommand(plugin);
        if (squadCommand != null) {
            squadCommand.setExecutor(sqCmd);
            squadCommand.setTabCompleter(sqCmd);
        }
        PluginCommand sqcCommand = plugin.getCommand("sqc");
        if (sqcCommand != null) {
            sqcCommand.setExecutor(sqCmd);
        }
        PluginCommand musicCommand = plugin.getCommand("music");
        if (musicCommand != null && plugin.musicModule != null) {
            MusicCommand mc = new MusicCommand(plugin, plugin.musicModule);
            musicCommand.setExecutor(mc);
            musicCommand.setTabCompleter(mc);
        }
        PluginCommand ponderCommand = plugin.getCommand("ponder");
        if (ponderCommand != null) {
            var pc = new com.kubryan.sfutilitybridge.multiblock.PonderCommand(plugin);
            ponderCommand.setExecutor(pc);
            ponderCommand.setTabCompleter(pc);
        }
        PluginCommand encaseCommand = plugin.getCommand("encase");
        if (encaseCommand != null && plugin.glassDisplayManager != null) {
            encaseCommand.setExecutor(plugin.glassDisplayManager);
            encaseCommand.setTabCompleter(plugin.glassDisplayManager);
        }
        PluginCommand shulkerCommand = plugin.getCommand("shulker");
        if (shulkerCommand != null && plugin.shulkerOpenInHandManager != null) {
            shulkerCommand.setExecutor(plugin.shulkerOpenInHandManager);
        }
        PluginCommand rankCommand = plugin.getCommand("rank");
        if (rankCommand != null) {
            var rc = new com.kubryan.sfutilitybridge.ranking.RankCommand(plugin);
            rankCommand.setExecutor(rc);
            rankCommand.setTabCompleter(rc);
        }
        PluginCommand furnitureCommand = plugin.getCommand("furniture");
        if (furnitureCommand != null && plugin.furnitureManager != null) {
            var fc = new com.kubryan.sfutilitybridge.furniture.FurnitureCommand(plugin.furnitureManager);
            furnitureCommand.setExecutor(fc);
            furnitureCommand.setTabCompleter(fc);
        }
        PluginCommand fluxCommand = plugin.getCommand("flux");
        if (fluxCommand != null) {
            var fc = new FluxCommand(plugin);
            fluxCommand.setExecutor(fc);
            fluxCommand.setTabCompleter(fc);
        }
        PluginCommand signWpCommand = plugin.getCommand("signwp");
        if (signWpCommand != null) {
            var swc = new SignWaypointCommand(plugin);
            signWpCommand.setExecutor(swc);
            signWpCommand.setTabCompleter(swc);
        }
        PluginCommand cablewayCommand = plugin.getCommand("cableway");
        if (cablewayCommand != null) {
            var cwc = new CablewayCommand(plugin);
            cablewayCommand.setExecutor(cwc);
            cablewayCommand.setTabCompleter(cwc);
        }
        PluginCommand elevatorCommand = plugin.getCommand("elevator");
        if (elevatorCommand != null) {
            var elc = new ElevatorCommand(plugin);
            elevatorCommand.setExecutor(elc);
            elevatorCommand.setTabCompleter(elc);
        }
        PluginCommand kineticCommand = plugin.getCommand("kinetic");
        if (kineticCommand != null) {
            var kc = new KineticCommand(plugin);
            kineticCommand.setExecutor(kc);
            kineticCommand.setTabCompleter(kc);
        }
        PluginCommand crusherCommand = plugin.getCommand("crusher");
        if (crusherCommand != null) {
            var cc = new CrushingMillCommand(plugin);
            crusherCommand.setExecutor(cc);
            crusherCommand.setTabCompleter(cc);
        }
        PluginCommand mmCommand = plugin.getCommand("mm");
        if (mmCommand != null) {
            var mc = new ModularCommand(plugin);
            mmCommand.setExecutor(mc);
            mmCommand.setTabCompleter(mc);
        }
        PluginCommand vtCommand = plugin.getCommand("vt");
        if (vtCommand != null) {
            var vtc = new VillagerTradeCommand(plugin);
            vtCommand.setExecutor(vtc);
            vtCommand.setTabCompleter(vtc);
        }
        PluginCommand conveyorCommand = plugin.getCommand("conveyor");
        if (conveyorCommand != null) {
            var cc = new com.kubryan.sfutilitybridge.conveyor.ConveyorCommand(plugin);
            conveyorCommand.setExecutor(cc);
            conveyorCommand.setTabCompleter(cc);
        }
        PluginCommand atlasCommand = plugin.getCommand("atlas");
        if (atlasCommand != null) {
            var ac = new AtlasCommand(plugin);
            atlasCommand.setExecutor(ac);
            atlasCommand.setTabCompleter(ac);
        }
        PluginCommand lockSlotCommand = plugin.getCommand("lockslot");
        if (lockSlotCommand != null) {
            var slc = new SlotLockCommand(plugin);
            lockSlotCommand.setExecutor(slc);
            lockSlotCommand.setTabCompleter(slc);
        }
        PluginCommand portalCalcCommand = plugin.getCommand("portalcalc");
        if (portalCalcCommand != null) {
            var pcc = new PortalCalcCommand(plugin);
            portalCalcCommand.setExecutor(pcc);
            portalCalcCommand.setTabCompleter(pcc);
        }
    }

    private void startScheduledModules() {
        plugin.jadeHudManager.start();
        plugin.sidebarInfoManager.start();
        plugin.waypointManager.start();
        plugin.claimManager.start();
        plugin.discordBridgeManager.start();
        plugin.autoRestartManager.start();
        plugin.foodTooltipManager.start();
        plugin.questManager.start();
        plugin.soulProjectionManager.start();
        plugin.chunkLoaderManager.start();
        plugin.farmManagerService.start();
        plugin.agroMachineService.start();
        plugin.playerPreferencesManager.start();
        plugin.multiblockHologramManager.start();
        plugin.specialNamingManager.start();
        plugin.fishingManager.start();
        plugin.soulFireAlchemyManager.start();
        plugin.portalModule.start();
        if (plugin.fluxEnergyManager != null) {
            plugin.fluxEnergyManager.start();
        }
        if (plugin.soulInscriptionManager != null) {
            plugin.soulInscriptionManager.start();
        }
        if (plugin.chunkDestroyerManager != null) {
            plugin.chunkDestroyerManager.start();
        }
        if (plugin.cablewayManager != null) {
            plugin.cablewayManager.start();
        }
        if (plugin.elevatorManager != null) {
            plugin.elevatorManager.start();
        }
        if (plugin.kineticEnergyManager != null) {
            plugin.kineticEnergyManager.start();
        }
        if (plugin.crushingMillManager != null) {
            plugin.crushingMillManager.start();
        }
        if (plugin.modularMachineryManager != null) {
            plugin.modularMachineryManager.start();
        }
        if (plugin.itemCleanupManager != null) {
            plugin.itemCleanupManager.start();
        }
        if (plugin.afkProtectionManager != null) {
            plugin.afkProtectionManager.start();
        }
        if (plugin.musicModule != null) {
            plugin.musicModule.start();
        }
        if (plugin.glassDisplayManager != null) {
            plugin.glassDisplayManager.start();
        }
        if (plugin.jeiBridgeModule != null) {
            plugin.jeiBridgeModule.start();
        }
        if (plugin.gourmetCodexManager != null) {
            plugin.gourmetCodexManager.start();
        }
        if (plugin.furnitureManager != null) {
            plugin.furnitureManager.start();
        }
        if (plugin.conveyorManager != null) {
            plugin.conveyorManager.start();
        }
        if (plugin.livingAtlasManager != null) {
            plugin.livingAtlasManager.start();
        }
        if (plugin.bulkConcreteManager != null) {
            plugin.bulkConcreteManager.start();
        }
    }

    /**
     * 註冊可透過 {@code /sfbridge reload <模組>} 單獨熱重載的核心模組清單。
     */
    private void registerManagedModules() {
        plugin.moduleRegistry.registerSimple("land", "領地系統", () -> {
            if (plugin.claimManager != null) plugin.claimManager.reload();
        });
        plugin.moduleRegistry.registerSimple("storage", "簡易儲物網路", () -> {
            if (plugin.storageNetworkManager != null) plugin.storageNetworkManager.reload();
        if (plugin.storageTerminalDisplayManager != null) plugin.storageTerminalDisplayManager.reload();
        });
        plugin.moduleRegistry.registerSimple("farm", "農場與自動化農牧系統", () -> {
            if (plugin.farmManagerService != null) plugin.farmManagerService.reload();
            if (plugin.agroMachineService != null) plugin.agroMachineService.reload();
            if (plugin.agroMachineDisplayManager != null) plugin.agroMachineDisplayManager.reload();
        });
        plugin.moduleRegistry.registerSimple("fishing", "生態釣魚收集系統", () -> {
            if (plugin.fishingManager != null) plugin.fishingManager.reload();
        });
        plugin.moduleRegistry.register(plugin.portalModule);
        plugin.moduleRegistry.register(plugin.fluxEnergyManager);
        plugin.moduleRegistry.register(plugin.soulInscriptionManager);
        plugin.moduleRegistry.register(plugin.chunkDestroyerManager);
        plugin.moduleRegistry.register(plugin.cablewayManager);
        plugin.moduleRegistry.register(plugin.elevatorManager);
        plugin.moduleRegistry.register(plugin.kineticEnergyManager);
        plugin.moduleRegistry.register(plugin.crushingMillManager);
        plugin.moduleRegistry.register(plugin.modularMachineryManager);
        plugin.moduleRegistry.registerSimple("chat", "聊天物品展示", () -> {
            if (plugin.chatItemShowcaseManager != null) plugin.chatItemShowcaseManager.reload();
        });
        plugin.moduleRegistry.registerSimple("hud", "Jade 與側邊欄 HUD", () -> {
            if (plugin.jadeHudManager != null) plugin.jadeHudManager.reload();
            if (plugin.sidebarInfoManager != null) plugin.sidebarInfoManager.reload();
        });
        plugin.moduleRegistry.registerSimple("discord", "Discord 雙向橋接", () -> {
            if (plugin.discordBridgeManager != null) plugin.discordBridgeManager.reload();
        });
        plugin.moduleRegistry.registerSimple("survival", "生存便利模組（命名／銅塊／蜂箱／工具／夜魅／鐵砧／基岩穿透）", () -> {
            if (plugin.specialNamingManager != null) plugin.specialNamingManager.reload();
            if (plugin.copperOxidationManager != null) plugin.copperOxidationManager.reload();
            if (plugin.beehiveInfoManager != null) plugin.beehiveInfoManager.reload();
            if (plugin.autoBestToolManager != null) plugin.autoBestToolManager.reload();
            if (plugin.netherRoofPassManager != null) plugin.netherRoofPassManager.reload();
            if (plugin.phantomControlManager != null) plugin.phantomControlManager.reload();
            if (plugin.anvilPenaltyManager != null) plugin.anvilPenaltyManager.reload();
            if (plugin.villagerInventoryManager != null) plugin.villagerInventoryManager.reload();
            if (plugin.villagerTradeCycleManager != null) plugin.villagerTradeCycleManager.reload();
            if (plugin.leashEnhancementManager != null) plugin.leashEnhancementManager.reload();
            if (plugin.decorEditorManager != null) plugin.decorEditorManager.reload();
            if (plugin.poseManager != null) plugin.poseManager.reload();
            if (plugin.mcMmoBridgeManager != null) plugin.mcMmoBridgeManager.reload();
            if (plugin.soulFireAlchemyManager != null) plugin.soulFireAlchemyManager.reload();
            if (plugin.xpOrbManager != null) plugin.xpOrbManager.reload();
        });
        plugin.moduleRegistry.registerSimple("tutorial", "新手教學系統", () -> {
            if (plugin.tutorialManager != null) plugin.tutorialManager.reload();
        });
        plugin.moduleRegistry.registerSimple("planner", "材料規劃器", () -> {
            if (plugin.materialPlannerManager != null) plugin.materialPlannerManager.reload();
        });
        plugin.moduleRegistry.registerSimple("chunkloader", "區塊加載器", () -> {
            if (plugin.chunkLoaderManager != null) plugin.chunkLoaderManager.reload();
        });
    }

    private void scheduleSlimefunProtectionRegistration(PluginManager pm, int attempt) {
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
            if (!plugin.isEnabled() || !pm.isPluginEnabled("Slimefun")) {
                return;
            }
            try {
                var protectionManager = io.github.thebusybiscuit.slimefun4.implementation.Slimefun.getProtectionManager();
                if (protectionManager == null) {
                    if (attempt < 5) {
                        scheduleSlimefunProtectionRegistration(pm, attempt + 1);
                    } else {
                        plugin.getLogger().warning("Slimefun4 ProtectionManager 於重試 5 次後仍未就緒，略過領地保護模組註冊。");
                    }
                    return;
                }
                protectionManager.registerModule(
                        pm,
                        plugin.getName(),
                        p -> new SlimefunLandProtectionModule(plugin, plugin.claimManager)
                );
                plugin.getLogger().info("已向 Slimefun4 註冊 SFUtilityBridge 領地保護模組（SlimefunLandProtectionModule）。");
            } catch (Throwable ex) {
                plugin.getLogger().warning("向 Slimefun4 註冊領地保護模組失敗: " + ex.getMessage());
            }
        }, attempt == 1 ? 2L : 20L);
    }

    // =========================================================================
    // 熱重載流程
    // =========================================================================

    void reloadAllModules() {
        GUIListener.closeAllMenus();
        if (plugin.linkedInventoryManager != null) {
            plugin.linkedInventoryManager.closeAllSessionsForReload();
        }
        if (plugin.accountLinkManager != null) plugin.accountLinkManager.save();
        plugin.reloadConfig();
        mergeDefaultConfig();
        if (plugin.configManager != null) plugin.configManager.reload();
        if (plugin.databaseManager != null) plugin.databaseManager.reload();
        if (plugin.discordBridgeManager != null) plugin.discordBridgeManager.reload();
        if (plugin.autoRestartManager != null) plugin.autoRestartManager.reload();
        if (plugin.foodTooltipManager != null) plugin.foodTooltipManager.reload();
        if (plugin.ammoQuizManager != null) plugin.ammoQuizManager.reload();
        if (plugin.soulProjectionManager != null) plugin.soulProjectionManager.reload();
        if (plugin.resourcePackManager != null) plugin.resourcePackManager.reload();
        if (plugin.chatInputManager != null) plugin.chatInputManager.clearAll();
        if (plugin.cooldownManager != null) plugin.cooldownManager.purgeExpired();
        if (plugin.serviceManager != null) plugin.serviceManager.reload();
        if (plugin.jadeHudManager != null) plugin.jadeHudManager.reload();
        if (plugin.sidebarInfoManager != null) plugin.sidebarInfoManager.reload();
        if (plugin.fastLeafDecayManager != null) plugin.fastLeafDecayManager.reload();
        if (plugin.treeChopManager != null) plugin.treeChopManager.reload();
        if (plugin.veinMinerManager != null) plugin.veinMinerManager.reload();
        if (plugin.autoRestockManager != null) plugin.autoRestockManager.reload();
        if (plugin.autoSortManager != null) plugin.autoSortManager.reload();
        if (plugin.rightClickHarvestManager != null) plugin.rightClickHarvestManager.reload();
        if (plugin.homeTeleportAnimationManager != null) plugin.homeTeleportAnimationManager.reload();
        if (plugin.waypointManager != null) plugin.waypointManager.reload();
        if (plugin.questManager != null) plugin.questManager.reload();
        if (plugin.durabilityGuardManager != null) plugin.durabilityGuardManager.reload();
        if (plugin.tpaRequestManager != null) plugin.tpaRequestManager.reload();
        if (plugin.bedrockFormManager != null) plugin.bedrockFormManager.reload();
        if (plugin.claimManager != null) plugin.claimManager.reload();
        if (plugin.storageNetworkManager != null) plugin.storageNetworkManager.reload();
        if (plugin.storageTerminalDisplayManager != null) plugin.storageTerminalDisplayManager.reload();
        if (plugin.chunkLoaderManager != null) plugin.chunkLoaderManager.reload();
        if (plugin.tutorialManager != null) plugin.tutorialManager.reload();
        if (plugin.materialPlannerManager != null) plugin.materialPlannerManager.reload();
        if (plugin.debugStickManager != null) plugin.debugStickManager.reload();
        if (plugin.leashEnhancementManager != null) plugin.leashEnhancementManager.reload();
        if (plugin.farmManagerService != null) plugin.farmManagerService.reload();
        if (plugin.agroMachineService != null) plugin.agroMachineService.reload();
        if (plugin.agroMachineDisplayManager != null) plugin.agroMachineDisplayManager.reload();
        if (plugin.villagerInventoryManager != null) plugin.villagerInventoryManager.reload();
        if (plugin.villagerTradeCycleManager != null) plugin.villagerTradeCycleManager.reload();
        if (plugin.specialNamingManager != null) plugin.specialNamingManager.reload();
        if (plugin.copperOxidationManager != null) plugin.copperOxidationManager.reload();
        if (plugin.beehiveInfoManager != null) plugin.beehiveInfoManager.reload();
        if (plugin.autoBestToolManager != null) plugin.autoBestToolManager.reload();
        if (plugin.netherRoofPassManager != null) plugin.netherRoofPassManager.reload();
        if (plugin.phantomControlManager != null) plugin.phantomControlManager.reload();
        if (plugin.anvilPenaltyManager != null) plugin.anvilPenaltyManager.reload();
        if (plugin.chatItemShowcaseManager != null) plugin.chatItemShowcaseManager.reload();
        if (plugin.decorEditorManager != null) plugin.decorEditorManager.reload();
        if (plugin.poseManager != null) plugin.poseManager.reload();
        if (plugin.mcMmoBridgeManager != null) plugin.mcMmoBridgeManager.reload();
        if (plugin.fishingManager != null) plugin.fishingManager.reload();
        if (plugin.soulFireAlchemyManager != null) plugin.soulFireAlchemyManager.reload();
        if (plugin.xpOrbManager != null) plugin.xpOrbManager.reload();
        if (plugin.portalModule != null) plugin.portalModule.reload();
        if (plugin.fluxEnergyManager != null) plugin.fluxEnergyManager.reload();
        if (plugin.soulInscriptionManager != null) plugin.soulInscriptionManager.reload();
        if (plugin.chunkDestroyerManager != null) plugin.chunkDestroyerManager.reload();
        if (plugin.recipeEquivalenceManager != null) plugin.recipeEquivalenceManager.reload();
        if (plugin.slimeAECrystalGrowthManager != null) plugin.slimeAECrystalGrowthManager.reload();
        if (plugin.cablewayManager != null) plugin.cablewayManager.reload();
        if (plugin.elevatorManager != null) plugin.elevatorManager.reload();
        if (plugin.kineticEnergyManager != null) plugin.kineticEnergyManager.reload();
        if (plugin.crushingMillManager != null) plugin.crushingMillManager.reload();
        if (plugin.modularMachineryManager != null) plugin.modularMachineryManager.reload();
        if (plugin.squadModule != null) plugin.squadModule.reload();
        if (plugin.itemCleanupManager != null) plugin.itemCleanupManager.reload();
        if (plugin.woolDyeInPlaceManager != null) plugin.woolDyeInPlaceManager.reload();
        if (plugin.afkProtectionManager != null) plugin.afkProtectionManager.reload();
        if (plugin.gourmetCodexManager != null) plugin.gourmetCodexManager.reload();
        if (plugin.cardboardBoxModule != null) plugin.cardboardBoxModule.reload();
        if (plugin.biomeCompassManager != null) plugin.biomeCompassManager.reload();
        if (plugin.musicModule != null) plugin.musicModule.reload();
        if (plugin.glassDisplayManager != null) plugin.glassDisplayManager.reload();
        if (plugin.jeiBridgeModule != null) plugin.jeiBridgeModule.reload();
        if (plugin.doubleDoorSyncManager != null) plugin.doubleDoorSyncManager.reload();
        if (plugin.blockedChestOpenManager != null) plugin.blockedChestOpenManager.reload();
        if (plugin.passThroughLabelManager != null) plugin.passThroughLabelManager.reload();
        if (plugin.slotLockManager != null) plugin.slotLockManager.reload();
        if (plugin.ladderQolManager != null) plugin.ladderQolManager.reload();
        if (plugin.bulkConcreteManager != null) plugin.bulkConcreteManager.reload();
        if (plugin.persistentEnchantingManager != null) plugin.persistentEnchantingManager.reload();
        if (plugin.toolTransformGuardManager != null) plugin.toolTransformGuardManager.reload();
        if (plugin.shulkerOpenInHandManager != null) plugin.shulkerOpenInHandManager.reload();
        if (plugin.decorToolManager != null) plugin.decorToolManager.reload();
        if (plugin.lightBlockManager != null) plugin.lightBlockManager.reload();
        if (plugin.furnaceIngredientGuardManager != null) plugin.furnaceIngredientGuardManager.reload();
        if (plugin.persistentWorkbenchManager != null) plugin.persistentWorkbenchManager.reload();
        if (plugin.accurateBlockPlacementManager != null) plugin.accurateBlockPlacementManager.reload();
        if (plugin.hopperFilterManager != null) plugin.hopperFilterManager.reload();
        if (plugin.hopperCounterManager != null) plugin.hopperCounterManager.reload();
        if (plugin.vehicleQoLManager != null) plugin.vehicleQoLManager.reload();
        if (plugin.signWaypointManager != null) plugin.signWaypointManager.reload();
        if (plugin.furnitureManager != null) plugin.furnitureManager.reload();
        if (plugin.conveyorManager != null) plugin.conveyorManager.reload();
        if (plugin.livingAtlasManager != null) plugin.livingAtlasManager.reload();
    }

    boolean reloadSingleModule(String moduleId) {
        if (plugin.moduleRegistry == null || plugin.moduleRegistry.get(moduleId) == null) {
            return false;
        }
        plugin.reloadConfig();
        if (plugin.configManager != null) {
            plugin.configManager.reload();
        }
        return plugin.moduleRegistry.reloadModule(moduleId);
    }

    // =========================================================================
    // 安全關閉流程（4 階段，逐模組防爆保護）
    // =========================================================================

    void shutdownAllModules() {
        // 階段 1：優先還原玩家飛行／靈魂狀態並關閉介面
        if (plugin.homeTeleportAnimationManager != null) {
            runShutdownSafely("HomeTeleportAnimationManager", plugin.homeTeleportAnimationManager::shutdown);
        }
        if (plugin.soulProjectionManager != null) {
            runShutdownSafely("SoulProjectionManager", plugin.soulProjectionManager::shutdown);
        }
        if (plugin.poseManager != null) {
            runShutdownSafely("PoseManager", plugin.poseManager::shutdown);
        }
        runShutdownSafely("GUIListener.closeAllMenus", GUIListener::closeAllMenus);

        // 先讓依賴非同步資料庫佇列的 XpBankManager 完成待寫入再排空 DB 執行緒池
        if (plugin.xpBankManager != null) {
            runShutdownSafely("XpBankManager", plugin.xpBankManager::shutdown);
        }

        // 階段 2：先停止並排空既有的非同步資料庫寫入佇列（保持連線池開啟），
        // 防止舊的非同步快照晚於後續主執行緒同步落盤才執行而回蓋最新資料
        if (plugin.databaseManager != null) {
            runShutdownSafely("DatabaseManager.drainAsyncTasks", plugin.databaseManager::drainAsyncTasks);
        }

        // 階段 3：逐一安全關閉與同步落盤所有模組（單一模組例外不會中斷後續模組與連線池關閉）
        if (plugin.terminalShortcutStore != null) {
            runShutdownSafely("TerminalShortcutStore", plugin.terminalShortcutStore::shutdown);
        }
        if (plugin.linkedInventoryManager != null) {
            runShutdownSafely("LinkedInventoryManager", plugin.linkedInventoryManager::shutdown);
        }
        if (plugin.chunkLoaderManager != null) {
            runShutdownSafely("ChunkLoaderManager", plugin.chunkLoaderManager::shutdown);
        }
        if (plugin.farmManagerService != null) {
            runShutdownSafely("FarmManagerService", plugin.farmManagerService::shutdown);
        }
        if (plugin.agroMachineService != null) {
            runShutdownSafely("AgroMachineService", plugin.agroMachineService::shutdown);
        }
        if (plugin.agroMachineDisplayManager != null) {
            runShutdownSafely("AgroMachineDisplayManager", plugin.agroMachineDisplayManager::shutdown);
        }
        if (plugin.playerPreferencesManager != null) {
            runShutdownSafely("PlayerPreferencesManager", plugin.playerPreferencesManager::shutdown);
        }
        if (plugin.chatItemShowcaseManager != null) {
            runShutdownSafely("ChatItemShowcaseManager", plugin.chatItemShowcaseManager::shutdown);
        }
        if (plugin.multiblockHologramManager != null) {
            runShutdownSafely("MultiblockHologramManager", plugin.multiblockHologramManager::shutdown);
        }
        if (plugin.villagerInventoryManager != null) {
            runShutdownSafely("VillagerInventoryManager", plugin.villagerInventoryManager::shutdown);
        }
        if (plugin.villagerTradeCycleManager != null) {
            runShutdownSafely("VillagerTradeCycleManager", plugin.villagerTradeCycleManager::shutdown);
        }
        if (plugin.specialNamingManager != null) {
            runShutdownSafely("SpecialNamingManager", plugin.specialNamingManager::shutdown);
        }
        if (plugin.fishingManager != null) {
            runShutdownSafely("FishingManager", plugin.fishingManager::shutdown);
        }
        if (plugin.jadeHudManager != null) {
            runShutdownSafely("JadeHudManager", plugin.jadeHudManager::shutdown);
        }
        if (plugin.sidebarInfoManager != null) {
            runShutdownSafely("SidebarInfoManager", plugin.sidebarInfoManager::shutdown);
        }
        if (plugin.fastLeafDecayManager != null) {
            runShutdownSafely("FastLeafDecayManager", plugin.fastLeafDecayManager::shutdown);
        }
        if (plugin.treeChopManager != null) {
            runShutdownSafely("TreeChopManager", plugin.treeChopManager::shutdown);
        }
        if (plugin.veinMinerManager != null) {
            runShutdownSafely("VeinMinerManager", plugin.veinMinerManager::shutdown);
        }
        if (plugin.waypointManager != null) {
            runShutdownSafely("WaypointManager", plugin.waypointManager::shutdown);
        }
        if (plugin.questManager != null) {
            runShutdownSafely("QuestManager", plugin.questManager::shutdown);
        }
        if (plugin.durabilityGuardManager != null) {
            runShutdownSafely("DurabilityGuardManager", plugin.durabilityGuardManager::shutdown);
        }
        if (plugin.tpaRequestManager != null) {
            runShutdownSafely("TpaRequestManager", plugin.tpaRequestManager::shutdown);
        }
        if (plugin.chatInputManager != null) {
            runShutdownSafely("ChatInputManager", plugin.chatInputManager::shutdown);
        }
        if (plugin.cooldownManager != null) {
            runShutdownSafely("CooldownManager", plugin.cooldownManager::clearAll);
        }
        if (plugin.accountLinkManager != null) {
            runShutdownSafely("AccountLinkManager", plugin.accountLinkManager::saveSync);
        }
        if (plugin.researchSyncManager != null) {
            runShutdownSafely("ResearchSyncManager", plugin.researchSyncManager::shutdown);
        }
        if (plugin.autoRestartManager != null) {
            runShutdownSafely("AutoRestartManager", plugin.autoRestartManager::shutdown);
        }
        if (plugin.foodTooltipManager != null) {
            runShutdownSafely("FoodTooltipManager", plugin.foodTooltipManager::shutdown);
        }
        if (plugin.ammoQuizManager != null) {
            runShutdownSafely("AmmoQuizManager", plugin.ammoQuizManager::shutdown);
        }
        if (plugin.soulFireAlchemyManager != null) {
            runShutdownSafely("SoulFireAlchemyManager", plugin.soulFireAlchemyManager::shutdown);
        }
        if (plugin.portalModule != null) {
            runShutdownSafely("PortalModule", plugin.portalModule::shutdown);
        }
        if (plugin.fluxEnergyManager != null) {
            runShutdownSafely("FluxEnergyManager", plugin.fluxEnergyManager::shutdown);
        }
        if (plugin.soulInscriptionManager != null) {
            runShutdownSafely("SoulInscriptionManager", plugin.soulInscriptionManager::shutdown);
        }
        if (plugin.chunkDestroyerManager != null) {
            runShutdownSafely("ChunkDestroyerManager", plugin.chunkDestroyerManager::shutdown);
        }
        if (plugin.cablewayManager != null) {
            runShutdownSafely("CablewayManager", plugin.cablewayManager::shutdown);
        }
        if (plugin.elevatorManager != null) {
            runShutdownSafely("ElevatorManager", plugin.elevatorManager::shutdown);
        }
        if (plugin.kineticEnergyManager != null) {
            runShutdownSafely("KineticEnergyManager", plugin.kineticEnergyManager::shutdown);
        }
        if (plugin.crushingMillManager != null) {
            runShutdownSafely("CrushingMillManager", plugin.crushingMillManager::shutdown);
        }
        if (plugin.modularMachineryManager != null) {
            runShutdownSafely("ModularMachineryManager", plugin.modularMachineryManager::shutdown);
        }
        if (plugin.squadModule != null) {
            runShutdownSafely("SquadModule", plugin.squadModule::shutdown);
        }
        if (plugin.itemCleanupManager != null) {
            runShutdownSafely("ItemCleanupManager", plugin.itemCleanupManager::shutdown);
        }
        if (plugin.afkProtectionManager != null) {
            runShutdownSafely("AfkProtectionManager", plugin.afkProtectionManager::shutdown);
        }
        if (plugin.gourmetCodexManager != null) {
            runShutdownSafely("GourmetCodexManager", plugin.gourmetCodexManager::shutdown);
        }
        if (plugin.cardboardBoxModule != null) {
            runShutdownSafely("CardboardBoxModule", plugin.cardboardBoxModule::shutdown);
        }
        if (plugin.biomeCompassManager != null) {
            runShutdownSafely("BiomeCompassManager", plugin.biomeCompassManager::shutdown);
        }
        if (plugin.musicModule != null) {
            runShutdownSafely("MusicModule", plugin.musicModule::shutdown);
        }
        if (plugin.glassDisplayManager != null) {
            runShutdownSafely("GlassDisplayManager", plugin.glassDisplayManager::shutdown);
        }
        if (plugin.blockedChestOpenManager != null) {
            runShutdownSafely("BlockedChestOpenManager", plugin.blockedChestOpenManager::shutdown);
        }
        if (plugin.slotLockManager != null) {
            runShutdownSafely("SlotLockManager", plugin.slotLockManager::shutdown);
        }
        if (plugin.jeiBridgeModule != null) {
            runShutdownSafely("JeiBridgeModule", plugin.jeiBridgeModule::shutdown);
        }
        if (plugin.shulkerOpenInHandManager != null) {
            runShutdownSafely("ShulkerOpenInHandManager", plugin.shulkerOpenInHandManager::shutdown);
        }
        if (plugin.decorToolManager != null) {
            runShutdownSafely("DecorToolManager", plugin.decorToolManager::shutdown);
        }
        if (plugin.lightBlockManager != null) {
            runShutdownSafely("LightBlockManager", plugin.lightBlockManager::shutdown);
        }
        if (plugin.furnitureManager != null) {
            runShutdownSafely("FurnitureManager", plugin.furnitureManager::shutdown);
        }
        if (plugin.conveyorManager != null) {
            runShutdownSafely("ConveyorManager", plugin.conveyorManager::shutdown);
        }
        if (plugin.livingAtlasManager != null) {
            runShutdownSafely("LivingAtlasManager", plugin.livingAtlasManager::shutdown);
        }
        if (plugin.furnaceIngredientGuardManager != null) {
            runShutdownSafely("FurnaceIngredientGuardManager", plugin.furnaceIngredientGuardManager::shutdown);
        }
        if (plugin.persistentWorkbenchManager != null) {
            runShutdownSafely("PersistentWorkbenchManager", plugin.persistentWorkbenchManager::shutdown);
        }
        if (plugin.persistentEnchantingManager != null) {
            runShutdownSafely("PersistentEnchantingManager", plugin.persistentEnchantingManager::shutdown);
        }
        if (plugin.bulkConcreteManager != null) {
            runShutdownSafely("BulkConcreteManager", plugin.bulkConcreteManager::shutdown);
        }
        if (plugin.accurateBlockPlacementManager != null) {
            runShutdownSafely("AccurateBlockPlacementManager", plugin.accurateBlockPlacementManager::shutdown);
        }
        if (plugin.storageTerminalDisplayManager != null) {
            runShutdownSafely("StorageTerminalDisplayManager", plugin.storageTerminalDisplayManager::shutdown);
        }
        if (plugin.hopperFilterManager != null) {
            runShutdownSafely("HopperFilterManager", plugin.hopperFilterManager::shutdown);
        }
        if (plugin.hopperCounterManager != null) {
            runShutdownSafely("HopperCounterManager", plugin.hopperCounterManager::shutdown);
        }
        if (plugin.discordBridgeManager != null) {
            runShutdownSafely("DiscordBridgeManager", plugin.discordBridgeManager::shutdown);
        }
        if (plugin.selectionManager != null) {
            runShutdownSafely("SelectionManager", plugin.selectionManager::shutdown);
        }
        if (plugin.boundaryDisplayManager != null) {
            runShutdownSafely("BoundaryDisplayManager", plugin.boundaryDisplayManager::shutdown);
        }
        if (plugin.claimManager != null) {
            runShutdownSafely("ClaimManager", plugin.claimManager::shutdown);
        }
        if (plugin.chunkTicketRegistry != null) {
            runShutdownSafely("PluginChunkTicketRegistry", plugin.chunkTicketRegistry::releaseAll);
        }
        runShutdownSafely("ResearchMenu.clearStaticState", com.kubryan.sfutilitybridge.gui.ResearchMenu::clearStaticState);
        runShutdownSafely("MainMenu.clearStaticState", com.kubryan.sfutilitybridge.gui.MainMenu::clearStaticState);
        runShutdownSafely("LogisticsTransferHelper.clearState", com.kubryan.sfutilitybridge.logistics.LogisticsTransferHelper::clearState);

        // 階段 4：所有模組皆已完成最終同步落盤後，關閉資料庫連線池
        if (plugin.databaseManager != null) {
            runShutdownSafely("DatabaseManager", plugin.databaseManager::shutdown);
        }
    }

    private void runShutdownSafely(String moduleName, Runnable task) {
        try {
            task.run();
        } catch (Throwable ex) {
            plugin.getLogger().log(Level.SEVERE, "停用模組 " + moduleName + " 時發生例外（將繼續關閉其餘模組）", ex);
        }
    }

    // =========================================================================
    // 根目錄 config.yml 保留註解自動合併
    // =========================================================================

    private void mergeDefaultConfig() {
        try (InputStream defaultStream = plugin.getResource("config.yml")) {
            if (defaultStream == null) {
                return;
            }
            File configFile = new File(plugin.getDataFolder(), "config.yml");
            if (!configFile.exists()) {
                return;
            }
            String defaultText = new String(defaultStream.readAllBytes(), StandardCharsets.UTF_8);
            String existingText = Files.readString(configFile.toPath(), StandardCharsets.UTF_8);
            CommentPreservingYamlMerger.MergeResult result =
                    CommentPreservingYamlMerger.mergeText(existingText, defaultText);

            String finalContent = result.content();
            String syncedPack = syncOfficialResourcePackConfig(finalContent, defaultText);
            boolean packUpgraded = syncedPack != null;
            if (packUpgraded) {
                finalContent = syncedPack;
            }

            if (result.addedKeys() > 0 || packUpgraded) {
                File backupFile = new File(plugin.getDataFolder(), "config.yml.bak");
                Files.copy(configFile.toPath(), backupFile.toPath(), StandardCopyOption.REPLACE_EXISTING);
                Files.writeString(configFile.toPath(), finalContent, StandardCharsets.UTF_8);
                plugin.reloadConfig();
                if (result.addedKeys() > 0) {
                    plugin.getLogger().info("已自動補齊 " + result.addedKeys() + " 項新版本預設設定至 config.yml（已保留註解，舊設定備份為 config.yml.bak）。");
                }
                if (packUpgraded) {
                    plugin.getLogger().info("已自動將 config.yml 內的官方附加材質包 URL 與 SHA-1 同步升級至最新版本。");
                }
            }
        } catch (IOException e) {
            plugin.getLogger().warning("自動合併新版 config.yml 設定時發生錯誤: " + e.getMessage());
        }
    }

    private static final String OFFICIAL_PACK_URL_PREFIX =
            "https://github.com/kubryan/Slimefun-4-26.3/releases/download/pack-v";

    /**
     * 若舊伺服器 config.yml 仍指向官方舊版 pack-v* 發布（非服主自訂網址），自動同步升級至隨附最新 URL 與 SHA-1，
     * 避免更新插件後因伺服器仍推舊材質包導致新模型未載入。
     */
    static String syncOfficialResourcePackConfig(String existingText, String defaultText) {
        YamlConfiguration defaultCfg = YamlConfiguration.loadConfiguration(new StringReader(defaultText));
        YamlConfiguration existingCfg = YamlConfiguration.loadConfiguration(new StringReader(existingText));

        String defaultUrl = defaultCfg.getString("resource-pack.url", "").trim();
        String defaultSha1 = defaultCfg.getString("resource-pack.sha1", "").trim();
        String existingUrl = existingCfg.getString("resource-pack.url", "").trim();
        String existingSha1 = existingCfg.getString("resource-pack.sha1", "").trim();

        if (defaultUrl.isEmpty() || (!existingUrl.isEmpty() && !existingUrl.startsWith(OFFICIAL_PACK_URL_PREFIX))) {
            return null;
        }
        if (existingUrl.equals(defaultUrl) && existingSha1.equalsIgnoreCase(defaultSha1)) {
            return null;
        }

        String lineSep = existingText.contains("\r\n") ? "\r\n" : "\n";
        String[] lines = existingText.split("\\r?\\n", -1);
        boolean inResourcePack = false;
        boolean replacedAny = false;

        for (int i = 0; i < lines.length; i++) {
            String line = lines[i];
            String trimmed = line.trim();
            if (!line.isEmpty() && !Character.isWhitespace(line.charAt(0)) && !trimmed.startsWith("#")) {
                inResourcePack = trimmed.equals("resource-pack:");
                continue;
            }
            if (!inResourcePack || trimmed.isEmpty() || trimmed.startsWith("#")) {
                continue;
            }
            if (trimmed.startsWith("url:")) {
                String indent = line.substring(0, line.indexOf('u'));
                lines[i] = indent + "url: \"" + defaultUrl + "\"";
                replacedAny = true;
            } else if (trimmed.startsWith("sha1:")) {
                String indent = line.substring(0, line.indexOf('s'));
                lines[i] = indent + "sha1: \"" + defaultSha1 + "\"";
                replacedAny = true;
            }
        }
        return replacedAny ? String.join(lineSep, lines) : null;
    }
}
