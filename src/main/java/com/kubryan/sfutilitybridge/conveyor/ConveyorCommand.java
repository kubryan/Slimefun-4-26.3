package com.kubryan.sfutilitybridge.conveyor;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.conveyor.ConveyorModels.BeltVisualState;
import com.kubryan.sfutilitybridge.conveyor.ConveyorModels.ConveyorBelt;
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
 * 視覺輸送帶指令處理器：
 * <ul>
 *     <li>{@code /conveyor}（別名 {@code /belt}）：開啟雙端管理控制台（Java GUI / 基岩 Cumulus 表單）</li>
 *     <li>{@code /conveyor list}：列出個人輸送帶座標、頻道、狀態與近 1 分鐘流量</li>
 *     <li>{@code /conveyor toggle}：切換個人是否顯示視覺輸送帶動畫（同步個人總控面板）</li>
 *     <li>{@code /conveyor cleanup}：管理員強制清理全圖殘留展示實體並重新同步</li>
 * </ul>
 */
public final class ConveyorCommand implements CommandExecutor, TabCompleter {

    private final SFUtilityBridge plugin;

    public ConveyorCommand(SFUtilityBridge plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(
            @NotNull CommandSender sender,
            @NotNull Command command,
            @NotNull String label,
            @NotNull String[] args
    ) {
        ConveyorManager manager = plugin.getConveyorManager();
        if (manager == null) {
            sender.sendMessage(BaseMenu.colorizeItemText("&c[視覺輸送帶] 模組尚未初始化。"));
            return true;
        }

        if (args.length >= 1 && "cleanup".equalsIgnoreCase(args[0])) {
            if (!sender.hasPermission(ConveyorManager.ADMIN_PERMISSION)) {
                sender.sendMessage(BaseMenu.colorizeItemText("&c[視覺輸送帶] 你沒有管理員權限執行此操作。"));
                return true;
            }
            int removed = manager.adminCleanupAndResync();
            sender.sendMessage(BaseMenu.colorizeItemText(
                    "&a[視覺輸送帶] 已清理全圖 " + removed + " 個展示實體並重新同步活躍輸送帶（目前實體數："
                            + manager.getRenderer().getTotalSpawnedEntities() + "）。"));
            return true;
        }

        if (!(sender instanceof Player player)) {
            sender.sendMessage("此指令僅限玩家使用（控制台可使用 /conveyor cleanup）。");
            return true;
        }

        if (!player.hasPermission(ConveyorManager.USE_PERMISSION)) {
            player.sendMessage(BaseMenu.colorizeItemText("&c[視覺輸送帶] 你沒有權限使用此功能。"));
            return true;
        }
        if (!manager.isFeatureEnabled()) {
            player.sendMessage(BaseMenu.colorizeItemText("&e[視覺輸送帶] 此功能目前由管理員暫時停用。"));
            return true;
        }

        if (args.length == 0) {
            if (plugin.getBedrockFormManager() != null && plugin.getBedrockFormManager().openConveyorListForm(player)) {
                return true;
            }
            new ConveyorMenu(plugin, player, manager).open();
            return true;
        }

        String sub = args[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "list" -> {
                List<ConveyorBelt> belts = manager.listPlayerBeltsSorted(player);
                if (belts.isEmpty()) {
                    player.sendMessage(BaseMenu.colorizeItemText(
                            "&7[視覺輸送帶] 你目前尚未建立任何輸送帶。請於黏液指南「漏斗與搬家物流」合成 &6視覺輸送帶捲&7。"));
                    return true;
                }
                player.sendMessage(BaseMenu.colorizeItemText(
                        "&6&l=== 你的視覺輸送帶清單（共 " + belts.size() + " 條） ==="));
                int idx = 1;
                for (ConveyorBelt belt : belts) {
                    BeltVisualState state = manager.getState(belt.id());
                    int flow = manager.getRecentMinuteFlow(belt.id());
                    player.sendMessage(BaseMenu.colorizeItemText(
                            "&e" + (idx++) + ". &7[" + state.legacyColor() + state.label() + "&7] "
                                    + "&b#" + belt.cargoFrequency() + " " + ConveyorModels.channelColorLabel(belt.cargoFrequency())
                                    + " &f(" + belt.inputNode().formatShort() + " → " + belt.outputNode().formatShort() + ")"
                                    + " &7近1分:&b" + flow));
                }
                return true;
            }
            case "toggle" -> {
                boolean nowVisible = manager.toggleVisibleFor(player);
                player.sendMessage(BaseMenu.colorizeItemText(nowVisible
                        ? "&a[視覺輸送帶] 已開啟個人視覺輸送帶動畫顯示。"
                        : "&e[視覺輸送帶] 已隱藏個人視覺輸送帶動畫（僅影響你自己的畫面，可隨時再次輸入恢復）。"));
                return true;
            }
            default -> {
                player.sendMessage(BaseMenu.colorizeItemText(
                        "&e用法：&f/" + label + " &7（開啟控制台）｜&f/" + label + " list &7｜&f/" + label + " toggle"
                                + (player.hasPermission(ConveyorManager.ADMIN_PERMISSION) ? " &7｜&f/" + label + " cleanup" : "")));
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
        if (args.length != 1) {
            return List.of();
        }
        String prefix = args[0].toLowerCase(Locale.ROOT);
        List<String> options = new ArrayList<>(List.of("list", "toggle"));
        if (sender.hasPermission(ConveyorManager.ADMIN_PERMISSION)) {
            options.add("cleanup");
        }
        return options.stream().filter(o -> o.startsWith(prefix)).toList();
    }
}
