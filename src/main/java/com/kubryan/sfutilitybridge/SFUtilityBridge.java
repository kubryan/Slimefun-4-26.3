package com.kubryan.sfutilitybridge;

import com.kubryan.sfutilitybridge.command.MainCommand;
import com.kubryan.sfutilitybridge.gui.MenuSessionManager;
import com.kubryan.sfutilitybridge.input.ChatInputManager;
import com.kubryan.sfutilitybridge.listener.GUIListener;
import com.kubryan.sfutilitybridge.service.ServiceManager;
import io.github.thebusybiscuit.slimefun4.api.SlimefunAddon;
import org.bukkit.command.PluginCommand;
import org.bukkit.plugin.PluginManager;
import org.bukkit.plugin.java.JavaPlugin;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

public class SFUtilityBridge extends JavaPlugin implements SlimefunAddon {

    private static SFUtilityBridge instance;

    private ServiceManager serviceManager;
    private ChatInputManager chatInputManager;
    private MenuSessionManager menuSessionManager;
    private GUIListener guiListener;

    @Override
    public void onEnable() {
        instance = this;
        saveDefaultConfig();

        this.serviceManager = new ServiceManager(this);
        this.chatInputManager = new ChatInputManager(this);
        this.menuSessionManager = new MenuSessionManager();
        this.guiListener = new GUIListener(this);

        registerListeners();
        registerCommands();

        getLogger().info("SFUtilityBridge 已啟用（GUI 與服務框架已載入）。");
    }

    @Override
    public void onDisable() {
        if (chatInputManager != null) {
            chatInputManager.clearAll();
        }
        if (menuSessionManager != null) {
            menuSessionManager.clearAll();
        }
        instance = null;
        getLogger().info("SFUtilityBridge 已停用。");
    }

    public void reloadPlugin() {
        reloadConfig();
        if (chatInputManager != null) {
            chatInputManager.clearAll();
        }
        if (serviceManager != null) {
            serviceManager.reload();
        }
    }

    private void registerListeners() {
        PluginManager pluginManager = getServer().getPluginManager();
        pluginManager.registerEvents(this.guiListener, this);
        pluginManager.registerEvents(this.chatInputManager, this);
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

    @Override
    public @NotNull JavaPlugin getJavaPlugin() {
        return this;
    }

    @Override
    public @Nullable String getBugTrackerURL() {
        return null;
    }
}