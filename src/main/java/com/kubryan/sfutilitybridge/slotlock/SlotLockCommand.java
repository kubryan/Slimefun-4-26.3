package com.kubryan.sfutilitybridge.slotlock;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import org.bukkit.Sound;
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
 * {@code /lockslot}（別名 {@code /sl}、{@code /鎖格}）指令處理器：
 * <ul>
 *     <li>{@code /lockslot}：開啟鎖格設定 GUI（基岩版自動彈出原生表單）。</li>
 *     <li>{@code /lockslot hand}：一鍵切換目前手持快捷欄格位鎖定狀態。</li>
 *     <li>{@code /lockslot <1-9|offhand>}：切換指定快捷欄或副手鎖定狀態。</li>
 *     <li>{@code /lockslot clear}：一鍵解除全部鎖定。</li>
 *     <li>{@code /lockslot status}：查看目前所有已鎖定格位清單。</li>
 * </ul>
 */
public final class SlotLockCommand implements CommandExecutor, TabCompleter {

    private static final List<String> COMPLETIONS = List.of(
            "hand", "1", "2", "3", "4", "5", "6", "7", "8", "9", "offhand", "clear", "status"
    );

    private final SFUtilityBridge plugin;

    public SlotLockCommand(SFUtilityBridge plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(
            @NotNull CommandSender sender,
            @NotNull Command command,
            @NotNull String label,
            @NotNull String[] args
    ) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage(BaseMenu.colorizeItemText("&c此指令僅限玩家使用。"));
            return true;
        }
        SlotLockManager manager = plugin.getSlotLockManager();
        if (manager == null || !manager.isFeatureEnabled()) {
            player.sendMessage(BaseMenu.colorizeItemText("&e快捷欄防誤丟鎖定功能目前尚未啟用。"));
            return true;
        }
        if (args.length == 0) {
            manager.openMenu(player);
            return true;
        }

        String sub = args[0].trim().toLowerCase(Locale.ROOT);
        switch (sub) {
            case "hand", "手持" -> {
                int heldBit = player.getInventory().getHeldItemSlot();
                boolean locked = manager.toggleBit(player, heldBit);
                sendToggleFeedback(player, heldBit, locked);
                return true;
            }
            case "clear", "reset", "unlockall", "清除", "全部解鎖" -> {
                int cleared = manager.clearAll(player);
                if (cleared == 0) {
                    player.sendMessage(BaseMenu.colorizeItemText("&7目前沒有任何已鎖定的格位。"));
                } else {
                    player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 0.7f, 0.7f);
                    player.sendMessage(BaseMenu.colorizeItemText("&e已解除全部 &f" + cleared + " &e個格位的防誤丟鎖定。"));
                }
                return true;
            }
            case "status", "list", "狀態" -> {
                int mask = manager.getMask(player);
                int count = SlotLockLogic.countLocked(mask);
                if (count == 0) {
                    player.sendMessage(BaseMenu.colorizeItemText("&7目前沒有任何已鎖定的格位。輸入 &e/sl &7開啟設定面板。"));
                    return true;
                }
                List<String> labels = new ArrayList<>();
                for (int bit = 0; bit <= SlotLockLogic.OFFHAND_BIT; bit++) {
                    if (SlotLockLogic.isBitLocked(mask, bit)) {
                        labels.add(SlotLockLogic.formatBitLabel(bit));
                    }
                }
                player.sendMessage(BaseMenu.colorizeItemText(
                        "&6[鎖格保護] &7已鎖定 (&f" + count + "/10&7)：&a" + String.join("&7、&a", labels)));
                return true;
            }
            default -> {
                int bit = SlotLockLogic.parseSlotToken(sub);
                if (bit >= 0) {
                    boolean locked = manager.toggleBit(player, bit);
                    sendToggleFeedback(player, bit, locked);
                    return true;
                }
                player.sendMessage(BaseMenu.colorizeItemText(
                        "&e用法：&f/sl &7（開面板）、&f/sl hand &7（鎖手持）、&f/sl <1-9|offhand> &7、&f/sl clear"));
                return true;
            }
        }
    }

    private static void sendToggleFeedback(Player player, int bit, boolean locked) {
        String label = SlotLockLogic.formatBitLabel(bit);
        String msg = (locked ? "&a🔒 已鎖定 " : "&e🔓 已解鎖 ") + "&f" + label
                + (locked ? " &7（防誤丟／開箱鎖死）" : "");
        player.sendActionBar(BaseMenu.colorizeItemText(msg));
        player.sendMessage(BaseMenu.colorizeItemText("&6[鎖格保護] " + msg));
        player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 0.7f, locked ? 1.5f : 0.8f);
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
        List<String> out = new ArrayList<>();
        for (String opt : COMPLETIONS) {
            if (opt.startsWith(prefix)) {
                out.add(opt);
            }
        }
        return out;
    }
}
