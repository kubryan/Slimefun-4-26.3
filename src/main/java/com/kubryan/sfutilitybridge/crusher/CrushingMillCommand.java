package com.kubryan.sfutilitybridge.crusher;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.crusher.CrushingMillModels.CrushingMillRecord;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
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
 * {@code /crusher}（別名 {@code /mill}, {@code /crushingmill}）指令：
 * 查看個人巨型雙齒輪粉碎磨坊總覽、全服擴充橋接配方統計、快速指南與管理員展示實體清理。
 */
public final class CrushingMillCommand implements CommandExecutor, TabCompleter {

    private final SFUtilityBridge plugin;

    public CrushingMillCommand(SFUtilityBridge plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command, @NotNull String label, @NotNull String[] args) {
        CrushingMillManager mgr = plugin.getCrushingMillManager();
        if (mgr == null || !mgr.isFeatureEnabled()) {
            sender.sendMessage(BaseMenu.colorizeItemText("&e[重工磨坊] 此系統目前已停用。"));
            return true;
        }

        String sub = (args.length > 0) ? args[0].toLowerCase(Locale.ROOT) : "list";
        switch (sub) {
            case "help" -> {
                sender.sendMessage(BaseMenu.colorizeItemText("&6&l===== ⚙️ SFU 巨型雙齒輪粉碎磨坊快速指南 ====="));
                sender.sendMessage(BaseMenu.colorizeItemText("&e1. &f於黏液指南「🏭 重工實景工廠」合成核心與 3 款可替換升級模組"));
                sender.sendMessage(BaseMenu.colorizeItemText("&e2. &f輸入 &b/ponder &f照 3D 動畫組裝 &a5×5×4 巨型雙齒輪機座"));
                sender.sendMessage(BaseMenu.colorizeItemText("&e3. &f接上 Slimefun 電網（風車／水車／通量輸出點）即可看見 3.5m 雙巨齒輪旋轉！"));
                sender.sendMessage(BaseMenu.colorizeItemText("&e4. &f可直接把圓石／原礦／1×～5×壓縮圓石丟（Q）進齒輪夾縫，或於頂部放箱子自動吸料、底部放箱子自動推成品"));
                sender.sendMessage(BaseMenu.colorizeItemText("&e5. &f輸入 &b/crusher addons &f查看已動態整合的全服 Slimefun 擴充配方數"));
                return true;
            }
            case "addons" -> {
                var b = mgr.addonBridge();
                String names = b.integratedAddonNames().isEmpty() ? "（僅 Slimefun 本體）" : String.join(", ", b.integratedAddonNames());
                sender.sendMessage(BaseMenu.colorizeItemText("&a&l[重工磨坊 · 全服 51 插件動態擴充橋接]"));
                sender.sendMessage(BaseMenu.colorizeItemText("&7已橋接插件：&f" + names));
                sender.sendMessage(BaseMenu.colorizeItemText(
                        "&7動態配方數：&eORE_CRUSHER " + b.oreCrusherRecipes().size()
                                + " &8｜ &bGRIND_STONE " + b.grindStoneRecipes().size()
                                + " &8｜ &c擴充礦粉燒錠 " + b.dynamicDustToIngot().size()
                                + " &8｜ &6壓縮圓石 " + b.availableCompressedTiers().size() + " 階"));
                return true;
            }
            case "cleanup" -> {
                if (!sender.hasPermission("sfutilitybridge.admin")) {
                    sender.sendMessage(BaseMenu.colorizeItemText("&c你沒有權限執行此管理指令。"));
                    return true;
                }
                int removed = mgr.cleanupOrphanEntities();
                sender.sendMessage(BaseMenu.colorizeItemText("&a[重工磨坊] 已清理 &f" + removed + " &a個展示實體（運作中磨坊將於 2 ticks 內自動重建）。"));
                return true;
            }
            default -> {
                if (!(sender instanceof Player player)) {
                    sender.sendMessage(BaseMenu.colorizeItemText("&a[重工磨坊] 目前全服共有 " + mgr.getAllMills().size() + " 座巨型雙齒輪粉碎磨坊。"));
                    return true;
                }
                var bfm = plugin.getBedrockFormManager();
                if (bfm != null && bfm.openCrushingMillOverviewForm(player)) {
                    return true;
                }
                List<CrushingMillRecord> owned = mgr.getMillsByOwner(player.getUniqueId());
                if (owned.isEmpty()) {
                    player.sendMessage(BaseMenu.colorizeItemText(
                            "&7[重工磨坊] 你目前尚未架設任何巨型雙齒輪粉碎磨坊（輸入 &f/crusher help &7查看教學）。"));
                    return true;
                }
                long totalProcessed = 0L;
                for (CrushingMillRecord r : owned) totalProcessed += r.totalProcessed();
                player.sendMessage(BaseMenu.colorizeItemText(
                        "&6&l[重工磨坊總覽] &7共 &f" + owned.size() + "/" + mgr.getMaxPerPlayer()
                                + " &7座 ｜ 合計已粉碎：&a" + totalProcessed + " 單位"));
                for (CrushingMillRecord r : owned) {
                    player.sendMessage(BaseMenu.colorizeItemText(
                            " &8• &6[" + r.worldName() + " " + r.x() + "," + r.y() + "," + r.z() + "] "
                                    + r.status().badge()
                                    + " &8｜ " + r.mode().displayName()
                                    + " &8｜ &e" + r.lastCharge() + " J"
                                    + (r.pendingCobbleQueue() > 0 ? " &8｜ &7佇列 " + r.pendingCobbleQueue() : "")
                    ));
                }
                return true;
            }
        }
    }

    @Override
    public @Nullable List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command command, @NotNull String alias, @NotNull String[] args) {
        if (args.length == 1) {
            List<String> opts = new ArrayList<>(List.of("list", "addons", "help"));
            if (sender.hasPermission("sfutilitybridge.admin")) {
                opts.add("cleanup");
            }
            String prefix = args[0].toLowerCase(Locale.ROOT);
            return opts.stream().filter(o -> o.startsWith(prefix)).toList();
        }
        return List.of();
    }
}
