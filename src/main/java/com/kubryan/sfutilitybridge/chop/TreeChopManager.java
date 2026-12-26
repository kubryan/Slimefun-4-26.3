package com.kubryan.sfutilitybridge.chop;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.durability.DurabilityGuardManager;
import com.kubryan.sfutilitybridge.mining.SlimefunToolCompatPolicy;
import io.github.thebusybiscuit.slimefun4.api.items.SlimefunItem;
import io.github.thebusybiscuit.slimefun4.core.attributes.Rechargeable;
import io.github.thebusybiscuit.slimefun4.implementation.Slimefun;
import io.github.thebusybiscuit.slimefun4.implementation.items.tools.ExplosiveTool;
import io.github.thebusybiscuit.slimefun4.libraries.dough.protection.Interaction;
import me.mrCookieSlime.Slimefun.api.BlockStorage;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.block.data.type.Leaves;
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
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

public class TreeChopManager implements Listener {

    private static final long CHOP_EXPIRE_MS = 12_000L;

    private final SFUtilityBridge plugin;
    private final NamespacedKey toggleKey;
    private final Map<BlockKey, ChopProgress> progressMap = new ConcurrentHashMap<>();
    private final Set<UUID> activeFellingPlayers = ConcurrentHashMap.newKeySet();

    private boolean featureEnabled;
    private boolean defaultEnabled;
    private boolean invertSneak;
    private int maxLogsPerTree;
    private int minNaturalLeaves;
    private int logsPerChop;
    private int maxChopsRequired;
    private int extraLogsPerDurability;
    private boolean fastLeafDecay;

    public TreeChopManager(SFUtilityBridge plugin) {
        this.plugin = plugin;
        this.toggleKey = new NamespacedKey(plugin, "tree_chop_enabled");
        reload();
    }

    public void reload() {
        this.featureEnabled = plugin.getConfig().getBoolean("tree-chop.enabled", true);
        this.defaultEnabled = plugin.getConfig().getBoolean("tree-chop.default-enabled", true);
        this.invertSneak = plugin.getConfig().getBoolean("tree-chop.invert-sneak", false);
        this.maxLogsPerTree = Math.clamp(plugin.getConfig().getInt("tree-chop.max-logs", 96), 8, 256);
        this.minNaturalLeaves = Math.clamp(plugin.getConfig().getInt("tree-chop.min-natural-leaves", 4), 1, 30);
        this.logsPerChop = Math.clamp(plugin.getConfig().getInt("tree-chop.logs-per-chop", 3), 1, 16);
        this.maxChopsRequired = Math.clamp(plugin.getConfig().getInt("tree-chop.max-chops", 12), 1, 32);
        this.extraLogsPerDurability = Math.clamp(plugin.getConfig().getInt("tree-chop.extra-logs-per-durability", 2), 1, 10);
        this.fastLeafDecay = plugin.getConfig().getBoolean("tree-chop.fast-leaf-decay", true);
        progressMap.clear();
    }

    public void shutdown() {
        progressMap.clear();
        activeFellingPlayers.clear();
    }

    public boolean isFeatureEnabled() {
        return featureEnabled;
    }

    public boolean isInvertSneak() {
        return invertSneak;
    }

    public boolean isChopEnabledFor(Player player) {
        if (!featureEnabled || player == null) {
            return false;
        }
        Byte stored = player.getPersistentDataContainer().get(toggleKey, PersistentDataType.BYTE);
        if (stored == null) {
            return defaultEnabled;
        }
        return stored == (byte) 1;
    }

    public boolean toggleChop(Player player) {
        boolean next = !isChopEnabledFor(player);
        player.getPersistentDataContainer().set(toggleKey, PersistentDataType.BYTE, next ? (byte) 1 : (byte) 0);
        com.kubryan.sfutilitybridge.preferences.PlayerPreferencesManager.notifyIfReady(plugin, player);
        return next;
    }

    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent event) {
        activeFellingPlayers.remove(event.getPlayer().getUniqueId());
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBlockBreak(BlockBreakEvent event) {
        if (!featureEnabled) {
            return;
        }

        Player player = event.getPlayer();
        if (player.getGameMode() == GameMode.CREATIVE) {
            return;
        }
        if (activeFellingPlayers.contains(player.getUniqueId())) {
            return;
        }
        Block startBlock = event.getBlock();
        if (!isChoppableLog(startBlock.getType())) {
            return;
        }
        if (BlockStorage.check(startBlock) != null) {
            return;
        }

        if (!isChopEnabledFor(player)) {
            if (fastLeafDecay && plugin.getFastLeafDecayManager() != null) {
                plugin.getFastLeafDecayManager().onManualLogBroken(startBlock);
            }
            return;
        }

        boolean shouldTrigger = invertSneak ? player.isSneaking() : !player.isSneaking();
        if (!shouldTrigger) {
            // 即使玩家蹲下單格手動砍伐，若打破的是黏液科技／ExoticGarden 果樹最後一截原木仍通知快速凋零防浮空
            if (fastLeafDecay && plugin.getFastLeafDecayManager() != null) {
                plugin.getFastLeafDecayManager().onManualLogBroken(startBlock);
            }
            return;
        }

        ItemStack axe = player.getInventory().getItemInMainHand();
        if (!isAxe(axe)) {
            if (fastLeafDecay && plugin.getFastLeafDecayManager() != null) {
                plugin.getFastLeafDecayManager().onManualLogBroken(startBlock);
            }
            return;
        }
        // 若玩家正在發動 mcMMO 伐木主動技（Tree Feller），自動暫讓給 mcMMO 避免雙重觸發
        if (plugin.getMcMmoBridgeManager() != null && plugin.getMcMmoBridgeManager().shouldYieldTreeChop(player)) {
            return;
        }

        // 排除 Slimefun 原生伐木斧與擴充特殊斧（FluffyMachines 升級伐木斧／Paxel、InfinityExpansion、SlimeTinker）
        SlimefunItem heldSf = SlimefunItem.getByItem(axe);
        if (heldSf != null) {
            String addonName = heldSf.getAddon() != null ? heldSf.getAddon().getName() : null;
            if (SlimefunToolCompatPolicy.shouldExcludeAxeFromTreeChop(
                    heldSf.getId(), addonName, heldSf.getClass().getName(), heldSf instanceof ExplosiveTool)) {
                if (fastLeafDecay && plugin.getFastLeafDecayManager() != null) {
                    plugin.getFastLeafDecayManager().onManualLogBroken(startBlock);
                }
                return;
            }
        }

        TreeScanResult scan = scanTree(player, startBlock);
        if (scan.logs().size() <= 1 || scan.naturalLeavesCount() < minNaturalLeaves) {
            // 單格原木或無自然樹葉（玩家建築原木），放行原版單格破壞；若鄰接黏液果樹葉則通知快速凋零
            if (fastLeafDecay && plugin.getFastLeafDecayManager() != null) {
                plugin.getFastLeafDecayManager().onManualLogBroken(startBlock);
            }
            return;
        }

        // 保護 SlimyTreeTaps 樹液龍頭：若樹幹上附有樹液採集裝置，立即中止連鎖砍樹，避免連根破壞玩家裝置
        if (hasAdjacentTreeTap(scan.logs())) {
            player.sendActionBar(Component.text("⚠ 偵測到樹幹附有樹液龍頭（SlimyTreeTaps），已取消連鎖砍樹以防破壞裝置", NamedTextColor.YELLOW));
            return;
        }

        int totalLogs = scan.logs().size();
        int requiredChops = Math.clamp((int) Math.ceil((double) totalLogs / logsPerChop), 1, maxChopsRequired);
        if (requiredChops <= 1) {
            fellWholeTree(player, startBlock, scan, axe);
            return;
        }

        BlockKey anchor = scan.anchorKey();
        long now = System.currentTimeMillis();
        ChopProgress prev = progressMap.get(anchor);
        int currentChops = (prev == null || (now - prev.lastUpdatedMs()) > CHOP_EXPIRE_MS)
                ? 1
                : prev.chops() + 1;

        if (currentChops < requiredChops) {
            // 尚未達到砍倒所需刀數：保留樹幹並扣除 1 點耐久
            event.setCancelled(true);

            if (!com.kubryan.sfutilitybridge.land.LandProtectionListener.isItemDurabilityDisabledAt(plugin.getClaimManager(), startBlock.getLocation())
                    && !tryDamageToolSafely(player, axe, 1)) {
                player.sendActionBar(Component.text("🛡 工具耐久見底，已中止連鎖砍樹！", NamedTextColor.RED));
                player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.75f, 1.2f);
                return;
            }

            progressMap.put(anchor, new ChopProgress(currentChops, now));
            float ratio = (float) currentChops / requiredChops;
            startBlock.getWorld().playSound(
                    startBlock.getLocation().add(0.5, 0.5, 0.5),
                    Sound.ITEM_AXE_STRIP,
                    0.85f,
                    0.75f + (ratio * 0.55f)
            );
            startBlock.getWorld().spawnParticle(
                    Particle.BLOCK,
                    startBlock.getLocation().add(0.5, 0.5, 0.5),
                    14,
                    0.35, 0.35, 0.35,
                    startBlock.getBlockData()
            );
            sendChopProgressActionBar(player, currentChops, requiredChops, totalLogs);
            return;
        }

        // 刀數達標：放行目標方塊自然破壞，並一次砍倒整棵樹
        progressMap.remove(anchor);
        fellWholeTree(player, startBlock, scan, axe);
    }

    private void fellWholeTree(Player player, Block rootBrokenBlock, TreeScanResult scan, ItemStack axe) {
        UUID uuid = player.getUniqueId();
        activeFellingPlayers.add(uuid);

        List<Block> extraLogs = new ArrayList<>(scan.logs().size());
        for (Block b : scan.logs()) {
            if (!b.equals(rootBrokenBlock)) {
                extraLogs.add(b);
            }
        }
        extraLogs.sort(Comparator.comparingInt(Block::getY));

        List<Block> felledLogs = new ArrayList<>(scan.logs().size());
        felledLogs.add(rootBrokenBlock);

        int felledExtra = 0;
        int durabilityDebt = 0;
        boolean stoppedByDurability = false;

        try {
            for (Block logBlock : extraLogs) {
                if (!isChoppableLog(logBlock.getType()) || BlockStorage.check(logBlock) != null) {
                    continue;
                }
                if (!Slimefun.getProtectionManager().hasPermission(player, logBlock, Interaction.BREAK_BLOCK)) {
                    continue;
                }

                durabilityDebt++;
                if (durabilityDebt >= extraLogsPerDurability) {
                    if (!com.kubryan.sfutilitybridge.land.LandProtectionListener.isItemDurabilityDisabledAt(plugin.getClaimManager(), logBlock.getLocation())
                            && !tryDamageToolSafely(player, axe, 1)) {
                        stoppedByDurability = true;
                        break;
                    }
                    durabilityDebt = 0;
                }

                logBlock.breakNaturally(axe);
                felledLogs.add(logBlock);
                felledExtra++;
            }
        } finally {
            activeFellingPlayers.remove(uuid);
        }


        int totalFelled = felledExtra + 1;
        rootBrokenBlock.getWorld().playSound(
                rootBrokenBlock.getLocation().add(0.5, 0.5, 0.5),
                Sound.BLOCK_WOOD_BREAK,
                1.0f,
                0.7f
        );

        if (stoppedByDurability) {
            player.sendActionBar(Component.text("🌲 已砍下 " + totalFelled + " 格原木（斧頭耐久見底已自動停手）", NamedTextColor.YELLOW));
        } else {
            player.sendActionBar(Component.text("🌲 整棵樹木已砍倒！共採集 " + totalFelled + " 格原木", NamedTextColor.GREEN));
        }

        if (plugin.getQuestManager() != null) {
            plugin.getQuestManager().recordStatIncrement(uuid, "tree_chop", 1);
        }

        if (fastLeafDecay && plugin.getFastLeafDecayManager() != null) {
            plugin.getFastLeafDecayManager().onTreeFelled(rootBrokenBlock.getWorld(), felledLogs);
        }
    }

    /**
     * 檢查整棵樹的任一原木四個水平側面是否附掛了 {@code SlimyTreeTaps} 樹液龍頭（同時供林業管理器共用）。
     */
    public static boolean hasAdjacentTreeTap(java.util.Collection<Block> logs) {
        if (logs == null || logs.isEmpty() || !org.bukkit.Bukkit.getPluginManager().isPluginEnabled("Slimefun")) {
            return false;
        }
        org.bukkit.block.BlockFace[] horizontal = {
                org.bukkit.block.BlockFace.NORTH,
                org.bukkit.block.BlockFace.SOUTH,
                org.bukkit.block.BlockFace.EAST,
                org.bukkit.block.BlockFace.WEST
        };
        for (Block log : logs) {
            if (log == null) continue;
            for (org.bukkit.block.BlockFace face : horizontal) {
                Block side = log.getRelative(face);
                if (side.getType().isAir()) continue;
                SlimefunItem sf = BlockStorage.check(side);
                if (sf != null) {
                    String addonName = sf.getAddon() != null ? sf.getAddon().getName() : null;
                    if (SlimefunToolCompatPolicy.isTreeTapBlock(sf.getId(), addonName, sf.getClass().getName())) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    private TreeScanResult scanTree(Player player, Block startBlock) {
        World world = startBlock.getWorld();
        String worldName = world.getName();
        int baseY = startBlock.getY();

        Set<BlockKey> visitedLogs = new LinkedHashSet<>();
        List<Block> orderedLogs = new ArrayList<>();
        Set<Location> candidateLeaves = new HashSet<>();
        Queue<Block> queue = new ArrayDeque<>();

        BlockKey startKey = BlockKey.of(startBlock);
        visitedLogs.add(startKey);
        orderedLogs.add(startBlock);
        queue.add(startBlock);

        BlockKey anchor = startKey;

        while (!queue.isEmpty() && orderedLogs.size() < maxLogsPerTree) {
            Block current = queue.poll();
            for (int dx = -1; dx <= 1; dx++) {
                for (int dy = 0; dy <= 1; dy++) {
                    for (int dz = -1; dz <= 1; dz++) {
                        if (dx == 0 && dy == 0 && dz == 0) {
                            continue;
                        }
                        Block neighbor = current.getRelative(dx, dy, dz);
                        if (neighbor.getY() < baseY) {
                            continue;
                        }
                        Material type = neighbor.getType();

                        if (Tag.LEAVES.isTagged(type)) {
                            boolean isNaturalLeaf = (neighbor.getBlockData() instanceof Leaves leaves && !leaves.isPersistent());
                            boolean isSfLeaf = plugin.getFastLeafDecayManager() != null
                                    && plugin.getFastLeafDecayManager().isSlimefunTreeLeafBlock(neighbor);
                            if (isNaturalLeaf || isSfLeaf) {
                                candidateLeaves.add(neighbor.getLocation());
                            }
                            continue;
                        }

                        if (!isChoppableLog(type)) {
                            continue;
                        }
                        if (BlockStorage.check(neighbor) != null) {
                            continue;
                        }

                        BlockKey key = new BlockKey(worldName, neighbor.getX(), neighbor.getY(), neighbor.getZ());
                        if (visitedLogs.contains(key)) {
                            continue;
                        }
                        if (!Slimefun.getProtectionManager().hasPermission(player, neighbor, Interaction.BREAK_BLOCK)) {
                            continue;
                        }

                        visitedLogs.add(key);
                        orderedLogs.add(neighbor);
                        queue.add(neighbor);

                        if (key.compareTo(anchor) < 0) {
                            anchor = key;
                        }
                        if (orderedLogs.size() >= maxLogsPerTree) {
                            break;
                        }
                    }
                    if (orderedLogs.size() >= maxLogsPerTree) {
                        break;
                    }
                }
                if (orderedLogs.size() >= maxLogsPerTree) {
                    break;
                }
            }
        }

        // 若最後一批原木上方還有樹葉，補掃一層鄰近自然樹葉避免漏判高樹樹冠
        int tailStart = Math.max(0, orderedLogs.size() - 12);
        for (int i = tailStart; i < orderedLogs.size(); i++) {
            Block topLog = orderedLogs.get(i);
            for (int dx = -1; dx <= 1; dx++) {
                for (int dy = 0; dy <= 2; dy++) {
                    for (int dz = -1; dz <= 1; dz++) {
                        Block b = topLog.getRelative(dx, dy, dz);
                        if (Tag.LEAVES.isTagged(b.getType()) && b.getBlockData() instanceof Leaves leaves) {
                            boolean isSfLeaf = plugin.getFastLeafDecayManager() != null
                                    && plugin.getFastLeafDecayManager().isSlimefunTreeLeafBlock(b);
                            if (!leaves.isPersistent() || isSfLeaf) {
                                candidateLeaves.add(b.getLocation());
                            }
                        }
                    }
                }
            }
        }

        return new TreeScanResult(anchor, orderedLogs, candidateLeaves.size(), candidateLeaves);
    }

    /**
     * 安全扣除工具耐久（支援耐久附魔，並遵守 DurabilityGuardManager 最後 1 點耐久防爆保護）。
     */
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

        int adjustedRaw = rawDamage;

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
        if (!guardActive && nextDamage >= maxDurability) {
            ItemStack brokenClone = item.clone();
            player.getInventory().setItemInMainHand(null);
            player.playSound(player.getLocation(), Sound.ENTITY_ITEM_BREAK, 0.8f, 1.0f);
            Bukkit.getPluginManager().callEvent(new org.bukkit.event.player.PlayerItemBreakEvent(player, brokenClone));
            return false;
        }
        damageable.setDamage(nextDamage);
        item.setItemMeta(damageable);
        return !guardActive || (maxDurability - nextDamage) >= 1;
    }

    private void sendChopProgressActionBar(Player player, int current, int required, int totalLogs) {
        int barSlots = 10;
        int filled = Math.clamp(Math.round((current * (float) barSlots) / required), 1, barSlots);
        String filledBar = "■".repeat(filled);
        String emptyBar = "□".repeat(barSlots - filled);

        Component bar = Component.text("🪓 砍伐進度 [", NamedTextColor.GOLD)
                .append(Component.text(filledBar, NamedTextColor.GREEN, TextDecoration.BOLD))
                .append(Component.text(emptyBar, NamedTextColor.DARK_GRAY))
                .append(Component.text("] " + current + "/" + required + " 刀", NamedTextColor.YELLOW))
                .append(Component.text(" (共 " + totalLogs + " 格原木)", NamedTextColor.GRAY));
        player.sendActionBar(bar);
    }

    private static boolean isAxe(ItemStack item) {
        if (item == null || item.getType().isAir()) {
            return false;
        }
        return item.getType().name().endsWith("_AXE");
    }

    private static boolean isChoppableLog(Material mat) {
        return Tag.LOGS.isTagged(mat) || mat == Material.MANGROVE_ROOTS || mat == Material.MUDDY_MANGROVE_ROOTS;
    }

    private record BlockKey(String world, int x, int y, int z) implements Comparable<BlockKey> {
        static BlockKey of(Block b) {
            return new BlockKey(b.getWorld().getName(), b.getX(), b.getY(), b.getZ());
        }

        @Override
        public int compareTo(BlockKey o) {
            if (this.y != o.y) return Integer.compare(this.y, o.y);
            if (this.x != o.x) return Integer.compare(this.x, o.x);
            return Integer.compare(this.z, o.z);
        }
    }

    private record ChopProgress(int chops, long lastUpdatedMs) {}

    private record TreeScanResult(
            BlockKey anchorKey,
            List<Block> logs,
            int naturalLeavesCount,
            Set<Location> leafLocations
    ) {}
}