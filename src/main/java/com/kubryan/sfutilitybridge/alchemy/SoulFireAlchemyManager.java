package com.kubryan.sfutilitybridge.alchemy;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.land.Claim;
import com.kubryan.sfutilitybridge.land.ClaimManager;
import com.kubryan.sfutilitybridge.land.LandFlag;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityCombustByBlockEvent;
import org.bukkit.event.entity.EntityCombustEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Vector;

import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 靈魂火焰世界內轉化（Soul Fire Alchemy）：
 * <p>
 * 玩家或投擲器將純原版可轉化物品（沙子／紅沙／泥土／火把／燈籠／營火）丟入藍色靈魂火焰（{@link Material#SOUL_FIRE}）時，
 * 自動攔截火焰燒毀並每 {@code interval-ticks} 分批轉化（每批最多 {@code batch-size} 顆），
 * 產物輕輕彈出並附帶短暫防火保護；每批完成後有機率熄滅該格靈魂火焰。
 */
public final class SoulFireAlchemyManager implements Listener {

    private static final Map<Material, Material> RECIPES = Map.of(
            Material.SAND, Material.SOUL_SAND,
            Material.RED_SAND, Material.SOUL_SAND,
            Material.DIRT, Material.SOUL_SOIL,
            Material.TORCH, Material.SOUL_TORCH,
            Material.LANTERN, Material.SOUL_LANTERN,
            Material.CAMPFIRE, Material.SOUL_CAMPFIRE
    );

    private final SFUtilityBridge plugin;

    private volatile boolean enabled = true;
    private volatile int batchSize = 8;
    private volatile int intervalTicks = 10;
    private volatile double extinguishChance = 0.15;
    private volatile int outputFireproofTicks = 100;

    /** 正在靈魂火焰中等待分批轉化的掉落物實體 UUID（itemId -> 綁定的靈魂火焰位置） */
    private final Map<UUID, Location> activeItems = new ConcurrentHashMap<>();
    /** 剛轉化完成的產物（或熄火後剩餘原物）防火到期時間（毫秒） */
    private final Map<UUID, Long> fireproofUntilMillis = new ConcurrentHashMap<>();

    private BukkitTask tickTask;

    public SoulFireAlchemyManager(SFUtilityBridge plugin) {
        this.plugin = plugin;
        loadConfig();
    }

    public void loadConfig() {
        FileConfiguration cfg = plugin.getConfig();
        String p = "soul-fire-alchemy";
        this.enabled = cfg.getBoolean(p + ".enabled", true);
        this.batchSize = Math.clamp(cfg.getInt(p + ".batch-size", 8), 1, 64);
        this.intervalTicks = Math.clamp(cfg.getInt(p + ".interval-ticks", 10), 2, 100);
        this.extinguishChance = Math.clamp(cfg.getDouble(p + ".extinguish-chance", 0.15), 0.0, 1.0);
        this.outputFireproofTicks = Math.clamp(cfg.getInt(p + ".output-fireproof-ticks", 100), 20, 600);
    }

    public boolean isFeatureEnabled() {
        return enabled;
    }

    public int getBatchSize() {
        return batchSize;
    }

    public int getIntervalTicks() {
        return intervalTicks;
    }

    public double getExtinguishChance() {
        return extinguishChance;
    }

    public void start() {
        stopTask();
        if (!enabled) {
            return;
        }
        tickTask = Bukkit.getScheduler().runTaskTimer(plugin, this::processActiveBatches, intervalTicks, intervalTicks);
    }

    public void reload() {
        loadConfig();
        start();
    }

    public void shutdown() {
        stopTask();
        activeItems.clear();
        fireproofUntilMillis.clear();
    }

    private void stopTask() {
        if (tickTask != null) {
            tickTask.cancel();
            tickTask = null;
        }
    }

    /**
     * 查詢原版材料的靈魂火焰轉化結果；不支援時回傳 {@code null}。
     */
    public static Material resolveResult(Material input) {
        return input == null ? null : RECIPES.get(input);
    }

    public static Map<Material, Material> getRecipes() {
        return RECIPES;
    }

    /**
     * 僅允許無自訂 Meta／無 Slimefun 標籤的純原版物品進行轉化，避免誤燒自訂裝備或材料。
     */
    public static boolean isEligiblePlainItem(ItemStack stack) {
        if (stack == null || stack.getType().isAir() || stack.getAmount() <= 0) {
            return false;
        }
        if (resolveResult(stack.getType()) == null) {
            return false;
        }
        return !stack.hasItemMeta();
    }

    /**
     * 計算單批可轉化數量。
     */
    public static int computeBatchTake(int stackAmount, int configuredBatchSize) {
        if (stackAmount <= 0 || configuredBatchSize <= 0) {
            return 0;
        }
        return Math.min(stackAmount, configuredBatchSize);
    }

    /**
     * 判斷掉落物座標是否位於指定靈魂火焰格的有效轉化／防火判定範圍內。
     * <p>
     * 特別相容 {@link Material#SOUL_SAND}（高度僅 14/16 = 0.875）導致掉落物腳底座標落在 {@code fireY - 1}（即 {@code dy = +1} 才是火焰）的情境。
     */
    public static boolean isWithinSoulFireReach(
            double itemX, double itemY, double itemZ,
            int fireX, int fireY, int fireZ
    ) {
        double dx = itemX - (fireX + 0.5);
        double dy = itemY - (fireY + 0.25);
        double dz = itemZ - (fireZ + 0.5);
        return (dx * dx + dy * dy + dz * dz) <= 2.25;
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onItemCombust(EntityCombustEvent event) {
        if (!enabled || !(event.getEntity() instanceof Item item)) {
            return;
        }
        UUID id = item.getUniqueId();
        long now = System.currentTimeMillis();
        Long protectedUntil = fireproofUntilMillis.get(id);
        if (protectedUntil != null) {
            if (now <= protectedUntil) {
                event.setCancelled(true);
                item.setFireTicks(0);
                return;
            }
            fireproofUntilMillis.remove(id);
        }
        if (activeItems.containsKey(id)) {
            event.setCancelled(true);
            item.setFireTicks(0);
            return;
        }
        if (!isEligiblePlainItem(item.getItemStack())) {
            return;
        }

        Block soulFireBlock = null;
        if (event instanceof EntityCombustByBlockEvent byBlock
                && byBlock.getCombuster() != null
                && byBlock.getCombuster().getType() == Material.SOUL_FIRE) {
            soulFireBlock = byBlock.getCombuster();
        } else {
            soulFireBlock = findSoulFireBlock(item.getLocation());
        }
        if (soulFireBlock == null) {
            return;
        }
        if (!canConvertAt(item, soulFireBlock.getLocation())) {
            return;
        }
        event.setCancelled(true);
        item.setFireTicks(0);
        activeItems.put(id, soulFireBlock.getLocation());
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onItemFireDamage(EntityDamageEvent event) {
        if (!enabled) {
            return;
        }
        EntityDamageEvent.DamageCause cause = event.getCause();
        if (cause != EntityDamageEvent.DamageCause.FIRE
                && cause != EntityDamageEvent.DamageCause.FIRE_TICK) {
            return;
        }
        if (!(event.getEntity() instanceof Item item)) {
            return;
        }

        UUID id = item.getUniqueId();
        long now = System.currentTimeMillis();
        Long protectedUntil = fireproofUntilMillis.get(id);
        if (protectedUntil != null) {
            if (now <= protectedUntil) {
                event.setCancelled(true);
                item.setFireTicks(0);
                return;
            }
            fireproofUntilMillis.remove(id);
        }

        // 若已在轉化排程中，無條件攔截火焰傷害防止邊緣抖動誤燒
        if (activeItems.containsKey(id)) {
            event.setCancelled(true);
            item.setFireTicks(0);
            return;
        }

        ItemStack stack = item.getItemStack();
        if (!isEligiblePlainItem(stack)) {
            return;
        }

        Block soulFireBlock = findSoulFireBlock(item.getLocation());
        if (soulFireBlock == null) {
            return;
        }

        if (!canConvertAt(item, soulFireBlock.getLocation())) {
            return;
        }

        event.setCancelled(true);
        item.setFireTicks(0);
        activeItems.put(id, soulFireBlock.getLocation());
    }

    private void processActiveBatches() {
        long now = System.currentTimeMillis();
        // 清理過期的產物防火紀錄
        fireproofUntilMillis.entrySet().removeIf(e -> e.getValue() < now);

        if (activeItems.isEmpty()) {
            return;
        }

        Iterator<Map.Entry<UUID, Location>> it = activeItems.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<UUID, Location> entry = it.next();
            UUID itemId = entry.getKey();
            Location recordedFireLoc = entry.getValue();
            Entity entity = Bukkit.getEntity(itemId);
            if (!(entity instanceof Item item) || !item.isValid() || item.isDead()) {
                it.remove();
                continue;
            }

            ItemStack stack = item.getItemStack();
            if (!isEligiblePlainItem(stack)) {
                it.remove();
                continue;
            }

            Block soulFireBlock = null;
            if (recordedFireLoc != null && recordedFireLoc.getWorld() != null
                    && recordedFireLoc.getBlock().getType() == Material.SOUL_FIRE
                    && item.getLocation().getWorld() != null
                    && item.getLocation().getWorld().equals(recordedFireLoc.getWorld())
                    && isWithinSoulFireReach(
                            item.getLocation().getX(), item.getLocation().getY(), item.getLocation().getZ(),
                            recordedFireLoc.getBlockX(), recordedFireLoc.getBlockY(), recordedFireLoc.getBlockZ())) {
                soulFireBlock = recordedFireLoc.getBlock();
            } else {
                soulFireBlock = findSoulFireBlock(item.getLocation());
            }
            if (soulFireBlock == null) {
                it.remove();
                continue;
            }

            if (!canConvertAt(item, soulFireBlock.getLocation())) {
                it.remove();
                continue;
            }

            Material resultMat = resolveResult(stack.getType());
            int take = computeBatchTake(stack.getAmount(), batchSize);
            if (resultMat == null || take <= 0) {
                it.remove();
                continue;
            }

            // 1. 生成轉化後的產物並套用短暫防火保護
            World world = soulFireBlock.getWorld();
            Location spawnLoc = soulFireBlock.getLocation().add(0.5, 0.45, 0.5);
            ItemStack outputStack = new ItemStack(resultMat, take);
            Item spawned = world.dropItem(spawnLoc, outputStack);
            ThreadLocalRandom rng = ThreadLocalRandom.current();
            spawned.setVelocity(new Vector(
                    rng.nextDouble(-0.12, 0.12),
                    0.28,
                    rng.nextDouble(-0.12, 0.12)
            ));
            spawned.setPickupDelay(10);
            spawned.setFireTicks(0);
            fireproofUntilMillis.put(spawned.getUniqueId(), now + outputFireproofTicks * 50L);

            // 2. 扣除原堆疊數量（記錄是否已移除 iterator 避免重複呼叫 it.remove() 拋出 IllegalStateException）
            boolean iteratorRemoved = false;
            int remaining = stack.getAmount() - take;
            if (remaining <= 0) {
                item.remove();
                it.remove();
                iteratorRemoved = true;
            } else {
                ItemStack updated = stack.clone();
                updated.setAmount(remaining);
                item.setItemStack(updated);
                item.setFireTicks(0);
            }

            // 3. 播放藍色靈魂火焰粒子與音效
            world.spawnParticle(Particle.SOUL_FIRE_FLAME, spawnLoc, 8, 0.22, 0.15, 0.22, 0.03);
            world.spawnParticle(Particle.SOUL, spawnLoc, 3, 0.18, 0.2, 0.18, 0.02);
            world.playSound(spawnLoc, Sound.PARTICLE_SOUL_ESCAPE, 0.8f, 1.15f);

            // 4. 依機率熄滅該格靈魂火焰（剩餘原物加 2 秒防火保護避免殘餘著火燒毀）
            if (extinguishChance > 0.0 && rng.nextDouble() < extinguishChance) {
                soulFireBlock.setType(Material.AIR);
                world.spawnParticle(Particle.LARGE_SMOKE, spawnLoc, 6, 0.2, 0.15, 0.2, 0.02);
                world.playSound(spawnLoc, Sound.BLOCK_FIRE_EXTINGUISH, 0.7f, 1.2f);
                if (!iteratorRemoved) {
                    item.setFireTicks(0);
                    fireproofUntilMillis.put(item.getUniqueId(), now + 2000L);
                    it.remove();
                }
            }
        }
    }

    private Block findSoulFireBlock(Location loc) {
        if (loc == null || loc.getWorld() == null) {
            return null;
        }
        Block at = loc.getBlock();
        if (at.getType() == Material.SOUL_FIRE) {
            return at;
        }
        // 擴大搜尋至周圍 3x3x3 鄰格（含 dy=+1！關鍵：靈魂沙碰撞高度僅 14/16=0.875，
        // 掉落在靈魂沙上時 item.getLocation().getBlock() 會指向靈魂沙而非正上方的靈魂火焰！）
        Block best = null;
        double bestDistSq = Double.MAX_VALUE;
        for (int dx = -1; dx <= 1; dx++) {
            for (int dy = -1; dy <= 1; dy++) {
                for (int dz = -1; dz <= 1; dz++) {
                    if (dx == 0 && dy == 0 && dz == 0) continue;
                    Block candidate = at.getRelative(dx, dy, dz);
                    if (candidate.getType() == Material.SOUL_FIRE
                            && isWithinSoulFireReach(
                                    loc.getX(), loc.getY(), loc.getZ(),
                                    candidate.getX(), candidate.getY(), candidate.getZ())) {
                        double d = loc.distanceSquared(candidate.getLocation().add(0.5, 0.25, 0.5));
                        if (d < bestDistSq) {
                            bestDistSq = d;
                            best = candidate;
                        }
                    }
                }
            }
        }
        return best;
    }

    private boolean canConvertAt(Item item, Location fireLoc) {
        ClaimManager claimManager = plugin.getClaimManager();
        if (claimManager == null || !claimManager.settings().isEnabled()) {
            return true;
        }
        Claim claim = claimManager.getClaimAt(fireLoc);
        if (claim == null) {
            return true;
        }
        UUID throwerId = item.getThrower();
        if (throwerId == null) {
            // 投擲器／發射器等機關丟入：允許領地內自動化運作
            return true;
        }
        Player thrower = Bukkit.getPlayer(throwerId);
        if (thrower == null) {
            return true;
        }
        return claimManager.flagResolver().isAllowed(thrower, claim, LandFlag.BUILD);
    }
}
