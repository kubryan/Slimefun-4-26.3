package com.kubryan.sfutilitybridge.accessory;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.command.MainCommand;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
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
 * 飾品欄快捷指令：{@code /acc [charm|combat|relic]} 與管理員維運指令 {@code /acc admin <view|backup|restore> <player> [page]}。
 */
public final class AccessoryCommand implements CommandExecutor, TabCompleter {

    private final SFUtilityBridge plugin;

    public AccessoryCommand(SFUtilityBridge plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(
            @NotNull CommandSender sender,
            @NotNull Command command,
            @NotNull String label,
            @NotNull String[] args
    ) {
        AccessoryManager mgr = plugin.getAccessoryManager();
        if (mgr == null || !mgr.getConfig().isEnabled()) {
            sender.sendMessage(BaseMenu.colorizeItemText("&c[飾品] 飾品欄系統目前未啟用。"));
            return true;
        }

        if (args.length > 0 && args[0].equalsIgnoreCase("admin")) {
            handleAdmin(sender, mgr, args);
            return true;
        }

        if (!(sender instanceof Player player)) {
            sender.sendMessage(BaseMenu.colorizeItemText("&c此指令僅限玩家執行。"));
            return true;
        }

        if (args.length == 0) {
            mgr.openHub(player);
            return true;
        }
        AccessoryPage page = AccessoryPage.fromId(args[0]);
        if (page == null) {
            player.sendMessage(BaseMenu.colorizeItemText("&e用法：/acc [charm|combat|relic]"));
            return true;
        }
        mgr.openPage(player, page);
        return true;
    }

    private void handleAdmin(CommandSender sender, AccessoryManager mgr, String[] args) {
        if (!sender.hasPermission(MainCommand.PERMISSION_ADMIN)) {
            BaseMenu.sendConfigMessage(plugin, sender, "messages.no-permission", "&c你沒有使用此指令的權限。");
            return;
        }
        if (args.length < 3) {
            sender.sendMessage(BaseMenu.colorizeItemText("&e用法：/acc admin <view|backup|restore> <玩家名稱> [charm|combat|relic]"));
            return;
        }
        String action = args[1].toLowerCase(Locale.ROOT);
        OfflinePlayer target = Bukkit.getOfflinePlayer(args[2]);
        switch (action) {
            case "view" -> {
                if (!(sender instanceof Player admin)) {
                    sender.sendMessage(BaseMenu.colorizeItemText("&cview 指令需由線上管理員執行以開啟 GUI。"));
                    return;
                }
                AccessoryPage page = args.length >= 4 ? AccessoryPage.fromId(args[3]) : AccessoryPage.RELIC;
                if (page == null) page = AccessoryPage.RELIC;
                mgr.openAdminReadOnlyView(admin, target.getUniqueId(), page);
            }
            case "backup" -> {
                boolean ok = mgr.getRepository().createBackupSync(target.getUniqueId());
                sender.sendMessage(BaseMenu.colorizeItemText(
                        ok ? "&a[飾品] 已建立玩家 " + args[2] + " 的飾品快照備份。"
                                : "&c[飾品] 備份失敗（請確認資料庫已啟用）。"
                ));
            }
            case "restore" -> {
                boolean ok = mgr.getRepository().restoreBackupSync(target.getUniqueId());
                if (ok && target.isOnline() && target.getPlayer() != null) {
                    mgr.getEffectEngine().recalculatePlayerAttributes(target.getPlayer());
                }
                sender.sendMessage(BaseMenu.colorizeItemText(
                        ok ? "&a[飾品] 已從備份還原玩家 " + args[2] + " 的飾品資料。"
                                : "&c[飾品] 找不到該玩家的飾品備份或還原失敗。"
                ));
            }
            default -> sender.sendMessage(BaseMenu.colorizeItemText("&e用法：/acc admin <view|backup|restore> <玩家名稱>"));
        }
    }

    @Override
    public List<String> onTabComplete(
            @NotNull CommandSender sender,
            @NotNull Command command,
            @NotNull String alias,
            @NotNull String[] args
    ) {
        if (args.length == 1) {
            String p = args[0].toLowerCase(Locale.ROOT);
            List<String> list = new ArrayList<>();
            for (String s : List.of("charm", "combat", "relic")) {
                if (s.startsWith(p)) list.add(s);
            }
            if (sender.hasPermission(MainCommand.PERMISSION_ADMIN) && "admin".startsWith(p)) {
                list.add("admin");
            }
            return list;
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("admin") && sender.hasPermission(MainCommand.PERMISSION_ADMIN)) {
            String p = args[1].toLowerCase(Locale.ROOT);
            return List.of("view", "backup", "restore").stream().filter(s -> s.startsWith(p)).toList();
        }
        return Collections.emptyList();
    }
}
