package com.kubryan.sfutilitybridge.land;

import com.kubryan.sfutilitybridge.gui.BaseMenu;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.Ambient;
import org.bukkit.entity.Animals;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.EnderCrystal;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Hanging;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Monster;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.WaterMob;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.AreaEffectCloudApplyEvent;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.EntityChangeBlockEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.FoodLevelChangeEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.entity.PotionSplashEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerTeleportEvent;

import java.util.Objects;

/**
 * 領地實體傷害、藥水、飢餓死亡、生物生成與玩家移動進出提示監聽器（10 支事件）。
 */
final class LandEntityProtectionListener implements Listener {

    private final LandProtectionSupport support;
    private final ClaimManager claimManager;

    LandEntityProtectionListener(LandProtectionSupport support) {
        this.support = support;
        this.claimManager = support.claimManager;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onEntityDamage(EntityDamageEvent event) {
        if (!claimManager.settings().isEnabled()) {
            return;
        }
        Entity victim = event.getEntity();
        Claim claim = claimManager.getClaimAt(victim.getLocation());
        if (claim == null) {
            return;
        }
        FlagResolver resolver = claimManager.flagResolver();

        // 保護領地內盔甲座、展示框、畫作、玩家與友善動物不受爆炸傷害
        EntityDamageEvent.DamageCause cause = event.getCause();
        if (cause == EntityDamageEvent.DamageCause.ENTITY_EXPLOSION
                || cause == EntityDamageEvent.DamageCause.BLOCK_EXPLOSION) {
            boolean expDenied = !resolver.resolveEnvironmentFlag(claim, LandFlag.EXPLOSION_DAMAGE);
            if (victim instanceof ArmorStand || victim instanceof Hanging) {
                if (expDenied) {
                    event.setCancelled(true);
                    return;
                }
            } else if (victim instanceof Player) {
                if (expDenied || !resolver.resolveEnvironmentFlag(claim, LandFlag.PVP)) {
                    event.setCancelled(true);
                    return;
                }
            } else if (LandProtectionSupport.isFriendlyMob(victim)) {
                if (expDenied || !resolver.resolveEnvironmentFlag(claim, LandFlag.ANIMAL_DAMAGE)) {
                    event.setCancelled(true);
                    return;
                }
            }
        }

        // 玩家摔落傷害與非 PvP 環境傷害保護（保留 /kill 與虛空）
        if (victim instanceof Player && cause != EntityDamageEvent.DamageCause.KILL && cause != EntityDamageEvent.DamageCause.VOID) {
            if (cause == EntityDamageEvent.DamageCause.FALL && !resolver.resolveEnvironmentFlag(claim, LandFlag.FALL_DAMAGE)) {
                event.setCancelled(true);
                return;
            }
            boolean isPvpHit = (event instanceof EntityDamageByEntityEvent byE)
                    && support.resolvePlayerAttacker(byE.getDamager()) != null
                    && !victim.equals(support.resolvePlayerAttacker(byE.getDamager()));
            if (!isPvpHit && !resolver.resolveEnvironmentFlag(claim, LandFlag.DAMAGE)) {
                event.setCancelled(true);
                return;
            }
        }

        if (!(event instanceof EntityDamageByEntityEvent byEntity)) {
            return;
        }
        Player attacker = support.resolvePlayerAttacker(byEntity.getDamager());
        if (attacker == null) {
            return;
        }

        // PvP 保護
        if (victim instanceof Player && !victim.equals(attacker)) {
            if (!resolver.isAdminBypass(attacker) && !resolver.resolveEnvironmentFlag(claim, LandFlag.PVP)) {
                event.setCancelled(true);
                support.notifyDenied(attacker, "messages.land-deny-pvp", "&c此領地禁止玩家對戰（PvP）。");
            }
            return;
        }

        // 友好動物／村民／馴養／功能生物保護
        if (LandProtectionSupport.isFriendlyMob(victim)) {
            if (!resolver.isAllowed(attacker, claim, LandFlag.ANIMAL_DAMAGE)) {
                event.setCancelled(true);
                support.notifyDenied(attacker, "messages.land-deny-animal", "&c你沒有權限攻擊此領地內的友善生物。");
            }
            return;
        }

        // 盔甲座、展示框（含左鍵取出物品）、畫作與終界水晶保護
        if ((victim instanceof ArmorStand || victim instanceof Hanging || victim instanceof EnderCrystal)
                && !support.canBreakOrPlace(attacker, claim, LandFlag.DESTROY)) {
            event.setCancelled(true);
            support.notifyDenied(attacker, "messages.land-deny-break", "&c你沒有權限破壞此領地內的展示框或裝飾實體。");
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onEntityChangeBlock(EntityChangeBlockEvent event) {
        if (!claimManager.settings().isEnabled()) {
            return;
        }
        Claim claim = claimManager.getClaimAt(event.getBlock().getLocation());
        if (claim == null) {
            return;
        }
        FlagResolver resolver = claimManager.flagResolver();
        if (event.getBlock().getType() == Material.FARMLAND) {
            if (!resolver.resolveEnvironmentFlag(claim, LandFlag.CROP_TRAMPLE)) {
                event.setCancelled(true);
            }
            return;
        }
        // 投射物（如火焰箭引燃營火／TNT 或三叉戟）由玩家射出時依破壞權限判定
        Entity entity = event.getEntity();
        if (entity instanceof Projectile proj && proj.getShooter() instanceof Player shooter) {
            if (!support.canBreakOrPlace(shooter, claim, LandFlag.DESTROY)) {
                event.setCancelled(true);
            }
            return;
        }
        // 僅阻擋具破壞性的敵對生物改動領地方塊（依 MOB_GRIEF 判定，不干擾沙子／礫石／鐵砧落地、羊吃草、村民農田）
        if (LandProtectionSupport.isGriefingMob(entity)) {
            if (!resolver.resolveEnvironmentFlag(claim, LandFlag.MOB_GRIEF)) {
                event.setCancelled(true);
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onFoodLevelChange(FoodLevelChangeEvent event) {
        if (!claimManager.settings().isEnabled() || !(event.getEntity() instanceof Player player)) {
            return;
        }
        if (event.getFoodLevel() >= player.getFoodLevel()) {
            return;
        }
        Claim claim = claimManager.getClaimAt(player.getLocation());
        if (claim != null && !claimManager.flagResolver().resolveEnvironmentFlag(claim, LandFlag.HUNGER)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onPlayerDeath(PlayerDeathEvent event) {
        if (!claimManager.settings().isEnabled()) {
            return;
        }
        Player player = event.getEntity();
        Claim claim = claimManager.getClaimAt(player.getLocation());
        if (claim == null) {
            return;
        }
        FlagResolver resolver = claimManager.flagResolver();
        if (resolver.resolveEnvironmentFlag(claim, LandFlag.KEEP_INVENTORY)) {
            event.setKeepInventory(true);
            event.getDrops().clear();
        }
        if (resolver.resolveEnvironmentFlag(claim, LandFlag.KEEP_EXP)) {
            event.setKeepLevel(true);
            event.setDroppedExp(0);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPotionSplash(PotionSplashEvent event) {
        if (!claimManager.settings().isEnabled() || !LandProtectionSupport.hasHarmfulEffect(event.getPotion().getEffects())) {
            return;
        }
        Player thrower = (event.getPotion().getShooter() instanceof Player p) ? p : null;
        FlagResolver resolver = claimManager.flagResolver();
        for (LivingEntity target : event.getAffectedEntities()) {
            Claim claim = claimManager.getClaimAt(target.getLocation());
            if (claim == null) {
                continue;
            }
            if (target instanceof Player && !target.equals(thrower)) {
                if ((thrower == null || !resolver.isAdminBypass(thrower))
                        && !resolver.resolveEnvironmentFlag(claim, LandFlag.PVP)) {
                    event.setIntensity(target, 0.0);
                }
            } else if (LandProtectionSupport.isFriendlyMob(target)) {
                boolean allowed = (thrower != null)
                        ? resolver.isAllowed(thrower, claim, LandFlag.ANIMAL_DAMAGE)
                        : resolver.resolveEnvironmentFlag(claim, LandFlag.ANIMAL_DAMAGE);
                if (!allowed) {
                    event.setIntensity(target, 0.0);
                }
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onAreaEffectCloudApply(AreaEffectCloudApplyEvent event) {
        if (!claimManager.settings().isEnabled()) {
            return;
        }
        boolean harmful = LandProtectionSupport.hasHarmfulEffect(event.getEntity().getCustomEffects());
        if (!harmful && event.getEntity().getBasePotionType() != null) {
            harmful = LandProtectionSupport.hasHarmfulEffect(event.getEntity().getBasePotionType().getPotionEffects());
        }
        if (!harmful) {
            return;
        }
        Player source = (event.getEntity().getSource() instanceof Player p) ? p : null;
        FlagResolver resolver = claimManager.flagResolver();
        event.getAffectedEntities().removeIf(target -> {
            Claim claim = claimManager.getClaimAt(target.getLocation());
            if (claim == null) {
                return false;
            }
            if (target instanceof Player && !target.equals(source)) {
                return (source == null || !resolver.isAdminBypass(source))
                        && !resolver.resolveEnvironmentFlag(claim, LandFlag.PVP);
            }
            if (LandProtectionSupport.isFriendlyMob(target)) {
                return (source != null)
                        ? !resolver.isAllowed(source, claim, LandFlag.ANIMAL_DAMAGE)
                        : !resolver.resolveEnvironmentFlag(claim, LandFlag.ANIMAL_DAMAGE);
            }
            return false;
        });
    }

    static boolean isSpawnReasonBypassed(CreatureSpawnEvent.SpawnReason reason) {
        return reason == CreatureSpawnEvent.SpawnReason.CUSTOM
                || reason == CreatureSpawnEvent.SpawnReason.COMMAND
                || reason == CreatureSpawnEvent.SpawnReason.SPAWNER
                || reason == CreatureSpawnEvent.SpawnReason.TRIAL_SPAWNER;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onCreatureSpawn(CreatureSpawnEvent event) {
        if (!claimManager.settings().isEnabled()) {
            return;
        }
        CreatureSpawnEvent.SpawnReason reason = event.getSpawnReason();
        if (isSpawnReasonBypassed(reason)) {
            return;
        }
        Claim claim = claimManager.getClaimAt(event.getLocation());
        if (claim == null) {
            return;
        }
        Entity entity = event.getEntity();
        FlagResolver resolver = claimManager.flagResolver();
        if (entity instanceof Monster) {
            if (!resolver.resolveEnvironmentFlag(claim, LandFlag.MONSTER_SPAWN)) {
                event.setCancelled(true);
            }
        } else if (entity instanceof Animals || entity instanceof WaterMob || entity instanceof Ambient) {
            if (!resolver.resolveEnvironmentFlag(claim, LandFlag.ANIMAL_SPAWN)) {
                event.setCancelled(true);
            }
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onPlayerMove(PlayerMoveEvent event) {
        if (!claimManager.settings().isEnabled()) {
            return;
        }
        Location from = event.getFrom();
        Location to = event.getTo();
        if (to == null) {
            return;
        }
        // 僅在跨 X/Z 方塊座標或切換世界時才查表
        if (from.getBlockX() == to.getBlockX()
                && from.getBlockZ() == to.getBlockZ()
                && Objects.equals(from.getWorld(), to.getWorld())) {
            return;
        }

        Claim fromClaim = claimManager.getClaimAt(from);
        Claim toClaim = claimManager.getClaimAt(to);
        if (support.isSameClaim(fromClaim, toClaim)) {
            return;
        }

        Player player = event.getPlayer();
        boolean isLandAdmin = player.hasPermission("sfutilitybridge.land.admin") || player.isOp();
        if (toClaim != null && !isLandAdmin && toClaim.isBanned(player.getUniqueId())) {
            event.setCancelled(true);
            support.notifyDenied(player, "messages.land-deny-banned", "&c你已被領地 &f" + toClaim.name() + " &c列入黑名單，無法進入。");
            return;
        }
        if (toClaim != null && !claimManager.flagResolver().isAllowed(player, toClaim, LandFlag.MOVE)) {
            event.setCancelled(true);
            support.notifyDenied(player, "messages.land-deny-move", "&c你沒有權限進入領地 &f" + toClaim.name() + "&c。");
            return;
        }

        if (fromClaim != null && fromClaim.leaveMessage() != null) {
            String ownerName = support.resolveOwnerName(fromClaim.owner());
            String formatted = Claim.formatBoundaryMessage(fromClaim.leaveMessage(), player.getName(), fromClaim.name(), ownerName);
            deliverClaimMessage(player, fromClaim.messageChannel(), formatted, null);
        }
        if (toClaim != null) {
            String ownerName = support.resolveOwnerName(toClaim.owner());
            if (toClaim.enterMessage() != null) {
                String formatted = Claim.formatBoundaryMessage(toClaim.enterMessage(), player.getName(), toClaim.name(), ownerName);
                deliverClaimMessage(player, toClaim.messageChannel(), formatted, "&7領地：" + toClaim.name() + " (" + ownerName + ")");
            } else {
                player.sendActionBar(BaseMenu.colorizeItemText(
                        "&a進入領地：&f" + toClaim.name() + " &7(" + ownerName + ")"
                ));
            }
        } else if (fromClaim != null && fromClaim.leaveMessage() == null) {
            player.sendActionBar(BaseMenu.colorizeItemText(
                    "&7已離開領地：&f" + fromClaim.name()
            ));
        }
    }

    private static void deliverClaimMessage(Player player, Claim.MessageChannel channel, String text, String subtitle) {
        var comp = BaseMenu.colorizeItemText(text);
        switch (channel != null ? channel : Claim.MessageChannel.ACTIONBAR) {
            case CHAT -> player.sendMessage(comp);
            case TITLE -> player.showTitle(net.kyori.adventure.title.Title.title(
                    comp,
                    subtitle != null ? BaseMenu.colorizeItemText(subtitle) : net.kyori.adventure.text.Component.empty()
            ));
            case ACTIONBAR -> player.sendActionBar(comp);
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onPlayerTeleport(PlayerTeleportEvent event) {
        if (!claimManager.settings().isEnabled()) {
            return;
        }
        Location to = event.getTo();
        if (to == null) {
            return;
        }
        Player player = event.getPlayer();
        FlagResolver resolver = claimManager.flagResolver();
        Claim fromClaim = claimManager.getClaimAt(event.getFrom());
        Claim toClaim = claimManager.getClaimAt(to);

        PlayerTeleportEvent.TeleportCause cause = event.getCause();
        if (cause == PlayerTeleportEvent.TeleportCause.ENDER_PEARL) {
            if ((toClaim != null && !resolver.isAllowed(player, toClaim, LandFlag.ENDER_PEARL))
                    || (fromClaim != null && !resolver.isAllowed(player, fromClaim, LandFlag.ENDER_PEARL))) {
                event.setCancelled(true);
                support.notifyDenied(player, "messages.land-deny-ender-pearl", "&c此領地禁止使用終界珍珠傳送。");
                return;
            }
        } else if (cause == PlayerTeleportEvent.TeleportCause.CHORUS_FRUIT) {
            if ((toClaim != null && !resolver.isAllowed(player, toClaim, LandFlag.CHORUS_FRUIT))
                    || (fromClaim != null && !resolver.isAllowed(player, fromClaim, LandFlag.CHORUS_FRUIT))) {
                event.setCancelled(true);
                support.notifyDenied(player, "messages.land-deny-chorus-fruit", "&c此領地禁止使用歌萊果傳送。");
                return;
            }
        }

        if (toClaim == null) {
            return;
        }

        boolean isLandAdmin = player.hasPermission("sfutilitybridge.land.admin") || player.isOp();
        if (!isLandAdmin && toClaim.isBanned(player.getUniqueId())) {
            event.setCancelled(true);
            support.notifyDenied(player, "messages.land-deny-banned", "&c你已被領地 &f" + toClaim.name() + " &c列入黑名單，無法傳送進入。");
            return;
        }

        if (!resolver.isAllowed(player, toClaim, LandFlag.TP)
                || !resolver.isAllowed(player, toClaim, LandFlag.MOVE)) {
            event.setCancelled(true);
            support.notifyDenied(player, "messages.land-deny-tp", "&c你沒有權限傳送至領地 &f" + toClaim.name() + "&c。");
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent event) {
        support.clearNotifyState(event.getPlayer().getUniqueId());
    }
}
