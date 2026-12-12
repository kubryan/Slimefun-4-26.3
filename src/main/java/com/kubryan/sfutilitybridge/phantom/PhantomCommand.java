package com.kubryan.sfutilitybridge.phantom;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import com.kubryan.sfutilitybridge.land.Claim;
import com.kubryan.sfutilitybridge.land.ClaimManager;
import com.kubryan.sfutilitybridge.land.LandFlag;
import org.bukkit.Sound;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Locale;

/**
 * {@code /pt [toggle|info]}（別名 {@code /phantom}）夜魅控制指令。
 */
public final class PhantomCommand implements CommandExecutor, TabCompleter {

    private final SFUtilityBridge plugin;

    public PhantomCommand(SFUtilityBridge plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command, @NotNull String label, @NotNull String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage("此指令僅限玩家使用。");
            return true;
        }
        PhantomControlManager mgr = plugin.getPhantomControlManager();
        if (mgr == null || !mgr.isFeatureEnabled()) {
            BaseMenu.sendConfigMessage(plugin, player, "messages.phantom-control-disabled",
                    "&c夜魅控制功能目前已停用。");
            return true;
        }

        String sub = args.length == 0 ? "info" : args[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "toggle" -> {
                boolean allowSpawn = mgr.togglePhantomSpawn(player);
                if (allowSpawn) {
                    player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 0.7f, 1.25f);
                    BaseMenu.sendConfigMessage(plugin, player, "messages.phantom-spawn-enabled",
                            "&a已開啟個人夜魅生成（超過 3 個遊戲日未睡覺時夜魅將正常生成）。");
                } else {
                    player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.7f, 0.9f);
                    BaseMenu.sendConfigMessage(plugin, player, "messages.phantom-spawn-disabled",
                            "&e已關閉個人夜魅生成，夜魅將不會再因你未睡覺而生成！");
                }
            }
            case "info", "status" -> sendInfo(player, mgr);
            default -> {
                player.sendMessage(BaseMenu.colorizeItemText("&e用法：&f/pt toggle &7切換夜魅生成 &8| &f/pt info &7查看狀態與睡眠計數"));
            }
        }
        return true;
    }

    private void sendInfo(Player player, PhantomControlManager mgr) {
        boolean allowSpawn = mgr.isPhantomSpawnEnabledFor(player);
        int restTicks = mgr.getTimeSinceRestTicks(player);
        double mcDays = restTicks / 24000.0;
        int realMinutes = restTicks / (20 * 60);

        String claimStatus = "&7不在領地內";
        ClaimManager cm = plugin.getClaimManager();
        if (cm != null && cm.settings().isEnabled()) {
            Claim claim = cm.getClaimAt(player.getLocation());
            if (claim != null) {
                boolean claimAllowed = cm.flagResolver().resolveEnvironmentFlag(claim, LandFlag.PHANTOM_SPAWN);
                claimStatus = "&f" + claim.name() + " &7(" + (claimAllowed ? "&a允許生成" : "&c禁止生成") + "&7)";
            }
        }

        player.sendMessage(BaseMenu.colorizeItemText("&8&m────────────────────────────"));
        player.sendMessage(BaseMenu.colorizeItemText("&b&l夜魅控制資訊"));
        player.sendMessage(BaseMenu.colorizeItemText("&7個人生成狀態：" + (allowSpawn ? "&a已開啟（允許生成）" : "&e已關閉（禁止生成）")));
        player.sendMessage(BaseMenu.colorizeItemText(String.format(Locale.ROOT,
                "&7距離上次睡覺：&f%.1f 個遊戲日 &8（約 %d 分鐘 / %d ticks）", mcDays, realMinutes, restTicks)));
        player.sendMessage(BaseMenu.colorizeItemText("&7目前領地設定：" + claimStatus));
        player.sendMessage(BaseMenu.colorizeItemText("&8輸入 &f/pt toggle &8即可隨時切換個人夜魅生成"));
        player.sendMessage(BaseMenu.colorizeItemText("&8&m────────────────────────────"));
    }

    @Override
    public @Nullable List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command command, @NotNull String label, @NotNull String[] args) {
        if (args.length == 1) {
            String prefix = args[0].toLowerCase(Locale.ROOT);
            return List.of("toggle", "info").stream()
                    .filter(s -> s.startsWith(prefix))
                    .toList();
        }
        return List.of();
    }
}
