package com.kubryan.sfutilitybridge.beehive;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import com.kubryan.sfutilitybridge.land.Claim;
import com.kubryan.sfutilitybridge.land.ClaimManager;
import com.kubryan.sfutilitybridge.land.LandFlag;
import me.mrCookieSlime.Slimefun.api.BlockStorage;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.block.Beehive;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockDropItemEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.List;

/**
 * 蜂箱資訊系統：
 * <ul>
 *     <li>蹲下 + 右鍵蜂箱／蜂窩（空手或手持非方塊、非剪刀、非玻璃瓶）開啟 27 格內部資訊介面</li>
 *     <li>絲綢之觸挖掘蜂箱／蜂窩時，自動在掉落物 Lore 顯示蜜蜂數量與蜂蜜等級，方便背包管理</li>
 * </ul>
 */
public final class BeehiveInfoManager implements Listener {

    private final SFUtilityBridge plugin;

    private boolean enabled;
    private boolean silkTouchLore;
    private boolean requireLandPermission;

    public BeehiveInfoManager(SFUtilityBridge plugin) {
        this.plugin = plugin;
        reload();
    }

    public void reload() {
        this.enabled = plugin.getConfig().getBoolean("beehive-info.enabled", true);
        this.silkTouchLore = plugin.getConfig().getBoolean("beehive-info.silk-touch-lore", true);
        this.requireLandPermission = plugin.getConfig().getBoolean("beehive-info.require-land-permission", false);
    }

    public boolean isFeatureEnabled() {
        return enabled;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onInteractBeehive(PlayerInteractEvent event) {
        if (!enabled || event.getHand() != EquipmentSlot.HAND) {
            return;
        }
        if (event.getAction() != Action.RIGHT_CLICK_BLOCK) {
            return;
        }
        Player player = event.getPlayer();
        if (!player.isSneaking()) {
            return;
        }
        Block block = event.getClickedBlock();
        if (block == null) {
            return;
        }
        Material type = block.getType();
        if (type != Material.BEEHIVE && type != Material.BEE_NEST) {
            return;
        }

        // 防誤觸：若手持方塊（準備貼漏斗／放方塊）、剪刀或玻璃瓶（準備採蜜），讓位給原版操作
        ItemStack handItem = event.getItem();
        if (handItem != null && !handItem.getType().isAir()) {
            Material handType = handItem.getType();
            if (handType.isBlock() || handType == Material.SHEARS || handType == Material.GLASS_BOTTLE) {
                return;
            }
        }

        // 排除 Slimefun 方塊與靈魂出竅狀態
        try {
            if (BlockStorage.hasBlockInfo(block)) {
                return;
            }
        } catch (Throwable ignored) {
        }
        if (plugin.getSoulProjectionManager() != null && plugin.getSoulProjectionManager().isProjecting(player)) {
            return;
        }

        if (requireLandPermission) {
            ClaimManager cm = plugin.getClaimManager();
            if (cm != null && cm.settings().isEnabled()) {
                Claim claim = cm.getClaimAt(block.getLocation());
                if (claim != null && !cm.flagResolver().isAllowed(player, claim, LandFlag.USE)) {
                    event.setCancelled(true);
                    BaseMenu.sendConfigMessage(plugin, player, "messages.beehive-no-land-permission",
                            "&c你在此領地沒有權限檢視此蜂箱資訊。");
                    return;
                }
            }
        }

        if (!(block.getState() instanceof Beehive)
                || !(block.getBlockData() instanceof org.bukkit.block.data.type.Beehive)) {
            return;
        }

        event.setCancelled(true);
        player.playSound(block.getLocation(), Sound.BLOCK_BEEHIVE_WORK, 0.7f, 1.15f);
        new BeehiveInfoMenu(plugin, player, block).open();
    }

    /**
     * 絲綢之觸挖掘蜂箱／蜂窩時，自動把蜜蜂數與蜂蜜等級寫進掉落物 Lore，方便在背包一眼辨識。
     */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBeehiveDrop(BlockDropItemEvent event) {
        if (!enabled || !silkTouchLore) {
            return;
        }
        BlockState state = event.getBlockState();
        if (!(state instanceof Beehive beehive)) {
            return;
        }
        if (!(state.getBlockData() instanceof org.bukkit.block.data.type.Beehive hiveData)) {
            return;
        }

        int bees = beehive.getEntityCount();
        int maxBees = Math.max(1, beehive.getMaxEntities());
        int honey = hiveData.getHoneyLevel();
        int maxHoney = Math.max(1, hiveData.getMaximumHoneyLevel());

        for (Item dropped : event.getItems()) {
            ItemStack stack = dropped.getItemStack();
            Material mat = stack.getType();
            if (mat != Material.BEEHIVE && mat != Material.BEE_NEST) {
                continue;
            }
            ItemMeta meta = stack.getItemMeta();
            if (meta == null) {
                continue;
            }
            List<Component> lore = meta.lore() != null ? new ArrayList<>(meta.lore()) : new ArrayList<>();
            lore.removeIf(line -> {
                String plain = PlainTextComponentSerializer.plainText().serialize(line);
                return plain.contains("箱內蜜蜂：") || plain.contains("蜂蜜等級：");
            });
            lore.add(BaseMenu.colorizeItemText("&7箱內蜜蜂：&e" + bees + " &7/ &f" + maxBees + " 隻"));
            lore.add(BaseMenu.colorizeItemText("&7蜂蜜等級：&6" + honey + " &7/ &f" + maxHoney));
            meta.lore(lore);
            stack.setItemMeta(meta);
            dropped.setItemStack(stack);
        }
    }
}
