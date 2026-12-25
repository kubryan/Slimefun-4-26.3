package com.kubryan.sfutilitybridge.flux;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * {@code /flux} 遠端通量無線電力監控指令（自動分流 Java 54 格 GUI 與基岩原生表單）。
 */
public final class FluxCommand implements CommandExecutor, TabCompleter {

    private final SFUtilityBridge plugin;

    public FluxCommand(SFUtilityBridge plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(
            @NotNull CommandSender sender,
            @NotNull Command command,
            @NotNull String label,
            @NotNull String[] args
    ) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage("此指令僅限玩家於遊戲內使用。");
            return true;
        }
        FluxEnergyManager mgr = plugin.getFluxEnergyManager();
        if (mgr == null || !mgr.isFeatureEnabled()) {
            BaseMenu.sendConfigMessage(plugin, player, "messages.feature-not-enabled", "&e通量無線電力網路目前已停用。");
            return true;
        }
        mgr.openRemoteOverview(player);
        return true;
    }

    @Override
    public @Nullable List<String> onTabComplete(
            @NotNull CommandSender sender,
            @NotNull Command command,
            @NotNull String alias,
            @NotNull String[] args
    ) {
        return List.of();
    }
}
