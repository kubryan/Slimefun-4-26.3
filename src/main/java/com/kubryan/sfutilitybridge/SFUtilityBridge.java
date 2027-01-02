package com.kubryan.sfutilitybridge;

import com.kubryan.sfutilitybridge.alchemy.SoulFireAlchemyManager;
import com.kubryan.sfutilitybridge.xp.XpOrbManager;
import com.kubryan.sfutilitybridge.portal.PortalModule;
import com.kubryan.sfutilitybridge.flux.FluxEnergyManager;
import com.kubryan.sfutilitybridge.inscription.SoulInscriptionManager;
import com.kubryan.sfutilitybridge.cleanup.ItemCleanupManager;
import com.kubryan.sfutilitybridge.cleanup.LegacyItemRollbackService;
import com.kubryan.sfutilitybridge.squad.SquadModule;
import com.kubryan.sfutilitybridge.anvil.AnvilPenaltyManager;
import com.kubryan.sfutilitybridge.bedrock.BedrockFormManager;
import com.kubryan.sfutilitybridge.beehive.BeehiveInfoManager;
import com.kubryan.sfutilitybridge.chat.ChatItemShowcaseManager;
import com.kubryan.sfutilitybridge.chop.TreeChopManager;
import com.kubryan.sfutilitybridge.cableway.CablewayManager;
import com.kubryan.sfutilitybridge.elevator.ElevatorManager;
import com.kubryan.sfutilitybridge.crusher.CrushingMillManager;
import com.kubryan.sfutilitybridge.modular.ModularMachineryManager;
import com.kubryan.sfutilitybridge.kinetic.KineticEnergyManager;
import com.kubryan.sfutilitybridge.chunkdestroyer.ChunkDestroyerManager;
import com.kubryan.sfutilitybridge.chunkloader.ChunkLoaderManager;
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
import com.kubryan.sfutilitybridge.discord.DiscordBridgeManager;
import com.kubryan.sfutilitybridge.durability.DurabilityGuardManager;
import com.kubryan.sfutilitybridge.durability.HeadEquipGuardManager;
import com.kubryan.sfutilitybridge.farm.AgroMachineDisplayManager;
import com.kubryan.sfutilitybridge.farm.AgroMachineService;
import com.kubryan.sfutilitybridge.farm.FarmManagerService;
import com.kubryan.sfutilitybridge.filter.TrashFilterManager;
import com.kubryan.sfutilitybridge.fishing.FishingManager;
import com.kubryan.sfutilitybridge.food.FoodTooltipManager;
import com.kubryan.sfutilitybridge.harvest.RightClickHarvestManager;
import com.kubryan.sfutilitybridge.hud.JadeHudManager;
import com.kubryan.sfutilitybridge.hud.SidebarInfoManager;
import com.kubryan.sfutilitybridge.input.ChatInputManager;
import com.kubryan.sfutilitybridge.land.BoundaryDisplayManager;
import com.kubryan.sfutilitybridge.land.ClaimManager;
import com.kubryan.sfutilitybridge.land.LandProtectionListener;
import com.kubryan.sfutilitybridge.land.SelectionManager;
import com.kubryan.sfutilitybridge.leafdecay.FastLeafDecayManager;
import com.kubryan.sfutilitybridge.leash.LeashEnhancementManager;
import com.kubryan.sfutilitybridge.listener.GUIListener;
import com.kubryan.sfutilitybridge.manager.AccountLinkManager;
import com.kubryan.sfutilitybridge.manager.LinkedInventoryManager;
import com.kubryan.sfutilitybridge.mcmmo.McMmoBridgeManager;
import com.kubryan.sfutilitybridge.mining.VeinMinerManager;
import com.kubryan.sfutilitybridge.module.ModuleRegistry;
import com.kubryan.sfutilitybridge.multiblock.MultiblockHologramManager;
import com.kubryan.sfutilitybridge.multiblock.MultiblockManager;
import com.kubryan.sfutilitybridge.naming.SpecialNamingManager;
import com.kubryan.sfutilitybridge.nether.NetherRoofPassManager;
import com.kubryan.sfutilitybridge.phantom.PhantomControlManager;
import com.kubryan.sfutilitybridge.planner.MaterialPlannerManager;
import com.kubryan.sfutilitybridge.pose.PoseManager;
import com.kubryan.sfutilitybridge.preferences.PlayerPreferencesManager;
import com.kubryan.sfutilitybridge.quest.QuestManager;
import com.kubryan.sfutilitybridge.quiz.AmmoQuizManager;
import com.kubryan.sfutilitybridge.research.ResearchSyncManager;
import com.kubryan.sfutilitybridge.resourcepack.ResourcePackManager;
import com.kubryan.sfutilitybridge.restock.AutoRestockManager;
import com.kubryan.sfutilitybridge.service.ServiceManager;
import com.kubryan.sfutilitybridge.slimeae.SlimeAECrystalGrowthManager;
import com.kubryan.sfutilitybridge.slimefun.MultiblockBatchListener;
import com.kubryan.sfutilitybridge.slimefun.RecipeEquivalenceManager;
import com.kubryan.sfutilitybridge.sort.AutoSortManager;
import com.kubryan.sfutilitybridge.soul.SoulProjectionManager;
import com.kubryan.sfutilitybridge.storage.StorageNetworkManager;
import com.kubryan.sfutilitybridge.storage.StorageTerminalDisplayManager;
import com.kubryan.sfutilitybridge.system.AutoRestartManager;
import com.kubryan.sfutilitybridge.teleport.HomeTeleportAnimationManager;
import com.kubryan.sfutilitybridge.tool.AutoBestToolManager;
import com.kubryan.sfutilitybridge.tpa.TpaRequestManager;
import com.kubryan.sfutilitybridge.tutorial.TutorialManager;
import com.kubryan.sfutilitybridge.villager.VillagerInventoryManager;
import com.kubryan.sfutilitybridge.villager.VillagerTradeCycleManager;
import com.kubryan.sfutilitybridge.workbench.PersistentWorkbenchManager;
import com.kubryan.sfutilitybridge.placement.AccurateBlockPlacementManager;
import com.kubryan.sfutilitybridge.afk.AfkProtectionManager;
import com.kubryan.sfutilitybridge.gourmet.GourmetCodexManager;
import com.kubryan.sfutilitybridge.cardboard.CardboardBoxModule;
import com.kubryan.sfutilitybridge.compass.BiomeCompassManager;
import com.kubryan.sfutilitybridge.decor.GlassDisplayManager;
import com.kubryan.sfutilitybridge.atlas.LivingAtlasManager;
import com.kubryan.sfutilitybridge.chest.BlockedChestOpenManager;
import com.kubryan.sfutilitybridge.door.DoubleDoorSyncManager;
import com.kubryan.sfutilitybridge.jei.JeiBridgeModule;
import com.kubryan.sfutilitybridge.shulker.ShulkerOpenInHandManager;
import com.kubryan.sfutilitybridge.signwaypoint.SignWaypointManager;
import com.kubryan.sfutilitybridge.tool.ToolTransformGuardManager;
import com.kubryan.sfutilitybridge.vehicle.VehicleQoLManager;
import com.kubryan.sfutilitybridge.music.MusicModule;
import com.kubryan.sfutilitybridge.waypoint.WaypointManager;
import com.kubryan.sfutilitybridge.wool.WoolDyeInPlaceManager;
import com.kubryan.sfutilitybridge.xp.XpBankManager;
import io.github.thebusybiscuit.slimefun4.api.SlimefunAddon;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.plugin.java.JavaPlugin;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * SFUtilityBridge 插件主類別（薄門面與模組索引）：
 * 實際啟動、監聽器／指令註冊、熱重載與安全關閉皆委派至同套件 {@link PluginLifecycleCoordinator}。
 */
public class SFUtilityBridge extends JavaPlugin implements SlimefunAddon {

    private static SFUtilityBridge instance;
    private PluginLifecycleCoordinator lifecycleCoordinator;

    // 各模組實例（package-private，由 PluginLifecycleCoordinator 依相依順序初始化與管理）
    ServiceManager serviceManager;
    ChatInputManager chatInputManager;
    GUIListener guiListener;
    CooldownManager cooldownManager;
    JadeHudManager jadeHudManager;
    SidebarInfoManager sidebarInfoManager;
    TreeChopManager treeChopManager;
    VeinMinerManager veinMinerManager;
    AutoRestockManager autoRestockManager;
    WaypointManager waypointManager;
    QuestManager questManager;
    TrashFilterManager trashFilterManager;
    DurabilityGuardManager durabilityGuardManager;
    TpaRequestManager tpaRequestManager;
    BedrockFormManager bedrockFormManager;
    ResearchSyncManager researchSyncManager;
    XpBankManager xpBankManager;
    HeadEquipGuardManager headEquipGuardManager;
    AccountLinkManager accountLinkManager;
    LinkedInventoryManager linkedInventoryManager;
    FastLeafDecayManager fastLeafDecayManager;
    AutoSortManager autoSortManager;
    RightClickHarvestManager rightClickHarvestManager;
    ConfigManager configManager;
    DatabaseManager databaseManager;
    DiscordBridgeManager discordBridgeManager;
    AutoRestartManager autoRestartManager;
    FoodTooltipManager foodTooltipManager;
    AmmoQuizManager ammoQuizManager;
    SoulProjectionManager soulProjectionManager;
    ResourcePackManager resourcePackManager;
    HomeTeleportAnimationManager homeTeleportAnimationManager;
    ClaimManager claimManager;
    BoundaryDisplayManager boundaryDisplayManager;
    SelectionManager selectionManager;
    LandProtectionListener landProtectionListener;
    MultiblockBatchListener multiblockBatchListener;
    RecipeEquivalenceManager recipeEquivalenceManager;
    SlimeAECrystalGrowthManager slimeAECrystalGrowthManager;
    StorageNetworkManager storageNetworkManager;
    StorageTerminalDisplayManager storageTerminalDisplayManager;
    ChunkLoaderManager chunkLoaderManager;
    com.kubryan.sfutilitybridge.chunkloader.PluginChunkTicketRegistry chunkTicketRegistry;
    TutorialManager tutorialManager;
    MaterialPlannerManager materialPlannerManager;
    MultiblockManager multiblockManager;
    DebugStickManager debugStickManager;
    LeashEnhancementManager leashEnhancementManager;
    FarmManagerService farmManagerService;
    AgroMachineService agroMachineService;
    AgroMachineDisplayManager agroMachineDisplayManager;
    PlayerPreferencesManager playerPreferencesManager;
    ChatItemShowcaseManager chatItemShowcaseManager;
    MultiblockHologramManager multiblockHologramManager;
    ModuleRegistry moduleRegistry;
    VillagerInventoryManager villagerInventoryManager;
    VillagerTradeCycleManager villagerTradeCycleManager;
    SpecialNamingManager specialNamingManager;
    CopperOxidationManager copperOxidationManager;
    BeehiveInfoManager beehiveInfoManager;
    AutoBestToolManager autoBestToolManager;
    NetherRoofPassManager netherRoofPassManager;
    PhantomControlManager phantomControlManager;
    AnvilPenaltyManager anvilPenaltyManager;
    DecorEditorManager decorEditorManager;
    PoseManager poseManager;
    McMmoBridgeManager mcMmoBridgeManager;
    FishingManager fishingManager;
    SoulFireAlchemyManager soulFireAlchemyManager;
    XpOrbManager xpOrbManager;
    com.kubryan.sfutilitybridge.gui.TerminalShortcutStore terminalShortcutStore;
    PortalModule portalModule;
    FluxEnergyManager fluxEnergyManager;
    SoulInscriptionManager soulInscriptionManager;
    SquadModule squadModule;
    ItemCleanupManager itemCleanupManager;
    LegacyItemRollbackService legacyItemRollbackService;
    WoolDyeInPlaceManager woolDyeInPlaceManager;
    AfkProtectionManager afkProtectionManager;
    GourmetCodexManager gourmetCodexManager;
    CardboardBoxModule cardboardBoxModule;
    BiomeCompassManager biomeCompassManager;
    MusicModule musicModule;
    GlassDisplayManager glassDisplayManager;
    JeiBridgeModule jeiBridgeModule;
    DoubleDoorSyncManager doubleDoorSyncManager;
    BlockedChestOpenManager blockedChestOpenManager;
    com.kubryan.sfutilitybridge.chest.PassThroughLabelManager passThroughLabelManager;
    com.kubryan.sfutilitybridge.slotlock.SlotLockManager slotLockManager;
    com.kubryan.sfutilitybridge.ladder.LadderQolManager ladderQolManager;
    com.kubryan.sfutilitybridge.concrete.BulkConcreteManager bulkConcreteManager;
    com.kubryan.sfutilitybridge.enchanting.PersistentEnchantingManager persistentEnchantingManager;
    ToolTransformGuardManager toolTransformGuardManager;
    ShulkerOpenInHandManager shulkerOpenInHandManager;
    DecorToolManager decorToolManager;
    LightBlockManager lightBlockManager;
    FurnaceIngredientGuardManager furnaceIngredientGuardManager;
    HopperFilterManager hopperFilterManager;
    HopperCounterManager hopperCounterManager;
    VehicleQoLManager vehicleQoLManager;
    SignWaypointManager signWaypointManager;
    ChunkDestroyerManager chunkDestroyerManager;
    CablewayManager cablewayManager;
    ElevatorManager elevatorManager;
    KineticEnergyManager kineticEnergyManager;
    CrushingMillManager crushingMillManager;
    ModularMachineryManager modularMachineryManager;
    PersistentWorkbenchManager persistentWorkbenchManager;
    AccurateBlockPlacementManager accurateBlockPlacementManager;
    com.kubryan.sfutilitybridge.furniture.FurnitureManager furnitureManager;
    com.kubryan.sfutilitybridge.conveyor.ConveyorManager conveyorManager;
    LivingAtlasManager livingAtlasManager;

    @Override
    public void onLoad() {
        // 早於 Geyser-Spigot#onEnable() 自動同步新版基岩 .mcpack 與 Geyser v2 映射，換 JAR 第一次開服即生效
        com.kubryan.sfutilitybridge.resourcepack.GeyserPackAutoSyncer.syncFromPlugin(this);
    }

    @Override
    public void onEnable() {
        instance = this;
        this.lifecycleCoordinator = new PluginLifecycleCoordinator(this);
        this.lifecycleCoordinator.enableAll();
    }

    @Override
    public void onDisable() {
        if (this.lifecycleCoordinator != null) {
            this.lifecycleCoordinator.shutdownAllModules();
        }
        instance = null;
    }

    public void reloadPlugin() {
        if (this.lifecycleCoordinator != null) {
            this.lifecycleCoordinator.reloadAllModules();
        }
    }

    /**
     * 重新讀取設定檔後，單獨熱重載指定模組。
     */
    public boolean reloadSingleModule(String moduleId) {
        return this.lifecycleCoordinator != null && this.lifecycleCoordinator.reloadSingleModule(moduleId);
    }

    @Override
    public @NotNull FileConfiguration getConfig() {
        return configManager != null ? configManager.getMergedConfig() : super.getConfig();
    }

    /** 取得僅包含根目錄 config.yml 的核心設定物件（供 mergeDefaultConfig 與 ConfigManager 遷移使用） */
    public FileConfiguration getCoreConfig() {
        return super.getConfig();
    }

    // ==================== 既有 public Getters（100% 向下相容） ====================

    public static SFUtilityBridge getInstance() { return instance; }
    public ServiceManager getServiceManager() { return serviceManager; }
    public ChatInputManager getChatInputManager() { return chatInputManager; }
    public GUIListener getGuiListener() { return guiListener; }
    public CooldownManager getCooldownManager() { return cooldownManager; }
    public ResearchSyncManager getResearchSyncManager() { return researchSyncManager; }
    public TrashFilterManager getTrashFilterManager() { return trashFilterManager; }
    public JadeHudManager getJadeHudManager() { return jadeHudManager; }
    public SidebarInfoManager getSidebarInfoManager() { return sidebarInfoManager; }
    public TreeChopManager getTreeChopManager() { return treeChopManager; }
    public VeinMinerManager getVeinMinerManager() { return veinMinerManager; }
    public AutoRestockManager getAutoRestockManager() { return autoRestockManager; }
    public WaypointManager getWaypointManager() { return waypointManager; }
    public QuestManager getQuestManager() { return questManager; }
    public DurabilityGuardManager getDurabilityGuardManager() { return durabilityGuardManager; }
    public TpaRequestManager getTpaRequestManager() { return tpaRequestManager; }
    public BedrockFormManager getBedrockFormManager() { return bedrockFormManager; }
    public XpBankManager getXpBankManager() { return xpBankManager; }
    public HeadEquipGuardManager getHeadEquipGuardManager() { return headEquipGuardManager; }
    public AccountLinkManager getAccountLinkManager() { return accountLinkManager; }
    public LinkedInventoryManager getLinkedInventoryManager() { return linkedInventoryManager; }
    public FastLeafDecayManager getFastLeafDecayManager() { return fastLeafDecayManager; }
    public AutoSortManager getAutoSortManager() { return autoSortManager; }
    public RightClickHarvestManager getRightClickHarvestManager() { return rightClickHarvestManager; }
    public ConfigManager getConfigManager() { return configManager; }
    public DatabaseManager getDatabaseManager() { return databaseManager; }
    public DiscordBridgeManager getDiscordBridgeManager() { return discordBridgeManager; }
    public AutoRestartManager getAutoRestartManager() { return autoRestartManager; }
    public FoodTooltipManager getFoodTooltipManager() { return foodTooltipManager; }
    public AmmoQuizManager getAmmoQuizManager() { return ammoQuizManager; }
    public SoulProjectionManager getSoulProjectionManager() { return soulProjectionManager; }
    public ResourcePackManager getResourcePackManager() { return resourcePackManager; }
    public HomeTeleportAnimationManager getHomeTeleportAnimationManager() { return homeTeleportAnimationManager; }
    public ClaimManager getClaimManager() { return claimManager; }
    public BoundaryDisplayManager getBoundaryDisplayManager() { return boundaryDisplayManager; }
    public SelectionManager getSelectionManager() { return selectionManager; }
    public MultiblockBatchListener getMultiblockBatchListener() { return multiblockBatchListener; }
    public RecipeEquivalenceManager getRecipeEquivalenceManager() { return recipeEquivalenceManager; }
    public StorageNetworkManager getStorageNetworkManager() { return storageNetworkManager; }
    public StorageTerminalDisplayManager getStorageTerminalDisplayManager() { return storageTerminalDisplayManager; }
    public ChunkLoaderManager getChunkLoaderManager() { return chunkLoaderManager; }
    public com.kubryan.sfutilitybridge.chunkloader.PluginChunkTicketRegistry getChunkTicketRegistry() { return chunkTicketRegistry; }
    public TutorialManager getTutorialManager() { return tutorialManager; }
    public MaterialPlannerManager getMaterialPlannerManager() { return materialPlannerManager; }
    public MultiblockManager getMultiblockManager() { return multiblockManager; }
    public DebugStickManager getDebugStickManager() { return debugStickManager; }
    public LeashEnhancementManager getLeashEnhancementManager() { return leashEnhancementManager; }
    public FarmManagerService getFarmManagerService() { return farmManagerService; }
    public AgroMachineService getAgroMachineService() { return agroMachineService; }
    public AgroMachineDisplayManager getAgroMachineDisplayManager() { return agroMachineDisplayManager; }
    public PlayerPreferencesManager getPlayerPreferencesManager() { return playerPreferencesManager; }
    public ChatItemShowcaseManager getChatItemShowcaseManager() { return chatItemShowcaseManager; }
    public MultiblockHologramManager getMultiblockHologramManager() { return multiblockHologramManager; }
    public ModuleRegistry getModuleRegistry() { return moduleRegistry; }
    public VillagerInventoryManager getVillagerInventoryManager() { return villagerInventoryManager; }
    public VillagerTradeCycleManager getVillagerTradeCycleManager() { return villagerTradeCycleManager; }
    public SpecialNamingManager getSpecialNamingManager() { return specialNamingManager; }
    public CopperOxidationManager getCopperOxidationManager() { return copperOxidationManager; }
    public BeehiveInfoManager getBeehiveInfoManager() { return beehiveInfoManager; }
    public AutoBestToolManager getAutoBestToolManager() { return autoBestToolManager; }
    public NetherRoofPassManager getNetherRoofPassManager() { return netherRoofPassManager; }
    public PhantomControlManager getPhantomControlManager() { return phantomControlManager; }
    public AnvilPenaltyManager getAnvilPenaltyManager() { return anvilPenaltyManager; }
    public DecorEditorManager getDecorEditorManager() { return decorEditorManager; }
    public PoseManager getPoseManager() { return poseManager; }
    public McMmoBridgeManager getMcMmoBridgeManager() { return mcMmoBridgeManager; }
    public FishingManager getFishingManager() { return fishingManager; }
    public SoulFireAlchemyManager getSoulFireAlchemyManager() { return soulFireAlchemyManager; }
    public XpOrbManager getXpOrbManager() { return xpOrbManager; }
    public com.kubryan.sfutilitybridge.gui.TerminalShortcutStore getTerminalShortcutStore() { return terminalShortcutStore; }
    public PortalModule getPortalModule() { return portalModule; }
    public FluxEnergyManager getFluxEnergyManager() { return fluxEnergyManager; }
    public SoulInscriptionManager getSoulInscriptionManager() { return soulInscriptionManager; }
    public SquadModule getSquadModule() { return squadModule; }
    public ItemCleanupManager getItemCleanupManager() { return itemCleanupManager; }
    public LegacyItemRollbackService getLegacyItemRollbackService() { return legacyItemRollbackService; }
    public WoolDyeInPlaceManager getWoolDyeInPlaceManager() { return woolDyeInPlaceManager; }
    public AfkProtectionManager getAfkProtectionManager() { return afkProtectionManager; }
    public GourmetCodexManager getGourmetCodexManager() { return gourmetCodexManager; }
    public CardboardBoxModule getCardboardBoxModule() { return cardboardBoxModule; }
    public BiomeCompassManager getBiomeCompassManager() { return biomeCompassManager; }
    public MusicModule getMusicModule() { return musicModule; }
    public GlassDisplayManager getGlassDisplayManager() { return glassDisplayManager; }
    public JeiBridgeModule getJeiBridgeModule() { return jeiBridgeModule; }
    public DoubleDoorSyncManager getDoubleDoorSyncManager() { return doubleDoorSyncManager; }
    public BlockedChestOpenManager getBlockedChestOpenManager() { return blockedChestOpenManager; }
    public com.kubryan.sfutilitybridge.chest.PassThroughLabelManager getPassThroughLabelManager() { return passThroughLabelManager; }
    public com.kubryan.sfutilitybridge.slotlock.SlotLockManager getSlotLockManager() { return slotLockManager; }
    public com.kubryan.sfutilitybridge.ladder.LadderQolManager getLadderQolManager() { return ladderQolManager; }
    public com.kubryan.sfutilitybridge.concrete.BulkConcreteManager getBulkConcreteManager() { return bulkConcreteManager; }
    public com.kubryan.sfutilitybridge.enchanting.PersistentEnchantingManager getPersistentEnchantingManager() { return persistentEnchantingManager; }
    public ToolTransformGuardManager getToolTransformGuardManager() { return toolTransformGuardManager; }
    public ShulkerOpenInHandManager getShulkerOpenInHandManager() { return shulkerOpenInHandManager; }
    public DecorToolManager getDecorToolManager() { return decorToolManager; }
    public LightBlockManager getLightBlockManager() { return lightBlockManager; }
    public FurnaceIngredientGuardManager getFurnaceIngredientGuardManager() { return furnaceIngredientGuardManager; }
    public HopperFilterManager getHopperFilterManager() { return hopperFilterManager; }
    public HopperCounterManager getHopperCounterManager() { return hopperCounterManager; }
    public VehicleQoLManager getVehicleQoLManager() { return vehicleQoLManager; }
    public SignWaypointManager getSignWaypointManager() { return signWaypointManager; }
    public ChunkDestroyerManager getChunkDestroyerManager() { return chunkDestroyerManager; }
    public CablewayManager getCablewayManager() { return cablewayManager; }
    public ElevatorManager getElevatorManager() { return elevatorManager; }
    public KineticEnergyManager getKineticEnergyManager() { return kineticEnergyManager; }
    public CrushingMillManager getCrushingMillManager() { return crushingMillManager; }
    public ModularMachineryManager getModularMachineryManager() { return modularMachineryManager; }
    public PersistentWorkbenchManager getPersistentWorkbenchManager() { return persistentWorkbenchManager; }
    public AccurateBlockPlacementManager getAccurateBlockPlacementManager() { return accurateBlockPlacementManager; }
    public com.kubryan.sfutilitybridge.furniture.FurnitureManager getFurnitureManager() { return furnitureManager; }
    public com.kubryan.sfutilitybridge.conveyor.ConveyorManager getConveyorManager() { return conveyorManager; }
    public LivingAtlasManager getLivingAtlasManager() { return livingAtlasManager; }

    @Override
    public @NotNull JavaPlugin getJavaPlugin() { return this; }

    @Override
    public @Nullable String getBugTrackerURL() { return null; }
}
