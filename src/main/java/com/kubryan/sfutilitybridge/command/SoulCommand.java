package com.kubryan.sfutilitybridge.command;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import com.kubryan.sfutilitybridge.soul.SoulProjectionManager;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * 靈魂出竅獨立指令：/soul（切換出竅／回魂），管理員可執行 /soul <玩家> 強制結束他人出竅狀態。
 */
public final class SoulCommand implements CommandExecutor, TabCompleter {

    public static final String PERMISSION_USE = "sfutilitybridge.soul";

    private final SFUtilityBridge plugin;

    public SoulCommand(SFUtilityBridge plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(
            @NotNull CommandSender sender,
            @NotNull Command command,
            @NotNull String label,
            @NotNull String[] args
    ) {
        SoulProjectionManager soulManager = plugin.getSoulProjectionManager();
        if (soulManager == null || !soulManager.isFeatureEnabled()) {
            BaseMenu.sendConfigMessage(plugin, sender, "messages.feature-not-enabled", "&e此功能目前已停用。");
            return true;
        }

        if (args.length >= 1) {
            if (!sender.hasPermission(MainCommand.PERMISSION_ADMIN)) {
                BaseMenu.sendConfigMessage(plugin, sender, "messages.no-permission", "&c你沒有使用此功能的權限。");
                return true;
            }
            Player target = Bukkit.getPlayerExact(args[0]);
            if (target == null || !target.isOnline()) {
                sender.sendMessage(BaseMenu.colorizeItemText("&c找不到在線玩家：&f" + args[0]));
                return true;
            }
            if (!soulManager.isProjecting(target)) {
                sender.sendMessage(BaseMenu.colorizeItemText("&7玩家 &f" + target.getName() + " &7目前未處於靈魂出竅狀態。"));
                return true;
            }
            soulManager.returnToBody(target, SoulProjectionManager.ReturnReason.ADMIN);
            sender.sendMessage(BaseMenu.colorizeItemText("&a已強制結束 &f" + target.getName() + " &a的靈魂出竅狀態。"));
            return true;
        }

        if (!(sender instanceof Player player)) {
            BaseMenu.sendConfigMessage(plugin, sender, "messages.player-only", "&c此指令僅限遊戲內玩家執行。");
            return true;
        }

        if (!player.hasPermission(PERMISSION_USE)) {
            BaseMenu.sendConfigMessage(plugin, player, "messages.no-permission", "&c你沒有使用此功能的權限。");
            return true;
        }

        soulManager.toggle(player);
        return true;
    }

    @Override
    public @NotNull List<String> onTabComplete(
            @NotNull CommandSender sender,
            @NotNull Command command,
            @NotNull String alias,
            @NotNull String[] args
    ) {
        if (args.length == 1 && sender.hasPermission(MainCommand.PERMISSION_ADMIN)) {
            SoulProjectionManager soulManager = plugin.getSoulProjectionManager();
            if (soulManager == null) {
                return Collections.emptyList();
            }
            String prefix = args[0].toLowerCase(Locale.ROOT);
            List<String> names = new ArrayList<>();
            for (Player online : Bukkit.getOnlinePlayers()) {
                if (soulManager.isProjecting(online) && online.getName().toLowerCase(Locale.ROOT).startsWith(prefix)) {
                    names.add(online.getName());
                }
            }
            return names;
        }
        return Collections.emptyList();
    }
}
