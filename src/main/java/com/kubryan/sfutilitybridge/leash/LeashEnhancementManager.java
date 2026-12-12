package com.kubryan.sfutilitybridge.leash;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import com.kubryan.sfutilitybridge.land.Claim;
import com.kubryan.sfutilitybridge.land.ClaimManager;
import com.kubryan.sfutilitybridge.land.LandFlag;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Boss;
import org.bukkit.entity.ElderGuardian;
import org.bukkit.entity.Enemy;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Villager;
import org.bukkit.entity.WanderingTrader;
import org.bukkit.entity.Warden;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityUnleashEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;

/**
 * 栓繩優化管理器：
 * <ul>
 *     <li>允許以拴繩牽引村民、流浪商人、熊貓、烏龜等原版無法直接拴住的友善／中立生物（自動排除 Boss 與 NPC）。</li>
 *     <li>玩家傳送（Home / Warp / TPA / 跨世界）時，自動將手中拴著的生物一同安全傳送並保持不斷繩。</li>
 *     <li>跑步拉扯距離過遠觸發斷繩時，於安全距離內自動將生物拉回身邊而不斷繩、不刷拴繩。</li>
 *     <li>整合領地保護（需領地 USE 權限才可拴取或帶入領地，防止偷走他人村民／動物）。</li>
 * </ul>
 */
public final class LeashEnhancementManager implements Listener {

    private final SFUtilityBridge plugin;

    private boolean enabled;
    private boolean allowVillagers;
    private boolean allowHostileMobs;
    private boolean teleportWithPlayer;
    private boolean allowCrossWorldTeleport;
    private int maxTeleportMobs;
    private boolean antiSnapPull;

    public LeashEnhancementManager(SFUtilityBridge plugin) {
        this.plugin = plugin;
        reload();
    }

    public void reload() {
        this.enabled = plugin.getConfig().getBoolean("leash-enhancement.enabled", true);
        this.allowVillagers = plugin.getConfig().getBoolean("leash-enhancement.allow-villagers", true);
        this.allowHostileMobs = plugin.getConfig().getBoolean("leash-enhancement.allow-hostile-mobs", false);
        this.teleportWithPlayer = plugin.getConfig().getBoolean("leash-enhancement.teleport-with-player", true);
        this.allowCrossWorldTeleport = plugin.getConfig().getBoolean("leash-enhancement.allow-cross-world-teleport", true);
        this.maxTeleportMobs = Math.clamp(plugin.getConfig().getInt("leash-enhancement.max-teleport-mobs", 8), 1, 20);
        this.antiSnapPull = plugin.getConfig().getBoolean("leash-enhancement.anti-snap-pull", true);
    }

    public boolean isFeatureEnabled() {
        return enabled;
    }

    /**
     * 讓玩家可以用拴繩拴住村民、流浪商人、熊貓、烏龜等原版拒絕拴繩的生物。
     */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onInteractEntity(PlayerInteractEntityEvent event) {
        if (!enabled || event.getHand() != EquipmentSlot.HAND) {
            return;
        }
        Player player = event.getPlayer();
        ItemStack hand = player.getInventory().getItemInMainHand();
        if (hand.getType() != Material.LEAD) {
            return;
        }
        if (!(event.getRightClicked() instanceof LivingEntity target)) {
            return;
        }
        // 已拴住的生物交由原版處理（避免干擾解繩）
        if (target.isLeashed()) {
            return;
        }
        if (!isCustomLeashEligible(target)) {
            return;
        }

        // 領地權限檢查（防止偷牽別人領地裡的村民／動物）
        if (!hasClaimUsePermission(player, target.getLocation())) {
            event.setCancelled(true);
            BaseMenu.sendConfigMessage(plugin, player, "messages.leash-no-land-permission",
                    "&c你在此領地沒有權限使用拴繩牽走生物。");
            return;
        }

        // 取消原事件（例如右鍵村民不會誤開交易介面），改為直接拴上拴繩
        event.setCancelled(true);
        boolean success = target.setLeashHolder(player);
        if (!success) {
            return;
        }

        if (player.getGameMode() != GameMode.CREATIVE) {
            int nextAmount = hand.getAmount() - 1;
            if (nextAmount <= 0) {
                player.getInventory().setItemInMainHand(null);
            } else {
                hand.setAmount(nextAmount);
                player.getInventory().setItemInMainHand(hand);
            }
        }
        target.getWorld().playSound(target.getLocation(), Sound.ENTITY_ITEM_PICKUP, 0.7f, 1.2f);
    }

    /**
     * 玩家傳送時自動將手中拴著的生物一同傳送至目的地並維持拴繩。
     */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlayerTeleport(PlayerTeleportEvent event) {
        if (!enabled || !teleportWithPlayer) {
            return;
        }
        Location from = event.getFrom();
        Location to = event.getTo();
        if (to == null || from.getWorld() == null || to.getWorld() == null) {
            return;
        }
        // 忽略極短距離微調（例如門檻、坐下或動畫小幅位移）
        if (from.getWorld().equals(to.getWorld()) && from.distanceSquared(to) < 25.0) {
            return;
        }
        boolean crossWorld = !from.getWorld().equals(to.getWorld());
        if (crossWorld && !allowCrossWorldTeleport) {
            return;
        }

        Player player = event.getPlayer();
        if (plugin.getSoulProjectionManager() != null && plugin.getSoulProjectionManager().isProjecting(player)) {
            return;
        }
        if (!hasClaimUsePermission(player, to)) {
            return;
        }

        List<LivingEntity> leashedMobs = new ArrayList<>();
        for (Entity nearby : from.getWorld().getNearbyEntities(from, 18.0, 14.0, 18.0)) {
            if (nearby instanceof LivingEntity mob && mob.isLeashed() && player.equals(mob.getLeashHolder())) {
                if (isSafeToTeleport(mob)) {
                    leashedMobs.add(mob);
                    if (leashedMobs.size() >= maxTeleportMobs) {
                        break;
                    }
                }
            }
        }
        if (leashedMobs.isEmpty()) {
            return;
        }

        Location safeDest = to.clone();
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (!player.isOnline()) {
                return;
            }
            int moved = 0;
            for (LivingEntity mob : leashedMobs) {
                if (!mob.isValid() || mob.isDead()) {
                    continue;
                }
                mob.setLeashHolder(null);
                if (mob.teleport(safeDest)) {
                    mob.setLeashHolder(player);
                    moved++;
                }
            }
            if (moved > 0) {
                int finalMoved = moved;
                BaseMenu.sendConfigMessage(
                        plugin,
                        player,
                        "messages.leash-teleported-mobs",
                        "&a已將你拴著的 &e%count% &a隻生物一併安全傳送至身邊。",
                        s -> s.replace("%count%", String.valueOf(finalMoved))
                );
            }
        }, 2L);
    }

    /**
     * 防止奔跑過快導致拴繩因距離斷裂（在 28 格內自動將生物輕柔拉回身邊且不掉落多餘拴繩）。
     */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onEntityUnleash(EntityUnleashEvent event) {
        if (!enabled || !antiSnapPull) {
            return;
        }
        if (event.getReason() != EntityUnleashEvent.UnleashReason.DISTANCE) {
            return;
        }
        if (!(event.getEntity() instanceof LivingEntity mob) || !mob.isLeashed()) {
            return;
        }
        if (!(mob.getLeashHolder() instanceof Player player) || !player.isOnline()) {
            return;
        }
        if (!mob.getWorld().equals(player.getWorld())) {
            return;
        }
        if (mob.getLocation().distanceSquared(player.getLocation()) > 28.0 * 28.0) {
            return;
        }

        event.setDropLeash(false);
        Location pullTarget = player.getLocation().clone();
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (player.isOnline() && mob.isValid() && !mob.isDead() && mob.getWorld().equals(player.getWorld())) {
                mob.teleport(pullTarget);
                mob.setLeashHolder(player);
            }
        }, 1L);
    }

    private boolean isCustomLeashEligible(LivingEntity target) {
        if (target instanceof Player || target instanceof ArmorStand
                || target instanceof Boss || target instanceof Warden || target instanceof ElderGuardian) {
            return false;
        }
        // 保護 Citizens 等插件建立的 NPC 村民
        if (target.hasMetadata("NPC")) {
            return false;
        }
        if (target instanceof Villager || target instanceof WanderingTrader) {
            return allowVillagers;
        }
        if (target instanceof Enemy) {
            return allowHostileMobs;
        }
        // 其餘原版已原生支援的動物（牛、羊、豬等）交由原版處理；若想讓熊貓、烏龜等也支援則由此接管
        return switch (target.getType()) {
            case PANDA, TURTLE, FOX, AXOLOTL, DOLPHIN, COD, SALMON, PUFFERFISH, TROPICAL_FISH,
                 SQUID, GLOW_SQUID, BAT, OCELOT, PARROT, POLAR_BEAR, RABBIT, TADPOLE -> true;
            default -> false;
        };
    }

    private boolean isSafeToTeleport(LivingEntity mob) {
        return !(mob instanceof Player) && !(mob instanceof Boss) && !mob.hasMetadata("NPC");
    }

    private boolean hasClaimUsePermission(Player player, Location location) {
        ClaimManager cm = plugin.getClaimManager();
        if (cm == null || !cm.settings().isEnabled()) {
            return true;
        }
        Claim claim = cm.getClaimAt(location);
        return claim == null || cm.flagResolver().isAllowed(player, claim, LandFlag.USE);
    }
}
