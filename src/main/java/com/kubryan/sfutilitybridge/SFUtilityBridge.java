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
import com.kubryan.sfutilitybridge.land.ClaimManager;
import com.kubryan.sfutilitybridge.land.LandProtectionListener;
import com.kubryan.sfutilitybridge.land.SelectionManager;
import com.kubryan.sfutilitybridge.listener.GUIListener;
import com.kubryan.sfutilitybridge.manager.AccountLinkManager;
import com.kubryan.sfutilitybridge.manager.LinkedInventoryManager;
import com.kubryan.sfutilitybridge.mining.VeinMinerManager;
import com.kubryan.sfutilitybridge.network.NetworkBindingManager;
import com.kubryan.sfutilitybridge.network.NetworkTerminalMenu;
import com.kubryan.sfutilitybridge.network.NetworkTransferService;
import com.kubryan.sfutilitybridge.network.WirelessRemoteListener;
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
import com.kubryan.sfutilitybridge.command.SoulCommand;
import com.kubryan.sfutilitybridge.leafdecay.FastLeafDecayManager;
import com.kubryan.sfutilitybridge.quiz.AmmoQuizManager;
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
    private NetworkBindingManager networkBindingManager;
    private NetworkTransferService networkTransferService;
    private NetworkTerminalMenu networkTerminalMenu;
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
    private HomeTeleportAnimationManager homeTeleportAnimationManager;
    private ClaimManager claimManager;
    private BoundaryDisplayManager boundaryDisplayManager;
    private SelectionManager selectionManager;
    private LandProtectionListener landProtectionListener;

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
        this.ammoQuizManager = new AmmoQuizManager(this);
        this.soulProjectionManager = new SoulProjectionManager(this);

        if (getCommand("sfu") != null) {
            getCommand("sfu").setExecutor(new MenuCommand(this));
        }

        this.networkBindingManager = new NetworkBindingManager(this);
        this.networkTransferService = new NetworkTransferService(this, networkBindingManager);
        this.networkTerminalMenu = new NetworkTerminalMenu(this, networkBindingManager, networkTransferService);

        PluginManager pm = getServer().getPluginManager();
        if (pm.isPluginEnabled("Networks")) {
            pm.registerEvents(networkTerminalMenu, this);
            pm.registerEvents(new WirelessRemoteListener(this, networkBindingManager, networkTerminalMenu), this);
        }
        if (pm.isPluginEnabled("Slimefun")) {
            pm.registerEvents(new MultiblockBatchListener(this), this);
            pm.registerEvents(this.questManager, this);
            pm.registerEvents(this.discordBridgeManager.getEventNotifier().createSlimefunListener(), this);
            pm.registerEvents(this.foodTooltipManager, this);
        }
        pm.registerEvents(this.discordBridgeManager.getChatListener(), this);
        pm.registerEvents(this.discordBridgeManager.getEventNotifier(), this);
        pm.registerEvents(this.ammoQuizManager, this);
        pm.registerEvents(this.soulProjectionManager, this);
        pm.registerEvents(this.sidebarInfoManager, this);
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
    }

    @Override
    public void onDisable() {
        if (homeTeleportAnimationManager != null) {
            homeTeleportAnimationManager.shutdown();
        }
        if (soulProjectionManager != null) {
            soulProjectionManager.shutdown();
        }
        if (linkedInventoryManager != null) {
            linkedInventoryManager.shutdown();
        }
        GUIListener.closeAllMenus();
        if (jadeHudManager != null) {
            jadeHudManager.shutdown();
        }
        if (sidebarInfoManager != null) {
            sidebarInfoManager.shutdown();
        }
        if (fastLeafDecayManager != null) {
            fastLeafDecayManager.shutdown();
        }
        if (treeChopManager != null) {
            treeChopManager.shutdown();
        }
        if (veinMinerManager != null) {
            veinMinerManager.shutdown();
        }
        if (waypointManager != null) {
            waypointManager.shutdown();
        }
        if (questManager != null) {
            questManager.shutdown();
        }
        if (durabilityGuardManager != null) {
            durabilityGuardManager.shutdown();
        }
        if (tpaRequestManager != null) {
            tpaRequestManager.shutdown();
        }
        if (chatInputManager != null) {
            chatInputManager.shutdown();
        }
        if (cooldownManager != null) {
            cooldownManager.clearAll();
        }
        if (accountLinkManager != null) {
            accountLinkManager.saveSync();
        }
        if (researchSyncManager != null) {
            researchSyncManager.shutdown();
        }
        if (xpBankManager != null) {
            xpBankManager.shutdown();
        }
        if (networkBindingManager != null) {
            networkBindingManager.saveSync();
        }
        if (networkTransferService != null) {
            networkTransferService.clearAll();
        }
        if (autoRestartManager != null) {
            autoRestartManager.shutdown();
        }
        if (foodTooltipManager != null) {
            foodTooltipManager.shutdown();
        }
        if (ammoQuizManager != null) {
            ammoQuizManager.shutdown();
        }
        if (discordBridgeManager != null) {
            discordBridgeManager.shutdown();
        }
        if (selectionManager != null) {
            selectionManager.shutdown();
        }
        if (boundaryDisplayManager != null) {
            boundaryDisplayManager.shutdown();
        }
        if (claimManager != null) {
            claimManager.shutdown();
        }
        // 所有模組皆已完成最後同步落盤後，才關閉資料庫連線池與背景執行緒
        if (databaseManager != null) {
            databaseManager.shutdown();
        }
        instance = null;
    }

    public void reloadPlugin() {
        GUIListener.closeAllMenus();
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
        if (linkedInventoryManager != null) {
            linkedInventoryManager.shutdown();
        }
        if (accountLinkManager != null) {
            accountLinkManager.save();
        }
        if (claimManager != null) {
            claimManager.reload();
        }
    }

    private void mergeDefaultConfig() {
        try (InputStream defaultStream = getResource("config.yml")) {
            if (defaultStream == null) {
                return;
            }
            YamlConfiguration defaultConfig = YamlConfiguration.loadConfiguration(
                    new InputStreamReader(defaultStream, StandardCharsets.UTF_8)
            );
            FileConfiguration currentConfig = getConfig();
            int addedCount = 0;

            for (String key : defaultConfig.getKeys(true)) {
                if (defaultConfig.isConfigurationSection(key)) {
                    continue;
                }
                if (key.startsWith("worlds.") && currentConfig.isConfigurationSection("worlds")) {
                    continue;
                }
                if (!currentConfig.contains(key)) {
                    currentConfig.set(key, defaultConfig.get(key));
                    addedCount++;
                }
            }

            if (addedCount > 0) {
                File configFile = new File(getDataFolder(), "config.yml");
                if (configFile.exists()) {
                    File backupFile = new File(getDataFolder(), "config.yml.bak");
                    Files.copy(configFile.toPath(), backupFile.toPath(), StandardCopyOption.REPLACE_EXISTING);
                }
                saveConfig();
                getLogger().info("已自動補齊 " + addedCount + " 項新版本預設設定至 config.yml（舊設定已備份為 config.yml.bak）。");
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
        pluginManager.registerEvents(this.durabilityGuardManager, this);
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
    public NetworkBindingManager getNetworkBindingManager() { return networkBindingManager; }
    public NetworkTransferService getNetworkTransferService() { return networkTransferService; }
    public NetworkTerminalMenu getNetworkTerminalMenu() { return networkTerminalMenu; }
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
    public HomeTeleportAnimationManager getHomeTeleportAnimationManager() { return homeTeleportAnimationManager; }
    public ClaimManager getClaimManager() { return claimManager; }
    public BoundaryDisplayManager getBoundaryDisplayManager() { return boundaryDisplayManager; }
    public SelectionManager getSelectionManager() { return selectionManager; }



    @Override
    public @NotNull JavaPlugin getJavaPlugin() { return this; }

    @Override
    public @Nullable String getBugTrackerURL() { return null; }
}