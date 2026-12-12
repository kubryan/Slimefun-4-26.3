package com.kubryan.sfutilitybridge.command;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import com.kubryan.sfutilitybridge.gui.LandMenu;
import com.kubryan.sfutilitybridge.land.Claim;
import com.kubryan.sfutilitybridge.land.ClaimManager;
import com.kubryan.sfutilitybridge.service.ServiceResult;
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
 * 領地快捷指令（支援 Residence 風格擴充／縮減）：
 * - /land（或 /res、/claim）：開啟領地管理選單（支援 Java GUI 與基岩版表單）
 * - /land expand <格數>：依玩家目前面朝方向擴充腳下領地
 * - /land expand <north|south|east|west|all> <格數>：往指定方向擴充腳下領地
 * - /land contract [方向] <格數>：縮減腳下領地並歸還額度
 * - /land info：檢視腳下領地資訊與粒子邊界
 */
public final class LandCommand implements CommandExecutor, TabCompleter {

    private final SFUtilityBridge plugin;

    public LandCommand(SFUtilityBridge plugin) {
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
            BaseMenu.sendConfigMessage(plugin, sender, "messages.player-only", "&c此指令僅限遊戲內玩家執行。");
            return true;
        }
        ClaimManager cm = plugin.getClaimManager();
        if (cm == null || !cm.settings().isEnabled()) {
            BaseMenu.sendConfigMessage(plugin, player, "messages.land-disabled", "&c領地系統目前已停用。");
            return true;
        }
        if (!cm.canUseLand(player)) {
            BaseMenu.sendConfigMessage(plugin, player, "messages.no-permission", "&c你沒有使用領地功能的權限。");
            return true;
        }

        if (args.length == 0) {
            if (plugin.getBedrockFormManager() != null && plugin.getBedrockFormManager().openLandForm(player)) {
                return true;
            }
            new LandMenu(plugin, player).open();
            return true;
        }

        String sub = args[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "expand", "擴充", "擴張" -> handleResize(player, cm, args, true);
            case "contract", "shrink", "縮減", "縮小" -> handleResize(player, cm, args, false);
            case "info", "資訊" -> handleInfo(player, cm);
            default -> sendUsage(player);
        }
        return true;
    }

    private void handleResize(Player player, ClaimManager cm, String[] args, boolean expand) {
        String verb = expand ? "expand" : "contract";
        if (args.length < 2) {
            player.sendMessage(BaseMenu.colorizeItemText(
                    "&e用法：&f/land " + verb + " <格數> &7（依目前面向自動擴縮）或 &f/land " + verb + " <north|south|east|west|all> <格數>"
            ));
            return;
        }

        Claim standing = cm.getClaimAt(player.getLocation());
        if (standing == null) {
            player.sendMessage(BaseMenu.colorizeItemText("&c你必須站在欲調整的領地內，才能使用 &f/land " + verb + "&c。"));
            return;
        }

        ClaimManager.ExpandDirection direction;
        int amount;
        if (args.length == 2) {
            direction = ClaimManager.ExpandDirection.fromPlayerFacing(player);
            amount = parsePositiveInt(args[1]);
        } else {
            direction = ClaimManager.ExpandDirection.parse(args[1]);
            amount = parsePositiveInt(args[2]);
        }

        if (direction == null) {
            player.sendMessage(BaseMenu.colorizeItemText("&c無效方向：&f" + args[1] + "&c（可用：north / south / east / west / all）"));
            return;
        }
        if (amount <= 0) {
            player.sendMessage(BaseMenu.colorizeItemText("&c請輸入有效的正整數格數（1～500）。"));
            return;
        }

        ServiceResult result = expand
                ? cm.expandClaim(player, standing.id(), direction, amount)
                : cm.contractClaim(player, standing.id(), direction, amount);
        BaseMenu.sendResult(plugin, player, result);
    }

    private void handleInfo(Player player, ClaimManager cm) {
        Claim standing = cm.getClaimAt(player.getLocation());
        if (standing == null) {
            player.sendMessage(BaseMenu.colorizeItemText("&7你目前腳下位置不屬於任何領地。"));
            return;
        }
        if (plugin.getBoundaryDisplayManager() != null) {
            plugin.getBoundaryDisplayManager().showClaim(player, standing);
        }
        player.sendMessage(BaseMenu.colorizeItemText(
                "&a[領地資訊] &f" + standing.name()
                        + " &8| &7範圍：&fX(" + standing.minX() + "~" + standing.maxX() + ") Z(" + standing.minZ() + "~" + standing.maxZ() + ")"
                        + " &8| &7尺寸：&e" + standing.width() + "×" + standing.depth() + " (" + standing.area() + " 格)"
        ));
    }

    private void sendUsage(Player player) {
        player.sendMessage(BaseMenu.colorizeItemText("&6[領地指令用法]"));
        player.sendMessage(BaseMenu.colorizeItemText("  &f/land &7— 開啟領地管理選單"));
        player.sendMessage(BaseMenu.colorizeItemText("  &f/land expand <格數> &7— 依目前面朝方向擴充腳下領地（如 Residence）"));
        player.sendMessage(BaseMenu.colorizeItemText("  &f/land expand <north|south|east|west|all> <格數> &7— 往指定方向擴充"));
        player.sendMessage(BaseMenu.colorizeItemText("  &f/land contract [方向] <格數> &7— 縮減腳下領地並歸還額度"));
        player.sendMessage(BaseMenu.colorizeItemText("  &f/land info &7— 顯示腳下領地資訊與粒子邊界"));
    }

    private static int parsePositiveInt(String raw) {
        try {
            return Integer.parseInt(raw.trim());
        } catch (NumberFormatException ex) {
            return -1;
        }
    }

    @Override
    public @NotNull List<String> onTabComplete(
            @NotNull CommandSender sender,
            @NotNull Command command,
            @NotNull String alias,
            @NotNull String[] args
    ) {
        if (args.length == 1) {
            String prefix = args[0].toLowerCase(Locale.ROOT);
            List<String> out = new ArrayList<>();
            for (String s : List.of("expand", "contract", "info")) {
                if (s.startsWith(prefix)) {
                    out.add(s);
                }
            }
            return out;
        }
        if (args.length == 2 && (args[0].equalsIgnoreCase("expand") || args[0].equalsIgnoreCase("contract"))) {
            String prefix = args[1].toLowerCase(Locale.ROOT);
            List<String> out = new ArrayList<>();
            for (String s : List.of("5", "10", "20", "north", "south", "east", "west", "all")) {
                if (s.startsWith(prefix)) {
                    out.add(s);
                }
            }
            return out;
        }
        if (args.length == 3 && (args[0].equalsIgnoreCase("expand") || args[0].equalsIgnoreCase("contract"))) {
            return List.of("5", "10", "20", "50");
        }
        return Collections.emptyList();
    }
}
