package com.kubryan.sfutilitybridge.slimefun;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.command.MainCommand;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import com.kubryan.sfutilitybridge.gui.MainMenu;
import io.github.thebusybiscuit.slimefun4.api.items.groups.FlexItemGroup;
import io.github.thebusybiscuit.slimefun4.api.player.PlayerProfile;
import io.github.thebusybiscuit.slimefun4.core.guide.SlimefunGuideMode;
import org.bukkit.Bukkit;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.NotNull;

public class BridgeGuideGroup extends FlexItemGroup {

    private final SFUtilityBridge plugin;

    public BridgeGuideGroup(SFUtilityBridge plugin, NamespacedKey key, ItemStack item, int tier) {
        super(key, item, tier);
        this.plugin = plugin;
    }

    @Override
    public boolean isVisible(@NotNull Player player, @NotNull PlayerProfile profile, @NotNull SlimefunGuideMode layout) {
        return plugin.getConfig().getBoolean("slimefun.guide-group.enabled", true)
                && player.hasPermission(MainCommand.PERMISSION_USE);
    }

    @Override
    public void open(@NotNull Player player, @NotNull PlayerProfile profile, @NotNull SlimefunGuideMode layout) {
        if (!plugin.getConfig().getBoolean("slimefun.guide-group.enabled", true)) {
            BaseMenu.sendConfigMessage(
                    plugin,
                    player,
                    "messages.terminal-disabled",
                    "&e實用橋接終端目前已停用。"
            );
            return;
        }

        if (!player.hasPermission(MainCommand.PERMISSION_USE)) {
            BaseMenu.sendConfigMessage(
                    plugin,
                    player,
                    "messages.no-permission",
                    "&c你沒有使用此功能的權限。"
            );
            return;
        }

        // 延後 1 Tick 開啟主選單，避開 Slimefun 指南點擊事件重入
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (player.isOnline()) {
                new MainMenu(plugin, player).open();
            }
        });
    }
}