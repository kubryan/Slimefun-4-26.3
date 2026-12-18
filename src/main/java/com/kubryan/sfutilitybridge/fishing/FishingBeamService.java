package com.kubryan.sfutilitybridge.fishing;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.entity.ItemDespawnEvent;
import org.bukkit.event.entity.ItemMergeEvent;
import org.bukkit.event.entity.ItemSpawnEvent;
import org.bukkit.scheduler.BukkitTask;

import java.util.Comparator;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Loot Beams 式掉落物粒子光柱服務（純粒子實作，絕不改動玩家個人計分板或隊伍染色，確保與 SidebarInfoManager 完全相容）。
 * <ul>
 *     <li>僅針對具 PDC 魚種身分的稀有（綠）／史詩（紫）／傳說（金）收集魚觸發；普通魚與改名原版魚不觸發。</li>
 *     <li>物品撿起、消失、合併或超時即停止；同時存在光柱達上限時僅保留最高稀有度。</li>
 * </ul>
 */
public final class FishingBeamService implements Listener {

    private record ActiveBeam(UUID itemEntityId, FishRarity rarity, long expiresAtMillis) {
    }

    private final SFUtilityBridge plugin;
    private final FishingConfig config;
    private final FishItemCodec codec;

    private final Map<UUID, ActiveBeam> activeBeams = new ConcurrentHashMap<>();
    private BukkitTask tickTask;

    public FishingBeamService(SFUtilityBridge plugin, FishingConfig config, FishItemCodec codec) {
        this.plugin = plugin;
        this.config = config;
        this.codec = codec;
    }

    public void start() {
        stopTask();
        tickTask = Bukkit.getScheduler().runTaskTimer(plugin, this::renderBeams, 10L, 6L);
    }

    public void shutdown() {
        stopTask();
        activeBeams.clear();
    }

    private void stopTask() {
        if (tickTask != null) {
            tickTask.cancel();
            tickTask = null;
        }
    }

    public void trackItemEntity(Item itemEntity) {
        if (!config.isEnabled() || itemEntity == null || !itemEntity.isValid()) {
            return;
        }
        FishItemCodec.FishRecord rec = codec.readFish(itemEntity.getItemStack());
        if (rec == null || !rec.species().getRarity().hasBeam()) {
            return;
        }
        FishRarity rarity = rec.species().getRarity();
        long expires = System.currentTimeMillis() + config.getBeamTimeoutSeconds() * 1000L;

        if (activeBeams.size() >= config.getMaxActiveBeams()) {
            ActiveBeam lowest = activeBeams.values().stream()
                    .min(Comparator.comparingInt(b -> b.rarity().getPriority()))
                    .orElse(null);
            if (lowest == null || lowest.rarity().getPriority() >= rarity.getPriority()) {
                return;
            }
            activeBeams.remove(lowest.itemEntityId());
        }
        activeBeams.put(itemEntity.getUniqueId(), new ActiveBeam(itemEntity.getUniqueId(), rarity, expires));
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onItemSpawn(ItemSpawnEvent event) {
        trackItemEntity(event.getEntity());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onItemPickup(EntityPickupItemEvent event) {
        activeBeams.remove(event.getItem().getUniqueId());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onItemDespawn(ItemDespawnEvent event) {
        activeBeams.remove(event.getEntity().getUniqueId());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onItemMerge(ItemMergeEvent event) {
        // 合併時移除來源實體，只保留目標實體的一道光柱
        activeBeams.remove(event.getEntity().getUniqueId());
    }

    private void renderBeams() {
        if (!config.isEnabled() || activeBeams.isEmpty()) {
            return;
        }
        long now = System.currentTimeMillis();
        double rangeSq = config.getBeamViewRange() * config.getBeamViewRange();
        Iterator<Map.Entry<UUID, ActiveBeam>> it = activeBeams.entrySet().iterator();
        while (it.hasNext()) {
            ActiveBeam beam = it.next().getValue();
            if (now >= beam.expiresAtMillis()) {
                it.remove();
                continue;
            }
            Entity ent = Bukkit.getEntity(beam.itemEntityId());
            if (!(ent instanceof Item item) || !item.isValid() || item.isDead()) {
                it.remove();
                continue;
            }
            Location base = item.getLocation();
            FishRarity r = beam.rarity();
            Particle.DustOptions dust = new Particle.DustOptions(
                    r.getBeamColor(),
                    r == FishRarity.LEGENDARY ? 1.55f : (r == FishRarity.EPIC ? 1.25f : 0.95f)
            );
            int heightSteps = r == FishRarity.LEGENDARY ? 14 : (r == FishRarity.EPIC ? 10 : 7);
            double spread = r == FishRarity.LEGENDARY ? 0.14 : 0.06;

            for (Player viewer : base.getWorld().getPlayers()) {
                if (viewer.getLocation().distanceSquared(base) > rangeSq) {
                    continue;
                }
                for (int h = 0; h < heightSteps; h++) {
                    double y = base.getY() + 0.25 + h * 0.35;
                    viewer.spawnParticle(Particle.DUST, base.getX(), y, base.getZ(), 1, spread, 0.05, spread, 0.0, dust);
                }
                if (r == FishRarity.EPIC || r == FishRarity.LEGENDARY) {
                    viewer.spawnParticle(
                            r == FishRarity.LEGENDARY ? Particle.END_ROD : Particle.WITCH,
                            base.getX(), base.getY() + 0.6, base.getZ(),
                            2, 0.22, 0.5, 0.22, 0.02
                    );
                }
            }
        }
    }
}
