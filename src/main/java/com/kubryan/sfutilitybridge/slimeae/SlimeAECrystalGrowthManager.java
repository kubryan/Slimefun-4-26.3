package com.kubryan.sfutilitybridge.slimeae;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import io.github.thebusybiscuit.slimefun4.api.items.SlimefunItem;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Item;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.ItemSpawnEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 原汁原味 AE2 世界內「丟水冒泡催化」福魯伊克斯水晶合成器：
 * <p>
 * 將 {@code 1× 充能賽特斯石英水晶} ＋ {@code 1× 原版下界石英} ＋ {@code 1× 紅石粉} 同時丟進同一格水方塊，
 * 經 2 秒紫青電弧與水泡催化後凝結為 {@code 2× 福魯伊克斯水晶（CRYSTAL_FLUIX）}，支援整組批量轉換且保留餘料不吞物。
 */
public final class SlimeAECrystalGrowthManager implements Listener {

    private static final double SEARCH_RADIUS = 1.65;

    private final SFUtilityBridge plugin;
    private final Set<String> pendingSpots = ConcurrentHashMap.newKeySet();
    private volatile boolean enabled = true;

    public SlimeAECrystalGrowthManager(SFUtilityBridge plugin) {
        this.plugin = plugin;
        reload();
    }

    public void reload() {
        this.enabled = plugin.getConfig().getBoolean("slimeae-integration.water-fluix-catalysis", true);
    }

    public boolean isFeatureEnabled() {
        return enabled;
    }

    /**
     * 純 Java 批次計算：計算投入材料可合成的福魯伊克斯組數（每組產 2 顆水晶，餘料完全保留）。
     */
    public static int computeFluixWaterBatches(int chargedCertusCount, int netherQuartzCount, int redstoneCount) {
        return Math.max(0, Math.min(chargedCertusCount, Math.min(netherQuartzCount, redstoneCount)));
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlayerDrop(PlayerDropItemEvent event) {
        scheduleIfCandidate(event.getItemDrop());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onItemSpawn(ItemSpawnEvent event) {
        scheduleIfCandidate(event.getEntity());
    }

    private void scheduleIfCandidate(Item itemEntity) {
        if (!enabled || itemEntity == null || !SlimeAEBridge.isAvailable()) return;
        ItemStack stack = itemEntity.getItemStack();
        if (!isFluixCatalysisIngredient(stack)) return;

        // 延遲 18 ticks 待掉落物沉入水中後檢查並催化
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (!enabled || !itemEntity.isValid() || itemEntity.isDead()) return;
            Location loc = itemEntity.getLocation();
            if (!isInWater(loc)) return;

            String spotKey = loc.getWorld().getName() + ":" + loc.getBlockX() + ":" + loc.getBlockY() + ":" + loc.getBlockZ();
            if (!pendingSpots.add(spotKey)) return;

            // 先檢查附近是否已湊齊三種材料，湊齊即播放紫青電弧特效並於 30 ticks 後原子融合
            if (!hasAllThreeIngredients(loc)) {
                pendingSpots.remove(spotKey);
                return;
            }
            playCatalysisFx(loc);
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                try {
                    performAtomicCatalysis(loc);
                } finally {
                    pendingSpots.remove(spotKey);
                }
            }, 30L);
        }, 18L);
    }

    private static boolean isFluixCatalysisIngredient(ItemStack stack) {
        if (stack == null || stack.getType().isAir() || stack.getAmount() <= 0) return false;
        Material mat = stack.getType();
        if (mat == Material.REDSTONE) {
            return SlimefunItem.getByItem(stack) == null;
        }
        if (mat == Material.QUARTZ) {
            SlimefunItem sf = SlimefunItem.getByItem(stack);
            if (sf == null) return true; // 原版下界石英
            return SlimeAEBridge.ID_CHARGED_CRYSTAL_CERTUS_QUARTZ.equalsIgnoreCase(sf.getId());
        }
        return false;
    }

    private static boolean isInWater(Location loc) {
        if (loc == null || loc.getWorld() == null) return false;
        Material m = loc.getBlock().getType();
        if (m == Material.WATER || m == Material.BUBBLE_COLUMN) return true;
        Material below = loc.clone().add(0, -0.35, 0).getBlock().getType();
        return below == Material.WATER || below == Material.BUBBLE_COLUMN;
    }

    private static boolean hasAllThreeIngredients(Location center) {
        List<Item> charged = new ArrayList<>();
        List<Item> quartz = new ArrayList<>();
        List<Item> redstone = new ArrayList<>();
        collectNearbyIngredients(center, charged, quartz, redstone);
        return computeFluixWaterBatches(sumAmount(charged), sumAmount(quartz), sumAmount(redstone)) > 0;
    }

    private static void performAtomicCatalysis(Location center) {
        World world = center.getWorld();
        if (world == null || !isInWater(center)) return;

        List<Item> charged = new ArrayList<>();
        List<Item> quartz = new ArrayList<>();
        List<Item> redstone = new ArrayList<>();
        collectNearbyIngredients(center, charged, quartz, redstone);

        int batches = computeFluixWaterBatches(sumAmount(charged), sumAmount(quartz), sumAmount(redstone));
        if (batches <= 0) return;

        ItemStack fluixTemplate = SlimeAEBridge.createSlimeAEItem(SlimeAEBridge.ID_CRYSTAL_FLUIX, 1);
        if (fluixTemplate == null) return;

        deductFromItemEntities(charged, batches);
        deductFromItemEntities(quartz, batches);
        deductFromItemEntities(redstone, batches);

        int totalFluix = batches * 2;
        int left = totalFluix;
        Location spawnLoc = center.getBlock().getLocation().add(0.5, 0.55, 0.5);
        while (left > 0) {
            int piece = Math.min(64, left);
            ItemStack out = fluixTemplate.clone();
            out.setAmount(piece);
            Item spawned = world.dropItem(spawnLoc, out);
            spawned.setVelocity(new Vector(0.0, 0.18, 0.0));
            left -= piece;
        }

        Particle.DustOptions fluixDust = new Particle.DustOptions(Color.fromRGB(0xC084FC), 1.4f);
        world.spawnParticle(Particle.DUST, spawnLoc, 24, 0.35, 0.25, 0.35, 0.0, fluixDust);
        world.spawnParticle(Particle.ELECTRIC_SPARK, spawnLoc, 16, 0.30, 0.25, 0.30, 0.06);
        world.spawnParticle(Particle.BUBBLE_POP, spawnLoc, 12, 0.35, 0.20, 0.35, 0.04);
        world.playSound(spawnLoc, Sound.BLOCK_AMETHYST_BLOCK_CHIME, 0.85f, 1.35f);
        world.playSound(spawnLoc, Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.55f, 1.5f);
    }

    private static void playCatalysisFx(Location center) {
        World world = center.getWorld();
        if (world == null) return;
        Location fxLoc = center.getBlock().getLocation().add(0.5, 0.45, 0.5);
        Particle.DustOptions dust = new Particle.DustOptions(Color.fromRGB(0x38BDF8), 1.2f);
        world.spawnParticle(Particle.DUST, fxLoc, 14, 0.30, 0.20, 0.30, 0.0, dust);
        world.spawnParticle(Particle.BUBBLE_POP, fxLoc, 10, 0.30, 0.20, 0.30, 0.03);
        world.playSound(fxLoc, Sound.BLOCK_BUBBLE_COLUMN_WHIRLPOOL_INSIDE, 0.6f, 1.4f);
    }

    private static void collectNearbyIngredients(
            Location center,
            List<Item> chargedOut,
            List<Item> quartzOut,
            List<Item> redstoneOut
    ) {
        World world = center.getWorld();
        if (world == null) return;
        for (Entity e : world.getNearbyEntities(center, SEARCH_RADIUS, SEARCH_RADIUS, SEARCH_RADIUS)) {
            if (!(e instanceof Item item) || !item.isValid() || item.isDead()) continue;
            ItemStack s = item.getItemStack();
            if (s.getType().isAir() || s.getAmount() <= 0) continue;

            if (s.getType() == Material.REDSTONE && SlimefunItem.getByItem(s) == null) {
                redstoneOut.add(item);
            } else if (s.getType() == Material.QUARTZ) {
                SlimefunItem sf = SlimefunItem.getByItem(s);
                if (sf == null) {
                    quartzOut.add(item);
                } else if (SlimeAEBridge.ID_CHARGED_CRYSTAL_CERTUS_QUARTZ.equalsIgnoreCase(sf.getId())) {
                    chargedOut.add(item);
                }
            }
        }
    }

    private static int sumAmount(List<Item> items) {
        int sum = 0;
        for (Item item : items) {
            if (item.isValid() && !item.isDead()) {
                sum += item.getItemStack().getAmount();
            }
        }
        return sum;
    }

    private static void deductFromItemEntities(List<Item> items, int toTake) {
        int left = toTake;
        for (Item item : items) {
            if (left <= 0) break;
            if (!item.isValid() || item.isDead()) continue;
            ItemStack s = item.getItemStack();
            int cur = s.getAmount();
            if (cur <= left) {
                left -= cur;
                item.remove();
            } else {
                s.setAmount(cur - left);
                item.setItemStack(s);
                left = 0;
            }
        }
    }
}
