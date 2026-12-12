package com.kubryan.sfutilitybridge.tool;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import org.bukkit.Sound;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

/**
 * {@code /bt}（別名 {@code /besttool}）快捷指令：切換「自動切換效率最高工具」個人開關。
 */
public final class BestToolCommand implements CommandExecutor {

    private final SFUtilityBridge plugin;

    public BestToolCommand(SFUtilityBridge plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command, @NotNull String label, @NotNull String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage("此指令僅限玩家使用。");
            return true;
        }
        AutoBestToolManager mgr = plugin.getAutoBestToolManager();
        if (mgr == null || !mgr.isFeatureEnabled()) {
            BaseMenu.sendConfigMessage(plugin, player, "messages.auto-best-tool-disabled",
                    "&c自動切換效率最高工具功能目前已停用。");
            return true;
        }
        boolean enabled = mgr.toggle(player);
        if (enabled) {
            player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 0.7f, 1.35f);
            BaseMenu.sendConfigMessage(plugin, player, "messages.auto-best-tool-enabled",
                    "&a已開啟「自動切換效率最高工具」，挖掘時將自動切換快捷欄內最快工具！");
        } else {
            player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.7f, 0.85f);
            BaseMenu.sendConfigMessage(plugin, player, "messages.auto-best-tool-off",
                    "&e已關閉「自動切換效率最高工具」。");
        }
        return true;
    }
}
