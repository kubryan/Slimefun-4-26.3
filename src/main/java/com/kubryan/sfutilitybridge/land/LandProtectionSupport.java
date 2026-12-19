package com.kubryan.sfutilitybridge.land;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import me.mrCookieSlime.Slimefun.api.BlockStorage;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.Tag;
import org.bukkit.block.Block;
import org.bukkit.entity.Allay;
import org.bukkit.entity.Animals;
import org.bukkit.entity.EnderDragon;
import org.bukkit.entity.Enderman;
import org.bukkit.entity.Entity;
import org.bukkit.entity.IronGolem;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.Ravager;
import org.bukkit.entity.Silverfish;
import org.bukkit.entity.Snowman;
import org.bukkit.entity.Tameable;
import org.bukkit.entity.Villager;
import org.bukkit.entity.Vindicator;
import org.bukkit.entity.WanderingTrader;
import org.bukkit.entity.WaterMob;
import org.bukkit.entity.Wither;
import org.bukkit.entity.WitherSkull;
import org.bukkit.entity.Zombie;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.util.Collection;
import java.util.EnumSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 領地保護監聽器共用底座（package-private）：
 * 集中權限／Flag 判定 helper、實體與物品分類工具、拒絕訊息節流與 Slimefun 方塊偵測。
 */
final class LandProtectionSupport {

    private static final long NOTIFY_COOLDOWN_MS = 1500L;

    private static final Set<Material> USE_BLOCKS = EnumSet.of(
            Material.LEVER,
            Material.REPEATER,
            Material.COMPARATOR,
            Material.NOTE_BLOCK,
            Material.DAYLIGHT_DETECTOR,
            Material.BELL,
            Material.ANVIL,
            Material.CHIPPED_ANVIL,
            Material.DAMAGED_ANVIL,
            Material.CRAFTING_TABLE,
            Material.ENCHANTING_TABLE,
            Material.GRINDSTONE,
            Material.LOOM,
            Material.SMITHING_TABLE,
            Material.STONECUTTER,
            Material.CARTOGRAPHY_TABLE,
            Material.BEACON,
            Material.RESPAWN_ANCHOR,
            Material.LODESTONE,
            Material.JUKEBOX,
            Material.LECTERN,
            Material.CHISELED_BOOKSHELF,
            Material.DECORATED_POT,
            Material.COMPOSTER,
            Material.CAULDRON,
            Material.WATER_CAULDRON,
            Material.LAVA_CAULDRON,
            Material.POWDER_SNOW_CAULDRON,
            Material.TNT,
            Material.DRAGON_EGG,
            Material.CAKE,
            Material.SWEET_BERRY_BUSH,
            Material.CAVE_VINES,
            Material.CAVE_VINES_PLANT,
            Material.BEEHIVE,
            Material.BEE_NEST,
            Material.FLOWER_POT
    );

    final SFUtilityBridge plugin;
    final ClaimManager claimManager;
    final SelectionManager selectionManager;
    private final Map<UUID, Long> lastDenyNotifyMs = new ConcurrentHashMap<>();

    LandProtectionSupport(
            SFUtilityBridge plugin,
            ClaimManager claimManager,
            SelectionManager selectionManager
    ) {
        this.plugin = Objects.requireNonNull(plugin, "plugin");
        this.claimManager = Objects.requireNonNull(claimManager, "claimManager");
        this.selectionManager = Objects.requireNonNull(selectionManager, "selectionManager");
    }

    static boolean isGriefingMob(Entity entity) {
        return entity instanceof Enderman
                || entity instanceof Wither
                || entity instanceof WitherSkull
                || entity instanceof EnderDragon
                || entity instanceof Ravager
                || entity instanceof Silverfish
                || entity instanceof Zombie
                || entity instanceof Vindicator;
    }

    static boolean isSlimefunBlock(Block block) {
        if (!Bukkit.getPluginManager().isPluginEnabled("Slimefun")) {
            return false;
        }
        try {
            return BlockStorage.check(block) != null;
        } catch (Throwable ignored) {
            return false;
        }
    }

    static boolean isFriendlyMob(Entity entity) {
        return entity instanceof Animals
                || entity instanceof Villager
                || entity instanceof Tameable
                || entity instanceof IronGolem
                || entity instanceof Snowman
                || entity instanceof Allay
                || entity instanceof WanderingTrader
                || entity instanceof WaterMob;
    }

    static boolean isWorldModifyingHandItem(ItemStack item) {
        if (item == null || item.getType().isAir()) {
            return false;
        }
        Material mat = item.getType();
        String name = mat.name();
        return name.endsWith("_AXE")
                || name.endsWith("_HOE")
                || name.endsWith("_SHOVEL")
                || mat == Material.FLINT_AND_STEEL
                || mat == Material.FIRE_CHARGE
                || mat == Material.BONE_MEAL
                || mat == Material.HONEYCOMB
                || mat == Material.SHEARS;
    }

    static boolean hasHarmfulEffect(Collection<PotionEffect> effects) {
        if (effects == null || effects.isEmpty()) {
            return false;
        }
        for (PotionEffect eff : effects) {
            PotionEffectType type = eff.getType();
            if (type.equals(PotionEffectType.INSTANT_DAMAGE)
                    || type.equals(PotionEffectType.POISON)
                    || type.equals(PotionEffectType.WITHER)
                    || type.equals(PotionEffectType.SLOWNESS)
                    || type.equals(PotionEffectType.WEAKNESS)
                    || type.equals(PotionEffectType.BLINDNESS)
                    || type.equals(PotionEffectType.MINING_FATIGUE)
                    || type.equals(PotionEffectType.HUNGER)
                    || type.equals(PotionEffectType.LEVITATION)
                    || type.equals(PotionEffectType.DARKNESS)) {
                return true;
            }
        }
        return false;
    }

    Player resolvePlayerAttacker(Entity damager) {
        if (damager instanceof Player player) {
            return player;
        }
        if (damager instanceof Projectile proj && proj.getShooter() instanceof Player shooter) {
            return shooter;
        }
        return null;
    }

    /**
     * 若針對特定玩家或領地明確設定了 DESTROY/PLACE，優先以該細項為準；否則參考總開關 BUILD。
     */
    boolean canBreakOrPlace(Player player, Claim claim, LandFlag specificFlag) {
        FlagResolver resolver = claimManager.flagResolver();
        if (resolver.isAdminBypass(player) || claim.owner().equals(player.getUniqueId())) {
            return true;
        }
        UUID uuid = player.getUniqueId();
        boolean hasSpecificOverride = claim.getPlayerFlag(uuid, specificFlag) != FlagState.INHERIT
                || claim.getClaimFlag(specificFlag) != FlagState.INHERIT;
        if (hasSpecificOverride) {
            return resolver.isAllowed(player, claim, specificFlag);
        }
        return resolver.isAllowed(player, claim, LandFlag.BUILD)
                || resolver.isAllowed(player, claim, specificFlag);
    }

    /**
     * 若針對特定玩家或領地明確設定了細項互動 Flag（DOOR / BUTTON / LEVER / ANVIL / BEACON / SHEAR / LEASH / RIDING / HOOK），
     * 優先以該細項為準；否則相容舊領地回退至總開關 USE。
     */
    boolean canUseSubFlag(Player player, Claim claim, LandFlag specificFlag) {
        FlagResolver resolver = claimManager.flagResolver();
        if (resolver.isAdminBypass(player) || claim.owner().equals(player.getUniqueId())) {
            return true;
        }
        UUID uuid = player.getUniqueId();
        boolean hasSpecificOverride = claim.getPlayerFlag(uuid, specificFlag) != FlagState.INHERIT
                || claim.getClaimFlag(specificFlag) != FlagState.INHERIT;
        if (hasSpecificOverride) {
            return resolver.isAllowed(player, claim, specificFlag);
        }
        return resolver.isAllowed(player, claim, LandFlag.USE)
                || resolver.isAllowed(player, claim, specificFlag);
    }

    boolean canIgnite(Player player, Claim claim) {
        FlagResolver resolver = claimManager.flagResolver();
        if (resolver.isAdminBypass(player) || claim.owner().equals(player.getUniqueId())) {
            return true;
        }
        UUID uuid = player.getUniqueId();
        boolean hasIgniteOverride = claim.getPlayerFlag(uuid, LandFlag.IGNITE) != FlagState.INHERIT
                || claim.getClaimFlag(LandFlag.IGNITE) != FlagState.INHERIT;
        if (hasIgniteOverride) {
            return resolver.isAllowed(player, claim, LandFlag.IGNITE);
        }
        return canBreakOrPlace(player, claim, LandFlag.PLACE);
    }

    boolean isUsableBlock(Material type) {
        return USE_BLOCKS.contains(type)
                || Tag.DOORS.isTagged(type)
                || Tag.TRAPDOORS.isTagged(type)
                || Tag.FENCE_GATES.isTagged(type)
                || Tag.BUTTONS.isTagged(type)
                || Tag.PRESSURE_PLATES.isTagged(type);
    }

    boolean isSameClaim(Claim a, Claim b) {
        if (a == b) {
            return true;
        }
        return a != null && b != null && a.id().equals(b.id());
    }

    String resolveOwnerName(UUID ownerUuid) {
        OfflinePlayer offline = Bukkit.getOfflinePlayer(ownerUuid);
        String name = offline.getName();
        return (name != null && !name.isBlank()) ? name : "未知玩家";
    }

    void notifyDenied(Player player, String path, String defaultMsg) {
        long now = System.currentTimeMillis();
        UUID uuid = player.getUniqueId();
        Long last = lastDenyNotifyMs.get(uuid);
        if (last != null && (now - last) < NOTIFY_COOLDOWN_MS) {
            return;
        }
        lastDenyNotifyMs.put(uuid, now);
        BaseMenu.sendConfigMessage(plugin, player, path, defaultMsg);
    }

    void clearNotifyState(UUID uuid) {
        lastDenyNotifyMs.remove(uuid);
    }
}
