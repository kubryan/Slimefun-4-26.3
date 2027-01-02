package com.kubryan.sfutilitybridge.bedrock;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.gui.MainMenu;
import com.kubryan.sfutilitybridge.slotlock.SlotLockLogic;
import com.kubryan.sfutilitybridge.slotlock.SlotLockManager;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 基岩版快捷欄／副手防誤丟鎖定原生表單（Cumulus SimpleForm）：
 * 單點即可即時切換 1~9 快捷欄與副手的鎖定狀態並立即重新開啟表單。
 */
final class BedrockSlotLockForms {

    private final BedrockFormSupport support;
    private final BedrockFormManager manager;
    private final SFUtilityBridge plugin;

    BedrockSlotLockForms(SFUtilityBridge plugin, BedrockFormSupport support, BedrockFormManager manager) {
        this.plugin = plugin;
        this.support = support;
        this.manager = manager;
    }

    boolean openSlotLockForm(Player player) {
        SlotLockManager lockManager = plugin.getSlotLockManager();
        if (lockManager == null || !lockManager.isFeatureEnabled() || !support.isAvailableFor(player)) {
            return false;
        }

        int mask = lockManager.getMask(player);
        int lockedCount = SlotLockLogic.countLocked(mask);

        String content = "§6§l■ 快捷欄防誤丟鎖定 §7(" + lockedCount + " / 10)\n"
                + "§7• 自身背包內允許整理換位，僅阻擋丟棄\n"
                + "§7• 開啟箱子／機器／交易時嚴格鎖死，防誤塞\n"
                + "§8點擊下方任一格位即可即時切換鎖定：";

        List<String> buttons = new ArrayList<>(12);
        List<Runnable> actions = new ArrayList<>(12);

        for (int i = 0; i < SlotLockLogic.HOTBAR_SLOTS; i++) {
            final int bit = i;
            boolean locked = SlotLockLogic.isBitLocked(mask, bit);
            String itemDesc = describeItem(player.getInventory().getItem(bit));
            String prefix = locked ? "§a§l[已鎖定] " : "§7[未鎖定] ";
            buttons.add(prefix + "§f快捷欄 #" + (bit + 1) + "§r\n§8" + itemDesc);
            actions.add(() -> {
                boolean next = lockManager.toggleBit(player, bit);
                support.playToggleSound(player, next);
                openSlotLockForm(player);
            });
        }

        boolean offhandLocked = SlotLockLogic.isBitLocked(mask, SlotLockLogic.OFFHAND_BIT);
        String offhandDesc = describeItem(player.getInventory().getItemInOffHand());
        buttons.add((offhandLocked ? "§a§l[已鎖定] " : "§7[未鎖定] ") + "§f副手 (F)§r\n§8" + offhandDesc);
        actions.add(() -> {
            boolean next = lockManager.toggleBit(player, SlotLockLogic.OFFHAND_BIT);
            support.playToggleSound(player, next);
            openSlotLockForm(player);
        });

        if (lockedCount > 0) {
            buttons.add("§c§l全部解鎖 §7(" + lockedCount + " 格)§r\n§8一鍵清除所有格位鎖定");
            actions.add(() -> {
                lockManager.clearAll(player);
                support.playToggleSound(player, false);
                openSlotLockForm(player);
            });
        }

        buttons.add("§7« 返回個人設定");
        actions.add(() -> {
            support.playClickSound(player);
            manager.openCategoryForm(player, MainMenu.Category.SETTINGS);
        });

        return support.sendSimpleForm(
                player,
                "§8§lSFU 終端 §7| §6§l快捷欄防誤丟鎖定",
                content,
                buttons,
                idx -> {
                    if (idx >= 0 && idx < actions.size()) {
                        actions.get(idx).run();
                    }
                },
                null
        );
    }

    private static String describeItem(ItemStack item) {
        if (item == null || item.getType() == Material.AIR || item.getAmount() <= 0) {
            return "空格";
        }
        ItemMeta meta = item.getItemMeta();
        if (meta != null && meta.hasDisplayName() && meta.displayName() != null) {
            String plain = PlainTextComponentSerializer.plainText().serialize(meta.displayName());
            if (!plain.isBlank()) {
                return BedrockFormSupport.toBedrockSafeText(plain)
                        + (item.getAmount() > 1 ? " ×" + item.getAmount() : "");
            }
        }
        String matName = item.getType().name().toLowerCase(Locale.ROOT).replace('_', ' ');
        return matName + (item.getAmount() > 1 ? " ×" + item.getAmount() : "");
    }
}
