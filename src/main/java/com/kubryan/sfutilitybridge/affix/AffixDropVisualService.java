package com.kubryan.sfutilitybridge.affix;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Color;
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
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.scheduler.BukkitTask;

import java.util.Comparator;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 詞綴裝備掉落物視覺服務（純粒子光柱＋稀有度彩色浮字名）：
 * <ul>
 *     <li>比照 {@code FishingBeamService}，絕不改動玩家個人計分板或隊伍染色，確保與 {@code SidebarInfoManager} 完全相容。</li>
 *     <li>掉落時顯示稀有度彩色浮字名稱（支援保留玩家語言與自訂鐵砧名）。</li>
 *     <li>稀有（藍）／史詩（紫）／神話（金）掉落物額外渲染純粒子垂直光柱。</li>
 *     <li>玩家登入時自動為背包內既有舊版白名詞綴裝補上稀有度名稱上色。</li>
 * </ul>
 */
public final class AffixDropVisualService implements Listener {

    private static final int MAX_ACTIVE_BEAMS = 24;
    private static final long BEAM_TTL_MS = 5 * 60_000L;
    private static final double RENDER_RANGE_SQ = 32.0 * 32.0;

    private record ActiveBeam(UUID itemEntityId, AffixRarity rarity, long expiresAtMillis) {}

    private final SFUtilityBridge plugin;
    private final AffixConfig config;
    private final AffixItemCodec codec;
    private final AffixAttributeManager attributeManager;

    private final Map<UUID, ActiveBeam> activeBeams = new ConcurrentHashMap<>();
    private BukkitTask tickTask;

    public AffixDropVisualService(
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

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onItemSpawn(ItemSpawnEvent event) {
        if (!config.isEnabled()) {
            return;
        }
        Item itemEntity = event.getEntity();
        ItemStack stack = itemEntity.getItemStack();
        AffixData data = codec.read(stack);
        if (data == null || data.isEmpty()) {
            return;
        }

        // 順便為舊版尚未上色或含舊無部位 Key 的詞綴裝重新同步
        ItemMeta meta = stack.getItemMeta();
        if (attributeManager.needsResync(stack)) {
            attributeManager.syncAttributes(stack);
            itemEntity.setItemStack(stack);
            meta = stack.getItemMeta();
        }

        NamedTextColor color = data.rarity().toAdventureColor();
        Component nameComp = (meta != null && meta.hasDisplayName() && meta.displayName() != null)
                ? Component.text("✦ ", color).append(meta.displayName())
                : Component.text("✦ ", color).append(Component.translatable(stack.getType().translationKey(), color));
        itemEntity.customName(nameComp);
        itemEntity.setCustomNameVisible(true);

        if (data.rarity().hasLootBeam()) {
            trackBeam(itemEntity.getUniqueId(), data.rarity());
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPickup(EntityPickupItemEvent event) {
        activeBeams.remove(event.getItem().getUniqueId());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDespawn(ItemDespawnEvent event) {
        activeBeams.remove(event.getEntity().getUniqueId());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onMerge(ItemMergeEvent event) {
        activeBeams.remove(event.getEntity().getUniqueId());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerJoin(PlayerJoinEvent event) {
        if (!config.isEnabled()) {
            return;
        }
        Player player = event.getPlayer();
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (!player.isOnline()) {
                return;
            }
            ItemStack[] contents = player.getInventory().getContents();
            boolean changed = false;
            for (int i = 0; i < contents.length; i++) {
                ItemStack stack = contents[i];
                if (stack == null || stack.getType().isAir()) {
                    continue;
                }
                AffixData data = codec.read(stack);
                if (data == null || data.isEmpty()) {
                    continue;
                }
                if (attributeManager.needsResync(stack)) {
                    attributeManager.syncAttributes(stack);
                    contents[i] = stack;
                    changed = true;
                }
            }
            if (changed) {
                player.getInventory().setContents(contents);
            }
        }, 20L);
    }

    private void trackBeam(UUID entityId, AffixRarity rarity) {
        long expires = System.currentTimeMillis() + BEAM_TTL_MS;
        activeBeams.put(entityId, new ActiveBeam(entityId, rarity, expires));
        if (activeBeams.size() > MAX_ACTIVE_BEAMS) {
            activeBeams.values().stream()
                    .min(Comparator.comparingInt(b -> b.rarity().ordinal()))
                    .ifPresent(lowest -> activeBeams.remove(lowest.itemEntityId()));
        }
    }

    private void renderBeams() {
        if (activeBeams.isEmpty() || !config.isEnabled()) {
            return;
        }
        long now = System.currentTimeMillis();
        Iterator<Map.Entry<UUID, ActiveBeam>> it = activeBeams.entrySet().iterator();
        while (it.hasNext()) {
            ActiveBeam beam = it.next().getValue();
            if (now >= beam.expiresAtMillis()) {
                it.remove();
                continue;
            }
            Entity entity = Bukkit.getEntity(beam.itemEntityId());
            if (!(entity instanceof Item item) || !item.isValid() || item.isDead()) {
                it.remove();
                continue;
            }
            Location base = item.getLocation();
            boolean hasViewer = false;
            for (Player p : base.getWorld().getPlayers()) {
                if (p.getLocation().distanceSquared(base) <= RENDER_RANGE_SQ) {
                    hasViewer = true;
                    break;
                }
            }
            if (!hasViewer) {
                continue;
            }
            double height = beam.rarity().getBeamHeight();
            Color rgb = Color.fromRGB(beam.rarity().toRgbHex());
            Particle.DustOptions dust = new Particle.DustOptions(rgb, beam.rarity() == AffixRarity.MYTHIC ? 1.25f : 1.0f);
            for (double y = 0.25; y <= height; y += 0.45) {
                base.getWorld().spawnParticle(
                        Particle.DUST,
                        base.getX(),
                        base.getY() + y,
                        base.getZ(),
                        1,
                        0.04, 0.04, 0.04,
                        0.0,
                        dust
                );
            }
        }
    }
}
