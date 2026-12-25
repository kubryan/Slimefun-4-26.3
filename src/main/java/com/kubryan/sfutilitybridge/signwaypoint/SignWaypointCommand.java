package com.kubryan.sfutilitybridge.signwaypoint;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.Sign;
import org.bukkit.block.sign.Side;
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

/**
 * 快捷路牌（Sign Waypoint）輔助指令 {@code /signwp}（別名 {@code /swp}、{@code /signwaypoint}）：
 * 讓玩家看著告示牌即可自由設定指令、自訂標題（支援 & / &#RRGGBB 色碼）、自訂說明、檢視或清除，
 * 同時承接 Java 互動精靈的點擊回呼（{@code _apply} / {@code _pick}）。
 */
public final class SignWaypointCommand implements CommandExecutor, TabCompleter {

    private static final double MAX_INTERACT_DISTANCE_SQ = 100.0; // 10 格內

    private final SFUtilityBridge plugin;

    public SignWaypointCommand(SFUtilityBridge plugin) {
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
            sender.sendMessage("此指令僅限玩家使用。");
            return true;
        }
        SignWaypointManager mgr = plugin.getSignWaypointManager();
        if (mgr == null || !mgr.isFeatureEnabled()) {
            player.sendMessage(BaseMenu.colorizeItemText("&e[快捷路牌] 此功能目前尚未啟用。"));
            return true;
        }

        if (args.length == 0) {
            sendHelp(player, mgr);
            return true;
        }

        String sub = args[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "help", "?", "教學" -> sendHelp(player, mgr);
            case "set", "cmd", "指令" -> handleSetCommand(player, mgr, args);
            case "title", "標題" -> handleSetTitle(player, mgr, args);
            case "msg", "desc", "說明", "備註" -> handleSetMsg(player, mgr, args);
            case "info", "查詢" -> handleInfo(player, mgr);
            case "clear", "remove", "清除" -> handleClear(player, mgr);
            case "wizard", "精靈", "範例" -> handleWizard(player, mgr);
            case "_apply" -> handleInternalApply(player, mgr, args);
            case "_pick" -> handleInternalPick(player, mgr, args);
            default -> {
                // 若玩家直接打 /signwp /warp 商店，親切視同 set
                if (sub.startsWith("/") || sub.startsWith("[")) {
                    String[] rewritten = new String[args.length + 1];
                    rewritten[0] = "set";
                    System.arraycopy(args, 0, rewritten, 1, args.length);
                    handleSetCommand(player, mgr, rewritten);
                } else {
                    sendHelp(player, mgr);
                }
            }
        }
        return true;
    }

    private void handleSetCommand(Player player, SignWaypointManager mgr, String[] args) {
        if (args.length < 2) {
            player.sendMessage(BaseMenu.colorizeItemText("&e用法：&f/signwp set [/warp 地標名] &7（看著告示牌執行）"));
            return;
        }
        TargetSign target = resolveTargetedSign(player);
        if (target == null) {
            return;
        }
        String rawCmd = String.join(" ", Arrays.copyOfRange(args, 1, args.length)).trim();
        SignWaypointParser.ParseResult parsed = SignWaypointParser.parseDirectCommand(
                rawCmd,
                mgr.getAllowedActionKeys(),
                player.getUniqueId()
        );
        if (parsed.kind() != SignWaypointParser.ParseKind.WAYPOINT || parsed.data() == null) {
            player.sendMessage(BaseMenu.colorizeItemText(
                    "&c[快捷路牌] " + (parsed.errorMessage() != null ? parsed.errorMessage() : "無法解析此快捷指令。")
            ));
            return;
        }

        // 若該面原本已有自訂標題／說明／備註，更新指令時予以保留
        SignWaypointParser.SignWaypointData existing = mgr.storage().readWaypoint(target.sign, target.side);
        SignWaypointParser.SignWaypointData toApply = (existing != null)
                ? existing.withCommand(parsed.data().action(), parsed.data().argument())
                : parsed.data();

        mgr.applyWaypointToSign(player, target.block, target.side, toApply, true);
    }

    private void handleSetTitle(Player player, SignWaypointManager mgr, String[] args) {
        if (args.length < 2) {
            player.sendMessage(BaseMenu.colorizeItemText(
                    "&e用法：&f/signwp title <自訂標題（支援 & 與 &#RRGGBB 色碼）| reset>"
            ));
            return;
        }
        TargetSign target = resolveTargetedSign(player);
        if (target == null) {
            return;
        }
        SignWaypointParser.SignWaypointData existing = mgr.storage().readWaypoint(target.sign, target.side);
        if (existing == null) {
            player.sendMessage(BaseMenu.colorizeItemText(
                    "&e[快捷路牌] 這面告示牌（" + SignWaypointManager.sideLabel(target.side)
                            + "）尚未綁定指令，請先輸入 &f/signwp set [/warp 名稱] &e或在牌上寫入指令。"
            ));
            return;
        }
        String raw = String.join(" ", Arrays.copyOfRange(args, 1, args.length)).trim();
        String nextTitle = isResetKeyword(raw) ? null : SignWaypointParser.sanitizeColorCodes(raw, mgr.isAllowColorCodes());
        mgr.applyWaypointToSign(player, target.block, target.side, existing.withCustomTitle(nextTitle), true);
    }

    private void handleSetMsg(Player player, SignWaypointManager mgr, String[] args) {
        if (args.length < 2) {
            player.sendMessage(BaseMenu.colorizeItemText(
                    "&e用法：&f/signwp msg <自訂說明（支援 & 與 &#RRGGBB 色碼）| reset>"
            ));
            return;
        }
        TargetSign target = resolveTargetedSign(player);
        if (target == null) {
            return;
        }
        SignWaypointParser.SignWaypointData existing = mgr.storage().readWaypoint(target.sign, target.side);
        if (existing == null) {
            player.sendMessage(BaseMenu.colorizeItemText(
                    "&e[快捷路牌] 這面告示牌（" + SignWaypointManager.sideLabel(target.side)
                            + "）尚未綁定指令，請先輸入 &f/signwp set [/warp 名稱] &e或在牌上寫入指令。"
            ));
            return;
        }
        String raw = String.join(" ", Arrays.copyOfRange(args, 1, args.length)).trim();
        String nextMsg = isResetKeyword(raw) ? null : SignWaypointParser.sanitizeColorCodes(raw, mgr.isAllowColorCodes());
        mgr.applyWaypointToSign(player, target.block, target.side, existing.withCustomMsg(nextMsg), true);
    }

    private void handleInfo(Player player, SignWaypointManager mgr) {
        TargetSign target = resolveTargetedSign(player);
        if (target == null) {
            return;
        }
        String sideName = SignWaypointManager.sideLabel(target.side);
        if (mgr.storage().isHelpSign(target.sign, target.side)) {
            player.sendMessage(BaseMenu.colorizeItemText(
                    "&e[快捷路牌] 該面（" + sideName + "）目前為 &f[?] 範例教學路牌&e，蹲下+左鍵或右鍵可開啟精靈。"
            ));
            return;
        }
        SignWaypointParser.SignWaypointData data = mgr.storage().readWaypoint(target.sign, target.side);
        if (data == null) {
            player.sendMessage(BaseMenu.colorizeItemText("&7[快捷路牌] 該面（" + sideName + "）是一般告示牌，尚未綁定快捷指令。"));
            return;
        }
        String creatorName = (data.creatorUuid() != null && Bukkit.getOfflinePlayer(data.creatorUuid()).getName() != null)
                ? Bukkit.getOfflinePlayer(data.creatorUuid()).getName()
                : "未知";
        player.sendMessage(BaseMenu.colorizeItemText("&b&l[快捷路牌資訊] &7（" + sideName + "）"));
        player.sendMessage(BaseMenu.colorizeItemText("  &7綁定指令：&f" + data.toCanonicalCommand()));
        player.sendMessage(BaseMenu.colorizeItemText("  &7自訂標題：&f" + (data.customTitle() != null ? data.customTitle() : "&8預設")));
        player.sendMessage(BaseMenu.colorizeItemText("  &7自訂說明：&f" + (data.customMsg() != null ? data.customMsg() : "&8預設")));
        player.sendMessage(BaseMenu.colorizeItemText("  &7建立玩家：&f" + creatorName));
    }

    private void handleClear(Player player, SignWaypointManager mgr) {
        TargetSign target = resolveTargetedSign(player);
        if (target == null) {
            return;
        }
        mgr.clearSignSide(player, target.block, target.side, true);
    }

    private void handleWizard(Player player, SignWaypointManager mgr) {
        TargetSign target = resolveTargetedSign(player);
        if (target == null) {
            return;
        }
        if (!mgr.canEditSign(player, target.block, mgr.storage().getCreator(target.sign, target.side))) {
            player.sendMessage(BaseMenu.colorizeItemText("&c[快捷路牌] 你沒有權限編輯這面告示牌。"));
            return;
        }
        mgr.openInteractiveWizard(player, target.block, target.side);
    }

    private void handleInternalApply(Player player, SignWaypointManager mgr, String[] args) {
        // _apply <world> <x> <y> <z> <FRONT|BACK> <action> [arg...]
        if (args.length < 7) {
            return;
        }
        TargetSign target = resolveSpecificSign(player, args[1], args[2], args[3], args[4], args[5]);
        if (target == null) {
            return;
        }
        String cmdStr = "/" + String.join(" ", Arrays.copyOfRange(args, 6, args.length));
        SignWaypointParser.ParseResult parsed = SignWaypointParser.parseDirectCommand(
                cmdStr,
                mgr.getAllowedActionKeys(),
                player.getUniqueId()
        );
        if (parsed.kind() != SignWaypointParser.ParseKind.WAYPOINT || parsed.data() == null) {
            player.sendMessage(BaseMenu.colorizeItemText(
                    "&c[快捷路牌] " + (parsed.errorMessage() != null ? parsed.errorMessage() : "套用失敗。")
            ));
            return;
        }
        SignWaypointParser.SignWaypointData existing = mgr.storage().readWaypoint(target.sign, target.side);
        SignWaypointParser.SignWaypointData toApply = (existing != null)
                ? existing.withCommand(parsed.data().action(), parsed.data().argument())
                : parsed.data();
        mgr.applyWaypointToSign(player, target.block, target.side, toApply, true);
    }

    private void handleInternalPick(Player player, SignWaypointManager mgr, String[] args) {
        // _pick <world> <x> <y> <z> <FRONT|BACK> <warp|home|land>
        if (args.length < 7) {
            return;
        }
        TargetSign target = resolveSpecificSign(player, args[1], args[2], args[3], args[4], args[5]);
        if (target == null) {
            return;
        }
        SignWaypointAction action = SignWaypointAction.fromConfigKey(args[6]);
        if (action == null || !mgr.getAllowedActionKeys().contains(action.configKey())) {
            player.sendMessage(BaseMenu.colorizeItemText("&c[快捷路牌] 此動作目前未開放。"));
            return;
        }
        mgr.sendJavaTargetPicker(player, target.block, target.side, action);
    }

    private void sendHelp(Player player, SignWaypointManager mgr) {
        List<String> allowed = mgr.getAllowedActions().stream()
                .map(a -> "/" + a.configKey())
                .toList();
        player.sendMessage(BaseMenu.colorizeItemText("&b&l✦ 快捷路牌（Sign Waypoint）使用指南"));
        player.sendMessage(BaseMenu.colorizeItemText("  &f1. 牌面直接寫：&b[/warp 地標名] &7（長名稱可分兩行：第 1 行 &b[/warp]&7、第 2 行填名稱）"));
        player.sendMessage(BaseMenu.colorizeItemText("  &f2. 牌面自訂外觀：&7可同時寫 &etitle:標題 &7與 &emsg:說明 &7（支援 &f& &7與 &f&#RRGGBB &7色碼）"));
        player.sendMessage(BaseMenu.colorizeItemText("  &f3. 不會打語法？&7在牌面輸入 &e[?] &7後&f蹲下+左鍵 &7或 &f右鍵&7，開啟範例互動精靈！"));
        player.sendMessage(BaseMenu.colorizeItemText("  &f4. 準星輔助指令（看著告示牌執行，不受行寬限制）："));
        player.sendMessage(BaseMenu.colorizeItemText("     &b/signwp set [/指令] &8- &7設定或更換綁定指令"));
        player.sendMessage(BaseMenu.colorizeItemText("     &b/signwp title <標題|reset> &8- &7設定自訂彩色標題"));
        player.sendMessage(BaseMenu.colorizeItemText("     &b/signwp msg <說明|reset> &8- &7設定自訂彩色說明"));
        player.sendMessage(BaseMenu.colorizeItemText("     &b/signwp wizard &8| &binfo &8| &bclear &8- &7開精靈／查資訊／清除路牌"));
        player.sendMessage(BaseMenu.colorizeItemText("  &7白名單指令：&f" + String.join("&7, &f", allowed)));
    }

    private record TargetSign(Block block, Sign sign, Side side) {
    }

    private @Nullable TargetSign resolveTargetedSign(Player player) {
        Block block = player.getTargetBlockExact(6);
        if (block == null || !(block.getState() instanceof Sign sign)) {
            player.sendMessage(BaseMenu.colorizeItemText("&e[快捷路牌] 請將準星對準 6 格內的告示牌再執行此指令。"));
            return null;
        }
        Side side = SignWaypointManager.resolveTargetSide(sign, player);
        return new TargetSign(block, sign, side);
    }

    private @Nullable TargetSign resolveSpecificSign(
            Player player,
            String worldName,
            String xStr,
            String yStr,
            String zStr,
            String sideStr
    ) {
        World world = Bukkit.getWorld(worldName);
        if (world == null || !world.equals(player.getWorld())) {
            player.sendMessage(BaseMenu.colorizeItemText("&c[快捷路牌] 你與該告示牌不在同一個世界。"));
            return null;
        }
        int x, y, z;
        Side side;
        try {
            x = Integer.parseInt(xStr);
            y = Integer.parseInt(yStr);
            z = Integer.parseInt(zStr);
            side = Side.valueOf(sideStr.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            return null;
        }
        Block block = world.getBlockAt(x, y, z);
        if (block.getLocation().add(0.5, 0.5, 0.5).distanceSquared(player.getLocation()) > MAX_INTERACT_DISTANCE_SQ) {
            player.sendMessage(BaseMenu.colorizeItemText("&c[快捷路牌] 你距離該告示牌太遠（需在 10 格內）。"));
            return null;
        }
        if (!(block.getState() instanceof Sign sign)) {
            player.sendMessage(BaseMenu.colorizeItemText("&c[快捷路牌] 目標告示牌已不存在。"));
            return null;
        }
        return new TargetSign(block, sign, side);
    }

    private static boolean isResetKeyword(String raw) {
        String lower = raw.toLowerCase(Locale.ROOT);
        return "reset".equals(lower) || "clear".equals(lower) || "none".equals(lower)
                || "清除".equals(raw) || "預設".equals(raw) || "還原".equals(raw);
    }

    @Override
    public @Nullable List<String> onTabComplete(
            @NotNull CommandSender sender,
            @NotNull Command command,
            @NotNull String alias,
            @NotNull String[] args
    ) {
        if (!(sender instanceof Player player)) {
            return List.of();
        }
        SignWaypointManager mgr = plugin.getSignWaypointManager();
        if (mgr == null || !mgr.isFeatureEnabled()) {
            return List.of();
        }
        if (args.length == 1) {
            return filterPrefix(List.of("set", "title", "msg", "wizard", "info", "clear", "help"), args[0]);
        }
        String sub = args[0].toLowerCase(Locale.ROOT);
        if ("set".equals(sub) || "cmd".equals(sub)) {
            if (args.length == 2) {
                List<String> cmds = mgr.getAllowedActions().stream().map(a -> "/" + a.configKey()).toList();
                return filterPrefix(cmds, args[1]);
            }
            if (args.length == 3) {
                SignWaypointAction action = SignWaypointAction.matchCommandToken(args[1]);
                if (action != null && action.acceptsArg()) {
                    return filterPrefix(mgr.collectAvailableTargets(player, action), args[2]);
                }
            }
        } else if (("title".equals(sub) || "msg".equals(sub)) && args.length == 2) {
            return filterPrefix(List.of("reset", "&6&l", "&b&l", "&a&l", "&e"), args[1]);
        }
        return List.of();
    }

    private static List<String> filterPrefix(List<String> candidates, String input) {
        if (input == null || input.isEmpty()) {
            return candidates;
        }
        String lower = input.toLowerCase(Locale.ROOT);
        List<String> out = new ArrayList<>();
        for (String c : candidates) {
            if (c.toLowerCase(Locale.ROOT).startsWith(lower)) {
                out.add(c);
            }
        }
        return out;
    }
}
