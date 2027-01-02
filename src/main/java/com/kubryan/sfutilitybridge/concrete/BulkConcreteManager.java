package com.kubryan.sfutilitybridge.concrete;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.land.Claim;
import com.kubryan.sfutilitybridge.land.ClaimManager;
import com.kubryan.sfutilitybridge.land.LandFlag;
import com.kubryan.sfutilitybridge.module.BridgeModule;
import com.kubryan.sfutilitybridge.preferences.PlayerPreferencesManager;
import io.github.thebusybiscuit.slimefun4.api.items.SlimefunItem;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.SoundCategory;
import org.bukkit.block.Block;
import org.bukkit.block.data.Levelled;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.ItemMergeEvent;
import org.bukkit.event.entity.ItemSpawnEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.scheduler.BukkitTask;
import org.jetbrains.annotations.Nullable;

import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 混凝土粉末「裝滿水煉藥鍋整組硬化」（Bulk Concrete）管理器：
 * <ul>
 *     <li>僅保留「丟入裝滿水之煉藥鍋（{@code WATER_CAULDRON} 滿水位）」觸發硬化，不攔截玩家右鍵煉藥鍋操作。</li>
 *     <li>同時支援玩家丟棄與漏斗／投擲器投入，經輕量延遲確認掉落物位於滿水煉藥鍋內即原地整組轉化為對應色混凝土。</li>
 *     <li>嚴格排除 Slimefun 物品與自訂 Meta 物品；透過近期掉落追蹤表批次掃描，絕不每 tick 全世界掃描實體。</li>
 *     <li>預設不消耗水位（領地內免權限即可洗混凝土）；若啟用 {@code consume-water-level} 則驗證領地 {@link LandFlag#USE} 權限。</li>
 * </ul>
 */
public final class BulkConcreteManager implements BridgeModule, Listener {

    private static final long FX_COOLDOWN_MS = 250L;
    private static final int TRACK_TTL_TICKS = 200;

    private record TrackedDrop(
            UUID itemId,
            @Nullable UUID dropperUuid,
            int eligibleAtTick,
            int expiresAtTick
    ) {
    }

    private record CauldronBlockKey(String world, int x, int y, int z) {
        static CauldronBlockKey of(Block block) {
            return new CauldronBlockKey(block.getWorld().getName(), block.getX(), block.getY(), block.getZ());
        }
    }

    private final SFUtilityBridge plugin;
    private final NamespacedKey playerToggleKey;
    private final Map<UUID, TrackedDrop> trackedDrops = new ConcurrentHashMap<>();
    private final Map<UUID, Integer> optOutItemExpiry = new ConcurrentHashMap<>();
    private final Map<CauldronBlockKey, Long> fxCooldowns = new ConcurrentHashMap<>();

    private volatile boolean enabled = true;
    private volatile int dropConvertDelayTicks = BulkConcreteLogic.DEFAULT_DROP_CONVERT_DELAY_TICKS;
    private volatile boolean consumeWaterLevel = false;
    private volatile boolean slimefunPresent = false;
    private BukkitTask scanTask;

    public BulkConcreteManager(SFUtilityBridge plugin) {
        this.plugin = plugin;
        this.playerToggleKey = new NamespacedKey(plugin, "sfu_bulk_concrete");
        reload();
    }

    @Override
    public String id() {
        return "bulk-concrete";
    }

    @Override
    public String displayName() {
        return "煉藥鍋混凝土硬化";
    }

    public boolean isFeatureEnabled() {
        return enabled;
    }

    public void start() {
        stopTask();
        this.slimefunPresent = Bukkit.getPluginManager().isPluginEnabled("Slimefun");
        if (!enabled) {
            return;
        }
        this.scanTask = Bukkit.getScheduler().runTaskTimer(plugin, this::processTrackedDrops, 5L, 5L);
    }

    @Override
    public void reload() {
        var cfg = plugin.getConfig();
        this.enabled = cfg.getBoolean("bulk-concrete.enabled", true);
        this.dropConvertDelayTicks = BulkConcreteLogic.clampConvertDelayTicks(
                cfg.getInt("bulk-concrete.drop-convert-delay-ticks", BulkConcreteLogic.DEFAULT_DROP_CONVERT_DELAY_TICKS));
        this.consumeWaterLevel = cfg.getBoolean("bulk-concrete.consume-water-level", false);
        this.slimefunPresent = Bukkit.getPluginManager().isPluginEnabled("Slimefun");
        if (!enabled) {
            stopTask();
            trackedDrops.clear();
            optOutItemExpiry.clear();
        } else if (scanTask == null) {
            start();
        }
    }

    public void shutdown() {
        stopTask();
        trackedDrops.clear();
        optOutItemExpiry.clear();
        fxCooldowns.clear();
    }

    private void stopTask() {
        if (scanTask != null) {
            scanTask.cancel();
            scanTask = null;
        }
    }

    public boolean isEnabledFor(@Nullable Player player) {
        if (!enabled || player == null) {
            return false;
        }
        Byte val = player.getPersistentDataContainer().get(playerToggleKey, PersistentDataType.BYTE);
        return val == null || val == (byte) 1;
    }

    public boolean toggle(@Nullable Player player) {
        if (player == null) {
            return false;
        }
        boolean next = !isEnabledFor(player);
        player.getPersistentDataContainer().set(playerToggleKey, PersistentDataType.BYTE, next ? (byte) 1 : (byte) 0);
        PlayerPreferencesManager.notifyIfReady(plugin, player);
        return next;
    }

    // ==================== 掉落追蹤事件 ====================

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlayerDropItem(PlayerDropItemEvent event) {
        if (!enabled) {
            return;
        }
        Item item = event.getItemDrop();
        ItemStack stack = item.getItemStack();
        if (!BulkConcreteLogic.isConcretePowderMaterialName(stack.getType().name())) {
            return;
        }
        Player player = event.getPlayer();
        UUID itemId = item.getUniqueId();
        int nowTick = Bukkit.getCurrentTick();

        if (!isEnabledFor(player) || player.getGameMode() == GameMode.SPECTATOR || isSoulProjecting(player)) {
            trackedDrops.remove(itemId);
            optOutItemExpiry.put(itemId, nowTick + 20);
            return;
        }
        if (!isEligibleStack(stack, true)) {
            return;
        }
        trackedDrops.put(itemId, new TrackedDrop(
                itemId,
                player.getUniqueId(),
                nowTick + dropConvertDelayTicks,
                nowTick + Math.max(TRACK_TTL_TICKS, dropConvertDelayTicks + 120)
        ));
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onItemSpawn(ItemSpawnEvent event) {
        if (!enabled) {
            return;
        }
        Item item = event.getEntity();
        UUID itemId = item.getUniqueId();
        if (optOutItemExpiry.containsKey(itemId)) {
            return;
        }
        ItemStack stack = item.getItemStack();
        if (!BulkConcreteLogic.isConcretePowderMaterialName(stack.getType().name())) {
            return;
        }
        UUID throwerUuid = item.getThrower();
        if (throwerUuid != null) {
            Player thrower = Bukkit.getPlayer(throwerUuid);
            if (thrower != null && (!isEnabledFor(thrower)
                    || thrower.getGameMode() == GameMode.SPECTATOR
                    || isSoulProjecting(thrower))) {
                return;
            }
        }
        if (!isEligibleStack(stack, true)) {
            return;
        }
        int nowTick = Bukkit.getCurrentTick();
        trackedDrops.putIfAbsent(itemId, new TrackedDrop(
                itemId,
                throwerUuid,
                nowTick + dropConvertDelayTicks,
                nowTick + Math.max(TRACK_TTL_TICKS, dropConvertDelayTicks + 120)
        ));
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onItemMerge(ItemMergeEvent event) {
        if (!enabled) {
            return;
        }
        Item source = event.getEntity();
        Item target = event.getTarget();
        TrackedDrop sourceTrack = trackedDrops.remove(source.getUniqueId());
        if (sourceTrack == null) {
            return;
        }
        ItemStack targetStack = target.getItemStack();
        if (!isEligibleStack(targetStack, true)) {
            return;
        }
        int nowTick = Bukkit.getCurrentTick();
        trackedDrops.putIfAbsent(target.getUniqueId(), new TrackedDrop(
                target.getUniqueId(),
                sourceTrack.dropperUuid(),
                nowTick + dropConvertDelayTicks,
                nowTick + Math.max(TRACK_TTL_TICKS, dropConvertDelayTicks + 120)
        ));
    }

    // ==================== 輕量批次掃描與原地轉化 ====================

    private void processTrackedDrops() {
        int nowTick = Bukkit.getCurrentTick();

        if (!optOutItemExpiry.isEmpty()) {
            optOutItemExpiry.entrySet().removeIf(e -> nowTick > e.getValue());
        }
        if (trackedDrops.isEmpty()) {
            return;
        }

        Iterator<Map.Entry<UUID, TrackedDrop>> it = trackedDrops.entrySet().iterator();
        while (it.hasNext()) {
            TrackedDrop drop = it.next().getValue();
            Entity entity = Bukkit.getEntity(drop.itemId());
            if (!(entity instanceof Item item) || !item.isValid() || item.isDead()) {
                it.remove();
                continue;
            }
            if (nowTick > drop.expiresAtTick()) {
                it.remove();
                continue;
            }
            if (nowTick < drop.eligibleAtTick()) {
                continue;
            }

            ItemStack stack = item.getItemStack();
            if (!isEligibleStack(stack, true)) {
                it.remove();
                continue;
            }

            Block cauldronBlock = findFullWaterCauldronAt(item.getLocation());
            if (cauldronBlock == null) {
                continue;
            }

            // 若設定為消耗水位，須驗證領地 USE 權限；不消耗水位時不改動領地方塊故直接放行
            if (consumeWaterLevel && !canConsumeCauldronInClaim(drop.dropperUuid(), cauldronBlock.getLocation())) {
                it.remove();
                continue;
            }

            String concreteName = BulkConcreteLogic.resolveConcreteMaterialName(stack.getType().name());
            Material concreteMat = concreteName != null ? Material.matchMaterial(concreteName) : null;
            if (concreteMat == null) {
                it.remove();
                continue;
            }

            // 原地整組替換 ItemStack（保留原本數量與座標，絕不吞物或重複生成）
            item.setItemStack(new ItemStack(concreteMat, stack.getAmount()));
            if (consumeWaterLevel) {
                consumeCauldronWaterLevel(cauldronBlock);
            }
            playSplashEffect(cauldronBlock);
            it.remove();
        }
    }

    private @Nullable Block findFullWaterCauldronAt(Location loc) {
        if (loc.getWorld() == null) {
            return null;
        }
        Block direct = loc.getBlock();
        if (isFullWaterCauldronBlock(direct)) {
            return direct;
        }
        // 掉落物若浮在煉藥鍋水面頂緣，額外往下檢查 0.15 格避免座標落於上一格空氣
        Block slightlyBelow = loc.clone().subtract(0.0, 0.15, 0.0).getBlock();
        if (isFullWaterCauldronBlock(slightlyBelow)) {
            return slightlyBelow;
        }
        return null;
    }

    private static boolean isFullWaterCauldronBlock(Block block) {
        if (block.getType() != Material.WATER_CAULDRON) {
            return false;
        }
        if (!(block.getBlockData() instanceof Levelled levelled)) {
            return false;
        }
        return BulkConcreteLogic.isFullWaterCauldron(
                block.getType().name(), levelled.getLevel(), levelled.getMaximumLevel());
    }

    private static void consumeCauldronWaterLevel(Block block) {
        if (block.getType() != Material.WATER_CAULDRON || !(block.getBlockData() instanceof Levelled levelled)) {
            return;
        }
        int next = BulkConcreteLogic.computeNextWaterLevel(levelled.getLevel(), true);
        if (next <= 0) {
            block.setType(Material.CAULDRON, true);
        } else {
            levelled.setLevel(next);
            block.setBlockData(levelled, true);
        }
    }

    private void playSplashEffect(Block cauldronBlock) {
        long now = System.currentTimeMillis();
        CauldronBlockKey key = CauldronBlockKey.of(cauldronBlock);
        Long last = fxCooldowns.get(key);
        if (last != null && now - last < FX_COOLDOWN_MS) {
            return;
        }
        fxCooldowns.put(key, now);
        if (fxCooldowns.size() > 256) {
            fxCooldowns.entrySet().removeIf(e -> now - e.getValue() > 5000L);
        }
        Location fxLoc = cauldronBlock.getLocation().add(0.5, 0.9, 0.5);
        cauldronBlock.getWorld().playSound(fxLoc, Sound.ENTITY_GENERIC_SPLASH, SoundCategory.BLOCKS, 0.45f, 1.15f);
        cauldronBlock.getWorld().spawnParticle(Particle.SPLASH, fxLoc, 6, 0.2, 0.1, 0.2, 0.05);
    }

    private boolean isEligibleStack(@Nullable ItemStack stack, boolean dropperPrefEnabled) {
        if (stack == null || stack.getType().isAir() || stack.getAmount() <= 0) {
            return false;
        }
        boolean isSf = isSlimefunItem(stack);
        boolean hasCustomMeta = stack.hasItemMeta();
        return BulkConcreteLogic.isEligibleDropForConversion(
                enabled,
                dropperPrefEnabled,
                isSf,
                hasCustomMeta,
                stack.getType().name(),
                stack.getAmount()
        );
    }

    private boolean isSlimefunItem(ItemStack stack) {
        if (!slimefunPresent) {
            return false;
        }
        try {
            return SlimefunItem.getByItem(stack) != null;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private boolean canConsumeCauldronInClaim(@Nullable UUID dropperUuid, Location location) {
        ClaimManager cm = plugin.getClaimManager();
        if (cm == null || !cm.settings().isEnabled()) {
            return true;
        }
        Claim claim = cm.getClaimAt(location);
        if (claim == null) {
            return true;
        }
        if (dropperUuid == null) {
            return false;
        }
        Player player = Bukkit.getPlayer(dropperUuid);
        if (player == null) {
            return false;
        }
        return cm.flagResolver().isAllowed(player, claim, LandFlag.USE);
    }

    private boolean isSoulProjecting(Player player) {
        return plugin.getSoulProjectionManager() != null
                && plugin.getSoulProjectionManager().isProjecting(player);
    }
}
