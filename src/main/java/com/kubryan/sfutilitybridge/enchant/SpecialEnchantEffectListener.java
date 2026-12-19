package com.kubryan.sfutilitybridge.enchant;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.combat.CombatBalanceCalculator;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.Levelled;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.AbstractArrow;
import org.bukkit.entity.Arrow;
import org.bukkit.entity.Creeper;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Item;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Piglin;
import org.bukkit.entity.Player;
import org.bukkit.entity.Skeleton;
import org.bukkit.entity.WitherSkeleton;
import org.bukkit.entity.Zombie;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockDropItemEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.EntityShootBowEvent;
import org.bukkit.event.entity.FoodLevelChangeEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerItemDamageEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.inventory.EquipmentSlotGroup;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.Damageable;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 實作全部 30 種特殊附魔（含 6 種負面詛咒）的遊戲內效果。
 */
public final class SpecialEnchantEffectListener implements Listener {

    private static final long LAVA_REVERT_MS = 5000L;
    private static final long THUNDER_COOLDOWN_MS = 4000L;
    private static final long VITAL_WARD_COOLDOWN_MS = 20_000L;
    private static final BlockFace[] HORIZONTAL_FACES = {
            BlockFace.NORTH, BlockFace.SOUTH, BlockFace.EAST, BlockFace.WEST
    };

    private static final Map<Material, Material> SMELT_MAP = SpecialEnchantUtil.SMELT_MAP;

    private final SFUtilityBridge plugin;
    private final SpecialEnchantUtil util;

    private final NamespacedKey windHunterLevelKey;
    private final NamespacedKey windHunterOriginXKey;
    private final NamespacedKey windHunterOriginYKey;
    private final NamespacedKey windHunterOriginZKey;
    private final NamespacedKey arrowRecoveryLevelKey;
    private final NamespacedKey weaknessCurseArrowKey;
    private final NamespacedKey heavyCurseAttrKey;

    /** 熔岩行者產生的臨時黑曜石座標 -> 預計還原時間（ms） */
    private final Map<BlockKey, Long> tempObsidian = new ConcurrentHashMap<>();
    /** 靈魂綁定待歸還裝備（玩家 UUID -> 保留物品） */
    private final Map<UUID, List<ItemStack>> soulboundPending = new ConcurrentHashMap<>();
    /** 雷霆打擊與不屈護體冷卻時間戳（ms） */
    private final Map<UUID, Long> thunderCooldowns = new ConcurrentHashMap<>();
    private final Map<UUID, Long> vitalWardCooldowns = new ConcurrentHashMap<>();
    /** 追蹤由裝備附魔賦予的常駐效果，避免誤刪玩家喝的藥水 */
    private final Set<UUID> nightVisionActive = ConcurrentHashMap.newKeySet();
    private final Set<UUID> springStepActive = ConcurrentHashMap.newKeySet();

    private BukkitTask tickTask;

    private record BlockKey(String world, int x, int y, int z) {
        static BlockKey of(Block b) {
            return new BlockKey(b.getWorld().getName(), b.getX(), b.getY(), b.getZ());
        }
    }

    public SpecialEnchantEffectListener(SFUtilityBridge plugin, SpecialEnchantUtil util) {
        this.plugin = plugin;
        this.util = util;
        this.windHunterLevelKey = new NamespacedKey(plugin, "wind_hunter_lvl");
        this.windHunterOriginXKey = new NamespacedKey(plugin, "wind_hunter_ox");
        this.windHunterOriginYKey = new NamespacedKey(plugin, "wind_hunter_oy");
        this.windHunterOriginZKey = new NamespacedKey(plugin, "wind_hunter_oz");
        this.arrowRecoveryLevelKey = new NamespacedKey(plugin, "arrow_recovery_lvl");
        this.weaknessCurseArrowKey = new NamespacedKey(plugin, "curse_weakness_arrow");
        this.heavyCurseAttrKey = new NamespacedKey(plugin, "special_curse_heavy");
    }

    public void start() {
        stopTask();
        // 每 10 ticks 巡檢一次：還原到期臨時黑曜石 & 同步沉重詛咒移速
        this.tickTask = Bukkit.getScheduler().runTaskTimer(plugin, this::tickEffects, 10L, 10L);
    }

    public void shutdown() {
        stopTask();
        // 關服時立即還原所有臨時黑曜石，避免留下永久方塊
        for (BlockKey key : tempObsidian.keySet()) {
            revertObsidian(key);
        }
        tempObsidian.clear();
        for (Player p : Bukkit.getOnlinePlayers()) {
            removeHeavyCurseModifier(p);
            clearManagedArmorEffects(p);
        }
        thunderCooldowns.clear();
        vitalWardCooldowns.clear();
        nightVisionActive.clear();
        springStepActive.clear();
    }

    private void stopTask() {
        if (tickTask != null) {
            tickTask.cancel();
            tickTask = null;
        }
    }

    private void tickEffects() {
        long now = System.currentTimeMillis();
        Iterator<Map.Entry<BlockKey, Long>> it = tempObsidian.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<BlockKey, Long> entry = it.next();
            if (now >= entry.getValue()) {
                revertObsidian(entry.getKey());
                it.remove();
            }
        }

        for (Player player : Bukkit.getOnlinePlayers()) {
            syncHeavyCurse(player);
            syncPassiveArmorEffects(player);
        }
    }

    private void syncPassiveArmorEffects(Player player) {
        UUID uid = player.getUniqueId();
        ItemStack helmet = player.getInventory().getHelmet();
        boolean hasNightVision = helmet != null && !helmet.getType().isAir()
                && !util.isInsuredBroken(helmet) && util.hasEnchant(helmet, SpecialEnchantment.NIGHT_VISION);
        if (hasNightVision) {
            player.addPotionEffect(new PotionEffect(PotionEffectType.NIGHT_VISION, 300, 0, true, false, false));
            nightVisionActive.add(uid);
        } else if (nightVisionActive.remove(uid)) {
            player.removePotionEffect(PotionEffectType.NIGHT_VISION);
        }

        ItemStack boots = player.getInventory().getBoots();
        boolean bootsUsable = boots != null && !boots.getType().isAir() && !util.isInsuredBroken(boots);
        if (bootsUsable && util.hasEnchant(boots, SpecialEnchantment.DOLPHIN_GRACE) && player.isInWater()) {
            player.addPotionEffect(new PotionEffect(PotionEffectType.DOLPHINS_GRACE, 60, 0, true, false, false));
        }

        int springLvl = bootsUsable ? util.getLevel(boots, SpecialEnchantment.SPRING_STEP) : 0;
        if (springLvl > 0) {
            player.addPotionEffect(new PotionEffect(PotionEffectType.JUMP_BOOST, 45, Math.min(1, springLvl - 1), true, false, false));
            springStepActive.add(uid);
        } else if (springStepActive.remove(uid)) {
            player.removePotionEffect(PotionEffectType.JUMP_BOOST);
        }
    }

    private void clearManagedArmorEffects(Player player) {
        UUID uid = player.getUniqueId();
        if (nightVisionActive.remove(uid)) {
            player.removePotionEffect(PotionEffectType.NIGHT_VISION);
        }
        if (springStepActive.remove(uid)) {
            player.removePotionEffect(PotionEffectType.JUMP_BOOST);
        }
    }

    private void revertObsidian(BlockKey key) {
        World w = Bukkit.getWorld(key.world());
        if (w == null || !w.isChunkLoaded(key.x() >> 4, key.z() >> 4)) {
            return;
        }
        Block block = w.getBlockAt(key.x(), key.y(), key.z());
        if (block.getType() == Material.OBSIDIAN) {
            block.setType(Material.LAVA, true);
        }
    }

    // ==================== 1. 熔岩行者 & 2. 攀爬 ====================

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlayerMove(PlayerMoveEvent event) {
        Player player = event.getPlayer();
        ItemStack boots = player.getInventory().getBoots();
        if (boots == null || boots.getType().isAir() || util.isInsuredBroken(boots)) {
            return;
        }

        // 熔岩行者：腳下 3×3 源頭岩漿暫時凝結為不可挖掘的黑曜石
        if (util.hasEnchant(boots, SpecialEnchantment.LAVA_WALKER)) {
            Location to = event.getTo();
            if (to != null) {
                Block feetBelow = to.getBlock().getRelative(BlockFace.DOWN);
                long expireAt = System.currentTimeMillis() + LAVA_REVERT_MS;
                for (int dx = -1; dx <= 1; dx++) {
                    for (int dz = -1; dz <= 1; dz++) {
                        Block b = feetBelow.getRelative(dx, 0, dz);
                        if (b.getType() == Material.LAVA
                                && b.getBlockData() instanceof Levelled levelled
                                && levelled.getLevel() == 0
                                && b.getRelative(BlockFace.UP).isPassable()) {
                            b.setType(Material.OBSIDIAN, false);
                            tempObsidian.put(BlockKey.of(b), expireAt);
                        } else if (b.getType() == Material.OBSIDIAN && tempObsidian.containsKey(BlockKey.of(b))) {
                            tempObsidian.put(BlockKey.of(b), expireAt);
                        }
                    }
                }
            }
        }

        // 攀爬：貼牆且未蹲下時，水平移動會獲得向上爬升速度
        int climbLvl = util.getLevel(boots, SpecialEnchantment.CLIMB);
        if (climbLvl > 0 && !player.isSneaking() && !player.isFlying() && !player.isGliding()) {
            Location from = event.getFrom();
            Location to = event.getTo();
            if (to != null && (Math.abs(to.getX() - from.getX()) > 0.005 || Math.abs(to.getZ() - from.getZ()) > 0.005)) {
                if (isTouchingSolidWall(player)) {
                    Vector vel = player.getVelocity();
                    double upSpeed = 0.16 + 0.05 * climbLvl;
                    if (vel.getY() < upSpeed) {
                        player.setVelocity(new Vector(vel.getX(), upSpeed, vel.getZ()));
                        player.setFallDistance(0f);
                    }
                }
            }
        }
    }

    private static boolean isTouchingSolidWall(Player player) {
        Location loc = player.getLocation();
        Block body = loc.getBlock();
        double fracX = loc.getX() - Math.floor(loc.getX());
        double fracZ = loc.getZ() - Math.floor(loc.getZ());
        for (BlockFace face : HORIZONTAL_FACES) {
            Block adj = body.getRelative(face);
            if (!adj.getType().isSolid()) {
                continue;
            }
            boolean close = switch (face) {
                case EAST -> fracX >= 0.65;
                case WEST -> fracX <= 0.35;
                case SOUTH -> fracZ >= 0.65;
                case NORTH -> fracZ <= 0.35;
                default -> false;
            };
            if (close) {
                return true;
            }
        }
        return false;
    }

    // 防止挖取熔岩行者產生的臨時黑曜石 + 攔截保險鎖定工具挖方塊
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBlockBreak(BlockBreakEvent event) {
        if (tempObsidian.containsKey(BlockKey.of(event.getBlock()))) {
            event.setCancelled(true);
            return;
        }
        ItemStack hand = event.getPlayer().getInventory().getItemInMainHand();
        if (util.isInsuredBroken(hand)) {
            event.setCancelled(true);
            event.getPlayer().sendActionBar(BaseMenu.colorizeItemText("&c此物品已觸發「保險」保護，請先修復耐久後再使用！"));
            return;
        }
        // 鈍鋒詛咒
        if (util.hasEnchant(hand, SpecialEnchantment.CURSE_BLUNT)) {
            event.getPlayer().addPotionEffect(new PotionEffect(PotionEffectType.MINING_FATIGUE, 60, 0, true, false));
        }
        // 厄運詛咒（挖礦經驗 -25%）
        if (util.hasEnchant(hand, SpecialEnchantment.CURSE_MISFORTUNE) && event.getExpToDrop() > 0) {
            event.setExpToDrop(Math.max(0, (int) Math.floor(event.getExpToDrop() * 0.75)));
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onInteractInsured(PlayerInteractEvent event) {
        if (util.isInsuredBroken(event.getItem())) {
            event.setCancelled(true);
            event.getPlayer().sendActionBar(BaseMenu.colorizeItemText("&c此物品已觸發「保險」保護，請先修復耐久後再使用！"));
        }
    }

    // ==================== 3. 經驗保護 & 11. 培根 ====================

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPlayerDamaged(EntityDamageEvent event) {
        if (!(event.getEntity() instanceof Player player)) {
            return;
        }
        if (event.getCause() == EntityDamageEvent.DamageCause.KILL || event.getCause() == EntityDamageEvent.DamageCause.VOID) {
            return;
        }

        int expProtPieces = 0;
        int baconTotalLevels = 0;
        int vitalWardLevel = 0;
        for (ItemStack armor : player.getInventory().getArmorContents()) {
            if (armor == null || armor.getType().isAir() || util.isInsuredBroken(armor)) {
                continue;
            }
            if (util.hasEnchant(armor, SpecialEnchantment.EXP_PROTECTION)) {
                expProtPieces++;
            }
            baconTotalLevels += util.getLevel(armor, SpecialEnchantment.BACON);
            vitalWardLevel = Math.max(vitalWardLevel, util.getLevel(armor, SpecialEnchantment.VITAL_WARD));
        }

        // 不屈護體：生命低於 30% 受擊觸發抗性 I（2.5s／4s，冷卻 20s）
        if (vitalWardLevel > 0 && event.getDamage() > 0) {
            AttributeInstance maxHpAttr = player.getAttribute(Attribute.MAX_HEALTH);
            double maxHp = maxHpAttr != null ? maxHpAttr.getValue() : 20.0;
            if (maxHp > 0 && (player.getHealth() - event.getFinalDamage()) <= maxHp * 0.30) {
                long now = System.currentTimeMillis();
                Long last = vitalWardCooldowns.get(player.getUniqueId());
                if (last == null || (now - last) >= VITAL_WARD_COOLDOWN_MS) {
                    vitalWardCooldowns.put(player.getUniqueId(), now);
                    int ticks = vitalWardLevel >= 2 ? 80 : 50;
                    player.addPotionEffect(new PotionEffect(PotionEffectType.RESISTANCE, ticks, 0, true, true));
                    player.getWorld().playSound(player.getLocation(), Sound.BLOCK_ANVIL_LAND, 0.4f, 1.8f);
                    player.sendActionBar(BaseMenu.colorizeItemText("&b[不屈護體] &f觸發抗性保護！"));
                }
            }
        }

        // 經驗保護：每件減傷 4%，最高 16%，依傷害消耗經驗
        if (expProtPieces > 0 && event.getDamage() > 0) {
            int xpCost = Math.max(1, (int) Math.ceil(event.getDamage() * 1.5));
            if (player.getTotalExperience() >= xpCost || player.getLevel() > 0) {
                double reduction = Math.min(0.16, expProtPieces * 0.04);
                event.setDamage(event.getDamage() * (1.0 - reduction));
                player.giveExp(-xpCost);
            }
        }

        // 培根：受到至少 1 顆心（2.0）傷害時有機率噴出烤豬排（四件 III = 12 級約 60%）
        if (baconTotalLevels > 0 && event.getFinalDamage() >= 2.0) {
            double chance = Math.min(0.60, baconTotalLevels * 0.05);
            if (ThreadLocalRandom.current().nextDouble() < chance) {
                Item dropped = player.getWorld().dropItemNaturally(player.getLocation().add(0, 0.8, 0), new ItemStack(Material.COOKED_PORKCHOP, 1));
                dropped.setPickupDelay(15);
                player.getWorld().playSound(player.getLocation(), Sound.ENTITY_PIG_AMBIENT, 0.8f, 1.2f);
            }
        }
    }

    // ==================== 4. 獵風（射箭標記） ====================

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onShootBow(EntityShootBowEvent event) {
        if (!(event.getEntity() instanceof Player) || !(event.getProjectile() instanceof AbstractArrow arrow)) {
            return;
        }
        ItemStack bow = event.getBow();
        if (bow == null || util.isInsuredBroken(bow)) {
            return;
        }
        PersistentDataContainer pdc = arrow.getPersistentDataContainer();
        int windLvl = util.getLevel(bow, SpecialEnchantment.WIND_HUNTER);
        if (windLvl > 0 && arrow instanceof Arrow) {
            Location loc = event.getEntity().getLocation();
            pdc.set(windHunterLevelKey, PersistentDataType.INTEGER, windLvl);
            pdc.set(windHunterOriginXKey, PersistentDataType.DOUBLE, loc.getX());
            pdc.set(windHunterOriginYKey, PersistentDataType.DOUBLE, loc.getY());
            pdc.set(windHunterOriginZKey, PersistentDataType.DOUBLE, loc.getZ());
        }
        int recLvl = util.getLevel(bow, SpecialEnchantment.ARROW_RECOVERY);
        if (recLvl > 0) {
            pdc.set(arrowRecoveryLevelKey, PersistentDataType.INTEGER, recLvl);
        }
        if (util.hasEnchant(bow, SpecialEnchantment.CURSE_WEAKNESS)) {
            pdc.set(weaknessCurseArrowKey, PersistentDataType.BYTE, (byte) 1);
        }
    }

    // ==================== 4. 獵風命中 / 5. ㄉㄨㄞㄉㄨㄞ / 6. 吸血 / 保險攔截 ====================

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onEntityDamageByEntity(EntityDamageByEntityEvent event) {
        // 攔截保險待修復武器攻擊 & 近戰特殊附魔
        if (event.getDamager() instanceof Player attacker) {
            ItemStack mainHand = attacker.getInventory().getItemInMainHand();
            if (util.isInsuredBroken(mainHand)) {
                event.setCancelled(true);
                attacker.sendActionBar(BaseMenu.colorizeItemText("&c此武器已觸發「保險」保護，請先修復耐久後再使用！"));
                return;
            }

            // 虛弱詛咒：攻擊傷害降低 15%
            if (util.hasEnchant(mainHand, SpecialEnchantment.CURSE_WEAKNESS)) {
                event.setDamage(event.getDamage() * 0.85);
            }

            if (event.getEntity() instanceof LivingEntity victim) {
                long now = System.currentTimeMillis();

                // 背刺：從目標背後攻擊額外 +20%／+35%
                int backstabLvl = util.getLevel(mainHand, SpecialEnchantment.BACKSTAB);
                if (backstabLvl > 0) {
                    Vector atkDir = attacker.getLocation().getDirection().setY(0);
                    Vector vicDir = victim.getLocation().getDirection().setY(0);
                    if (atkDir.lengthSquared() > 0.001 && vicDir.lengthSquared() > 0.001
                            && atkDir.normalize().dot(vicDir.normalize()) > 0.50) {
                        double bonus = (backstabLvl >= 2) ? 1.35 : 1.20;
                        event.setDamage(event.getDamage() * bonus);
                        victim.getWorld().spawnParticle(Particle.CRIT, victim.getLocation().add(0, 1.1, 0), 8, 0.25, 0.25, 0.25, 0.1);
                    }
                }

                // 空襲重擊：空中墜落命中額外 +15%／+30%
                int aerialLvl = util.getLevel(mainHand, SpecialEnchantment.AERIAL_STRIKE);
                if (aerialLvl > 0 && !attacker.isOnGround() && attacker.getFallDistance() >= 1.2f
                        && attacker.getVelocity().getY() < -0.05) {
                    double bonus = (aerialLvl >= 2) ? 1.30 : 1.15;
                    event.setDamage(event.getDamage() * bonus);
                    victim.getWorld().spawnParticle(Particle.CLOUD, victim.getLocation().add(0, 0.6, 0), 6, 0.3, 0.2, 0.3, 0.05);
                }

                // 追命斬：正常蓄力近戰命中時，額外造成目標已損生命值 3% 傷害（PvE 上限 10.0／PvP 上限 6.0）
                if (util.hasEnchant(mainHand, SpecialEnchantment.REAPER_EDGE) && attacker.getAttackCooldown() >= 0.85f) {
                    AttributeInstance vicMaxAttr = victim.getAttribute(Attribute.MAX_HEALTH);
                    double vicMaxHp = vicMaxAttr != null ? vicMaxAttr.getValue() : 20.0;
                    double cap = (victim instanceof Player)
                            ? CombatBalanceCalculator.REAPER_EDGE_MAX_PVP_BONUS
                            : CombatBalanceCalculator.REAPER_EDGE_MAX_PVE_BONUS;
                    double extra = CombatBalanceCalculator.computeMissingHpBonusDamage(
                            victim.getHealth(),
                            vicMaxHp,
                            CombatBalanceCalculator.REAPER_EDGE_MISSING_HP_RATIO,
                            cap
                    );
                    if (extra >= 0.1) {
                        event.setDamage(event.getDamage() + extra);
                        victim.getWorld().spawnParticle(Particle.SWEEP_ATTACK, victim.getLocation().add(0, 1.0, 0), 1, 0.1, 0.1, 0.1, 0);
                        if (extra >= 1.5) {
                            attacker.sendActionBar(BaseMenu.colorizeItemText(
                                    String.format("&c追命斬 &7(已損 3%%)：&e+%.1f", extra)));
                        }
                    }
                }

                // 霜寒之觸：緩速 I（2s／3.5s）
                int frostLvl = util.getLevel(mainHand, SpecialEnchantment.FROST_ASPECT);
                if (frostLvl > 0) {
                    int ticks = frostLvl >= 2 ? 70 : 40;
                    victim.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, ticks, 0, true, true));
                    victim.getWorld().spawnParticle(Particle.SNOWFLAKE, victim.getLocation().add(0, 1.0, 0), 8, 0.3, 0.3, 0.3, 0.02);
                }

                // 淬毒之刃：中毒 I（3s／4s）
                int venomLvl = util.getLevel(mainHand, SpecialEnchantment.VENOM_BLADE);
                if (venomLvl > 0 && ThreadLocalRandom.current().nextDouble() < (venomLvl >= 2 ? 0.35 : 0.20)) {
                    int ticks = venomLvl >= 2 ? 80 : 60;
                    victim.addPotionEffect(new PotionEffect(PotionEffectType.POISON, ticks, 0, true, true));
                }

                // 凋零之握：凋零 I（2.5s／3.5s）
                int witherLvl = util.getLevel(mainHand, SpecialEnchantment.WITHER_TOUCH);
                if (witherLvl > 0 && ThreadLocalRandom.current().nextDouble() < (witherLvl >= 2 ? 0.28 : 0.15)) {
                    int ticks = witherLvl >= 2 ? 70 : 50;
                    victim.addPotionEffect(new PotionEffect(PotionEffectType.WITHER, ticks, 0, true, true));
                }

                // 雷霆打擊：戶外／雨天命中降下無破壞視覺雷電，冷卻 4s
                int thunderLvl = util.getLevel(mainHand, SpecialEnchantment.THUNDER_STRIKE);
                if (thunderLvl > 0) {
                    World w = victim.getWorld();
                    Location vLoc = victim.getLocation();
                    boolean outdoorsOrStorm = w.hasStorm() || w.getHighestBlockYAt(vLoc) <= vLoc.getBlockY() + 1;
                    double chance = thunderLvl >= 2 ? 0.22 : 0.12;
                    Long lastThunder = thunderCooldowns.get(attacker.getUniqueId());
                    if (outdoorsOrStorm && (lastThunder == null || (now - lastThunder) >= THUNDER_COOLDOWN_MS)
                            && ThreadLocalRandom.current().nextDouble() < chance) {
                        thunderCooldowns.put(attacker.getUniqueId(), now);
                        w.strikeLightningEffect(vLoc);
                        event.setDamage(event.getDamage() + (thunderLvl >= 2 ? 3.5 : 2.0));
                    }
                }

                // 吸血：共用 CombatBalanceCalculator 冷卻與單次回復上限
                int lifestealLvl = util.getLevel(mainHand, SpecialEnchantment.LIFESTEAL);
                if (lifestealLvl > 0) {
                    double chance = 0.12 * lifestealLvl;
                    if (ThreadLocalRandom.current().nextDouble() < chance
                            && CombatBalanceCalculator.tryConsumeHealCooldown(
                                    attacker.getUniqueId(), now, CombatBalanceCalculator.DEFAULT_LIFESTEAL_COOLDOWN_MS)) {
                        AttributeInstance maxHpAttr = attacker.getAttribute(Attribute.MAX_HEALTH);
                        double maxHp = maxHpAttr != null ? maxHpAttr.getValue() : 20.0;
                        double heal = CombatBalanceCalculator.clampLifestealHeal(
                                1.0 + 0.5 * lifestealLvl,
                                CombatBalanceCalculator.DEFAULT_MAX_LIFESTEAL_HEAL
                        );
                        attacker.setHealth(Math.min(maxHp, attacker.getHealth() + heal));
                        attacker.getWorld().spawnParticle(Particle.HEART, attacker.getLocation().add(0, 1.5, 0), 3, 0.3, 0.3, 0.3, 0);
                    }
                }
            }
        }

        // 投射物附魔（獵風／回收矢／虛弱詛咒）
        if (event.getDamager() instanceof AbstractArrow arrow) {
            PersistentDataContainer pdc = arrow.getPersistentDataContainer();
            if (pdc.has(weaknessCurseArrowKey, PersistentDataType.BYTE)) {
                event.setDamage(event.getDamage() * 0.85);
            }
            Integer lvl = pdc.get(windHunterLevelKey, PersistentDataType.INTEGER);
            if (lvl != null && lvl > 0) {
                Double ox = pdc.get(windHunterOriginXKey, PersistentDataType.DOUBLE);
                Double oy = pdc.get(windHunterOriginYKey, PersistentDataType.DOUBLE);
                Double oz = pdc.get(windHunterOriginZKey, PersistentDataType.DOUBLE);
                if (ox != null && oy != null && oz != null) {
                    Location hit = event.getEntity().getLocation();
                    double dist = Math.sqrt(Math.pow(hit.getX() - ox, 2) + Math.pow(hit.getY() - oy, 2) + Math.pow(hit.getZ() - oz, 2));
                    double bonus = Math.min(10.0 * lvl, dist * 0.08 * lvl);
                    if (bonus >= 0.5) {
                        event.setDamage(event.getDamage() + bonus);
                        if (arrow.getShooter() instanceof Player shooter) {
                            shooter.sendActionBar(BaseMenu.colorizeItemText(
                                    String.format("&b獵風增傷 &7(距離 %.1f 格)：&e+%.1f", dist, bonus)));
                        }
                    }
                }
            }
            Integer recLvl = pdc.get(arrowRecoveryLevelKey, PersistentDataType.INTEGER);
            if (recLvl != null && recLvl > 0 && event.getEntity() instanceof LivingEntity
                    && arrow.getShooter() instanceof Player shooter && shooter.isOnline()) {
                double chance = recLvl >= 2 ? 0.45 : 0.25;
                if (ThreadLocalRandom.current().nextDouble() < chance) {
                    HashMap<Integer, ItemStack> overflow = shooter.getInventory().addItem(new ItemStack(Material.ARROW, 1));
                    for (ItemStack drop : overflow.values()) {
                        shooter.getWorld().dropItemNaturally(shooter.getLocation(), drop);
                    }
                }
            }
        }

        // ㄉㄨㄞㄉㄨㄞ：舉盾成功格擋近戰攻擊時彈飛攻擊者
        if (event.getEntity() instanceof Player defender && defender.isBlocking()
                && event.getDamager() instanceof LivingEntity meleeAttacker) {
            int boingLvl = getActiveShieldBoingLevel(defender);
            if (boingLvl > 0) {
                Vector push = meleeAttacker.getLocation().toVector()
                        .subtract(defender.getLocation().toVector())
                        .setY(0);
                if (push.lengthSquared() < 0.001) {
                    push = defender.getLocation().getDirection().setY(0);
                }
                final Vector knockback = push.normalize().multiply(0.9 + 0.55 * boingLvl).setY(0.45 + 0.15 * boingLvl);
                Bukkit.getScheduler().runTask(plugin, () -> {
                    if (meleeAttacker.isValid() && !meleeAttacker.isDead()) {
                        meleeAttacker.setVelocity(knockback);
                    }
                });
                defender.getWorld().playSound(defender.getLocation(), Sound.ENTITY_SLIME_JUMP, 1.0f, 1.3f);
                defender.getWorld().spawnParticle(Particle.ITEM_SLIME, defender.getLocation().add(0, 1.0, 0), 10, 0.3, 0.3, 0.3, 0.05);
            }
        }
    }

    private int getActiveShieldBoingLevel(Player player) {
        ItemStack off = player.getInventory().getItemInOffHand();
        if (off.getType() == Material.SHIELD && !util.isInsuredBroken(off)) {
            int lvl = util.getLevel(off, SpecialEnchantment.BOING);
            if (lvl > 0) return lvl;
        }
        ItemStack main = player.getInventory().getItemInMainHand();
        if (main.getType() == Material.SHIELD && !util.isInsuredBroken(main)) {
            return util.getLevel(main, SpecialEnchantment.BOING);
        }
        return 0;
    }

    // ==================== 7. 斬首 & 9. 磁力吸附（擊殺） ====================

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onEntityDeath(EntityDeathEvent event) {
        Player killer = event.getEntity().getKiller();
        if (killer == null) {
            return;
        }
        ItemStack weapon = killer.getInventory().getItemInMainHand();
        if (weapon.getType().isAir() || util.isInsuredBroken(weapon)) {
            return;
        }

        // 厄運詛咒（擊殺經驗 -25%）
        if (util.hasEnchant(weapon, SpecialEnchantment.CURSE_MISFORTUNE) && event.getDroppedExp() > 0) {
            event.setDroppedExp(Math.max(0, (int) Math.floor(event.getDroppedExp() * 0.75)));
        }

        // 斬首
        int beheadLvl = util.getLevel(weapon, SpecialEnchantment.BEHEADING);
        if (beheadLvl > 0) {
            double chance = 0.06 * beheadLvl;
            if (ThreadLocalRandom.current().nextDouble() < chance) {
                ItemStack head = resolveMobHead(event.getEntity());
                if (head != null) {
                    event.getDrops().add(head);
                }
            }
        }

        // 磁力吸附（擊殺掉落物直接進背包）
        if (util.hasEnchant(weapon, SpecialEnchantment.MAGNET)) {
            Iterator<ItemStack> it = event.getDrops().iterator();
            while (it.hasNext()) {
                ItemStack drop = it.next();
                HashMap<Integer, ItemStack> overflow = killer.getInventory().addItem(drop);
                if (overflow.isEmpty()) {
                    it.remove();
                } else {
                    drop.setAmount(overflow.values().iterator().next().getAmount());
                }
            }
        }
    }

    private static ItemStack resolveMobHead(LivingEntity entity) {
        if (entity instanceof Zombie) return new ItemStack(Material.ZOMBIE_HEAD);
        if (entity instanceof Skeleton) return new ItemStack(Material.SKELETON_SKULL);
        if (entity instanceof Creeper) return new ItemStack(Material.CREEPER_HEAD);
        if (entity instanceof WitherSkeleton) return new ItemStack(Material.WITHER_SKELETON_SKULL);
        if (entity instanceof Piglin) return new ItemStack(Material.PIGLIN_HEAD);
        if (entity instanceof Player victim) {
            ItemStack skull = new ItemStack(Material.PLAYER_HEAD);
            if (skull.getItemMeta() instanceof SkullMeta sm) {
                sm.setOwningPlayer(victim);
                skull.setItemMeta(sm);
            }
            return skull;
        }
        return null;
    }

    // ==================== 8. 自動冶煉 & 9. 磁力吸附（挖掘） ====================

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBlockDropItem(BlockDropItemEvent event) {
        Player player = event.getPlayer();
        ItemStack tool = player.getInventory().getItemInMainHand();
        if (tool.getType().isAir() || util.isInsuredBroken(tool)) {
            return;
        }

        boolean autoSmelt = util.hasEnchant(tool, SpecialEnchantment.AUTO_SMELT)
                && tool.getEnchantmentLevel(Enchantment.SILK_TOUCH) <= 0;
        boolean magnet = util.hasEnchant(tool, SpecialEnchantment.MAGNET);

        if (!autoSmelt && !magnet) {
            return;
        }

        boolean smeltedAny = false;
        Iterator<Item> it = event.getItems().iterator();
        while (it.hasNext()) {
            Item itemEntity = it.next();
            ItemStack stack = itemEntity.getItemStack();
            if (autoSmelt) {
                Material smelted = SMELT_MAP.get(stack.getType());
                if (smelted != null) {
                    stack = new ItemStack(smelted, stack.getAmount());
                    itemEntity.setItemStack(stack);
                    smeltedAny = true;
                }
            }
            if (magnet) {
                HashMap<Integer, ItemStack> overflow = player.getInventory().addItem(stack);
                if (overflow.isEmpty()) {
                    it.remove();
                } else {
                    itemEntity.setItemStack(overflow.values().iterator().next());
                }
            }
        }

        if (smeltedAny) {
            Location loc = event.getBlock().getLocation().add(0.5, 0.5, 0.5);
            loc.getWorld().spawnParticle(Particle.FLAME, loc, 6, 0.25, 0.25, 0.25, 0.02);
        }
    }

    // ==================== 10. 保險（耐久耗盡鎖定不損毀） ====================

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onItemDamage(PlayerItemDamageEvent event) {
        ItemStack item = event.getItem();
        // 脆弱詛咒：額外 30% 機率多消耗 1 點耐久
        if (util.hasEnchant(item, SpecialEnchantment.CURSE_FRAGILE)
                && ThreadLocalRandom.current().nextDouble() < 0.30) {
            event.setDamage(event.getDamage() + 1);
        }
        if (!util.hasEnchant(item, SpecialEnchantment.INSURANCE)) {
            return;
        }
        int maxDur = item.getType().getMaxDurability();
        if (maxDur <= 0) {
            return;
        }
        ItemMeta meta = item.getItemMeta();
        if (!(meta instanceof Damageable dmg) || meta.isUnbreakable()) {
            return;
        }
        if (dmg.getDamage() + event.getDamage() >= maxDur) {
            event.setCancelled(true);
            dmg.setDamage(maxDur - 1);
            item.setItemMeta(meta);
            util.setInsuredBroken(item, true);

            Player player = event.getPlayer();
            player.playSound(player.getLocation(), Sound.BLOCK_ANVIL_LAND, 0.6f, 1.4f);
            player.sendActionBar(BaseMenu.colorizeItemText("&e[保險觸發] 物品耐久已耗盡並鎖定保護，請修復後繼續使用！"));

            // 若為穿戴中的盔甲，自動脫下移入背包（避免空血盔甲繼續生效）
            ItemStack[] armors = player.getInventory().getArmorContents();
            boolean unequipped = false;
            for (int i = 0; i < armors.length; i++) {
                if (armors[i] != null && armors[i].equals(item)) {
                    ItemStack toMove = armors[i].clone();
                    armors[i] = null;
                    unequipped = true;
                    HashMap<Integer, ItemStack> overflow = player.getInventory().addItem(toMove);
                    for (ItemStack drop : overflow.values()) {
                        player.getWorld().dropItemNaturally(player.getLocation(), drop);
                    }
                }
            }
            if (unequipped) {
                player.getInventory().setArmorContents(armors);
            }
        }
    }

    // ==================== 12. 沉重詛咒 & 13. 飢餓詛咒 ====================

    private void syncHeavyCurse(Player player) {
        int cursedPieces = 0;
        for (ItemStack armor : player.getInventory().getArmorContents()) {
            if (armor != null && !armor.getType().isAir() && !util.isInsuredBroken(armor)
                    && util.hasEnchant(armor, SpecialEnchantment.CURSE_HEAVY)) {
                cursedPieces++;
            }
        }
        AttributeInstance attr = player.getAttribute(Attribute.MOVEMENT_SPEED);
        if (attr == null) {
            return;
        }
        AttributeModifier existing = attr.getModifier(heavyCurseAttrKey);
        if (cursedPieces <= 0) {
            if (existing != null) {
                attr.removeModifier(heavyCurseAttrKey);
            }
            return;
        }
        double penalty = -Math.min(0.30, cursedPieces * 0.08);
        if (existing != null && Math.abs(existing.getAmount() - penalty) < 0.001) {
            return;
        }
        if (existing != null) {
            attr.removeModifier(heavyCurseAttrKey);
        }
        attr.addModifier(new AttributeModifier(
                heavyCurseAttrKey,
                penalty,
                AttributeModifier.Operation.MULTIPLY_SCALAR_1,
                EquipmentSlotGroup.ANY
        ));
    }

    private void removeHeavyCurseModifier(Player player) {
        AttributeInstance attr = player.getAttribute(Attribute.MOVEMENT_SPEED);
        if (attr != null) {
            AttributeModifier existing = attr.getModifier(heavyCurseAttrKey);
            if (existing != null) {
                attr.removeModifier(heavyCurseAttrKey);
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onFoodLevelChange(FoodLevelChangeEvent event) {
        if (!(event.getEntity() instanceof Player player)) {
            return;
        }
        if (event.getFoodLevel() >= player.getFoodLevel()) {
            return;
        }
        int cursedPieces = 0;
        for (ItemStack armor : player.getInventory().getArmorContents()) {
            if (armor != null && !armor.getType().isAir() && !util.isInsuredBroken(armor)
                    && util.hasEnchant(armor, SpecialEnchantment.CURSE_HUNGER)) {
                cursedPieces++;
            }
        }
        if (cursedPieces > 0 && ThreadLocalRandom.current().nextDouble() < Math.min(0.60, cursedPieces * 0.20)) {
            event.setFoodLevel(Math.max(0, event.getFoodLevel() - 1));
        }
    }

    // ==================== 靈魂綁定（死亡保留、重生歸還、防複製） ====================

    @EventHandler(priority = EventPriority.HIGH)
    public void onPlayerDeath(PlayerDeathEvent event) {
        if (event.getKeepInventory()) {
            return;
        }
        Player player = event.getEntity();
        List<ItemStack> saved = new ArrayList<>();
        Iterator<ItemStack> it = event.getDrops().iterator();
        while (it.hasNext()) {
            ItemStack drop = it.next();
            if (drop != null && !drop.getType().isAir() && util.hasEnchant(drop, SpecialEnchantment.SOULBOUND)) {
                saved.add(drop.clone());
                it.remove();
            }
        }
        if (!saved.isEmpty()) {
            soulboundPending.computeIfAbsent(player.getUniqueId(), k -> new ArrayList<>()).addAll(saved);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerRespawn(PlayerRespawnEvent event) {
        returnSoulboundItems(event.getPlayer());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerJoin(PlayerJoinEvent event) {
        returnSoulboundItems(event.getPlayer());
    }

    private void returnSoulboundItems(Player player) {
        List<ItemStack> items = soulboundPending.remove(player.getUniqueId());
        if (items == null || items.isEmpty()) {
            return;
        }
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (!player.isOnline()) {
                soulboundPending.computeIfAbsent(player.getUniqueId(), k -> new ArrayList<>()).addAll(items);
                return;
            }
            for (ItemStack item : items) {
                HashMap<Integer, ItemStack> overflow = player.getInventory().addItem(item);
                for (ItemStack left : overflow.values()) {
                    player.getWorld().dropItemNaturally(player.getLocation(), left);
                }
            }
            player.sendMessage(BaseMenu.colorizeItemText("&d[靈魂綁定] &a已自動歸還 &f" + items.size() + " &a件綁定裝備。"));
        });
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent event) {
        Player p = event.getPlayer();
        UUID uid = p.getUniqueId();
        removeHeavyCurseModifier(p);
        clearManagedArmorEffects(p);
        thunderCooldowns.remove(uid);
        vitalWardCooldowns.remove(uid);
        CombatBalanceCalculator.clearPlayerState(uid);
    }
}
