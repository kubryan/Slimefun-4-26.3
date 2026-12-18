package com.kubryan.sfutilitybridge.apotheosis;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import com.kubryan.sfutilitybridge.land.Claim;
import com.kubryan.sfutilitybridge.land.ClaimManager;
import com.kubryan.sfutilitybridge.land.LandFlag;
import io.github.thebusybiscuit.slimefun4.api.items.SlimefunItem;
import net.kyori.adventure.text.Component;
import org.bukkit.Chunk;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.Tag;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.block.CreatureSpawner;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.SpawnerSpawnEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.world.EntitiesLoadEvent;
import org.bukkit.event.world.EntitiesUnloadEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 刷怪籠改造服務（Phase A-1）：
 * <ul>
 *     <li>絲綢之觸挖起保留怪物類型與改造參數（排除 Slimefun 封閉之鎬 {@code PICKAXE_OF_CONTAINMENT}）；一般非絲綢工具挖改造籠走原版破壞並提示改造遺失。</li>
 *     <li>僅限領地內放置；每區塊改造籠 ≤ 2、每領地 ≤ 8。</li>
 *     <li>蹲下＋右鍵以指定物品改造（糖／時鐘／發酵蜘蛛眼／羊毛／比較器／鐵欄杆／命名牌／白名單刷怪蛋）。</li>
 *     <li>命名牌改造只設 {@code setRemoveWhenFarAway(false)} 不給 CustomName，單籠存活上限 16，於區塊實體載入／卸載同步計數。</li>
 *     <li>改造籠生成怪寫入 {@code sfu_modded_spawner_mob} 標記，絕不轉為菁英怪。</li>
 * </ul>
 */
public final class SpawnerModService implements Listener {

    private static final String SF_PICKAXE_OF_CONTAINMENT = "PICKAXE_OF_CONTAINMENT";

    private final SFUtilityBridge plugin;
    private final ApotheosisConfig config;

    private final NamespacedKey modDataKey;
    private final NamespacedKey moddedMobFlagKey;
    private final NamespacedKey persistentOwnerKey;

    /** spawnerId -> 目前已載入的命名牌不消失生物 UUID 集合（單籠上限 16） */
    private final Map<String, Set<UUID>> persistentMobTracker = new ConcurrentHashMap<>();

    public SpawnerModService(SFUtilityBridge plugin, ApotheosisConfig config) {
        this.plugin = plugin;
        this.config = config;
        this.modDataKey = new NamespacedKey(plugin, "sfu_spawner_mod");
        this.moddedMobFlagKey = new NamespacedKey(plugin, "sfu_modded_spawner_mob");
        this.persistentOwnerKey = new NamespacedKey(plugin, "sfu_spawner_persistent_owner");
    }

    public void shutdown() {
        persistentMobTracker.clear();
    }

    public boolean isModdedSpawnerMob(Entity entity) {
        return entity != null && entity.getPersistentDataContainer().has(moddedMobFlagKey, PersistentDataType.BYTE);
    }

    private SpawnerModData readBlockData(CreatureSpawner spawner) {
        String raw = spawner.getPersistentDataContainer().get(modDataKey, PersistentDataType.STRING);
        if (raw == null || raw.isBlank()) {
            return null;
        }
        return SpawnerModData.deserialize(raw, config.getSpawnerMaxNearbyEntities());
    }

    private void writeBlockData(CreatureSpawner spawner, SpawnerModData data) {
        spawner.getPersistentDataContainer().set(modDataKey, PersistentDataType.STRING, data.serialize());
        spawner.setSpawnedType(data.entityType());
        spawner.setMinSpawnDelay(data.minDelay());
        spawner.setMaxSpawnDelay(data.maxDelay());
        spawner.setSpawnCount(data.spawnCount());
        spawner.setSpawnRange(data.spawnRange());
        spawner.setMaxNearbyEntities(Math.min(data.maxNearbyEntities(), config.getSpawnerMaxNearbyEntities()));
        spawner.update(true, false);
    }

    private ItemStack createSpawnerItem(SpawnerModData data) {
        ItemStack stack = new ItemStack(Material.SPAWNER, 1);
        ItemMeta meta = stack.getItemMeta();
        if (meta == null) {
            return stack;
        }
        String mobName = data.entityType().name().toLowerCase(Locale.ROOT).replace('_', ' ');
        meta.displayName(BaseMenu.colorizeItemText("&d&l改造刷怪籠 &7(" + mobName + ")"));
        List<Component> lore = new ArrayList<>();
        lore.add(BaseMenu.colorizeItemText("&7怪物類型：&f" + mobName));
        lore.add(BaseMenu.colorizeItemText("&7延遲：&f" + data.minDelay() + "~" + data.maxDelay() + " ticks"
                + " &8| &7單次數量：&f" + data.spawnCount() + " &8| &7範圍：&f" + data.spawnRange()));
        List<String> flags = new ArrayList<>();
        if (data.silent()) flags.add("&b靜音");
        if (data.redstoneControlled()) flags.add("&c紅石控制");
        if (data.noDespawn()) flags.add("&e不自然消失(上限" + config.getSpawnerPersistentCap() + ")");
        if (!flags.isEmpty()) {
            lore.add(BaseMenu.colorizeItemText("&7特性：" + String.join(" &8/ ", flags)));
        }
        lore.add(BaseMenu.colorizeItemText("&8▸ 僅可放置於領地內；蹲下＋右鍵可用物品改造"));
        meta.lore(lore);
        meta.getPersistentDataContainer().set(modDataKey, PersistentDataType.STRING, data.serialize());
        stack.setItemMeta(meta);
        return stack;
    }

    private SpawnerModData readItemData(ItemStack item) {
        if (item == null || item.getType() != Material.SPAWNER || !item.hasItemMeta()) {
            return null;
        }
        String raw = item.getItemMeta().getPersistentDataContainer().get(modDataKey, PersistentDataType.STRING);
        return SpawnerModData.deserialize(raw, config.getSpawnerMaxNearbyEntities());
    }

    // ==================== 挖起與放置 ====================

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBlockBreak(BlockBreakEvent event) {
        if (!config.isSpawnerModdingEnabled()) {
            return;
        }
        Block block = event.getBlock();
        if (block.getType() != Material.SPAWNER) {
            return;
        }
        Player player = event.getPlayer();
        if (player.getGameMode() == GameMode.CREATIVE) {
            return;
        }

        ItemStack tool = player.getInventory().getItemInMainHand();
        // 不介入 Slimefun 封閉之鎬（PICKAXE_OF_CONTAINMENT）的損壞刷怪籠流程
        if (isPickaxeOfContainment(tool)) {
            return;
        }

        BlockState state = block.getState();
        if (!(state instanceof CreatureSpawner spawner)) {
            return;
        }
        SpawnerModData existing = readBlockData(spawner);

        boolean hasSilkTouch = tool.getEnchantmentLevel(Enchantment.SILK_TOUCH) > 0;
        if (!hasSilkTouch) {
            // 一般非絲綢工具挖改造籠走原版行為（直接破壞、不掉籠子、改造遺失並提示）
            if (existing != null && existing.isModified()) {
                player.sendMessage(BaseMenu.colorizeItemText("&e[刷怪籠] 未使用絲綢之觸挖掘，刷怪籠與其改造參數已直接破壞遺失。"));
            }
            return;
        }

        SpawnerModData toSave = (existing != null)
                ? existing
                : SpawnerModData.createDefault(spawner.getSpawnedType(), config.getSpawnerMaxNearbyEntities());
        event.setDropItems(false);
        event.setExpToDrop(0);
        block.getWorld().dropItemNaturally(block.getLocation().add(0.5, 0.5, 0.5), createSpawnerItem(toSave));
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBlockPlace(BlockPlaceEvent event) {
        if (!config.isSpawnerModdingEnabled()) {
            return;
        }
        if (event.getBlockPlaced().getType() != Material.SPAWNER) {
            return;
        }
        SpawnerModData itemData = readItemData(event.getItemInHand());
        if (itemData == null) {
            return;
        }
        Player player = event.getPlayer();
        Block placed = event.getBlockPlaced();

        // 限制：必須位於領地內才可放置
        ClaimManager cm = plugin.getClaimManager();
        Claim claim = null;
        if (cm != null && cm.settings().isEnabled()) {
            claim = cm.getClaimAt(placed.getLocation());
            if (claim == null) {
                event.setCancelled(true);
                player.sendMessage(BaseMenu.colorizeItemText("&c[刷怪籠] 改造／絲綢刷怪籠僅可放置於領地內！"));
                return;
            }
            if (!cm.flagResolver().isAllowed(player, claim, LandFlag.PLACE)) {
                event.setCancelled(true);
                return;
            }
        }

        // 每區塊改造籠上限檢查
        int inChunk = countModdedSpawnersInChunk(placed.getChunk(), placed);
        if (inChunk >= config.getSpawnerMaxPerChunk()) {
            event.setCancelled(true);
            player.sendMessage(BaseMenu.colorizeItemText(
                    "&c[刷怪籠] 此區塊已達改造刷怪籠上限（每區塊最多 " + config.getSpawnerMaxPerChunk() + " 個）。"
            ));
            return;
        }

        // 每領地改造籠上限檢查
        if (claim != null) {
            int inClaim = countModdedSpawnersInClaim(claim, placed);
            if (inClaim >= config.getSpawnerMaxPerLand()) {
                event.setCancelled(true);
                player.sendMessage(BaseMenu.colorizeItemText(
                        "&c[刷怪籠] 此領地已達改造刷怪籠上限（每領地最多 " + config.getSpawnerMaxPerLand() + " 個）。"
                ));
                return;
            }
        }

        // 延後 1 tick 寫入方塊狀態確保 BlockState 就緒
        plugin.getServer().getScheduler().runTask(plugin, () -> {
            if (placed.getType() == Material.SPAWNER && placed.getState() instanceof CreatureSpawner spawner) {
                writeBlockData(spawner, itemData);
            }
        });
    }

    // ==================== 蹲下＋右鍵改造 ====================

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onSpawnerInteract(PlayerInteractEvent event) {
        if (!config.isSpawnerModdingEnabled()) {
            return;
        }
        if (event.getAction() != Action.RIGHT_CLICK_BLOCK || event.getHand() != EquipmentSlot.HAND) {
            return;
        }
        Block block = event.getClickedBlock();
        if (block == null || block.getType() != Material.SPAWNER) {
            return;
        }
        Player player = event.getPlayer();
        if (!player.isSneaking()) {
            return;
        }

        // 領地權限檢查
        ClaimManager cm = plugin.getClaimManager();
        if (cm != null && cm.settings().isEnabled()) {
            Claim claim = cm.getClaimAt(block.getLocation());
            if (claim != null && !cm.flagResolver().isAllowed(player, claim, LandFlag.PLACE)) {
                return;
            }
        }

        ItemStack hand = player.getInventory().getItemInMainHand();
        if (hand.getType().isAir()) {
            // 蹲下空手右鍵查看改造資訊
            if (block.getState() instanceof CreatureSpawner spawner) {
                SpawnerModData data = readBlockData(spawner);
                if (data == null) {
                    data = SpawnerModData.createDefault(spawner.getSpawnedType(), config.getSpawnerMaxNearbyEntities());
                }
                player.sendMessage(BaseMenu.colorizeItemText(
                        "&d[刷怪籠] &f" + data.entityType().name()
                                + " &7| 延遲 &e" + data.minDelay() + "~" + data.maxDelay()
                                + " &7| 數量 &e" + data.spawnCount()
                                + " &7| 範圍 &e" + data.spawnRange()
                                + (data.silent() ? " &b[靜音]" : "")
                                + (data.redstoneControlled() ? " &c[紅石]" : "")
                                + (data.noDespawn() ? " &e[不消失]" : "")
                ));
                event.setCancelled(true);
            }
            return;
        }

        if (!(block.getState() instanceof CreatureSpawner spawner)) {
            return;
        }
        SpawnerModData current = readBlockData(spawner);
        if (current == null) {
            current = SpawnerModData.createDefault(spawner.getSpawnedType(), config.getSpawnerMaxNearbyEntities());
        }

        Material mat = hand.getType();
        SpawnerModData updated = null;
        String successMsg = null;

        if (mat == Material.SUGAR) {
            updated = current.applySpeedUp(config);
            if (updated == null) {
                player.sendMessage(BaseMenu.colorizeItemText("&c[刷怪籠] 加速改造已達上限（" + config.getSpawnerMaxSpeedUp() + " 次）。"));
                event.setCancelled(true);
                return;
            }
            successMsg = "&a[刷怪籠] 加速成功！目前延遲：" + updated.minDelay() + "~" + updated.maxDelay() + " ticks";
        } else if (mat == Material.CLOCK) {
            updated = current.applySlowDown(config);
            if (updated == null) {
                player.sendMessage(BaseMenu.colorizeItemText("&c[刷怪籠] 降速改造已達上限（" + config.getSpawnerMaxSlowDown() + " 次）。"));
                event.setCancelled(true);
                return;
            }
            successMsg = "&a[刷怪籠] 降速成功！目前延遲：" + updated.minDelay() + "~" + updated.maxDelay() + " ticks";
        } else if (mat == Material.FERMENTED_SPIDER_EYE) {
            updated = current.applyCountUp(config);
            if (updated == null) {
                player.sendMessage(BaseMenu.colorizeItemText("&c[刷怪籠] 增量改造已達上限（" + config.getSpawnerMaxCountUp() + " 次）。"));
                event.setCancelled(true);
                return;
            }
            successMsg = "&a[刷怪籠] 單次生成量提升至 " + updated.spawnCount() + "！";
        } else if (Tag.WOOL.isTagged(mat)) {
            if (current.silent()) {
                player.sendMessage(BaseMenu.colorizeItemText("&e[刷怪籠] 此刷怪籠已套用靜音改造。"));
                event.setCancelled(true);
                return;
            }
            updated = current.withSilent(true);
            successMsg = "&b[刷怪籠] 已啟用靜音模式！";
        } else if (mat == Material.COMPARATOR) {
            if (current.redstoneControlled()) {
                player.sendMessage(BaseMenu.colorizeItemText("&e[刷怪籠] 此刷怪籠已套用紅石控制。"));
                event.setCancelled(true);
                return;
            }
            updated = current.withRedstoneControlled(true);
            successMsg = "&c[刷怪籠] 已啟用紅石控制（通電時才生成）！";
        } else if (mat == Material.IRON_BARS) {
            updated = current.applyRangeUp(config);
            if (updated == null) {
                player.sendMessage(BaseMenu.colorizeItemText("&c[刷怪籠] 生成範圍已達上限（" + config.getSpawnerMaxRangeUp() + " 次）。"));
                event.setCancelled(true);
                return;
            }
            successMsg = "&a[刷怪籠] 生成範圍擴大至 " + updated.spawnRange() + " 格！";
        } else if (mat == Material.NAME_TAG) {
            if (current.noDespawn()) {
                player.sendMessage(BaseMenu.colorizeItemText("&e[刷怪籠] 此刷怪籠已套用「不自然消失」改造。"));
                event.setCancelled(true);
                return;
            }
            updated = current.withNoDespawn(true);
            successMsg = "&e[刷怪籠] 已啟用不自然消失（單籠上限 " + config.getSpawnerPersistentCap() + " 隻，ClearLag 仍可掃描）！";
        } else if (mat.name().endsWith("_SPAWN_EGG")) {
            EntityType eggType = parseSpawnEggEntityType(mat);
            if (eggType == null || !config.getSpawnerEggWhitelist().contains(eggType)) {
                player.sendMessage(BaseMenu.colorizeItemText("&c[刷怪籠] 此刷怪蛋不在允許白名單內，無法更換。"));
                event.setCancelled(true);
                return;
            }
            updated = current.withEntityType(eggType);
            successMsg = "&a[刷怪籠] 已將刷怪類型更換為 &f" + eggType.name() + "&a！";
        }

        if (updated == null) {
            return;
        }

        event.setCancelled(true);
        writeBlockData(spawner, updated);
        if (player.getGameMode() != GameMode.CREATIVE) {
            if (hand.getAmount() <= 1) {
                player.getInventory().setItemInMainHand(null);
            } else {
                hand.setAmount(hand.getAmount() - 1);
            }
        }
        player.playSound(block.getLocation(), Sound.BLOCK_ANVIL_USE, 0.65f, 1.35f);
        player.sendMessage(BaseMenu.colorizeItemText(successMsg));
    }

    // ==================== 生成控制與命名牌上限 ====================

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onSpawnerSpawn(SpawnerSpawnEvent event) {
        if (!config.isSpawnerModdingEnabled()) {
            return;
        }
        CreatureSpawner spawner = event.getSpawner();
        if (spawner == null) {
            return;
        }
        SpawnerModData data = readBlockData(spawner);
        if (data == null) {
            return;
        }

        // 紅石控制：通電才允許生成
        if (data.redstoneControlled() && !spawner.getBlock().isBlockIndirectlyPowered()) {
            event.setCancelled(true);
            return;
        }

        Entity spawned = event.getEntity();
        spawned.getPersistentDataContainer().set(moddedMobFlagKey, PersistentDataType.BYTE, (byte) 1);

        if (data.silent()) {
            spawned.setSilent(true);
        }

        if (data.noDespawn() && spawned instanceof LivingEntity living) {
            Set<UUID> tracked = persistentMobTracker.computeIfAbsent(data.spawnerId(), k -> ConcurrentHashMap.newKeySet());
            if (tracked.size() < config.getSpawnerPersistentCap()) {
                // 只設 setRemoveWhenFarAway(false)，不給 CustomName（ClearLag 仍可掃描）
                living.setRemoveWhenFarAway(false);
                living.getPersistentDataContainer().set(persistentOwnerKey, PersistentDataType.STRING, data.spawnerId());
                tracked.add(living.getUniqueId());
            }
        }
    }

    @EventHandler
    public void onEntitiesLoad(EntitiesLoadEvent event) {
        for (Entity e : event.getEntities()) {
            String owner = e.getPersistentDataContainer().get(persistentOwnerKey, PersistentDataType.STRING);
            if (owner != null && !owner.isBlank()) {
                persistentMobTracker.computeIfAbsent(owner, k -> ConcurrentHashMap.newKeySet()).add(e.getUniqueId());
            }
        }
    }

    @EventHandler
    public void onEntitiesUnload(EntitiesUnloadEvent event) {
        for (Entity e : event.getEntities()) {
            String owner = e.getPersistentDataContainer().get(persistentOwnerKey, PersistentDataType.STRING);
            if (owner != null && !owner.isBlank()) {
                Set<UUID> set = persistentMobTracker.get(owner);
                if (set != null) {
                    set.remove(e.getUniqueId());
                }
            }
        }
    }

    @EventHandler
    public void onEntityDeath(EntityDeathEvent event) {
        LivingEntity e = event.getEntity();
        String owner = e.getPersistentDataContainer().get(persistentOwnerKey, PersistentDataType.STRING);
        if (owner != null && !owner.isBlank()) {
            Set<UUID> set = persistentMobTracker.get(owner);
            if (set != null) {
                set.remove(e.getUniqueId());
            }
        }
    }

    private int countModdedSpawnersInChunk(Chunk chunk, Block exclude) {
        int count = 0;
        for (BlockState state : chunk.getTileEntities()) {
            if (state instanceof CreatureSpawner cs && !state.getBlock().equals(exclude)) {
                if (readBlockData(cs) != null) {
                    count++;
                }
            }
        }
        return count;
    }

    private int countModdedSpawnersInClaim(Claim claim, Block exclude) {
        int count = 0;
        org.bukkit.World world = exclude.getWorld();
        int minCx = Math.floorDiv(claim.minX(), 16);
        int maxCx = Math.floorDiv(claim.maxX(), 16);
        int minCz = Math.floorDiv(claim.minZ(), 16);
        int maxCz = Math.floorDiv(claim.maxZ(), 16);
        for (int cx = minCx; cx <= maxCx; cx++) {
            for (int cz = minCz; cz <= maxCz; cz++) {
                if (!world.isChunkLoaded(cx, cz)) {
                    continue;
                }
                for (BlockState state : world.getChunkAt(cx, cz).getTileEntities()) {
                    if (state instanceof CreatureSpawner cs && !state.getBlock().equals(exclude)) {
                        if (claim.contains(world.getName(), state.getX(), state.getZ()) && readBlockData(cs) != null) {
                            count++;
                        }
                    }
                }
            }
        }
        return count;
    }

    private static boolean isPickaxeOfContainment(ItemStack tool) {
        if (tool == null || tool.getType().isAir()) {
            return false;
        }
        try {
            SlimefunItem sf = SlimefunItem.getByItem(tool);
            return sf != null && SF_PICKAXE_OF_CONTAINMENT.equalsIgnoreCase(sf.getId());
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static EntityType parseSpawnEggEntityType(Material egg) {
        String name = egg.name();
        if (!name.endsWith("_SPAWN_EGG")) {
            return null;
        }
        String entityName = name.substring(0, name.length() - "_SPAWN_EGG".length());
        try {
            return EntityType.valueOf(entityName);
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }
}
