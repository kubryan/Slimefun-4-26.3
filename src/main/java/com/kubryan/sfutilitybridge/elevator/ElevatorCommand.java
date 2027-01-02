package com.kubryan.sfutilitybridge.elevator;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.elevator.ElevatorModels.ElevatorFloor;
import com.kubryan.sfutilitybridge.elevator.ElevatorModels.ElevatorShaft;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 平滑實體電梯指令 {@code /elevator}（別名 {@code /elev}）。
 */
public final class ElevatorCommand implements CommandExecutor, TabCompleter {

    private final SFUtilityBridge plugin;

    public ElevatorCommand(SFUtilityBridge plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(
            @NotNull CommandSender sender,
            @NotNull Command command,
            @NotNull String label,
            @NotNull String[] args
    ) {
        ElevatorManager mgr = plugin.getElevatorManager();
        if (mgr == null || !mgr.isFeatureEnabled()) {
            sender.sendMessage(BaseMenu.colorizeItemText("&e[電梯] 平滑實體電梯系統目前尚未啟用。"));
            return true;
        }
        if (args.length == 0) {
            if (sender instanceof Player player) {
                if (!mgr.hasUsePermission(player)) {
                    player.sendMessage(BaseMenu.colorizeItemText("&c[電梯] 你沒有權限使用此功能。"));
                    return true;
                }
                mgr.openOverviewUI(player);
            } else {
                sendHelp(sender);
            }
            return true;
        }

        String sub = args[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "list", "列表" -> handleList(sender, mgr);
            case "reload", "重載" -> {
                if (!isAdmin(sender)) {
                    sender.sendMessage(BaseMenu.colorizeItemText("&c你沒有權限重載實體電梯模組。"));
                    return true;
                }
                plugin.getConfigManager().reload();
                mgr.reload();
                sender.sendMessage(BaseMenu.colorizeItemText("&a[電梯] 已熱重載平滑實體電梯設定與狀態。"));
            }
            case "cleanup", "清理" -> {
                if (!isAdmin(sender)) {
                    sender.sendMessage(BaseMenu.colorizeItemText("&c你沒有權限執行實體清理。"));
                    return true;
                }
                int swept = mgr.cleanupOrphanEntities();
                sender.sendMessage(BaseMenu.colorizeItemText(
                        "&a[電梯] 已重新整理所有電梯並清除 &f" + swept + " &a個暫態展示實體。"));
            }
            default -> sendHelp(sender);
        }
        return true;
    }

    private void handleList(CommandSender sender, ElevatorManager mgr) {
        List<ElevatorShaft> shafts = (sender instanceof Player p)
                ? mgr.getAccessibleShaftsFor(p)
                : new ArrayList<>(mgr.getAllShafts());
        if (shafts.isEmpty()) {
            sender.sendMessage(BaseMenu.colorizeItemText("&7[電梯] 目前沒有可檢視的實體電梯。"));
            return;
        }
        sender.sendMessage(BaseMenu.colorizeItemText("&b&l✦ 平滑實體電梯總覽 &7（共 " + shafts.size() + " 部）"));
        for (ElevatorShaft s : shafts) {
            ElevatorFloor cur = s.getCurrentFloor();
            sender.sendMessage(BaseMenu.colorizeItemText(
                    "  &f▪ " + s.name() + " &8[" + s.shaftSize().displayName()
                            + "｜" + s.floors().size() + " 層｜" + s.theme().displayName()
                            + "｜" + (cur != null ? cur.floorName() : "-") + "&8]"));
        }
    }

    private void sendHelp(CommandSender sender) {
        sender.sendMessage(BaseMenu.colorizeItemText("&b&l✦ 平滑實體電梯系統（/elevator）快速教學"));
        sender.sendMessage(BaseMenu.colorizeItemText("  &f1. 合成 4 件套：&7開啟黏液指南「&b空中交通工坊&7」（捲揚機主機、呼叫面板、轎廂主題套件、調校扳手）"));
        sender.sendMessage(BaseMenu.colorizeItemText("  &f2. 建置井道：&7於電梯井最頂部中央放置「捲揚機主機」，各樓層門旁嵌入「樓層呼叫面板」"));
        sender.sendMessage(BaseMenu.colorizeItemText("  &f3. 綁定樓層：&7手持「電梯調校扳手」點擊捲揚機，再依序點擊各樓層呼叫面板即可完成綁定"));
        sender.sendMessage(BaseMenu.colorizeItemText("  &f4. 電力超頻：&7免電力 4 格/秒；捲揚機旁接 Slimefun 電網或通量輸出點即可升級 &e8 格/秒 2× 直達梯"));
        sender.sendMessage(BaseMenu.colorizeItemText("  &7指令：&b/elevator &8(開啟選單) ｜ &b/elevator list &8(列表) ｜ &b/elevator reload &8(管理員熱重載)"));
    }

    private static boolean isAdmin(CommandSender sender) {
        return sender.isOp()
                || sender.hasPermission(ElevatorManager.ADMIN_PERMISSION)
                || sender.hasPermission("sfutilitybridge.admin");
    }

    @Override
    public @Nullable List<String> onTabComplete(
            @NotNull CommandSender sender,
            @NotNull Command command,
            @NotNull String alias,
            @NotNull String[] args
    ) {
        if (args.length == 1) {
            List<String> out = new ArrayList<>(List.of("help", "list"));
            if (isAdmin(sender)) {
                out.add("reload");
                out.add("cleanup");
            }
            return out;
        }
        return List.of();
    }
}
