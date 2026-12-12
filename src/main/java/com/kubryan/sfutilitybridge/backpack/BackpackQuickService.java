package com.kubryan.sfutilitybridge.backpack;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.bedrock.BedrockFormManager;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import com.kubryan.sfutilitybridge.planner.MaterialKey;
import io.github.thebusybiscuit.slimefun4.api.items.SlimefunItem;
import io.github.thebusybiscuit.slimefun4.implementation.Slimefun;
import io.github.thebusybiscuit.slimefun4.implementation.items.backpacks.SlimefunBackpack;
import org.bukkit.Bukkit;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;

import java.util.ArrayList;
import java.util.List;

/**
 * 黏液科技背包快速開啟服務：
 * - 掃描玩家主背包、快捷欄與副手中的所有 {@link SlimefunBackpack}（小型背包～金光閃閃背包等全系列皆支援）。
 * - 僅有 1 個背包時直接開啟；有 2 個以上時開啟選擇介面（Java GUI / 基岩版原生表單）。
 * - 透過 Slimefun 原生 {@code BackpackListener#openBackpack} 直接開啟真實物品，確保與原生存檔完全相容。
 */
public final class BackpackQuickService {

    public static final int OFFHAND_SLOT = 40;

    public record FoundBackpack(
            int slot,
            ItemStack previewItem,
            SlimefunBackpack backpack,
            String displayName,
            int size,
            String slotLabel
    ) {}

    private BackpackQuickService() {
    }

    public static List<FoundBackpack> findBackpacks(Player player) {
        List<FoundBackpack> found = new ArrayList<>();
        if (player == null || !Bukkit.getPluginManager().isPluginEnabled("Slimefun")) {
            return found;
        }
        PlayerInventory inv = player.getInventory();
        for (int slot = 0; slot < 36; slot++) {
            ItemStack item = inv.getItem(slot);
            FoundBackpack entry = inspectSlot(slot, item);
            if (entry != null) {
                found.add(entry);
            }
        }
        FoundBackpack offhand = inspectSlot(OFFHAND_SLOT, inv.getItemInOffHand());
        if (offhand != null) {
            found.add(offhand);
        }
        return found;
    }

    private static FoundBackpack inspectSlot(int slot, ItemStack item) {
        if (item == null || item.getType().isAir()) {
            return null;
        }
        try {
            SlimefunItem sf = SlimefunItem.getByItem(item);
            if (sf instanceof SlimefunBackpack bp && !bp.isDisabled()) {
                String name = MaterialKey.plainDisplayNameOf(item);
                if (name.isEmpty()) {
                    name = MaterialKey.stripColors(bp.getItemName());
                }
                String label = (slot == OFFHAND_SLOT)
                        ? "副手"
                        : (slot < 9 ? "快捷欄 #" + (slot + 1) : "主背包 #" + (slot - 8));
                return new FoundBackpack(slot, item.clone(), bp, name, bp.getSize(), label);
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    /**
     * 智慧快速開啟：0 個提示、1 個直接開啟、多個開啟背包管理介面。
     */
    public static void quickOpen(SFUtilityBridge plugin, Player player) {
        if (player == null || !player.isOnline()) {
            return;
        }
        if (plugin.getSoulProjectionManager() != null && plugin.getSoulProjectionManager().isProjecting(player)) {
            BaseMenu.sendConfigMessage(plugin, player, "messages.soul-action-blocked",
                    "&c靈魂出竅期間無法開啟黏液背包。");
            return;
        }

        List<FoundBackpack> found = findBackpacks(player);
        if (found.isEmpty()) {
            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.7f, 1.0f);
            BaseMenu.sendConfigMessage(plugin, player, "messages.backpack-none-found",
                    "&e你的物品欄中沒有任何黏液科技背包！");
            return;
        }

        if (found.size() == 1) {
            openSpecificSlot(plugin, player, found.get(0).slot());
            return;
        }

        BedrockFormManager bedrock = plugin.getBedrockFormManager();
        if (bedrock != null && bedrock.isAvailableFor(player) && bedrock.openBackpackQuickForm(player, found)) {
            return;
        }
        new BackpackQuickMenu(plugin, player, found).open();
    }

    /**
     * 安全開啟玩家指定槽位的真實 Slimefun 背包（重新檢查槽位防止切換或掉包）。
     */
    public static void openSpecificSlot(SFUtilityBridge plugin, Player player, int slot) {
        if (player == null || !player.isOnline()) {
            return;
        }
        player.closeInventory();
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (!player.isOnline()) {
                return;
            }
            PlayerInventory inv = player.getInventory();
            ItemStack liveItem = (slot == OFFHAND_SLOT) ? inv.getItemInOffHand() : inv.getItem(slot);
            if (liveItem == null || liveItem.getType().isAir()) {
                BaseMenu.sendConfigMessage(plugin, player, "messages.backpack-moved",
                        "&e該黏液背包位置已變動，請重新開啟快速背包選單。");
                return;
            }
            SlimefunItem sf = SlimefunItem.getByItem(liveItem);
            if (!(sf instanceof SlimefunBackpack bp) || bp.isDisabled()) {
                BaseMenu.sendConfigMessage(plugin, player, "messages.backpack-moved",
                        "&e該槽位已不是黏液科技背包，請重新開啟快速背包選單。");
                return;
            }
            if (!bp.canUse(player, true)) {
                return;
            }
            Slimefun.getBackpackListener().openBackpack(player, liveItem, bp);
        });
    }
}
