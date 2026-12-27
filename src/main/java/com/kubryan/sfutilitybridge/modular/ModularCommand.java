package com.kubryan.sfutilitybridge.modular;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import com.kubryan.sfutilitybridge.modular.ModularModels.ModularMachineRecord;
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
 * {@code /mm}（別名 {@code /modular}）指令：查看個人模塊化工業工廠總覽、51 插件動態配方統計、教學與展示實體清理。
 */
public final class ModularCommand implements CommandExecutor, TabCompleter {

    private final SFUtilityBridge plugin;

    public ModularCommand(SFUtilityBridge plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command, @NotNull String label, @NotNull String[] args) {
        ModularMachineryManager mgr = plugin.getModularMachineryManager();
        if (mgr == null || !mgr.isFeatureEnabled()) {
            sender.sendMessage(BaseMenu.colorizeItemText("&e[模塊化工廠] 此系統目前已停用。"));
            return true;
        }

        String sub = (args.length > 0) ? args[0].toLowerCase(Locale.ROOT) : "list";
        switch (sub) {
            case "help" -> {
                sender.sendMessage(BaseMenu.colorizeItemText("&b&l===== 🏭 SFU 模塊化工業機械系統快速指南 ====="));
                sender.sendMessage(BaseMenu.colorizeItemText("&e1. &f於黏液指南「🏭 重工實景工廠」解鎖 &a模塊化工業基礎&f，合成機械外殼、觀察玻璃、T1 倉室與控制器"));
                sender.sendMessage(BaseMenu.colorizeItemText("&e2. &f輸入 &b/ponder &f照 3D 動畫組裝 5×5×4 廠房，外牆任意非四角柱外殼皆可自由換裝輸入／輸出／能源／並行／流體倉！"));
                sender.sendMessage(BaseMenu.colorizeItemText("&e3. &f自動組裝線中央 3×3×2 腔室須真實蓋出黏液工作台（增強／魔法／鍛造／高壓艙／古代祭壇或原版工作台），專機專用"));
                sender.sendMessage(BaseMenu.colorizeItemText("&e4. &f煉金發酵槽須裝至少 1 個「流體／觸媒倉」，手持水桶／水瓶／樹液右鍵倉室即可灌注"));
                sender.sendMessage(BaseMenu.colorizeItemText("&e5. &f重型雙齒輪粉碎磨坊的 Y-1 承重外框也支援直接鑲嵌通用輸入／輸出／能源／並行倉！"));
                return true;
            }
            case "addons" -> {
                var bridge = mgr.recipeBridge();
                String names = bridge.integratedAddons().isEmpty() ? "（僅 Slimefun 本體）" : String.join(", ", bridge.integratedAddons());
                sender.sendMessage(BaseMenu.colorizeItemText("&a&l[模塊化工廠 · 全服 51 插件動態配方橋接]"));
                sender.sendMessage(BaseMenu.colorizeItemText("&7已橋接插件（" + bridge.integratedAddons().size() + "）：&f" + names));
                sender.sendMessage(BaseMenu.colorizeItemText("&7總合法自動化配方：&e" + bridge.totalRecipeCount()
                        + " &7條 &8｜ &6電弧高爐：&f" + bridge.getBlastFurnaceRecipes().size()
                        + " 條 &8｜ &b電動核心：&f" + bridge.electricCoreCount()
                        + " 種 &8｜ &d煉金槽：&f" + bridge.getAlchemyRecipes().size() + " 條"));
                return true;
            }
            case "cleanup" -> {
                if (!sender.hasPermission("sfutilitybridge.admin")) {
                    sender.sendMessage(BaseMenu.colorizeItemText("&c你沒有權限執行此管理指令。"));
                    return true;
                }
                int removed = mgr.cleanupOrphanEntities();
                sender.sendMessage(BaseMenu.colorizeItemText("&a[模塊化工廠] 已清理 &f" + removed + " &a個展示實體（運作中廠房將於 2 ticks 內自動重建）。"));
                return true;
            }
            default -> {
                if (!(sender instanceof Player player)) {
                    sender.sendMessage(BaseMenu.colorizeItemText("&a[模塊化工廠] 目前全服共有 " + mgr.getAllMachines().size()
                            + " 座模塊化控制器、" + mgr.getAllHatches().size() + " 座通用倉室。"));
                    return true;
                }
                var bfm = plugin.getBedrockFormManager();
                if (bfm != null && bfm.openModularOverviewForm(player)) {
                    return true;
                }
                List<ModularMachineRecord> owned = mgr.getMachinesByOwner(player.getUniqueId());
                if (owned.isEmpty()) {
                    player.sendMessage(BaseMenu.colorizeItemText("&7[模塊化工廠] 你目前尚未架設任何模塊化控制器（輸入 &f/mm help &7查看教學）。"));
                    return true;
                }
                player.sendMessage(BaseMenu.colorizeItemText("&b&l[模塊化工廠總覽] &7共 &f" + owned.size() + " &7座工廠"));
                for (ModularMachineRecord r : owned) {
                    player.sendMessage(BaseMenu.colorizeItemText(
                            " &8• &b" + r.machineType().displayName()
                                    + " &7[" + r.worldName() + " " + r.x() + "," + r.y() + "," + r.z() + "] "
                                    + r.status().badge()
                                    + " &8｜ &e並行 " + r.cachedParallelMultiplier() + "×"
                                    + " &8｜ &a累計產出 " + r.totalCrafted()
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
