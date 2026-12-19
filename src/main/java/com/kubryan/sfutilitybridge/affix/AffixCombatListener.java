package com.kubryan.sfutilitybridge.affix;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.combat.CombatBalanceCalculator;
import com.kubryan.sfutilitybridge.combat.CombatRecursionGuard;
import org.bukkit.Bukkit;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.AbstractArrow;
import org.bukkit.entity.ElderGuardian;
import org.bukkit.entity.EnderDragon;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Monster;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.Warden;
import org.bukkit.entity.Wither;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.EntityPotionEffectEvent;
import org.bukkit.event.entity.EntityShootBowEvent;
import org.bukkit.event.player.PlayerItemDamageEvent;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Vector;

import java.util.EnumMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 處理事件觸發類與光環類裝備詞綴（爆擊、吸血、處決、破甲、濺射、連射、狙擊、閃避、荊棘反震、盾反、
 * 屠王、先聲奪人、破空之矢、汲魂者、烈焰護佑、矢盾防護、防爆裝甲、生生不息、淨化體質與工具詞綴）。
 * 全數受 {@link CombatRecursionGuard}、{@link CombatBalanceCalculator} 與 {@link AffixConfig} 的 {@code caps} 上限保護。
 */
public final class AffixCombatListener implements Listener {

    private static final Set<PotionEffectType> COMBAT_DEBUFFS = Set.of(
            PotionEffectType.POISON,
            PotionEffectType.WITHER,
            PotionEffectType.SLOWNESS,
            PotionEffectType.WEAKNESS,
            PotionEffectType.MINING_FATIGUE,
            PotionEffectType.BLINDNESS,
            PotionEffectType.DARKNESS,
            PotionEffectType.NAUSEA,
            PotionEffectType.HUNGER,
            PotionEffectType.LEVITATION
    );

    private static final Set<EntityPotionEffectEvent.Cause> EXTERNAL_DEBUFF_CAUSES = Set.of(
            EntityPotionEffectEvent.Cause.ATTACK,
            EntityPotionEffectEvent.Cause.AREA_EFFECT_CLOUD,
            EntityPotionEffectEvent.Cause.ARROW,
            EntityPotionEffectEvent.Cause.POTION_SPLASH,
            EntityPotionEffectEvent.Cause.WITHER_ROSE,
            EntityPotionEffectEvent.Cause.UNKNOWN
    );

    private final SFUtilityBridge plugin;
    private final AffixConfig config;
    private final AffixItemCodec codec;
    private final AffixAttributeManager attributeManager;
    private BukkitTask regenTask;

    public AffixCombatListener(
            SFUtilityBridge plugin,
            AffixConfig config,
            AffixItemCodec codec,
            AffixAttributeManager attributeManager
    ) {
        this.plugin = plugin;
        this.config = config;
        this.codec = codec;
        this.attributeManager = attributeManager;
    }

    public void start() {
        stop();
        this.regenTask = Bukkit.getScheduler().runTaskTimer(plugin, this::tickRegenAura, 40L, 40L);
    }

    public void stop() {
        if (regenTask != null) {
            regenTask.cancel();
            regenTask = null;
        }
    }

    private void tickRegenAura() {
        if (!config.isEnabled()) {
            return;
        }
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (player.isDead() || !player.isValid()) {
                continue;
            }
            double regen = collectActiveBonuses(player).getOrDefault(AffixType.REGEN_AURA, 0.0);
            if (regen <= 0.0) {
                continue;
            }
            var maxHpAttr = player.getAttribute(Attribute.MAX_HEALTH);
            double maxHp = maxHpAttr != null ? maxHpAttr.getValue() : 20.0;
            if (player.getHealth() < maxHp) {
                player.setHealth(Math.min(maxHp, player.getHealth() + regen));
            }
        }
    }

    /**
     * 彙總玩家全身裝備（主手、副手盾牌、四件護甲）的有效詞綴數值並套用全域 caps 上限。
     */
    public Map<AffixType, Double> collectActiveBonuses(Player player) {
        Map<AffixType, Double> totals = new EnumMap<>(AffixType.class);
        if (player == null || !config.isEnabled()) {
            return totals;
        }
        EntityEquipment eq = player.getEquipment();
        if (eq == null) {
            return totals;
        }
        accumulateSlot(totals, eq.getItemInMainHand(), false);
        ItemStack offhand = eq.getItemInOffHand();
        if (offhand != null && EquipCategory.fromMaterial(offhand.getType()) == EquipCategory.SHIELD) {
            accumulateSlot(totals, offhand, false);
        }
        for (ItemStack armor : eq.getArmorContents()) {
            accumulateSlot(totals, armor, true);
        }
        // 納入戰鬥飾品頁已裝備的項鍊與戒指詞綴（受同一份全域 caps 總量上限管制）
        if (plugin.getAccessoryManager() != null && plugin.getAccessoryManager().getConfig().isEnabled()) {
            for (ItemStack acc : plugin.getAccessoryManager().getActiveCombatAccessories(player)) {
                accumulateSlot(totals, acc, false);
            }
        }
        for (Map.Entry<AffixType, Double> entry : totals.entrySet()) {
            entry.setValue(config.clampToCap(entry.getKey(), entry.getValue()));
        }
        return totals;
    }

    private void accumulateSlot(Map<AffixType, Double> totals, ItemStack item, boolean armorSlot) {
        if (item == null || item.getType().isAir() || attributeManager.isInsuredBroken(item)) {
            return;
        }
        EquipCategory cat = EquipCategory.fromMaterial(item.getType());
        if (armorSlot && cat != EquipCategory.ARMOR) {
            return;
        }
        AffixData data = codec.read(item);
        if (data == null || data.isEmpty()) {
            return;
        }
        Map<AffixType, Double> itemBonuses = attributeManager.aggregateItemBonuses(item, data);
        for (Map.Entry<AffixType, Double> e : itemBonuses.entrySet()) {
            totals.merge(e.getKey(), e.getValue(), Double::sum);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onCombatDamage(EntityDamageByEntityEvent event) {
        if (!config.isEnabled() || CombatRecursionGuard.isInGuardedDamage()) {
            return;
        }

        // 1. 攻擊者詞綴（近戰或遠程投射物）
        Player attacker = null;
        boolean isRanged = false;
        if (event.getDamager() instanceof Player p) {
            attacker = p;
        } else if (event.getDamager() instanceof Projectile proj && proj.getShooter() instanceof Player p) {
            attacker = p;
            isRanged = true;
        }

        if (attacker != null && event.getEntity() instanceof LivingEntity victim) {
            Map<AffixType, Double> atkBonuses = collectActiveBonuses(attacker);
            double dmg = event.getDamage();
            double multiplier = 1.0;

            if (isRanged) {
                double powerDraw = atkBonuses.getOrDefault(AffixType.POWER_DRAW, 0.0);
                if (powerDraw > 0.0) {
                    multiplier += powerDraw / 100.0;
                }
                double sniper = atkBonuses.getOrDefault(AffixType.SNIPER, 0.0);
                if (sniper > 0.0 && attacker.getWorld().equals(victim.getWorld())
                        && attacker.getLocation().distanceSquared(victim.getLocation()) >= 225.0) {
                    multiplier += sniper / 100.0;
                }
            }

            double armorPierce = atkBonuses.getOrDefault(AffixType.ARMOR_PIERCE, 0.0);
            if (armorPierce > 0.0) {
                multiplier += (armorPierce / 100.0) * 0.5;
            }

            double executeBonus = atkBonuses.getOrDefault(AffixType.EXECUTE, 0.0);
            var maxHpAttrVic = victim.getAttribute(Attribute.MAX_HEALTH);
            double vicMaxHp = maxHpAttrVic != null ? maxHpAttrVic.getValue() : 20.0;
            if (executeBonus > 0.0 && vicMaxHp > 0.0 && (victim.getHealth() / vicMaxHp) <= 0.35) {
                multiplier += executeBonus / 100.0;
            }

            // 先聲奪人：對滿血目標（>= 98%）增傷
            double firstStrike = atkBonuses.getOrDefault(AffixType.FIRST_STRIKE, 0.0);
            if (firstStrike > 0.0 && vicMaxHp > 0.0 && (victim.getHealth() / vicMaxHp) >= 0.98) {
                multiplier += firstStrike / 100.0;
            }

            // 屠王殺意：對 ★3–4 菁英與原版王怪增傷
            double bossSlayer = atkBonuses.getOrDefault(AffixType.BOSS_SLAYER, 0.0);
            if (bossSlayer > 0.0 && isBossOrHighElite(victim)) {
                multiplier += bossSlayer / 100.0;
            }

            double critChance = atkBonuses.getOrDefault(AffixType.CRIT_CHANCE, 0.0);
            if (critChance > 0.0 && ThreadLocalRandom.current().nextDouble() * 100.0 < critChance) {
                multiplier *= 1.35;
                victim.getWorld().spawnParticle(Particle.CRIT, victim.getLocation().add(0, 1.0, 0), 8, 0.3, 0.3, 0.3, 0.1);
            }

            multiplier = CombatBalanceCalculator.clampPlayerOutgoingMultiplier(multiplier, config.getMaxOutgoingMultiplier());
            dmg *= multiplier;
            event.setDamage(dmg);

            // 吸血（共用冷卻與單次上限）
            double lifesteal = atkBonuses.getOrDefault(AffixType.LIFESTEAL, 0.0);
            if (!isRanged && lifesteal > 0.0) {
                long now = System.currentTimeMillis();
                if (CombatBalanceCalculator.tryConsumeHealCooldown(attacker.getUniqueId(), now, config.getLifestealCooldownMs())) {
                    double heal = CombatBalanceCalculator.clampLifestealHeal(dmg * (lifesteal / 100.0), config.getMaxLifestealHeal());
                    var maxHpAttr = attacker.getAttribute(Attribute.MAX_HEALTH);
                    double maxHp = maxHpAttr != null ? maxHpAttr.getValue() : 20.0;
                    attacker.setHealth(Math.min(maxHp, attacker.getHealth() + heal));
                }
            }

            // 橫掃濺射（受 CombatRecursionGuard 保護，不傷玩家／馴服寵物）
            double cleave = atkBonuses.getOrDefault(AffixType.CLEAVE, 0.0);
            if (!isRanged && cleave > 0.0) {
                double splashDmg = dmg * (cleave / 100.0);
                Player finalAttacker = attacker;
                CombatRecursionGuard.runOnce(() -> {
                    for (Entity nearby : victim.getNearbyEntities(2.6, 1.5, 2.6)) {
                        if (nearby instanceof LivingEntity other
                                && !other.equals(victim)
                                && !other.equals(finalAttacker)
                                && !(other instanceof Player)) {
                            other.damage(splashDmg, finalAttacker);
                        }
                    }
                });
            }
        }

        // 2. 防禦者詞綴（閃避、荊棘反震、盾反、神盾庇護）
        if (event.getEntity() instanceof Player defender) {
            Map<AffixType, Double> defBonuses = collectActiveBonuses(defender);

            double dodge = defBonuses.getOrDefault(AffixType.DODGE, 0.0);
            if (dodge > 0.0 && ThreadLocalRandom.current().nextDouble() * 100.0 < dodge) {
                event.setCancelled(true);
                defender.getWorld().playSound(defender.getLocation(), Sound.ENTITY_ENDERMAN_TELEPORT, 0.45f, 1.8f);
                defender.getWorld().spawnParticle(Particle.CLOUD, defender.getLocation().add(0, 0.8, 0), 6, 0.25, 0.2, 0.25, 0.02);
                return;
            }

            // 矢盾防護：減少投射物傷害
            if (event.getDamager() instanceof Projectile) {
                double projWard = defBonuses.getOrDefault(AffixType.PROJECTILE_WARD, 0.0);
                if (projWard > 0.0) {
                    event.setDamage(event.getDamage() * Math.max(0.25, 1.0 - (projWard / 100.0)));
                }
            }

            if (defender.isBlocking()) {
                double aegis = defBonuses.getOrDefault(AffixType.AEGIS_WARD, 0.0);
                if (aegis > 0.0) {
                    event.setDamage(event.getDamage() * Math.max(0.25, 1.0 - (aegis / 100.0)));
                    var maxHpAttr = defender.getAttribute(Attribute.MAX_HEALTH);
                    double maxHp = maxHpAttr != null ? maxHpAttr.getValue() : 20.0;
                    defender.setHealth(Math.min(maxHp, defender.getHealth() + 1.0));
                }

                double shieldBash = defBonuses.getOrDefault(AffixType.SHIELD_BASH, 0.0);
                if (shieldBash > 0.0 && event.getDamager() instanceof LivingEntity livingAttacker) {
                    CombatRecursionGuard.runOnce(() -> {
                        livingAttacker.damage(shieldBash, defender);
                        Vector kb = livingAttacker.getLocation().toVector().subtract(defender.getLocation().toVector());
                        if (kb.lengthSquared() > 0.001) {
                            livingAttacker.setVelocity(kb.normalize().multiply(0.55).setY(0.25));
                        }
                    });
                }
            }

            double thorns = defBonuses.getOrDefault(AffixType.THORNS_AFFIX, 0.0);
            if (thorns > 0.0 && event.getDamager() instanceof LivingEntity livingAttacker && !livingAttacker.equals(defender)) {
                double reflect = Math.min(event.getDamage() * (thorns / 100.0), 8.0);
                if (reflect > 0.1) {
                    CombatRecursionGuard.runOnce(() -> livingAttacker.damage(reflect, defender));
                }
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBowShoot(EntityShootBowEvent event) {
        if (!config.isEnabled() || !(event.getEntity() instanceof Player player)) {
            return;
        }
        ItemStack bow = event.getBow();
        if (bow == null || attributeManager.isInsuredBroken(bow)) {
            return;
        }
        AffixData data = codec.read(bow);
        if (data == null || data.isEmpty()) {
            return;
        }
        Map<AffixType, Double> bonuses = attributeManager.aggregateItemBonuses(bow, data);
        double arrowVel = bonuses.getOrDefault(AffixType.ARROW_VELOCITY, 0.0);
        if (arrowVel > 0.0 && event.getProjectile() instanceof AbstractArrow arrow) {
            arrow.setVelocity(arrow.getVelocity().multiply(1.0 + (arrowVel / 100.0)));
        }
        double multiChance = bonuses.getOrDefault(AffixType.MULTISHOT_CHANCE, 0.0);
        if (multiChance > 0.0 && event.getProjectile() instanceof AbstractArrow orig
                && ThreadLocalRandom.current().nextDouble() * 100.0 < multiChance) {
            Vector vel = orig.getVelocity().clone().rotateAroundY(Math.toRadians(6.0));
            AbstractArrow extra = player.launchProjectile(AbstractArrow.class, vel);
            extra.setPickupStatus(AbstractArrow.PickupStatus.CREATIVE_ONLY);
            extra.setDamage(orig.getDamage() * 0.75);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBlockBreak(BlockBreakEvent event) {
        if (!config.isEnabled()) {
            return;
        }
        Player player = event.getPlayer();
        ItemStack tool = player.getInventory().getItemInMainHand();
        if (tool.getType().isAir() || attributeManager.isInsuredBroken(tool)) {
            return;
        }
        AffixData data = codec.read(tool);
        if (data == null || data.isEmpty()) {
            return;
        }
        Map<AffixType, Double> bonuses = attributeManager.aggregateItemBonuses(tool, data);
        double expBonus = bonuses.getOrDefault(AffixType.EXP_HUNTER, 0.0);
        if (expBonus > 0.0 && event.getExpToDrop() > 0) {
            int extra = (int) Math.round(event.getExpToDrop() * (expBonus / 100.0));
            event.setExpToDrop(event.getExpToDrop() + extra);
        }
        double fortuneTouch = bonuses.getOrDefault(AffixType.FORTUNE_TOUCH, 0.0);
        if (fortuneTouch > 0.0 && event.getBlock().getType().name().endsWith("_ORE")
                && ThreadLocalRandom.current().nextDouble() * 100.0 < fortuneTouch) {
            for (ItemStack drop : event.getBlock().getDrops(tool, player)) {
                if (drop != null && !drop.getType().isAir()) {
                    ItemStack bonusDrop = drop.clone();
                    bonusDrop.setAmount(1);
                    event.getBlock().getWorld().dropItemNaturally(event.getBlock().getLocation(), bonusDrop);
                    break;
                }
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onEntityDeath(EntityDeathEvent event) {
        if (!config.isEnabled()) {
            return;
        }
        Player killer = event.getEntity().getKiller();
        if (killer == null) {
            return;
        }
        Map<AffixType, Double> bonuses = collectActiveBonuses(killer);
        double expBonus = bonuses.getOrDefault(AffixType.EXP_HUNTER, 0.0);
        if (expBonus > 0.0 && event.getDroppedExp() > 0) {
            int extra = (int) Math.round(event.getDroppedExp() * (expBonus / 100.0));
            event.setDroppedExp(event.getDroppedExp() + extra);
        }
        // 汲魂者：擊殺敵對怪回復生命（共用冷卻與單次上限）
        double soulHarvest = bonuses.getOrDefault(AffixType.SOUL_HARVEST, 0.0);
        if (soulHarvest > 0.0 && event.getEntity() instanceof Monster) {
            long now = System.currentTimeMillis();
            if (CombatBalanceCalculator.tryConsumeHealCooldown(killer.getUniqueId(), now, config.getLifestealCooldownMs())) {
                double heal = CombatBalanceCalculator.clampLifestealHeal(soulHarvest, config.getMaxLifestealHeal());
                var maxHpAttr = killer.getAttribute(Attribute.MAX_HEALTH);
                double maxHp = maxHpAttr != null ? maxHpAttr.getValue() : 20.0;
                killer.setHealth(Math.min(maxHp, killer.getHealth() + heal));
                killer.getWorld().spawnParticle(Particle.SOUL, killer.getLocation().add(0, 1.2, 0), 4, 0.25, 0.25, 0.25, 0.02);
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onEnvironmentDamage(EntityDamageEvent event) {
        if (!config.isEnabled() || !(event.getEntity() instanceof Player defender)) {
            return;
        }
        EntityDamageEvent.DamageCause cause = event.getCause();
        boolean isFire = cause == EntityDamageEvent.DamageCause.FIRE
                || cause == EntityDamageEvent.DamageCause.FIRE_TICK
                || cause == EntityDamageEvent.DamageCause.LAVA
                || cause == EntityDamageEvent.DamageCause.HOT_FLOOR;
        boolean isBlast = cause == EntityDamageEvent.DamageCause.ENTITY_EXPLOSION
                || cause == EntityDamageEvent.DamageCause.BLOCK_EXPLOSION;
        if (!isFire && !isBlast) {
            return;
        }
        Map<AffixType, Double> defBonuses = collectActiveBonuses(defender);
        if (isFire) {
            double fireWard = defBonuses.getOrDefault(AffixType.FIRE_WARD, 0.0);
            if (fireWard > 0.0) {
                event.setDamage(event.getDamage() * Math.max(0.25, 1.0 - (fireWard / 100.0)));
            }
        }
        if (isBlast) {
            double blastWard = defBonuses.getOrDefault(AffixType.BLAST_WARD, 0.0);
            if (blastWard > 0.0) {
                event.setDamage(event.getDamage() * Math.max(0.25, 1.0 - (blastWard / 100.0)));
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPotionEffect(EntityPotionEffectEvent event) {
        if (!config.isEnabled() || !(event.getEntity() instanceof Player player)) {
            return;
        }
        if (event.getAction() != EntityPotionEffectEvent.Action.ADDED
                && event.getAction() != EntityPotionEffectEvent.Action.CHANGED) {
            return;
        }
        if (!EXTERNAL_DEBUFF_CAUSES.contains(event.getCause())) {
            return;
        }
        PotionEffect incoming = event.getNewEffect();
        if (incoming == null || !COMBAT_DEBUFFS.contains(incoming.getType())) {
            return;
        }
        double resist = collectActiveBonuses(player).getOrDefault(AffixType.DEBUFF_RESIST, 0.0);
        if (resist > 0.0 && ThreadLocalRandom.current().nextDouble() * 100.0 < resist) {
            event.setCancelled(true);
            player.getWorld().spawnParticle(Particle.HAPPY_VILLAGER, player.getLocation().add(0, 1.2, 0), 4, 0.25, 0.25, 0.25, 0.02);
        }
    }

    private boolean isBossOrHighElite(LivingEntity victim) {
        if (victim instanceof EnderDragon || victim instanceof Wither
                || victim instanceof Warden || victim instanceof ElderGuardian) {
            return true;
        }
        var eliteMgr = plugin.getEliteManager();
        return eliteMgr != null && eliteMgr.getMobService().getEliteStars(victim) >= 3;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onItemDamage(PlayerItemDamageEvent event) {
        if (!config.isEnabled() || event.getDamage() <= 0) {
            return;
        }
        ItemStack item = event.getItem();
        if (attributeManager.isInsuredBroken(item)) {
            return;
        }
        AffixData data = codec.read(item);
        if (data == null || data.isEmpty()) {
            return;
        }
        Map<AffixType, Double> bonuses = attributeManager.aggregateItemBonuses(item, data);
        double durable = bonuses.getOrDefault(AffixType.DURABLE_EDGE, 0.0);
        if (durable > 0.0 && ThreadLocalRandom.current().nextDouble() * 100.0 < durable) {
            event.setCancelled(true);
        }
    }
}
