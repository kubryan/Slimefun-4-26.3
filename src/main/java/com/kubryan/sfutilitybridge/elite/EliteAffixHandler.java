package com.kubryan.sfutilitybridge.elite;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.combat.CombatRecursionGuard;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.AreaEffectCloud;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Monster;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 集中處理全部 30 種菁英怪詞條的無衝突抽選、冷卻、護盾、領域預警與快取清理。
 */
public final class EliteAffixHandler {

    private final SFUtilityBridge plugin;
    private final NamespacedKey eliteMinionKey;

    private final Map<UUID, Long> summonerCooldowns = new ConcurrentHashMap<>();
    private final Map<UUID, Long> blinkCooldowns = new ConcurrentHashMap<>();
    private final Map<UUID, Long> gravityCooldowns = new ConcurrentHashMap<>();
    private final Map<UUID, Long> repelCooldowns = new ConcurrentHashMap<>();
    private final Map<UUID, Long> phasingCooldowns = new ConcurrentHashMap<>();
    private final Map<UUID, Long> leaperCooldowns = new ConcurrentHashMap<>();
    private final Map<UUID, Long> thunderCooldowns = new ConcurrentHashMap<>();
    private final Map<UUID, Double> eliteShields = new ConcurrentHashMap<>();
    private final Map<UUID, Long> shieldRegenCooldowns = new ConcurrentHashMap<>();
    private final Map<UUID, Long> feedbackCooldowns = new ConcurrentHashMap<>();
    private final Set<UUID> warCryTriggered = ConcurrentHashMap.newKeySet();

    public EliteAffixHandler(SFUtilityBridge plugin, NamespacedKey eliteMinionKey) {
        this.plugin = plugin;
        this.eliteMinionKey = eliteMinionKey;
    }

    /**
     * 純 Java 靜態方法：依對稱互斥規則抽取無衝突的菁英詞條組合。
     */
    public static Set<EliteAffix> rollCompatibleAffixes(int desiredCount, Random rng) {
        Set<EliteAffix> chosen = EnumSet.noneOf(EliteAffix.class);
        if (desiredCount <= 0) {
            return chosen;
        }
        List<EliteAffix> pool = new ArrayList<>(List.of(EliteAffix.values()));
        Collections.shuffle(pool, rng != null ? rng : new Random());
        for (EliteAffix candidate : pool) {
            if (chosen.size() >= desiredCount) {
                break;
            }
            boolean conflicts = false;
            for (EliteAffix existing : chosen) {
                if (existing.conflictsWith(candidate)) {
                    conflicts = true;
                    break;
                }
            }
            if (!conflicts) {
                chosen.add(candidate);
            }
        }
        return chosen;
    }

    public void cleanupEntity(UUID id) {
        if (id == null) {
            return;
        }
        summonerCooldowns.remove(id);
        blinkCooldowns.remove(id);
        gravityCooldowns.remove(id);
        repelCooldowns.remove(id);
        phasingCooldowns.remove(id);
        leaperCooldowns.remove(id);
        thunderCooldowns.remove(id);
        eliteShields.remove(id);
        shieldRegenCooldowns.remove(id);
        warCryTriggered.remove(id);
    }

    public void clearAll() {
        summonerCooldowns.clear();
        blinkCooldowns.clear();
        gravityCooldowns.clear();
        repelCooldowns.clear();
        phasingCooldowns.clear();
        leaperCooldowns.clear();
        thunderCooldowns.clear();
        eliteShields.clear();
        shieldRegenCooldowns.clear();
        feedbackCooldowns.clear();
        warCryTriggered.clear();
    }

    private void sendRateLimitedFeedback(Player player, String msg) {
        if (player == null || !player.isOnline()) {
            return;
        }
        long now = System.currentTimeMillis();
        Long last = feedbackCooldowns.get(player.getUniqueId());
        if (last == null || (now - last) >= 2500L) {
            feedbackCooldowns.put(player.getUniqueId(), now);
            player.sendActionBar(BaseMenu.colorizeItemText(msg));
        }
    }

    /**
     * 週期性維護（由 BossBar 15-tick 排程呼叫）：處理「再生」詞綴回復。
     */
    public void tickRegenerating(LivingEntity living, Set<EliteAffix> affixes, boolean showParticle) {
        if (!affixes.contains(EliteAffix.REGENERATING)) {
            return;
        }
        AttributeInstance maxHpAttr = living.getAttribute(Attribute.MAX_HEALTH);
        double maxHp = maxHpAttr != null ? maxHpAttr.getValue() : 20.0;
        double cur = living.getHealth();
        if (cur > 0.0 && cur < maxHp) {
            living.setHealth(Math.min(maxHp, cur + Math.max(0.5, maxHp * 0.015)));
            if (showParticle) {
                living.getWorld().spawnParticle(Particle.HAPPY_VILLAGER, living.getLocation().add(0, 1.2, 0), 2, 0.3, 0.3, 0.3, 0);
            }
        }
    }

    /**
     * 處理菁英怪攻擊命中目標時的詞條效果。
     */
    public void onEliteAttack(
            EntityDamageByEntityEvent event,
            LivingEntity eliteAttacker,
            Set<EliteAffix> affixes,
            double approxDamage
    ) {
        ThreadLocalRandom rng = ThreadLocalRandom.current();
        if (affixes.contains(EliteAffix.PIERCING)) {
            double bonus = Math.min(3.5, Math.max(0.5, event.getDamage() * 0.12));
            event.setDamage(event.getDamage() + bonus);
            eliteAttacker.getWorld().spawnParticle(Particle.CRIT, event.getEntity().getLocation().add(0, 1.0, 0), 6, 0.25, 0.25, 0.25, 0.08);
        }
        if (affixes.contains(EliteAffix.LIFESTEAL)) {
            AttributeInstance maxHpAttr = eliteAttacker.getAttribute(Attribute.MAX_HEALTH);
            double maxHp = maxHpAttr != null ? maxHpAttr.getValue() : 20.0;
            eliteAttacker.setHealth(Math.min(maxHp, eliteAttacker.getHealth() + Math.min(approxDamage * 0.25, 6.0)));
        }

        if (!(event.getEntity() instanceof LivingEntity victim)) {
            return;
        }
        if (affixes.contains(EliteAffix.VENOM)) {
            victim.addPotionEffect(new PotionEffect(PotionEffectType.POISON, 60, 0, true, true));
        }
        if (affixes.contains(EliteAffix.FROST)) {
            victim.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 50, 0, true, true));
            victim.getWorld().spawnParticle(Particle.SNOWFLAKE, victim.getLocation().add(0, 1.0, 0), 6, 0.25, 0.25, 0.25, 0.02);
        }
        if (affixes.contains(EliteAffix.WEBBER) && rng.nextDouble() < 0.25) {
            victim.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 24, 2, true, true));
            victim.getWorld().spawnParticle(Particle.ITEM_SNOWBALL, victim.getLocation().add(0, 0.9, 0), 10, 0.35, 0.35, 0.35, 0.02);
        }
        if (affixes.contains(EliteAffix.WITHERING) && rng.nextDouble() < 0.45) {
            victim.addPotionEffect(new PotionEffect(PotionEffectType.WITHER, 50, 0, true, true));
        }
        if (affixes.contains(EliteAffix.IGNITE)) {
            victim.setFireTicks(Math.max(victim.getFireTicks(), 60));
        }
        if (affixes.contains(EliteAffix.WEAKENING) && rng.nextDouble() < 0.35) {
            victim.addPotionEffect(new PotionEffect(PotionEffectType.WEAKNESS, 60, 0, true, true));
        }
        if (affixes.contains(EliteAffix.FAMINE) && rng.nextDouble() < 0.40) {
            victim.addPotionEffect(new PotionEffect(PotionEffectType.HUNGER, 80, 1, true, true));
        }
        if (affixes.contains(EliteAffix.DISORIENT) && rng.nextDouble() < 0.25) {
            victim.addPotionEffect(new PotionEffect(PotionEffectType.NAUSEA, 60, 0, true, true));
        }
        if (affixes.contains(EliteAffix.SHADOW) && rng.nextDouble() < 0.30) {
            victim.addPotionEffect(new PotionEffect(PotionEffectType.DARKNESS, 60, 0, true, true));
            victim.getWorld().spawnParticle(Particle.LARGE_SMOKE, victim.getLocation().add(0, 1.0, 0), 8, 0.3, 0.3, 0.3, 0.02);
        }
        if (victim instanceof Player targetPlayer) {
            if (affixes.contains(EliteAffix.GRAVITY)) {
                tryGravityPull(eliteAttacker, targetPlayer);
            }
            if (affixes.contains(EliteAffix.THUNDER_AURA)) {
                tryTelegraphThunder(eliteAttacker, targetPlayer);
            }
        }
    }

    /**
     * 處理菁英怪受擊時的防禦減傷、閃避、反傷、護盾、機動與戰吼效果。
     * 回傳 {@code true} 表示該次攻擊已被「虛化」完全閃避並取消。
     */
    public boolean onEliteDamaged(
            EntityDamageByEntityEvent event,
            LivingEntity eliteVictim,
            Set<EliteAffix> affixes,
            Player attackerPlayer
    ) {
        boolean isProjectile = event.getDamager() instanceof Projectile;

        if (affixes.contains(EliteAffix.PHASING) && tryPhasingDodge(eliteVictim)) {
            event.setCancelled(true);
            if (attackerPlayer != null) {
                attackerPlayer.sendActionBar(BaseMenu.colorizeItemText("&b[虛化] &f攻擊已被閃避！"));
            }
            return true;
        }
        if (isProjectile && affixes.contains(EliteAffix.BULWARK)) {
            event.setDamage(event.getDamage() * 0.60);
            eliteVictim.getWorld().playSound(eliteVictim.getLocation(), Sound.ITEM_SHIELD_BLOCK, 0.6f, 1.1f);
            sendRateLimitedFeedback(attackerPlayer, "&7[堅壁] 遠程傷害降低 40%（建議改用近戰）");
        }
        if (!isProjectile && affixes.contains(EliteAffix.IRON_SKIN)) {
            event.setDamage(event.getDamage() * 0.75);
            eliteVictim.getWorld().playSound(eliteVictim.getLocation(), Sound.BLOCK_ANVIL_PLACE, 0.25f, 1.8f);
            eliteVictim.getWorld().spawnParticle(Particle.BLOCK, eliteVictim.getLocation().add(0, 1.0, 0), 6, 0.25, 0.3, 0.25, Material.IRON_BLOCK.createBlockData());
            sendRateLimitedFeedback(attackerPlayer, "&f[鐵膚] &7近戰傷害降低 25%（建議改用遠程）");
        }
        if (affixes.contains(EliteAffix.SHIELDED)) {
            double absorbed = applyEliteShield(eliteVictim, event.getDamage(), attackerPlayer);
            if (absorbed > 0.0) {
                event.setDamage(Math.max(0.0, event.getDamage() - absorbed));
            }
        }
        if (affixes.contains(EliteAffix.WAR_CRY)) {
            tryWarCry(eliteVictim, event.getFinalDamage());
        }
        if (attackerPlayer != null) {
            if (affixes.contains(EliteAffix.THORNS)) {
                double reflect = Math.min(event.getDamage() * 0.15, 5.0);
                if (reflect > 0.2) {
                    CombatRecursionGuard.runOnce(() -> attackerPlayer.damage(reflect, eliteVictim));
                }
            }
            if (affixes.contains(EliteAffix.SUMMONER)) {
                trySummonMinions(eliteVictim);
            }
            if (affixes.contains(EliteAffix.BLINK)) {
                tryBlinkNear(eliteVictim, attackerPlayer);
            }
            if (affixes.contains(EliteAffix.GRAVITY)) {
                tryGravityPull(eliteVictim, attackerPlayer);
            }
            if (!isProjectile && affixes.contains(EliteAffix.REPEL)) {
                tryRepelWave(eliteVictim);
            }
            if (affixes.contains(EliteAffix.LEAPER)) {
                tryLeapToward(eliteVictim, attackerPlayer);
            }
            if (affixes.contains(EliteAffix.THUNDER_AURA)) {
                tryTelegraphThunder(eliteVictim, attackerPlayer);
            }
        }
        return false;
    }

    /**
     * 處理菁英怪死亡時的機制詞條（爆裂／分裂／毒霧）。
     */
    public void onEliteDeath(LivingEntity entity, EliteTier tier, Set<EliteAffix> affixes) {
        Location loc = entity.getLocation();
        if (affixes.contains(EliteAffix.VOLATILE) && loc.getWorld() != null) {
            loc.getWorld().spawnParticle(Particle.EXPLOSION_EMITTER, loc, 1);
            loc.getWorld().playSound(loc, Sound.ENTITY_GENERIC_EXPLODE, 1.0f, 1.0f);
            CombatRecursionGuard.runOnce(() -> {
                for (Entity near : entity.getNearbyEntities(4.0, 3.0, 4.0)) {
                    if (near instanceof Player p && p.isValid() && !p.isDead()) {
                        p.damage(Math.min(10.0, 4.0 + tier.getStars() * 1.5), entity);
                    }
                }
            });
        }
        if (affixes.contains(EliteAffix.SPLITTER)) {
            spawnSplitMinions(entity);
        }
        if (affixes.contains(EliteAffix.DEATH_CLOUD) && loc.getWorld() != null) {
            spawnPoisonCloud(loc);
        }
    }

    private boolean tryPhasingDodge(LivingEntity elite) {
        long now = System.currentTimeMillis();
        Long last = phasingCooldowns.get(elite.getUniqueId());
        if (last != null && (now - last) < 12_000L) {
            return false;
        }
        if (ThreadLocalRandom.current().nextDouble() >= 0.25) {
            return false;
        }
        phasingCooldowns.put(elite.getUniqueId(), now);
        elite.getWorld().spawnParticle(Particle.CLOUD, elite.getLocation().add(0, 1.0, 0), 10, 0.3, 0.4, 0.3, 0.04);
        elite.getWorld().playSound(elite.getLocation(), Sound.ENTITY_BREEZE_IDLE_AIR, 0.8f, 1.6f);
        return true;
    }

    private void tryWarCry(LivingEntity elite, double finalDamage) {
        UUID id = elite.getUniqueId();
        if (warCryTriggered.contains(id)) {
            return;
        }
        AttributeInstance maxHpAttr = elite.getAttribute(Attribute.MAX_HEALTH);
        double maxHp = maxHpAttr != null ? maxHpAttr.getValue() : 20.0;
        if (maxHp <= 0.0 || (elite.getHealth() - finalDamage) > maxHp * 0.50) {
            return;
        }
        warCryTriggered.add(id);
        elite.getWorld().playSound(elite.getLocation(), Sound.EVENT_RAID_HORN, 0.7f, 1.15f);
        elite.getWorld().spawnParticle(Particle.ANGRY_VILLAGER, elite.getLocation().add(0, 1.5, 0), 8, 0.6, 0.4, 0.6, 0.02);
        for (Entity near : elite.getNearbyEntities(12.0, 5.0, 12.0)) {
            if (near instanceof Player p && p.isOnline()) {
                p.sendActionBar(BaseMenu.colorizeItemText("&c[戰吼] &f菁英激勵周圍怪物加速與強化！"));
            }
        }
        for (Entity near : elite.getNearbyEntities(8.0, 4.0, 8.0)) {
            if (near instanceof Monster ally && !ally.equals(elite)) {
                ally.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 120, 0, true, true));
                ally.addPotionEffect(new PotionEffect(PotionEffectType.STRENGTH, 120, 0, true, true));
            }
        }
    }

    private void tryRepelWave(LivingEntity elite) {
        long now = System.currentTimeMillis();
        Long last = repelCooldowns.get(elite.getUniqueId());
        if (last != null && (now - last) < 10_000L) {
            return;
        }
        repelCooldowns.put(elite.getUniqueId(), now);
        Location base = elite.getLocation();
        base.getWorld().playSound(base, Sound.ENTITY_WIND_CHARGE_WIND_BURST, 0.8f, 0.9f);
        base.getWorld().spawnParticle(Particle.EXPLOSION, base.clone().add(0, 0.9, 0), 4, 0.4, 0.2, 0.4, 0.05);
        for (Entity near : elite.getNearbyEntities(4.5, 2.5, 4.5)) {
            if (near instanceof Player p && p.isValid() && !p.isDead()) {
                Vector push = p.getLocation().toVector().subtract(base.toVector()).setY(0);
                if (push.lengthSquared() < 0.001) {
                    push = new Vector(1, 0, 0);
                }
                p.setVelocity(push.normalize().multiply(0.75).setY(0.28));
            }
        }
    }

    private void tryLeapToward(LivingEntity elite, Player target) {
        if (!elite.getWorld().equals(target.getWorld())) {
            return;
        }
        long now = System.currentTimeMillis();
        Long last = leaperCooldowns.get(elite.getUniqueId());
        if (last != null && (now - last) < 9_000L) {
            return;
        }
        double distSq = elite.getLocation().distanceSquared(target.getLocation());
        if (distSq < 16.0 || distSq > 100.0) {
            return;
        }
        leaperCooldowns.put(elite.getUniqueId(), now);
        Vector dir = target.getLocation().toVector().subtract(elite.getLocation().toVector()).setY(0);
        if (dir.lengthSquared() < 0.001) {
            return;
        }
        Vector leap = dir.normalize().multiply(0.85).setY(0.38);
        elite.setVelocity(leap);
        elite.getWorld().playSound(elite.getLocation(), Sound.ENTITY_RABBIT_JUMP, 0.9f, 0.7f);
    }

    private void tryTelegraphThunder(LivingEntity elite, Player target) {
        if (!elite.getWorld().equals(target.getWorld())) {
            return;
        }
        long now = System.currentTimeMillis();
        Long last = thunderCooldowns.get(elite.getUniqueId());
        if (last != null && (now - last) < 14_000L) {
            return;
        }
        thunderCooldowns.put(elite.getUniqueId(), now);
        final Location strikeLoc = target.getLocation().clone();
        final var world = strikeLoc.getWorld();
        if (world == null) {
            return;
        }
        // 預警 1.2 秒（24 ticks），讓玩家可走位閃躲
        world.playSound(strikeLoc, Sound.ENTITY_LIGHTNING_BOLT_THUNDER, 0.35f, 1.8f);
        target.sendActionBar(BaseMenu.colorizeItemText("&b[雷雲預警] &f快離開腳下火花環！"));
        for (int t = 0; t <= 18; t += 6) {
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                for (int i = 0; i < 12; i++) {
                    double angle = (Math.PI * 2.0 * i) / 12.0;
                    world.spawnParticle(
                            Particle.ELECTRIC_SPARK,
                            strikeLoc.clone().add(Math.cos(angle) * 2.0, 0.15, Math.sin(angle) * 2.0),
                            1, 0, 0, 0, 0
                    );
                }
            }, t);
        }
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (!world.isChunkLoaded(strikeLoc.getBlockX() >> 4, strikeLoc.getBlockZ() >> 4)) {
                return;
            }
            world.strikeLightningEffect(strikeLoc);
            CombatRecursionGuard.runOnce(() -> {
                for (Entity near : world.getNearbyEntities(strikeLoc, 2.2, 2.5, 2.2)) {
                    if (near instanceof Player p && p.isValid() && !p.isDead()) {
                        p.damage(4.0, elite);
                    }
                }
            });
        }, 24L);
    }

    private void spawnPoisonCloud(Location loc) {
        if (loc.getWorld() == null) {
            return;
        }
        AreaEffectCloud cloud = (AreaEffectCloud) loc.getWorld().spawnEntity(loc, EntityType.AREA_EFFECT_CLOUD);
        cloud.setRadius(3.0f);
        cloud.setDuration(100);
        cloud.setColor(Color.fromRGB(60, 180, 60));
        cloud.addCustomEffect(new PotionEffect(PotionEffectType.POISON, 60, 0, true, true), true);
        cloud.setWaitTime(10);
    }

    private double applyEliteShield(LivingEntity elite, double incomingDamage, Player attacker) {
        if (incomingDamage <= 0.0) {
            return 0.0;
        }
        UUID id = elite.getUniqueId();
        long now = System.currentTimeMillis();
        Double shield = eliteShields.get(id);
        if (shield == null) {
            Long regenAt = shieldRegenCooldowns.get(id);
            if (regenAt != null && now < regenAt) {
                return 0.0;
            }
            AttributeInstance maxHpAttr = elite.getAttribute(Attribute.MAX_HEALTH);
            double maxHp = maxHpAttr != null ? maxHpAttr.getValue() : 20.0;
            shield = Math.max(6.0, maxHp * 0.20);
        }
        if (shield <= 0.0) {
            return 0.0;
        }
        double absorbed = Math.min(shield, incomingDamage);
        double remaining = shield - absorbed;
        if (remaining <= 0.05) {
            eliteShields.remove(id);
            shieldRegenCooldowns.put(id, now + 20_000L);
            elite.getWorld().playSound(elite.getLocation(), Sound.BLOCK_GLASS_BREAK, 0.8f, 1.3f);
            elite.getWorld().spawnParticle(Particle.ENCHANTED_HIT, elite.getLocation().add(0, 1.1, 0), 14, 0.35, 0.4, 0.35, 0.1);
            if (attacker != null) {
                attacker.sendActionBar(BaseMenu.colorizeItemText("&a[護盾已擊破] &f20 秒後重生，快趁現在輸出！"));
            }
        } else {
            eliteShields.put(id, remaining);
            elite.getWorld().spawnParticle(Particle.WAX_ON, elite.getLocation().add(0, 1.1, 0), 5, 0.3, 0.35, 0.3, 0.02);
            if (attacker != null) {
                attacker.sendActionBar(BaseMenu.colorizeItemText(
                        String.format("&e[護盾] &f剩餘 %.1f 點", remaining)));
            }
        }
        return absorbed;
    }

    private void tryBlinkNear(LivingEntity elite, Player target) {
        long now = System.currentTimeMillis();
        Long last = blinkCooldowns.get(elite.getUniqueId());
        if (last != null && (now - last) < 10_000L) {
            return;
        }
        if (ThreadLocalRandom.current().nextDouble() >= 0.30) {
            return;
        }
        Location base = target.getLocation();
        var world = base.getWorld();
        if (world == null || !world.equals(elite.getWorld())) {
            return;
        }
        for (int attempt = 0; attempt < 6; attempt++) {
            double angle = ThreadLocalRandom.current().nextDouble(Math.PI * 2.0);
            double dist = 3.0 + ThreadLocalRandom.current().nextDouble(2.0);
            int tx = base.getBlockX() + (int) Math.round(Math.cos(angle) * dist);
            int tz = base.getBlockZ() + (int) Math.round(Math.sin(angle) * dist);
            int ty = base.getBlockY();
            Location cand = new Location(world, tx + 0.5, ty, tz + 0.5, elite.getLocation().getYaw(), elite.getLocation().getPitch());
            var feet = cand.getBlock();
            var head = feet.getRelative(0, 1, 0);
            var ground = feet.getRelative(0, -1, 0);
            if (feet.isPassable() && head.isPassable() && ground.getType().isSolid()
                    && ground.getType() != Material.LAVA && ground.getType() != Material.MAGMA_BLOCK) {
                blinkCooldowns.put(elite.getUniqueId(), now);
                elite.getWorld().spawnParticle(Particle.PORTAL, elite.getLocation().add(0, 1.0, 0), 16, 0.3, 0.5, 0.3, 0.2);
                elite.getWorld().playSound(elite.getLocation(), Sound.ENTITY_ENDERMAN_TELEPORT, 0.7f, 1.2f);
                elite.teleport(cand);
                world.spawnParticle(Particle.PORTAL, cand.clone().add(0, 1.0, 0), 16, 0.3, 0.5, 0.3, 0.2);
                return;
            }
        }
    }

    private void tryGravityPull(LivingEntity elite, Player target) {
        if (!elite.getWorld().equals(target.getWorld())) {
            return;
        }
        long now = System.currentTimeMillis();
        Long last = gravityCooldowns.get(elite.getUniqueId());
        if (last != null && (now - last) < 12_000L) {
            return;
        }
        double distSq = elite.getLocation().distanceSquared(target.getLocation());
        if (distSq < 2.25 || distSq > 36.0) {
            return;
        }
        gravityCooldowns.put(elite.getUniqueId(), now);
        Vector pull = elite.getLocation().toVector().subtract(target.getLocation().toVector()).setY(0);
        if (pull.lengthSquared() < 0.001) {
            return;
        }
        target.setVelocity(pull.normalize().multiply(0.55).setY(0.18));
        target.getWorld().spawnParticle(Particle.REVERSE_PORTAL, target.getLocation().add(0, 0.9, 0), 10, 0.3, 0.3, 0.3, 0.05);
        target.getWorld().playSound(target.getLocation(), Sound.ENTITY_SHULKER_TELEPORT, 0.55f, 0.8f);
    }

    private void trySummonMinions(LivingEntity elite) {
        long now = System.currentTimeMillis();
        Long last = summonerCooldowns.get(elite.getUniqueId());
        if (last != null && (now - last) < 15_000L) {
            return;
        }
        summonerCooldowns.put(elite.getUniqueId(), now);
        Location base = elite.getLocation();
        for (int i = 0; i < 2; i++) {
            Location spawnLoc = base.clone().add(
                    ThreadLocalRandom.current().nextDouble(-2.0, 2.0),
                    0.2,
                    ThreadLocalRandom.current().nextDouble(-2.0, 2.0)
            );
            Entity spawned = base.getWorld().spawnEntity(spawnLoc, EntityType.ZOMBIE);
            if (spawned instanceof LivingEntity minion) {
                minion.getPersistentDataContainer().set(eliteMinionKey, PersistentDataType.BYTE, (byte) 1);
                minion.customName(BaseMenu.colorizeItemText("&d[僕從・無掉落]"));
                minion.setCustomNameVisible(true);
                AttributeInstance maxHp = minion.getAttribute(Attribute.MAX_HEALTH);
                if (maxHp != null) {
                    maxHp.setBaseValue(10.0);
                    minion.setHealth(10.0);
                }
            }
        }
    }

    private void spawnSplitMinions(LivingEntity elite) {
        Location base = elite.getLocation();
        if (base.getWorld() == null) {
            return;
        }
        AttributeInstance maxHpAttr = elite.getAttribute(Attribute.MAX_HEALTH);
        double splitHp = Math.clamp((maxHpAttr != null ? maxHpAttr.getValue() : 20.0) * 0.18, 8.0, 22.0);
        EntityType type = elite.getType();
        for (int i = 0; i < 2; i++) {
            Location spawnLoc = base.clone().add(
                    ThreadLocalRandom.current().nextDouble(-1.5, 1.5),
                    0.2,
                    ThreadLocalRandom.current().nextDouble(-1.5, 1.5)
            );
            Entity spawned = base.getWorld().spawnEntity(spawnLoc, type);
            if (spawned instanceof LivingEntity minion) {
                minion.getPersistentDataContainer().set(eliteMinionKey, PersistentDataType.BYTE, (byte) 1);
                minion.customName(BaseMenu.colorizeItemText("&e[分裂體・無掉落]"));
                minion.setCustomNameVisible(true);
                AttributeInstance mh = minion.getAttribute(Attribute.MAX_HEALTH);
                if (mh != null) {
                    mh.setBaseValue(splitHp);
                    minion.setHealth(splitHp);
                }
            }
        }
    }
}
