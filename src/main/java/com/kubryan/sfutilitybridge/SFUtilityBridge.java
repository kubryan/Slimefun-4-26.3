package com.kubryan.sfutilitybridge;

import com.kubryan.sfutilitybridge.bedrock.BedrockFormManager;
import com.kubryan.sfutilitybridge.chop.TreeChopManager;
import com.kubryan.sfutilitybridge.command.LinkedInventoryCommand;
import com.kubryan.sfutilitybridge.command.MainCommand;
import com.kubryan.sfutilitybridge.command.MenuCommand;
import com.kubryan.sfutilitybridge.cooldown.CooldownManager;
import com.kubryan.sfutilitybridge.durability.DurabilityGuardManager;
import com.kubryan.sfutilitybridge.durability.HeadEquipGuardManager;
import com.kubryan.sfutilitybridge.filter.TrashFilterManager;
import com.kubryan.sfutilitybridge.harvest.RightClickHarvestManager;
import com.kubryan.sfutilitybridge.gui.LinkedInventoryMenu;
import com.kubryan.sfutilitybridge.gui.MenuSessionManager;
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
import com.kubryan.sfutilitybridge.listener.GUIListener;
import com.kubryan.sfutilitybridge.manager.AccountLinkManager;
import com.kubryan.sfutilitybridge.manager.LinkedInventoryManager;
import com.kubryan.sfutilitybridge.mining.VeinMinerManager;
import com.kubryan.sfutilitybridge.config.ConfigManager;
import com.kubryan.sfutilitybridge.database.DatabaseManager;
import com.kubryan.sfutilitybridge.discord.DiscordBridgeManager;
import com.kubryan.sfutilitybridge.food.FoodTooltipManager;
import com.kubryan.sfutilitybridge.system.AutoRestartManager;
import com.kubryan.sfutilitybridge.quest.QuestManager;
import com.kubryan.sfutilitybridge.research.ResearchSyncManager;
import com.kubryan.sfutilitybridge.restock.AutoRestockManager;
import com.kubryan.sfutilitybridge.service.ServiceManager;
import com.kubryan.sfutilitybridge.slimefun.MultiblockBatchListener;
import com.kubryan.sfutilitybridge.slimefun.SlimefunRegistry;
import com.kubryan.sfutilitybridge.storage.StorageNetworkManager;
import com.kubryan.sfutilitybridge.chunkloader.ChunkLoaderManager;
import com.kubryan.sfutilitybridge.tutorial.TutorialManager;
import com.kubryan.sfutilitybridge.planner.MaterialPlannerManager;
import com.kubryan.sfutilitybridge.multiblock.MultiblockManager;
import com.kubryan.sfutilitybridge.debugstick.DebugStickManager;
import com.kubryan.sfutilitybridge.leash.LeashEnhancementManager;
import com.kubryan.sfutilitybridge.farm.FarmManagerService;
import com.kubryan.sfutilitybridge.farm.AgroMachineService;
import com.kubryan.sfutilitybridge.preferences.PlayerPreferencesManager;
import com.kubryan.sfutilitybridge.chat.ChatItemShowcaseManager;
import com.kubryan.sfutilitybridge.multiblock.MultiblockHologramManager;
import com.kubryan.sfutilitybridge.module.ModuleRegistry;
import com.kubryan.sfutilitybridge.villager.VillagerInventoryManager;
import com.kubryan.sfutilitybridge.naming.SpecialNamingManager;
import com.kubryan.sfutilitybridge.copper.CopperOxidationManager;
import com.kubryan.sfutilitybridge.beehive.BeehiveInfoManager;
import com.kubryan.sfutilitybridge.tool.AutoBestToolManager;
import com.kubryan.sfutilitybridge.tool.BestToolCommand;
import com.kubryan.sfutilitybridge.nether.NetherRoofPassManager;
import com.kubryan.sfutilitybridge.phantom.PhantomCommand;
import com.kubryan.sfutilitybridge.phantom.PhantomControlManager;
import com.kubryan.sfutilitybridge.anvil.AnvilPenaltyManager;
import com.kubryan.sfutilitybridge.anvil.RepairCostCommand;
import com.kubryan.sfutilitybridge.command.OffhandCommand;
import com.kubryan.sfutilitybridge.config.CommentPreservingYamlMerger;
import com.kubryan.sfutilitybridge.decor.DecorEditorManager;
import com.kubryan.sfutilitybridge.enchant.SpecialEnchantManager;
import com.kubryan.sfutilitybridge.mcmmo.McMmoBridgeManager;
import com.kubryan.sfutilitybridge.pose.PoseCommand;
import com.kubryan.sfutilitybridge.pose.PoseManager;
import com.kubryan.sfutilitybridge.teleport.HomeTeleportAnimationManager;
import com.kubryan.sfutilitybridge.tpa.EssentialsTpaListener;
import com.kubryan.sfutilitybridge.tpa.TpaRequestManager;
import com.kubryan.sfutilitybridge.waypoint.WaypointManager;
import com.kubryan.sfutilitybridge.xp.XpBankManager;
import io.github.thebusybiscuit.slimefun4.api.SlimefunAddon;
import org.bukkit.command.PluginCommand;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.PluginManager;
import org.bukkit.plugin.java.JavaPlugin;
import org.jetbrains.annotations.NotNull;
import com.kubryan.sfutilitybridge.listener.MenuShortcutListener;
import org.jetbrains.annotations.Nullable;
import com.kubryan.sfutilitybridge.command.LandCommand;
import com.kubryan.sfutilitybridge.command.SoulCommand;
import com.kubryan.sfutilitybridge.leafdecay.FastLeafDecayManager;
import com.kubryan.sfutilitybridge.quiz.AmmoQuizManager;
import com.kubryan.sfutilitybridge.resourcepack.ResourcePackManager;
import com.kubryan.sfutilitybridge.sort.AutoSortManager;
import com.kubryan.sfutilitybridge.soul.SoulProjectionManager;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;

public class SFUtilityBridge extends JavaPlugin implements SlimefunAddon {

    private static SFUtilityBridge instance;

    private ServiceManager serviceManager;
    private ChatInputManager chatInputManager;
    private MenuSessionManager menuSessionManager;
    private GUIListener guiListener;
    private CooldownManager cooldownManager;
    private JadeHudManager jadeHudManager;
    private SidebarInfoManager sidebarInfoManager;
    private TreeChopManager treeChopManager;
    private VeinMinerManager veinMinerManager;
    private AutoRestockManager autoRestockManager;
    private WaypointManager waypointManager;
    private QuestManager questManager;
    private TrashFilterManager trashFilterManager;
    private DurabilityGuardManager durabilityGuardManager;
    private TpaRequestManager tpaRequestManager;
    private BedrockFormManager bedrockFormManager;
    private ResearchSyncManager researchSyncManager;
    private XpBankManager xpBankManager;
    private HeadEquipGuardManager headEquipGuardManager;
    private AccountLinkManager accountLinkManager;
    private LinkedInventoryManager linkedInventoryManager;
    private FastLeafDecayManager fastLeafDecayManager;
    private AutoSortManager autoSortManager;
    private RightClickHarvestManager rightClickHarvestManager;
    private ConfigManager configManager;
    private DatabaseManager databaseManager;
    private DiscordBridgeManager discordBridgeManager;
    private AutoRestartManager autoRestartManager;
    private FoodTooltipManager foodTooltipManager;
    private AmmoQuizManager ammoQuizManager;
    private SoulProjectionManager soulProjectionManager;
    private ResourcePackManager resourcePackManager;
    private HomeTeleportAnimationManager homeTeleportAnimationManager;
    private ClaimManager claimManager;
    private BoundaryDisplayManager boundaryDisplayManager;
    private SelectionManager selectionManager;
    private LandProtectionListener landProtectionListener;
    private MultiblockBatchListener multiblockBatchListener;
    private StorageNetworkManager storageNetworkManager;
    private ChunkLoaderManager chunkLoaderManager;
    private TutorialManager tutorialManager;
    private MaterialPlannerManager materialPlannerManager;
    private MultiblockManager multiblockManager;
    private DebugStickManager debugStickManager;
    private LeashEnhancementManager leashEnhancementManager;
    private FarmManagerService farmManagerService;
    private AgroMachineService agroMachineService;
    private PlayerPreferencesManager playerPreferencesManager;
    private ChatItemShowcaseManager chatItemShowcaseManager;
    private MultiblockHologramManager multiblockHologramManager;
    private ModuleRegistry moduleRegistry;
    private VillagerInventoryManager villagerInventoryManager;
    private SpecialNamingManager specialNamingManager;
    private CopperOxidationManager copperOxidationManager;
    private BeehiveInfoManager beehiveInfoManager;
    private AutoBestToolManager autoBestToolManager;
    private NetherRoofPassManager netherRoofPassManager;
    private PhantomControlManager phantomControlManager;
    private AnvilPenaltyManager anvilPenaltyManager;
    private SpecialEnchantManager specialEnchantManager;
    private DecorEditorManager decorEditorManager;
    private PoseManager poseManager;
    private McMmoBridgeManager mcMmoBridgeManager;

    @Override
    public void onEnable() {
        instance = this;
        saveDefaultConfig();
        mergeDefaultConfig();
        this.configManager = new ConfigManager(this);
        this.databaseManager = new DatabaseManager(this);
        this.discordBridgeManager = new DiscordBridgeManager(this);
        this.autoRestartManager = new AutoRestartManager(this);
        this.foodTooltipManager = new FoodTooltipManager(this);

        this.serviceManager = new ServiceManager(this);
        this.chatInputManager = new ChatInputManager(this);
        this.cooldownManager = new CooldownManager(this);
        this.guiListener = new GUIListener();
        this.jadeHudManager = new JadeHudManager(this);
        this.sidebarInfoManager = new SidebarInfoManager(this);
        this.fastLeafDecayManager = new FastLeafDecayManager(this);
        this.treeChopManager = new TreeChopManager(this);
        this.veinMinerManager = new VeinMinerManager(this);
        this.autoRestockManager = new AutoRestockManager(this);
        this.autoSortManager = new AutoSortManager(this);
        this.rightClickHarvestManager = new RightClickHarvestManager(this);
        this.homeTeleportAnimationManager = new HomeTeleportAnimationManager(this);
        this.waypointManager = new WaypointManager(this);
        this.questManager = new QuestManager(this);
        this.trashFilterManager = new TrashFilterManager(this);
        this.durabilityGuardManager = new DurabilityGuardManager(this);
        this.tpaRequestManager = new TpaRequestManager(this);
        this.bedrockFormManager = new BedrockFormManager(this);
        this.researchSyncManager = new ResearchSyncManager(this);
        this.xpBankManager = new XpBankManager(this);
        this.headEquipGuardManager = new HeadEquipGuardManager(this);
        this.accountLinkManager = new AccountLinkManager(this);
        this.linkedInventoryManager = new LinkedInventoryManager(this, this.researchSyncManager);
        this.claimManager = new ClaimManager(this);
        this.boundaryDisplayManager = new BoundaryDisplayManager(this, this.claimManager.settings());
        this.selectionManager = new SelectionManager(this, this.claimManager, this.boundaryDisplayManager);
        this.landProtectionListener = new LandProtectionListener(this, this.claimManager, this.selectionManager);

        // 掛載領地保護至右鍵收割（避免訪客右鍵偷菜）
        this.rightClickHarvestManager.setRegionHarvestChecker((player, block) -> {
            if (!this.claimManager.settings().isEnabled()) {
                return true;
            }
            Claim claim = this.claimManager.getClaimAt(block.getLocation());
            return claim == null || this.claimManager.flagResolver().isAllowed(player, claim, LandFlag.DESTROY);
        });
        this.ammoQuizManager = new AmmoQuizManager(this);
        this.soulProjectionManager = new SoulProjectionManager(this);
        this.resourcePackManager = new ResourcePackManager(this);
        this.storageNetworkManager = new StorageNetworkManager(this);
        this.chunkLoaderManager = new ChunkLoaderManager(this);
        this.tutorialManager = new TutorialManager(this);
        this.materialPlannerManager = new MaterialPlannerManager(this);
        this.multiblockManager = new MultiblockManager(this);
        this.debugStickManager = new DebugStickManager(this);
        this.leashEnhancementManager = new LeashEnhancementManager(this);
        this.farmManagerService = new FarmManagerService(this);
        this.agroMachineService = new AgroMachineService(this);
        this.playerPreferencesManager = new PlayerPreferencesManager(this);
        this.chatItemShowcaseManager = new ChatItemShowcaseManager(this);
        this.multiblockHologramManager = new MultiblockHologramManager(this);
        this.moduleRegistry = new ModuleRegistry();
        registerManagedModules();
        this.villagerInventoryManager = new VillagerInventoryManager(this);
        this.specialNamingManager = new SpecialNamingManager(this);
        this.copperOxidationManager = new CopperOxidationManager(this);
        this.beehiveInfoManager = new BeehiveInfoManager(this);
        this.autoBestToolManager = new AutoBestToolManager(this);
        this.netherRoofPassManager = new NetherRoofPassManager(this);
        this.phantomControlManager = new PhantomControlManager(this);
        this.anvilPenaltyManager = new AnvilPenaltyManager(this);
        this.specialEnchantManager = new SpecialEnchantManager(this);
        this.decorEditorManager = new DecorEditorManager(this);
        this.poseManager = new PoseManager(this);
        this.mcMmoBridgeManager = new McMmoBridgeManager(this);

        if (getCommand("sfu") != null) {
            getCommand("sfu").setExecutor(new MenuCommand(this));
        }

        PluginManager pm = getServer().getPluginManager();
        if (pm.isPluginEnabled("Slimefun")) {
            this.multiblockBatchListener = new MultiblockBatchListener(this);
            pm.registerEvents(this.multiblockBatchListener, this);
            pm.registerEvents(this.questManager, this);
            pm.registerEvents(this.discordBridgeManager.getEventNotifier().createSlimefunListener(), this);
            pm.registerEvents(this.landProtectionListener.createSlimefunListener(), this);
            pm.registerEvents(this.foodTooltipManager, this);
            pm.registerEvents(this.multiblockManager, this);
            pm.registerEvents(this.debugStickManager, this);
            scheduleSlimefunProtectionRegistration(pm, 1);
        }
        pm.registerEvents(this.discordBridgeManager.getChatListener(), this);
        pm.registerEvents(this.discordBridgeManager.getEventNotifier(), this);
        pm.registerEvents(this.ammoQuizManager, this);
        pm.registerEvents(this.soulProjectionManager, this);
        pm.registerEvents(this.resourcePackManager, this);
        pm.registerEvents(this.sidebarInfoManager, this);
        // 耐久防爆保護必須早於連鎖砍樹與連鎖挖礦註冊，確保同優先級下優先攔截 1 耐久工具
        pm.registerEvents(this.durabilityGuardManager, this);
        pm.registerEvents(this.treeChopManager, this);
        pm.registerEvents(this.veinMinerManager, this);
        pm.registerEvents(this.autoRestockManager, this);
        pm.registerEvents(this.autoSortManager, this);
        pm.registerEvents(this.rightClickHarvestManager, this);
        pm.registerEvents(this.homeTeleportAnimationManager, this);
        pm.registerEvents(this.waypointManager, this);
        pm.registerEvents(this.headEquipGuardManager, this);
        pm.registerEvents(this.researchSyncManager, this);
        pm.registerEvents(this.linkedInventoryManager, this);
        pm.registerEvents(this.chunkLoaderManager, this);
        pm.registerEvents(this.tutorialManager, this);
        pm.registerEvents(this.leashEnhancementManager, this);
        pm.registerEvents(this.farmManagerService, this);
        pm.registerEvents(this.agroMachineService, this);
        pm.registerEvents(this.playerPreferencesManager, this);
        pm.registerEvents(this.chatItemShowcaseManager, this);
        pm.registerEvents(this.multiblockHologramManager, this);
        pm.registerEvents(this.villagerInventoryManager, this);
        pm.registerEvents(this.specialNamingManager, this);
        pm.registerEvents(this.copperOxidationManager, this);
        pm.registerEvents(this.beehiveInfoManager, this);
        pm.registerEvents(this.autoBestToolManager, this);
        pm.registerEvents(this.netherRoofPassManager, this);
        pm.registerEvents(this.phantomControlManager, this);
        pm.registerEvents(this.anvilPenaltyManager, this);
        pm.registerEvents(this.decorEditorManager, this);
        pm.registerEvents(this.poseManager, this);
        this.mcMmoBridgeManager.registerEvents(pm);
        this.specialEnchantManager.registerListeners(pm);
        pm.registerEvents(new LinkedInventoryMenu.MenuListener(this, linkedInventoryManager), this);

        registerListeners();
        registerCommands();

        // 僅於開服時向 Slimefun4 註冊一次指南入口
        new SlimefunRegistry(this).register();
        this.jadeHudManager.start();
        this.sidebarInfoManager.start();
        this.waypointManager.start();
        this.claimManager.start();
        this.discordBridgeManager.start();
        this.autoRestartManager.start();
        this.foodTooltipManager.start();
        this.questManager.start();
        this.soulProjectionManager.start();
        this.chunkLoaderManager.start();
        this.farmManagerService.start();
        this.agroMachineService.start();
        this.playerPreferencesManager.start();
        this.multiblockHologramManager.start();
        this.specialNamingManager.start();
        this.specialEnchantManager.start();
    }

    @Override
    public void onDisable() {
        // 階段 1：優先還原玩家飛行／靈魂狀態並關閉介面
        if (homeTeleportAnimationManager != null) {
            runShutdownSafely("HomeTeleportAnimationManager", homeTeleportAnimationManager::shutdown);
        }
        if (soulProjectionManager != null) {
            runShutdownSafely("SoulProjectionManager", soulProjectionManager::shutdown);
        }
        if (poseManager != null) {
            runShutdownSafely("PoseManager", poseManager::shutdown);
        }
        runShutdownSafely("GUIListener.closeAllMenus", GUIListener::closeAllMenus);

        // 階段 2：先停止並排空既有的非同步資料庫寫入佇列（保持連線池開啟），
        // 防止舊的非同步快照晚於後續主執行緒同步落盤才執行而回蓋最新資料
        if (databaseManager != null) {
            runShutdownSafely("DatabaseManager.drainAsyncTasks", databaseManager::drainAsyncTasks);
        }

        // 階段 3：逐一安全關閉與同步落盤所有模組（單一模組例外不會中斷後續模組與連線池關閉）
        if (linkedInventoryManager != null) {
            runShutdownSafely("LinkedInventoryManager", linkedInventoryManager::shutdown);
        }
        if (chunkLoaderManager != null) {
            runShutdownSafely("ChunkLoaderManager", chunkLoaderManager::shutdown);
        }
        if (farmManagerService != null) {
            runShutdownSafely("FarmManagerService", farmManagerService::shutdown);
        }
        if (agroMachineService != null) {
            runShutdownSafely("AgroMachineService", agroMachineService::shutdown);
        }
        if (playerPreferencesManager != null) {
            runShutdownSafely("PlayerPreferencesManager", playerPreferencesManager::shutdown);
        }
        if (chatItemShowcaseManager != null) {
            runShutdownSafely("ChatItemShowcaseManager", chatItemShowcaseManager::shutdown);
        }
        if (multiblockHologramManager != null) {
            runShutdownSafely("MultiblockHologramManager", multiblockHologramManager::shutdown);
        }
        if (villagerInventoryManager != null) {
            runShutdownSafely("VillagerInventoryManager", villagerInventoryManager::shutdown);
        }
        if (specialNamingManager != null) {
            runShutdownSafely("SpecialNamingManager", specialNamingManager::shutdown);
        }
        if (specialEnchantManager != null) {
            runShutdownSafely("SpecialEnchantManager", specialEnchantManager::shutdown);
        }
        if (jadeHudManager != null) {
            runShutdownSafely("JadeHudManager", jadeHudManager::shutdown);
        }
        if (sidebarInfoManager != null) {
            runShutdownSafely("SidebarInfoManager", sidebarInfoManager::shutdown);
        }
        if (fastLeafDecayManager != null) {
            runShutdownSafely("FastLeafDecayManager", fastLeafDecayManager::shutdown);
        }
        if (treeChopManager != null) {
            runShutdownSafely("TreeChopManager", treeChopManager::shutdown);
        }
        if (veinMinerManager != null) {
            runShutdownSafely("VeinMinerManager", veinMinerManager::shutdown);
        }
        if (waypointManager != null) {
            runShutdownSafely("WaypointManager", waypointManager::shutdown);
        }
        if (questManager != null) {
            runShutdownSafely("QuestManager", questManager::shutdown);
        }
        if (durabilityGuardManager != null) {
            runShutdownSafely("DurabilityGuardManager", durabilityGuardManager::shutdown);
        }
        if (tpaRequestManager != null) {
            runShutdownSafely("TpaRequestManager", tpaRequestManager::shutdown);
        }
        if (chatInputManager != null) {
            runShutdownSafely("ChatInputManager", chatInputManager::shutdown);
        }
        if (cooldownManager != null) {
            runShutdownSafely("CooldownManager", cooldownManager::clearAll);
        }
        if (accountLinkManager != null) {
            runShutdownSafely("AccountLinkManager", accountLinkManager::saveSync);
        }
        if (researchSyncManager != null) {
            runShutdownSafely("ResearchSyncManager", researchSyncManager::shutdown);
        }
        if (xpBankManager != null) {
            runShutdownSafely("XpBankManager", xpBankManager::shutdown);
        }
        if (autoRestartManager != null) {
            runShutdownSafely("AutoRestartManager", autoRestartManager::shutdown);
        }
        if (foodTooltipManager != null) {
            runShutdownSafely("FoodTooltipManager", foodTooltipManager::shutdown);
        }
        if (ammoQuizManager != null) {
            runShutdownSafely("AmmoQuizManager", ammoQuizManager::shutdown);
        }
        if (discordBridgeManager != null) {
            runShutdownSafely("DiscordBridgeManager", discordBridgeManager::shutdown);
        }
        if (selectionManager != null) {
            runShutdownSafely("SelectionManager", selectionManager::shutdown);
        }
        if (boundaryDisplayManager != null) {
            runShutdownSafely("BoundaryDisplayManager", boundaryDisplayManager::shutdown);
        }
        if (claimManager != null) {
            runShutdownSafely("ClaimManager", claimManager::shutdown);
        }

        // 階段 4：所有模組皆已完成最終同步落盤後，關閉資料庫連線池
        if (databaseManager != null) {
            runShutdownSafely("DatabaseManager", databaseManager::shutdown);
        }
        instance = null;
    }

    private void scheduleSlimefunProtectionRegistration(PluginManager pm, int attempt) {
        getServer().getScheduler().runTaskLater(this, () -> {
            if (!isEnabled() || !pm.isPluginEnabled("Slimefun")) {
                return;
            }
            try {
                var protectionManager = io.github.thebusybiscuit.slimefun4.implementation.Slimefun.getProtectionManager();
                if (protectionManager == null) {
                    if (attempt < 5) {
                        scheduleSlimefunProtectionRegistration(pm, attempt + 1);
                    } else {
                        getLogger().warning("Slimefun4 ProtectionManager 於重試 5 次後仍未就緒，略過領地保護模組註冊。");
                    }
                    return;
                }
                protectionManager.registerModule(
                        pm,
                        getName(),
                        p -> new SlimefunLandProtectionModule(this, this.claimManager)
                );
                getLogger().info("已向 Slimefun4 註冊 SFUtilityBridge 領地保護模組（SlimefunLandProtectionModule）。");
            } catch (Throwable ex) {
                getLogger().warning("向 Slimefun4 註冊領地保護模組失敗: " + ex.getMessage());
            }
        }, attempt == 1 ? 2L : 20L);
    }

    private void runShutdownSafely(String moduleName, Runnable task) {
        try {
            task.run();
        } catch (Throwable ex) {
            getLogger().log(java.util.logging.Level.SEVERE, "停用模組 " + moduleName + " 時發生例外（將繼續關閉其餘模組）", ex);
        }
    }

    public void reloadPlugin() {
        GUIListener.closeAllMenus();
        if (linkedInventoryManager != null) {
            linkedInventoryManager.closeAllSessionsForReload();
        }
        reloadConfig();
        mergeDefaultConfig();
        if (configManager != null) {
            configManager.reload();
        }
        if (databaseManager != null) {
            databaseManager.reload();
        }
        if (discordBridgeManager != null) {
            discordBridgeManager.reload();
        }
        if (autoRestartManager != null) {
            autoRestartManager.reload();
        }
        if (foodTooltipManager != null) {
            foodTooltipManager.reload();
        }
        if (ammoQuizManager != null) {
            ammoQuizManager.reload();
        }
        if (soulProjectionManager != null) {
            soulProjectionManager.reload();
        }
        if (resourcePackManager != null) {
            resourcePackManager.reload();
        }
        if (chatInputManager != null) {
            chatInputManager.clearAll();
        }
        if (cooldownManager != null) {
            cooldownManager.purgeExpired();
        }
        if (serviceManager != null) {
            serviceManager.reload();
        }
        if (jadeHudManager != null) {
            jadeHudManager.reload();
        }
        if (sidebarInfoManager != null) {
            sidebarInfoManager.reload();
        }
        if (fastLeafDecayManager != null) {
            fastLeafDecayManager.reload();
        }
        if (treeChopManager != null) {
            treeChopManager.reload();
        }
        if (veinMinerManager != null) {
            veinMinerManager.reload();
        }
        if (autoRestockManager != null) {
            autoRestockManager.reload();
        }
        if (autoSortManager != null) {
            autoSortManager.reload();
        }
        if (rightClickHarvestManager != null) {
            rightClickHarvestManager.reload();
        }
        if (homeTeleportAnimationManager != null) {
            homeTeleportAnimationManager.reload();
        }
        if (waypointManager != null) {
            waypointManager.reload();
        }
        if (questManager != null) {
            questManager.reload();
        }
        if (durabilityGuardManager != null) {
            durabilityGuardManager.reload();
        }
        if (tpaRequestManager != null) {
            tpaRequestManager.reload();
        }
        if (bedrockFormManager != null) {
            bedrockFormManager.reload();
        }
        if (accountLinkManager != null) {
            accountLinkManager.save();
        }
        if (claimManager != null) {
            claimManager.reload();
        }
        if (storageNetworkManager != null) {
            storageNetworkManager.reload();
        }
        if (chunkLoaderManager != null) {
            chunkLoaderManager.reload();
        }
        if (tutorialManager != null) {
            tutorialManager.reload();
        }
        if (materialPlannerManager != null) {
            materialPlannerManager.reload();
        }
        if (debugStickManager != null) {
            debugStickManager.reload();
        }
        if (leashEnhancementManager != null) {
            leashEnhancementManager.reload();
        }
        if (farmManagerService != null) {
            farmManagerService.reload();
        }
        if (agroMachineService != null) {
            agroMachineService.reload();
        }
        if (villagerInventoryManager != null) {
            villagerInventoryManager.reload();
        }
        if (specialNamingManager != null) {
            specialNamingManager.reload();
        }
        if (copperOxidationManager != null) {
            copperOxidationManager.reload();
        }
        if (beehiveInfoManager != null) {
            beehiveInfoManager.reload();
        }
        if (autoBestToolManager != null) {
            autoBestToolManager.reload();
        }
        if (netherRoofPassManager != null) {
            netherRoofPassManager.reload();
        }
        if (phantomControlManager != null) {
            phantomControlManager.reload();
        }
        if (anvilPenaltyManager != null) {
            anvilPenaltyManager.reload();
        }
        if (specialEnchantManager != null) {
            specialEnchantManager.reload();
        }
        if (chatItemShowcaseManager != null) {
            chatItemShowcaseManager.reload();
        }
        if (decorEditorManager != null) {
            decorEditorManager.reload();
        }
        if (poseManager != null) {
            poseManager.reload();
        }
        if (mcMmoBridgeManager != null) {
            mcMmoBridgeManager.reload();
        }
    }

    @Override
    public @NotNull FileConfiguration getConfig() {
        return configManager != null ? configManager.getMergedConfig() : super.getConfig();
    }

    /** 取得僅包含根目錄 config.yml 的核心設定物件（供 mergeDefaultConfig 與 ConfigManager 遷移使用） */
    public FileConfiguration getCoreConfig() {
        return super.getConfig();
    }

    private void mergeDefaultConfig() {
        try (InputStream defaultStream = getResource("config.yml")) {
            if (defaultStream == null) {
                return;
            }
            File configFile = new File(getDataFolder(), "config.yml");
            if (!configFile.exists()) {
                return;
            }
            String defaultText = new String(defaultStream.readAllBytes(), StandardCharsets.UTF_8);
            String existingText = Files.readString(configFile.toPath(), StandardCharsets.UTF_8);
            CommentPreservingYamlMerger.MergeResult result =
                    CommentPreservingYamlMerger.mergeText(existingText, defaultText);

            if (result.addedKeys() > 0) {
                File backupFile = new File(getDataFolder(), "config.yml.bak");
                Files.copy(configFile.toPath(), backupFile.toPath(), StandardCopyOption.REPLACE_EXISTING);
                Files.writeString(configFile.toPath(), result.content(), StandardCharsets.UTF_8);
                reloadConfig();
                getLogger().info("已自動補齊 " + result.addedKeys() + " 項新版本預設設定至 config.yml（已保留註解，舊設定備份為 config.yml.bak）。");
            }
        } catch (IOException e) {
            getLogger().warning("自動合併新版 config.yml 設定時發生錯誤: " + e.getMessage());
        }
    }

    private void registerListeners() {
        PluginManager pluginManager = getServer().getPluginManager();
        pluginManager.registerEvents(this.guiListener, this);
        pluginManager.registerEvents(this.chatInputManager, this);
        pluginManager.registerEvents(this.jadeHudManager, this);
        pluginManager.registerEvents(this.trashFilterManager, this);
        pluginManager.registerEvents(this.tpaRequestManager, this);
        pluginManager.registerEvents(new MenuShortcutListener(this), this);
        pluginManager.registerEvents(this.claimManager.playtimeManager(), this);
        pluginManager.registerEvents(this.selectionManager, this);
        pluginManager.registerEvents(this.landProtectionListener, this);

        if (pluginManager.isPluginEnabled("Essentials")) {
            pluginManager.registerEvents(new EssentialsTpaListener(this.tpaRequestManager), this);
        } else {
            getLogger().warning("未偵測到 EssentialsX，已略過 TPA 事件監聽器註冊。");
        }
    }

    private void registerCommands() {
        PluginCommand command = getCommand("sfbridge");
        if (command != null) {
            MainCommand mainCommand = new MainCommand(this);
            command.setExecutor(mainCommand);
            command.setTabCompleter(mainCommand);
        } else {
            getLogger().warning("找不到指令 'sfbridge'，請確認 plugin.yml 是否已正確註冊。");
        }
        PluginCommand linvCommand = getCommand("linv");
        if (linvCommand != null) {
            LinkedInventoryCommand linvCmd = new LinkedInventoryCommand(this.researchSyncManager, this.linkedInventoryManager);
            linvCommand.setExecutor(linvCmd);
            linvCommand.setTabCompleter(linvCmd);
        } else {
            getLogger().warning("找不到指令 'linv'，請確認 plugin.yml 是否已正確註冊。");
        }
        PluginCommand soulCommand = getCommand("soul");
        if (soulCommand != null) {
            SoulCommand soulCmd = new SoulCommand(this);
            soulCommand.setExecutor(soulCmd);
            soulCommand.setTabCompleter(soulCmd);
        } else {
            getLogger().warning("找不到指令 'soul'，請確認 plugin.yml 是否已正確註冊。");
        }
        PluginCommand landCommand = getCommand("land");
        if (landCommand != null) {
            LandCommand landCmd = new LandCommand(this);
            landCommand.setExecutor(landCmd);
            landCommand.setTabCompleter(landCmd);
        } else {
            getLogger().warning("找不到指令 'land'，請確認 plugin.yml 是否已正確註冊。");
        }
        PluginCommand btCommand = getCommand("bt");
        if (btCommand != null) {
            btCommand.setExecutor(new BestToolCommand(this));
        } else {
            getLogger().warning("找不到指令 'bt'，請確認 plugin.yml 是否已正確註冊。");
        }
        PluginCommand ptCommand = getCommand("pt");
        if (ptCommand != null) {
            PhantomCommand ptCmd = new PhantomCommand(this);
            ptCommand.setExecutor(ptCmd);
            ptCommand.setTabCompleter(ptCmd);
        } else {
            getLogger().warning("找不到指令 'pt'，請確認 plugin.yml 是否已正確註冊。");
        }
        PluginCommand rctCommand = getCommand("rct");
        if (rctCommand != null) {
            rctCommand.setExecutor(new RepairCostCommand(this));
        } else {
            getLogger().warning("找不到指令 'rct'，請確認 plugin.yml 是否已正確註冊。");
        }
        PoseCommand poseCommand = new PoseCommand(this);
        PluginCommand sitCommand = getCommand("sit");
        if (sitCommand != null) {
            sitCommand.setExecutor(poseCommand);
        }
        PluginCommand crawlCommand = getCommand("crawl");
        if (crawlCommand != null) {
            crawlCommand.setExecutor(poseCommand);
        }
        PluginCommand offhandCommand = getCommand("offhand");
        if (offhandCommand != null) {
            offhandCommand.setExecutor(new OffhandCommand());
        }
    }

    public static SFUtilityBridge getInstance() { return instance; }
    public ServiceManager getServiceManager() { return serviceManager; }
    public ChatInputManager getChatInputManager() { return chatInputManager; }
    public MenuSessionManager getMenuSessionManager() { return menuSessionManager; }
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
    public StorageNetworkManager getStorageNetworkManager() { return storageNetworkManager; }
    public ChunkLoaderManager getChunkLoaderManager() { return chunkLoaderManager; }
    public TutorialManager getTutorialManager() { return tutorialManager; }
    public MaterialPlannerManager getMaterialPlannerManager() { return materialPlannerManager; }
    public MultiblockManager getMultiblockManager() { return multiblockManager; }
    public DebugStickManager getDebugStickManager() { return debugStickManager; }
    public LeashEnhancementManager getLeashEnhancementManager() { return leashEnhancementManager; }
    public FarmManagerService getFarmManagerService() { return farmManagerService; }
    public AgroMachineService getAgroMachineService() { return agroMachineService; }
    public PlayerPreferencesManager getPlayerPreferencesManager() { return playerPreferencesManager; }
    public ChatItemShowcaseManager getChatItemShowcaseManager() { return chatItemShowcaseManager; }
    public MultiblockHologramManager getMultiblockHologramManager() { return multiblockHologramManager; }
    public ModuleRegistry getModuleRegistry() { return moduleRegistry; }

    /**
     * 註冊可透過 {@code /sfbridge reload <模組>} 單獨熱重載的核心模組清單。
     */
    private void registerManagedModules() {
        moduleRegistry.registerSimple("land", "領地系統", () -> { if (claimManager != null) claimManager.reload(); });
        moduleRegistry.registerSimple("storage", "簡易儲物網路", () -> { if (storageNetworkManager != null) storageNetworkManager.reload(); });
        moduleRegistry.registerSimple("farm", "農場與自動化農牧系統", () -> {
            if (farmManagerService != null) farmManagerService.reload();
            if (agroMachineService != null) agroMachineService.reload();
        });
        moduleRegistry.registerSimple("enchant", "特殊附魔系統", () -> { if (specialEnchantManager != null) specialEnchantManager.reload(); });
        moduleRegistry.registerSimple("chat", "聊天物品展示", () -> { if (chatItemShowcaseManager != null) chatItemShowcaseManager.reload(); });
        moduleRegistry.registerSimple("hud", "Jade 與側邊欄 HUD", () -> {
            if (jadeHudManager != null) jadeHudManager.reload();
            if (sidebarInfoManager != null) sidebarInfoManager.reload();
        });
        moduleRegistry.registerSimple("discord", "Discord 雙向橋接", () -> { if (discordBridgeManager != null) discordBridgeManager.reload(); });
        moduleRegistry.registerSimple("survival", "生存便利模組（命名／銅塊／蜂箱／工具／夜魅／鐵砧／基岩穿透）", () -> {
            if (specialNamingManager != null) specialNamingManager.reload();
            if (copperOxidationManager != null) copperOxidationManager.reload();
            if (beehiveInfoManager != null) beehiveInfoManager.reload();
            if (autoBestToolManager != null) autoBestToolManager.reload();
            if (netherRoofPassManager != null) netherRoofPassManager.reload();
            if (phantomControlManager != null) phantomControlManager.reload();
            if (anvilPenaltyManager != null) anvilPenaltyManager.reload();
            if (villagerInventoryManager != null) villagerInventoryManager.reload();
            if (leashEnhancementManager != null) leashEnhancementManager.reload();
            if (decorEditorManager != null) decorEditorManager.reload();
            if (poseManager != null) poseManager.reload();
            if (mcMmoBridgeManager != null) mcMmoBridgeManager.reload();
        });
        moduleRegistry.registerSimple("tutorial", "新手教學系統", () -> { if (tutorialManager != null) tutorialManager.reload(); });
        moduleRegistry.registerSimple("planner", "材料規劃器", () -> { if (materialPlannerManager != null) materialPlannerManager.reload(); });
        moduleRegistry.registerSimple("chunkloader", "區塊加載器", () -> { if (chunkLoaderManager != null) chunkLoaderManager.reload(); });
    }

    /**
     * 重新讀取設定檔後，單獨熱重載指定模組。
     */
    public boolean reloadSingleModule(String moduleId) {
        if (moduleRegistry == null || moduleRegistry.get(moduleId) == null) {
            return false;
        }
        reloadConfig();
        if (configManager != null) {
            configManager.reload();
        }
        return moduleRegistry.reloadModule(moduleId);
    }
    public VillagerInventoryManager getVillagerInventoryManager() { return villagerInventoryManager; }
    public SpecialNamingManager getSpecialNamingManager() { return specialNamingManager; }
    public CopperOxidationManager getCopperOxidationManager() { return copperOxidationManager; }
    public BeehiveInfoManager getBeehiveInfoManager() { return beehiveInfoManager; }
    public AutoBestToolManager getAutoBestToolManager() { return autoBestToolManager; }
    public NetherRoofPassManager getNetherRoofPassManager() { return netherRoofPassManager; }
    public PhantomControlManager getPhantomControlManager() { return phantomControlManager; }
    public AnvilPenaltyManager getAnvilPenaltyManager() { return anvilPenaltyManager; }
    public SpecialEnchantManager getSpecialEnchantManager() { return specialEnchantManager; }
    public DecorEditorManager getDecorEditorManager() { return decorEditorManager; }
    public PoseManager getPoseManager() { return poseManager; }
    public McMmoBridgeManager getMcMmoBridgeManager() { return mcMmoBridgeManager; }



    @Override
    public @NotNull JavaPlugin getJavaPlugin() { return this; }

    @Override
    public @Nullable String getBugTrackerURL() { return null; }
}