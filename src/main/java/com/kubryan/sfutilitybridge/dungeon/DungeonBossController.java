package com.kubryan.sfutilitybridge.dungeon;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.dungeon.DungeonModels.BossDef;
import com.kubryan.sfutilitybridge.dungeon.DungeonModels.BossSkillDef;
import com.kubryan.sfutilitybridge.dungeon.DungeonModels.DungeonInstance;
import com.kubryan.sfutilitybridge.dungeon.DungeonModels.PlacedRoom;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.AreaEffectCloud;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.WitherSkull;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.Vector;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 純 Paper 26.3 API 內建輕量地牢 Boss 技能引擎（零 NMS、零 MythicMobs 依賴）：
 * <ul>
 *     <li>支援 5 個 YAML 技能積木：{@code GROUND_SLAM}、{@code SUMMON_ADDS}、{@code PROJECTILE_VOLLEY}、{@code BLINK_STRIKE}、{@code HAZARD_RING}。</li>
 *     <li>嚴格 1.5–2 秒強制前搖：地面高亮圓圈粒子＋清脆音效＋空主標題 {@code SubTitle}（完全避開 mcMMO ActionBar）。</li>
 *     <li>單次傷害上限（預設 9% 最大生命），無無敵鎖血／解盾卡關，支援 50% 血線二階段。</li>
 * </ul>
 */
public final class DungeonBossController {

    /**
     * 預留可擴充技能介面（方便日後掛接更多技能積木）。
     */
    @FunctionalInterface
    public interface BossSkill {
        void execute(DungeonInstance instance, LivingEntity boss, Player target, BossSkillDef def);
    }

    private static final class ActiveBossState {
        final DungeonInstance instance;
        final BossDef def;
        final UUID entityId;
        final double maxHealth;
        final BossBar bossBar;
        final Map<Integer, Long> skillCooldownUntil = new ConcurrentHashMap<>();
        boolean phaseTwoTriggered = false;
        boolean windupBusy = false;

        ActiveBossState(DungeonInstance instance, BossDef def, UUID entityId, double maxHealth, BossBar bossBar) {
            this.instance = instance;
            this.def = def;
            this.entityId = entityId;
            this.maxHealth = maxHealth;
            this.bossBar = bossBar;
        }
    }

    private final SFUtilityBridge plugin;
    private final DungeonConfig config;
    private final Map<String, ActiveBossState> activeBosses = new ConcurrentHashMap<>();

    public DungeonBossController(SFUtilityBridge plugin, DungeonConfig config) {
        this.plugin = plugin;
        this.config = config;
    }

    public LivingEntity spawnBoss(DungeonInstance instance, PlacedRoom bossRoom, org.bukkit.NamespacedKey instPdcKey, org.bukkit.NamespacedKey bossPdcKey) {
        BossDef def = config.getBoss(bossRoom.template().bossId());
        if (def == null && !config.getBosses().isEmpty()) {
            def = config.getBosses().values().iterator().next();
        }
        if (def == null || bossRoom.markers().bossSpawn() == null) {
            return null;
        }
        Location spawnLoc = bossRoom.markers().bossSpawn();
        Entity ent = spawnLoc.getWorld().spawnEntity(spawnLoc, def.entityType());
        if (!(ent instanceof LivingEntity boss)) {
            ent.remove();
            return null;
        }

        double maxHp = def.maxHealth() * instance.getDifficulty().bossHealthMult()
                * (1.0 + 0.35 * Math.max(0, instance.getMembers().size() - 1));
        AttributeInstance hpAttr = boss.getAttribute(Attribute.MAX_HEALTH);
        if (hpAttr != null) {
            hpAttr.setBaseValue(maxHp);
        }
        boss.setHealth(maxHp);
        boss.setRemoveWhenFarAway(false);
        boss.customName(BaseMenu.colorizeItemText(def.displayName()));
        boss.setCustomNameVisible(true);
        boss.getPersistentDataContainer().set(instPdcKey, PersistentDataType.STRING, instance.getInstanceId());
        boss.getPersistentDataContainer().set(bossPdcKey, PersistentDataType.STRING, def.id());

        BossBar.Color barColor;
        try {
            barColor = BossBar.Color.valueOf(def.bossBarColor());
        } catch (IllegalArgumentException ex) {
            barColor = BossBar.Color.PURPLE;
        }
        BossBar bar = BossBar.bossBar(
                BaseMenu.colorizeItemText(def.displayName() + " &8[P1]"),
                1.0f,
                barColor,
                BossBar.Overlay.NOTCHED_10
        );

        instance.setBossEntityId(boss.getUniqueId());
        instance.setBossId(def.id());
        instance.setBossSpawned(true);
        activeBosses.put(instance.getInstanceId(), new ActiveBossState(instance, def, boss.getUniqueId(), maxHp, bar));
        return boss;
    }

    public BossDef getBossDefForInstance(String instanceId) {
        ActiveBossState state = activeBosses.get(instanceId);
        return state != null ? state.def : null;
    }

    public double getDamageCapForInstance(String instanceId, double fallbackMaxHp) {
        ActiveBossState state = activeBosses.get(instanceId);
        if (state == null) {
            return fallbackMaxHp * 0.09;
        }
        return state.maxHealth * state.def.damageCapPercent();
    }

    public void tickAll() {
        long now = System.currentTimeMillis();
        for (ActiveBossState state : activeBosses.values()) {
            Entity ent = Bukkit.getEntity(state.entityId);
            if (!(ent instanceof LivingEntity boss) || !boss.isValid() || boss.isDead()) {
                hideBar(state);
                activeBosses.remove(state.instance.getInstanceId());
                continue;
            }
            double ratio = Math.clamp(boss.getHealth() / state.maxHealth, 0.0, 1.0);
            int phase = ratio <= state.def.phaseTwoThreshold() ? 2 : 1;
            if (phase == 2 && !state.phaseTwoTriggered) {
                state.phaseTwoTriggered = true;
                announceBossSubTitle(state.instance, "&c&l⚠ " + state.def.displayName() + " &c進入第二階段！", Sound.ENTITY_WITHER_SPAWN);
                boss.getWorld().spawnParticle(Particle.EXPLOSION_EMITTER, boss.getLocation(), 1, 0, 0, 0, 0);
            }
            state.bossBar.progress((float) ratio);
            state.bossBar.name(BaseMenu.colorizeItemText(state.def.displayName() + (phase == 2 ? " &c&l[P2 狂怒]" : " &8[P1]")));
            for (UUID memberId : state.instance.getMembers()) {
                Player p = Bukkit.getPlayer(memberId);
                if (p != null && p.isOnline() && p.getWorld().equals(boss.getWorld())) {
                    p.showBossBar(state.bossBar);
                }
            }

            if (state.windupBusy) {
                continue;
            }
            Player target = findNearestPlayer(state.instance, boss.getLocation(), 24.0);
            if (target == null) {
                continue;
            }
            List<BossSkillDef> skills = state.def.skills();
            for (int i = 0; i < skills.size(); i++) {
                BossSkillDef sk = skills.get(i);
                if (phase < sk.minPhase()) continue;
                long readyAt = state.skillCooldownUntil.getOrDefault(i, 0L);
                if (now >= readyAt) {
                    state.skillCooldownUntil.put(i, now + sk.cooldownSeconds() * 1000L);
                    scheduleSkillWithWindup(state, boss, target, sk);
                    break;
                }
            }
        }
    }

    private void scheduleSkillWithWindup(ActiveBossState state, LivingEntity boss, Player target, BossSkillDef sk) {
        state.windupBusy = true;
        Location anchor = switch (sk.type()) {
            case GROUND_SLAM -> boss.getLocation().clone();
            case BLINK_STRIKE, HAZARD_RING -> target.getLocation().clone();
            default -> boss.getLocation().clone();
        };

        // 空主標題 SubTitle 短警語（絕不佔用 ActionBar，避開 mcMMO 經驗條）
        announceBossSubTitle(state.instance, sk.warningMessage(), Sound.BLOCK_NOTE_BLOCK_PLING);
        drawWarningRing(anchor, sk.radius(), sk.type() == DungeonModels.BossSkillType.HAZARD_RING ? Color.fromRGB(80, 220, 255) : Color.fromRGB(255, 55, 55));

        int half = Math.max(10, sk.windupTicks() / 2);
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (boss.isValid() && !boss.isDead()) {
                drawWarningRing(anchor, sk.radius(), Color.fromRGB(255, 190, 40));
            }
        }, half);

        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            state.windupBusy = false;
            if (!boss.isValid() || boss.isDead()) {
                return;
            }
            executeSkill(state.instance, boss, target, anchor, sk);
        }, sk.windupTicks());
    }

    private void executeSkill(DungeonInstance instance, LivingEntity boss, Player target, Location anchor, BossSkillDef sk) {
        double dmg = sk.damage() * instance.getDifficulty().mobDamageMult();
        switch (sk.type()) {
            case GROUND_SLAM -> {
                anchor.getWorld().spawnParticle(Particle.EXPLOSION, anchor.clone().add(0, 0.5, 0), 4, 1.0, 0.3, 1.0, 0.05);
                anchor.getWorld().playSound(anchor, Sound.ENTITY_GENERIC_EXPLODE, 0.9f, 0.75f);
                for (Player p : anchor.getWorld().getPlayers()) {
                    if (instance.getMembers().contains(p.getUniqueId())
                            && p.getLocation().distanceSquared(anchor) <= sk.radius() * sk.radius()) {
                        p.damage(dmg, boss);
                        Vector push = p.getLocation().toVector().subtract(anchor.toVector()).normalize().multiply(0.9).setY(0.42);
                        p.setVelocity(push);
                    }
                }
            }
            case SUMMON_ADDS -> {
                PlacedRoom room = instance.getBossRoom();
                if (room == null) return;
                List<Location> spawns = room.markers().mobSpawns();
                int spawned = 0;
                for (int i = 0; i < sk.count(); i++) {
                    if (instance.getActiveMobIds().size() >= config.getMaxMobsPerInstance()) break;
                    Location loc = spawns.isEmpty()
                            ? boss.getLocation().clone().add((i == 0 ? -2 : 2), 0, 0)
                            : spawns.get(i % spawns.size());
                    Entity add = loc.getWorld().spawnEntity(loc, sk.summonType());
                    if (add instanceof LivingEntity le) {
                        le.setRemoveWhenFarAway(false);
                        instance.getActiveMobIds().add(le.getUniqueId());
                        spawned++;
                    }
                }
                if (spawned > 0) {
                    boss.getWorld().playSound(boss.getLocation(), Sound.ENTITY_EVOKER_PREPARE_SUMMON, 1.0f, 0.9f);
                }
            }
            case PROJECTILE_VOLLEY -> {
                if (!target.isOnline() || !target.getWorld().equals(boss.getWorld())) return;
                Vector baseDir = target.getEyeLocation().toVector().subtract(boss.getEyeLocation().toVector()).normalize();
                int count = Math.clamp(sk.count(), 3, 5);
                for (int i = 0; i < count; i++) {
                    double angle = Math.toRadians((i - (count - 1) / 2.0) * 14.0);
                    double cos = Math.cos(angle);
                    double sin = Math.sin(angle);
                    Vector dir = new Vector(
                            baseDir.getX() * cos - baseDir.getZ() * sin,
                            baseDir.getY(),
                            baseDir.getX() * sin + baseDir.getZ() * cos
                    ).normalize();
                    WitherSkull skull = boss.getWorld().spawn(boss.getEyeLocation().add(dir), WitherSkull.class);
                    skull.setShooter(boss);
                    skull.setDirection(dir);
                    skull.setVelocity(dir.multiply(0.85));
                }
                boss.getWorld().playSound(boss.getLocation(), Sound.ENTITY_WITHER_SHOOT, 0.9f, 1.1f);
            }
            case BLINK_STRIKE -> {
                boss.teleport(anchor);
                anchor.getWorld().spawnParticle(Particle.SWEEP_ATTACK, anchor.clone().add(0, 1.0, 0), 3, 0.5, 0.3, 0.5, 0.0);
                anchor.getWorld().playSound(anchor, Sound.ENTITY_ENDERMAN_TELEPORT, 1.0f, 1.2f);
                for (Player p : anchor.getWorld().getPlayers()) {
                    if (instance.getMembers().contains(p.getUniqueId())
                            && p.getLocation().distanceSquared(anchor) <= 9.0) {
                        p.damage(dmg, boss);
                    }
                }
            }
            case HAZARD_RING -> {
                if ("LIGHTNING".equalsIgnoreCase(sk.hazardKind())) {
                    anchor.getWorld().strikeLightningEffect(anchor);
                    anchor.getWorld().playSound(anchor, Sound.ENTITY_LIGHTNING_BOLT_THUNDER, 0.8f, 1.1f);
                    for (Player p : anchor.getWorld().getPlayers()) {
                        if (instance.getMembers().contains(p.getUniqueId())
                                && p.getLocation().distanceSquared(anchor) <= sk.radius() * sk.radius()) {
                            p.damage(dmg, boss);
                        }
                    }
                } else {
                    AreaEffectCloud cloud = anchor.getWorld().spawn(anchor, AreaEffectCloud.class);
                    cloud.setRadius((float) sk.radius());
                    cloud.setDuration(100);
                    cloud.setColor(Color.fromRGB(65, 195, 75));
                    cloud.addCustomEffect(new PotionEffect(PotionEffectType.POISON, 60, 0), true);
                    anchor.getWorld().playSound(anchor, Sound.ENTITY_SPLASH_POTION_BREAK, 0.9f, 0.8f);
                }
            }
        }
    }

    private void drawWarningRing(Location center, double radius, Color color) {
        if (center.getWorld() == null) return;
        Particle.DustOptions dust = new Particle.DustOptions(color, 1.5f);
        int points = 20;
        for (int i = 0; i < points; i++) {
            double angle = (2.0 * Math.PI * i) / points;
            double x = center.getX() + Math.cos(angle) * radius;
            double z = center.getZ() + Math.sin(angle) * radius;
            center.getWorld().spawnParticle(Particle.DUST, x, center.getY() + 0.15, z, 1, 0, 0, 0, 0, dust);
        }
    }

    private void announceBossSubTitle(DungeonInstance instance, String subTitleText, Sound sound) {
        Title title = Title.title(
                Component.empty(),
                BaseMenu.colorizeItemText(subTitleText),
                Title.Times.times(Duration.ZERO, Duration.ofMillis(1200), Duration.ofMillis(200))
        );
        for (UUID memberId : instance.getMembers()) {
            Player p = Bukkit.getPlayer(memberId);
            if (p != null && p.isOnline()) {
                p.showTitle(title);
                if (sound != null) {
                    p.playSound(p.getLocation(), sound, 0.85f, 1.35f);
                }
            }
        }
    }

    private Player findNearestPlayer(DungeonInstance instance, Location loc, double maxDist) {
        double bestSq = maxDist * maxDist;
        Player best = null;
        for (UUID memberId : instance.getMembers()) {
            Player p = Bukkit.getPlayer(memberId);
            if (p == null || !p.isOnline() || !p.getWorld().equals(loc.getWorld())) continue;
            double d = p.getLocation().distanceSquared(loc);
            if (d <= bestSq) {
                bestSq = d;
                best = p;
            }
        }
        return best;
    }

    public void cleanupInstance(String instanceId) {
        ActiveBossState state = activeBosses.remove(instanceId);
        if (state != null) {
            hideBar(state);
        }
    }

    private void hideBar(ActiveBossState state) {
        for (UUID memberId : state.instance.getMembers()) {
            Player p = Bukkit.getPlayer(memberId);
            if (p != null && p.isOnline()) {
                p.hideBossBar(state.bossBar);
            }
        }
    }

    public void shutdown() {
        for (ActiveBossState state : activeBosses.values()) {
            hideBar(state);
        }
        activeBosses.clear();
    }
}
