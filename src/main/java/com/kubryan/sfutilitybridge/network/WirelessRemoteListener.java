package com.kubryan.sfutilitybridge.network;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import io.github.thebusybiscuit.slimefun4.api.items.SlimefunItem;
import io.github.thebusybiscuit.slimefun4.implementation.Slimefun;
import io.github.thebusybiscuit.slimefun4.libraries.dough.protection.Interaction;
import me.mrCookieSlime.Slimefun.api.BlockStorage;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Location;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;

public class WirelessRemoteListener implements Listener {

    private final SFUtilityBridge plugin;
    private final NetworkBindingManager bindingManager;
    private final NetworkTerminalMenu terminalMenu;

    public WirelessRemoteListener(
            SFUtilityBridge plugin,
            NetworkBindingManager bindingManager,
            NetworkTerminalMenu terminalMenu
    ) {
        this.plugin = plugin;
        this.bindingManager = bindingManager;
        this.terminalMenu = terminalMenu;
    }

    @EventHandler(priority = EventPriority.LOW)
    public void onRemoteInteract(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) {
            return;
        }
        Action action = event.getAction();
        if (action != Action.RIGHT_CLICK_BLOCK && action != Action.RIGHT_CLICK_AIR) {
            return;
        }
        if (!Bukkit.getPluginManager().isPluginEnabled("Networks")) {
            return;
        }

        ItemStack heldItem = event.getItem();
        if (!NetworksExpansionHook.isNetworkRemote(heldItem)) {
            return;
        }

        Player player = event.getPlayer();
        int range = NetworksExpansionHook.getRemoteRange(heldItem);
        if (range == Integer.MIN_VALUE) {
            return;
        }

        // 情況 A：Shift + 右鍵點擊我們的無線網路收發器 -> 進行綁定
        if (player.isSneaking() && action == Action.RIGHT_CLICK_BLOCK && event.getClickedBlock() != null) {
            Block clicked = event.getClickedBlock();
            SlimefunItem targetSf = BlockStorage.check(clicked.getLocation());
            if (targetSf == null || !NetworkBindingManager.TRANSCEIVER_SF_ID.equals(targetSf.getId())) {
                // 若點擊的是原版 NetworkGrid，交還給 Networks 原生邏輯處理
                return;
            }

            event.setCancelled(true);
            event.setUseItemInHand(Event.Result.DENY);
            event.setUseInteractedBlock(Event.Result.DENY);

            boolean hasPermission = player.hasPermission("slimefun.inventory.bypass")
                    || Slimefun.getProtectionManager().hasPermission(player, clicked, Interaction.INTERACT_BLOCK);
            if (!hasPermission) {
                player.sendMessage(ChatColor.RED + "你沒有權限綁定此領地內的無線網路收發器。");
                return;
            }

            if (!NetworksExpansionHook.hasAdjacentNetwork(clicked.getLocation())) {
                player.sendMessage(ChatColor.YELLOW + "此無線收發器尚未貼近任何 Networks 節點，請先連接網路後再綁定。");
                return;
            }

            Location transceiverLoc = clicked.getLocation();
            bindingManager.writeTransceiverToRemoteItem(heldItem, transceiverLoc);
            bindingManager.bindPlayerToTransceiver(player, transceiverLoc, range);

            player.sendMessage(ChatColor.AQUA + "已將網路遠程訪問器綁定至無線收發器 ("
                    + transceiverLoc.getWorld().getName() + " "
                    + transceiverLoc.getBlockX() + ", "
                    + transceiverLoc.getBlockY() + ", "
                    + transceiverLoc.getBlockZ()
                    + ")，有效距離：" + ChatColor.YELLOW + NetworkBindingManager.formatRange(range));
            return;
        }

        // 情況 B：未潛行右鍵持有已綁定無線收發器的遠程訪問器 -> 遠端開啟便捷終端
        if (!player.isSneaking()) {
            Location boundLoc = bindingManager.readTransceiverFromRemoteItem(heldItem);
            if (boundLoc == null) {
                // 未綁定收發器（可能綁定的是原版 Grid 或全新訪問器），交給 Networks 原生處理
                return;
            }

            event.setCancelled(true);
            event.setUseItemInHand(Event.Result.DENY);
            event.setUseInteractedBlock(Event.Result.DENY);

            bindingManager.bindPlayerToTransceiver(player, boundLoc, range);
            NetworkBindingManager.AccessCheckResult check = bindingManager.validatePlayerAccess(player);
            if (!check.allowed()) {
                player.sendMessage(ChatColor.RED + check.errorMessage());
                return;
            }

            terminalMenu.open(player);
        }
    }
}