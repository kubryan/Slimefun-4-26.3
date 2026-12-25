package com.kubryan.sfutilitybridge.wool;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.land.Claim;
import com.kubryan.sfutilitybridge.land.ClaimManager;
import com.kubryan.sfutilitybridge.land.LandFlag;
import com.kubryan.sfutilitybridge.land.LandProtectionListener;
import me.mrCookieSlime.Slimefun.api.BlockStorage;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.SoundCategory;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;

import java.util.EnumSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 原地染色監聽器（羊毛三形態／地毯／玻璃與玻璃片／蠟燭）：
 * 支援 Java 版右鍵與 Bedrock 版觸控單擊（免蹲下），完整保留 BlockData，
 * 提供分項分類開關、輕聲回饋與極輕量對應色粉塵粒子。
 */
public final class WoolDyeInPlaceManager implements Listener {

    private final SFUtilityBridge plugin;
    private final Map<UUID, Integer> lastDyeTick = new ConcurrentHashMap<>();
    private volatile boolean enabled = true;
    private volatile boolean particlesEnabled = true;
    private volatile Set<WoolDyeCatalog.DyeCategory> enabledCategories = EnumSet.allOf(WoolDyeCatalog.DyeCategory.class);

    public WoolDyeInPlaceManager(SFUtilityBridge plugin) {
        this.plugin = plugin;
        reload();
    }

    public void reload() {
        var cfg = plugin.getConfig();
        this.enabled = cfg.getBoolean("wool-dye-in-place.enabled", true);
        this.particlesEnabled = cfg.getBoolean("wool-dye-in-place.particles", true);
        EnumSet<WoolDyeCatalog.DyeCategory> cats = EnumSet.noneOf(WoolDyeCatalog.DyeCategory.class);
        for (WoolDyeCatalog.DyeCategory cat : WoolDyeCatalog.DyeCategory.values()) {
            if (cfg.getBoolean("wool-dye-in-place.categories." + cat.configKey(), true)) {
                cats.add(cat);
            }
        }
        this.enabledCategories = Set.copyOf(cats);
    }

    public boolean isEnabled() {
        return enabled;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPlayerInteract(PlayerInteractEvent event) {
        if (!enabled || event.getAction() != Action.RIGHT_CLICK_BLOCK) {
            return;
        }
        EquipmentSlot hand = event.getHand();
        if (hand != EquipmentSlot.HAND && hand != EquipmentSlot.OFF_HAND) {
            return;
        }
        Block block = event.getClickedBlock();
        if (block == null) {
            return;
        }
        Player player = event.getPlayer();
        int currentTick = Bukkit.getCurrentTick();
        if (hand == EquipmentSlot.OFF_HAND) {
            Integer last = lastDyeTick.get(player.getUniqueId());
            if (last != null && last == currentTick) {
                return;
            }
        }
        PlayerInventory inv = player.getInventory();
        Material mainType = inv.getItemInMainHand().getType();
        Material offType = inv.getItemInOffHand().getType();

        WoolDyeCatalog.DyeAction action = WoolDyeCatalog.resolveInteraction(
                block.getType(),
                mainType,
                offType,
                hand,
                enabledCategories
        );
        if (action == null) {
            return;
        }

        // 防護：絕不對 Slimefun 機器或自訂方塊改色
        if (isSlimefunBlockSafe(block)) {
            return;
        }

        // 領地權限檢查：沿用放方塊規則（擁有者／管理員 bypass、PLACE 細項優先、否則 BUILD 或 PLACE）
        ClaimManager claimManager = plugin.getClaimManager();
        if (claimManager != null && claimManager.settings().isEnabled()) {
            Claim claim = claimManager.getClaimAt(block.getLocation());
            if (claim != null && !LandProtectionListener.canBreakOrPlace(claimManager, player, claim, LandFlag.PLACE)) {
                return;
            }
        }

        // 原地換色並完整保留 BlockData（applyPhysics = false 確保樓梯 shape、玻璃片連線、蠟燭狀態完全不變）
        BlockData oldData = block.getBlockData();
        BlockData newData = action.targetMaterial().createBlockData();
        WoolDyeCatalog.applyPreservedState(oldData, newData);
        block.setBlockData(newData, false);

        // 生存模式扣 1 顆實際使用手上的染料；創造模式不扣
        if (player.getGameMode() != GameMode.CREATIVE) {
            ItemStack used = (action.hand() == EquipmentSlot.HAND)
                    ? inv.getItemInMainHand()
                    : inv.getItemInOffHand();
            int remaining = used.getAmount() - 1;
            if (remaining <= 0) {
                if (action.hand() == EquipmentSlot.HAND) {
                    inv.setItemInMainHand(null);
                } else {
                    inv.setItemInOffHand(null);
                }
            } else {
                used.setAmount(remaining);
            }
        }

        // 回饋：輕聲＋極輕量對應色粉塵粒子（可在 config 關閉粒子）
        lastDyeTick.put(player.getUniqueId(), currentTick);
        player.swingHand(action.hand());
        Location center = block.getLocation().add(0.5, 0.5, 0.5);
        block.getWorld().playSound(center, Sound.ITEM_DYE_USE, SoundCategory.BLOCKS, 0.45f, 1.05f);
        if (particlesEnabled) {
            Particle.DustOptions dust = new Particle.DustOptions(action.targetColor().getColor(), 0.9f);
            block.getWorld().spawnParticle(Particle.DUST, center, 6, 0.28, 0.28, 0.28, 0.0, dust);
        }
        event.setCancelled(true);
    }

    private static boolean isSlimefunBlockSafe(Block block) {
        if (!Bukkit.getPluginManager().isPluginEnabled("Slimefun")) {
            return false;
        }
        try {
            return BlockStorage.check(block) != null;
        } catch (Throwable ignored) {
            return false;
        }
    }

    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent event) {
        lastDyeTick.remove(event.getPlayer().getUniqueId());
    }
}
