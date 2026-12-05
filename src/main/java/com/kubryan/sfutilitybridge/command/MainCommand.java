package com.kubryan.sfutilitybridge.command;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import com.kubryan.sfutilitybridge.gui.MainMenu;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import com.kubryan.sfutilitybridge.gui.ResearchMenu;
import com.kubryan.sfutilitybridge.gui.TrashFilterMenu;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

public class MainCommand implements CommandExecutor, TabCompleter {

    public static final String PERMISSION_USE = "sfutilitybridge.use";
    public static final String PERMISSION_ADMIN = "sfutilitybridge.admin";

    private final SFUtilityBridge plugin;

    public MainCommand(SFUtilityBridge plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(
            @NotNull CommandSender sender,
            @NotNull Command command,
            @NotNull String label,
            @NotNull String[] args
    ) {
        if (args.length > 0 && args[0].equalsIgnoreCase("reload")) {
            if (!sender.hasPermission(PERMISSION_ADMIN)) {
                BaseMenu.sendConfigMessage(
                        plugin,
                        sender,
                        "messages.no-permission",
                        "&c你沒有使用此指令的權限。"
                );
                return true;
            }

            plugin.reloadPlugin();
            BaseMenu.sendConfigMessage(
                    plugin,
                    sender,
                    "messages.reload-success",
                    "&a已重新載入 SFUtilityBridge 設定檔與服務模組。"
            );
            return true;
        }

        if (!(sender instanceof Player player)) {
            BaseMenu.sendConfigMessage(
                    plugin,
                    sender,
                    "messages.player-only",
                    "&c此指令僅限遊戲內玩家執行。"
            );
            return true;
        }

        if (!player.hasPermission(PERMISSION_USE)) {
            BaseMenu.sendConfigMessage(
                    plugin,
                    player,
                    "messages.no-permission",
                    "&c你沒有使用此功能的權限。"
            );
            return true;
        }

        if (args.length > 0) {
            String sub = args[0].toLowerCase(Locale.ROOT);
            switch (sub) {
                case "hud" -> {
                    if (plugin.getJadeHudManager() == null || !plugin.getJadeHudManager().isFeatureEnabled()) {
                        BaseMenu.sendConfigMessage(plugin, player, "messages.feature-not-enabled", "&e此功能目前已停用。");
                        return true;
                    }
                    boolean enabled = plugin.getJadeHudManager().toggleHud(player);
                    BaseMenu.sendConfigMessage(
                            plugin,
                            player,
                            enabled ? "messages.hud-enabled" : "messages.hud-disabled",
                            enabled ? "&a已開啟原版資訊顯示 (HUD)。" : "&e已關閉原版資訊顯示 (HUD)。"
                    );
                    return true;
                }
                case "guard" -> {
                    if (plugin.getDurabilityGuardManager() == null || !plugin.getDurabilityGuardManager().isFeatureEnabled()) {
                        BaseMenu.sendConfigMessage(plugin, player, "messages.feature-not-enabled", "&e此功能目前已停用。");
                        return true;
                    }
                    boolean enabled = plugin.getDurabilityGuardManager().toggleGuard(player);
                    BaseMenu.sendConfigMessage(
                            plugin,
                            player,
                            enabled ? "messages.durability-guard-enabled" : "messages.durability-guard-disabled",
                            enabled
                                    ? "&a已開啟工具耐久防爆保護（剩餘最後 1 點耐久時將自動攔截）。"
                                    : "&e已關閉工具耐久防爆保護。"
                    );
                    return true;
                }
                case "research" -> {
                    if (!plugin.getConfig().getBoolean("research.enabled", true)) {
                        BaseMenu.sendConfigMessage(plugin, player, "messages.feature-not-enabled", "&e此功能目前已停用。");
                        return true;
                    }
                    new ResearchMenu(plugin, player).open();
                    return true;
                }
                case "trash" -> {
                    if (plugin.getTrashFilterManager() == null || !plugin.getTrashFilterManager().isFeatureEnabled()) {
                        BaseMenu.sendConfigMessage(plugin, player, "messages.feature-not-enabled", "&e此功能目前已停用。");
                        return true;
                    }
                    new TrashFilterMenu(plugin, player).open();
                    return true;
                }
                default -> {
                }
            }
        }

        new MainMenu(plugin, player).open();
        return true;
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
            List<String> suggestions = new ArrayList<>(5);
            if ("hud".startsWith(prefix)) {
                suggestions.add("hud");
            }
            if ("guard".startsWith(prefix)) {
                suggestions.add("guard");
            }
            if ("research".startsWith(prefix)) {
                suggestions.add("research");
            }
            if ("trash".startsWith(prefix)) {
                suggestions.add("trash");
            }
            if (sender.hasPermission(PERMISSION_ADMIN) && "reload".startsWith(prefix)) {
                suggestions.add("reload");
            }
            return suggestions;
        }
        return Collections.emptyList();
    }
}