package com.kubryan.sfutilitybridge;

import com.kubryan.sfutilitybridge.command.MainCommand;
import com.kubryan.sfutilitybridge.listener.GUIListener;
import io.github.thebusybiscuit.slimefun4.api.SlimefunAddon;
import org.bukkit.command.PluginCommand;
import org.bukkit.plugin.java.JavaPlugin;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

public class SFUtilityBridge extends JavaPlugin implements SlimefunAddon {

    private static SFUtilityBridge instance;
    private GUIListener guiListener;

    @Override
    public void onEnable() {
        instance = this;
        saveDefaultConfig();

        registerListeners();
        registerCommands();

        getLogger().info("SFUtilityBridge 已啟用（GUI 系統已載入）。");
    }

    @Override
    public void onDisable() {
        if (guiListener != null) {
            guiListener.clearAllSessions();
        }
        instance = null;
        getLogger().info("SFUtilityBridge 已停用。");
    }

    private void registerListeners() {
        this.guiListener = new GUIListener(this);
        getServer().getPluginManager().registerEvents(this.guiListener, this);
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

    public GUIListener getGuiListener() {
        return guiListener;
    }

    @Override
    public @NotNull JavaPlugin getJavaPlugin() {
        return this;
    }

    @Override
    public @Nullable String getBugTrackerURL() {
        // 請保留你原本專案設定的 URL（若原本為 null 則維持 null）
        return null;
    }
}