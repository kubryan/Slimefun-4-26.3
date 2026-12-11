package com.kubryan.sfutilitybridge.network;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import io.github.thebusybiscuit.slimefun4.api.events.PlayerRightClickEvent;
import io.github.thebusybiscuit.slimefun4.api.items.ItemGroup;
import io.github.thebusybiscuit.slimefun4.api.items.SlimefunItem;
import io.github.thebusybiscuit.slimefun4.api.items.SlimefunItemStack;
import io.github.thebusybiscuit.slimefun4.api.recipes.RecipeType;
import io.github.thebusybiscuit.slimefun4.core.handlers.BlockUseHandler;
import io.github.thebusybiscuit.slimefun4.implementation.Slimefun;
import io.github.thebusybiscuit.slimefun4.libraries.dough.protection.Interaction;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.Optional;

public class WirelessTransceiverItem extends SlimefunItem {

    private final SFUtilityBridge plugin;
    private final NetworkBindingManager bindingManager;
    private final NetworkTerminalMenu terminalMenu;

    public WirelessTransceiverItem(
            SFUtilityBridge plugin,
            ItemGroup itemGroup,
            RecipeType recipeType,
            ItemStack[] recipe,
            NetworkBindingManager bindingManager,
            NetworkTerminalMenu terminalMenu
    ) {
        super(itemGroup, buildItemStack(), recipeType, recipe);
        this.plugin = plugin;
        this.bindingManager = bindingManager;
        this.terminalMenu = terminalMenu;

        addItemHandler((BlockUseHandler) this::onBlockUse);
    }

    public static SlimefunItemStack buildItemStack() {
        return new SlimefunItemStack(
                NetworkBindingManager.TRANSCEIVER_SF_ID,
                Material.CONDUIT,
                "&b&l無線網路收發器",
                "",
                "&7放置於任意 &eNetworks &7節點（網橋/控制器/網格）相鄰一格",
                "&7即可將網路訊號橋接至遠程訪問器與便捷終端",
                "",
                "&e▸ 手持網路遠程訪問器 Shift+右鍵：&f綁定並繼承存取距離",
                "&e▸ 直接右鍵：&f就近開啟網路便捷終端"
        );
    }

    private void onBlockUse(PlayerRightClickEvent event) {
        event.cancel();
        Player player = event.getPlayer();
        Optional<Block> clicked = event.getClickedBlock();
        if (clicked.isEmpty()) {
            return;
        }
        if (!Bukkit.getPluginManager().isPluginEnabled("Networks")) {
            player.sendMessage(ChatColor.RED + "伺服器尚未啟用 Networks 插件。");
            return;
        }

        Block block = clicked.get();
        boolean hasPermission = player.hasPermission("slimefun.inventory.bypass")
                || Slimefun.getProtectionManager().hasPermission(player, block, Interaction.INTERACT_BLOCK);
        if (!hasPermission) {
            player.sendMessage(ChatColor.RED + "你沒有權限操作此領地內的無線網路收發器。");
            return;
        }

        if (!NetworksExpansionHook.hasAdjacentNetwork(block.getLocation())) {
            player.sendMessage(ChatColor.YELLOW + "未偵測到相鄰的 Networks 節點，請將收發器緊貼網橋、控制器或網格放置。");
            return;
        }

        // 若玩家尚未綁定過遠程訪問器，就近直接右鍵時給予 32 格臨時近距離存取
        NetworkBindingManager.BoundTarget existing = bindingManager.getPlayerBinding(player.getUniqueId());
        int effectiveRange = (existing != null
                && existing.worldName().equals(block.getWorld().getName())
                && existing.x() == block.getX()
                && existing.y() == block.getY()
                && existing.z() == block.getZ())
                ? existing.remoteRange()
                : 32;

        bindingManager.bindPlayerToTransceiver(player, block.getLocation(), effectiveRange);
        terminalMenu.open(player);
    }
}