package com.kubryan.sfutilitybridge.kinetic;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import com.kubryan.sfutilitybridge.kinetic.KineticModels.BlockedPos;
import com.kubryan.sfutilitybridge.kinetic.KineticModels.GeneratorStatus;
import com.kubryan.sfutilitybridge.kinetic.KineticModels.KineticFacing;
import com.kubryan.sfutilitybridge.kinetic.KineticModels.KineticGeneratorRecord;
import com.kubryan.sfutilitybridge.kinetic.KineticModels.KineticGeneratorType;
import com.kubryan.sfutilitybridge.kinetic.KineticModels.KineticTheme;
import com.kubryan.sfutilitybridge.kinetic.KineticModels.KineticUpgradeType;
import com.kubryan.sfutilitybridge.land.Claim;
import com.kubryan.sfutilitybridge.land.ClaimManager;
import com.kubryan.sfutilitybridge.land.LandFlag;
import com.kubryan.sfutilitybridge.module.BridgeModule;
import io.github.thebusybiscuit.slimefun4.api.items.SlimefunItem;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.scheduler.BukkitTask;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 動能綠能工坊（Kinetic Green Power）核心管理器（{@link BridgeModule} id = {@code "kinetic-energy"}）：
 * <ul>
 *     <li>統一管理全服所有大型風力風車與水力水車的環境評估（每 5 秒）、2-tick 絲滑 3D 旋轉與 Slimefun 電網即時供電。</li>
 *     <li>48 格內無在線玩家自動休眠視覺實體但背景穩定持續發電，兼顧景觀震撼與伺服器零掉 TPS。</li>
 *     <li>嚴格防刷原子拆機（先移除紀錄、清空轉子／升級欄位、關閉開啟中介面再退款）與完整領地權限整合。</li>
 * </ul>
 */
public final class KineticEnergyManager implements Listener, BridgeModule {

    private static final long VISUAL_TICK_PERIOD = 2L;      // 每 2 ticks (10 Hz) 更新插值旋轉
    private static final long ENV_EVAL_INTERVAL_TICKS = 50; // 每 50 次視覺迴圈（5 秒）重掃環境與尾流

    private final SFUtilityBridge plugin;
    private final KineticRepository repository;
    private final KineticSlimefunRegistry slimefunRegistry;
    private final KineticDisplayRenderer renderer;

    private final Map<String, KineticGeneratorRecord> generators = new ConcurrentHashMap<>();

    private volatile boolean enabled = true;
    private volatile int maxPerPlayer = 6;
    private volatile int windmillMaxOutputPerSec = 384;
    private volatile int waterwheelMaxOutputPerSec = 512;
    private volatile double wakeRadiusBlocks = 12.0;
    private volatile double visualRadiusBlocks = 48.0;
    private volatile boolean allowAmbientEffects = true;

    private BukkitTask mainTask;
    private long visualLoopCounter = 0L;

    public KineticEnergyManager(SFUtilityBridge plugin) {
        this.plugin = plugin;
        NamespacedKey tagKey = new NamespacedKey(plugin, "sfu_kinetic_entity");
        this.repository = new KineticRepository(plugin, plugin.getDatabaseManager());
        this.slimefunRegistry = new KineticSlimefunRegistry(plugin, this);
        this.renderer = new KineticDisplayRenderer(plugin, tagKey);
        reload();
    }

    @Override
    public String id() { return "kinetic-energy"; }

    @Override
    public String displayName() { return "動能綠能工坊"; }

    public void initializeDatabase() {
        repository.initialize();
        List<KineticGeneratorRecord> loaded = repository.loadAllSync();
        generators.clear();
        for (KineticGeneratorRecord r : loaded) {
            generators.put(r.blockKey(), r);
        }
        plugin.getLogger().info("[KineticEnergy] 已載入 " + generators.size() + " 座動能綠能發電機組。");
    }

    public void registerSlimefunItems() {
        slimefunRegistry.register();
    }

    @Override
    public void reload() {
        var cfg = plugin.getConfig();
        boolean wasEnabled = this.enabled;
        this.enabled = cfg.getBoolean("kinetic-energy.enabled", true);
        this.maxPerPlayer = Math.clamp(cfg.getInt("kinetic-energy.max-per-player", 6), 1, 64);
        this.windmillMaxOutputPerSec = Math.clamp(cfg.getInt("kinetic-energy.windmill.max-output-per-sec", 384), 64, 4096);
        this.waterwheelMaxOutputPerSec = Math.clamp(cfg.getInt("kinetic-energy.waterwheel.max-output-per-sec", 512), 64, 4096);
        this.wakeRadiusBlocks = Math.clamp(cfg.getDouble("kinetic-energy.windmill.wake-radius-blocks", 12.0), 4.0, 32.0);
        this.visualRadiusBlocks = Math.clamp(cfg.getDouble("kinetic-energy.visual-active-radius", 48.0), 16.0, 96.0);
        this.allowAmbientEffects = cfg.getBoolean("kinetic-energy.ambient-effects", true);

        if (!this.enabled) {
            stop();
            renderer.despawnAll();
        } else if (!wasEnabled || (this.mainTask == null && plugin.isEnabled() && !generators.isEmpty())) {
            start();
        }
    }

    public void start() {
        stop();
        if (!enabled) return;
        renderer.sweepTaggedEntitiesInAllWorlds();
        evaluateAllLoadedEnvironments();
        this.mainTask = Bukkit.getScheduler().runTaskTimer(plugin, this::tickVisualsAndEnv, 10L, VISUAL_TICK_PERIOD);
    }

    public void stop() {
        if (this.mainTask != null) {
            this.mainTask.cancel();
            this.mainTask = null;
        }
    }

    public void shutdown() {
        stop();
        renderer.despawnAll();
        repository.saveAllSync(generators.values());
    }

    public boolean isFeatureEnabled() { return enabled; }
    public int getMaxPerPlayer() { return maxPerPlayer; }
    public double getWakeRadiusBlocks() { return wakeRadiusBlocks; }
    public KineticSlimefunRegistry slimefunRegistry() { return slimefunRegistry; }

    public int getMaxOutputPerSec(KineticGeneratorType type) {
        return (type == KineticGeneratorType.WATERWHEEL) ? waterwheelMaxOutputPerSec : windmillMaxOutputPerSec;
    }

    public Collection<KineticGeneratorRecord> getAllGenerators() {
        return generators.values();
    }

    public @Nullable KineticGeneratorRecord getGenerator(String blockKey) {
        return blockKey != null ? generators.get(blockKey) : null;
    }

    public @Nullable KineticGeneratorRecord getGeneratorAt(Block block) {
        if (block == null) return null;
        return generators.get(KineticModels.toBlockKey(block.getWorld().getName(), block.getX(), block.getY(), block.getZ()));
    }

    public List<KineticGeneratorRecord> getGeneratorsByOwner(UUID ownerUuid) {
        List<KineticGeneratorRecord> out = new ArrayList<>();
        for (KineticGeneratorRecord r : generators.values()) {
            if (r.ownerUuid().equals(ownerUuid)) {
                out.add(r);
            }
        }
        return out;
    }

    /** 供 Slimefun EnergyNetProvider 每次能源 tick（約 2 次／秒）O(1) 讀取即時發電量。 */
    public int getSlimefunTickOutput(Location loc) {
        if (!enabled || loc == null || loc.getWorld() == null) {
            return 0;
        }
        String key = KineticModels.toBlockKey(loc.getWorld().getName(), loc.getBlockX(), loc.getBlockY(), loc.getBlockZ());
        KineticGeneratorRecord rec = generators.get(key);
        if (rec == null || !rec.isEnabled() || rec.status() != GeneratorStatus.RUNNING) {
            return 0;
        }
        return KineticPowerMath.toSlimefunTickOutput(rec.currentOutputPerSec());
    }

    // =========================================================================
    // 放置、拆除、領地與互動操作
    // =========================================================================

    public boolean canPlaceCore(Player player, Block block) {
        if (!enabled) {
            BaseMenu.sendConfigMessage(plugin, player, "messages.feature-not-enabled", "&e動能綠能工坊目前已停用。");
            return false;
        }
        ClaimManager cm = plugin.getClaimManager();
        if (cm != null && cm.settings().isEnabled()) {
            Claim claim = cm.getClaimAt(block.getLocation());
            if (claim != null && !cm.flagResolver().isAllowed(player, claim, LandFlag.BUILD)) {
                player.sendMessage(BaseMenu.colorizeItemText("&c[動能綠能] 你在此領地沒有建築權限，無法放置發電機核心。"));
                return false;
            }
        }
        boolean bypass = player.isOp()
                || player.hasPermission("sfutilitybridge.admin")
                || player.hasPermission("sfutilitybridge.kinetic.bypass");
        if (!bypass) {
            int count = getGeneratorsByOwner(player.getUniqueId()).size();
            if (count >= maxPerPlayer) {
                player.sendMessage(BaseMenu.colorizeItemText(
                        "&c[動能綠能] 你已達個人動能發電機放置上限（" + count + "/" + maxPerPlayer + " 座）。"));
                return false;
            }
        }
        return true;
    }

    public void handleCorePlaced(Player player, Block block, KineticGeneratorType type) {
        String key = KineticModels.toBlockKey(block.getWorld().getName(), block.getX(), block.getY(), block.getZ());
        KineticFacing facing = KineticFacing.fromPlayerFacing(player.getFacing());
        KineticGeneratorRecord rec = new KineticGeneratorRecord(
                key,
                type,
                block.getWorld().getName(),
                block.getX(), block.getY(), block.getZ(),
                player.getUniqueId(),
                player.getName(),
                facing,
                KineticTheme.defaultFor(type),
                0,
                KineticUpgradeType.NONE,
                true,
                true
        );
        generators.put(key, rec);
        evaluateSingleGenerator(rec);
        saveAllAsync();
        if (mainTask == null && enabled && plugin.isEnabled()) {
            start();
        }
        player.playSound(block.getLocation(), Sound.BLOCK_ANVIL_PLACE, 0.6f, 1.35f);
        player.sendMessage(BaseMenu.colorizeItemText(
                "&a[動能綠能] 已放置 " + type.displayName() + " &a核心（朝向 " + facing.displayName()
                        + "）！依 &b/ponder &a補齊 3×3×3 機座並裝入 &e" + type.rotorLabel() + " &a即可旋轉發電。"
        ));
    }

    public boolean canOperate(Player player, KineticGeneratorRecord rec) {
        if (player == null || rec == null) return false;
        if (player.isOp() || player.hasPermission("sfutilitybridge.admin") || rec.ownerUuid().equals(player.getUniqueId())) {
            return true;
        }
        World w = Bukkit.getWorld(rec.worldName());
        if (w != null && plugin.getClaimManager() != null && plugin.getClaimManager().settings().isEnabled()) {
            Claim claim = plugin.getClaimManager().getClaimAt(new Location(w, rec.x(), rec.y(), rec.z()));
            if (claim != null) {
                return plugin.getClaimManager().flagResolver().isAllowed(player, claim, LandFlag.SF_MACHINE_USE);
            }
        }
        return false;
    }

    public boolean canBreakCore(Player player, Block block) {
        KineticGeneratorRecord rec = getGeneratorAt(block);
        if (rec == null) return true;
        if (player.isOp() || player.hasPermission("sfutilitybridge.admin") || rec.ownerUuid().equals(player.getUniqueId())) {
            return true;
        }
        ClaimManager cm = plugin.getClaimManager();
        if (cm != null && cm.settings().isEnabled()) {
            Claim claim = cm.getClaimAt(block.getLocation());
            if (claim != null
                    && cm.flagResolver().isAllowed(player, claim, LandFlag.DESTROY)
                    && cm.flagResolver().isAllowed(player, claim, LandFlag.SF_MACHINE_BREAK)) {
                return true;
            }
        }
        player.sendMessage(BaseMenu.colorizeItemText("&c[動能綠能] 只有擁有者、具破壞權限之領地成員或管理員可拆除這座發電機。"));
        return false;
    }

    public void handleCoreBroken(Block block, @Nullable Player breaker) {
        String key = KineticModels.toBlockKey(block.getWorld().getName(), block.getX(), block.getY(), block.getZ());
        KineticGeneratorRecord removed = generators.remove(key);
        if (removed == null) return;

        int rotorsToRefund = removed.rotorCount();
        KineticUpgradeType upgradeToRefund = removed.upgrade();
        removed.setRotorCount(0);
        removed.setUpgrade(KineticUpgradeType.NONE);
        removed.setEnabled(false);

        // 立即關閉所有正檢視此機組的介面並銷毀 3D 實體，徹底杜絕拆機瞬間點擊刷物
        renderer.despawn(key);
        for (Player online : Bukkit.getOnlinePlayers()) {
            if (online.getOpenInventory().getTopInventory().getHolder() instanceof KineticMenu menu
                    && menu.getRecord() == removed) {
                online.closeInventory();
            }
        }

        Location dropLoc = block.getLocation().add(0.5, 0.5, 0.5);
        if (rotorsToRefund > 0) {
            ItemStack rotorDrop = slimefunRegistry.createRotorItem(removed.type(), rotorsToRefund);
            giveOrDrop(breaker, rotorDrop, dropLoc);
        }
        if (upgradeToRefund != KineticUpgradeType.NONE) {
            ItemStack upDrop = slimefunRegistry.createUpgradeItem(upgradeToRefund);
            if (upDrop != null) {
                giveOrDrop(breaker, upDrop, dropLoc);
            }
        }
        saveAllAsync();
    }

    public boolean isKineticPartInHand(Player player) {
        ItemStack hand = player.getInventory().getItemInMainHand();
        SlimefunItem sf = SlimefunItem.getByItem(hand);
        if (sf == null) return false;
        String id = sf.getId();
        return KineticModels.WIND_BLADE_ID.equals(id)
                || KineticModels.WATER_BUCKET_ID.equals(id)
                || KineticModels.GEARBOX_UPGRADE_ID.equals(id)
                || KineticModels.TURBO_BEARING_UPGRADE_ID.equals(id);
    }

    public void handleCoreInteract(Player player, Block block) {
        if (!enabled) {
            player.sendMessage(BaseMenu.colorizeItemText("&e[動能綠能] 此功能目前已停用。"));
            return;
        }
        KineticGeneratorRecord rec = getGeneratorAt(block);
        if (rec == null) {
            player.sendMessage(BaseMenu.colorizeItemText("&c[動能綠能] 找不到發電機資料，請拆除後重新放置核心。"));
            return;
        }
        if (!canOperate(player, rec)) {
            player.sendMessage(BaseMenu.colorizeItemText("&c[動能綠能] 你沒有權限操作這座發電機。"));
            return;
        }
        if (player.getUniqueId().equals(rec.ownerUuid())) {
            rec.setOwnerName(player.getName());
        }

        // 手持對應轉子或升級模組右鍵直接快速裝配！
        ItemStack hand = player.getInventory().getItemInMainHand();
        SlimefunItem heldSf = SlimefunItem.getByItem(hand);
        if (heldSf != null) {
            if (rec.type().rotorItemId().equals(heldSf.getId())) {
                installRotorFromPlayer(player, rec, true);
                return;
            }
            KineticUpgradeType upType = KineticUpgradeType.fromSlimefunId(heldSf.getId());
            if (upType != null) {
                installUpgradeFromPlayer(player, rec, upType, true);
                return;
            }
        }

        evaluateSingleGenerator(rec);
        openConsole(player, rec);
    }

    public void openConsole(Player player, KineticGeneratorRecord rec) {
        var bfm = plugin.getBedrockFormManager();
        if (bfm != null && bfm.openKineticConsoleForm(player, rec.blockKey())) {
            return;
        }
        new KineticMenu(plugin, this, player, rec).open();
    }

    // =========================================================================
    // 模組化轉子與升級模組裝卸（嚴格防刷）
    // =========================================================================

    public boolean installRotorFromPlayer(Player player, KineticGeneratorRecord rec, boolean fromMainHand) {
        if (generators.get(rec.blockKey()) != rec || !canOperate(player, rec)) {
            return false;
        }
        if (rec.rotorCount() >= KineticModels.MAX_ROTORS) {
            player.sendMessage(BaseMenu.colorizeItemText("&e[動能綠能] 已裝滿上限（" + KineticModels.MAX_ROTORS + " 枚" + rec.type().rotorLabel() + "）！"));
            return false;
        }
        if (player.getGameMode() != GameMode.CREATIVE) {
            if (fromMainHand) {
                ItemStack hand = player.getInventory().getItemInMainHand();
                SlimefunItem sf = SlimefunItem.getByItem(hand);
                if (sf == null || !rec.type().rotorItemId().equals(sf.getId()) || hand.getAmount() < 1) {
                    return false;
                }
                hand.setAmount(hand.getAmount() - 1);
            } else if (!consumeSlimefunItem(player, rec.type().rotorItemId(), 1)) {
                player.sendMessage(BaseMenu.colorizeItemText("&c[動能綠能] 背包內缺少「" + rec.type().rotorLabel() + "」！"));
                return false;
            }
        }
        rec.setRotorCount(rec.rotorCount() + 1);
        evaluateSingleGenerator(rec);
        saveAllAsync();
        double diam = KineticPowerMath.computeWheelRadius(rec.type(), rec.rotorCount()) * 2.0;
        player.playSound(player.getLocation(), Sound.BLOCK_ANVIL_USE, 0.55f, 1.35f);
        player.sendMessage(BaseMenu.colorizeItemText(
                "&a[動能綠能] 已裝配 1 枚「" + rec.type().rotorLabel() + "」（目前 &f"
                        + rec.rotorCount() + "/8 &a枚｜直徑 &b" + String.format(java.util.Locale.ROOT, "%.1fm", diam) + "&a）！"
        ));
        return true;
    }

    public boolean removeRotorToPlayer(Player player, KineticGeneratorRecord rec) {
        if (generators.get(rec.blockKey()) != rec || !canOperate(player, rec) || rec.rotorCount() <= 0) {
            return false;
        }
        rec.setRotorCount(rec.rotorCount() - 1);
        if (rec.rotorCount() <= 0) {
            renderer.despawn(rec.blockKey());
        }
        if (player.getGameMode() != GameMode.CREATIVE) {
            giveOrDrop(player, slimefunRegistry.createRotorItem(rec.type(), 1), player.getLocation());
        }
        evaluateSingleGenerator(rec);
        saveAllAsync();
        player.playSound(player.getLocation(), Sound.BLOCK_GRINDSTONE_USE, 0.6f, 1.2f);
        return true;
    }

    public boolean installUpgradeFromPlayer(Player player, KineticGeneratorRecord rec, KineticUpgradeType target, boolean fromMainHand) {
        if (generators.get(rec.blockKey()) != rec || !canOperate(player, rec) || target == null || target == KineticUpgradeType.NONE) {
            return false;
        }
        if (rec.upgrade() != KineticUpgradeType.NONE) {
            player.sendMessage(BaseMenu.colorizeItemText("&e[動能綠能] 升級槽已有「" + rec.upgrade().displayName() + "」，請先卸下再更換。"));
            return false;
        }
        if (player.getGameMode() != GameMode.CREATIVE) {
            if (fromMainHand) {
                ItemStack hand = player.getInventory().getItemInMainHand();
                SlimefunItem sf = SlimefunItem.getByItem(hand);
                if (sf == null || !target.slimefunItemId().equals(sf.getId()) || hand.getAmount() < 1) {
                    return false;
                }
                hand.setAmount(hand.getAmount() - 1);
            } else if (!consumeSlimefunItem(player, target.slimefunItemId(), 1)) {
                player.sendMessage(BaseMenu.colorizeItemText("&c[動能綠能] 背包內缺少「" + target.displayName() + "」！"));
                return false;
            }
        }
        rec.setUpgrade(target);
        evaluateSingleGenerator(rec);
        saveAllAsync();
        player.playSound(player.getLocation(), Sound.BLOCK_SMITHING_TABLE_USE, 0.7f, 1.25f);
        player.sendMessage(BaseMenu.colorizeItemText("&a[動能綠能] 已安裝進階升級模組：「&f" + target.displayName() + "&a」！"));
        return true;
    }

    public boolean removeUpgradeToPlayer(Player player, KineticGeneratorRecord rec) {
        if (generators.get(rec.blockKey()) != rec || !canOperate(player, rec) || rec.upgrade() == KineticUpgradeType.NONE) {
            return false;
        }
        KineticUpgradeType prev = rec.upgrade();
        rec.setUpgrade(KineticUpgradeType.NONE);
        if (player.getGameMode() != GameMode.CREATIVE) {
            ItemStack refund = slimefunRegistry.createUpgradeItem(prev);
            if (refund != null) {
                giveOrDrop(player, refund, player.getLocation());
            }
        }
        evaluateSingleGenerator(rec);
        saveAllAsync();
        player.playSound(player.getLocation(), Sound.BLOCK_GRINDSTONE_USE, 0.6f, 1.15f);
        return true;
    }

    public void showDiagnosticParticles(Player player, KineticGeneratorRecord rec) {
        World world = Bukkit.getWorld(rec.worldName());
        if (world == null || !world.equals(player.getWorld())) return;
        evaluateSingleGenerator(rec);

        if (!rec.blockedSamples().isEmpty()) {
            Particle.DustOptions red = new Particle.DustOptions(Color.fromRGB(255, 65, 65), 1.4f);
            for (BlockedPos bp : rec.blockedSamples()) {
                player.spawnParticle(Particle.DUST, bp.x() + 0.5, bp.y() + 0.5, bp.z() + 0.5, 8, 0.25, 0.25, 0.25, red);
            }
            player.sendMessage(BaseMenu.colorizeItemText(
                    "&e[動能綠能] 已用紅色粒子標示出 &c" + rec.blockedSamples().size() + " &e處阻擋輪盤的實心方塊（目前通暢度 "
                            + Math.round(rec.clearanceRatio() * 100.0) + "%）。"
            ));
        } else {
            double radius = KineticPowerMath.computeWheelRadius(rec.type(), Math.max(1, rec.rotorCount()));
            KineticFacing f = rec.facing();
            double hx = rec.x() + 0.5 + f.dx() * rec.type().hubForwardOffset();
            double hy = rec.y() + 0.5;
            double hz = rec.z() + 0.5 + f.dz() * rec.type().hubForwardOffset();
            Particle.DustOptions green = new Particle.DustOptions(Color.fromRGB(70, 235, 130), 1.2f);
            for (int i = 0; i < 36; i++) {
                double ang = i * (Math.PI * 2.0 / 36.0);
                double px = hx + f.rightX() * Math.cos(ang) * radius;
                double py = hy + Math.sin(ang) * radius;
                double pz = hz + f.rightZ() * Math.cos(ang) * radius;
                player.spawnParticle(Particle.DUST, px, py, pz, 1, 0, 0, 0, green);
            }
            player.sendActionBar(BaseMenu.colorizeItemText("&a✔ 旋轉輪盤空間通暢度 100%！"));
        }
    }

    public int cleanupOrphanEntities() {
        renderer.despawnAll();
        return renderer.sweepTaggedEntitiesInAllWorlds();
    }

    // =========================================================================
    // 主迴圈：2-tick 絲滑旋轉 ＋ 每 5 秒環境評估與尾流掃描
    // =========================================================================

    private void tickVisualsAndEnv() {
        if (!enabled || generators.isEmpty()) return;
        visualLoopCounter++;

        if (visualLoopCounter % ENV_EVAL_INTERVAL_TICKS == 0) {
            evaluateAllLoadedEnvironments();
        }

        double visualRadSq = visualRadiusBlocks * visualRadiusBlocks;
        for (KineticGeneratorRecord rec : generators.values()) {
            World world = Bukkit.getWorld(rec.worldName());
            if (world == null || !world.isChunkLoaded(rec.x() >> 4, rec.z() >> 4)) {
                renderer.despawn(rec.blockKey());
                continue;
            }
            if (rec.rotorCount() <= 0 || !hasNearbyPlayer(world, rec.x() + 0.5, rec.y() + 0.5, rec.z() + 0.5, visualRadSq)) {
                renderer.despawn(rec.blockKey());
                continue;
            }

            boolean running = (rec.isEnabled() && rec.status() == GeneratorStatus.RUNNING);
            float stepRad = running
                    ? KineticPowerMath.computeAngularStepRadPer2Ticks(
                            rec.type(), rec.currentOutputPerSec(), getMaxOutputPerSec(rec.type()), rec.upgrade())
                    : 0.0f;
            renderer.updateVisual(rec, stepRad, allowAmbientEffects && running);
        }
    }

    public void evaluateAllLoadedEnvironments() {
        for (KineticGeneratorRecord rec : generators.values()) {
            evaluateSingleGenerator(rec);
        }
    }

    public void evaluateSingleGenerator(KineticGeneratorRecord rec) {
        if (rec == null) return;
        if (!rec.isEnabled()) {
            rec.setStatus(GeneratorStatus.PAUSED);
            rec.setCurrentOutputPerSec(0);
            return;
        }
        if (rec.rotorCount() <= 0) {
            rec.setStatus(GeneratorStatus.NO_ROTOR);
            rec.setCurrentOutputPerSec(0);
            rec.setBlockedSamples(List.of());
            return;
        }
        World world = Bukkit.getWorld(rec.worldName());
        if (world == null || !world.isChunkLoaded(rec.x() >> 4, rec.z() >> 4)) {
            return;
        }

        Block core = world.getBlockAt(rec.x(), rec.y(), rec.z());
        String rigErr = KineticStructure.validateLiveRig(core, rec.type(), rec.facing());
        rec.setRigError(rigErr);
        if (rigErr != null) {
            rec.setStatus(GeneratorStatus.INVALID_RIG);
            rec.setCurrentOutputPerSec(0);
            return;
        }

        KineticStructure.EnvironmentScan scan = KineticStructure.scanEnvironment(world, rec);
        rec.setClearanceRatio(scan.clearanceRatio());
        rec.setWaterWeightedCount(scan.waterWeightedCount());
        rec.setHasWaterfall(scan.hasWaterfall());
        rec.setBlockedSamples(scan.blockedSamples());

        if (scan.clearanceRatio() < KineticPowerMath.MIN_CLEARANCE_TO_RUN) {
            rec.setStatus(GeneratorStatus.BLOCKED);
            rec.setCurrentOutputPerSec(0);
            return;
        }

        if (rec.type() == KineticGeneratorType.WATERWHEEL) {
            rec.setWakeNeighborCount(0);
            if (scan.waterWeightedCount() < KineticPowerMath.MIN_WATER_WEIGHTED_TO_RUN) {
                rec.setStatus(GeneratorStatus.NO_WATER);
                rec.setCurrentOutputPerSec(0);
                return;
            }
            int out = KineticPowerMath.computeWaterwheelOutputPerSec(
                    rec.rotorCount(),
                    scan.waterWeightedCount(),
                    scan.hasWaterfall(),
                    scan.clearanceRatio(),
                    rec.upgrade(),
                    waterwheelMaxOutputPerSec
            );
            rec.setCurrentOutputPerSec(out);
            rec.setStatus(GeneratorStatus.RUNNING);
            return;
        }

        // WINDMILL：檢查 12 格內其他風車尾流干擾
        int wake = countNearbyActiveWindmills(rec);
        rec.setWakeNeighborCount(wake);
        boolean raining = world.hasStorm();
        boolean thundering = world.isThundering();
        int out = KineticPowerMath.computeWindmillOutputPerSec(
                rec.rotorCount(),
                rec.y(),
                raining,
                thundering,
                scan.clearanceRatio(),
                wake,
                rec.upgrade(),
                windmillMaxOutputPerSec
        );
        rec.setCurrentOutputPerSec(out);
        rec.setStatus(GeneratorStatus.RUNNING);
    }

    private int countNearbyActiveWindmills(KineticGeneratorRecord self) {
        double radSq = wakeRadiusBlocks * wakeRadiusBlocks;
        int count = 0;
        for (KineticGeneratorRecord other : generators.values()) {
            if (other == self || other.type() != KineticGeneratorType.WINDMILL) continue;
            if (!other.isEnabled() || other.rotorCount() <= 0) continue;
            if (!other.worldName().equals(self.worldName())) continue;
            double dx = other.x() - self.x();
            double dy = other.y() - self.y();
            double dz = other.z() - self.z();
            if (dx * dx + dy * dy + dz * dz <= radSq) {
                count++;
            }
        }
        return count;
    }

    public void saveAllAsync() {
        for (KineticGeneratorRecord r : generators.values()) r.clearDirty();
        repository.saveAllAsync(generators.values());
    }

    private static boolean hasNearbyPlayer(World world, double x, double y, double z, double radiusSq) {
        for (Player p : world.getPlayers()) {
            Location pl = p.getLocation();
            double dx = pl.getX() - x;
            double dy = pl.getY() - y;
            double dz = pl.getZ() - z;
            if (dx * dx + dy * dy + dz * dz <= radiusSq) {
                return true;
            }
        }
        return false;
    }

    private static boolean consumeSlimefunItem(Player player, String sfId, int amount) {
        ItemStack[] contents = player.getInventory().getStorageContents();
        int found = 0;
        for (ItemStack st : contents) {
            if (st != null && !st.getType().isAir()) {
                SlimefunItem sf = SlimefunItem.getByItem(st);
                if (sf != null && sfId.equals(sf.getId())) {
                    found += st.getAmount();
                }
            }
        }
        if (found < amount) return false;
        int remain = amount;
        for (int i = 0; i < contents.length && remain > 0; i++) {
            ItemStack st = contents[i];
            if (st != null && !st.getType().isAir()) {
                SlimefunItem sf = SlimefunItem.getByItem(st);
                if (sf != null && sfId.equals(sf.getId())) {
                    int take = Math.min(remain, st.getAmount());
                    if (st.getAmount() - take <= 0) {
                        contents[i] = null;
                    } else {
                        st.setAmount(st.getAmount() - take);
                    }
                    remain -= take;
                }
            }
        }
        player.getInventory().setStorageContents(contents);
        return true;
    }

    private static void giveOrDrop(@Nullable Player player, ItemStack item, Location fallbackLoc) {
        if (item == null || item.getType().isAir()) return;
        if (player != null && player.isOnline()) {
            Map<Integer, ItemStack> left = player.getInventory().addItem(item);
            for (ItemStack extra : left.values()) {
                player.getWorld().dropItemNaturally(player.getLocation(), extra);
            }
        } else if (fallbackLoc != null && fallbackLoc.getWorld() != null) {
            fallbackLoc.getWorld().dropItemNaturally(fallbackLoc, item);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onEntityExplode(EntityExplodeEvent event) {
        event.blockList().removeIf(b -> getGeneratorAt(b) != null);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBlockExplode(BlockExplodeEvent event) {
        event.blockList().removeIf(b -> getGeneratorAt(b) != null);
    }
}
