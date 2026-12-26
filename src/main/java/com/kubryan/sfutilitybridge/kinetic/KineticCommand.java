package com.kubryan.sfutilitybridge.kinetic;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import com.kubryan.sfutilitybridge.kinetic.KineticModels.KineticGeneratorRecord;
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
 * {@code /kinetic}（別名 {@code /ke}, {@code /windmill}, {@code /waterwheel}）輔助指令：
 * 查看個人動能發電機組即時發電總覽、建造指南與管理員異常展示實體清理。
 */
public final class KineticCommand implements CommandExecutor, TabCompleter {

    private final SFUtilityBridge plugin;

    public KineticCommand(SFUtilityBridge plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command, @NotNull String label, @NotNull String[] args) {
        KineticEnergyManager mgr = plugin.getKineticEnergyManager();
        if (mgr == null || !mgr.isFeatureEnabled()) {
            sender.sendMessage(BaseMenu.colorizeItemText("&e[動能綠能] 此系統目前尚未啟用。"));
            return true;
        }

        String sub = (args.length > 0) ? args[0].toLowerCase(Locale.ROOT) : "list";
        switch (sub) {
            case "help" -> {
                sender.sendMessage(BaseMenu.colorizeItemText("&b&l===== ⚙️ SFU 動能綠能工坊快速指南 ====="));
                sender.sendMessage(BaseMenu.colorizeItemText("&e1. &f於黏液指南「⚙️ 動能綠能工坊」合成風力／水力核心與葉片／水車斗"));
                sender.sendMessage(BaseMenu.colorizeItemText("&e2. &f輸入 &b/ponder &f照 3D 動畫組裝 &a3×3×3 工業機座"));
                sender.sendMessage(BaseMenu.colorizeItemText("&e3. &f右鍵核心放入 &f1～8 枚葉片／水車斗&7（直徑隨數量 5m→15m／4m→10m 成長！）"));
                sender.sendMessage(BaseMenu.colorizeItemText("&e4. &f風車吃高空(Y64→160)＋雨暴加成；水車吃真實流動水＋瀑布落差"));
                sender.sendMessage(BaseMenu.colorizeItemText("&e5. &f核心直連 Slimefun 電容、能源調節器或通量插頭即可 24H 穩定輸出電力！"));
                return true;
            }
            case "cleanup" -> {
                if (!sender.hasPermission("sfutilitybridge.admin")) {
                    sender.sendMessage(BaseMenu.colorizeItemText("&c你沒有權限執行此管理指令。"));
                    return true;
                }
                int removed = mgr.cleanupOrphanEntities();
                sender.sendMessage(BaseMenu.colorizeItemText("&a[動能綠能] 已清理 &f" + removed + " &a個動能展示實體（運作中之機組將於 2 ticks 內自動重建）。"));
                return true;
            }
            default -> {
                if (!(sender instanceof Player player)) {
                    sender.sendMessage(BaseMenu.colorizeItemText("&a[動能綠能] 目前全服共有 " + mgr.getAllGenerators().size() + " 座動能發電機組。"));
                    return true;
                }
                var bfm = plugin.getBedrockFormManager();
                if (bfm != null && bfm.openKineticOverviewForm(player)) {
                    return true;
                }
                List<KineticGeneratorRecord> owned = mgr.getGeneratorsByOwner(player.getUniqueId());
                if (owned.isEmpty()) {
                    player.sendMessage(BaseMenu.colorizeItemText(
                            "&7[動能綠能] 你目前尚未架設任何風力風車或水力水車（輸入 &f/kinetic help &7查看教學）。"));
                    return true;
                }
                int totalJps = 0;
                for (KineticGeneratorRecord r : owned) {
                    totalJps += r.currentOutputPerSec();
                }
                player.sendMessage(BaseMenu.colorizeItemText(
                        "&b&l[動能綠能總覽] &7共 &f" + owned.size() + "/" + mgr.getMaxPerPlayer()
                                + " &7座 ｜ 合計即時發電：&e&l" + totalJps + " J/s"));
                for (KineticGeneratorRecord r : owned) {
                    player.sendMessage(BaseMenu.colorizeItemText(
                            " &8• " + r.type().displayName()
                                    + " &7[" + r.worldName() + " " + r.x() + "," + r.y() + "," + r.z() + "] "
                                    + r.status().badge() + " &8｜ &b" + r.currentOutputPerSec() + " J/s"
                                    + " &8｜ &f" + r.rotorCount() + "/8 枚（" + r.theme().displayName() + "）"
                    ));
                }
                return true;
            }
        }
    }

    @Override
    public @Nullable List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command command, @NotNull String alias, @NotNull String[] args) {
        if (args.length == 1) {
            List<String> opts = new ArrayList<>(List.of("list", "help"));
            if (sender.hasPermission("sfutilitybridge.admin")) {
                opts.add("cleanup");
            }
            String prefix = args[0].toLowerCase(Locale.ROOT);
            opts.removeIf(s -> !s.startsWith(prefix));
            return opts;
        }
        return List.of();
    }
}
