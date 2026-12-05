package com.kubryan.sfutilitybridge;

import com.kubryan.sfutilitybridge.command.MainCommand;
import com.kubryan.sfutilitybridge.cooldown.CooldownManager;
import com.kubryan.sfutilitybridge.durability.DurabilityGuardManager;
import com.kubryan.sfutilitybridge.filter.TrashFilterManager;
import com.kubryan.sfutilitybridge.gui.MenuSessionManager;
import com.kubryan.sfutilitybridge.hud.JadeHudManager;
import com.kubryan.sfutilitybridge.input.ChatInputManager;
import com.kubryan.sfutilitybridge.listener.GUIListener;
import com.kubryan.sfutilitybridge.service.ServiceManager;
import com.kubryan.sfutilitybridge.slimefun.SlimefunRegistry;
import com.kubryan.sfutilitybridge.tpa.EssentialsTpaListener;
import com.kubryan.sfutilitybridge.tpa.TpaRequestManager;
import io.github.thebusybiscuit.slimefun4.api.SlimefunAddon;
import org.bukkit.command.PluginCommand;
import org.bukkit.plugin.PluginManager;
import com.kubryan.sfutilitybridge.bedrock.BedrockFormManager;
import org.bukkit.plugin.java.JavaPlugin;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

public class SFUtilityBridge extends JavaPlugin implements SlimefunAddon {

    private static SFUtilityBridge instance;

    private ServiceManager serviceManager;
    private ChatInputManager chatInputManager;
    private MenuSessionManager menuSessionManager;
    private GUIListener guiListener;
    private CooldownManager cooldownManager;
    private JadeHudManager jadeHudManager;
    private TrashFilterManager trashFilterManager;
    private DurabilityGuardManager durabilityGuardManager;
    private TpaRequestManager tpaRequestManager;

    @Override
    public void onEnable() {
        instance = this;
        saveDefaultConfig();

        this.serviceManager = new ServiceManager(this);
        this.chatInputManager = new ChatInputManager(this);
        this.cooldownManager = new CooldownManager(this);
        this.guiListener = new GUIListener();
        this.jadeHudManager = new JadeHudManager(this);
        this.trashFilterManager = new TrashFilterManager(this);
        this.durabilityGuardManager = new DurabilityGuardManager(this);
        this.tpaRequestManager = new TpaRequestManager(this);
        this.bedrockFormManager = new BedrockFormManager(this);

        registerListeners();
        registerCommands();

        // 僅於開服時向 Slimefun4 註冊一次指南入口
        new SlimefunRegistry(this).register();
        this.jadeHudManager.start();
    }

    @Override
    public void onDisable() {
        GUIListener.closeAllMenus();
        if (jadeHudManager != null) {
            jadeHudManager.shutdown();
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
        instance = null;
    }

    public void reloadPlugin() {
        GUIListener.closeAllMenus();
        reloadConfig();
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
        if (durabilityGuardManager != null) {
            durabilityGuardManager.reload();
        }
        if (tpaRequestManager != null) {
            tpaRequestManager.reload();
        }
        if (bedrockFormManager != null) {
            bedrockFormManager.reload();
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
    }

    public static SFUtilityBridge getInstance() {
        return instance;
    }

    public ServiceManager getServiceManager() {
        return serviceManager;
    }

    public ChatInputManager getChatInputManager() {
        return chatInputManager;
    }

    public MenuSessionManager getMenuSessionManager() {
        return menuSessionManager;
    }

    public GUIListener getGuiListener() {
        return guiListener;
    }

    public CooldownManager getCooldownManager() {
        return cooldownManager;
    }

    public TrashFilterManager getTrashFilterManager() {
        return trashFilterManager;
    }

    public JadeHudManager getJadeHudManager() {
        return jadeHudManager;
    }

    public DurabilityGuardManager getDurabilityGuardManager() {
        return durabilityGuardManager;
    }

    public TpaRequestManager getTpaRequestManager() {
        return tpaRequestManager;
    }

    private BedrockFormManager bedrockFormManager;

    public BedrockFormManager getBedrockFormManager() {return bedrockFormManager;}

    @Override
    public @NotNull JavaPlugin getJavaPlugin() {
        return this;
    }

    @Override
    public @Nullable String getBugTrackerURL() {
        return null;
    }
}