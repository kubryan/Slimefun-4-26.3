package com.kubryan.sfutilitybridge.durability;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import io.github.thebusybiscuit.slimefun4.api.items.SlimefunItem;
import io.github.thebusybiscuit.slimefun4.implementation.items.armor.SlimefunArmorPiece;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.persistence.PersistentDataType;

import java.util.Set;

public class HeadEquipGuardManager implements Listener {

    private static final Set<Material> HEAD_EQUIP_MATERIALS = Set.of(
            Material.PLAYER_HEAD,
            Material.SKELETON_SKULL,
            Material.WITHER_SKELETON_SKULL,
            Material.ZOMBIE_HEAD,
            Material.CREEPER_HEAD,
            Material.DRAGON_HEAD,
            Material.PIGLIN_HEAD,
            Material.CARVED_PUMPKIN
    );

    private final SFUtilityBridge plugin;
    private final NamespacedKey guardEnabledKey;

    public HeadEquipGuardManager(SFUtilityBridge plugin) {
        this.plugin = plugin;
        this.guardEnabledKey = new NamespacedKey(plugin, "head_equip_guard_enabled");
    }

    public boolean isFeatureEnabled() {
        return plugin.getConfig().getBoolean("head-equip-guard.enabled", true);
    }

    public boolean isGuardEnabledFor(Player player) {
        if (player == null) {
            return false;
        }
        Byte stored = player.getPersistentDataContainer().get(guardEnabledKey, PersistentDataType.BYTE);
        if (stored == null) {
            return plugin.getConfig().getBoolean("head-equip-guard.default-on", true);
        }
        return stored == 1;
    }

    public boolean toggleGuard(Player player) {
        boolean next = !isGuardEnabledFor(player);
        player.getPersistentDataContainer().set(guardEnabledKey, PersistentDataType.BYTE, (byte) (next ? 1 : 0));
        com.kubryan.sfutilitybridge.preferences.PlayerPreferencesManager.notifyIfReady(plugin, player);
        return next;
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onInventoryShiftClick(InventoryClickEvent event) {
        if (!isFeatureEnabled()) {
            return;
        }
        if (!(event.getWhoClicked() instanceof Player player) || !isGuardEnabledFor(player)) {
            return;
        }
        if (!event.isShiftClick()) {
            return;
        }
        // 僅在開啟個人背包 (2x2 合成介面) 時處理；開啟箱子或機器時 Shift 點擊原本就會轉移進容器
        if (event.getView().getTopInventory().getType() != InventoryType.CRAFTING) {
            return;
        }
        if (!(event.getClickedInventory() instanceof PlayerInventory inv)) {
            return;
        }
        // 若是從頭盔格 Shift 點擊脫下頭飾，不予攔截
        if (event.getSlotType() == InventoryType.SlotType.ARMOR) {
            return;
        }

        ItemStack clicked = event.getCurrentItem();
        if (clicked == null || clicked.getType().isAir()) {
            return;
        }

        // 頭盔欄已有裝備時，原版不會將頭顱戴上頭，交由原版正常移動即可
        ItemStack helmet = inv.getHelmet();
        if (helmet != null && !helmet.getType().isAir()) {
            return;
        }

        if (!shouldPreventShiftHeadEquip(clicked)) {
            return;
        }

        int slot = event.getSlot();
        if (slot < 0 || slot > 35) {
            return;
        }

        event.setCancelled(true);

        ItemStack moving = clicked.clone();
        ItemStack remaining;
        if (slot <= 8) {
            // 從快捷列 (0~8) 移往主背包 (9~35)
            remaining = moveItemToRange(inv, moving, 9, 35);
        } else {
            // 從主背包 (9~35) 移往快捷列 (0~8)
            remaining = moveItemToRange(inv, moving, 0, 8);
        }

        inv.setItem(slot, remaining);
        player.updateInventory();
    }

    private boolean shouldPreventShiftHeadEquip(ItemStack item) {
        Material type = item.getType();
        if (!HEAD_EQUIP_MATERIALS.contains(type)) {
            return false;
        }

        // 若未來有明確屬於黏液科技護甲件的特殊頭飾，允許正常 Shift 穿戴
        SlimefunItem sfItem = SlimefunItem.getByItem(item);
        return !(sfItem instanceof SlimefunArmorPiece);
    }

    private ItemStack moveItemToRange(PlayerInventory inv, ItemStack moving, int startSlot, int endSlot) {
        // 第一階段：優先合併至相同物品且未滿組的欄位
        for (int i = startSlot; i <= endSlot; i++) {
            ItemStack target = inv.getItem(i);
            if (target == null || target.getType().isAir() || !target.isSimilar(moving)) {
                continue;
            }
            int space = target.getMaxStackSize() - target.getAmount();
            if (space > 0) {
                int toAdd = Math.min(space, moving.getAmount());
                target.setAmount(target.getAmount() + toAdd);
                inv.setItem(i, target);
                moving.setAmount(moving.getAmount() - toAdd);
                if (moving.getAmount() <= 0) {
                    return null;
                }
            }
        }

        // 第二階段：放入第一個空格
        for (int i = startSlot; i <= endSlot; i++) {
            ItemStack target = inv.getItem(i);
            if (target == null || target.getType().isAir()) {
                inv.setItem(i, moving);
                return null;
            }
        }

        return moving;
    }
}