package com.kubryan.sfutilitybridge.multiblock;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.bedrock.BedrockFormManager;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * {@code /ponder}（別名 {@code /mbguide}）：多方塊 3D 逐格組裝教學控制與目錄入口。
 */
public final class PonderCommand implements CommandExecutor, TabCompleter {

    private final SFUtilityBridge plugin;

    public PonderCommand(SFUtilityBridge plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command, @NotNull String label, @NotNull String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage(BaseMenu.colorizeItemText("&e此指令僅供遊戲內玩家使用。"));
            return true;
        }
        MultiblockHologramManager holo = plugin.getMultiblockHologramManager();
        if (holo == null) {
            player.sendMessage(BaseMenu.colorizeItemText("&c多方塊投影系統尚未初始化。"));
            return true;
        }

        if (args.length == 0) {
            openControlUi(player);
            return true;
        }

        String sub = args[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "toggle", "play", "pause" -> holo.ponderPlayPause(player);
            case "next" -> holo.ponderNext(player);
            case "prev" -> holo.ponderPrev(player);
            case "rotate" -> holo.ponderRotate(player);
            case "mode" -> holo.ponderCycleMode(player);
            case "stop", "close" -> {
                holo.clearProjection(player);
                player.sendMessage(BaseMenu.colorizeItemText("&7[Ponder] 已關閉多方塊投影教學。"));
            }
            case "start" -> {
                if (args.length < 2) {
                    openControlUi(player);
                    return true;
                }
                PonderStep.PonderEntry entry = PonderCatalog.findById(plugin, args[1]);
                if (entry == null) {
                    player.sendMessage(BaseMenu.colorizeItemText("&c[Ponder] 找不到教學 ID：&f" + args[1]));
                    return true;
                }
                holo.beginPonderInFront(player, entry);
            }
            default -> {
                PonderStep.PonderEntry entry = PonderCatalog.findById(plugin, sub);
                if (entry != null) {
                    holo.beginPonderInFront(player, entry);
                } else {
                    openControlUi(player);
                }
            }
        }
        return true;
    }

    private void openControlUi(Player player) {
        BedrockFormManager bfm = plugin.getBedrockFormManager();
        if (bfm != null && bfm.isAvailableFor(player) && bfm.openPonderForm(player)) {
            return;
        }
        new PonderMenu(plugin, player).open();
    }

    @Override
    public @NotNull List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command command, @NotNull String label, @NotNull String[] args) {
        List<String> out = new ArrayList<>();
        String prefix = args.length > 0 ? args[args.length - 1].toLowerCase(Locale.ROOT) : "";
        if (args.length == 1) {
            for (String s : List.of("start", "toggle", "next", "prev", "rotate", "mode", "stop")) {
                if (s.startsWith(prefix)) out.add(s);
            }
        } else if (args.length == 2 && "start".equalsIgnoreCase(args[0])) {
            for (PonderStep.PonderEntry e : PonderCatalog.collectAll(plugin)) {
                if (e.id().startsWith(prefix)) out.add(e.id());
            }
        }
        return out;
    }
}
