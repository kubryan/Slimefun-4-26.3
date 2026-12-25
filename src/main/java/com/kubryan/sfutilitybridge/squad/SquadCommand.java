package com.kubryan.sfutilitybridge.squad;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.bedrock.BedrockFormManager;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import com.kubryan.sfutilitybridge.service.ServiceResult;
import com.kubryan.sfutilitybridge.squad.SquadModels.Squad;
import com.kubryan.sfutilitybridge.squad.SquadModels.SquadMember;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * {@code /squad}（別名 {@code /sq}）與 {@code /sqc} 指令入口。
 */
public final class SquadCommand implements CommandExecutor, TabCompleter {

    private static final List<String> SUBCOMMANDS = List.of(
            "create", "invite", "accept", "decline", "leave", "kick",
            "promote", "demote", "transfer", "disband", "chat", "tag", "color", "rename", "info", "notify"
    );

    private final SFUtilityBridge plugin;

    public SquadCommand(SFUtilityBridge plugin) {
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
            sender.sendMessage("此指令僅限遊戲內玩家使用。");
            return true;
        }
        if (!player.hasPermission("sfutilitybridge.squad")) {
            player.sendMessage(BaseMenu.colorizeItemText("&c你沒有使用小隊系統的權限。"));
            return true;
        }
        SquadModule module = plugin.getSquadModule();
        if (module == null || !module.getManager().isEnabled()) {
            player.sendMessage(BaseMenu.colorizeItemText("&e統一小隊系統目前尚未啟用（或資料庫不可用）。"));
            return true;
        }
        SquadManager manager = module.getManager();

        // /sqc 快速隊頻指令
        if (command.getName().equalsIgnoreCase("sqc")) {
            if (args.length == 0) {
                toggleChatMode(player, manager);
            } else {
                module.sendSquadChat(player, String.join(" ", args));
            }
            return true;
        }

        if (args.length == 0) {
            openSquadUi(player);
            return true;
        }

        String sub = args[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "create" -> {
                if (args.length < 2) {
                    player.sendMessage(BaseMenu.colorizeItemText("&e用法：&f/" + label + " create <小隊名稱>"));
                    return true;
                }
                String name = String.join(" ", Arrays.copyOfRange(args, 1, args.length));
                sendResult(player, manager.createSquad(player.getUniqueId(), name));
            }
            case "rename" -> {
                if (args.length < 2) {
                    player.sendMessage(BaseMenu.colorizeItemText("&e用法：&f/" + label + " rename <新名稱>"));
                    return true;
                }
                String name = String.join(" ", Arrays.copyOfRange(args, 1, args.length));
                sendResult(player, manager.renameSquad(player.getUniqueId(), name));
            }
            case "tag" -> {
                String tag = (args.length >= 2) ? args[1] : null;
                sendResult(player, manager.setTag(player.getUniqueId(), tag));
            }
            case "color" -> {
                if (args.length < 2) {
                    player.sendMessage(BaseMenu.colorizeItemText("&e可用顏色：&f" + String.join(", ", SquadModels.ALLOWED_COLORS)));
                    return true;
                }
                sendResult(player, manager.setColor(player.getUniqueId(), args[1]));
            }
            case "invite" -> {
                if (args.length < 2) {
                    player.sendMessage(BaseMenu.colorizeItemText("&e用法：&f/" + label + " invite <玩家>"));
                    return true;
                }
                OfflinePlayer target = resolveOfflinePlayer(args[1]);
                if (target == null || target.getUniqueId() == null) {
                    player.sendMessage(BaseMenu.colorizeItemText("&c找不到玩家「" + args[1] + "」。"));
                    return true;
                }
                String targetName = target.getName() != null ? target.getName() : args[1];
                ServiceResult res = manager.invitePlayer(player.getUniqueId(), target.getUniqueId(), targetName);
                sendResult(player, res);
                if (res.status() == ServiceResult.Status.SUCCESS) {
                    Player online = Bukkit.getPlayer(target.getUniqueId());
                    Squad sq = manager.getPlayerSquad(player.getUniqueId()).orElse(null);
                    if (online != null && online.isOnline() && sq != null) {
                        online.sendMessage(BaseMenu.colorizeItemText(
                                "&b[小隊邀請] &f" + player.getName() + " &7邀請你加入小隊「" + sq.colorCode() + sq.name()
                                        + "&7」！輸入 &a/sq accept &7加入，或 &c/sq decline &7拒絕。"
                        ));
                    }
                }
            }
            case "accept" -> {
                ServiceResult res = manager.acceptInvite(player.getUniqueId(), null);
                sendResult(player, res);
                if (res.status() == ServiceResult.Status.SUCCESS) {
                    manager.getPlayerSquad(player.getUniqueId()).ifPresent(sq ->
                            module.broadcastToSquad(sq.squadId(),
                                    "&8[&b小隊&8] &a" + player.getName() + " 加入了小隊！", true));
                }
            }
            case "decline" -> sendResult(player, manager.declineInvite(player.getUniqueId(), null));
            case "leave" -> openConfirmOrRun(player, SquadMenu.ConfirmAction.LEAVE, null, null);
            case "disband" -> openConfirmOrRun(player, SquadMenu.ConfirmAction.DISBAND, null, null);
            case "kick" -> {
                if (args.length < 2) {
                    player.sendMessage(BaseMenu.colorizeItemText("&e用法：&f/" + label + " kick <成員>"));
                    return true;
                }
                OfflinePlayer target = resolveOfflinePlayer(args[1]);
                if (target == null || target.getUniqueId() == null) {
                    player.sendMessage(BaseMenu.colorizeItemText("&c找不到玩家「" + args[1] + "」。"));
                    return true;
                }
                openConfirmOrRun(player, SquadMenu.ConfirmAction.KICK,
                        target.getUniqueId(), target.getName() != null ? target.getName() : args[1]);
            }
            case "promote" -> {
                if (args.length < 2) {
                    player.sendMessage(BaseMenu.colorizeItemText("&e用法：&f/" + label + " promote <成員>"));
                    return true;
                }
                OfflinePlayer target = resolveOfflinePlayer(args[1]);
                if (target == null || target.getUniqueId() == null) {
                    player.sendMessage(BaseMenu.colorizeItemText("&c找不到玩家「" + args[1] + "」。"));
                    return true;
                }
                String targetName = target.getName() != null ? target.getName() : args[1];
                ServiceResult res = manager.promoteMember(player.getUniqueId(), target.getUniqueId(), targetName);
                sendResult(player, res);
                if (res.status() == ServiceResult.Status.SUCCESS) {
                    manager.getPlayerSquad(player.getUniqueId()).ifPresent(sq ->
                            module.broadcastToSquad(sq.squadId(),
                                    "&8[&b小隊&8] &f" + targetName + " &7已升職為 &b幹部&7。", true));
                }
            }
            case "demote" -> {
                if (args.length < 2) {
                    player.sendMessage(BaseMenu.colorizeItemText("&e用法：&f/" + label + " demote <成員>"));
                    return true;
                }
                OfflinePlayer target = resolveOfflinePlayer(args[1]);
                if (target == null || target.getUniqueId() == null) {
                    player.sendMessage(BaseMenu.colorizeItemText("&c找不到玩家「" + args[1] + "」。"));
                    return true;
                }
                String targetName = target.getName() != null ? target.getName() : args[1];
                sendResult(player, manager.demoteMember(player.getUniqueId(), target.getUniqueId(), targetName));
            }
            case "transfer" -> {
                if (args.length < 2) {
                    player.sendMessage(BaseMenu.colorizeItemText("&e用法：&f/" + label + " transfer <成員>"));
                    return true;
                }
                OfflinePlayer target = resolveOfflinePlayer(args[1]);
                if (target == null || target.getUniqueId() == null) {
                    player.sendMessage(BaseMenu.colorizeItemText("&c找不到玩家「" + args[1] + "」。"));
                    return true;
                }
                openConfirmOrRun(player, SquadMenu.ConfirmAction.TRANSFER,
                        target.getUniqueId(), target.getName() != null ? target.getName() : args[1]);
            }
            case "chat", "c" -> {
                if (args.length == 1) {
                    toggleChatMode(player, manager);
                } else {
                    module.sendSquadChat(player, String.join(" ", Arrays.copyOfRange(args, 1, args.length)));
                }
            }
            case "notify" -> sendResult(player, manager.toggleNotify(player.getUniqueId()));
            case "info" -> {
                Squad squad = manager.getPlayerSquad(player.getUniqueId()).orElse(null);
                if (squad == null) {
                    player.sendMessage(BaseMenu.colorizeItemText("&e你目前尚未加入任何小隊。"));
                    return true;
                }
                List<SquadMember> members = manager.getMembers(squad.squadId());
                long onlineCount = members.stream().filter(m -> Bukkit.getPlayer(m.playerUuid()) != null).count();
                player.sendMessage(BaseMenu.colorizeItemText(
                        "&8=== " + squad.displayTagPrefix() + squad.colorCode() + squad.name() + " &8==="));
                player.sendMessage(BaseMenu.colorizeItemText(
                        "&7人數：&f" + members.size() + "/" + manager.getConfig().getMaxMembers()
                                + " &8（&a在線 " + onlineCount + "&8）"));
                for (SquadMember m : members) {
                    Player online = Bukkit.getPlayer(m.playerUuid());
                    String status = (online != null) ? "&a在線" : "&8離線";
                    player.sendMessage(BaseMenu.colorizeItemText(
                            "  " + m.role().coloredDisplayName() + " &f" + module.resolvePlayerName(m.playerUuid())
                                    + " &8- " + status));
                }
            }
            default -> openSquadUi(player);
        }
        return true;
    }

    private void openSquadUi(Player player) {
        BedrockFormManager bfm = plugin.getBedrockFormManager();
        if (bfm != null && bfm.isAvailableFor(player)) {
            if (bfm.openSquadHome(player)) {
                return;
            }
        }
        new SquadMenu(plugin, player, SquadMenu.Tab.HOME).open();
    }

    private void openConfirmOrRun(
            Player player,
            SquadMenu.ConfirmAction action,
            @Nullable UUID targetUuid,
            @Nullable String targetName
    ) {
        BedrockFormManager bfm = plugin.getBedrockFormManager();
        if (bfm != null && bfm.isAvailableFor(player)) {
            if (bfm.openSquadConfirm(player, action, targetUuid, targetName)) {
                return;
            }
        }
        new SquadMenu(plugin, player, action, targetUuid, targetName).open();
    }

    private void toggleChatMode(Player player, SquadManager manager) {
        if (manager.getPlayerSquad(player.getUniqueId()).isEmpty()) {
            manager.setSquadChatMode(player.getUniqueId(), false);
            player.sendMessage(BaseMenu.colorizeItemText("&e你目前尚未加入任何小隊。"));
            return;
        }
        boolean active = manager.toggleSquadChatMode(player.getUniqueId());
        player.sendMessage(BaseMenu.colorizeItemText(
                active
                        ? "&b[隊頻] &a已切換至小隊專屬頻道模式！直接輸入訊息只會傳給隊友（再輸入 &f/sq chat &a切回公開）。"
                        : "&b[隊頻] &e已切回公開聊天頻道。"
        ));
    }

    private OfflinePlayer resolveOfflinePlayer(String name) {
        Player online = Bukkit.getPlayerExact(name);
        if (online != null) {
            return online;
        }
        for (OfflinePlayer op : Bukkit.getOfflinePlayers()) {
            if (op.getName() != null && op.getName().equalsIgnoreCase(name)) {
                return op;
            }
        }
        return null;
    }

    public static void sendResult(Player player, ServiceResult result) {
        String msg = result.defaultMessage();
        for (var entry : result.placeholders().entrySet()) {
            msg = msg.replace(entry.getKey(), entry.getValue());
        }
        player.sendMessage(BaseMenu.colorizeItemText(msg));
    }

    @Override
    public @Nullable List<String> onTabComplete(
            @NotNull CommandSender sender,
            @NotNull Command command,
            @NotNull String alias,
            @NotNull String[] args
    ) {
        if (command.getName().equalsIgnoreCase("sqc")) {
            return List.of();
        }
        if (args.length == 1) {
            String prefix = args[0].toLowerCase(Locale.ROOT);
            List<String> out = new ArrayList<>();
            for (String s : SUBCOMMANDS) {
                if (s.startsWith(prefix)) {
                    out.add(s);
                }
            }
            return out;
        }
        if (args.length == 2) {
            String sub = args[0].toLowerCase(Locale.ROOT);
            String prefix = args[1].toLowerCase(Locale.ROOT);
            if (sub.equals("color")) {
                return SquadModels.ALLOWED_COLORS.stream()
                        .filter(c -> c.toLowerCase(Locale.ROOT).startsWith(prefix))
                        .toList();
            }
            if (List.of("invite", "kick", "promote", "demote", "transfer").contains(sub)) {
                List<String> names = new ArrayList<>();
                for (Player p : Bukkit.getOnlinePlayers()) {
                    if (p.getName().toLowerCase(Locale.ROOT).startsWith(prefix)) {
                        names.add(p.getName());
                    }
                }
                return names;
            }
        }
        return List.of();
    }
}
