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
            case "preset", "範本" -> handlePreset(player, cm, args);
            case "setmsg", "訊息" -> handleSetMsg(player, cm, args);
            case "setspawn", "設傳送點" -> handleSetSpawn(player, cm);
            case "tp", "傳送" -> handleTp(player, cm, args);
            case "list", "列表", "all" -> handleList(player, cm);
            case "public", "公開" -> handlePublic(player, cm, args);
            case "guestbook", "gb", "留言板" -> handleGuestbook(player, cm);
            case "sign", "留言" -> handleSign(player, cm, args);
            case "kick", "踢出" -> handleKick(player, cm, args);
            case "ban", "黑名單" -> handleBan(player, cm, args);
            case "unban", "解除黑名單" -> handleUnban(player, cm, args);
            case "banlist", "黑名單列表" -> handleBanList(player, cm);
            default -> sendUsage(player);
        }
        return true;
    }

    private void handlePreset(Player player, ClaimManager cm, String[] args) {
        Claim standing = cm.getClaimAt(player.getLocation());
        if (standing == null) {
            player.sendMessage(BaseMenu.colorizeItemText("&c請先站在要套用範本的領地內。"));
            return;
        }
        if (args.length < 2) {
            player.sendMessage(BaseMenu.colorizeItemText("&e用法：&f/land preset <home|shop|coop|afk>"));
            return;
        }
        var preset = com.kubryan.sfutilitybridge.land.LandFlagPreset.fromId(args[1]);
        BaseMenu.sendResult(plugin, player, cm.applyPreset(player, standing, preset));
    }

    private void handleSetMsg(Player player, ClaimManager cm, String[] args) {
        Claim standing = cm.getClaimAt(player.getLocation());
        if (standing == null) {
            player.sendMessage(BaseMenu.colorizeItemText("&c請先站在要設定訊息的領地內。"));
            return;
        }
        if (args.length < 3) {
            player.sendMessage(BaseMenu.colorizeItemText("&e用法：&f/land setmsg <enter|leave|channel> <訊息|clear|actionbar|chat|title>"));
            return;
        }
        String kind = args[1].toLowerCase(Locale.ROOT);
        if (kind.equals("channel")) {
            Claim.MessageChannel ch = Claim.MessageChannel.fromString(args[2]);
            BaseMenu.sendResult(plugin, player, cm.setClaimMessageChannel(player, standing, ch));
            return;
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 2; i < args.length; i++) {
            if (i > 2) sb.append(' ');
            sb.append(args[i]);
        }
        if (kind.equals("enter") || kind.equals("進入")) {
            BaseMenu.sendResult(plugin, player, cm.setClaimMessage(player, standing, true, sb.toString()));
        } else if (kind.equals("leave") || kind.equals("離開")) {
            BaseMenu.sendResult(plugin, player, cm.setClaimMessage(player, standing, false, sb.toString()));
        } else {
            player.sendMessage(BaseMenu.colorizeItemText("&e用法：&f/land setmsg <enter|leave|channel> <內容>"));
        }
    }

    private void handleSetSpawn(Player player, ClaimManager cm) {
        Claim standing = cm.getClaimAt(player.getLocation());
        if (standing == null) {
            player.sendMessage(BaseMenu.colorizeItemText("&c請先站在領地內再設定傳送點。"));
            return;
        }
        BaseMenu.sendResult(plugin, player, cm.setClaimSpawn(player, standing, player.getLocation()));
    }

    private void handleTp(Player player, ClaimManager cm, String[] args) {
        if (args.length < 2) {
            player.sendMessage(BaseMenu.colorizeItemText("&e用法：&f/land tp <領地名稱> &7或 &f/land tp <玩家>:<領地名稱>"));
            return;
        }
        Claim target = cm.findClaimByNameForPlayer(player, args[1]);
        if (target == null) {
            player.sendMessage(BaseMenu.colorizeItemText("&c找不到名稱為「&f" + args[1] + "&c」的可傳送領地（可用 &f/land list &c查看所有可傳送領地）。"));
            return;
        }
        BaseMenu.sendResult(plugin, player, cm.teleportPlayerToClaim(player, target));
    }

    private void handleList(Player player, ClaimManager cm) {
        List<Claim> owned = cm.getPlayerClaims(player.getUniqueId());
        List<Claim> shared = cm.getSharedClaimsFor(player);
        List<Claim> pub = cm.getPublicClaimsFor(player);

        player.sendMessage(BaseMenu.colorizeItemText("&6&l[領地清單] &7輸入 &f/land tp <名稱> &7或 &f/land &7選單即可傳送："));
        if (owned.isEmpty()) {
            player.sendMessage(BaseMenu.colorizeItemText("  &a我的領地 (0)：&8無"));
        } else {
            List<String> names = owned.stream().map(Claim::name).toList();
            player.sendMessage(BaseMenu.colorizeItemText("  &a我的領地 (" + owned.size() + ")：&f" + String.join("&7, &f", names)));
        }
        if (shared.isEmpty()) {
            player.sendMessage(BaseMenu.colorizeItemText("  &d好友／小隊共享 (0)：&8無"));
        } else {
            List<String> names = new ArrayList<>(shared.size());
            for (Claim c : shared) {
                String ownerName = org.bukkit.Bukkit.getOfflinePlayer(c.owner()).getName();
                if (ownerName == null || ownerName.isBlank()) ownerName = c.owner().toString().substring(0, 8);
                names.add(c.name() + "&8(" + ownerName + ")");
            }
            player.sendMessage(BaseMenu.colorizeItemText("  &d好友／小隊共享 (" + shared.size() + ")：&f" + String.join("&7, &f", names)));
        }
        if (pub.isEmpty()) {
            player.sendMessage(BaseMenu.colorizeItemText("  &e公開領地 (0)：&8無"));
        } else {
            List<String> names = new ArrayList<>(pub.size());
            for (Claim c : pub) {
                String ownerName = org.bukkit.Bukkit.getOfflinePlayer(c.owner()).getName();
                if (ownerName == null || ownerName.isBlank()) ownerName = c.owner().toString().substring(0, 8);
                names.add(c.name() + "&8(" + ownerName + ")");
            }
            player.sendMessage(BaseMenu.colorizeItemText("  &e公開領地 (" + pub.size() + ")：&f" + String.join("&7, &f", names)));
        }
    }

    private void handlePublic(Player player, ClaimManager cm, String[] args) {
        Claim standing = cm.getClaimAt(player.getLocation());
        if (standing == null) {
            player.sendMessage(BaseMenu.colorizeItemText("&c請先站在要設定的領地內。"));
            return;
        }
        if (args.length < 2) {
            player.sendMessage(BaseMenu.colorizeItemText("&e用法：&f/land public <on|off> [簡短介紹]"));
            return;
        }
        boolean pub = args[1].equalsIgnoreCase("on") || args[1].equalsIgnoreCase("true") || args[1].equals("開");
        String desc = null;
        if (args.length >= 3) {
            StringBuilder sb = new StringBuilder();
            for (int i = 2; i < args.length; i++) {
                if (i > 2) sb.append(' ');
                sb.append(args[i]);
            }
            desc = sb.toString();
        }
        BaseMenu.sendResult(plugin, player, cm.setClaimPublic(player, standing, pub, desc));
    }

    private void handleKick(Player player, ClaimManager cm, String[] args) {
        Claim standing = cm.getClaimAt(player.getLocation());
        if (standing == null) {
            player.sendMessage(BaseMenu.colorizeItemText("&c請先站在要管理的領地內。"));
            return;
        }
        if (args.length < 2) {
            player.sendMessage(BaseMenu.colorizeItemText("&e用法：&f/land kick <玩家>"));
            return;
        }
        Player target = org.bukkit.Bukkit.getPlayerExact(args[1]);
        BaseMenu.sendResult(plugin, player, cm.kickPlayerFromClaim(player, standing, target));
    }

    private void handleBan(Player player, ClaimManager cm, String[] args) {
        Claim standing = cm.getClaimAt(player.getLocation());
        if (standing == null) {
            player.sendMessage(BaseMenu.colorizeItemText("&c請先站在要管理的領地內。"));
            return;
        }
        if (args.length < 2) {
            player.sendMessage(BaseMenu.colorizeItemText("&e用法：&f/land ban <玩家>"));
            return;
        }
        org.bukkit.OfflinePlayer target = com.kubryan.sfutilitybridge.input.InputValidator.resolveCachedOfflinePlayer(args[1]);
        if (target == null) {
            player.sendMessage(BaseMenu.colorizeItemText("&c找不到曾上線過的玩家：" + args[1]));
            return;
        }
        BaseMenu.sendResult(plugin, player, cm.banPlayerFromClaim(player, standing, target));
    }

    private void handleUnban(Player player, ClaimManager cm, String[] args) {
        Claim standing = cm.getClaimAt(player.getLocation());
        if (standing == null) {
            player.sendMessage(BaseMenu.colorizeItemText("&c請先站在要管理的領地內。"));
            return;
        }
        if (args.length < 2) {
            player.sendMessage(BaseMenu.colorizeItemText("&e用法：&f/land unban <玩家>"));
            return;
        }
        org.bukkit.OfflinePlayer target = com.kubryan.sfutilitybridge.input.InputValidator.resolveCachedOfflinePlayer(args[1]);
        if (target == null) {
            player.sendMessage(BaseMenu.colorizeItemText("&c找不到曾上線過的玩家：" + args[1]));
            return;
        }
        String name = target.getName() != null ? target.getName() : args[1];
        BaseMenu.sendResult(plugin, player, cm.unbanPlayerFromClaim(player, standing, target.getUniqueId(), name));
    }

    private void handleBanList(Player player, ClaimManager cm) {
        Claim standing = cm.getClaimAt(player.getLocation());
        if (standing == null) {
            player.sendMessage(BaseMenu.colorizeItemText("&c請先站在要查看的領地內。"));
            return;
        }
        var banned = standing.getBannedUuidsView();
        if (banned.isEmpty()) {
            player.sendMessage(BaseMenu.colorizeItemText("&7領地 &f" + standing.name() + " &7目前沒有黑名單玩家。"));
            return;
        }
        List<String> names = new ArrayList<>();
        for (java.util.UUID u : banned) {
            org.bukkit.OfflinePlayer off = org.bukkit.Bukkit.getOfflinePlayer(u);
            names.add(off.getName() != null ? off.getName() : u.toString().substring(0, 8));
        }
        player.sendMessage(BaseMenu.colorizeItemText(
                "&c[領地黑名單] &f" + standing.name() + " &7(" + names.size() + ")：&f" + String.join(", ", names)
        ));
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

    private void handleGuestbook(Player player, ClaimManager cm) {
        Claim standing = cm.getClaimAt(player.getLocation());
        if (standing == null) {
            player.sendMessage(BaseMenu.colorizeItemText("&c請先站在領地內再開啟訪客留言板。"));
            return;
        }
        if (plugin.getBedrockFormManager() != null
                && plugin.getBedrockFormManager().openLandGuestbookForm(player, standing.id())) {
            return;
        }
        new com.kubryan.sfutilitybridge.gui.LandGuestbookMenu(plugin, player, standing.id(), null).open();
    }

    private void handleSign(Player player, ClaimManager cm, String[] args) {
        Claim standing = cm.getClaimAt(player.getLocation());
        if (standing == null) {
            player.sendMessage(BaseMenu.colorizeItemText("&c請先站在領地內再留下訪客留言。"));
            return;
        }
        if (args.length < 2) {
            player.sendMessage(BaseMenu.colorizeItemText("&e用法：&f/land sign <留言內容> &7（或輸入 &f/land guestbook &7開啟留言板）"));
            return;
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 1; i < args.length; i++) {
            if (i > 1) sb.append(' ');
            sb.append(args[i]);
        }
        BaseMenu.sendResult(plugin, player, cm.addGuestbookMessage(player, standing, sb.toString()));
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
        player.sendMessage(BaseMenu.colorizeItemText("  &f/land expand|contract [方向] <格數> &7— 擴縮腳下領地"));
        player.sendMessage(BaseMenu.colorizeItemText("  &f/land info &7— 顯示腳下領地資訊與粒子邊界"));
        player.sendMessage(BaseMenu.colorizeItemText("  &f/land preset <home|shop|coop|afk> &7— 一鍵套用權限範本"));
        player.sendMessage(BaseMenu.colorizeItemText("  &f/land setmsg <enter|leave|channel> <內容> &7— 設定進出提示"));
        player.sendMessage(BaseMenu.colorizeItemText("  &f/land setspawn &7／ &f/land tp <領地名稱> &7— 領地傳送點（支援自己／好友／公開領地）"));
        player.sendMessage(BaseMenu.colorizeItemText("  &f/land list &7— 列出我的領地、好友共享領地與公開領地"));
        player.sendMessage(BaseMenu.colorizeItemText("  &f/land public <on|off> [簡介] &7— 設定公開展示"));
        player.sendMessage(BaseMenu.colorizeItemText("  &f/land guestbook &7／ &f/land sign <訊息> &7— 開啟或簽寫腳下領地訪客留言板"));
        player.sendMessage(BaseMenu.colorizeItemText("  &f/land kick|ban|unban|banlist &7— 驅離與黑名單管理"));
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
            for (String s : List.of("expand", "contract", "info", "list", "preset", "setmsg", "setspawn", "tp", "public", "guestbook", "sign", "kick", "ban", "unban", "banlist")) {
                if (s.startsWith(prefix)) {
                    out.add(s);
                }
            }
            return out;
        }
        if (args.length == 2 && (args[0].equalsIgnoreCase("tp") || args[0].equals("傳送"))) {
            if (sender instanceof Player player && plugin.getClaimManager() != null) {
                String prefix = args[1].toLowerCase(Locale.ROOT);
                List<String> out = new ArrayList<>();
                for (String suggestion : plugin.getClaimManager().getTeleportableClaimSuggestions(player)) {
                    if (suggestion.toLowerCase(Locale.ROOT).startsWith(prefix)) {
                        out.add(suggestion);
                    }
                }
                return out;
            }
            return Collections.emptyList();
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("preset")) {
            return List.of("home", "shop", "coop", "afk");
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("setmsg")) {
            return List.of("enter", "leave", "channel");
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("public")) {
            return List.of("on", "off");
        }
        if (args.length == 3 && args[0].equalsIgnoreCase("setmsg") && args[1].equalsIgnoreCase("channel")) {
            return List.of("actionbar", "chat", "title");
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
