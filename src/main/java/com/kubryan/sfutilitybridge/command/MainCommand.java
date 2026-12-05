package com.kubryan.sfutilitybridge.command;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import com.kubryan.sfutilitybridge.gui.MainMenu;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

import java.util.Collections;
import java.util.List;
import java.util.Locale;

public class MainCommand implements CommandExecutor, TabCompleter {

    public static final String PERMISSION_USE = "sfutilitybridge.use";
    public static final String PERMISSION_ADMIN = "sfutilitybridge.admin";

    private final SFUtilityBridge plugin;

    public MainCommand(SFUtilityBridge plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(
            @NotNull CommandSender sender,
            @NotNull Command command,
            @NotNull String label,
            @NotNull String[] args
    ) {
        if (args.length > 0 && args[0].equalsIgnoreCase("reload")) {
            if (!sender.hasPermission(PERMISSION_ADMIN)) {
                BaseMenu.sendConfigMessage(
                        plugin,
                        sender,
                        "messages.no-permission",
                        "&c你沒有使用此指令的權限。"
                );
                return true;
            }

            plugin.reloadPlugin();
            BaseMenu.sendConfigMessage(
                    plugin,
                    sender,
                    "messages.reload-success",
                    "&a已重新載入 SFUtilityBridge 設定檔與服務模組。"
            );
            return true;
        }

        if (!(sender instanceof Player player)) {
            BaseMenu.sendConfigMessage(
                    plugin,
                    sender,
                    "messages.player-only",
                    "&c此指令僅限遊戲內玩家執行。"
            );
            return true;
        }

        if (!player.hasPermission(PERMISSION_USE)) {
            BaseMenu.sendConfigMessage(
                    plugin,
                    player,
                    "messages.no-permission",
                    "&c你沒有使用此指令的權限。"
            );
            return true;
        }

        new MainMenu(plugin, player).open();
        return true;
    }

    @Override
    public @NotNull List<String> onTabComplete(
            @NotNull CommandSender sender,
            @NotNull Command command,
            @NotNull String alias,
            @NotNull String[] args
    ) {
        if (args.length == 1 && sender.hasPermission(PERMISSION_ADMIN)) {
            String prefix = args[0].toLowerCase(Locale.ROOT);
            if ("reload".startsWith(prefix)) {
                return List.of("reload");
            }
        }
        return Collections.emptyList();
    }
}