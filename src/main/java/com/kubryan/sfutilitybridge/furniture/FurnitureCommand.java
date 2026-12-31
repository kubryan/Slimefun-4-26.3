package com.kubryan.sfutilitybridge.furniture;

import com.kubryan.sfutilitybridge.gui.BaseMenu;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 傢俱系統指令 {@code /furniture}（別名 {@code /furn}）：
 * <ul>
 *     <li>{@code /furniture}：遠端開啟傢俱圖鑑（Java GUI / 基岩 Form）。</li>
 *     <li>{@code /furniture mode}：切換個人「佈置模式」。</li>
 *     <li>{@code /furniture edit}：直接編輯準星鎖定的 5.5 格內傢俱。</li>
 *     <li>{@code /furniture give <玩家> <傢俱ID|workbench|wrench> [數量]}（管理員）。</li>
 *     <li>{@code /furniture stats | reload}（管理員）。</li>
 * </ul>
 */
public final class FurnitureCommand implements CommandExecutor, TabCompleter {

    private final FurnitureManager manager;

    public FurnitureCommand(FurnitureManager manager) {
        this.manager = manager;
    }

    @Override
    public boolean onCommand(
            @NotNull CommandSender sender,
            @NotNull Command command,
            @NotNull String label,
            @NotNull String[] args
    ) {
        if (!manager.isEnabled()) {
            sender.sendMessage(BaseMenu.colorizeItemText("&e[傢俱] 傢俱系統目前未啟用。"));
            return true;
        }
        if (args.length == 0 || "catalog".equalsIgnoreCase(args[0]) || "menu".equalsIgnoreCase(args[0])) {
            if (!(sender instanceof Player player)) {
                sender.sendMessage("此指令僅限玩家執行，管理員可使用 /furniture stats | give | reload。");
                return true;
            }
            manager.openCatalogUI(player, FurnitureCategory.LIVING_ROOM);
            return true;
        }

        String sub = args[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "mode" -> {
                if (!(sender instanceof Player player)) {
                    sender.sendMessage("此指令僅限玩家執行。");
                    return true;
                }
                if (!player.hasPermission(FurnitureManager.PERM_USE)) {
                    player.sendMessage(BaseMenu.colorizeItemText("&c你沒有使用傢俱系統的權限。"));
                    return true;
                }
                manager.toggleLayoutMode(player);
                return true;
            }
            case "edit" -> {
                if (!(sender instanceof Player player)) {
                    sender.sendMessage("此指令僅限玩家執行。");
                    return true;
                }
                FurnitureInstance target = manager.findLookedAtFurniture(player);
                if (target == null) {
                    player.sendMessage(BaseMenu.colorizeItemText("&e[傢俱] 準星前方 5.5 格內沒有找到可編輯的傢俱。"));
                    return true;
                }
                manager.openEditor(player, target);
                return true;
            }
            case "stats" -> {
                if (!sender.hasPermission(FurnitureManager.PERM_ADMIN)) {
                    sender.sendMessage(BaseMenu.colorizeItemText("&c需要管理員權限（sfutilitybridge.furniture.admin）。"));
                    return true;
                }
                sender.sendMessage(BaseMenu.colorizeItemText(
                        "&6[傢俱統計] &7儲存模式：&f" + (manager.isUsingDatabase() ? "Database" : "YAML 備援")
                                + " &8| &7規格數：&f" + manager.getRegistry().catalogDefinitions().size()
                                + " &8| &7已放置：&a" + manager.getTotalPlacedCount()
                                + " &8| &7目前渲染中：&e" + manager.getSpawnedCount()
                                + " &8| &7單區塊上限：&f" + manager.getMaxPerChunk()
                ));
                return true;
            }
            case "reload" -> {
                if (!sender.hasPermission(FurnitureManager.PERM_ADMIN)) {
                    sender.sendMessage(BaseMenu.colorizeItemText("&c需要管理員權限（sfutilitybridge.furniture.admin）。"));
                    return true;
                }
                manager.reload();
                sender.sendMessage(BaseMenu.colorizeItemText("&a[傢俱] 已重載設定與外觀定義（目前共 "
                        + manager.getRegistry().catalogDefinitions().size() + " 款目錄傢俱）。"));
                return true;
            }
            case "give" -> {
                if (!sender.hasPermission(FurnitureManager.PERM_ADMIN)) {
                    sender.sendMessage(BaseMenu.colorizeItemText("&c需要管理員權限（sfutilitybridge.furniture.admin）。"));
                    return true;
                }
                if (args.length < 3) {
                    sender.sendMessage(BaseMenu.colorizeItemText("&e用法：/furniture give <玩家> <傢俱ID|workbench|wrench> [數量]"));
                    return true;
                }
                Player target = Bukkit.getPlayerExact(args[1]);
                if (target == null) {
                    sender.sendMessage(BaseMenu.colorizeItemText("&c找不到在線玩家：" + args[1]));
                    return true;
                }
                int amount = 1;
                if (args.length >= 4) {
                    try {
                        amount = Math.max(1, Math.min(64, Integer.parseInt(args[3])));
                    } catch (NumberFormatException ignored) {
                    }
                }
                String itemArg = args[2].trim().toLowerCase(Locale.ROOT);
                ItemStack stack;
                String displayName;
                if ("wrench".equals(itemArg) || FurnitureBuiltinDefinitions.WRENCH_SF_ID.equalsIgnoreCase(itemArg)) {
                    stack = manager.getSlimefunRegistry().createWrenchItemStack(amount);
                    displayName = "傢俱調整扳手";
                } else {
                    FurnitureDefinition def = "workbench".equals(itemArg)
                            ? manager.getRegistry().workbenchDefinition()
                            : manager.getRegistry().getById(itemArg);
                    if (def == null) {
                        def = manager.getRegistry().getBySlimefunId(args[2]);
                    }
                    if (def == null) {
                        sender.sendMessage(BaseMenu.colorizeItemText("&c未知的傢俱 ID：" + args[2]));
                        return true;
                    }
                    stack = manager.getSlimefunRegistry().createFurnitureItemStack(def, null, null, amount);
                    displayName = def.displayName();
                }
                if (stack == null) {
                    sender.sendMessage(BaseMenu.colorizeItemText("&c建立物品失敗（請確認 Slimefun 已載入）。"));
                    return true;
                }
                FurnitureManager.giveOrDrop(target, stack);
                sender.sendMessage(BaseMenu.colorizeItemText("&a[傢俱] 已給予 &f" + target.getName() + " &e" + displayName + " x" + amount + "&a。"));
                return true;
            }
            default -> {
                sender.sendMessage(BaseMenu.colorizeItemText(
                        "&6[傢俱指令] &f/furniture &7(圖鑑) | &f/furniture mode &7(切換佈置模式) | &f/furniture edit &7(編輯準星傢俱)"
                ));
                return true;
            }
        }
    }

    @Override
    public @Nullable List<String> onTabComplete(
            @NotNull CommandSender sender,
            @NotNull Command command,
            @NotNull String alias,
            @NotNull String[] args
    ) {
        if (args.length == 1) {
            List<String> subs = new ArrayList<>(List.of("catalog", "mode", "edit"));
            if (sender.hasPermission(FurnitureManager.PERM_ADMIN)) {
                subs.addAll(List.of("give", "stats", "reload"));
            }
            return filterPrefix(subs, args[0]);
        }
        if (args.length == 2 && "give".equalsIgnoreCase(args[0]) && sender.hasPermission(FurnitureManager.PERM_ADMIN)) {
            List<String> names = new ArrayList<>();
            for (Player p : Bukkit.getOnlinePlayers()) {
                names.add(p.getName());
            }
            return filterPrefix(names, args[1]);
        }
        if (args.length == 3 && "give".equalsIgnoreCase(args[0]) && sender.hasPermission(FurnitureManager.PERM_ADMIN)) {
            List<String> ids = new ArrayList<>();
            ids.add("workbench");
            ids.add("wrench");
            for (FurnitureDefinition def : manager.getRegistry().catalogDefinitions()) {
                ids.add(def.id());
            }
            return filterPrefix(ids, args[2]);
        }
        return List.of();
    }

    private static List<String> filterPrefix(List<String> options, String prefix) {
        String p = prefix == null ? "" : prefix.toLowerCase(Locale.ROOT);
        List<String> out = new ArrayList<>();
        for (String opt : options) {
            if (opt.toLowerCase(Locale.ROOT).startsWith(p)) {
                out.add(opt);
            }
        }
        return out;
    }
}
