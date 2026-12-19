package com.kubryan.sfutilitybridge.restock;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import io.github.thebusybiscuit.slimefun4.api.items.SlimefunItem;
import io.github.thebusybiscuit.slimefun4.implementation.items.backpacks.SlimefunBackpack;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerItemBreakEvent;
import org.bukkit.event.player.PlayerItemConsumeEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.persistence.PersistentDataType;

public class AutoRestockManager implements Listener {

    private final SFUtilityBridge plugin;
    private final NamespacedKey toggleKey;

    private boolean featureEnabled;
    private boolean defaultEnabled;

    public AutoRestockManager(SFUtilityBridge plugin) {
        this.plugin = plugin;
        this.toggleKey = new NamespacedKey(plugin, "auto_restock_enabled");
        reload();
    }

    public void reload() {
        this.featureEnabled = plugin.getConfig().getBoolean("auto-restock.enabled", true);
        this.defaultEnabled = plugin.getConfig().getBoolean("auto-restock.default-enabled", true);
    }

    public boolean isFeatureEnabled() {
        return featureEnabled;
    }

    public boolean isRestockEnabledFor(Player player) {
        if (!featureEnabled || player == null) {
            return false;
        }
        Byte stored = player.getPersistentDataContainer().get(toggleKey, PersistentDataType.BYTE);
        if (stored == null) {
            return defaultEnabled;
        }
        return stored == (byte) 1;
    }

    public boolean toggleRestock(Player player) {
        boolean next = !isRestockEnabledFor(player);
        player.getPersistentDataContainer().set(toggleKey, PersistentDataType.BYTE, next ? (byte) 1 : (byte) 0);
        return next;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBlockPlace(BlockPlaceEvent event) {
        Player player = event.getPlayer();
        if (player.getGameMode() == GameMode.CREATIVE || !isRestockEnabledFor(player)) {
            return;
        }
        if (plugin.getAffixManager() != null
                && plugin.getAffixManager().getLockedSlots().hasActiveLock(player.getUniqueId())) {
            return;
        }

        ItemStack placedItem = event.getItemInHand();
        if (placedItem.getType().isAir() || placedItem.getAmount() > 1) {
            return;
        }

        SlimefunItem sfItem = SlimefunItem.getByItem(placedItem);
        if (sfItem instanceof SlimefunBackpack) {
            return;
        }

        EquipmentSlot hand = event.getHand();
        ItemStack template = placedItem.clone();
        template.setAmount(1);

        Bukkit.getScheduler().runTask(plugin, () -> {
            if (!player.isOnline()) {
                return;
            }
            PlayerInventory inv = player.getInventory();
            ItemStack currentHand = (hand == EquipmentSlot.OFF_HAND)
                    ? inv.getItemInOffHand()
                    : inv.getItemInMainHand();
            if (!currentHand.getType().isAir()) {
                return;
            }

            // 僅從主背包（9~35 格）抽取補充，不打亂快捷欄其他格位
            for (int slot = 9; slot < 36; slot++) {
                ItemStack candidate = inv.getItem(slot);
                if (candidate != null && !candidate.getType().isAir() && candidate.isSimilar(template)) {
                    ItemStack toEquip = candidate.clone();
                    inv.setItem(slot, null);
                    if (hand == EquipmentSlot.OFF_HAND) {
                        inv.setItemInOffHand(toEquip);
                    } else {
                        inv.setItemInMainHand(toEquip);
                    }
                    player.playSound(player.getLocation(), Sound.ENTITY_ITEM_PICKUP, 0.35f, 1.4f);
                    break;
                }
            }
        });
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onItemBreak(PlayerItemBreakEvent event) {
        Player player = event.getPlayer();
        if (player.getGameMode() == GameMode.CREATIVE || !isRestockEnabledFor(player)) {
            return;
        }
        if (plugin.getAffixManager() != null
                && plugin.getAffixManager().getLockedSlots().hasActiveLock(player.getUniqueId())) {
            return;
        }

        String toolSuffix = resolveToolCategory(event.getBrokenItem().getType());
        if (toolSuffix == null) {
            return;
        }

        Bukkit.getScheduler().runTask(plugin, () -> {
            if (!player.isOnline()) {
                return;
            }
            PlayerInventory inv = player.getInventory();
            if (!inv.getItemInMainHand().getType().isAir()) {
                return;
            }

            for (int slot = 9; slot < 36; slot++) {
                ItemStack candidate = inv.getItem(slot);
                if (candidate == null || !toolSuffix.equals(resolveToolCategory(candidate.getType()))) {
                    continue;
                }
                // 排除領地圈選工具、Slimefun 特殊工具，以及只剩 1 耐久的受保護工具
                if (plugin.getSelectionManager() != null && plugin.getSelectionManager().isSelectionTool(candidate)) {
                    continue;
                }
                if (Bukkit.getPluginManager().isPluginEnabled("Slimefun")
                        && io.github.thebusybiscuit.slimefun4.api.items.SlimefunItem.getByItem(candidate) != null) {
                    continue;
                }
                if (plugin.getDurabilityGuardManager() != null
                        && plugin.getDurabilityGuardManager().isFeatureEnabled()
                        && plugin.getDurabilityGuardManager().isGuardEnabledFor(player)
                        && candidate.getItemMeta() instanceof org.bukkit.inventory.meta.Damageable dmg
                        && !dmg.isUnbreakable()) {
                    int maxDur = dmg.hasMaxDamage() ? dmg.getMaxDamage() : candidate.getType().getMaxDurability();
                    if (maxDur > 0 && (maxDur - dmg.getDamage()) <= 1) {
                        continue;
                    }
                }
                ItemStack replacement = candidate.clone();
                inv.setItem(slot, null);
                inv.setItemInMainHand(replacement);
                player.playSound(player.getLocation(), Sound.ITEM_ARMOR_EQUIP_IRON, 0.5f, 1.3f);
                player.sendActionBar(Component.text("🔄 已自動從背包補上同類備用工具", NamedTextColor.GREEN));
                break;
            }
        });
    }

    private boolean hasRestockBracelet(Player player) {
        return plugin.getAccessoryManager() != null
                && plugin.getAccessoryManager().getEffectEngine().hasActiveBracelet(
                player,
                com.kubryan.sfutilitybridge.accessory.AccessoryType.RESTOCK_AMP_BRACELET
        );
    }

    private void scheduleSimilarRestock(Player player, EquipmentSlot hand, ItemStack template) {
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (!player.isOnline()) {
                return;
            }
            PlayerInventory inv = player.getInventory();
            ItemStack currentHand = (hand == EquipmentSlot.OFF_HAND)
                    ? inv.getItemInOffHand()
                    : inv.getItemInMainHand();
            if (!currentHand.getType().isAir()) {
                return;
            }
            for (int slot = 9; slot < 36; slot++) {
                ItemStack candidate = inv.getItem(slot);
                if (candidate != null && !candidate.getType().isAir() && candidate.isSimilar(template)) {
                    ItemStack toEquip = candidate.clone();
                    inv.setItem(slot, null);
                    if (hand == EquipmentSlot.OFF_HAND) {
                        inv.setItemInOffHand(toEquip);
                    } else {
                        inv.setItemInMainHand(toEquip);
                    }
                    player.playSound(player.getLocation(), Sound.ENTITY_ITEM_PICKUP, 0.35f, 1.4f);
                    break;
                }
            }
        });
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onFoodConsume(PlayerItemConsumeEvent event) {
        Player player = event.getPlayer();
        if (player.getGameMode() == GameMode.CREATIVE || !isRestockEnabledFor(player) || !hasRestockBracelet(player)) {
            return;
        }
        ItemStack item = event.getItem();
        if (item.getType().isAir() || item.getAmount() > 1 || item.getType() == Material.MILK_BUCKET) {
            return;
        }
        if (plugin.getAffixManager() != null
                && plugin.getAffixManager().getLockedSlots().hasActiveLock(player.getUniqueId())) {
            return;
        }
        ItemStack template = item.clone();
        template.setAmount(1);
        scheduleSimilarRestock(player, event.getHand(), template);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onThrowableUse(PlayerInteractEvent event) {
        if (event.useItemInHand() == org.bukkit.event.Event.Result.DENY) {
            return;
        }
        if (event.getAction() != org.bukkit.event.block.Action.RIGHT_CLICK_AIR
                && event.getAction() != org.bukkit.event.block.Action.RIGHT_CLICK_BLOCK) {
            return;
        }
        Player player = event.getPlayer();
        if (player.getGameMode() == GameMode.CREATIVE || !isRestockEnabledFor(player) || !hasRestockBracelet(player)) {
            return;
        }
        ItemStack item = event.getItem();
        if (item == null || item.getAmount() != 1) {
            return;
        }
        Material mat = item.getType();
        if (mat != Material.ENDER_PEARL && mat != Material.EXPERIENCE_BOTTLE
                && mat != Material.SNOWBALL && mat != Material.EGG
                && mat != Material.FIREWORK_ROCKET && mat != Material.WIND_CHARGE) {
            return;
        }
        if (plugin.getAffixManager() != null
                && plugin.getAffixManager().getLockedSlots().hasActiveLock(player.getUniqueId())) {
            return;
        }
        ItemStack template = item.clone();
        template.setAmount(1);
        scheduleSimilarRestock(player, event.getHand(), template);
    }

    private static String resolveToolCategory(Material mat) {
        String name = mat.name();
        if (name.endsWith("_PICKAXE")) return "_PICKAXE";
        if (name.endsWith("_AXE")) return "_AXE";
        if (name.endsWith("_SHOVEL")) return "_SHOVEL";
        if (name.endsWith("_HOE")) return "_HOE";
        if (name.endsWith("_SWORD")) return "_SWORD";
        return null;
    }
}