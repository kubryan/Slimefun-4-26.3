package com.kubryan.sfutilitybridge.pose;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

/**
 * {@code /sit} 與 {@code /crawl} 互動動作指令。
 */
public final class PoseCommand implements CommandExecutor {

    private final SFUtilityBridge plugin;

    public PoseCommand(SFUtilityBridge plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command, @NotNull String label, @NotNull String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage("此指令僅限玩家使用。");
            return true;
        }
        PoseManager mgr = plugin.getPoseManager();
        if (mgr == null) {
            return true;
        }
        if (command.getName().equalsIgnoreCase("crawl")) {
            mgr.toggleCrawl(player);
        } else {
            mgr.toggleSitInPlace(player);
        }
        return true;
    }
}
