package com.kubryan.sfutilitybridge.apotheosis;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.affix.AffixData;
import com.kubryan.sfutilitybridge.affix.AffixItemCodec;
import com.kubryan.sfutilitybridge.affix.AffixManager;
import com.kubryan.sfutilitybridge.affix.EquipCategory;
import com.kubryan.sfutilitybridge.affix.GemPurity;
import com.kubryan.sfutilitybridge.affix.GemType;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.block.Barrel;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.block.Chest;
import org.bukkit.block.DoubleChest;
import org.bukkit.entity.Player;
import org.bukkit.entity.minecart.StorageMinecart;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryMoveItemEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.vehicle.VehicleDestroyEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.loot.LootContext;
import org.bukkit.loot.LootTable;
import org.bukkit.loot.Lootable;
import org.bukkit.persistence.PersistentDataHolder;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.scheduler.BukkitTask;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 個人化戰利品箱服務（Phase C-2）：
 * <ul>
 *     <li>對象：具備原版 {@link LootTable} 的箱子、木桶與箱子礦車（自建箱完全不受影響）。</li>
 *     <li>DB 鍵規範：方塊箱子／木桶以 {@code worldId + 主半邊座標}；箱子礦車寫入不可變 PDC {@code sfu_container_uuid}，推動絕不洗箱。</li>
 *     <li>首次互動前攔截轉換（開箱、漏斗抽取、破壞），清空原容器 {@link LootTable} 與實體內容，開啟虛擬個人 Inventory 並同步 DB。</li>
 *     <li>依個人種子生成戰利品並注入 RC3 詞綴裝備與寶石機率；每 2 秒對 16 格內尚未開啟該箱的玩家發送個人提示粒子。</li>
 * </ul>
 */
public final class InstancedLootService implements Listener {

    private final SFUtilityBridge plugin;
    private final ApotheosisConfig config;
    private final InstancedLootRepository repository;

    private final NamespacedKey containerKeyPdc;
    private final NamespacedKey minecartUuidPdc;

    /** 已載入且轉換過的方塊容器快取（containerKey -> 區塊中心座標），供 16 格內粒子提示 */
    private final Map<String, Location> cachedBlockContainers = new ConcurrentHashMap<>();
    private BukkitTask particleTask;

    public InstancedLootService(SFUtilityBridge plugin, ApotheosisConfig config, InstancedLootRepository repository) {
        this.plugin = plugin;
        this.config = config;
        this.repository = repository;
        this.containerKeyPdc = new NamespacedKey(plugin, "sfu_instanced_loot_key");
        this.minecartUuidPdc = new NamespacedKey(plugin, "sfu_container_uuid");
    }

    public void start() {
        repository.initialize();
        stopParticleTask();
        particleTask = Bukkit.getScheduler().runTaskTimer(plugin, this::tickParticleHints, 40L, 40L);
    }

    public void shutdown() {
        stopParticleTask();
        cachedBlockContainers.clear();
        repository.shutdown();
    }

    private void stopParticleTask() {
        if (particleTask != null) {
            particleTask.cancel();
            particleTask = null;
        }
    }

    // ==================== 規範化鍵產生（純 Java 可單元測試） ====================

    public static String canonicalBlockKey(UUID worldId, int x, int y, int z) {
        return "block:" + worldId + ":" + x + ":" + y + ":" + z;
    }

    /**
     * 雙層箱統一取主半邊座標（較小 X，若同 X 則較小 Z）。
     */
    public static String canonicalDoubleChestKey(UUID worldId, int x1, int y1, int z1, int x2, int y2, int z2) {
        if (x1 < x2 || (x1 == x2 && z1 <= z2)) {
            return canonicalBlockKey(worldId, x1, y1, z1);
        }
        return canonicalBlockKey(worldId, x2, y2, z2);
    }

    /**
     * 箱子礦車一律使用不可變 {@code container_uuid}，與座標脫鉤以防推動洗箱。
     */
    public static String canonicalMinecartKey(String containerUuid) {
        return "minecart:" + containerUuid;
    }

    // ==================== 開箱攔截 ====================

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBlockInteract(PlayerInteractEvent event) {
        if (!config.isInstancedLootEnabled()) {
            return;
        }
        if (event.getAction() != Action.RIGHT_CLICK_BLOCK || event.getHand() != EquipmentSlot.HAND) {
            return;
        }
        Block block = event.getClickedBlock();
        if (block == null) {
            return;
        }
        BlockState state = block.getState();
        if (!(state instanceof Chest) && !(state instanceof Barrel)) {
            return;
        }
        Player player = event.getPlayer();
        if (player.isSneaking() && !player.getInventory().getItemInMainHand().getType().isAir()) {
            return;
        }

        String key = ensureConvertedBlock(state);
        if (key == null) {
            return;
        }
        event.setCancelled(true);
        openPersonalInventory(player, key, state.getLocation(), state instanceof Chest c && c.getInventory().getHolder() instanceof DoubleChest ? 54 : 27);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onMinecartInteract(PlayerInteractEntityEvent event) {
        if (!config.isInstancedLootEnabled() || event.getHand() != EquipmentSlot.HAND) {
            return;
        }
        if (!(event.getRightClicked() instanceof StorageMinecart cart)) {
            return;
        }
        String key = ensureConvertedMinecart(cart);
        if (key == null) {
            return;
        }
        event.setCancelled(true);
        openPersonalInventory(event.getPlayer(), key, cart.getLocation(), 27);
    }

    // ==================== 防漏斗偷箱與破壞保護 ====================

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onHopperMove(InventoryMoveItemEvent event) {
        if (!config.isInstancedLootEnabled()) {
            return;
        }
        InventoryHolder src = event.getSource().getHolder();
        if (src instanceof Chest c) {
            if (ensureConvertedBlock(c) != null) {
                event.setCancelled(true);
            }
        } else if (src instanceof DoubleChest dc && dc.getLeftSide() instanceof Chest left) {
            if (ensureConvertedBlock(left) != null) {
                event.setCancelled(true);
            }
        } else if (src instanceof Barrel b) {
            if (ensureConvertedBlock(b) != null) {
                event.setCancelled(true);
            }
        } else if (src instanceof StorageMinecart cart) {
            if (ensureConvertedMinecart(cart) != null) {
                event.setCancelled(true);
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBlockBreak(BlockBreakEvent event) {
        if (!config.isInstancedLootEnabled()) {
            return;
        }
        BlockState state = event.getBlock().getState();
        if (!(state instanceof Chest) && !(state instanceof Barrel)) {
            return;
        }
        String key = ensureConvertedBlock(state);
        if (key == null) {
            return;
        }
        Player player = event.getPlayer();
        if (player.getGameMode() == GameMode.CREATIVE && player.isSneaking()) {
            cachedBlockContainers.remove(key);
            return;
        }
        event.setCancelled(true);
        player.sendMessage(BaseMenu.colorizeItemText("&e[個人戰利品] 此為個人化戰利品箱，請直接右鍵開啟領取屬於你的獎勵！"));
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onMinecartDestroy(VehicleDestroyEvent event) {
        if (!config.isInstancedLootEnabled()) {
            return;
        }
        if (!(event.getVehicle() instanceof StorageMinecart cart)) {
            return;
        }
        String key = ensureConvertedMinecart(cart);
        if (key == null) {
            return;
        }
        if (event.getAttacker() instanceof Player p) {
            if (p.getGameMode() == GameMode.CREATIVE && p.isSneaking()) {
                return;
            }
            p.sendMessage(BaseMenu.colorizeItemText("&e[個人戰利品] 此為個人化戰利品礦車，請直接右鍵開啟領取獎勵！"));
        }
        event.setCancelled(true);
    }

    @EventHandler
    public void onInventoryClose(InventoryCloseEvent event) {
        if (event.getInventory().getHolder() instanceof InstancedLootHolder holder) {
            repository.savePlayerLoot(holder.containerKey, holder.playerId, event.getInventory().getContents());
        }
    }

    // ==================== 轉換與虛擬個人背包 ====================

    private String ensureConvertedBlock(BlockState state) {
        if (!(state instanceof PersistentDataHolder pdh) || !(state instanceof Lootable lootable)) {
            return null;
        }
        String existingKey = pdh.getPersistentDataContainer().get(containerKeyPdc, PersistentDataType.STRING);
        if (existingKey != null && !existingKey.isBlank()) {
            cachedBlockContainers.putIfAbsent(existingKey, state.getLocation().add(0.5, 0.8, 0.5));
            return existingKey;
        }

        // 檢查另一半雙層箱是否已轉換
        if (state instanceof Chest chest && chest.getInventory().getHolder() instanceof DoubleChest dc) {
            if (dc.getLeftSide() instanceof Chest left && dc.getRightSide() instanceof Chest right) {
                String k1 = left.getPersistentDataContainer().get(containerKeyPdc, PersistentDataType.STRING);
                String k2 = right.getPersistentDataContainer().get(containerKeyPdc, PersistentDataType.STRING);
                if (k1 != null) return k1;
                if (k2 != null) return k2;
            }
        }

        LootTable lt = lootable.getLootTable();
        if (lt == null) {
            return null; // 自建箱，不介入
        }

        String key = resolveBlockKey(state);
        long baseSeed = lootable.getSeed() != 0L ? lootable.getSeed() : ThreadLocalRandom.current().nextLong();
        repository.saveContainer(new InstancedLootRepository.ContainerMeta(key, lt.getKey().toString(), baseSeed));

        // 寫入 PDC 並清空原 LootTable 與實體內容
        pdh.getPersistentDataContainer().set(containerKeyPdc, PersistentDataType.STRING, key);
        lootable.setLootTable(null);
        if (state instanceof Chest c) {
            c.getBlockInventory().clear();
        } else if (state instanceof Barrel b) {
            b.getInventory().clear();
        }
        state.update(true, false);
        cachedBlockContainers.put(key, state.getLocation().add(0.5, 0.8, 0.5));
        return key;
    }

    private String ensureConvertedMinecart(StorageMinecart cart) {
        String existingKey = cart.getPersistentDataContainer().get(containerKeyPdc, PersistentDataType.STRING);
        if (existingKey != null && !existingKey.isBlank()) {
            return existingKey;
        }
        LootTable lt = cart.getLootTable();
        if (lt == null) {
            return null;
        }
        String containerUuid = cart.getPersistentDataContainer().get(minecartUuidPdc, PersistentDataType.STRING);
        if (containerUuid == null || containerUuid.isBlank()) {
            containerUuid = cart.getUniqueId().toString();
            cart.getPersistentDataContainer().set(minecartUuidPdc, PersistentDataType.STRING, containerUuid);
        }
        String key = canonicalMinecartKey(containerUuid);
        long baseSeed = cart.getSeed() != 0L ? cart.getSeed() : ThreadLocalRandom.current().nextLong();
        repository.saveContainer(new InstancedLootRepository.ContainerMeta(key, lt.getKey().toString(), baseSeed));

        cart.getPersistentDataContainer().set(containerKeyPdc, PersistentDataType.STRING, key);
        cart.setLootTable(null);
        cart.getInventory().clear();
        return key;
    }

    private String resolveBlockKey(BlockState state) {
        UUID worldId = state.getWorld().getUID();
        if (state instanceof Chest chest && chest.getInventory().getHolder() instanceof DoubleChest dc
                && dc.getLeftSide() instanceof Chest left && dc.getRightSide() instanceof Chest right) {
            return canonicalDoubleChestKey(
                    worldId,
                    left.getX(), left.getY(), left.getZ(),
                    right.getX(), right.getY(), right.getZ()
            );
        }
        return canonicalBlockKey(worldId, state.getX(), state.getY(), state.getZ());
    }

    private void openPersonalInventory(Player player, String containerKey, Location loc, int size) {
        InstancedLootHolder holder = new InstancedLootHolder(containerKey, player.getUniqueId());
        Inventory inv = Bukkit.createInventory(holder, size, BaseMenu.colorizeTitle("&6&l✦ 個人戰利品箱"));
        holder.setInventory(inv);

        ItemStack[] saved = repository.loadPlayerLoot(containerKey, player.getUniqueId());
        if (saved != null) {
            for (int i = 0; i < Math.min(size, saved.length); i++) {
                inv.setItem(i, saved[i]);
            }
        } else {
            InstancedLootRepository.ContainerMeta meta = repository.getContainer(containerKey);
            populateFreshPersonalLoot(inv, player, loc, meta);
            repository.savePlayerLoot(containerKey, player.getUniqueId(), inv.getContents());
        }

        player.playSound(loc, Sound.BLOCK_CHEST_OPEN, 0.7f, 1.05f);
        player.openInventory(inv);
    }

    private void populateFreshPersonalLoot(
            Inventory inv,
            Player player,
            Location loc,
            InstancedLootRepository.ContainerMeta meta
    ) {
        long seed = (meta != null ? meta.baseSeed() : 0L) ^ player.getUniqueId().getMostSignificantBits();
        Random rng = new Random(seed);

        if (meta != null && meta.lootTableKey() != null) {
            NamespacedKey key = NamespacedKey.fromString(meta.lootTableKey());
            LootTable table = key != null ? Bukkit.getLootTable(key) : null;
            if (table != null) {
                LootContext ctx = new LootContext.Builder(loc).killer(player).build();
                Collection<ItemStack> generated = table.populateLoot(rng, ctx);
                List<Integer> slots = new ArrayList<>();
                for (int i = 0; i < inv.getSize(); i++) {
                    slots.add(i);
                }
                java.util.Collections.shuffle(slots, rng);
                int idx = 0;
                for (ItemStack item : generated) {
                    if (item == null || item.getType().isAir() || idx >= slots.size()) {
                        continue;
                    }
                    inv.setItem(slots.get(idx++), item);
                }
            }
        }

        // 注入 RC3 詞綴裝備與寶石
        AffixManager affixMgr = plugin.getAffixManager();
        if (affixMgr != null && affixMgr.getConfig().isEnabled()) {
            int worldTier = plugin.getEliteManager() != null
                    ? plugin.getEliteManager().resolveWorldTier(loc.getWorld())
                    : 0;
            // 對箱中隨機原版裝備附加詞綴
            if (rng.nextDouble() < config.getInstancedLootAffixChance()) {
                for (int i = 0; i < inv.getSize(); i++) {
                    ItemStack stack = inv.getItem(i);
                    if (stack != null && !stack.getType().isAir() && !affixMgr.getCodec().hasAffix(stack)) {
                        EquipCategory cat = EquipCategory.classify(stack, affixMgr.getConfig().getSlimefunWhitelist());
                        if (cat != null) {
                            AffixData data = AffixItemCodec.rollDeterministic(
                                    rng.nextLong(), cat, stack.getType(), affixMgr.getConfig(), 1.2, worldTier
                            );
                            affixMgr.getCodec().write(stack, data);
                            affixMgr.getAttributeManager().syncAttributes(stack);
                            inv.setItem(i, stack);
                            break;
                        }
                    }
                }
            }
            // 額外放入 1 顆寶石
            if (rng.nextDouble() < config.getInstancedLootGemChance()) {
                GemType[] types = GemType.values();
                GemType chosenType = types[rng.nextInt(types.length)];
                GemPurity purity = rng.nextDouble() < 0.25 ? GemPurity.NORMAL
                        : (rng.nextDouble() < 0.55 ? GemPurity.FLAWED : GemPurity.CRACKED);
                inv.addItem(affixMgr.getGemCodec().createGem(chosenType, purity, 1));
            }
            // 小機率產出 1 件探索寶物（不可合成）
            if (rng.nextDouble() < 0.12) {
                var relics = com.kubryan.sfutilitybridge.accessory.AccessoryType.explorationRelics();
                var chosen = relics.get(rng.nextInt(relics.size()));
                var sfItem = io.github.thebusybiscuit.slimefun4.api.items.SlimefunItem.getById(chosen.getSlimefunId());
                if (sfItem != null) {
                    inv.addItem(sfItem.getItem().clone());
                }
            }
        }
    }

    private void tickParticleHints() {
        if (!config.isInstancedLootEnabled() || cachedBlockContainers.isEmpty()) {
            return;
        }
        double rangeSq = config.getInstancedLootParticleRange() * config.getInstancedLootParticleRange();
        for (Map.Entry<String, Location> entry : cachedBlockContainers.entrySet()) {
            Location loc = entry.getValue();
            if (loc.getWorld() == null || !loc.getWorld().isChunkLoaded(loc.getBlockX() >> 4, loc.getBlockZ() >> 4)) {
                continue;
            }
            for (Player player : loc.getWorld().getPlayers()) {
                if (player.getLocation().distanceSquared(loc) <= rangeSq
                        && !repository.hasPlayerOpened(entry.getKey(), player.getUniqueId())) {
                    player.spawnParticle(Particle.HAPPY_VILLAGER, loc, 2, 0.25, 0.2, 0.25, 0.01);
                }
            }
        }
    }

    private static final class InstancedLootHolder implements InventoryHolder {
        private final String containerKey;
        private final UUID playerId;
        private Inventory inventory;

        InstancedLootHolder(String containerKey, UUID playerId) {
            this.containerKey = containerKey;
            this.playerId = playerId;
        }

        void setInventory(Inventory inventory) {
            this.inventory = inventory;
        }

        @Override
        public @NotNull Inventory getInventory() {
            return inventory;
        }
    }
}
