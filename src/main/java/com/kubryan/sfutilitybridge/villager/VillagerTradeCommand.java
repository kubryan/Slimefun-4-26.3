package com.kubryan.sfutilitybridge.villager;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.entity.Villager;
import org.bukkit.util.RayTraceResult;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 村民交易無縫刷新指令（/vt、/villagertrade、/reroll）：
 * - /vt：刷新準星對準的村民交易並開啟原生交易視窗（基岩版未對準村民時自動開啟原生設定表單）
 * - /vt toggle：切換個人於交易視窗內按 F 刷新交易的開關（持久化於玩家 PDC）
 * - /vt target [add <附魔>|remove <附魔>|list|clear]：管理個人關注附魔（最多 5 項，不限價格；基岩版 /vt target 開啟原生表單）
 * - /vt help：顯示完整使用說明
 */
public final class VillagerTradeCommand implements CommandExecutor, TabCompleter {

    private static final double LOOK_RANGE = 6.0;

    private final SFUtilityBridge plugin;

    public VillagerTradeCommand(SFUtilityBridge plugin) {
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
            sender.sendMessage("此指令僅限玩家在遊戲內使用。");
            return true;
        }
        VillagerTradeCycleManager manager = plugin.getVillagerTradeCycleManager();
        if (manager == null || !manager.isFeatureEnabled()) {
            player.sendMessage(BaseMenu.colorizeItemText("&c村民交易刷新功能目前尚未啟用。"));
            return true;
        }

        if (args.length == 0) {
            Villager target = findLookedAtVillager(player);
            if (target != null) {
                manager.tryCycleTrade(player, target, true);
                return true;
            }
            if (plugin.getBedrockFormManager() != null
                    && plugin.getBedrockFormManager().isAvailableFor(player)
                    && plugin.getBedrockFormManager().openVillagerTradeForm(player)) {
                return true;
            }
            player.sendMessage(BaseMenu.colorizeItemText(
                    "&e請將準星對準 6 格內想刷新的職業村民後再輸入 &f/vt&e，或輸入 &f/vt help &e查看完整說明。"));
            return true;
        }

        String sub = args[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "toggle" -> handleToggle(player, manager);
            case "target", "targets", "watch" -> handleTarget(player, manager, args);
            case "help", "?" -> sendHelp(player, manager);
            default -> {
                player.sendMessage(BaseMenu.colorizeItemText("&c未知子指令：&f" + args[0] + " &7（輸入 /vt help 查看用法）"));
            }
        }
        return true;
    }

    private void handleToggle(Player player, VillagerTradeCycleManager manager) {
        boolean nowEnabled = manager.toggleFKeyEnabled(player);
        if (nowEnabled) {
            player.sendMessage(BaseMenu.colorizeItemText(
                    "&a✔ 已開啟「交易視窗內按 F 刷新村民交易」。 &7（開啟未鎖定職業村民交易時按 F 即可刷新）"));
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 1.3f);
        } else {
            player.sendMessage(BaseMenu.colorizeItemText(
                    "&e✖ 已關閉「交易視窗內按 F 刷新村民交易」。 &7（交易視窗內按 F 將恢復原版副手交換，仍可用 /vt 刷新）"));
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 0.85f);
        }
    }

    private void handleTarget(Player player, VillagerTradeCycleManager manager, String[] args) {
        if (args.length == 1) {
            if (plugin.getBedrockFormManager() != null
                    && plugin.getBedrockFormManager().isAvailableFor(player)
                    && plugin.getBedrockFormManager().openVillagerTradeForm(player)) {
                return;
            }
            sendTargetList(player, manager);
            return;
        }

        String action = args[1].toLowerCase(Locale.ROOT);
        switch (action) {
            case "list" -> sendTargetList(player, manager);
            case "clear" -> {
                int removed = manager.clearPersonalTargets(player);
                if (removed <= 0) {
                    player.sendMessage(BaseMenu.colorizeItemText("&7你的個人關注附魔清單目前本來就是空的。"));
                } else {
                    player.sendMessage(BaseMenu.colorizeItemText("&a✔ 已清空個人關注附魔清單（共移除 &f" + removed + " &a項）。"));
                    player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 1.1f);
                }
            }
            case "add" -> {
                if (args.length < 3) {
                    player.sendMessage(BaseMenu.colorizeItemText("&e用法：&f/vt target add <附魔名稱> &7（例：/vt target add 摔落保護）"));
                    return;
                }
                String query = String.join(" ", Arrays.copyOfRange(args, 2, args.length));
                var res = manager.addPersonalTarget(player, query);
                switch (res.status()) {
                    case ADDED -> {
                        player.sendMessage(BaseMenu.colorizeItemText(
                                "&a✔ 已新增個人關注附魔：&d" + VillagerTradeCatalog.formatEnchantName(res.resolvedKey())
                                        + " &7（刷出任意等級時將自動提醒並開啟防刷過頭保護）"));
                        player.playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.7f, 1.3f);
                    }
                    case ALREADY_EXISTS -> player.sendMessage(BaseMenu.colorizeItemText(
                            "&e「" + VillagerTradeCatalog.formatEnchantName(res.resolvedKey()) + "」已在你的個人關注清單中。"));
                    case LIMIT_REACHED -> player.sendMessage(BaseMenu.colorizeItemText(
                            "&c個人關注清單已達上限（最多 &f" + manager.getMaxPersonalTargets()
                                    + " &c項），請先以 &f/vt target remove <附魔> &c移除舊項目。"));
                    case UNKNOWN_ENCHANT -> player.sendMessage(BaseMenu.colorizeItemText(
                            "&c找不到附魔「&f" + query + "&c」，支援繁體中文名或英文 ID（可使用 Tab 補全）。"));
                    default -> {
                    }
                }
            }
            case "remove", "del", "rm" -> {
                if (args.length < 3) {
                    player.sendMessage(BaseMenu.colorizeItemText("&e用法：&f/vt target remove <附魔名稱>"));
                    return;
                }
                String query = String.join(" ", Arrays.copyOfRange(args, 2, args.length));
                var res = manager.removePersonalTarget(player, query);
                switch (res.status()) {
                    case REMOVED -> {
                        player.sendMessage(BaseMenu.colorizeItemText(
                                "&a✔ 已從個人關注清單移除：&f" + VillagerTradeCatalog.formatEnchantName(res.resolvedKey())));
                        player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 1.0f);
                    }
                    case NOT_FOUND -> player.sendMessage(BaseMenu.colorizeItemText(
                            "&e「" + VillagerTradeCatalog.formatEnchantName(res.resolvedKey()) + "」不在你的個人關注清單中。"));
                    case UNKNOWN_ENCHANT -> player.sendMessage(BaseMenu.colorizeItemText(
                            "&c找不到附魔「&f" + query + "&c」。"));
                    default -> {
                    }
                }
            }
            default -> player.sendMessage(BaseMenu.colorizeItemText(
                    "&e用法：&f/vt target [add <附魔>|remove <附魔>|list|clear]"));
        }
    }

    private void sendTargetList(Player player, VillagerTradeCycleManager manager) {
        List<String> personal = manager.getPersonalTargets(player);
        player.sendMessage(BaseMenu.colorizeItemText("&8&m----------------------------------------"));
        player.sendMessage(BaseMenu.colorizeItemText("&a&l✦ 村民交易刷新保護設定"));
        player.sendMessage(BaseMenu.colorizeItemText(
                "&7交易內按 F 刷新：&f" + (manager.isFKeyEnabled(player) ? "&a已開啟" : "&c已關閉")
                        + " &8| &7刷新冷卻：&e" + String.format("%.1f", manager.getCooldownMs() / 1000.0) + " 秒"));

        if (personal.isEmpty()) {
            player.sendMessage(BaseMenu.colorizeItemText(
                    "&7個人關注附魔（0/" + manager.getMaxPersonalTargets() + "）：&8尚未設定 &7（/vt target add <附魔>）"));
        } else {
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < personal.size(); i++) {
                if (i > 0) sb.append("&7、");
                sb.append("&d").append(VillagerTradeCatalog.formatEnchantName(personal.get(i)));
            }
            player.sendMessage(BaseMenu.colorizeItemText(
                    "&7個人關注附魔（" + personal.size() + "/" + manager.getMaxPersonalTargets() + "）：" + sb));
        }

        List<VillagerTradeCatalog.ProtectedRule> builtins = manager.getBuiltinRules();
        if (!builtins.isEmpty()) {
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < builtins.size(); i++) {
                if (i > 0) sb.append("&7、");
                sb.append("&6").append(builtins.get(i).displayLabel());
            }
            player.sendMessage(BaseMenu.colorizeItemText("&7內建珍稀保護：" + sb));
        }
        player.sendMessage(BaseMenu.colorizeItemText("&8&m----------------------------------------"));
    }

    private void sendHelp(Player player, VillagerTradeCycleManager manager) {
        double cdSec = manager.getCooldownMs() / 1000.0;
        player.sendMessage(BaseMenu.colorizeItemText("&8&m----------------------------------------"));
        player.sendMessage(BaseMenu.colorizeItemText("&a&l✦ 村民交易無縫刷新指南 &7(/vt)"));
        player.sendMessage(BaseMenu.colorizeItemText("&f▪ Java 版：&7打開未交易過的職業村民視窗，直接按 &aF 鍵 &7即可無縫刷新"));
        if (manager.isClientModBridgeEnabled()) {
            player.sendMessage(BaseMenu.colorizeItemText("&f▪ Trade Cycling 模組：&7已裝客戶端模組可直接點交易介面&a刷新按鈕&7或按 &aC 鍵"));
        }
        player.sendMessage(BaseMenu.colorizeItemText("&f▪ 基岩版／跨端：&7蹲下+右鍵村民開背包點第 9 格&a綠寶石&7，或看準村民輸入 &a/vt"));
        player.sendMessage(BaseMenu.colorizeItemText("&f▪ /vt toggle &7— 開關個人於交易視窗內按 F 刷新"));
        player.sendMessage(BaseMenu.colorizeItemText("&f▪ /vt target &7— 查看／開啟個人關注附魔設定（最多 " + manager.getMaxPersonalTargets() + " 項）"));
        player.sendMessage(BaseMenu.colorizeItemText("&f▪ /vt target add/remove <附魔> &8| &f/vt target clear"));
        player.sendMessage(BaseMenu.colorizeItemText(
                "&8規則：僅限成年未鎖定且綁定有效工作方塊的村民（不限時段）；冷卻 " + String.format("%.1f", cdSec) + " 秒，命中珍稀／關注附魔自動雙重確認防刷過頭。"));
        player.sendMessage(BaseMenu.colorizeItemText("&8&m----------------------------------------"));
    }

    private Villager findLookedAtVillager(Player player) {
        Location eye = player.getEyeLocation();
        RayTraceResult hit = player.getWorld().rayTraceEntities(
                eye,
                eye.getDirection(),
                LOOK_RANGE,
                0.55,
                e -> e instanceof Villager && !e.hasMetadata("NPC")
        );
        if (hit != null && hit.getHitEntity() instanceof Villager villager) {
            return villager;
        }
        return null;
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
        VillagerTradeCycleManager manager = plugin.getVillagerTradeCycleManager();
        if (manager == null || !manager.isFeatureEnabled()) {
            return List.of();
        }
        if (args.length == 1) {
            return filterPrefix(List.of("toggle", "target", "help"), args[0]);
        }
        if (args.length == 2 && isTargetSub(args[0])) {
            return filterPrefix(List.of("add", "remove", "list", "clear"), args[1]);
        }
        if (args.length == 3 && isTargetSub(args[0])) {
            String action = args[1].toLowerCase(Locale.ROOT);
            String prefix = args[2].toLowerCase(Locale.ROOT);
            List<String> current = manager.getPersonalTargets(player);
            if ("add".equals(action)) {
                List<String> suggestions = new ArrayList<>();
                boolean asciiPrefix = !prefix.isEmpty() && prefix.chars().allMatch(c -> c < 128);
                for (Map.Entry<String, String> e : VillagerTradeCatalog.allEnchantments().entrySet()) {
                    if (current.contains(e.getKey())) {
                        continue;
                    }
                    if (asciiPrefix) {
                        if (e.getKey().startsWith(prefix)) {
                            suggestions.add(e.getKey());
                        }
                    } else if (prefix.isEmpty() || e.getValue().contains(prefix) || e.getKey().startsWith(prefix)) {
                        suggestions.add(e.getValue());
                    }
                }
                return suggestions;
            }
            if ("remove".equals(action) || "del".equals(action) || "rm".equals(action)) {
                List<String> suggestions = new ArrayList<>();
                for (String key : current) {
                    String zh = VillagerTradeCatalog.formatEnchantName(key);
                    if (prefix.isEmpty() || zh.contains(prefix) || key.startsWith(prefix)) {
                        suggestions.add(zh);
                    }
                }
                return suggestions;
            }
        }
        return List.of();
    }

    private static boolean isTargetSub(String s) {
        String low = s.toLowerCase(Locale.ROOT);
        return "target".equals(low) || "targets".equals(low) || "watch".equals(low);
    }

    private static List<String> filterPrefix(List<String> options, String raw) {
        String low = raw == null ? "" : raw.toLowerCase(Locale.ROOT);
        List<String> out = new ArrayList<>();
        for (String opt : options) {
            if (opt.startsWith(low)) {
                out.add(opt);
            }
        }
        return out;
    }
}
