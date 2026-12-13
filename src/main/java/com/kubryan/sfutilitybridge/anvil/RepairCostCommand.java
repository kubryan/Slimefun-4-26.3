package com.kubryan.sfutilitybridge.anvil;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import com.kubryan.sfutilitybridge.storage.StorageNetworkManager;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.NotNull;

/**
 * {@code /rct}（別名 {@code /repaircost}）：查詢主手物品的鐵砧懲罰等級與推算操作次數。
 */
public final class RepairCostCommand implements CommandExecutor {

    private final SFUtilityBridge plugin;

    public RepairCostCommand(SFUtilityBridge plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command, @NotNull String label, @NotNull String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage("此指令僅限玩家使用。");
            return true;
        }
        AnvilPenaltyManager mgr = plugin.getAnvilPenaltyManager();
        if (mgr == null || !mgr.isFeatureEnabled()) {
            BaseMenu.sendConfigMessage(plugin, player, "messages.anvil-penalty-disabled",
                    "&c鐵砧懲罰查詢功能目前已停用。");
            return true;
        }

        ItemStack hand = player.getInventory().getItemInMainHand();
        if (hand.getType().isAir()) {
            BaseMenu.sendConfigMessage(plugin, player, "messages.anvil-penalty-empty-hand",
                    "&e請先在主手拿著要查詢的裝備、工具或附魔書，再輸入 &f/rct&e。");
            return true;
        }

        String itemName = StorageNetworkManager.resolvePlainDisplayName(hand);
        int cost = AnvilPenaltyManager.getItemRepairCost(hand);
        int workCount = AnvilPenaltyManager.estimateWorkCount(cost);
        int nextCost = AnvilPenaltyManager.nextRepairCost(cost);

        String capNote;
        if (!mgr.isRemoveTooExpensiveCap()) {
            capNote = cost >= 40 ? "&c已超過原版 40 級上限" : "&7原版上限 40 級";
        } else if (mgr.getCapActualCost() > 0) {
            capNote = "&a本服花費上限封頂 " + mgr.getCapActualCost() + " 級（不顯示太貴了）";
        } else {
            capNote = "&a本服已解除 40 級上限（最高 " + mgr.getMaxRepairCost() + " 級）";
        }

        player.sendMessage(BaseMenu.colorizeItemText("&8&m────────────────────────────"));
        player.sendMessage(BaseMenu.colorizeItemText("&6&l鐵砧懲罰查詢 &7(" + itemName + ")"));
        player.sendMessage(BaseMenu.colorizeItemText("&7目前懲罰等級：&e&l" + cost + " 級 &8（推算已鐵砧操作 " + workCount + " 次）"));
        player.sendMessage(BaseMenu.colorizeItemText("&7下次操作後懲罰：&f" + nextCost + " 級"));
        player.sendMessage(BaseMenu.colorizeItemText("&7伺服器鐵砧規則：" + capNote));
        player.sendMessage(BaseMenu.colorizeItemText("&8&m────────────────────────────"));
        return true;
    }
}
