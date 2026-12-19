package com.kubryan.sfutilitybridge.dungeon;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.dungeon.DungeonModels.DungeonInstance;
import com.kubryan.sfutilitybridge.dungeon.DungeonModels.DungeonState;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.title.Title;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.block.Block;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockFromToEvent;
import org.bukkit.event.block.BlockPistonExtendEvent;
import org.bukkit.event.block.BlockPistonRetractEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.entity.EntityToggleGlideEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffectType;

import java.time.Duration;

/**
 * 地牢世界保護、假死攔截（徹底避開 {@code TracesDeath} 墓碑）、Boss 傷害上限與互動物件（出口／個人戰利品箱）監聽器。
 */
public final class DungeonProtectionListener implements Listener {

    private final SFUtilityBridge plugin;
    private final DungeonManager manager;

    public DungeonProtectionListener(SFUtilityBridge plugin, DungeonManager manager) {
        this.plugin = plugin;
        this.manager = manager;
    }

    // ==================== 假死攔截（防 TracesDeath 墓碑與實例蒸發） ====================

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onPlayerFatalDamage(EntityDamageEvent event) {
        if (!(event.getEntity() instanceof Player player)) {
            return;
        }
        if (!manager.isDungeonWorld(player.getWorld())) {
            return;
        }
        if (player.getHealth() - event.getFinalDamage() > 0.0) {
            return;
        }
        // 若手上拿有不死圖騰則讓原版圖騰正常觸發
        if (player.getInventory().getItemInMainHand().getType() == Material.TOTEM_OF_UNDYING
                || player.getInventory().getItemInOffHand().getType() == Material.TOTEM_OF_UNDYING) {
            return;
        }

        event.setCancelled(true);
        player.setHealth(Math.min(20.0, player.getMaxHealth()));
        player.setFoodLevel(20);
        player.setSaturation(10.0f);
        player.setFireTicks(0);
        player.setFallDistance(0.0f);
        for (PotionEffectType neg : new PotionEffectType[]{
                PotionEffectType.POISON, PotionEffectType.WITHER, PotionEffectType.SLOWNESS,
                PotionEffectType.WEAKNESS, PotionEffectType.BLINDNESS, PotionEffectType.DARKNESS,
                PotionEffectType.MINING_FATIGUE
        }) {
            player.removePotionEffect(neg);
        }

        DungeonInstance inst = manager.getInstanceOfPlayer(player.getUniqueId());
        if (inst == null) {
            manager.evacuatePlayer(player, "&e[地牢] 你已安全離開地牢（保留裝備）。");
            return;
        }

        int left = inst.decrementRevive();
        if (left < 0) {
            player.showTitle(Title.title(
                    BaseMenu.colorizeItemText("&c&l挑戰失敗"),
                    BaseMenu.colorizeItemText("&7復活次數已耗盡（裝備已完整保留）"),
                    Title.Times.times(Duration.ZERO, Duration.ofMillis(2200), Duration.ofMillis(400))
            ));
            manager.finishInstance(inst, DungeonState.FAILED, "&c[地牢] 復活次數已耗盡，已安全送回主世界（裝備無損）。");
            return;
        }

        Location spawn = inst.getEntranceSpawn();
        if (spawn != null) {
            manager.getTeleportGuard().authorizeTeleport(player.getUniqueId());
            player.teleport(spawn);
        }
        player.playSound(player.getLocation(), Sound.ITEM_TOTEM_USE, 0.7f, 0.9f);
        player.showTitle(Title.title(
                Component.empty(),
                BaseMenu.colorizeItemText("&e你在地牢中倒下了（保留裝備）｜剩餘復活：&c" + left),
                Title.Times.times(Duration.ZERO, Duration.ofMillis(2200), Duration.ofMillis(400))
        ));
    }

    // ==================== Boss 單次傷害上限護欄 ====================

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBossDamaged(EntityDamageByEntityEvent event) {
        if (!(event.getEntity() instanceof LivingEntity victim)) {
            return;
        }
        if (!manager.isDungeonWorld(victim.getWorld())) {
            return;
        }
        String bossId = victim.getPersistentDataContainer().get(manager.getBossPdcKey(), PersistentDataType.STRING);
        if (bossId == null) {
            return;
        }
        String instId = victim.getPersistentDataContainer().get(manager.getInstancePdcKey(), PersistentDataType.STRING);
        double maxHp = victim.getMaxHealth();
        DungeonModels.BossDef def = manager.getConfig().getBoss(bossId);
        double capPct = def != null ? def.damageCapPercent() : 0.09;
        double capped = DungeonModels.applyBossDamageCap(event.getDamage(), maxHp, capPct);
        if (capped < event.getDamage()) {
            event.setDamage(capped);
        }
        // 避免誤傷同隊成員或未加入實例之干擾
        if (instId != null && event.getDamager() instanceof Player p) {
            DungeonInstance inst = manager.getInstanceById(instId);
            if (inst != null && !inst.getMembers().contains(p.getUniqueId())
                    && !p.hasPermission(DungeonTeleportGuard.PERMISSION_BYPASS)) {
                event.setCancelled(true);
            }
        }
    }

    // ==================== 怪物與 Boss 擊殺結算 ====================

    @EventHandler(priority = EventPriority.MONITOR)
    public void onEntityDeath(EntityDeathEvent event) {
        LivingEntity victim = event.getEntity();
        if (!manager.isDungeonWorld(victim.getWorld())) {
            return;
        }
        String instId = victim.getPersistentDataContainer().get(manager.getInstancePdcKey(), PersistentDataType.STRING);
        if (instId == null) {
            return;
        }
        manager.handleMobOrBossDeath(instId, victim);
    }

    // ==================== 出口方塊與個人戰利品箱互動 ====================

    @EventHandler(priority = EventPriority.HIGH)
    public void onInteractBlock(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND || event.getAction() != Action.RIGHT_CLICK_BLOCK) {
            return;
        }
        Block block = event.getClickedBlock();
        if (block == null || !manager.isDungeonWorld(block.getWorld())) {
            return;
        }
        Player player = event.getPlayer();
        DungeonInstance inst = manager.getInstanceOfPlayer(player.getUniqueId());
        if (inst == null) {
            return;
        }
        int x = block.getX(), y = block.getY(), z = block.getZ();
        if (block.getType() == Material.AMETHYST_BLOCK && inst.isExitBlock(x, y, z)) {
            event.setCancelled(true);
            if (inst.getState() == DungeonState.CLEARED) {
                manager.finishInstance(inst, DungeonState.CLEARED, "&a[地牢] 恭喜通關地牢！已為你傳送回安全地點。");
            } else {
                manager.evacuatePlayer(player, "&e[地牢] 你已主動離開地牢（本次不退還入場鑰匙）。");
            }
            return;
        }
        if (block.getType() == Material.CHEST && inst.isLootChestBlock(x, y, z)) {
            event.setCancelled(true);
            manager.openPersonalLootChest(player, inst, x, y, z);
        }
    }

    // ==================== 世界邊界與防破壞鎖定 ====================

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBlockBreak(BlockBreakEvent event) {
        if (manager.isDungeonWorld(event.getBlock().getWorld())
                && !event.getPlayer().hasPermission(DungeonTeleportGuard.PERMISSION_BYPASS)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBlockPlace(BlockPlaceEvent event) {
        if (manager.isDungeonWorld(event.getBlock().getWorld())
                && !event.getPlayer().hasPermission(DungeonTeleportGuard.PERMISSION_BYPASS)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onLiquidFlow(BlockFromToEvent event) {
        if (manager.isDungeonWorld(event.getBlock().getWorld())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onExplode(EntityExplodeEvent event) {
        if (manager.isDungeonWorld(event.getLocation().getWorld())) {
            event.blockList().clear();
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPistonExtend(BlockPistonExtendEvent event) {
        if (manager.isDungeonWorld(event.getBlock().getWorld())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPistonRetract(BlockPistonRetractEvent event) {
        if (manager.isDungeonWorld(event.getBlock().getWorld())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onElytraGlide(EntityToggleGlideEvent event) {
        if (event.isGliding() && manager.isDungeonWorld(event.getEntity().getWorld())) {
            event.setCancelled(true);
            if (event.getEntity() instanceof Player p) {
                p.sendMessage(BaseMenu.colorizeItemText("&e[地牢] 地牢實例內禁止使用鞘翅滑翔。"));
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onNaturalSpawn(CreatureSpawnEvent event) {
        if (!manager.isDungeonWorld(event.getLocation().getWorld())) {
            return;
        }
        CreatureSpawnEvent.SpawnReason r = event.getSpawnReason();
        if (r != CreatureSpawnEvent.SpawnReason.CUSTOM && r != CreatureSpawnEvent.SpawnReason.DEFAULT) {
            event.setCancelled(true);
        }
    }
}
