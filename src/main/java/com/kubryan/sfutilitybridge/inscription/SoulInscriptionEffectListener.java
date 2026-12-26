package com.kubryan.sfutilitybridge.inscription;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.inscription.SoulInscriptionModels.InscriptionData;
import com.kubryan.sfutilitybridge.inscription.SoulInscriptionModels.SpecialArmorKind;
import com.kubryan.sfutilitybridge.land.Claim;
import com.kubryan.sfutilitybridge.land.ClaimManager;
import com.kubryan.sfutilitybridge.land.LandFlag;
import io.github.thebusybiscuit.slimefun4.api.items.HashedArmorpiece;
import io.github.thebusybiscuit.slimefun4.api.items.SlimefunItem;
import io.github.thebusybiscuit.slimefun4.api.player.PlayerProfile;
import io.github.thebusybiscuit.slimefun4.core.attributes.ProtectionType;
import io.github.thebusybiscuit.slimefun4.core.attributes.ProtectiveArmor;
import io.github.thebusybiscuit.slimefun4.implementation.items.armor.SlimefunArmorPiece;
import io.github.thebusybiscuit.slimefun4.implementation.items.electric.gadgets.SolarHelmet;
import io.github.thebusybiscuit.slimefun4.utils.RadiationUtils;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Bee;
import org.bukkit.entity.EnderPearl;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Tameable;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.inventory.PrepareAnvilEvent;
import org.bukkit.event.inventory.PrepareGrindstoneEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.GrindstoneInventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.scheduler.BukkitTask;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * 鑄魂銘刻裝備執行期效果與原版砂輪／鐵砧保留監聽器：
 * <ul>
 *     <li>透過公開 {@link PlayerProfile#getArmor()} / {@link HashedArmorpiece#update} 同步機制，
 *         讓全插件 {@link SlimefunArmorPiece} 藥水效果與 {@link ProtectiveArmor}（防化輻射／養蜂 4 件混穿套裝）原生無縫生效。</li>
 *     <li>透過事件模擬農夫鞋、踐踏靴、終界靴、長墜靴、太陽能頭盔與鞘翅頭盔等本體特殊機能。</li>
 *     <li>於砂輪洗附魔與鐵砧修復時完整保留銘刻 PDC 與 Lore。</li>
 * </ul>
 */
public final class SoulInscriptionEffectListener implements Listener {

    private final SFUtilityBridge plugin;
    private final SoulInscriptionManager manager;
    private BukkitTask armorSyncTask;

    public SoulInscriptionEffectListener(SFUtilityBridge plugin, SoulInscriptionManager manager) {
        this.plugin = plugin;
        this.manager = manager;
    }

    public void start() {
        if (armorSyncTask != null) {
            return;
        }
        // 每 10 ticks (0.5s) 同步 HashedArmorpiece 與太陽能頭盔／藥水，確保比 Slimefun 1 秒一次的 RadiationTask 更早生效
        armorSyncTask = Bukkit.getScheduler().runTaskTimer(plugin, this::tickOnlinePlayers, 10L, 10L);
    }

    public void stop() {
        if (armorSyncTask != null) {
            armorSyncTask.cancel();
            armorSyncTask = null;
        }
        // 關閉或重載時清除快取，避免殘留
        for (Player player : Bukkit.getOnlinePlayers()) {
            clearInscribedProfileHooks(player);
        }
    }

    private void tickOnlinePlayers() {
        if (!Bukkit.getPluginManager().isPluginEnabled("Slimefun")) {
            return;
        }
        boolean active = manager.isFeatureEnabled();
        Set<String> extraBlacklist = manager.getExtraBlacklist();
        Set<String> extraBlacklistAddons = manager.getExtraBlacklistAddons();

        for (Player player : Bukkit.getOnlinePlayers()) {
            if (!player.isOnline() || player.isDead()) {
                continue;
            }
            if (player.getGameMode() == GameMode.SPECTATOR) {
                continue;
            }
            if (!active) {
                clearInscribedProfileHooks(player);
                continue;
            }
            processPlayerArmorTick(player, extraBlacklist, extraBlacklistAddons);
        }
    }

    private void processPlayerArmorTick(Player player, Set<String> extraBlacklist, Set<String> extraBlacklistAddons) {
        ItemStack[] armor = player.getInventory().getArmorContents();
        if (armor == null || armor.length < 4) {
            return;
        }

        Optional<PlayerProfile> profileOpt = PlayerProfile.find(player);
        HashedArmorpiece[] hashed = profileOpt.map(PlayerProfile::getArmor).orElse(null);

        for (int i = 0; i < 4; i++) {
            ItemStack piece = armor[i];
            if (piece == null || piece.getType().isAir()) {
                continue;
            }

            // 1. 實裝 Slimefun 盔甲交由原版 Slimefun 自行處理
            if (SlimefunItem.getByItem(piece) != null) {
                continue;
            }

            // 2. 檢查原版裝備上的鑄魂銘刻 PDC
            InscriptionData data = SoulInscriptionRules.readInscription(plugin, piece);
            if (data == null) {
                continue;
            }

            // 2a. 原版鞘翅滑翔融合：走 Paper 原生 GLIDER 組件，不需掛接 Slimefun HashedArmorpiece
            if (SoulInscriptionModels.isElytraGliderSource(data.sourceId())) {
                if (hashed != null && i < hashed.length && hashed[i].getItem().isPresent()) {
                    hashed[i].update(piece, null);
                }
                continue;
            }

            SlimefunItem inscribedSf = SlimefunItem.getById(data.sourceId());
            if (inscribedSf == null || inscribedSf.isDisabled()
                    || SoulInscriptionRules.isBlacklistedSlimefunItem(inscribedSf, extraBlacklist, extraBlacklistAddons)) {
                if (hashed != null && i < hashed.length && hashed[i].getItem().isPresent()) {
                    hashed[i].update(piece, null);
                }
                continue;
            }

            // 2b. 同步 SlimefunArmorPiece 至 PlayerProfile HashedArmorpiece（原生接通藥水與 ProtectiveArmor 套裝檢查）
            if (inscribedSf instanceof SlimefunArmorPiece armorPiece) {
                if (hashed != null && i < hashed.length) {
                    Optional<SlimefunArmorPiece> cached = hashed[i].getItem();
                    if (cached.isEmpty() || cached.get() != armorPiece || hashed[i].hasDiverged(piece)) {
                        hashed[i].update(piece, armorPiece);
                    }
                }
                // 額外保底刷新常駐藥水（若尚未建立 PlayerProfile 仍立即可用）
                PotionEffect[] effects = armorPiece.getPotionEffects();
                if (effects != null) {
                    for (PotionEffect pe : effects) {
                        if (pe != null) {
                            player.addPotionEffect(new PotionEffect(
                                    pe.getType(),
                                    Math.max(pe.getDuration(), 60),
                                    pe.getAmplifier(),
                                    pe.isAmbient(),
                                    pe.hasParticles(),
                                    pe.hasIcon()
                            ));
                        }
                    }
                }
            }

            // 2c. 太陽能頭盔充電（僅限頭盔槽位 index = 3，白天露天）
            if (i == 3 && inscribedSf instanceof SolarHelmet solarHelmet) {
                World world = player.getWorld();
                if (world.getEnvironment() == World.Environment.NORMAL
                        && world.getTime() < 12300L
                        && !world.hasStorm()
                        && player.getLocation().getBlock().getLightFromSky() >= 15) {
                    try {
                        solarHelmet.rechargeItems(player);
                    } catch (Throwable ignored) {
                        // 安全防護避免擴充物品例外中斷排程
                    }
                }
            }
        }

        // 3. 全擴充防輻射套裝免疫保底清除（不再寫死 "hazmat"，涵蓋 slimefun:hazmat_suit 與 infinityexpansion:infinity_armor 等全部 RADIATION 套裝）
        if (hasFullProtectionSet(player, ProtectionType.RADIATION)) {
            if (RadiationUtils.getExposure(player) > 0) {
                RadiationUtils.clearExposure(player);
            }
        }
    }

    private void clearInscribedProfileHooks(Player player) {
        Optional<PlayerProfile> profileOpt = PlayerProfile.find(player);
        if (profileOpt.isEmpty()) {
            return;
        }
        HashedArmorpiece[] hashed = profileOpt.get().getArmor();
        ItemStack[] armor = player.getInventory().getArmorContents();
        if (hashed == null || armor == null) {
            return;
        }
        int len = Math.min(hashed.length, armor.length);
        for (int i = 0; i < len; i++) {
            ItemStack piece = armor[i];
            if (piece != null && !piece.getType().isAir()
                    && SlimefunItem.getByItem(piece) == null
                    && SoulInscriptionRules.readInscription(plugin, piece) != null
                    && hashed[i].getItem().isPresent()) {
                hashed[i].update(piece, null);
            }
        }
    }

    // ==================== 特殊機能事件模擬 ====================

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onFarmlandTrample(PlayerInteractEvent event) {
        if (!manager.isFeatureEnabled() || event.getAction() != Action.PHYSICAL) {
            return;
        }
        Block block = event.getClickedBlock();
        if (block == null || block.getType() != Material.FARMLAND) {
            return;
        }
        if (hasInscribedSpecialKind(event.getPlayer(), 0, SpecialArmorKind.FARMER_SHOES)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPlayerFallOrWallDamage(EntityDamageEvent event) {
        if (!manager.isFeatureEnabled() || !(event.getEntity() instanceof Player player)) {
            return;
        }
        EntityDamageEvent.DamageCause cause = event.getCause();

        if (cause == EntityDamageEvent.DamageCause.FLY_INTO_WALL) {
            // 支援單件防撞牆頭盔（如 ElytraCap）與多重保護擴充頭盔（如 InfinityExpansion 無盡王冠）
            if (hasInscribedSpecialKind(player, 3, SpecialArmorKind.ELYTRA_CAP)
                    || hasFullProtectionSet(player, ProtectionType.FLYING_INTO_WALL)) {
                event.setCancelled(true);
            }
            return;
        }

        if (cause == EntityDamageEvent.DamageCause.FALL) {
            EnumSet<SpecialArmorKind> bootsKinds = getInscribedSpecialKinds(player, 0);
            if (bootsKinds.contains(SpecialArmorKind.LONG_FALL_BOOTS)) {
                event.setCancelled(true);
            } else if (bootsKinds.contains(SpecialArmorKind.STOMPER_BOOTS)) {
                double damage = event.getDamage();
                event.setCancelled(true);
                if (damage >= 2.0) {
                    applyStomperShockwave(player, damage / 2.0);
                }
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPlayerDamagedByEntity(EntityDamageByEntityEvent event) {
        if (!manager.isFeatureEnabled() || !(event.getEntity() instanceof Player player)) {
            return;
        }
        Entity damager = event.getDamager();

        // 終界靴：終界珍珠落地免傷
        if (damager instanceof EnderPearl) {
            if (hasInscribedSpecialKind(player, 0, SpecialArmorKind.ENDER_BOOTS)) {
                event.setCancelled(true);
            }
            return;
        }

        // 養蜂套裝／無盡套裝：4 件（含實裝＋銘刻裝混穿）免疫蜜蜂蜇傷
        if (damager instanceof Bee) {
            if (hasFullProtectionSet(player, ProtectionType.BEES)) {
                event.setCancelled(true);
            }
        }
    }

    private void applyStomperShockwave(Player player, double aoeDamage) {
        player.getWorld().playSound(player.getLocation(), Sound.ENTITY_ZOMBIE_BREAK_WOODEN_DOOR, 0.7f, 0.8f);
        player.getWorld().spawnParticle(Particle.EXPLOSION, player.getLocation(), 1);
        ClaimManager cm = plugin.getClaimManager();
        for (Entity nearby : player.getNearbyEntities(4.0, 2.5, 4.0)) {
            if (!(nearby instanceof LivingEntity living) || nearby.equals(player)) {
                continue;
            }
            if (living instanceof Tameable tame && tame.isTamed()) {
                continue;
            }
            if (cm != null && cm.settings().isEnabled()) {
                Claim claim = cm.getClaimAt(living.getLocation());
                if (claim != null) {
                    if (living instanceof Player && !cm.flagResolver().resolveEnvironmentFlag(claim, LandFlag.PVP)) {
                        continue;
                    }
                    if (!cm.flagResolver().resolveEnvironmentFlag(claim, LandFlag.DAMAGE)) {
                        continue;
                    }
                }
            }
            living.damage(aoeDamage, player);
        }
    }

    private boolean hasInscribedSpecialKind(Player player, int armorSlotIndex, SpecialArmorKind target) {
        return getInscribedSpecialKinds(player, armorSlotIndex).contains(target);
    }

    private EnumSet<SpecialArmorKind> getInscribedSpecialKinds(Player player, int armorSlotIndex) {
        ItemStack[] armor = player.getInventory().getArmorContents();
        if (armor == null || armorSlotIndex < 0 || armorSlotIndex >= armor.length) {
            return EnumSet.noneOf(SpecialArmorKind.class);
        }
        ItemStack piece = armor[armorSlotIndex];
        if (piece == null || piece.getType().isAir() || SlimefunItem.getByItem(piece) != null) {
            return EnumSet.noneOf(SpecialArmorKind.class);
        }
        InscriptionData data = SoulInscriptionRules.readInscription(plugin, piece);
        if (data == null || SoulInscriptionModels.isElytraGliderSource(data.sourceId())) {
            return EnumSet.noneOf(SpecialArmorKind.class);
        }
        SlimefunItem sf = SlimefunItem.getById(data.sourceId());
        if (sf == null || sf.isDisabled()
                || SoulInscriptionRules.isBlacklistedSlimefunItem(sf, manager.getExtraBlacklist(), manager.getExtraBlacklistAddons())) {
            return EnumSet.noneOf(SpecialArmorKind.class);
        }
        return SoulInscriptionRules.detectSpecialKinds(sf);
    }

    private boolean hasFullProtectionSet(Player player, ProtectionType protectionType) {
        ItemStack[] armor = player.getInventory().getArmorContents();
        if (armor == null || armor.length < 4) {
            return false;
        }
        Map<String, Integer> setCounts = new HashMap<>(2);
        for (ItemStack piece : armor) {
            if (piece == null || piece.getType().isAir()) {
                continue;
            }
            SlimefunItem sf = SlimefunItem.getByItem(piece);
            if (sf == null) {
                InscriptionData data = SoulInscriptionRules.readInscription(plugin, piece);
                if (data == null || SoulInscriptionModels.isElytraGliderSource(data.sourceId())) {
                    continue;
                }
                sf = SlimefunItem.getById(data.sourceId());
                if (sf == null || sf.isDisabled()
                        || SoulInscriptionRules.isBlacklistedSlimefunItem(sf, manager.getExtraBlacklist(), manager.getExtraBlacklistAddons())) {
                    continue;
                }
            }
            if (sf instanceof ProtectiveArmor pa) {
                ProtectionType[] types = pa.getProtectionTypes();
                if (types == null) {
                    continue;
                }
                for (ProtectionType pt : types) {
                    if (pt == protectionType) {
                        if (!pa.isFullSetRequired()) {
                            return true;
                        }
                        String setId = pa.getArmorSetId() != null ? pa.getArmorSetId().toString() : protectionType.name();
                        int next = setCounts.merge(setId.toLowerCase(java.util.Locale.ROOT), 1, Integer::sum);
                        if (next >= 4) {
                            return true;
                        }
                        break;
                    }
                }
            }
        }
        return false;
    }

    // ==================== 砂輪洗附魔與鐵砧修復保留銘刻 ====================

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onGrindstonePrepare(PrepareGrindstoneEvent event) {
        ItemStack result = event.getResult();
        if (result == null || result.getType().isAir()) {
            return;
        }
        GrindstoneInventory inv = event.getInventory();
        ItemStack upper = inv.getUpperItem();
        ItemStack lower = inv.getLowerItem();
        InscriptionData upperData = SoulInscriptionRules.readInscription(plugin, upper);
        InscriptionData lowerData = SoulInscriptionRules.readInscription(plugin, lower);
        InscriptionData preserved = (upperData != null) ? upperData : lowerData;
        if (preserved != null) {
            // 確保砂輪洗附魔／合併修復後，銘刻 PDC、Lore 與鞘翅 GLIDER 組件依然完好保留
            ItemStack restored = SoulInscriptionRules.applyInscription(plugin, result, preserved);
            event.setResult(restored);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onAnvilPrepare(PrepareAnvilEvent event) {
        ItemStack result = event.getResult();
        if (result == null || result.getType().isAir()) {
            return;
        }
        ItemStack left = event.getInventory().getFirstItem();
        InscriptionData data = SoulInscriptionRules.readInscription(plugin, left);
        if (data != null) {
            boolean missingPdc = SoulInscriptionRules.readInscription(plugin, result) == null;
            boolean needsGliderRestore = SoulInscriptionModels.isElytraGliderSource(data.sourceId());
            if (missingPdc || needsGliderRestore) {
                event.setResult(SoulInscriptionRules.applyInscription(plugin, result, data));
            }
        }
    }
}
