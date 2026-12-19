package com.kubryan.sfutilitybridge.mining;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.durability.DurabilityGuardManager;
import io.github.thebusybiscuit.slimefun4.api.items.SlimefunItem;
import io.github.thebusybiscuit.slimefun4.core.attributes.Rechargeable;
import io.github.thebusybiscuit.slimefun4.implementation.Slimefun;
import io.github.thebusybiscuit.slimefun4.libraries.dough.protection.Interaction;
import me.mrCookieSlime.Slimefun.api.BlockStorage;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.block.Block;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.Damageable;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Queue;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

public class VeinMinerManager implements Listener {

    private final SFUtilityBridge plugin;
    private final NamespacedKey toggleKey;
    private final Set<UUID> activeMiners = ConcurrentHashMap.newKeySet();

    private boolean featureEnabled;
    private boolean defaultEnabled;
    private boolean requireSneak;
    private int maxBlocksPerVein;
    private int oresPerDurability;

    public VeinMinerManager(SFUtilityBridge plugin) {
        this.plugin = plugin;
        this.toggleKey = new NamespacedKey(plugin, "vein_miner_enabled");
        reload();
    }

    public void reload() {
        this.featureEnabled = plugin.getConfig().getBoolean("vein-miner.enabled", true);
        this.defaultEnabled = plugin.getConfig().getBoolean("vein-miner.default-enabled", true);
        this.requireSneak = plugin.getConfig().getBoolean("vein-miner.require-sneak", true);
        this.maxBlocksPerVein = Math.clamp(plugin.getConfig().getInt("vein-miner.max-blocks", 64), 4, 128);
        this.oresPerDurability = Math.clamp(plugin.getConfig().getInt("vein-miner.ores-per-durability", 1), 1, 8);
    }

    public void shutdown() {
        activeMiners.clear();
    }

    public boolean isFeatureEnabled() {
        return featureEnabled;
    }

    public int getMaxBlocksPerVein() {
        return maxBlocksPerVein;
    }

    public boolean isRequireSneak() {
        return requireSneak;
    }

    public boolean isVeinMinerEnabledFor(Player player) {
        if (!featureEnabled || player == null) {
            return false;
        }
        Byte stored = player.getPersistentDataContainer().get(toggleKey, PersistentDataType.BYTE);
        if (stored == null) {
            return defaultEnabled;
        }
        return stored == (byte) 1;
    }

    public boolean toggleVeinMiner(Player player) {
        boolean next = !isVeinMinerEnabledFor(player);
        player.getPersistentDataContainer().set(toggleKey, PersistentDataType.BYTE, next ? (byte) 1 : (byte) 0);
        return next;
    }

    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent event) {
        activeMiners.remove(event.getPlayer().getUniqueId());
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBlockBreak(BlockBreakEvent event) {
        if (!featureEnabled) {
            return;
        }
        Player player = event.getPlayer();
        if (player.getGameMode() == GameMode.CREATIVE || activeMiners.contains(player.getUniqueId())) {
            return;
        }
        if (!isVeinMinerEnabledFor(player)) {
            return;
        }
        if (requireSneak && !player.isSneaking()) {
            return;
        }

        Block origin = event.getBlock();
        String oreFamily = resolveOreFamily(origin.getType());
        if (oreFamily == null || BlockStorage.check(origin) != null) {
            return;
        }

        ItemStack pickaxe = player.getInventory().getItemInMainHand();
        var sem = plugin.getSpecialEnchantManager();
        var enchantUtil = (sem != null && sem.isFeatureEnabled()) ? sem.getUtil() : null;
        if (enchantUtil != null && enchantUtil.isInsuredBroken(pickaxe)) {
            return;
        }
        if (!isPickaxe(pickaxe) || origin.getDrops(pickaxe, player).isEmpty()) {
            return;
        }
        // 若玩家正在發動 mcMMO 挖礦主動技（Super Breaker / Giga Drill），自動暫讓給 mcMMO 避免衝突
        if (plugin.getMcMmoBridgeManager() != null && plugin.getMcMmoBridgeManager().shouldYieldVeinMiner(player)) {
            return;
        }

        // 排除 Slimefun 原生特殊鎬（礦脈鎬／爆炸鎬／熔煉鎬），避免與 Slimefun 內建破壞邏輯衝突
        SlimefunItem heldSf = SlimefunItem.getByItem(pickaxe);
        if (heldSf != null) {
            String sfId = heldSf.getId().toUpperCase(java.util.Locale.ROOT);
            if (sfId.equals("PICKAXE_OF_VEIN_MINING")
                    || sfId.equals("EXPLOSIVE_PICKAXE")
                    || sfId.equals("SMELTERS_PICKAXE")) {
                return;
            }
        }

        List<Block> veinBlocks = scanOreVein(player, origin, oreFamily);
        if (veinBlocks.size() <= 1) {
            return;
        }

        UUID uuid = player.getUniqueId();
        activeMiners.add(uuid);

        int minedExtra = 0;
        int durabilityDebt = 0;
        boolean stoppedByDurability = false;

        try {
            for (Block target : veinBlocks) {
                if (target.equals(origin)) {
                    continue;
                }
                if (!oreFamily.equals(resolveOreFamily(target.getType())) || BlockStorage.check(target) != null) {
                    continue;
                }
                if (!Slimefun.getProtectionManager().hasPermission(player, target, Interaction.BREAK_BLOCK)) {
                    continue;
                }

                durabilityDebt++;
                if (durabilityDebt >= oresPerDurability) {
                    if (!tryDamageToolSafely(player, pickaxe, 1)) {
                        stoppedByDurability = true;
                        break;
                    }
                    durabilityDebt = 0;
                }

                if (enchantUtil != null && (enchantUtil.hasEnchant(pickaxe, com.kubryan.sfutilitybridge.enchant.SpecialEnchantment.AUTO_SMELT)
                        || enchantUtil.hasEnchant(pickaxe, com.kubryan.sfutilitybridge.enchant.SpecialEnchantment.MAGNET))) {
                    java.util.Collection<ItemStack> rawDrops = target.getDrops(pickaxe, player);
                    org.bukkit.Location dropLoc = target.getLocation().add(0.5, 0.5, 0.5);
                    List<ItemStack> groundDrops = enchantUtil.processHarvestedDrops(player, pickaxe, dropLoc, rawDrops);
                    target.setType(Material.AIR);
                    for (ItemStack d : groundDrops) {
                        target.getWorld().dropItemNaturally(dropLoc, d);
                    }
                } else {
                    target.breakNaturally(pickaxe);
                }
                minedExtra++;
            }
        } finally {
            activeMiners.remove(uuid);
        }

        if (minedExtra > 0) {
            if (enchantUtil != null) {
                enchantUtil.applyBluntCurseIfPresent(player, pickaxe);
            }
            int totalMined = minedExtra + 1;
            player.playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.45f, 1.35f);
            if (stoppedByDurability) {
                player.sendActionBar(Component.text("⛏ 連鎖開採 " + totalMined + " 格礦脈（工具耐久見底已自動停手）", NamedTextColor.YELLOW));
            } else {
                player.sendActionBar(Component.text("⛏ 礦脈連鎖開採完成！共採集 " + totalMined + " 格礦石", NamedTextColor.AQUA));
            }
            if (plugin.getQuestManager() != null) {
                plugin.getQuestManager().recordStatIncrement(uuid, "vein_mine", 1);
            }
        }
    }

    private List<Block> scanOreVein(Player player, Block origin, String oreFamily) {
        String worldName = origin.getWorld().getName();
        Set<BlockPos> visited = new HashSet<>();
        List<Block> result = new ArrayList<>();
        Queue<Block> queue = new ArrayDeque<>();

        visited.add(BlockPos.of(origin));
        result.add(origin);
        queue.add(origin);

        while (!queue.isEmpty() && result.size() < maxBlocksPerVein) {
            Block current = queue.poll();
            for (int dx = -1; dx <= 1; dx++) {
                for (int dy = -1; dy <= 1; dy++) {
                    for (int dz = -1; dz <= 1; dz++) {
                        if (dx == 0 && dy == 0 && dz == 0) {
                            continue;
                        }
                        Block neighbor = current.getRelative(dx, dy, dz);
                        if (!oreFamily.equals(resolveOreFamily(neighbor.getType()))) {
                            continue;
                        }
                        if (BlockStorage.check(neighbor) != null) {
                            continue;
                        }
                        BlockPos pos = new BlockPos(worldName, neighbor.getX(), neighbor.getY(), neighbor.getZ());
                        if (visited.contains(pos)) {
                            continue;
                        }
                        if (!Slimefun.getProtectionManager().hasPermission(player, neighbor, Interaction.BREAK_BLOCK)) {
                            continue;
                        }

                        visited.add(pos);
                        result.add(neighbor);
                        queue.add(neighbor);
                        if (result.size() >= maxBlocksPerVein) {
                            return result;
                        }
                    }
                }
            }
        }
        return result;
    }

    private boolean tryDamageToolSafely(Player player, ItemStack item, int rawDamage) {
        if (item == null || item.getType().isAir() || rawDamage <= 0) {
            return true;
        }
        ItemMeta meta = item.getItemMeta();
        if (!(meta instanceof Damageable damageable) || meta.isUnbreakable()) {
            return true;
        }
        SlimefunItem sfItem = SlimefunItem.getByItem(item);
        if (sfItem instanceof Rechargeable rechargeable) {
            return rechargeable.removeItemCharge(item, rawDamage * 0.5f);
        }

        int maxDurability = damageable.hasMaxDamage()
                ? damageable.getMaxDamage()
                : item.getType().getMaxDurability();
        if (maxDurability <= 0) {
            return true;
        }

        int remaining = Math.max(0, maxDurability - damageable.getDamage());
        DurabilityGuardManager guard = plugin.getDurabilityGuardManager();
        boolean guardActive = guard != null && guard.isGuardEnabledFor(player);

        if (guardActive && remaining <= 1) {
            return false;
        }

        var sem = plugin.getSpecialEnchantManager();
        var enchantUtil = (sem != null && sem.isFeatureEnabled()) ? sem.getUtil() : null;
        int adjustedRaw = (enchantUtil != null) ? enchantUtil.adjustRawToolDamageForCurse(item, rawDamage) : rawDamage;

        int unbreakingLevel = item.getEnchantmentLevel(Enchantment.UNBREAKING);
        int actualDamage = 0;
        for (int i = 0; i < adjustedRaw; i++) {
            if (unbreakingLevel > 0 && ThreadLocalRandom.current().nextInt(unbreakingLevel + 1) > 0) {
                continue;
            }
            actualDamage++;
        }

        if (actualDamage <= 0) {
            return true;
        }

        if (guardActive && (remaining - actualDamage) < 1) {
            actualDamage = Math.max(0, remaining - 1);
            if (actualDamage == 0) {
                return false;
            }
        }

        int nextDamage = Math.min(maxDurability, damageable.getDamage() + actualDamage);
        if (enchantUtil != null && enchantUtil.tryTriggerInsuranceLock(player, item, nextDamage, maxDurability)) {
            return false;
        }
        if (!guardActive && nextDamage >= maxDurability) {
            ItemStack brokenClone = item.clone();
            player.getInventory().setItemInMainHand(null);
            player.playSound(player.getLocation(), Sound.ENTITY_ITEM_BREAK, 0.8f, 1.0f);
            org.bukkit.Bukkit.getPluginManager().callEvent(new org.bukkit.event.player.PlayerItemBreakEvent(player, brokenClone));
            return false;
        }
        damageable.setDamage(nextDamage);
        item.setItemMeta(damageable);
        return !guardActive || (maxDurability - nextDamage) >= 1;
    }

    private static boolean isPickaxe(ItemStack item) {
        return item != null && !item.getType().isAir() && item.getType().name().endsWith("_PICKAXE");
    }

    private static String resolveOreFamily(Material mat) {
        return switch (mat) {
            case COAL_ORE, DEEPSLATE_COAL_ORE -> "COAL";
            case COPPER_ORE, DEEPSLATE_COPPER_ORE -> "COPPER";
            case IRON_ORE, DEEPSLATE_IRON_ORE -> "IRON";
            case GOLD_ORE, DEEPSLATE_GOLD_ORE, NETHER_GOLD_ORE -> "GOLD";
            case REDSTONE_ORE, DEEPSLATE_REDSTONE_ORE -> "REDSTONE";
            case LAPIS_ORE, DEEPSLATE_LAPIS_ORE -> "LAPIS";
            case DIAMOND_ORE, DEEPSLATE_DIAMOND_ORE -> "DIAMOND";
            case EMERALD_ORE, DEEPSLATE_EMERALD_ORE -> "EMERALD";
            case NETHER_QUARTZ_ORE -> "QUARTZ";
            default -> null;
        };
    }

    private record BlockPos(String world, int x, int y, int z) {
        static BlockPos of(Block b) {
            return new BlockPos(b.getWorld().getName(), b.getX(), b.getY(), b.getZ());
        }
    }
}