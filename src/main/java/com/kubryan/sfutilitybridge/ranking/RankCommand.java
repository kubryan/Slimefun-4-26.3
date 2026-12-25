package com.kubryan.sfutilitybridge.ranking;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import com.kubryan.sfutilitybridge.ranking.HonorLeaderboardService.RankCategory;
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
 * {@code /rank [mcmmo|playtime|fishing|gourmet|quests]} 跨端榮譽排行榜指令。
 */
public final class RankCommand implements CommandExecutor, TabCompleter {

    private final SFUtilityBridge plugin;

    public RankCommand(SFUtilityBridge plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command, @NotNull String label, @NotNull String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage(BaseMenu.colorizeItemText("&e此指令僅供遊戲內玩家開啟介面（或於 Discord 使用 /rank）。"));
            return true;
        }
        boolean mcmmoOn = plugin.getMcMmoBridgeManager() != null && plugin.getMcMmoBridgeManager().isAvailable();
        RankCategory category = HonorLeaderboardService.parseCategory(args.length > 0 ? args[0] : null, mcmmoOn);

        var bfm = plugin.getBedrockFormManager();
        if (bfm != null && bfm.isAvailableFor(player) && bfm.openHonorLeaderboardForm(player, category)) {
            return true;
        }
        new HonorLeaderboardMenu(plugin, player, category).open();
        return true;
    }

    @Override
    public @NotNull List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command command, @NotNull String label, @NotNull String[] args) {
        if (args.length != 1) {
            return List.of();
        }
        String prefix = args[0].toLowerCase(Locale.ROOT);
        List<String> out = new ArrayList<>();
        for (RankCategory cat : RankCategory.values()) {
            if (cat.key().startsWith(prefix)) {
                out.add(cat.key());
            }
        }
        return out;
    }
}
