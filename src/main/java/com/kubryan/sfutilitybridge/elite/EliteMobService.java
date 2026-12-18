package com.kubryan.sfutilitybridge.elite;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.combat.CombatRecursionGuard;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import com.kubryan.sfutilitybridge.land.Claim;
import com.kubryan.sfutilitybridge.land.ClaimManager;
import com.kubryan.sfutilitybridge.land.LandFlag;
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.world.EntitiesLoadEvent;
import org.bukkit.event.world.EntitiesUnloadEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitTask;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 菁英怪核心服務：
 * <ul>
 *     <li>3×3 區塊原子冷卻鍵 {@link ChunkGroupKey}（使用 {@code Math.floorDiv} 正確處理負座標）</li>
 *     <li>自然白名單轉換（遵守領地 {@link LandFlag#MONSTER_SPAWN}，排除召喚小怪）</li>
 *     <li>冪等 {@code sfu_elite_*} 屬性套用（首次轉換補滿血；區塊重載保留血量比例）</li>
 *     <li>{@link EntityDamageByEntityEvent} 傷害縮放 {@code 1 + (mult - 1) * entityDamageScale}</li>
 *     <li>8 種菁英詞綴（受 {@link CombatRecursionGuard} 保護；爆裂不破方塊；召喚小怪 0 掉落／0 經驗／0 mcMMO）</li>
 *     <li>以 {@link EntitiesLoadEvent}／{@link EntitiesUnloadEvent} 管理活躍清單與距離內 BossBar</li>
 *     <li>單一共享掉落池 + 個人／合作傷害歸屬追蹤 + 單隻菁英 mcMMO 經驗上限</li>
 * </ul>
 */
public final class EliteMobService implements Listener {

    public record ChunkGroupKey(UUID worldId, int groupX, int groupZ) {
        public static ChunkGroupKey fromChunk(UUID worldId, int chunkX, int chunkZ) {
            return new ChunkGroupKey(worldId, Math.floorDiv(chunkX, 3), Math.floorDiv(chunkZ, 3));
        }
    }

    private static final String MODIFIER_PREFIX = "sfu_elite_";

    private final SFUtilityBridge plugin;
    private final EliteConfig config;
    private final WorldTierResolver worldTierResolver;
    private volatile EliteLootProvider lootProvider;

    private final NamespacedKey eliteStarsKey;
    private final NamespacedKey eliteAffixesKey;
    private final NamespacedKey eliteWorldTierKey;
    private final NamespacedKey eliteMinionKey;

    private final Map<ChunkGroupKey, Long> chunkGroupCooldowns = new ConcurrentHashMap<>();
    private final Map<UUID, BossBar> activeBossBars = new ConcurrentHashMap<>();
    private final Map<UUID, Map<UUID, Double>> damageTracker = new ConcurrentHashMap<>();
    private final Map<UUID, Long> summonerCooldowns = new ConcurrentHashMap<>();
    private final Map<UUID, Double> mcmmoXpEarnedOnElite = new ConcurrentHashMap<>();
    private final Map<UUID, UUID> lastCombatTargetByPlayer = new ConcurrentHashMap<>();

    private BukkitTask bossBarTask;

    public EliteMobService(
            SFUtilityBridge plugin,
            EliteConfig config,
            WorldTierResolver worldTierResolver
    ) {
        this.plugin = plugin;
        this.config = config;
        this.worldTierResolver = worldTierResolver;
        this.eliteStarsKey = new NamespacedKey(plugin, "sfu_elite_stars");
        this.eliteAffixesKey = new NamespacedKey(plugin, "sfu_elite_affixes");
        this.eliteWorldTierKey = new NamespacedKey(plugin, "sfu_elite_world_tier");
        this.eliteMinionKey = new NamespacedKey(plugin, "sfu_elite_minion");
    }

    public void setLootProvider(EliteLootProvider lootProvider) {
        this.lootProvider = lootProvider;
    }

    public void start() {
        stopBossBarTask();
        bossBarTask = Bukkit.getScheduler().runTaskTimer(plugin, this::tickBossBars, 20L, 15L);
    }

    public void shutdown() {
        stopBossBarTask();
        for (BossBar bar : activeBossBars.values()) {
            for (Player p : Bukkit.getOnlinePlayers()) {
                p.hideBossBar(bar);
            }
        }
        activeBossBars.clear();
        damageTracker.clear();
        summonerCooldowns.clear();
        mcmmoXpEarnedOnElite.clear();
        lastCombatTargetByPlayer.clear();
        chunkGroupCooldowns.clear();
    }

    private void stopBossBarTask() {
        if (bossBarTask != null) {
            bossBarTask.cancel();
            bossBarTask = null;
        }
    }

    public boolean isElite(Entity entity) {
        if (!(entity instanceof LivingEntity living)) {
            return false;
        }
        return living.getPersistentDataContainer().has(eliteStarsKey, PersistentDataType.INTEGER);
    }

    public boolean isMinion(Entity entity) {
        if (!(entity instanceof LivingEntity living)) {
            return false;
        }
        return living.getPersistentDataContainer().has(eliteMinionKey, PersistentDataType.BYTE);
    }

    public int getEliteStars(LivingEntity entity) {
        Integer stars = entity.getPersistentDataContainer().get(eliteStarsKey, PersistentDataType.INTEGER);
        return stars != null ? stars : 0;
    }

    public Set<EliteAffix> getEliteAffixes(LivingEntity entity) {
        String raw = entity.getPersistentDataContainer().get(eliteAffixesKey, PersistentDataType.STRING);
        Set<EliteAffix> set = EnumSet.noneOf(EliteAffix.class);
        if (raw == null || raw.isBlank()) {
            return set;
        }
        for (String token : raw.split(",")) {
            EliteAffix a = EliteAffix.fromId(token);
            if (a != null) {
                set.add(a);
            }
        }
        return set;
    }

    /**
     * 將指定生物轉換為菁英怪（冪等，支援管理員手動生成與自然轉換）。
     */
    public void convertToElite(LivingEntity entity, EliteTier tier, int worldTier, boolean initialHeal) {
        if (entity == null || tier == null) {
            return;
        }
        List<EliteAffix> pool = new ArrayList<>(List.of(EliteAffix.values()));
        Collections.shuffle(pool, ThreadLocalRandom.current());
        int count = Math.min(tier.getAffixCount(), pool.size());
        Set<EliteAffix> chosen = EnumSet.noneOf(EliteAffix.class);
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < count; i++) {
            EliteAffix a = pool.get(i);
            chosen.add(a);
            if (!sb.isEmpty()) {
                sb.append(',');
            }
            sb.append(a.getId());
        }

        PersistentDataContainer pdc = entity.getPersistentDataContainer();
        pdc.set(eliteStarsKey, PersistentDataType.INTEGER, tier.getStars());
        pdc.set(eliteAffixesKey, PersistentDataType.STRING, sb.toString());
        pdc.set(eliteWorldTierKey, PersistentDataType.INTEGER, Math.max(0, worldTier));

        applyEliteAttributesIdempotent(entity, tier, worldTier, chosen, initialHeal);
        updateEliteNameAndBar(entity, tier, chosen);
    }

    private void applyEliteAttributesIdempotent(
            LivingEntity entity,
            EliteTier tier,
            int worldTier,
            Set<EliteAffix> affixes,
            boolean initialHeal
    ) {
        AttributeInstance maxHpAttr = entity.getAttribute(Attribute.MAX_HEALTH);
        double ratioBefore = 1.0;
        if (maxHpAttr != null && maxHpAttr.getValue() > 0.0 && !initialHeal) {
            ratioBefore = Math.clamp(entity.getHealth() / maxHpAttr.getValue(), 0.01, 1.0);
        }

        // 先移除舊 sfu_elite_* 修飾符
        removeEliteModifiers(entity, Attribute.MAX_HEALTH);
        removeEliteModifiers(entity, Attribute.MOVEMENT_SPEED);
        removeEliteModifiers(entity, Attribute.ARMOR);
        removeEliteModifiers(entity, Attribute.KNOCKBACK_RESISTANCE);

        double worldScale = 1.0 + Math.max(0, worldTier) * 0.25;
        double hpMult = tier.getHealthMultiplier() * worldScale;
        if (affixes.contains(EliteAffix.TANK)) {
            hpMult *= 1.35;
        }
        addEliteModifier(entity, Attribute.MAX_HEALTH, "health", hpMult - 1.0, AttributeModifier.Operation.ADD_SCALAR);

        if (affixes.contains(EliteAffix.SWIFT)) {
            addEliteModifier(entity, Attribute.MOVEMENT_SPEED, "swift", 0.30, AttributeModifier.Operation.ADD_SCALAR);
        }
        if (affixes.contains(EliteAffix.TANK)) {
            addEliteModifier(entity, Attribute.ARMOR, "tank_armor", 6.0, AttributeModifier.Operation.ADD_NUMBER);
            addEliteModifier(entity, Attribute.KNOCKBACK_RESISTANCE, "tank_kb", 0.5, AttributeModifier.Operation.ADD_NUMBER);
        }

        if (maxHpAttr != null) {
            double newMax = maxHpAttr.getValue();
            if (initialHeal) {
                entity.setHealth(newMax);
            } else {
                entity.setHealth(Math.clamp(newMax * ratioBefore, 1.0, newMax));
            }
        }
    }

    private void removeEliteModifiers(LivingEntity entity, Attribute attr) {
        AttributeInstance inst = entity.getAttribute(attr);
        if (inst == null) {
            return;
        }
        for (AttributeModifier mod : new ArrayList<>(inst.getModifiers())) {
            NamespacedKey key = mod.getKey();
            if (key != null && key.getKey().startsWith(MODIFIER_PREFIX)) {
                inst.removeModifier(mod);
            }
        }
    }

    private void addEliteModifier(
            LivingEntity entity,
            Attribute attr,
            String suffix,
            double amount,
            AttributeModifier.Operation op
    ) {
        AttributeInstance inst = entity.getAttribute(attr);
        if (inst == null || Math.abs(amount) < 0.0001) {
            return;
        }
        inst.addModifier(new AttributeModifier(new NamespacedKey(plugin, MODIFIER_PREFIX + suffix), amount, op));
    }

    private void updateEliteNameAndBar(LivingEntity entity, EliteTier tier, Set<EliteAffix> affixes) {
        StringBuilder affixTags = new StringBuilder();
        for (EliteAffix a : affixes) {
            affixTags.append(" ").append(a.getColorCode()).append("[").append(a.getDisplayName()).append("]");
        }
        Component title = BaseMenu.colorizeItemText(
                tier.getColorCode() + "&l" + tier.getTitlePrefix() + " &f"
                        + entity.getType().name().toLowerCase().replace('_', ' ') + affixTags
        );
        entity.customName(title);
        entity.setCustomNameVisible(true);

        BossBar bar = activeBossBars.computeIfAbsent(
                entity.getUniqueId(),
                id -> BossBar.bossBar(title, 1.0f, tier.getBarColor(), BossBar.Overlay.PROGRESS)
        );
        bar.name(title);
        updateBarProgress(entity, bar);
    }

    private void updateBarProgress(LivingEntity entity, BossBar bar) {
        AttributeInstance maxHpAttr = entity.getAttribute(Attribute.MAX_HEALTH);
        double maxHp = maxHpAttr != null ? maxHpAttr.getValue() : 20.0;
        float progress = (float) Math.clamp(entity.getHealth() / Math.max(1.0, maxHp), 0.0, 1.0);
        bar.progress(progress);
    }

    private void tickBossBars() {
        if (!config.isEnabled() || activeBossBars.isEmpty()) {
            return;
        }
        double rangeSq = config.getBossBarRange() * config.getBossBarRange();
        Iterator<Map.Entry<UUID, BossBar>> it = activeBossBars.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<UUID, BossBar> entry = it.next();
            Entity ent = Bukkit.getEntity(entry.getKey());
            BossBar bar = entry.getValue();
            if (!(ent instanceof LivingEntity living) || !living.isValid() || living.isDead()) {
                for (Player p : Bukkit.getOnlinePlayers()) {
                    p.hideBossBar(bar);
                }
                it.remove();
                continue;
            }
            updateBarProgress(living, bar);
            Location loc = living.getLocation();
            for (Player p : Bukkit.getOnlinePlayers()) {
                if (p.getWorld().equals(loc.getWorld()) && p.getLocation().distanceSquared(loc) <= rangeSq) {
                    p.showBossBar(bar);
                } else {
                    p.hideBossBar(bar);
                }
            }
        }
    }

    // ==================== 事件監聽 ====================

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onCreatureSpawn(CreatureSpawnEvent event) {
        if (!config.isEnabled()) {
            return;
        }
        if (event.getSpawnReason() != CreatureSpawnEvent.SpawnReason.NATURAL) {
            return;
        }
        LivingEntity entity = event.getEntity();
        if (isMinion(entity) || isElite(entity)) {
            return;
        }
        if (plugin.getApotheosisManager() != null && plugin.getApotheosisManager().isExcludedFromElite(entity)) {
            return;
        }
        if (!config.getNaturalWhitelist().contains(entity.getType())) {
            return;
        }

        // 檢查領地是否禁止生怪
        ClaimManager cm = plugin.getClaimManager();
        if (cm != null && cm.settings().isEnabled()) {
            Claim claim = cm.getClaimAt(event.getLocation());
            if (claim != null && !cm.flagResolver().resolveEnvironmentFlag(claim, LandFlag.MONSTER_SPAWN)) {
                return;
            }
        }

        if (ThreadLocalRandom.current().nextDouble() >= config.getNaturalSpawnChance()) {
            return;
        }

        // 原子化 3×3 區塊冷卻檢查
        Location loc = event.getLocation();
        ChunkGroupKey key = ChunkGroupKey.fromChunk(loc.getWorld().getUID(), loc.getBlockX() >> 4, loc.getBlockZ() >> 4);
        long now = System.currentTimeMillis();
        long cdMs = config.getChunkGroupCooldownMillis();
        boolean[] allowed = {false};
        chunkGroupCooldowns.compute(key, (k, lastTime) -> {
            if (lastTime == null || (now - lastTime) >= cdMs) {
                allowed[0] = true;
                return now;
            }
            return lastTime;
        });
        if (!allowed[0]) {
            return;
        }

        int worldTier = worldTierResolver.resolve(loc.getWorld());
        EliteTier tier = EliteTier.rollForWorldTier(worldTier, ThreadLocalRandom.current().nextDouble());
        convertToElite(entity, tier, worldTier, true);
    }

    @EventHandler
    public void onEntitiesLoad(EntitiesLoadEvent event) {
        if (!config.isEnabled()) {
            return;
        }
        for (Entity entity : event.getEntities()) {
            if (entity instanceof LivingEntity living && isElite(living)) {
                int stars = getEliteStars(living);
                int worldTier = living.getPersistentDataContainer().getOrDefault(eliteWorldTierKey, PersistentDataType.INTEGER, 0);
                EliteTier tier = EliteTier.fromStars(stars);
                Set<EliteAffix> affixes = getEliteAffixes(living);
                applyEliteAttributesIdempotent(living, tier, worldTier, affixes, false);
                updateEliteNameAndBar(living, tier, affixes);
            }
        }
    }

    @EventHandler
    public void onEntitiesUnload(EntitiesUnloadEvent event) {
        for (Entity entity : event.getEntities()) {
            BossBar bar = activeBossBars.remove(entity.getUniqueId());
            if (bar != null) {
                for (Player p : Bukkit.getOnlinePlayers()) {
                    p.hideBossBar(bar);
                }
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onEliteCombat(EntityDamageByEntityEvent event) {
        if (!config.isEnabled()) {
            return;
        }

        // 記錄玩家最近攻擊對象（供 mcMMO 經驗上限／召喚小怪 0 經驗判定）
        Player attackerPlayer = resolveAttackingPlayer(event.getDamager());
        if (attackerPlayer != null && event.getEntity() instanceof LivingEntity targetLiving) {
            lastCombatTargetByPlayer.put(attackerPlayer.getUniqueId(), targetLiving.getUniqueId());
        }

        if (CombatRecursionGuard.isInGuardedDamage()) {
            return;
        }

        // 1. 菁英怪攻擊目標：統一在此套用傷害倍率縮放（含箭矢／藥水）＋嗜血／劇毒／狂暴
        LivingEntity eliteAttacker = resolveEliteDamager(event.getDamager());
        if (eliteAttacker != null) {
            EliteTier tier = EliteTier.fromStars(getEliteStars(eliteAttacker));
            Set<EliteAffix> affixes = getEliteAffixes(eliteAttacker);
            int worldTier = eliteAttacker.getPersistentDataContainer().getOrDefault(eliteWorldTierKey, PersistentDataType.INTEGER, 0);

            double rawMult = tier.getRawDamageMultiplier() * (1.0 + worldTier * 0.15);
            if (affixes.contains(EliteAffix.BERSERK)) {
                AttributeInstance maxHpAttr = eliteAttacker.getAttribute(Attribute.MAX_HEALTH);
                double maxHp = maxHpAttr != null ? maxHpAttr.getValue() : 20.0;
                if (maxHp > 0.0 && (eliteAttacker.getHealth() / maxHp) <= 0.45) {
                    rawMult *= 1.35;
                }
            }
            double scaledMult = config.scaleDamageMultiplier(rawMult);
            double finalDmg = event.getDamage() * scaledMult;
            event.setDamage(finalDmg);

            if (affixes.contains(EliteAffix.LIFESTEAL)) {
                AttributeInstance maxHpAttr = eliteAttacker.getAttribute(Attribute.MAX_HEALTH);
                double maxHp = maxHpAttr != null ? maxHpAttr.getValue() : 20.0;
                eliteAttacker.setHealth(Math.min(maxHp, eliteAttacker.getHealth() + Math.min(finalDmg * 0.25, 6.0)));
            }
            if (affixes.contains(EliteAffix.VENOM) && event.getEntity() instanceof LivingEntity victim) {
                victim.addPotionEffect(new PotionEffect(PotionEffectType.POISON, 60, 0, true, true));
            }
        }

        // 2. 菁英怪受擊：追蹤玩家傷害歸屬＋反傷／召喚詞綴
        if (event.getEntity() instanceof LivingEntity eliteVictim && isElite(eliteVictim)) {
            if (attackerPlayer != null) {
                damageTracker.computeIfAbsent(eliteVictim.getUniqueId(), k -> new ConcurrentHashMap<>())
                        .merge(attackerPlayer.getUniqueId(), event.getFinalDamage(), Double::sum);
            }
            Set<EliteAffix> affixes = getEliteAffixes(eliteVictim);
            if (affixes.contains(EliteAffix.THORNS) && attackerPlayer != null) {
                double reflect = Math.min(event.getDamage() * 0.15, 5.0);
                if (reflect > 0.2) {
                    CombatRecursionGuard.runOnce(() -> attackerPlayer.damage(reflect, eliteVictim));
                }
            }
            if (affixes.contains(EliteAffix.SUMMONER) && attackerPlayer != null) {
                trySummonMinions(eliteVictim);
            }
        }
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
                minion.customName(BaseMenu.colorizeItemText("&d[召喚僕從]"));
                minion.setCustomNameVisible(true);
                AttributeInstance maxHp = minion.getAttribute(Attribute.MAX_HEALTH);
                if (maxHp != null) {
                    maxHp.setBaseValue(10.0);
                    minion.setHealth(10.0);
                }
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onEntityDeath(EntityDeathEvent event) {
        LivingEntity entity = event.getEntity();

        // 召喚小怪：0 掉落、0 原版經驗
        if (isMinion(entity)) {
            event.getDrops().clear();
            event.setDroppedExp(0);
            return;
        }

        if (!isElite(entity)) {
            return;
        }

        UUID id = entity.getUniqueId();
        BossBar bar = activeBossBars.remove(id);
        if (bar != null) {
            for (Player p : Bukkit.getOnlinePlayers()) {
                p.hideBossBar(bar);
            }
        }
        summonerCooldowns.remove(id);
        mcmmoXpEarnedOnElite.remove(id);

        EliteTier tier = EliteTier.fromStars(getEliteStars(entity));
        Set<EliteAffix> affixes = getEliteAffixes(entity);
        int worldTier = entity.getPersistentDataContainer().getOrDefault(eliteWorldTierKey, PersistentDataType.INTEGER, 0);

        // 爆裂詞綴：死亡純傷害爆炸（絕不破壞方塊）
        if (affixes.contains(EliteAffix.VOLATILE)) {
            Location loc = entity.getLocation();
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

        // 驗算傷害歸屬（單一共享掉落池，不依人數倍增）
        Map<UUID, Double> contrib = damageTracker.remove(id);
        AttributeInstance maxHpAttr = entity.getAttribute(Attribute.MAX_HEALTH);
        double maxHp = maxHpAttr != null ? maxHpAttr.getValue() : 20.0;

        Set<UUID> qualifiedIds = evaluateLootContributors(
                contrib != null ? contrib : Map.of(),
                maxHp,
                config.getLootMode(),
                config.getIndividualMinRatio(),
                config.getCoopMinTotalRatio()
        );

        event.setDroppedExp(event.getDroppedExp() * tier.getExpMultiplier());

        if (!qualifiedIds.isEmpty() && lootProvider != null) {
            Set<Player> contributors = new HashSet<>();
            for (UUID uid : qualifiedIds) {
                Player p = Bukkit.getPlayer(uid);
                if (p != null && p.isOnline()) {
                    contributors.add(p);
                }
            }
            List<ItemStack> sharedDrops = lootProvider.generateSharedDrops(tier, worldTier, entity.getLocation(), contributors);
            event.getDrops().addAll(sharedDrops);
        }
    }

    /**
     * 純 Java 傷害歸屬判斷（便於 JUnit 5 單元測試）。
     */
    public static Set<UUID> evaluateLootContributors(
            Map<UUID, Double> damageByPlayer,
            double eliteMaxHp,
            EliteConfig.LootMode mode,
            double individualMinRatio,
            double coopMinTotalRatio
    ) {
        if (damageByPlayer == null || damageByPlayer.isEmpty() || eliteMaxHp <= 0.0) {
            return Set.of();
        }
        Set<UUID> qualified = new HashSet<>();
        if (mode == EliteConfig.LootMode.COOP_TOTAL) {
            double totalPlayerDmg = 0.0;
            for (double d : damageByPlayer.values()) {
                totalPlayerDmg += Math.max(0.0, d);
            }
            if ((totalPlayerDmg / eliteMaxHp) >= coopMinTotalRatio) {
                for (Map.Entry<UUID, Double> e : damageByPlayer.entrySet()) {
                    if (e.getValue() > 0.0) {
                        qualified.add(e.getKey());
                    }
                }
            }
        } else {
            for (Map.Entry<UUID, Double> e : damageByPlayer.entrySet()) {
                if ((e.getValue() / eliteMaxHp) >= individualMinRatio) {
                    qualified.add(e.getKey());
                }
            }
        }
        return qualified;
    }

    /**
     * 供 {@code McMmoBridgeManager} 呼叫：對菁英怪限制單隻 mcMMO 經驗總上限，對召喚小怪回傳 0。
     *
     * @return 允許發放的經驗值（回傳 {@code < 0} 表示非菁英／小怪不干預；{@code 0} 表示攔截）。
     */
    public float filterMcMmoXp(Player player, float rawXp) {
        if (!config.isEnabled() || player == null || rawXp <= 0f) {
            return -1f;
        }
        UUID targetId = lastCombatTargetByPlayer.get(player.getUniqueId());
        if (targetId == null) {
            return -1f;
        }
        Entity target = Bukkit.getEntity(targetId);
        if (target == null) {
            return -1f;
        }
        if (isMinion(target)) {
            return 0f;
        }
        if (!isElite(target)) {
            return -1f;
        }
        int cap = config.getMcmmoXpCapPerElite();
        if (cap <= 0) {
            return 0f;
        }
        double already = mcmmoXpEarnedOnElite.getOrDefault(targetId, 0.0);
        double remaining = Math.max(0.0, cap - already);
        if (remaining <= 0.0) {
            return 0f;
        }
        double allowed = Math.min(rawXp, remaining);
        mcmmoXpEarnedOnElite.put(targetId, already + allowed);
        return (float) allowed;
    }

    private Player resolveAttackingPlayer(Entity damager) {
        if (damager instanceof Player p) {
            return p;
        }
        if (damager instanceof Projectile proj && proj.getShooter() instanceof Player p) {
            return p;
        }
        return null;
    }

    private LivingEntity resolveEliteDamager(Entity damager) {
        if (damager instanceof LivingEntity living && isElite(living)) {
            return living;
        }
        if (damager instanceof Projectile proj && proj.getShooter() instanceof LivingEntity living && isElite(living)) {
            return living;
        }
        return null;
    }
}
