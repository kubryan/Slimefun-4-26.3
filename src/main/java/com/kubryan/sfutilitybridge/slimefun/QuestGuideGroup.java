package com.kubryan.sfutilitybridge.slimefun;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.gui.QuestMenu;
import com.kubryan.sfutilitybridge.input.InputValidator;
import io.github.thebusybiscuit.slimefun4.api.items.groups.FlexItemGroup;
import io.github.thebusybiscuit.slimefun4.api.player.PlayerProfile;
import io.github.thebusybiscuit.slimefun4.core.guide.SlimefunGuideMode;
import org.bukkit.Bukkit;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

public class QuestGuideGroup extends FlexItemGroup {

    private final SFUtilityBridge plugin;

    public QuestGuideGroup(SFUtilityBridge plugin, NamespacedKey key, ItemStack item, int tier) {
        super(key, item, tier);
        this.plugin = plugin;
    }

    @Override
    public boolean isVisible(Player player, PlayerProfile profile, SlimefunGuideMode layout) {
        return plugin.getQuestManager() != null && plugin.getQuestManager().isFeatureEnabled();
    }

    @Override
    public void open(Player player, PlayerProfile profile, SlimefunGuideMode layout) {
        if (player == null || !player.isOnline()) {
            return;
        }
        player.playSound(player.getLocation(), Sound.ITEM_BOOK_PAGE_TURN, 1.0f, 1.05f);
        long delay = InputValidator.isBedrockPlayer(player) ? 2L : 1L;
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (player.isOnline()) {
                new QuestMenu(plugin, player).open();
            }
        }, delay);
    }
}