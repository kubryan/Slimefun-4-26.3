package com.kubryan.sfutilitybridge.command;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import com.kubryan.sfutilitybridge.gui.MainMenu;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

public class MenuCommand implements CommandExecutor {

    private final SFUtilityBridge plugin;

    public MenuCommand(SFUtilityBridge plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player)) {
            sender.sendMessage("§c此指令僅限玩家使用。");
            return true;
        }

        Player player = (Player) sender;
        if (args.length > 0 && args[0].equalsIgnoreCase("acc")) {
            String[] forwarded = (args.length > 1) ? java.util.Arrays.copyOfRange(args, 1, args.length) : new String[0];
            new com.kubryan.sfutilitybridge.accessory.AccessoryCommand(plugin).onCommand(sender, command, label, forwarded);
            return true;
        }
        if (args.length > 0 && (args[0].equalsIgnoreCase("fish") || args[0].equalsIgnoreCase("fishing"))) {
            if (plugin.getFishingManager() != null) {
                plugin.getFishingManager().openCodex(player);
            }
            return true;
        }
        if (!player.hasPermission("sfutilitybridge.menu")) {
            player.sendMessage("§c你沒有權限開啟橋接終端。");
            return true;
        }

        if (plugin.getHomeTeleportAnimationManager() != null
                && plugin.getHomeTeleportAnimationManager().isAnimating(player)) {
            BaseMenu.sendConfigMessage(
                    plugin,
                    player,
                    "messages.home-teleport-in-progress",
                    "&e你目前正在進行家園傳送，請稍候。"
            );
            return true;
        }

        new MainMenu(plugin, player).open();
        return true;
    }
}