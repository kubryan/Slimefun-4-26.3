package com.kubryan.sfutilitybridge.atlas;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * 玩家端 {@code /atlas} 指令：顯示活體拓荒圖誌摘要、個人隱私開關狀態與一鍵網頁地圖入口（Java 聊天連結／基岩表單）。
 */
public final class AtlasCommand implements CommandExecutor, TabCompleter {

    private final SFUtilityBridge plugin;

    public AtlasCommand(SFUtilityBridge plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(
            @NotNull CommandSender sender,
            @NotNull Command command,
            @NotNull String label,
            @NotNull String[] args
    ) {
        if (sender instanceof Player player && !player.hasPermission("sfutilitybridge.use")) {
            BaseMenu.sendConfigMessage(plugin, player, "messages.no-permission", "&c你沒有使用此指令的權限。");
            return true;
        }
        LivingAtlasManager atlas = plugin.getLivingAtlasManager();
        if (atlas == null) {
            sender.sendMessage(BaseMenu.colorizeItemText("&e[活體拓荒圖誌] 模組尚未初始化。"));
            return true;
        }
        atlas.handlePlayerAtlasCommand(sender);
        return true;
    }

    @Override
    public @NotNull List<String> onTabComplete(
            @NotNull CommandSender sender,
            @NotNull Command command,
            @NotNull String alias,
            @NotNull String[] args
    ) {
        return List.of();
    }
}
