package com.kubryan.sfutilitybridge.cableway;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.cableway.CablewayModels.CablewayLine;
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
 * 空中纜車輔助指令 {@code /cableway}（別名 {@code /cw}、{@code /纜車}）。
 */
public final class CablewayCommand implements CommandExecutor, TabCompleter {

    private final SFUtilityBridge plugin;

    public CablewayCommand(SFUtilityBridge plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(
            @NotNull CommandSender sender,
            @NotNull Command command,
            @NotNull String label,
            @NotNull String[] args
    ) {
        CablewayManager mgr = plugin.getCablewayManager();
        if (mgr == null || !mgr.isFeatureEnabled()) {
            sender.sendMessage(BaseMenu.colorizeItemText("&e[空中纜車] 此功能目前尚未啟用。"));
            return true;
        }
        String sub = (args.length > 0) ? args[0].toLowerCase(Locale.ROOT) : "help";
        switch (sub) {
            case "list", "列表" -> handleList(sender, mgr);
            case "cleanup", "清理" -> {
                if (!sender.isOp() && !sender.hasPermission("sfutilitybridge.admin")) {
                    sender.sendMessage(BaseMenu.colorizeItemText("&c你沒有權限執行此管理指令。"));
                    return true;
                }
                int swept = mgr.cleanupOrphanEntities();
                sender.sendMessage(BaseMenu.colorizeItemText(
                        "&a[空中纜車] 已重新整理所有路線鋼索並清理 &f" + swept + " &a個殘留展示實體。"
                ));
            }
            default -> sendHelp(sender, mgr);
        }
        return true;
    }

    private void handleList(CommandSender sender, CablewayManager mgr) {
        List<CablewayLine> all = new ArrayList<>(mgr.getAllLines());
        if (all.isEmpty()) {
            sender.sendMessage(BaseMenu.colorizeItemText("&7[空中纜車] 目前全服尚未架設任何纜車路線。"));
            return;
        }
        sender.sendMessage(BaseMenu.colorizeItemText("&b&l✦ 空中纜車路線總覽 &7（共 " + all.size() + " 條）"));
        for (CablewayLine l : all) {
            if (sender instanceof Player p && !mgr.canRideLine(p, l) && !mgr.canManageLine(p, l)) {
                continue;
            }
            String modeTag = l.isLoop() ? "環線" : "往返";
            String cars = (l.isPassengerCarMounted() ? "&b客運" : "&8無客運")
                    + "&7/" + (l.isCargoBasketMounted() ? "&6貨運" : "&8無貨運");
            sender.sendMessage(BaseMenu.colorizeItemText(
                    "  &f▪ " + l.name() + " &8[" + modeTag + "｜" + Math.round(l.totalArcLength()) + "m｜"
                            + l.getStationIndices().size() + " 站｜" + cars + "&8]"
            ));
        }
    }

    private void sendHelp(CommandSender sender, CablewayManager mgr) {
        sender.sendMessage(BaseMenu.colorizeItemText("&b&l✦ 空中纜車與觀光交通網（/cableway）快速教學"));
        sender.sendMessage(BaseMenu.colorizeItemText("  &f1. 合成 7 件套：&7開啟黏液指南「&b空中交通工坊&7」（車站核心、纜柱、月台終端、連接器、鋼索、觀光／貨運車廂）"));
        sender.sendMessage(BaseMenu.colorizeItemText("  &f2. 架設路線：&7手持連接器依序右鍵「起點站 → 纜柱 → 終點站」，最後&e蹲下+右鍵&7扣除鋼索捲軸完成建線（單跨最高 " + mgr.getMaxSpanBlocks() + "m）"));
        sender.sendMessage(BaseMenu.colorizeItemText("  &f3. 綁定月台終端：&7用連接器先右鍵頭頂車站、再右鍵月台地板的「月台候車終端」，站上月台即可叫車上車！"));
        sender.sendMessage(BaseMenu.colorizeItemText("  &f4. 掛載車廂：&7手持觀光車廂或貨運吊籃右鍵車站／終端即可掛載（拆線 100% 無損退還車廂與鋼索）"));
        sender.sendMessage(BaseMenu.colorizeItemText("  &7指令：&b/cableway list &8(路線列表) ｜ &b/cableway cleanup &8(管理員重建實體)"));
    }

    @Override
    public @Nullable List<String> onTabComplete(
            @NotNull CommandSender sender,
            @NotNull Command command,
            @NotNull String alias,
            @NotNull String[] args
    ) {
        if (args.length == 1) {
            List<String> list = new ArrayList<>(List.of("help", "list"));
            if (sender.isOp() || sender.hasPermission("sfutilitybridge.admin")) {
                list.add("cleanup");
            }
            return list;
        }
        return List.of();
    }
}
