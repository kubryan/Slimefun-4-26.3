package com.kubryan.sfutilitybridge.command;

import com.kubryan.sfutilitybridge.gui.BaseMenu;
import org.bukkit.Sound;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.jetbrains.annotations.NotNull;

/**
 * {@code /offhand}（別名 {@code /oh}）：快捷交換主手與副手物品（特別造福無 F 鍵的手機基岩版玩家）。
 */
public final class OffhandCommand implements CommandExecutor {

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command, @NotNull String label, @NotNull String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage("此指令僅限玩家使用。");
            return true;
        }
        swapOffhand(player);
        return true;
    }

    public static void swapOffhand(Player player) {
        PlayerInventory inv = player.getInventory();
        ItemStack main = inv.getItemInMainHand().clone();
        ItemStack off = inv.getItemInOffHand().clone();
        inv.setItemInMainHand(off);
        inv.setItemInOffHand(main);
        player.playSound(player.getLocation(), Sound.ITEM_ARMOR_EQUIP_GENERIC, 0.7f, 1.25f);
        player.sendActionBar(BaseMenu.colorizeItemText("&a已交換主手與副手物品！"));
    }
}
