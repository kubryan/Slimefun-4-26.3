package com.kubryan.sfutilitybridge.apotheosis;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.affix.AffixData;
import com.kubryan.sfutilitybridge.affix.AffixManager;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.entity.Entity;
import org.bukkit.entity.FallingBlock;
import org.bukkit.entity.Item;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityChangeBlockEvent;
import org.bukkit.inventory.ItemStack;

/**
 * 寶石粉鐵砧砸監聽器：
 * 當 {@link FallingBlock} 落地變成鐵砧（含微損／重損鐵砧）時，掃描落點格內的詞綴寶石 {@link Item} 實體，
 * 按 {@code itemStack.getAmount()} 整組換算產出對應數量的可堆疊寶石粉。
 */
public final class GemCrushingListener implements Listener {

    private final SFUtilityBridge plugin;
    private final ApotheosisConfig config;
    private final GemDustCodec dustCodec;

    public GemCrushingListener(SFUtilityBridge plugin, ApotheosisConfig config, GemDustCodec dustCodec) {
        this.plugin = plugin;
        this.config = config;
        this.dustCodec = dustCodec;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onAnvilLand(EntityChangeBlockEvent event) {
        if (!config.isGemCrushingEnabled()) {
            return;
        }
        if (!(event.getEntity() instanceof FallingBlock)) {
            return;
        }
        Material to = event.getTo();
        if (to != Material.ANVIL && to != Material.CHIPPED_ANVIL && to != Material.DAMAGED_ANVIL) {
            return;
        }
        AffixManager affixManager = plugin.getAffixManager();
        if (affixManager == null) {
            return;
        }

        Location center = event.getBlock().getLocation().add(0.5, 0.5, 0.5);
        int totalDust = 0;

        for (Entity nearby : center.getWorld().getNearbyEntities(center, 0.75, 0.75, 0.75)) {
            if (!(nearby instanceof Item itemEntity) || !itemEntity.isValid()) {
                continue;
            }
            ItemStack stack = itemEntity.getItemStack();
            AffixData.SocketedGem gem = affixManager.getGemCodec().readGem(stack);
            if (gem == null) {
                continue;
            }
            int yield = GemDustCodec.computeTotalYield(gem.purity(), stack.getAmount(), config);
            if (yield > 0) {
                totalDust += yield;
                itemEntity.remove();
            }
        }

        if (totalDust <= 0) {
            return;
        }

        Location dropLoc = event.getBlock().getLocation().add(0.5, 1.05, 0.5);
        int remaining = totalDust;
        while (remaining > 0) {
            int batch = Math.min(64, remaining);
            remaining -= batch;
            dropLoc.getWorld().dropItemNaturally(dropLoc, dustCodec.createDust(batch));
        }
        dropLoc.getWorld().spawnParticle(Particle.WITCH, dropLoc, 18, 0.35, 0.25, 0.35, 0.05);
        dropLoc.getWorld().playSound(dropLoc, Sound.BLOCK_AMETHYST_CLUSTER_BREAK, 1.0f, 1.25f);
    }
}
