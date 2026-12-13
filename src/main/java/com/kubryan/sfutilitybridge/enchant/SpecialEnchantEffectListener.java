package com.kubryan.sfutilitybridge.enchant;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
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
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerItemDamageEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlotGroup;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.Damageable;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Vector;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 實作全部 13 種特殊附魔（含 2 種負面詛咒）的遊戲內效果。
 */
public final class SpecialEnchantEffectListener implements Listener {

    private static final long LAVA_REVERT_MS = 5000L;
    private static final BlockFace[] HORIZONTAL_FACES = {
            BlockFace.NORTH, BlockFace.SOUTH, BlockFace.EAST, BlockFace.WEST
    };

    private static final Map<Material, Material> SMELT_MAP = Map.ofEntries(
            Map.entry(Material.RAW_IRON, Material.IRON_INGOT),
            Map.entry(Material.RAW_GOLD, Material.GOLD_INGOT),
            Map.entry(Material.RAW_COPPER, Material.COPPER_INGOT),
            Map.entry(Material.ANCIENT_DEBRIS, Material.NETHERITE_SCRAP),
            Map.entry(Material.COBBLESTONE, Material.STONE),
            Map.entry(Material.COBBLED_DEEPSLATE, Material.DEEPSLATE),
            Map.entry(Material.SAND, Material.GLASS),
            Map.entry(Material.RED_SAND, Material.GLASS),
            Map.entry(Material.CLAY_BALL, Material.BRICK),
            Map.entry(Material.NETHERRACK, Material.NETHER_BRICK),
            Map.entry(Material.WET_SPONGE, Material.SPONGE)
    );

    private final SFUtilityBridge plugin;
    private final SpecialEnchantUtil util;

    private final NamespacedKey windHunterLevelKey;
    private final NamespacedKey windHunterOriginXKey;
    private final NamespacedKey windHunterOriginYKey;
    private final NamespacedKey windHunterOriginZKey;
    private final NamespacedKey heavyCurseAttrKey;

    /** 熔岩行者產生的臨時黑曜石座標 -> 預計還原時間（ms） */
    private final Map<BlockKey, Long> tempObsidian = new ConcurrentHashMap<>();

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
        }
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
        for (ItemStack armor : player.getInventory().getArmorContents()) {
            if (armor == null || armor.getType().isAir() || util.isInsuredBroken(armor)) {
                continue;
            }
            if (util.hasEnchant(armor, SpecialEnchantment.EXP_PROTECTION)) {
                expProtPieces++;
            }
            baconTotalLevels += util.getLevel(armor, SpecialEnchantment.BACON);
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
        if (!(event.getEntity() instanceof Player) || !(event.getProjectile() instanceof Arrow arrow)) {
            return;
        }
        ItemStack bow = event.getBow();
        if (bow == null || util.isInsuredBroken(bow)) {
            return;
        }
        int lvl = util.getLevel(bow, SpecialEnchantment.WIND_HUNTER);
        if (lvl <= 0) {
            return;
        }
        Location loc = event.getEntity().getLocation();
        PersistentDataContainer pdc = arrow.getPersistentDataContainer();
        pdc.set(windHunterLevelKey, PersistentDataType.INTEGER, lvl);
        pdc.set(windHunterOriginXKey, PersistentDataType.DOUBLE, loc.getX());
        pdc.set(windHunterOriginYKey, PersistentDataType.DOUBLE, loc.getY());
        pdc.set(windHunterOriginZKey, PersistentDataType.DOUBLE, loc.getZ());
    }

    // ==================== 4. 獵風命中 / 5. ㄉㄨㄞㄉㄨㄞ / 6. 吸血 / 保險攔截 ====================

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onEntityDamageByEntity(EntityDamageByEntityEvent event) {
        // 攔截保險待修復武器攻擊
        if (event.getDamager() instanceof Player attacker) {
            ItemStack mainHand = attacker.getInventory().getItemInMainHand();
            if (util.isInsuredBroken(mainHand)) {
                event.setCancelled(true);
                attacker.sendActionBar(BaseMenu.colorizeItemText("&c此武器已觸發「保險」保護，請先修復耐久後再使用！"));
                return;
            }

            // 吸血：近戰命中回復生命
            int lifestealLvl = util.getLevel(mainHand, SpecialEnchantment.LIFESTEAL);
            if (lifestealLvl > 0 && event.getEntity() instanceof LivingEntity && !(event.getEntity() instanceof Player && event.isCancelled())) {
                double chance = 0.12 * lifestealLvl;
                if (ThreadLocalRandom.current().nextDouble() < chance) {
                    AttributeInstance maxHpAttr = attacker.getAttribute(Attribute.MAX_HEALTH);
                    double maxHp = maxHpAttr != null ? maxHpAttr.getValue() : 20.0;
                    double heal = 1.0 + 0.5 * lifestealLvl;
                    attacker.setHealth(Math.min(maxHp, attacker.getHealth() + heal));
                    attacker.getWorld().spawnParticle(Particle.HEART, attacker.getLocation().add(0, 1.5, 0), 3, 0.3, 0.3, 0.3, 0);
                }
            }
        }

        // 獵風：依箭矢飛行距離追加傷害
        if (event.getDamager() instanceof Arrow arrow) {
            PersistentDataContainer pdc = arrow.getPersistentDataContainer();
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

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent event) {
        removeHeavyCurseModifier(event.getPlayer());
    }
}
