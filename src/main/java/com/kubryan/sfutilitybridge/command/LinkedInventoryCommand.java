package com.kubryan.sfutilitybridge.command;

import com.kubryan.sfutilitybridge.manager.LinkedInventoryManager;
import com.kubryan.sfutilitybridge.research.ResearchSyncManager;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

public class LinkedInventoryCommand implements CommandExecutor, TabCompleter {

    private final ResearchSyncManager researchSyncManager;
    private final LinkedInventoryManager invManager;

    public LinkedInventoryCommand(ResearchSyncManager researchSyncManager, LinkedInventoryManager invManager) {
        this.researchSyncManager = researchSyncManager;
        this.invManager = invManager;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage("此指令僅限玩家使用。");
            return true;
        }

        if (!player.hasPermission("sfutilitybridge.linkedinv")) {
            LinkedInventoryManager.sendMsg(player, "&c你沒有權限使用跨帳號背包功能。");
            return true;
        }

        if (args.length == 0 || args[0].equalsIgnoreCase("open")) {
            invManager.openPartnerInventory(player);
            return true;
        }

        switch (args[0].toLowerCase(Locale.ROOT)) {
            case "code" -> {
                if (researchSyncManager.isLinked(player.getUniqueId())) {
                    String partner = researchSyncManager.getPartnerName(player.getUniqueId());
                    LinkedInventoryManager.sendMsg(player, "&e你目前已綁定 &f" + partner + "&e，若要更換請先執行 &f/linv unbind&e。");
                    return true;
                }
                String code = researchSyncManager.generatePairingCode(player);
                LinkedInventoryManager.sendMsg(player, "&a[帳號綁定] &7你的 6 位數配對碼為：&e&l" + code + " &7（3 分鐘內有效）");
                LinkedInventoryManager.sendMsg(player, "&7請在另一個帳號輸入 &f/linv bind " + code + " &7（綁定後將同時共用科技研究與跨帳號背包）。");
            }
            case "bind" -> {
                if (researchSyncManager.isLinked(player.getUniqueId())) {
                    String partner = researchSyncManager.getPartnerName(player.getUniqueId());
                    LinkedInventoryManager.sendMsg(player, "&e你目前已綁定 &f" + partner + "&e，若要更換請先執行 &f/linv unbind&e。");
                    return true;
                }
                if (args.length < 2) {
                    researchSyncManager.promptCodeInput(player);
                    return true;
                }
                researchSyncManager.submitPairingCode(player, args[1]);
            }
            case "unbind" -> {
                if (!researchSyncManager.unlinkAccount(player)) {
                    LinkedInventoryManager.sendMsg(player, "&7你目前尚未綁定任何同步帳號。");
                }
            }
            case "status" -> {
                Optional<ResearchSyncManager.LinkedAccount> linkOpt = researchSyncManager.getLinkedAccount(player.getUniqueId());
                if (linkOpt.isEmpty()) {
                    LinkedInventoryManager.sendMsg(player, "&7目前狀態：&c未綁定 &7（使用 &f/linv code &7產生配對碼）");
                } else {
                    UUID partnerUuid = linkOpt.get().partnerUuid();
                    boolean online = Bukkit.getPlayer(partnerUuid) != null;
                    LinkedInventoryManager.sendMsg(player, "&7已綁定對象：&f" + researchSyncManager.getPartnerName(player.getUniqueId())
                            + (online ? " &a[在線]" : " &6[離線]"));
                }
            }
            default -> LinkedInventoryManager.sendMsg(player,
                    "&e用法：&f/linv [open | code | bind <配對碼> | unbind | status]");
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (!sender.hasPermission("sfutilitybridge.linkedinv")) {
            return List.of();
        }
        if (args.length == 1) {
            return List.of("open", "code", "bind", "unbind", "status").stream()
                    .filter(s -> s.startsWith(args[0].toLowerCase(Locale.ROOT)))
                    .toList();
        }
        return List.of();
    }
}