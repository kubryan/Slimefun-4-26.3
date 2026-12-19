package com.kubryan.sfutilitybridge.dungeon;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.bedrock.BedrockFormManager;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * 地牢實例指令：{@code /dungeon [start <難度>|return|leave]}。
 */
public final class DungeonCommand implements CommandExecutor, TabCompleter {

    private final SFUtilityBridge plugin;

    public DungeonCommand(SFUtilityBridge plugin) {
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
            sender.sendMessage(BaseMenu.colorizeItemText("&c此指令僅限玩家執行。"));
            return true;
        }
        DungeonManager mgr = plugin.getDungeonManager();
        if (mgr == null || !mgr.isFeatureEnabled()) {
            player.sendMessage(BaseMenu.colorizeItemText("&e[地牢] 虛空地牢系統目前尚未啟用（可於 gameplay/dungeon.yml 開啟）。"));
            return true;
        }
        if (args.length == 0) {
            BedrockFormManager bf = plugin.getBedrockFormManager();
            if (bf != null && bf.isAvailableFor(player) && bf.openDungeonForm(player)) {
                return true;
            }
            new DungeonMenu(plugin, player, mgr).open();
            return true;
        }
        String sub = args[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "start" -> {
                String diff = args.length >= 2 ? args[1] : "normal";
                mgr.startSoloRun(player, diff);
            }
            case "return" -> mgr.returnToInstance(player);
            case "leave", "exit" -> mgr.evacuatePlayer(player, "&e[地牢] 你已主動離開地牢。");
            default -> player.sendMessage(BaseMenu.colorizeItemText("&e用法：/dungeon [start <normal|hard|nightmare>|return|leave]"));
        }
        return true;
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
            return List.of("start", "return", "leave").stream().filter(s -> s.startsWith(p)).toList();
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("start")) {
            String p = args[1].toLowerCase(Locale.ROOT);
            return List.of("normal", "hard", "nightmare").stream().filter(s -> s.startsWith(p)).toList();
        }
        return Collections.emptyList();
    }
}
