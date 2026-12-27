package com.kubryan.sfutilitybridge.crusher;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.crusher.CrushingMillModels.BlockedPos;
import com.kubryan.sfutilitybridge.crusher.CrushingMillModels.CrushingMillRecord;
import com.kubryan.sfutilitybridge.crusher.CrushingMillModels.CrushingMode;
import com.kubryan.sfutilitybridge.crusher.CrushingMillModels.CrushingTheme;
import com.kubryan.sfutilitybridge.crusher.CrushingMillModels.CrushingUpgradeType;
import com.kubryan.sfutilitybridge.crusher.CrushingMillModels.MillFacing;
import com.kubryan.sfutilitybridge.crusher.CrushingMillModels.MillStatus;
import com.kubryan.sfutilitybridge.crusher.CrushingRecipeCatalog.OutputToken;
import com.kubryan.sfutilitybridge.crusher.CrushingRecipeCatalog.RepackEntry;
import com.kubryan.sfutilitybridge.crusher.CrushingRecipeCatalog.ResolvedCrush;
import com.kubryan.sfutilitybridge.farm.AgroMachineService;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import com.kubryan.sfutilitybridge.land.Claim;
import com.kubryan.sfutilitybridge.land.ClaimManager;
import com.kubryan.sfutilitybridge.land.LandFlag;
import com.kubryan.sfutilitybridge.modular.ModularHatchRecord;
import com.kubryan.sfutilitybridge.modular.ModularMachineryManager;
import com.kubryan.sfutilitybridge.modular.ModularModels;
import com.kubryan.sfutilitybridge.modular.ModularModels.HatchKind;
import com.kubryan.sfutilitybridge.modular.ModularStructureScanner;
import com.kubryan.sfutilitybridge.module.BridgeModule;
import io.github.thebusybiscuit.slimefun4.api.items.SlimefunItem;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.Container;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Vector;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 巨型雙齒輪粉碎磨坊核心總控（{@link BridgeModule} id = {@code "crushing-mill"}）：
 * <ul>
 *     <li>統一管理 2-tick 3D 反向咬合巨齒輪視覺、20-tick 加工與雙口箱子吸推循環、10-tick 實景掉物白名單吸料與安全彈飛物理。</li>
 *     <li>透過 {@link SlimefunCrushingRegistryBridge} 動態深度整合全服 51 插件之 {@code ORE_CRUSHER} / {@code GRIND_STONE} 配方與 1×～5× 壓縮圓石分批佇列。</li>
 *     <li>嚴格防刷原子拆機：先移除紀錄、清空槽位與佇列、關閉所有開啟中介面，再貪婪打包退還壓縮圓石佇列與所有原料／成品／升級模組。</li>
 * </ul>
 */
public final class CrushingMillManager implements Listener, BridgeModule {

    private static final long VISUAL_TICK_PERIOD = 2L;
    private static final long DROP_AND_BOUNCE_DIVISOR = 5L; // 每 10 ticks (0.5 秒)
    private static final long PROCESS_DIVISOR = 10L;        // 每 20 ticks (1.0 秒)
    private static final long RIG_RECHECK_DIVISOR = 25L;    // 每 50 ticks (2.5 秒)
    private static final long SAVE_DIVISOR = 600L;          // 每 1200 ticks (60 秒) 批量落盤 dirty 紀錄（減少 SSD 寫入放大）
    private static final long BOUNCE_COOLDOWN_MS = 1500L;

    private final SFUtilityBridge plugin;
    private final CrushingMillRepository repository;
    private final CrushingMillSlimefunRegistry slimefunRegistry;
    private final SlimefunCrushingRegistryBridge addonBridge;
    private final CrushingMillRenderer renderer;

    private final Map<String, CrushingMillRecord> mills = new ConcurrentHashMap<>();
    private final Map<UUID, Long> bounceCooldowns = new ConcurrentHashMap<>();

    private volatile boolean enabled = true;
    private volatile int maxPerPlayer = 4;
    private volatile double energyMultiplier = 1.0;
    private volatile boolean allowDropIntake = true;
    private volatile boolean allowGearBounce = true;
    private volatile double visualRadiusBlocks = 48.0;
    private volatile boolean allowAmbientEffects = true;

    private BukkitTask mainTask;
    private long loopCounter = 0L;

    public CrushingMillManager(SFUtilityBridge plugin) {
        this.plugin = plugin;
        NamespacedKey tagKey = new NamespacedKey(plugin, "sfu_crusher_entity");
        this.repository = new CrushingMillRepository(plugin, plugin.getDatabaseManager());
        this.slimefunRegistry = new CrushingMillSlimefunRegistry(plugin, this);
        this.addonBridge = new SlimefunCrushingRegistryBridge(plugin);
        this.renderer = new CrushingMillRenderer(plugin, tagKey);
        reload();
    }

    @Override
    public String id() { return "crushing-mill"; }

    @Override
    public String displayName() { return "巨型雙齒輪粉碎磨坊"; }

    public void initializeDatabase() {
        repository.initialize();
        List<CrushingMillRecord> loaded = repository.loadAllSync();
        mills.clear();
        for (CrushingMillRecord r : loaded) {
            mills.put(r.blockKey(), r);
        }
        plugin.getLogger().info("[CrushingMill] 已載入 " + mills.size() + " 座巨型雙齒輪粉碎磨坊。");
    }

    public void registerSlimefunItems() {
        slimefunRegistry.register();
    }

    @Override
    public void reload() {
        var cfg = plugin.getConfig();
        boolean wasEnabled = this.enabled;
        this.enabled = cfg.getBoolean("crushing-mill.enabled", true);
        this.maxPerPlayer = Math.clamp(cfg.getInt("crushing-mill.max-per-player", 4), 1, 32);
        this.energyMultiplier = Math.clamp(cfg.getDouble("crushing-mill.energy-multiplier", 1.0), 0.25, 4.0);
        this.allowDropIntake = cfg.getBoolean("crushing-mill.allow-drop-intake", true);
        this.allowGearBounce = cfg.getBoolean("crushing-mill.allow-gear-bounce", true);
        this.visualRadiusBlocks = Math.clamp(cfg.getDouble("crushing-mill.visual-active-radius", 48.0), 16.0, 96.0);
        this.allowAmbientEffects = cfg.getBoolean("crushing-mill.ambient-effects", true);

        if (plugin.isEnabled()) {
            addonBridge.rebuildFromRegistry();
        }
        if (!this.enabled) {
            stop();
            renderer.despawnAll();
        } else if (!wasEnabled || (this.mainTask == null && plugin.isEnabled() && !mills.isEmpty())) {
            start();
        }
    }

    public void start() {
        stop();
        if (!enabled) return;
        renderer.sweepTaggedEntitiesInAllWorlds();
        // 延遲 40 ticks 確保全部 50 個 Slimefun 擴充插件（含延遲註冊項目）皆完成註冊後再建索引
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (enabled && plugin.isEnabled()) {
                addonBridge.rebuildFromRegistry();
            }
        }, 40L);
        this.mainTask = Bukkit.getScheduler().runTaskTimer(plugin, this::tickAll, 12L, VISUAL_TICK_PERIOD);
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
        repository.saveAllSync(mills.values());
    }

    public boolean isFeatureEnabled() { return enabled; }
    public int getMaxPerPlayer() { return maxPerPlayer; }
    public double getEnergyMultiplier() { return energyMultiplier; }
    public SlimefunCrushingRegistryBridge addonBridge() { return addonBridge; }
    public CrushingMillSlimefunRegistry slimefunRegistry() { return slimefunRegistry; }
    public Collection<CrushingMillRecord> getAllMills() { return mills.values(); }

    public @Nullable CrushingMillRecord getMill(@Nullable String key) {
        return key != null ? mills.get(key) : null;
    }

    public @Nullable CrushingMillRecord getMillAt(Block block) {
        if (block == null) return null;
        return mills.get(CrushingMillModels.toBlockKey(block.getWorld().getName(), block.getX(), block.getY(), block.getZ()));
    }

    public List<CrushingMillRecord> getMillsByOwner(UUID owner) {
        List<CrushingMillRecord> out = new ArrayList<>();
        for (CrushingMillRecord r : mills.values()) {
            if (r.ownerUuid().equals(owner)) out.add(r);
        }
        return out;
    }

    // ==================== 放置、拆除、權限與互動 ====================

    public boolean canPlaceCore(Player player, Block block) {
        if (!enabled) {
            player.sendMessage(BaseMenu.colorizeItemText("&e[重工磨坊] 此系統目前已停用。"));
            return false;
        }
        if (!player.isOp() && !player.hasPermission("sfutilitybridge.crusher.bypass")) {
            int owned = getMillsByOwner(player.getUniqueId()).size();
            if (owned >= maxPerPlayer) {
                player.sendMessage(BaseMenu.colorizeItemText(
                        "&c[重工磨坊] 你已達個人架設上限（" + owned + "/" + maxPerPlayer + " 座）！"));
                return false;
            }
        }
        ClaimManager cm = plugin.getClaimManager();
        if (cm != null && cm.settings().isEnabled()) {
            Claim claim = cm.getClaimAt(block.getLocation());
            if (claim != null && !cm.flagResolver().isAllowed(player, claim, LandFlag.BUILD)) {
                player.sendMessage(BaseMenu.colorizeItemText("&c[重工磨坊] 你在此領地沒有建造權限。"));
                return false;
            }
        }
        return true;
    }

    public void handleCorePlaced(Player player, Block block) {
        String key = CrushingMillModels.toBlockKey(block.getWorld().getName(), block.getX(), block.getY(), block.getZ());
        MillFacing facing = MillFacing.fromYaw(player.getLocation().getYaw());
        CrushingMillRecord rec = new CrushingMillRecord(
                key,
                block.getWorld().getName(),
                block.getX(), block.getY(), block.getZ(),
                player.getUniqueId(),
                player.getName(),
                facing,
                CrushingMode.SINGLE_STAGE,
                CrushingTheme.INDUSTRIAL,
                CrushingUpgradeType.NONE,
                CrushingUpgradeType.NONE,
                true,
                true,
                0L,
                0L
        );
        mills.put(key, rec);
        validateRig(rec, block);
        saveAllAsync();
        if (mainTask == null && enabled && plugin.isEnabled()) {
            start();
        }
        player.playSound(block.getLocation(), Sound.BLOCK_ANVIL_PLACE, 0.6f, 1.25f);
        player.sendMessage(BaseMenu.colorizeItemText(
                "&6[重工磨坊] 已放置巨型雙齒輪粉碎磨坊核心（" + facing.displayName()
                        + "）！請依 &b/ponder &6補齊 5×5×4 機座並接上電力即可啟動巨齒輪。"
        ));
    }

    public boolean canOperate(Player player, CrushingMillRecord rec) {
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
        CrushingMillRecord rec = getMillAt(block);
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
        player.sendMessage(BaseMenu.colorizeItemText("&c[重工磨坊] 只有擁有者、具破壞權限之領地成員或管理員可拆除這座磨坊。"));
        return false;
    }

    public void handleCoreBroken(Block block, @Nullable Player breaker) {
        String key = CrushingMillModels.toBlockKey(block.getWorld().getName(), block.getX(), block.getY(), block.getZ());
        CrushingMillRecord removed = mills.remove(key);
        if (plugin.getModularMachineryManager() != null) {
            plugin.getModularMachineryManager().unbindCrusherHatches(key);
        }
        if (removed == null) return;

        // 原子快照＋立即清空原物件所有槽位與佇列，徹底封堵拆機瞬間點擊刷物
        CrushingUpgradeType[] upCopy = removed.upgradesCopy();
        long queueCopy = removed.pendingCobbleQueue();
        List<ItemStack> toRefund = new ArrayList<>();
        for (int i = 0; i < CrushingMillModels.INPUT_SLOT_COUNT; i++) {
            ItemStack s = removed.inputSlots()[i];
            if (s != null && !s.getType().isAir() && s.getAmount() > 0) {
                toRefund.add(s.clone());
            }
            removed.inputSlots()[i] = null;
        }
        for (int i = 0; i < CrushingMillModels.OUTPUT_SLOT_COUNT; i++) {
            ItemStack s = removed.outputSlots()[i];
            if (s != null && !s.getType().isAir() && s.getAmount() > 0) {
                toRefund.add(s.clone());
            }
            removed.outputSlots()[i] = null;
        }
        removed.setUpgrade(0, CrushingUpgradeType.NONE);
        removed.setUpgrade(1, CrushingUpgradeType.NONE);
        removed.setPendingCobbleQueue(0L);
        removed.setEnabled(false);

        renderer.despawn(key);
        for (Player online : Bukkit.getOnlinePlayers()) {
            if (online.getOpenInventory().getTopInventory().getHolder() instanceof CrushingMillMenu menu
                    && menu.getRecord() == removed) {
                online.closeInventory();
            }
        }

        Location dropLoc = block.getLocation().add(0.5, 0.5, 0.5);
        for (CrushingUpgradeType u : upCopy) {
            if (u != null && u != CrushingUpgradeType.NONE) {
                ItemStack upItem = slimefunRegistry.createUpgradeItem(u);
                if (upItem != null) giveOrDrop(breaker, upItem, dropLoc);
            }
        }
        for (ItemStack item : toRefund) {
            giveOrDrop(breaker, item, dropLoc);
        }

        // 貪婪打包退還剩餘壓縮圓石佇列（優先退高階壓縮塊＋零頭普通圓石，零吃料零爆實體！）
        if (queueCopy > 0L) {
            List<RepackEntry> repacked = CrushingRecipeCatalog.repackCompressedQueue(
                    queueCopy, addonBridge.availableCompressedTiers());
            for (RepackEntry entry : repacked) {
                int left = entry.count();
                while (left > 0) {
                    int batch = Math.min(64, left);
                    OutputToken tok = (entry.slimefunId() != null)
                            ? OutputToken.slimefun(entry.slimefunId(), batch)
                            : OutputToken.vanilla(entry.vanillaMaterial() != null ? entry.vanillaMaterial() : Material.COBBLESTONE, batch);
                    ItemStack stack = addonBridge.createOutputItem(tok);
                    if (stack != null) {
                        giveOrDrop(breaker, stack, dropLoc);
                    }
                    left -= batch;
                }
            }
            if (breaker != null) {
                breaker.sendMessage(BaseMenu.colorizeItemText(
                        "&e[重工磨坊] 已將佇列中尚未消化完的 &f" + queueCopy + " 顆 &e壓縮圓石無損打包退還！"));
            }
        }

        saveAllAsync();
    }

    public boolean isUpgradeItemInHand(Player player) {
        ItemStack hand = player.getInventory().getItemInMainHand();
        SlimefunItem sf = SlimefunItem.getByItem(hand);
        return sf != null && CrushingUpgradeType.fromSlimefunId(sf.getId()) != null;
    }

    public void handleCoreInteract(Player player, Block block) {
        if (!enabled) {
            player.sendMessage(BaseMenu.colorizeItemText("&e[重工磨坊] 此系統目前已停用。"));
            return;
        }
        CrushingMillRecord rec = getMillAt(block);
        if (rec == null) {
            player.sendMessage(BaseMenu.colorizeItemText("&c[重工磨坊] 找不到此機組紀錄，請拆除後重新放置核心。"));
            return;
        }
        if (!canOperate(player, rec)) {
            player.sendMessage(BaseMenu.colorizeItemText("&c[重工磨坊] 你沒有權限操作這座磨坊。"));
            return;
        }
        if (player.getUniqueId().equals(rec.ownerUuid())) {
            rec.setOwnerName(player.getName());
        }

        // 手持升級模組右鍵核心直接快裝
        ItemStack hand = player.getInventory().getItemInMainHand();
        SlimefunItem heldSf = SlimefunItem.getByItem(hand);
        if (heldSf != null) {
            CrushingUpgradeType up = CrushingUpgradeType.fromSlimefunId(heldSf.getId());
            if (up != null) {
                installUpgrade(player, rec, up, true);
                return;
            }
        }

        validateRig(rec, block);
        rec.setLastCharge(slimefunRegistry.getCharge(block.getLocation()));
        openConsole(player, rec, false);
    }

    public void openConsole(Player player, CrushingMillRecord rec, boolean storagePage) {
        var bfm = plugin.getBedrockFormManager();
        if (!storagePage && bfm != null && bfm.openCrushingMillConsoleForm(player, rec.blockKey())) {
            return;
        }
        new CrushingMillMenu(plugin, this, player, rec, storagePage).open();
    }

    // ==================== 升級模組裝卸（嚴格防重複與防刷） ====================

    public boolean installUpgrade(Player player, CrushingMillRecord rec, CrushingUpgradeType type, boolean fromMainHand) {
        if (mills.get(rec.blockKey()) != rec || !canOperate(player, rec) || type == null || type == CrushingUpgradeType.NONE) {
            return false;
        }
        if (rec.hasUpgrade(type)) {
            player.sendMessage(BaseMenu.colorizeItemText("&e[重工磨坊] 已經安裝過相同的「" + type.displayName() + "&e」，不可重複安裝！"));
            return false;
        }
        int freeSlot = -1;
        for (int i = 0; i < CrushingMillModels.UPGRADE_SLOT_COUNT; i++) {
            if (rec.getUpgrade(i) == CrushingUpgradeType.NONE) {
                freeSlot = i;
                break;
            }
        }
        if (freeSlot < 0) {
            player.sendMessage(BaseMenu.colorizeItemText("&c[重工磨坊] 2 格升級槽皆已裝滿，請先點選卸下現有模組！"));
            return false;
        }
        if (player.getGameMode() != GameMode.CREATIVE) {
            if (fromMainHand) {
                ItemStack hand = player.getInventory().getItemInMainHand();
                SlimefunItem sf = SlimefunItem.getByItem(hand);
                if (sf == null || !type.slimefunId().equalsIgnoreCase(sf.getId()) || hand.getAmount() < 1) {
                    return false;
                }
                hand.setAmount(hand.getAmount() - 1);
            } else if (!consumeSlimefunItem(player, type.slimefunId(), 1)) {
                player.sendMessage(BaseMenu.colorizeItemText("&c[重工磨坊] 背包內找不到「" + type.displayName() + "&c」！"));
                return false;
            }
        }
        rec.setUpgrade(freeSlot, type);
        saveAllAsync();
        player.playSound(player.getLocation(), Sound.BLOCK_ANVIL_USE, 0.55f, 1.35f);
        player.sendMessage(BaseMenu.colorizeItemText("&a[重工磨坊] 已成功安裝「" + type.displayName() + "&a」至升級槽 #" + (freeSlot + 1) + "！"));
        return true;
    }

    public boolean removeUpgrade(Player player, CrushingMillRecord rec, int slot) {
        if (mills.get(rec.blockKey()) != rec || !canOperate(player, rec)) {
            return false;
        }
        CrushingUpgradeType cur = rec.getUpgrade(slot);
        if (cur == CrushingUpgradeType.NONE) return false;
        rec.setUpgrade(slot, CrushingUpgradeType.NONE);
        ItemStack refund = slimefunRegistry.createUpgradeItem(cur);
        if (refund != null) {
            giveOrDrop(player, refund, player.getLocation());
        }
        saveAllAsync();
        player.playSound(player.getLocation(), Sound.ENTITY_ITEM_PICKUP, 0.7f, 1.15f);
        player.sendMessage(BaseMenu.colorizeItemText("&e[重工磨坊] 已無損卸下「" + cur.displayName() + "&e」。"));
        return true;
    }

    public int collectAllOutputs(Player player, CrushingMillRecord rec) {
        if (mills.get(rec.blockKey()) != rec || !canOperate(player, rec)) return 0;
        int movedStacks = 0;
        for (int i = 0; i < CrushingMillModels.OUTPUT_SLOT_COUNT; i++) {
            ItemStack s = rec.outputSlots()[i];
            if (s == null || s.getType().isAir() || s.getAmount() <= 0) continue;
            rec.outputSlots()[i] = null;
            rec.markDirty();
            giveOrDrop(player, s.clone(), player.getLocation());
            movedStacks++;
        }
        if (movedStacks > 0) saveAllAsync();
        return movedStacks;
    }

    public void showRigDiagnostics(Player player, CrushingMillRecord rec) {
        World world = Bukkit.getWorld(rec.worldName());
        if (world == null) return;
        Block core = world.getBlockAt(rec.x(), rec.y(), rec.z());
        validateRig(rec, core);
        if (rec.rigErrorPos() != null) {
            BlockedPos err = rec.rigErrorPos();
            Particle.DustOptions red = new Particle.DustOptions(Color.fromRGB(255, 65, 65), 1.6f);
            player.spawnParticle(Particle.DUST, new Location(world, err.x() + 0.5, err.y() + 0.5, err.z() + 0.5),
                    24, 0.35, 0.35, 0.35, red);
            player.sendMessage(BaseMenu.colorizeItemText(
                    "&c[重工磨坊診斷] " + rec.rigError() + " &7（座標：" + err.x() + ", " + err.y() + ", " + err.z() + "，已標紅塵）"));
        } else {
            Particle.DustOptions green = new Particle.DustOptions(Color.fromRGB(70, 235, 115), 1.35f);
            player.spawnParticle(Particle.DUST, new Location(world, rec.x() + 0.5, rec.y() + 1.8, rec.z() + 0.5),
                    22, 1.2, 0.6, 1.2, green);
            player.sendMessage(BaseMenu.colorizeItemText("&a[重工磨坊診斷] ✔ 5×5×4 機座與雙齒輪空間完全合格！"));
        }
    }

    // ==================== 主排程（2-tick 視覺 + 10-tick 投料彈飛 + 20-tick 加工） ====================

    private void tickAll() {
        if (!enabled || mills.isEmpty()) return;
        loopCounter++;

        boolean doDropAndBounce = (loopCounter % DROP_AND_BOUNCE_DIVISOR == 0);
        boolean doProcess = (loopCounter % PROCESS_DIVISOR == 0);
        boolean doRigRecheck = (loopCounter % RIG_RECHECK_DIVISOR == 0);
        boolean doPeriodicSave = (loopCounter % SAVE_DIVISOR == 0);
        double visRadSq = visualRadiusBlocks * visualRadiusBlocks;
        boolean anyDirty = false;

        for (CrushingMillRecord rec : mills.values()) {
            World world = Bukkit.getWorld(rec.worldName());
            if (world == null || !world.isChunkLoaded(rec.x() >> 4, rec.z() >> 4)) {
                renderer.despawn(rec.blockKey());
                continue;
            }
            Block core = world.getBlockAt(rec.x(), rec.y(), rec.z());
            if (doRigRecheck) {
                validateRig(rec, core);
            }

            if (doDropAndBounce) {
                if (allowDropIntake && rec.isEnabled() && rec.rigError() == null) {
                    pullDroppedItemsInGap(rec, world);
                }
                if (allowGearBounce && rec.isEnabled() && rec.rigError() == null
                        && rec.status() != MillStatus.NO_POWER && rec.status() != MillStatus.DISABLED) {
                    bouncePlayersInGap(rec, world);
                }
            }

            if (doProcess) {
                processOneCycle(rec, core);
            }

            boolean hasViewer = hasPlayerWithin(world, rec.x() + 0.5, rec.y() + 1.5, rec.z() + 0.5, visRadSq);
            renderer.updateVisual(rec, world, hasViewer, allowAmbientEffects);

            if (rec.isDirty()) anyDirty = true;
        }

        if (doPeriodicSave && anyDirty) {
            saveAllAsync();
        }
    }

    private void validateRig(CrushingMillRecord rec, Block core) {
        CrushingMillStructure.RigValidationResult res = CrushingMillStructure.validateLiveRig(core, rec.facing());
        ModularMachineryManager mm = plugin.getModularMachineryManager();
        if (!res.valid()) {
            if (mm != null) mm.unbindCrusherHatches(rec.blockKey());
            rec.setRigError(res.errorMessage());
            rec.setRigErrorPos(res.errorPos());
            rec.setStatus(MillStatus.INVALID_RIG);
            return;
        }
        if (mm != null) {
            List<ModularHatchRecord> found = collectBaseModularHatches(core, mm);
            int parCount = 0;
            String ownerTag = "crusher:" + rec.blockKey();
            for (ModularHatchRecord h : found) {
                if (!h.canBindTo(ownerTag)) {
                    mm.unbindCrusherHatches(rec.blockKey());
                    rec.setRigError("Y-1 底座倉室已被另一座工廠獨占綁定（禁止共用倉室防刷物）");
                    rec.setRigErrorPos(new BlockedPos(h.x(), h.y(), h.z(), "底座倉室歸屬衝突"));
                    rec.setStatus(MillStatus.INVALID_RIG);
                    return;
                }
                if (h.kind() == HatchKind.PARALLEL_HATCH) parCount++;
            }
            if (parCount > ModularModels.MAX_PARALLEL_HATCHES) {
                mm.unbindCrusherHatches(rec.blockKey());
                rec.setRigError("底座並行控制倉最多限裝 1 個（目前 " + parCount + " 個）");
                rec.setRigErrorPos(null);
                rec.setStatus(MillStatus.INVALID_RIG);
                return;
            }
            mm.syncCrusherBoundHatches(rec.blockKey(), found);
        }
        rec.setRigError(null);
        rec.setRigErrorPos(null);
    }

    private List<ModularHatchRecord> collectBaseModularHatches(Block core, ModularMachineryManager mm) {
        List<ModularHatchRecord> found = new ArrayList<>();
        String wName = core.getWorld().getName();
        for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
                boolean isCenterCross = (dx == 0 && Math.abs(dz) <= 1) || (dz == 0 && Math.abs(dx) <= 1);
                boolean isMidEdge = (Math.abs(dx) == 2 && dz == 0) || (Math.abs(dz) == 2 && dx == 0);
                if (isCenterCross || isMidEdge) continue;
                if (Math.abs(dx) != 2 && Math.abs(dz) != 2) continue;
                Block b = core.getRelative(dx, -1, dz);
                String sfId = ModularStructureScanner.getSlimefunBlockId(b);
                if (ModularModels.resolveHatchSpec(sfId) != null) {
                    ModularHatchRecord h = mm.getHatch(ModularModels.blockKey(wName, b.getX(), b.getY(), b.getZ()));
                    if (h != null) found.add(h);
                }
            }
        }
        return found;
    }

    /**
     * 實景投料口吸取：嚴格只吸入「當前模式有合法配方（或合法壓縮圓石）」的掉落物，絕不誤吞玩家武器裝備或無關雜物！
     */
    private void pullDroppedItemsInGap(CrushingMillRecord rec, World world) {
        Location center = new Location(world, rec.x() + 0.5, rec.y() + 2.0, rec.z() + 0.5);
        Collection<Entity> nearby = world.getNearbyEntities(center, 1.35, 1.15, 1.35, e -> e instanceof Item);
        for (Entity ent : nearby) {
            if (!(ent instanceof Item itemEnt) || !itemEnt.isValid() || itemEnt.isDead()) continue;
            ItemStack stack = itemEnt.getItemStack();
            if (stack.getType().isAir() || stack.getAmount() <= 0) continue;
            if (!isAcceptedInput(stack, rec.mode())) continue;

            // 若為壓縮圓石（一條龍或單步皆可進佇列）→ 直接轉入持久化 pendingCobbleQueue！
            int compMult = getCompressedMultiplier(stack);
            if (compMult > 0) {
                int amt = stack.getAmount();
                rec.addPendingCobble((long) amt * compMult);
                itemEnt.remove();
                world.spawnParticle(Particle.CRIT, center, 8, 0.3, 0.2, 0.3, 0.05);
                continue;
            }

            ItemStack leftover = AgroMachineService.insertIntoSlotArray(rec.inputSlots(), stack);
            if (leftover == null || leftover.getAmount() <= 0) {
                itemEnt.remove();
                rec.markDirty();
            } else if (leftover.getAmount() < stack.getAmount()) {
                itemEnt.setItemStack(leftover);
                rec.markDirty();
            }
        }
    }

    /**
     * 趣味安全彈飛物理：玩家不小心跳進運作中雙齒輪夾縫時迸火花並安全彈出機台（0 傷害、0 掉裝、1.5 秒冷卻）。
     */
    private void bouncePlayersInGap(CrushingMillRecord rec, World world) {
        Location gap = new Location(world, rec.x() + 0.5, rec.y() + 1.65, rec.z() + 0.5);
        long now = System.currentTimeMillis();
        for (Player p : world.getPlayers()) {
            if (p.getGameMode() == GameMode.SPECTATOR || p.isFlying()) continue;
            Location pl = p.getLocation();
            if (Math.abs(pl.getX() - gap.getX()) <= 1.25
                    && Math.abs(pl.getZ() - gap.getZ()) <= 1.25
                    && pl.getY() >= rec.y() + 0.6 && pl.getY() <= rec.y() + 2.45) {
                Long last = bounceCooldowns.get(p.getUniqueId());
                if (last != null && now - last < BOUNCE_COOLDOWN_MS) continue;
                bounceCooldowns.put(p.getUniqueId(), now);

                Vector out = pl.toVector().subtract(gap.toVector()).setY(0);
                if (out.lengthSquared() < 0.01) {
                    out = new Vector(0.65, 0, 0.65);
                } else {
                    out.normalize().multiply(0.85);
                }
                out.setY(0.58);
                p.setVelocity(out);
                world.spawnParticle(Particle.FLAME, gap, 10, 0.35, 0.2, 0.35, 0.05);
                world.playSound(gap, Sound.ENTITY_IRON_GOLEM_HURT, 0.55f, 1.35f);
                p.sendActionBar(BaseMenu.colorizeItemText("&e⚙ 哎呀！巨型雙齒輪正在運轉，已被安全彈出進料口！"));
            }
        }
    }

    private void processOneCycle(CrushingMillRecord rec, Block core) {
        if (!rec.isEnabled()) {
            rec.setStatus(MillStatus.DISABLED);
            return;
        }
        if (rec.rigError() != null) {
            rec.setStatus(MillStatus.INVALID_RIG);
            return;
        }

        // 1. 先嘗試把內建輸出槽的成品推送至底部 (Y-2) 或底層四周緊貼箱子（不偷推給進料箱）
        flushOutputsToAdjacentContainers(rec, core);
        // 2. 再從頂部進料口上方 (Y+2/Y+3) 的箱子／木桶自動吸取合法原料（兼容 Networks / SlimeAE / FluffyMachines）
        pullInputsFromTopContainers(rec, core);

        // 2B. 模塊化倉室接軌（若 Y-1 底座鑲嵌了輸入／輸出／能源／並行倉）
        ModularMachineryManager mm = plugin.getModularMachineryManager();
        List<ModularHatchRecord> boundEnergyHatches = List.of();
        int modularParallelMult = 1;
        if (mm != null) {
            List<ModularHatchRecord> baseHatches = collectBaseModularHatches(core, mm);
            List<ModularHatchRecord> eList = new ArrayList<>();
            for (ModularHatchRecord h : baseHatches) {
                switch (h.kind()) {
                    case INPUT_BUS, ME_INPUT_HATCH -> {
                        if (h.kind() == HatchKind.INPUT_BUS) {
                            mm.pullAdjacentStorageIntoBus(h, core.getWorld(), 16);
                        }
                        pullFromModularInputBus(rec, h);
                    }
                    case OUTPUT_BUS, ME_OUTPUT_HATCH -> {
                        pushOutputsToModularOutputBus(rec, h);
                        mm.pushBusToAdjacentStorage(h, core.getWorld());
                    }
                    case ENERGY_HATCH -> eList.add(h);
                    case PARALLEL_HATCH -> modularParallelMult = Math.max(modularParallelMult, h.tier().parallelMultiplier());
                    default -> { }
                }
            }
            boundEnergyHatches = eList;
        }

        boolean hasOverclock = rec.hasUpgrade(CrushingUpgradeType.OVERCLOCK);
        boolean hasFortune = rec.hasUpgrade(CrushingUpgradeType.FORTUNE);
        boolean hasSmelter = rec.hasUpgrade(CrushingUpgradeType.SMELTER);

        int combinedMult = ModularModels.computeCrushingCombinedMultiplier(hasOverclock, modularParallelMult);
        int batchLimit = (modularParallelMult > 1)
                ? (4 * combinedMult)
                : CrushingRecipeCatalog.computeBatchSize(hasOverclock);
        int baseEnergyPerUnit = CrushingRecipeCatalog.computeEnergyPerUnit(
                rec.mode(), hasOverclock, hasFortune, hasSmelter, energyMultiplier);
        int energyPerUnit = (modularParallelMult > 1)
                ? Math.max(baseEnergyPerUnit, (int) Math.round(baseEnergyPerUnit * (ModularModels.computeParallelEnergyFactor(modularParallelMult) / modularParallelMult)))
                : baseEnergyPerUnit;

        int coreCharge = slimefunRegistry.getCharge(core.getLocation());
        int hatchCharge = 0;
        if (mm != null) {
            for (ModularHatchRecord eh : boundEnergyHatches) {
                hatchCharge += mm.getEnergyHatchCharge(eh);
            }
        }
        int charge = coreCharge + hatchCharge;
        rec.setLastCharge(charge);

        // 先檢查是否有待處理原料（壓縮佇列或進料槽）
        boolean hasWork = rec.pendingCobbleQueue() > 0L || findFirstProcessableSlot(rec) >= 0;
        if (!hasWork) {
            // 有電待命空轉（不扣電），沒電才標 NO_POWER
            rec.setStatus(charge >= energyPerUnit ? MillStatus.IDLE : MillStatus.NO_POWER);
            return;
        }

        if (charge < energyPerUnit) {
            rec.setStatus(MillStatus.NO_POWER);
            return;
        }

        if (!hasFreeOutputHeadroom(rec.outputSlots())) {
            rec.setStatus(MillStatus.OUTPUT_FULL);
            return;
        }

        int processedThisCycle = 0;
        int energySpent = 0;
        ItemStack lastVisual = null;
        ThreadLocalRandom rng = ThreadLocalRandom.current();

        // A. 優先消化持久化壓縮圓石分批佇列（避免單次噴 729 個撐爆箱子！）
        if (rec.pendingCobbleQueue() > 0L) {
            ResolvedCrush cobbleRecipe = CrushingRecipeCatalog.resolveRecipe(
                    null, Material.COBBLESTONE,
                    rec.mode() == CrushingMode.ORE_PIPELINE ? CrushingMode.ORE_PIPELINE : rec.mode(),
                    addonBridge.oreCrusherRecipes(), addonBridge.grindStoneRecipes()
            );
            if (cobbleRecipe != null) {
                while (processedThisCycle < batchLimit
                        && rec.pendingCobbleQueue() > 0L
                        && (charge - energySpent) >= energyPerUnit
                        && hasFreeOutputHeadroom(rec.outputSlots())) {
                    List<OutputToken> rolled = CrushingRecipeCatalog.rollOutputsForSingleUnit(
                            cobbleRecipe, hasFortune, hasSmelter, addonBridge.dynamicDustToIngot(), rng);
                    if (!deliverAllOutputs(rec, core, rolled)) {
                        rec.setStatus(MillStatus.OUTPUT_FULL);
                        break;
                    }
                    rec.setPendingCobbleQueue(rec.pendingCobbleQueue() - 1L);
                    energySpent += energyPerUnit;
                    processedThisCycle++;
                    lastVisual = new ItemStack(Material.COBBLESTONE);
                }
            }
        }

        // B. 消化 18 格進料槽
        while (processedThisCycle < batchLimit
                && (charge - energySpent) >= energyPerUnit
                && hasFreeOutputHeadroom(rec.outputSlots())) {
            int slotIdx = findFirstProcessableSlot(rec);
            if (slotIdx < 0) break;

            ItemStack inStack = rec.inputSlots()[slotIdx];
            int compMult = getCompressedMultiplier(inStack);
            if (compMult > 0) {
                // 把壓縮圓石拆入持久化佇列，本輪後續或下輪平滑分批消化
                inStack.setAmount(inStack.getAmount() - 1);
                if (inStack.getAmount() <= 0) rec.inputSlots()[slotIdx] = null;
                rec.addPendingCobble(compMult);
                rec.markDirty();
                break;
            }

            SlimefunItem inSf = SlimefunItem.getByItem(inStack);
            ResolvedCrush recipe = CrushingRecipeCatalog.resolveRecipe(
                    inSf != null ? inSf.getId() : null,
                    inStack.getType(),
                    rec.mode(),
                    addonBridge.oreCrusherRecipes(),
                    addonBridge.grindStoneRecipes()
            );
            if (recipe == null) break;

            List<OutputToken> rolled = CrushingRecipeCatalog.rollOutputsForSingleUnit(
                    recipe, hasFortune, hasSmelter, addonBridge.dynamicDustToIngot(), rng);
            if (!deliverAllOutputs(rec, core, rolled)) {
                rec.setStatus(MillStatus.OUTPUT_FULL);
                break;
            }

            lastVisual = inStack.clone();
            lastVisual.setAmount(1);
            inStack.setAmount(inStack.getAmount() - 1);
            if (inStack.getAmount() <= 0) {
                rec.inputSlots()[slotIdx] = null;
            }
            energySpent += energyPerUnit;
            processedThisCycle++;
        }

        if (energySpent > 0) {
            int fromCore = Math.min(coreCharge, energySpent);
            if (fromCore > 0) {
                slimefunRegistry.removeCharge(core.getLocation(), fromCore);
            }
            int fromHatches = energySpent - fromCore;
            if (fromHatches > 0 && mm != null && !boundEnergyHatches.isEmpty()) {
                mm.drawEnergyFromHatches(boundEnergyHatches, fromHatches);
            }
            rec.setLastCharge(Math.max(0, charge - energySpent));
        }

        if (processedThisCycle > 0) {
            rec.addTotalProcessed(processedThisCycle);
            rec.markActiveVisual(lastVisual, 1300L);
            rec.setStatus(MillStatus.CRUSHING);
        } else if (rec.status() != MillStatus.OUTPUT_FULL) {
            rec.setStatus(rec.lastCharge() >= energyPerUnit ? MillStatus.IDLE : MillStatus.NO_POWER);
        }
    }

    private void pullFromModularInputBus(CrushingMillRecord rec, ModularHatchRecord inputBus) {
        ItemStack[] busSlots = inputBus.itemSlots();
        for (int i = 0; i < busSlots.length; i++) {
            ItemStack cur = busSlots[i];
            if (cur == null || cur.getType().isAir() || cur.getAmount() <= 0) continue;
            if (!isAcceptedInput(cur, rec.mode())) continue;
            int compMult = getCompressedMultiplier(cur);
            if (compMult > 0) {
                if (rec.pendingCobbleQueue() < 50_000L) {
                    rec.addPendingCobble(compMult);
                    int left = cur.getAmount() - 1;
                    busSlots[i] = left <= 0 ? null : cur.asQuantity(left);
                    inputBus.markDirty();
                    rec.markDirty();
                }
                continue;
            }
            ItemStack rem = AgroMachineService.insertIntoSlotArray(rec.inputSlots(), cur);
            if (rem == null || rem.getType().isAir() || rem.getAmount() <= 0) {
                busSlots[i] = null;
                inputBus.markDirty();
                rec.markDirty();
            } else if (rem.getAmount() < cur.getAmount()) {
                busSlots[i] = rem;
                inputBus.markDirty();
                rec.markDirty();
            }
        }
    }

    private void pushOutputsToModularOutputBus(CrushingMillRecord rec, ModularHatchRecord outputBus) {
        ItemStack[] outs = rec.outputSlots();
        for (int i = 0; i < outs.length; i++) {
            ItemStack cur = outs[i];
            if (cur == null || cur.getType().isAir() || cur.getAmount() <= 0) continue;
            ItemStack rem = AgroMachineService.insertIntoSlotArray(outputBus.itemSlots(), cur);
            if (rem == null || rem.getType().isAir() || rem.getAmount() <= 0) {
                outs[i] = null;
                outputBus.markDirty();
                rec.markDirty();
            } else if (rem.getAmount() < cur.getAmount()) {
                outs[i] = rem;
                outputBus.markDirty();
                rec.markDirty();
            }
        }
    }

    private int findFirstProcessableSlot(CrushingMillRecord rec) {
        ItemStack[] inputs = rec.inputSlots();
        for (int i = 0; i < inputs.length; i++) {
            ItemStack s = inputs[i];
            if (s == null || s.getType().isAir() || s.getAmount() <= 0) continue;
            if (isAcceptedInput(s, rec.mode())) {
                return i;
            }
        }
        return -1;
    }

    public boolean isAcceptedInput(@Nullable ItemStack stack, CrushingMode mode) {
        if (stack == null || stack.getType().isAir() || stack.getAmount() <= 0) return false;
        if (getCompressedMultiplier(stack) > 0) return true;
        SlimefunItem sf = SlimefunItem.getByItem(stack);
        // 絕不誤吞帶有自訂裝備附魔／工具的物品（除非它本身是明確註冊的 Slimefun 配方輸入）
        if (sf == null && stack.hasItemMeta() && (stack.getItemMeta().hasEnchants() || stack.getItemMeta().hasDisplayName())) {
            return false;
        }
        return CrushingRecipeCatalog.resolveRecipe(
                sf != null ? sf.getId() : null,
                stack.getType(),
                mode,
                addonBridge.oreCrusherRecipes(),
                addonBridge.grindStoneRecipes()
        ) != null;
    }

    private int getCompressedMultiplier(ItemStack stack) {
        SlimefunItem sf = SlimefunItem.getByItem(stack);
        return sf != null ? addonBridge.getCompressedCobbleMultiplier(sf.getId()) : 0;
    }

    private boolean deliverAllOutputs(CrushingMillRecord rec, Block core, List<OutputToken> tokens) {
        List<ItemStack> stacks = new ArrayList<>(tokens.size());
        for (OutputToken tok : tokens) {
            ItemStack item = addonBridge.createOutputItem(tok);
            if (item != null && !item.getType().isAir() && item.getAmount() > 0) {
                stacks.add(item);
            }
        }
        if (stacks.isEmpty()) return true;

        for (ItemStack item : stacks) {
            ItemStack rem = pushToOutputContainers(rec, core, item);
            if (rem != null && !rem.getType().isAir() && rem.getAmount() > 0) {
                ItemStack overflow = AgroMachineService.insertIntoSlotArray(rec.outputSlots(), rem);
                rec.markDirty();
                if (overflow != null && overflow.getAmount() > 0) {
                    return false;
                }
            }
        }
        return true;
    }

    /**
     * 從頂部進料口上方（Y+2 與 Y+3）的箱子／木桶／蓬鬆大木桶／無盡儲存單元／Networks 量子儲存／黏液多格箱自動吸取合法原料。
     */
    private void pullInputsFromTopContainers(CrushingMillRecord rec, Block core) {
        final int[] pullBudget = {rec.hasUpgrade(CrushingUpgradeType.OVERCLOCK) ? 24 : 8};
        for (int dy : new int[]{2, 3}) {
            if (pullBudget[0] <= 0) break;
            Block top = core.getRelative(0, dy, 0);
            if (!canAccessContainer(rec, top)) continue;

            com.kubryan.sfutilitybridge.storage.AdjacentStorageBridge.pullFromBlock(
                    plugin,
                    top,
                    template -> {
                        if (pullBudget[0] <= 0 || !isAcceptedInput(template, rec.mode())) {
                            return 0;
                        }
                        int compMult = getCompressedMultiplier(template);
                        if (compMult > 0) {
                            return rec.pendingCobbleQueue() < 50_000L ? 1 : 0;
                        }
                        return pullBudget[0];
                    },
                    pulled -> {
                        int compMult = getCompressedMultiplier(pulled);
                        if (compMult > 0) {
                            if (rec.pendingCobbleQueue() < 50_000L) {
                                rec.addPendingCobble(compMult);
                                pullBudget[0] = 0;
                                rec.markDirty();
                                if (pulled.getAmount() > 1) {
                                    ItemStack rem = pulled.clone();
                                    rem.setAmount(pulled.getAmount() - 1);
                                    return rem;
                                }
                                return null;
                            }
                            return pulled;
                        }
                        ItemStack leftover = AgroMachineService.insertIntoSlotArray(rec.inputSlots(), pulled);
                        int taken = pulled.getAmount() - (leftover != null ? leftover.getAmount() : 0);
                        if (taken > 0) {
                            pullBudget[0] = Math.max(0, pullBudget[0] - taken);
                            rec.markDirty();
                        }
                        return leftover;
                    }
            );
        }
    }

    private void flushOutputsToAdjacentContainers(CrushingMillRecord rec, Block core) {
        ItemStack[] outs = rec.outputSlots();
        for (int i = 0; i < outs.length; i++) {
            ItemStack s = outs[i];
            if (s == null || s.getType().isAir() || s.getAmount() <= 0) continue;
            ItemStack rem = pushToOutputContainers(rec, core, s.clone());
            if (rem == null || rem.getType().isAir() || rem.getAmount() <= 0) {
                outs[i] = null;
                rec.markDirty();
            } else if (rem.getAmount() < s.getAmount()) {
                outs[i] = rem;
                rec.markDirty();
            }
        }
    }

    /**
     * 優先推送成品至「正下方（Y-2）」以及「底盤四周緊貼（Y-1 外側，dx=±3 或 dz=±3）」的
     * 原版箱／木桶／蓬鬆大木桶／無盡儲存單元／Networks 量子儲存／黏液多格箱，絕不碰頂部進料箱。
     */
    private @Nullable ItemStack pushToOutputContainers(CrushingMillRecord rec, Block core, ItemStack item) {
        int[][] offsets = {
                {0, -2, 0},
                {0, -1, 3}, {0, -1, -3}, {3, -1, 0}, {-3, -1, 0},
                {0, 0, 1}, {0, 0, -1}, {1, 0, 0}, {-1, 0, 0}
        };
        List<Block> candidates = new ArrayList<>(offsets.length);
        for (int[] off : offsets) {
            candidates.add(core.getRelative(off[0], off[1], off[2]));
        }
        return com.kubryan.sfutilitybridge.storage.AdjacentStorageBridge.pushToBlocks(
                plugin,
                candidates,
                item,
                b -> canAccessContainer(rec, b),
                true
        );
    }

    private boolean canAccessContainer(CrushingMillRecord rec, Block containerBlock) {
        ClaimManager cm = plugin.getClaimManager();
        if (cm == null || !cm.settings().isEnabled()) return true;
        Claim claim = cm.getClaimAt(containerBlock.getLocation());
        if (claim == null) return true;
        if (claim.owner().equals(rec.ownerUuid())) return true;
        Player ownerOnline = Bukkit.getPlayer(rec.ownerUuid());
        if (ownerOnline != null) {
            return cm.flagResolver().isAllowed(ownerOnline, claim, LandFlag.CONTAINER);
        }
        return claim.getPlayerFlag(rec.ownerUuid(), LandFlag.CONTAINER) == com.kubryan.sfutilitybridge.land.FlagState.ALLOW
                || claim.getClaimFlag(LandFlag.CONTAINER) == com.kubryan.sfutilitybridge.land.FlagState.ALLOW;
    }

    private static boolean isVanillaStorageBlock(Material mat) {
        return mat == Material.CHEST || mat == Material.TRAPPED_CHEST || mat == Material.BARREL;
    }

    private static boolean hasFreeOutputHeadroom(ItemStack[] outputs) {
        for (ItemStack s : outputs) {
            if (s == null || s.getType().isAir() || s.getAmount() < Math.max(1, s.getMaxStackSize() - 4)) {
                return true;
            }
        }
        return false;
    }

    private static boolean hasPlayerWithin(World world, double x, double y, double z, double radSq) {
        for (Player p : world.getPlayers()) {
            Location loc = p.getLocation();
            double dx = loc.getX() - x;
            double dy = loc.getY() - y;
            double dz = loc.getZ() - z;
            if (dx * dx + dy * dy + dz * dz <= radSq) {
                return true;
            }
        }
        return false;
    }

    // ==================== 防爆保護與通用輔助 ====================

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onEntityExplode(EntityExplodeEvent event) {
        event.blockList().removeIf(b -> getMillAt(b) != null);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBlockExplode(BlockExplodeEvent event) {
        event.blockList().removeIf(b -> getMillAt(b) != null);
    }

    public int cleanupOrphanEntities() {
        return renderer.sweepTaggedEntitiesInAllWorlds();
    }

    public void saveAllAsync() {
        for (CrushingMillRecord r : mills.values()) r.clearDirty();
        repository.saveAllAsync(mills.values());
    }

    private static boolean consumeSlimefunItem(Player player, String sfId, int amount) {
        if (sfId == null) return false;
        ItemStack[] contents = player.getInventory().getContents();
        int found = 0;
        for (ItemStack s : contents) {
            if (s == null || s.getType().isAir()) continue;
            SlimefunItem sf = SlimefunItem.getByItem(s);
            if (sf != null && sfId.equalsIgnoreCase(sf.getId())) {
                found += s.getAmount();
            }
        }
        if (found < amount) return false;
        int need = amount;
        for (int i = 0; i < contents.length && need > 0; i++) {
            ItemStack s = contents[i];
            if (s == null || s.getType().isAir()) continue;
            SlimefunItem sf = SlimefunItem.getByItem(s);
            if (sf != null && sfId.equalsIgnoreCase(sf.getId())) {
                int take = Math.min(need, s.getAmount());
                s.setAmount(s.getAmount() - take);
                if (s.getAmount() <= 0) player.getInventory().setItem(i, null);
                need -= take;
            }
        }
        return true;
    }

    private static void giveOrDrop(@Nullable Player player, ItemStack item, Location fallback) {
        if (item == null || item.getType().isAir() || item.getAmount() <= 0) return;
        if (player != null && player.isOnline()) {
            HashMap<Integer, ItemStack> overflow = player.getInventory().addItem(item);
            for (ItemStack left : overflow.values()) {
                if (fallback.getWorld() != null) {
                    fallback.getWorld().dropItemNaturally(fallback, left);
                }
            }
        } else if (fallback.getWorld() != null) {
            fallback.getWorld().dropItemNaturally(fallback, item);
        }
    }
}
