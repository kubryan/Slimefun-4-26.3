package com.kubryan.sfutilitybridge.modular;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.farm.AgroMachineService;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import com.kubryan.sfutilitybridge.land.Claim;
import com.kubryan.sfutilitybridge.land.ClaimManager;
import com.kubryan.sfutilitybridge.land.LandFlag;
import com.kubryan.sfutilitybridge.modular.ModularModels.BlockPos;
import com.kubryan.sfutilitybridge.modular.ModularModels.FluidType;
import com.kubryan.sfutilitybridge.modular.ModularModels.HatchKind;
import com.kubryan.sfutilitybridge.modular.ModularModels.HatchTier;
import com.kubryan.sfutilitybridge.modular.ModularModels.MachineFacing;
import com.kubryan.sfutilitybridge.modular.ModularModels.MachineStatus;
import com.kubryan.sfutilitybridge.modular.ModularModels.MachineType;
import com.kubryan.sfutilitybridge.modular.ModularModels.ModularMachineRecord;
import com.kubryan.sfutilitybridge.modular.ModularModels.RecipeMemorySlot;
import com.kubryan.sfutilitybridge.modular.ModularRecipeBridge.IngredientReq;
import com.kubryan.sfutilitybridge.modular.ModularRecipeBridge.ModularRecipe;
import com.kubryan.sfutilitybridge.modular.ModularStructureScanner.ScanResult;
import com.kubryan.sfutilitybridge.module.BridgeModule;
import com.kubryan.sfutilitybridge.slimeae.SlimeAEBridge;
import com.kubryan.sfutilitybridge.storage.AdjacentStorageBridge;
import io.github.thebusybiscuit.slimefun4.api.items.SlimefunItem;
import me.mrCookieSlime.Slimefun.api.BlockStorage;
import me.mrCookieSlime.Slimefun.api.inventory.BlockMenu;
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
import org.bukkit.block.BlockFace;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.PotionMeta;
import org.bukkit.potion.PotionType;
import org.bukkit.scheduler.BukkitTask;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

/**
 * SFU 模塊化工業機械系統總控（{@link BridgeModule} id = {@code "modular-machinery"}）：
 * <ul>
 *     <li>統一管理共用 5 類 15 款通用倉室與 2 座全新旗艦機台（多擴充自動組裝線、工業煉金與發酵蒸餾槽），並提供重型雙齒輪粉碎磨坊倉室共掛橋接 API。</li>
 *     <li>嚴格防刷物：單主倉室獨占鎖、原子扣料與緩衝輸出、拆機先移除紀錄並強制關閉所有開啟 GUI 後才安全掉落。</li>
 *     <li>效能友善：倉室零獨立 Tick，僅控制器每 20 ticks 結算加工與相鄰容器橋接，3D 視覺於 48 格無人時自動休眠。</li>
 * </ul>
 */
public final class ModularMachineryManager implements Listener, BridgeModule {

    private static final long VISUAL_TICK_PERIOD = 2L;
    private static final long LOGIC_DIVISOR = 10L;   // 20 ticks (1s)
    private static final long RESCAN_DIVISOR = 30L;  // 60 ticks (3s)
    private static final long SAVE_DIVISOR = 600L;   // 1200 ticks (60s，減少 SQLite WAL 寫入放大)

    private static final BlockFace[] ADJACENT_FACES = {
            BlockFace.UP, BlockFace.DOWN, BlockFace.NORTH, BlockFace.SOUTH, BlockFace.EAST, BlockFace.WEST
    };

    private final SFUtilityBridge plugin;
    private final ModularRepository repository;
    private final ModularSlimefunRegistry slimefunRegistry;
    private final ModularRecipeBridge recipeBridge;
    private final ModularDisplayRenderer renderer;

    private final Map<String, ModularMachineRecord> machines = new ConcurrentHashMap<>();
    private final Map<String, ModularHatchRecord> hatches = new ConcurrentHashMap<>();
    /** 紀錄由 SlimeAE ME 樣板聯動倉觸發的進行中作業目標倉室（完工後優先寫回其 WITHDRAW 槽供 CookingAllocator 回收） */
    private final Map<String, String> activePatternTargetByMachine = new ConcurrentHashMap<>();

    private volatile boolean enabled = true;
    private volatile int maxPerPlayerPerType = 4;
    private volatile double energyMultiplier = 1.0;
    private volatile double durationMultiplier = 1.0;
    private volatile double visualRadiusBlocks = 48.0;
    private volatile boolean allowAmbientEffects = true;
    private volatile boolean assemblyEnforceResearch = true;
    private volatile boolean assemblyAllowVanilla = true;
    private volatile boolean assemblyAllowAddonCore = true;
    private volatile boolean assemblyAllowElectricCore = true;
    private volatile boolean alchemyEnforceResearch = true;
    private volatile boolean blastEnforceResearch = true;
    private volatile int blastLavaBoostMbPerBatch = ModularModels.DEFAULT_LAVA_BOOST_MB_PER_BATCH;
    private volatile int washerWaterMbPerBatch = ModularModels.DEFAULT_WASHER_WATER_MB_PER_BATCH;
    private volatile int washerBaseEnergyPerSec = 120;
    private volatile int washerBaseSeconds = 3;
    private volatile int greenhouseWaterMbPerPlant = ModularModels.DEFAULT_GREENHOUSE_WATER_MB_PER_PLANT;
    private volatile boolean greenhouseAllowVanilla = true;
    private volatile Set<String> soulSimulatorExtraBannedMobs = Set.of();
    private volatile boolean resourcePackShellEnabled = true;
    private volatile boolean resourcePackShellForceJava = false;
    private volatile boolean resourcePackFormationFx = true;

    private BukkitTask mainTask;
    private long loopCounter = 0L;

    public ModularMachineryManager(SFUtilityBridge plugin) {
        this.plugin = plugin;
        NamespacedKey tagKey = new NamespacedKey(plugin, "sfu_modular_entity");
        this.repository = new ModularRepository(plugin, plugin.getDatabaseManager());
        this.slimefunRegistry = new ModularSlimefunRegistry(plugin, this);
        this.recipeBridge = new ModularRecipeBridge(plugin);
        this.renderer = new ModularDisplayRenderer(plugin, tagKey);
        reload();
    }

    @Override
    public String id() { return "modular-machinery"; }

    @Override
    public String displayName() { return "模塊化工業機械系統"; }

    public boolean isFeatureEnabled() { return enabled; }
    public int getMaxPerPlayerPerType() { return maxPerPlayerPerType; }
    public double getEnergyMultiplier() { return energyMultiplier; }
    public double getDurationMultiplier() { return durationMultiplier; }
    public boolean isAssemblyEnforceResearch() { return assemblyEnforceResearch; }
    public boolean isAlchemyEnforceResearch() { return alchemyEnforceResearch; }
    public boolean isBlastEnforceResearch() { return blastEnforceResearch; }
    public int getBlastLavaBoostMbPerBatch() { return blastLavaBoostMbPerBatch; }
    public int getWasherWaterMbPerBatch() { return washerWaterMbPerBatch; }
    public int getWasherBaseEnergyPerSec() { return washerBaseEnergyPerSec; }
    public int getWasherBaseSeconds() { return washerBaseSeconds; }
    public int getGreenhouseWaterMbPerPlant() { return greenhouseWaterMbPerPlant; }
    public boolean isGreenhouseAllowVanilla() { return greenhouseAllowVanilla; }
    public Set<String> getSoulSimulatorExtraBannedMobs() { return soulSimulatorExtraBannedMobs; }
    public boolean isEnforceResearchFor(MachineType type) {
        return switch (type) {
            case ASSEMBLY_LINE -> assemblyEnforceResearch;
            case ALCHEMY_VAT -> alchemyEnforceResearch;
            case BLAST_FURNACE -> blastEnforceResearch;
            case ORE_WASHER, HYDROPONIC_GREENHOUSE, SOUL_SIMULATOR -> false;
        };
    }
    public ModularRecipeBridge recipeBridge() { return recipeBridge; }
    public ModularSlimefunRegistry slimefunRegistry() { return slimefunRegistry; }

    public Collection<ModularMachineRecord> getAllMachines() { return machines.values(); }
    public Collection<ModularHatchRecord> getAllHatches() { return hatches.values(); }
    public @Nullable ModularMachineRecord getMachine(String blockKey) { return machines.get(blockKey); }
    public @Nullable ModularHatchRecord getHatch(String blockKey) { return hatches.get(blockKey); }

    public List<ModularMachineRecord> getMachinesByOwner(UUID ownerUuid) {
        List<ModularMachineRecord> out = new ArrayList<>();
        for (ModularMachineRecord r : machines.values()) {
            if (r.ownerUuid().equals(ownerUuid)) out.add(r);
        }
        return out;
    }

    public void initializeDatabase() {
        repository.initialize();
        ModularRepository.LoadedData data = repository.loadAllSync();
        machines.clear();
        hatches.clear();
        for (ModularMachineRecord m : data.machines()) {
            machines.put(m.blockKey(), m);
        }
        for (ModularHatchRecord h : data.hatches()) {
            hatches.put(h.blockKey(), h);
        }
        plugin.getLogger().info("[ModularMachinery] 已載入 " + machines.size() + " 座模塊化控制器與 " + hatches.size() + " 座通用倉室。");
    }

    public void registerSlimefunItems() {
        slimefunRegistry.register();
    }

    @Override
    public void reload() {
        var cfg = plugin.getConfig();
        boolean wasEnabled = this.enabled;
        this.enabled = cfg.getBoolean("modular-machinery.enabled", true);
        this.maxPerPlayerPerType = Math.clamp(cfg.getInt("modular-machinery.max-per-player-per-type", 4), 1, 32);
        this.energyMultiplier = Math.clamp(cfg.getDouble("modular-machinery.energy-multiplier", 1.0), 0.25, 4.0);
        this.durationMultiplier = Math.clamp(cfg.getDouble("modular-machinery.duration-multiplier", 1.0), 0.25, 4.0);
        this.visualRadiusBlocks = Math.clamp(cfg.getDouble("modular-machinery.visual-active-radius", 48.0), 16.0, 96.0);
        this.allowAmbientEffects = cfg.getBoolean("modular-machinery.ambient-effects", true);
        this.assemblyEnforceResearch = cfg.getBoolean("modular-machinery.assembly.enforce-research", true);
        this.assemblyAllowVanilla = cfg.getBoolean("modular-machinery.assembly.allow-vanilla-workbench", true);
        this.assemblyAllowAddonCore = cfg.getBoolean("modular-machinery.assembly.allow-addon-single-block-cores", true);
        this.assemblyAllowElectricCore = cfg.getBoolean("modular-machinery.assembly.allow-electric-machine-cores", true);
        this.alchemyEnforceResearch = cfg.getBoolean("modular-machinery.alchemy.enforce-research", true);
        this.blastEnforceResearch = cfg.getBoolean("modular-machinery.blast-furnace.enforce-research", true);
        this.blastLavaBoostMbPerBatch = Math.clamp(cfg.getInt("modular-machinery.blast-furnace.lava-boost-mb-per-batch", ModularModels.DEFAULT_LAVA_BOOST_MB_PER_BATCH), 10, 2000);
        this.washerWaterMbPerBatch = Math.clamp(cfg.getInt("modular-machinery.ore-washer.water-mb-per-batch", ModularModels.DEFAULT_WASHER_WATER_MB_PER_BATCH), 10, 1000);
        this.washerBaseEnergyPerSec = Math.clamp(cfg.getInt("modular-machinery.ore-washer.base-energy-per-sec", 120), 64, 5000);
        this.washerBaseSeconds = Math.clamp(cfg.getInt("modular-machinery.ore-washer.base-seconds", 3), 1, 30);
        this.greenhouseWaterMbPerPlant = Math.clamp(cfg.getInt("modular-machinery.hydroponic-greenhouse.water-mb-per-plant", ModularModels.DEFAULT_GREENHOUSE_WATER_MB_PER_PLANT), 10, 2000);
        this.greenhouseAllowVanilla = cfg.getBoolean("modular-machinery.hydroponic-greenhouse.allow-vanilla-crops", true);
        Set<String> banned = new HashSet<>();
        for (String mob : cfg.getStringList("modular-machinery.soul-simulator.banned-mobs")) {
            if (mob != null && !mob.isBlank()) banned.add(mob.trim().toUpperCase(Locale.ROOT));
        }
        this.soulSimulatorExtraBannedMobs = Set.copyOf(banned);
        this.resourcePackShellEnabled = cfg.getBoolean("modular-machinery.resourcepack-shell.enabled", true);
        this.resourcePackShellForceJava = cfg.getBoolean("modular-machinery.resourcepack-shell.force-show-java", false);
        this.resourcePackFormationFx = cfg.getBoolean("modular-machinery.resourcepack-shell.formation-fx", true);

        if (plugin.isEnabled()) {
            recipeBridge.rebuildFromRegistry();
        }
        if (!this.enabled) {
            stop();
            renderer.despawnAll();
        } else if (!wasEnabled || (this.mainTask == null && plugin.isEnabled())) {
            start();
        }
    }

    public void start() {
        stop();
        if (!enabled) return;
        renderer.sweepTaggedEntitiesInAllWorlds();
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (enabled && plugin.isEnabled()) {
                recipeBridge.rebuildFromRegistry();
            }
        }, 45L);
        this.mainTask = Bukkit.getScheduler().runTaskTimer(plugin, this::tickAll, 14L, VISUAL_TICK_PERIOD);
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
        renderer.sweepTaggedEntitiesInAllWorlds();
        repository.saveAllSync(machines.values(), hatches.values());
    }

    public void saveAllAsync() {
        repository.saveAllAsync(machines.values(), hatches.values());
    }

    public int cleanupOrphanEntities() {
        renderer.despawnAll();
        return renderer.sweepTaggedEntitiesInAllWorlds();
    }

    // ===== 權限與領地檢查 =====

    public boolean canOperate(Player player, UUID ownerUuid, Location loc) {
        if (player == null) return false;
        if (player.isOp() || player.hasPermission("sfutilitybridge.modular.bypass")) return true;
        if (ownerUuid.equals(player.getUniqueId())) return true;
        ClaimManager cm = plugin.getClaimManager();
        if (cm != null && cm.settings().isEnabled() && loc != null) {
            Claim claim = cm.getClaimAt(loc);
            if (claim != null) {
                return cm.flagResolver().isAllowed(player, claim, LandFlag.SF_MACHINE_USE);
            }
        }
        return false;
    }

    public boolean canPlaceController(Player player, Block block, MachineType type) {
        if (!enabled) {
            player.sendMessage(BaseMenu.colorizeItemText("&c[模塊化工廠] 系統目前已停用。"));
            return false;
        }
        ClaimManager cm = plugin.getClaimManager();
        if (cm != null && cm.settings().isEnabled()) {
            Claim claim = cm.getClaimAt(block.getLocation());
            if (claim != null && !cm.flagResolver().isAllowed(player, claim, LandFlag.BUILD)) {
                player.sendMessage(BaseMenu.colorizeItemText("&c你沒有此處領地的建造權限。"));
                return false;
            }
        }
        if (!player.isOp() && !player.hasPermission("sfutilitybridge.modular.bypass")) {
            long count = machines.values().stream()
                    .filter(m -> m.ownerUuid().equals(player.getUniqueId()) && m.machineType() == type)
                    .count();
            if (count >= maxPerPlayerPerType) {
                player.sendMessage(BaseMenu.colorizeItemText("&c[模塊化工廠] 你已達到「" + type.displayName()
                        + "」數量上限（" + count + "/" + maxPerPlayerPerType + "）。"));
                return false;
            }
        }
        return true;
    }

    public void handleControllerPlaced(Player player, Block block, MachineType type) {
        MachineFacing facing = MachineFacing.fromYaw(player.getLocation().getYaw());
        ModularMachineRecord rec = new ModularMachineRecord(
                block.getWorld().getName(),
                block.getX(), block.getY(), block.getZ(),
                type, facing, player.getUniqueId(), player.getName()
        );
        machines.put(rec.blockKey(), rec);
        revalidateMachine(rec, block);
        saveAllAsync();
        player.sendMessage(BaseMenu.colorizeItemText("&a[模塊化工廠] 已放置「&f" + type.displayName()
                + "&a」（" + facing.displayName() + "），右鍵控制器開啟主控台並診斷 " + type.dimensionsLabel() + " 結構！"));
    }

    public boolean canBreakController(Player player, Block block) {
        String key = ModularModels.blockKey(block.getWorld().getName(), block.getX(), block.getY(), block.getZ());
        ModularMachineRecord rec = machines.get(key);
        if (rec == null) return true;
        if (!canOperate(player, rec.ownerUuid(), block.getLocation())) {
            player.sendMessage(BaseMenu.colorizeItemText("&c你沒有權限拆除這座模塊化工廠控制器。"));
            return false;
        }
        return true;
    }

    public void handleControllerBroken(Block block, @Nullable Player breaker) {
        String key = ModularModels.blockKey(block.getWorld().getName(), block.getX(), block.getY(), block.getZ());
        // 原子拆機：先移除紀錄、立即關閉所有開啟介面、解綁所有倉室、回收 3D 展示實體，再退還暫存待輸出成品
        ModularMachineRecord removed = machines.remove(key);
        renderer.despawn(key);
        unbindAllHatchesOf(key);
        if (removed == null) return;

        closeViewersOfMachine(key);
        Location dropLoc = block.getLocation().add(0.5, 0.5, 0.5);
        List<ItemStack> toDrop = new ArrayList<>(removed.pendingOutputs());
        removed.pendingOutputs().clear();
        // 無損退還水培溫室母株槽／靈魂模擬塔鎖定核心
        ItemStack[] modSlots = removed.moduleItems();
        for (int i = 0; i < modSlots.length; i++) {
            if (modSlots[i] != null && !modSlots[i].getType().isAir() && modSlots[i].getAmount() > 0) {
                toDrop.add(modSlots[i].clone());
            }
            modSlots[i] = null;
        }
        if (breaker == null || breaker.getGameMode() != GameMode.CREATIVE) {
            for (ItemStack item : toDrop) {
                if (item != null && !item.getType().isAir() && item.getAmount() > 0) {
                    block.getWorld().dropItemNaturally(dropLoc, item);
                }
            }
        }
        saveAllAsync();
    }

    public boolean canPlaceHatch(Player player, Block block) {
        if (!enabled) {
            player.sendMessage(BaseMenu.colorizeItemText("&c[模塊化工廠] 系統目前已停用。"));
            return false;
        }
        ClaimManager cm = plugin.getClaimManager();
        if (cm != null && cm.settings().isEnabled()) {
            Claim claim = cm.getClaimAt(block.getLocation());
            if (claim != null && !cm.flagResolver().isAllowed(player, claim, LandFlag.BUILD)) {
                player.sendMessage(BaseMenu.colorizeItemText("&c你沒有此處領地的建造權限。"));
                return false;
            }
        }
        return true;
    }

    public void handleHatchPlaced(Player player, Block block, HatchKind kind, HatchTier tier) {
        ModularHatchRecord h = new ModularHatchRecord(
                block.getWorld().getName(),
                block.getX(), block.getY(), block.getZ(),
                kind, tier, player.getUniqueId(), player.getName()
        );
        hatches.put(h.blockKey(), h);
        saveAllAsync();
        player.sendActionBar(BaseMenu.colorizeItemText("&a✓ 已安裝 " + tier.label() + " " + kind.displayName()));
    }

    public boolean canBreakHatch(Player player, Block block) {
        String key = ModularModels.blockKey(block.getWorld().getName(), block.getX(), block.getY(), block.getZ());
        ModularHatchRecord h = hatches.get(key);
        if (h == null) return true;
        if (!canOperate(player, h.ownerUuid(), block.getLocation())) {
            player.sendMessage(BaseMenu.colorizeItemText("&c你沒有權限拆除這座模塊化倉室。"));
            return false;
        }
        return true;
    }

    public void handleHatchBroken(Block block, @Nullable Player breaker) {
        String key = ModularModels.blockKey(block.getWorld().getName(), block.getX(), block.getY(), block.getZ());
        ModularHatchRecord removed = hatches.remove(key);
        if (removed == null) return;
        removed.forceUnbind();
        closeViewersOfHatch(key);

        Location dropLoc = block.getLocation().add(0.5, 0.5, 0.5);
        ItemStack[] slots = removed.itemSlots();
        List<ItemStack> toDrop = new ArrayList<>();
        for (int i = 0; i < slots.length; i++) {
            if (slots[i] != null && !slots[i].getType().isAir() && slots[i].getAmount() > 0) {
                toDrop.add(slots[i].clone());
            }
            slots[i] = null;
        }
        if (breaker == null || breaker.getGameMode() != GameMode.CREATIVE) {
            for (ItemStack item : toDrop) {
                block.getWorld().dropItemNaturally(dropLoc, item);
            }
        }
        saveAllAsync();
    }

    public void handleControllerInteract(Player player, Block block) {
        if (!enabled) return;
        String key = ModularModels.blockKey(block.getWorld().getName(), block.getX(), block.getY(), block.getZ());
        ModularMachineRecord rec = machines.get(key);
        if (rec == null) {
            player.sendMessage(BaseMenu.colorizeItemText("&c[模塊化工廠] 找不到控制器資料，請重新放置。"));
            return;
        }
        if (!canOperate(player, rec.ownerUuid(), block.getLocation())) {
            player.sendMessage(BaseMenu.colorizeItemText("&c你沒有權限操作這座模塊化工廠。"));
            return;
        }
        revalidateMachine(rec, block);
        var bfm = plugin.getBedrockFormManager();
        if (bfm != null && bfm.openModularControllerForm(player, key)) {
            return;
        }
        new ModularControllerMenu(plugin, this, player, rec).open();
    }

    public void handleHatchInteract(Player player, Block block) {
        if (!enabled) return;
        String key = ModularModels.blockKey(block.getWorld().getName(), block.getX(), block.getY(), block.getZ());
        ModularHatchRecord h = hatches.get(key);
        if (h == null) {
            player.sendMessage(BaseMenu.colorizeItemText("&c[模塊化工廠] 找不到倉室資料，請重新放置。"));
            return;
        }
        if (!canOperate(player, h.ownerUuid(), block.getLocation())) {
            player.sendMessage(BaseMenu.colorizeItemText("&c你沒有權限操作這座倉室。"));
            return;
        }
        if (h.kind() == HatchKind.ENERGY_HATCH) {
            int charge = getEnergyHatchCharge(h);
            player.sendMessage(BaseMenu.colorizeItemText("&e⚡ [" + h.tier().label() + " 能源輸入倉] &7蓄電：&e"
                    + charge + " &8/ &7" + h.tier().energyCapacity() + " J &8｜ &7上限：&b"
                    + h.tier().energyMaxInputPerTick() + " J/t"
                    + (h.boundControllerKey() != null ? " &8｜ &a已綁定機台" : " &8｜ &7尚未綁定")));
            return;
        }
        if (h.kind() == HatchKind.PARALLEL_HATCH) {
            player.sendMessage(BaseMenu.colorizeItemText("&d⚙ [" + h.tier().label() + " 並行控制倉] &7並行倍率：&a"
                    + h.tier().parallelMultiplier() + "× &8｜ &c熱損電費係數：×" + h.tier().parallelEnergyFactor()
                    + (h.boundControllerKey() != null ? " &8｜ &a已綁定機台" : " &8｜ &7尚未綁定")));
            return;
        }
        if (h.kind() == HatchKind.ME_PATTERN_HATCH) {
            // ME 樣板聯動倉使用 Slimefun 原生 BlockMenuPreset（上排 INSERT 進料、下排 WITHDRAW 成品）供 SlimeAE CookingAllocator 直接操作
            return;
        }
        if (h.kind() == HatchKind.FLUID_HATCH) {
            // 若玩家手持水桶／岩漿桶／水瓶／樹液直接右鍵流體倉，順手快速灌注並返還空桶／空瓶！
            ItemStack hand = player.getInventory().getItemInMainHand();
            if (tryPourFluidFromHand(player, h, hand)) {
                return;
            }
        }
        new ModularHatchMenu(plugin, this, player, h).open();
    }

    /**
     * 快速將手持容器灌入流體／觸媒倉並退還空桶／空瓶（防混液、防滿槽溢出）。
     */
    public boolean tryPourFluidFromHand(Player player, ModularHatchRecord hatch, @Nullable ItemStack hand) {
        if (hatch == null || hatch.kind() != HatchKind.FLUID_HATCH || hand == null || hand.getType().isAir()) {
            return false;
        }
        FluidFillResult fill = classifyFluidContainer(hand);
        if (fill == null) return false;

        int added = hatch.insertFluid(fill.fluid(), fill.amountMb());
        if (added <= 0) {
            if (hatch.fluidAmountMb() > 0 && hatch.fluidType() != fill.fluid()) {
                player.sendActionBar(BaseMenu.colorizeItemText("&c流體倉內已有「" + hatch.fluidType().displayName() + "」，請先清空再換液！"));
            } else {
                player.sendActionBar(BaseMenu.colorizeItemText("&e流體倉已滿（" + hatch.fluidAmountMb() + "/" + hatch.fluidCapacityMb() + " mB）"));
            }
            return true;
        }

        if (player.getGameMode() != GameMode.CREATIVE) {
            int left = hand.getAmount() - 1;
            if (left <= 0) {
                player.getInventory().setItemInMainHand(fill.returnItem() != null ? fill.returnItem().clone() : null);
            } else {
                hand.setAmount(left);
                if (fill.returnItem() != null) {
                    HashMap<Integer, ItemStack> ov = player.getInventory().addItem(fill.returnItem().clone());
                    for (ItemStack drop : ov.values()) {
                        player.getWorld().dropItemNaturally(player.getLocation(), drop);
                    }
                }
            }
        }
        saveAllAsync();
        player.playSound(player.getLocation(), Sound.ITEM_BUCKET_EMPTY, 0.7f, 1.15f);
        player.sendActionBar(BaseMenu.colorizeItemText("&b💧 已灌入 +" + added + " mB " + fill.fluid().displayName()
                + " &8（" + hatch.fluidAmountMb() + "/" + hatch.fluidCapacityMb() + " mB）"));
        return true;
    }

    public record FluidFillResult(FluidType fluid, int amountMb, @Nullable ItemStack returnItem) {
    }

    public static @Nullable FluidFillResult classifyFluidContainer(@Nullable ItemStack item) {
        if (item == null || item.getType().isAir()) return null;
        try {
            SlimefunItem sf = SlimefunItem.getByItem(item);
            if (sf != null) {
                String id = sf.getId().toUpperCase(Locale.ROOT);
                if (id.contains("SAP") || id.contains("RESIN") || id.contains("LATEX") || id.contains("SYRUP")) {
                    return new FluidFillResult(FluidType.TREE_SAP, 250, null);
                }
                return null;
            }
        } catch (Throwable ignored) {
        }
        return switch (item.getType()) {
            case WATER_BUCKET -> new FluidFillResult(FluidType.WATER, 1000, new ItemStack(Material.BUCKET));
            case LAVA_BUCKET -> new FluidFillResult(FluidType.LAVA, 1000, new ItemStack(Material.BUCKET));
            case MILK_BUCKET -> new FluidFillResult(FluidType.MILK, 1000, new ItemStack(Material.BUCKET));
            case HONEY_BOTTLE -> new FluidFillResult(FluidType.HONEY, 250, new ItemStack(Material.GLASS_BOTTLE));
            case POTION -> {
                if (item.getItemMeta() instanceof PotionMeta pm && pm.getBasePotionType() == PotionType.WATER) {
                    yield new FluidFillResult(FluidType.WATER, 250, new ItemStack(Material.GLASS_BOTTLE));
                }
                yield null;
            }
            default -> null;
        };
    }

    // ===== 結構驗證與單主獨占倉室綁定 =====

    public void revalidateMachine(ModularMachineRecord rec, Block controllerBlock) {
        ScanResult scan = ModularStructureScanner.scan(
                controllerBlock,
                rec.machineType(),
                rec.facing(),
                rec.blockKey(),
                hatches,
                recipeBridge::recognizeAddonCoreName,
                recipeBridge::recognizeElectricCoreName,
                assemblyAllowVanilla,
                assemblyAllowAddonCore,
                assemblyAllowElectricCore
        );

        // 先釋放先前綁定但本次已不在結構內的倉室
        List<String> nextKeys = new ArrayList<>();
        if (scan.valid()) {
            for (ModularHatchRecord h : scan.boundHatches()) {
                nextKeys.add(h.blockKey());
            }
        }
        for (String oldKey : rec.boundHatchKeys()) {
            if (!nextKeys.contains(oldKey)) {
                ModularHatchRecord oldH = hatches.get(oldKey);
                if (oldH != null) oldH.unbindIfMatches(rec.blockKey());
            }
        }

        if (!scan.valid()) {
            rec.setFormedLastScan(false);
            rec.setActiveLavaBoosted(false);
            rec.setBoundHatchKeys(List.of());
            rec.setCachedHatchCounts(0, 0, 0, 0);
            rec.setCachedParallelMultiplier(1);
            rec.setDetectedCore(ModularModels.AssemblyCoreKind.NONE, null, null);
            rec.setStructureError(scan.errorMessage(), scan.errorPos());
            rec.setStatus(scan.hatchConflict() ? MachineStatus.HATCH_CONFLICT : MachineStatus.INVALID_STRUCTURE);
            return;
        }

        boolean newlyFormed = !rec.wasFormedLastScan();
        rec.setFormedLastScan(true);
        for (ModularHatchRecord h : scan.boundHatches()) {
            h.bindTo(rec.blockKey());
        }
        rec.setBoundHatchKeys(nextKeys);
        rec.setCachedHatchCounts(scan.inputBusCount(), scan.outputBusCount(), scan.energyHatchCount(), scan.fluidHatchCount());
        rec.setCachedParallelMultiplier(scan.parallelMultiplier());
        rec.setDetectedCore(scan.detectedCoreKind(), scan.detectedAddonCoreId(), scan.detectedAddonCoreName());
        rec.setStructureError(null, null);
        if (rec.status() == MachineStatus.INVALID_STRUCTURE || rec.status() == MachineStatus.HATCH_CONFLICT) {
            rec.setStatus(MachineStatus.IDLE);
        }
        if (newlyFormed && resourcePackFormationFx && controllerBlock.getWorld() != null) {
            renderer.playFormationBurst(rec, controllerBlock.getWorld());
        }
    }

    public void showStructureDiagnostics(Player player, ModularMachineRecord rec) {
        World w = Bukkit.getWorld(rec.worldName());
        if (w == null) return;
        Block ctrl = w.getBlockAt(rec.x(), rec.y(), rec.z());
        revalidateMachine(rec, ctrl);
        if (rec.structureError() == null) {
            player.sendMessage(BaseMenu.colorizeItemText("&a✓ [模塊化工廠] " + rec.machineType().dimensionsLabel() + " 結構完整！"
                    + "已綁定 &f" + rec.boundHatchKeys().size() + " &a座倉室"
                    + (rec.machineType() == MachineType.ASSEMBLY_LINE
                    ? " &8｜ &b核心：" + formatCoreDisplay(rec) : "")
                    + " &8｜ &e並行：" + rec.cachedParallelMultiplier() + "×"));
            player.playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.7f, 1.3f);
            return;
        }
        player.sendMessage(BaseMenu.colorizeItemText("&c✖ [結構診斷] " + rec.structureError()));
        BlockPos err = rec.errorPos();
        if (err != null) {
            player.sendMessage(BaseMenu.colorizeItemText("&7異常座標：&e(" + err.x() + ", " + err.y() + ", " + err.z() + ") &7已用紅塵粒子標示。"));
            Location loc = new Location(w, err.x() + 0.5, err.y() + 0.5, err.z() + 0.5);
            w.spawnParticle(Particle.DUST, loc, 28, 0.35, 0.35, 0.35, 0.0,
                    new Particle.DustOptions(Color.RED, 1.8f));
        }
        player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.8f, 0.7f);
    }

    public String formatCoreDisplay(ModularMachineRecord rec) {
        if (rec.detectedCoreKind() == ModularModels.AssemblyCoreKind.ELECTRIC_MACHINE) {
            return "⚡ " + (rec.detectedAddonCoreName() != null ? rec.detectedAddonCoreName() : "黏液電動機器核心");
        }
        if (rec.detectedCoreKind() == ModularModels.AssemblyCoreKind.ADDON_SINGLE_BLOCK) {
            return rec.detectedAddonCoreName() != null ? rec.detectedAddonCoreName() : "擴充工作台";
        }
        return rec.detectedCoreKind().displayName();
    }

    public void unbindAllHatchesOf(String controllerKey) {
        for (ModularHatchRecord h : hatches.values()) {
            h.unbindIfMatches(controllerKey);
        }
    }

    // ===== 重型雙齒輪粉碎磨坊倉室共掛橋接 API =====

    public void syncCrusherBoundHatches(String crusherKey, List<ModularHatchRecord> boundHatches) {
        String ownerTag = "crusher:" + crusherKey;
        List<String> activeKeys = new ArrayList<>();
        for (ModularHatchRecord h : boundHatches) {
            h.bindTo(ownerTag);
            activeKeys.add(h.blockKey());
        }
        for (ModularHatchRecord h : hatches.values()) {
            if (ownerTag.equals(h.boundControllerKey()) && !activeKeys.contains(h.blockKey())) {
                h.unbindIfMatches(ownerTag);
            }
        }
    }

    public void unbindCrusherHatches(String crusherKey) {
        unbindAllHatchesOf("crusher:" + crusherKey);
    }

    public int getEnergyHatchCharge(ModularHatchRecord hatch) {
        if (hatch == null || hatch.kind() != HatchKind.ENERGY_HATCH) return 0;
        World w = Bukkit.getWorld(hatch.worldName());
        if (w == null) return 0;
        return slimefunRegistry.getEnergyCharge(hatch.tier(), new Location(w, hatch.x(), hatch.y(), hatch.z()));
    }

    public int drawEnergyFromHatches(List<ModularHatchRecord> energyHatches, int amount) {
        if (amount <= 0 || energyHatches == null || energyHatches.isEmpty()) return 0;
        int totalAvail = 0;
        for (ModularHatchRecord eh : energyHatches) {
            totalAvail += getEnergyHatchCharge(eh);
        }
        if (totalAvail < amount) return 0;

        int remaining = amount;
        for (ModularHatchRecord eh : energyHatches) {
            if (remaining <= 0) break;
            World w = Bukkit.getWorld(eh.worldName());
            if (w == null) continue;
            Location loc = new Location(w, eh.x(), eh.y(), eh.z());
            int cur = slimefunRegistry.getEnergyCharge(eh.tier(), loc);
            int take = Math.min(cur, remaining);
            if (take > 0) {
                slimefunRegistry.removeEnergyCharge(eh.tier(), loc, take);
                remaining -= take;
            }
        }
        return amount - remaining;
    }

    public void pushBusToAdjacentStorage(ModularHatchRecord outputBus, World world) {
        if (outputBus == null || !outputBus.isAutoTransfer()) return;
        if (outputBus.kind() == HatchKind.ME_OUTPUT_HATCH) {
            Block busBlock = world.getBlockAt(outputBus.x(), outputBus.y(), outputBus.z());
            SlimeAEBridge.NetworkHandle meNet = SlimeAEBridge.findAdjacentNetworkHandle(busBlock);
            if (meNet == null) return;
            ItemStack[] slots = outputBus.itemSlots();
            for (int i = 0; i < slots.length; i++) {
                ItemStack cur = slots[i];
                if (cur == null || cur.getType().isAir() || cur.getAmount() <= 0) continue;
                ItemStack leftover = meNet.pushItem(cur);
                if (leftover == null || leftover.getType().isAir() || leftover.getAmount() <= 0) {
                    slots[i] = null;
                    outputBus.markDirty();
                } else if (leftover.getAmount() != cur.getAmount()) {
                    slots[i] = leftover;
                    outputBus.markDirty();
                }
            }
            return;
        }
        if (outputBus.kind() != HatchKind.OUTPUT_BUS) return;
        Block busBlock = world.getBlockAt(outputBus.x(), outputBus.y(), outputBus.z());
        List<Block> neighbors = findExternalStorageNeighbors(busBlock, outputBus.ownerUuid());
        if (neighbors.isEmpty()) return;

        ItemStack[] slots = outputBus.itemSlots();
        for (int i = 0; i < slots.length; i++) {
            ItemStack cur = slots[i];
            if (cur == null || cur.getType().isAir() || cur.getAmount() <= 0) continue;
            ItemStack leftover = AdjacentStorageBridge.pushToBlocks(plugin, neighbors, cur, null, true);
            if (leftover == null || leftover.getType().isAir() || leftover.getAmount() <= 0) {
                slots[i] = null;
                outputBus.markDirty();
            } else if (leftover.getAmount() != cur.getAmount()) {
                slots[i] = leftover;
                outputBus.markDirty();
            }
        }
    }

    public void pullAdjacentStorageIntoBus(ModularHatchRecord inputBus, World world, int maxItemsPerTick) {
        if (inputBus == null || inputBus.kind() != HatchKind.INPUT_BUS || !inputBus.isAutoTransfer()) return;
        Block busBlock = world.getBlockAt(inputBus.x(), inputBus.y(), inputBus.z());
        List<Block> neighbors = findExternalStorageNeighbors(busBlock, inputBus.ownerUuid());
        if (neighbors.isEmpty()) return;

        // 確認輸入倉還有空位
        boolean hasFree = false;
        for (ItemStack s : inputBus.itemSlots()) {
            if (s == null || s.getType().isAir() || s.getAmount() < s.getMaxStackSize()) {
                hasFree = true;
                break;
            }
        }
        if (!hasFree) return;

        final int[] budget = {Math.max(1, maxItemsPerTick)};
        for (Block nb : neighbors) {
            if (budget[0] <= 0) break;
            AdjacentStorageBridge.pullFromBlock(
                    plugin,
                    nb,
                    template -> (budget[0] > 0 && template != null && !template.getType().isAir())
                            ? Math.min(budget[0], template.getMaxStackSize()) : 0,
                    pulled -> {
                        if (pulled == null || pulled.getType().isAir() || pulled.getAmount() <= 0) return null;
                        int orig = pulled.getAmount();
                        ItemStack leftover = AgroMachineService.insertIntoSlotArray(inputBus.itemSlots(), pulled);
                        int leftAmt = (leftover == null || leftover.getType().isAir()) ? 0 : leftover.getAmount();
                        int inserted = orig - leftAmt;
                        if (inserted > 0) {
                            inputBus.markDirty();
                            budget[0] = Math.max(0, budget[0] - inserted);
                        }
                        return leftover;
                    }
            );
        }
    }

    private List<Block> findExternalStorageNeighbors(Block busBlock, UUID ownerUuid) {
        List<Block> out = new ArrayList<>();
        ClaimManager cm = plugin.getClaimManager();
        for (BlockFace face : ADJACENT_FACES) {
            Block nb = busBlock.getRelative(face);
            String nbSf = ModularStructureScanner.getSlimefunBlockId(nb);
            if (nbSf != null && nbSf.startsWith("SFU_MM_")) continue;
            if (!AdjacentStorageBridge.isSupportedStorageBlock(plugin, nb)) continue;
            if (cm != null && cm.settings().isEnabled()) {
                Claim c = cm.getClaimAt(nb.getLocation());
                if (c != null && !cm.flagResolver().isAllowed(Bukkit.getOfflinePlayer(ownerUuid), c, LandFlag.CONTAINER)) {
                    continue;
                }
            }
            out.add(nb);
        }
        return out;
    }

    // ===== 主循環（2-tick 視覺 ＋ 20-tick 工廠邏輯 ＋ 60-tick 結構巡檢 ＋ 300-tick 落盤） =====

    private void tickAll() {
        if (!enabled) return;
        loopCounter++;
        boolean doLogic = (loopCounter % LOGIC_DIVISOR) == 0L;
        boolean doRescan = (loopCounter % RESCAN_DIVISOR) == 0L;
        boolean doSave = (loopCounter % SAVE_DIVISOR) == 0L;

        double radiusSq = visualRadiusBlocks * visualRadiusBlocks;

        for (ModularMachineRecord rec : machines.values()) {
            World world = Bukkit.getWorld(rec.worldName());
            if (world == null || !world.isChunkLoaded(rec.x() >> 4, rec.z() >> 4)) {
                renderer.despawn(rec.blockKey());
                continue;
            }

            if (doRescan) {
                Block ctrl = world.getBlockAt(rec.x(), rec.y(), rec.z());
                revalidateMachine(rec, ctrl);
            }

            if (doLogic) {
                tickMachineLogic(rec, world);
            }

            boolean hasViewer = hasNearbyPlayer(world, rec.x() + 0.5, rec.y() + 0.5, rec.z() + 0.5, radiusSq);
            ItemStack preview = null;
            if (rec.activeRecipeId() != null) {
                ModularRecipe active = recipeBridge.getRecipeById(rec.activeRecipeId());
                if (active != null) preview = active.outputTemplate();
            }
            FluidVisualInfo fvi = summarizePrimaryFluid(rec);
            List<ModularHatchRecord> liveBound = new ArrayList<>();
            for (String hk : rec.boundHatchKeys()) {
                ModularHatchRecord bh = hatches.get(hk);
                if (bh != null) liveBound.add(bh);
            }
            renderer.updateVisual(
                    rec, world, hasViewer, allowAmbientEffects, preview,
                    fvi.fluid(), fvi.fillRatio(), liveBound,
                    resourcePackShellEnabled, resourcePackShellForceJava, radiusSq
            );
        }

        if (doSave) {
            boolean anyDirty = false;
            for (ModularMachineRecord m : machines.values()) {
                if (m.isDirty()) { anyDirty = true; m.clearDirty(); }
            }
            for (ModularHatchRecord h : hatches.values()) {
                if (h.isDirty()) { anyDirty = true; h.clearDirty(); }
            }
            if (anyDirty) {
                saveAllAsync();
            }
        }
    }

    private record FluidVisualInfo(FluidType fluid, double fillRatio) {
    }

    private FluidVisualInfo summarizePrimaryFluid(ModularMachineRecord rec) {
        if (rec.machineType() != MachineType.ALCHEMY_VAT
                && rec.machineType() != MachineType.ORE_WASHER
                && rec.machineType() != MachineType.HYDROPONIC_GREENHOUSE) {
            return new FluidVisualInfo(FluidType.EMPTY, 0.0);
        }
        int totalCap = 0;
        int totalMb = 0;
        FluidType primary = FluidType.EMPTY;
        for (String hKey : rec.boundHatchKeys()) {
            ModularHatchRecord h = hatches.get(hKey);
            if (h != null && h.kind() == HatchKind.FLUID_HATCH) {
                totalCap += h.fluidCapacityMb();
                if (h.fluidAmountMb() > 0) {
                    if (primary == FluidType.EMPTY) primary = h.fluidType();
                    totalMb += h.fluidAmountMb();
                }
            }
        }
        double ratio = totalCap > 0 ? Math.clamp((double) totalMb / totalCap, 0.0, 1.0) : 0.0;
        return new FluidVisualInfo(primary, ratio);
    }

    private void tickMachineLogic(ModularMachineRecord rec, World world) {
        if (rec.status() == MachineStatus.INVALID_STRUCTURE || rec.status() == MachineStatus.HATCH_CONFLICT) {
            return;
        }

        List<ModularHatchRecord> inputBuses = new ArrayList<>();
        List<ModularHatchRecord> outputBuses = new ArrayList<>();
        List<ModularHatchRecord> energyHatches = new ArrayList<>();
        List<ModularHatchRecord> fluidHatches = new ArrayList<>();
        List<ModularHatchRecord> meInputHatches = new ArrayList<>();
        List<ModularHatchRecord> mePatternHatches = new ArrayList<>();

        int totalStored = 0;
        int totalCap = 0;
        int totalMaxIn = 0;
        for (String hk : rec.boundHatchKeys()) {
            ModularHatchRecord h = hatches.get(hk);
            if (h == null) continue;
            switch (h.kind()) {
                case INPUT_BUS -> inputBuses.add(h);
                case ME_INPUT_HATCH -> {
                    inputBuses.add(h);
                    meInputHatches.add(h);
                }
                case OUTPUT_BUS, ME_OUTPUT_HATCH -> outputBuses.add(h);
                case ME_PATTERN_HATCH -> mePatternHatches.add(h);
                case ENERGY_HATCH -> {
                    energyHatches.add(h);
                    totalStored += getEnergyHatchCharge(h);
                    totalCap += h.tier().energyCapacity();
                    totalMaxIn += h.tier().energyMaxInputPerSec();
                }
                case FLUID_HATCH -> fluidHatches.add(h);
                case PARALLEL_HATCH -> { }
            }
        }
        rec.setCachedEnergy(totalStored, totalCap, totalMaxIn);

        // 1. 相鄰大儲存與 SlimeAE ME 輸出倉自動拉料與推料
        for (ModularHatchRecord ib : inputBuses) {
            if (ib.kind() == HatchKind.INPUT_BUS) {
                pullAdjacentStorageIntoBus(ib, world, 16 * rec.cachedParallelMultiplier());
            }
        }
        for (ModularHatchRecord ob : outputBuses) {
            pushBusToAdjacentStorage(ob, world);
        }

        if (!rec.isEnabled()) {
            rec.setStatus(MachineStatus.DISABLED);
            return;
        }

        // 2. 先消化原子緩衝輸出（若為 ME 樣板聯動倉下單，優先推回該樣板倉 WITHDRAW 槽讓 CookingAllocator 秒收！）
        if (rec.hasPendingOutputs()) {
            if (!flushPendingOutputs(rec, world, outputBuses, mePatternHatches)) {
                rec.setStatus(MachineStatus.OUTPUT_FULL);
                return;
            }
        }

        // 二期專業機台分流（離心洗礦廠／無塵水培溫室／電磁靈魂模擬塔）
        if (rec.machineType() == MachineType.ORE_WASHER) {
            smartPullMeWasherInputs(rec, world, inputBuses, meInputHatches);
            tickOreWasherLogic(rec, world, inputBuses, outputBuses, energyHatches, fluidHatches, totalStored, totalMaxIn);
            return;
        }
        if (rec.machineType() == MachineType.HYDROPONIC_GREENHOUSE) {
            tickGreenhouseLogic(rec, world, outputBuses, energyHatches, fluidHatches, totalStored, totalMaxIn);
            return;
        }
        if (rec.machineType() == MachineType.SOUL_SIMULATOR) {
            tickSoulSimulatorLogic(rec, world, outputBuses, energyHatches, totalStored, totalMaxIn);
            return;
        }

        // 3. 若已有進行中作業，扣電推進進度
        if (rec.hasActiveJob()) {
            ModularRecipe active = recipeBridge.getRecipeById(rec.activeRecipeId());
            if (active == null) {
                rec.clearActiveJob();
                activePatternTargetByMachine.remove(rec.blockKey());
                rec.setStatus(MachineStatus.IDLE);
                return;
            }
            int costPerSec = ModularModels.computeEnergyPerSec(active.energyPerSec(), rec.activeParallel(), energyMultiplier);
            if (drawEnergyFromHatches(energyHatches, costPerSec) < costPerSec) {
                rec.setStatus(MachineStatus.NO_POWER);
                return;
            }
            rec.advanceProgressSeconds(1);
            rec.setStatus(MachineStatus.RUNNING);

            if (rec.progressSeconds() >= rec.targetSeconds()) {
                int producedBatches = Math.max(1, rec.activeParallel());
                long producedItems = enqueueRecipeOutputs(rec, active, producedBatches);
                rec.addTotalCrafted(producedItems);
                rec.clearActiveJob();
                rec.setActiveLavaBoosted(false);
                if (!flushPendingOutputs(rec, world, outputBuses, mePatternHatches)) {
                    rec.setStatus(MachineStatus.OUTPUT_FULL);
                } else {
                    for (ModularHatchRecord ob : outputBuses) {
                        pushBusToAdjacentStorage(ob, world);
                    }
                }
            }
            return;
        }

        // 3b. 優先處理 SlimeAE ME 樣板聯動倉下單（來自 ME 終端自動合成任務 CookingAllocator！）
        if (!mePatternHatches.isEmpty()) {
            if (tryStartPatternHatchJob(rec, world, mePatternHatches, outputBuses, energyHatches, fluidHatches, totalStored, totalMaxIn)) {
                return;
            }
        }

        // 4. 閒置狀態：輪詢 9 個配方記憶槽找下一份可啟動作業（支援 ME 輸入倉 GTCEu 智慧按需抽料）
        if (rec.countConfiguredRecipes() == 0) {
            rec.setStatus(mePatternHatches.isEmpty() ? MachineStatus.NO_RECIPE : MachineStatus.IDLE);
            return;
        }

        if (!meInputHatches.isEmpty()) {
            smartPullMeRecipeInputs(rec, world, inputBuses, meInputHatches);
        }

        boolean sawMissingFluid = false;
        boolean sawNoPower = false;
        int startIdx = rec.nextRecipeCursor();
        for (int offset = 0; offset < ModularModels.RECIPE_MEMORY_SLOTS; offset++) {
            int idx = (startIdx + offset) % ModularModels.RECIPE_MEMORY_SLOTS;
            RecipeMemorySlot slot = rec.recipeSlots()[idx];
            if (slot == null || !slot.enabled()) continue;

            ModularRecipe recipe = recipeBridge.getRecipeById(slot.recipeId());
            if (recipe == null || !isRecipeAllowedOnMachine(rec, recipe)) continue;

            // 檢查輸出倉是否有基本餘裕
            if (!hasAnyOutputSpace(outputBuses)) {
                rec.setStatus(MachineStatus.OUTPUT_FULL);
                return;
            }

            // 煉金槽檢查觸媒與流體
            if (rec.machineType() == MachineType.ALCHEMY_VAT) {
                if (!recipeBridge.hasRequiredCatalyst(fluidHatches, recipe)) {
                    sawMissingFluid = true;
                    continue;
                }
                if (recipe.requiredFluid() != FluidType.EMPTY && recipe.requiredFluidMb() > 0) {
                    int totalFl = recipeBridge.getTotalFluidMb(fluidHatches, recipe.requiredFluid());
                    if (totalFl < recipe.requiredFluidMb()) {
                        sawMissingFluid = true;
                        continue;
                    }
                }
            }

            int maxPar = rec.cachedParallelMultiplier();
            int matBatches = recipeBridge.computeAvailableBatches(inputBuses, recipe, maxPar);
            if (matBatches <= 0) continue;

            if (rec.machineType() == MachineType.ALCHEMY_VAT
                    && recipe.requiredFluid() != FluidType.EMPTY && recipe.requiredFluidMb() > 0) {
                int flBatches = recipeBridge.getTotalFluidMb(fluidHatches, recipe.requiredFluid()) / recipe.requiredFluidMb();
                matBatches = Math.min(matBatches, flBatches);
                if (matBatches <= 0) {
                    sawMissingFluid = true;
                    continue;
                }
            }

            int effParallel = ModularModels.computeEffectiveParallel(
                    maxPar,
                    matBatches,
                    recipe.energyPerSec(),
                    Math.min(totalStored, totalMaxIn),
                    energyMultiplier
            );
            if (effParallel <= 0) {
                sawNoPower = true;
                continue;
            }

            int costFirstSec = ModularModels.computeEnergyPerSec(recipe.energyPerSec(), effParallel, energyMultiplier);
            if (drawEnergyFromHatches(energyHatches, costFirstSec) < costFirstSec) {
                sawNoPower = true;
                continue;
            }

            // 原子扣料與扣流體（高爐選配岩漿 1.5× 高溫助燃：無岩漿自動維持 1.0× 純電不停機）
            if (!recipeBridge.consumeIngredientsAtomic(inputBuses, recipe, effParallel)) {
                continue;
            }
            boolean lavaBoosted = false;
            if (rec.machineType() == MachineType.ALCHEMY_VAT
                    && recipe.requiredFluid() != FluidType.EMPTY && recipe.requiredFluidMb() > 0) {
                recipeBridge.consumeFluidAtomic(fluidHatches, recipe.requiredFluid(), recipe.requiredFluidMb() * effParallel);
            } else if (rec.machineType() == MachineType.BLAST_FURNACE && !fluidHatches.isEmpty()) {
                int lavaNeed = blastLavaBoostMbPerBatch * effParallel;
                if (recipeBridge.getTotalFluidMb(fluidHatches, FluidType.LAVA) >= lavaNeed
                        && recipeBridge.consumeFluidAtomic(fluidHatches, FluidType.LAVA, lavaNeed)) {
                    lavaBoosted = true;
                }
            }

            int baseDur = Math.max(1, (int) Math.round(recipe.durationSeconds() * durationMultiplier));
            int duration = (rec.machineType() == MachineType.BLAST_FURNACE)
                    ? ModularModels.computeBlastFurnaceDuration(baseDur, lavaBoosted)
                    : baseDur;
            rec.setActiveLavaBoosted(lavaBoosted);
            rec.startJob(recipe.recipeId(), recipe.displayName(), effParallel, duration,
                    lavaBoosted ? 0xFEF08A : recipe.liquidColorRgb());
            rec.advanceProgressSeconds(1);
            rec.setStatus(MachineStatus.RUNNING);

            // 若工時僅 1 秒，當下直接完工入庫（支援多產物輸出）
            if (rec.progressSeconds() >= rec.targetSeconds()) {
                long producedItems = enqueueRecipeOutputs(rec, recipe, effParallel);
                rec.addTotalCrafted(producedItems);
                rec.clearActiveJob();
                rec.setActiveLavaBoosted(false);
                if (!flushPendingOutputs(rec, outputBuses)) {
                    rec.setStatus(MachineStatus.OUTPUT_FULL);
                }
            }
            return;
        }

        if (sawNoPower) {
            rec.setStatus(MachineStatus.NO_POWER);
        } else if (sawMissingFluid) {
            rec.setStatus(MachineStatus.MISSING_FLUID);
        } else {
            rec.setStatus(MachineStatus.IDLE);
        }
    }

    private static long enqueueRecipeOutputs(ModularMachineRecord rec, ModularRecipe recipe, int batches) {
        long total = 0L;
        int mult = Math.max(1, batches);
        for (ItemStack tpl : recipe.outputs()) {
            if (tpl == null || tpl.getType().isAir() || tpl.getAmount() <= 0) continue;
            int totalAmt = tpl.getAmount() * mult;
            int maxStack = Math.max(1, tpl.getMaxStackSize());
            int left = totalAmt;
            while (left > 0) {
                int stackSize = Math.min(maxStack, left);
                ItemStack out = tpl.clone();
                out.setAmount(stackSize);
                rec.pendingOutputs().add(out);
                left -= stackSize;
            }
            total += totalAmt;
        }
        return total;
    }

    // ===== 二期三座專業廠房加工引擎 =====

    private void tickOreWasherLogic(
            ModularMachineRecord rec,
            World world,
            List<ModularHatchRecord> inputBuses,
            List<ModularHatchRecord> outputBuses,
            List<ModularHatchRecord> energyHatches,
            List<ModularHatchRecord> fluidHatches,
            int totalStored,
            int totalMaxIn
    ) {
        if (rec.hasActiveJob()) {
            String activeId = rec.activeRecipeId();
            if (activeId == null || !activeId.startsWith("WASHER:")) {
                rec.clearActiveJob();
                rec.setStatus(MachineStatus.IDLE);
                return;
            }
            String[] parts = activeId.split(":");
            ModularPhase2Bridge.WasherInputKind kind;
            try {
                kind = ModularPhase2Bridge.WasherInputKind.valueOf(parts[1]);
            } catch (Exception ignored) {
                rec.clearActiveJob();
                rec.setStatus(MachineStatus.IDLE);
                return;
            }
            boolean direct = parts.length >= 3 && "DIRECT".equals(parts[2]);
            int baseEn = ModularModels.computeWasherEnergyPerSec(washerBaseEnergyPerSec, direct);
            int costPerSec = ModularModels.computeEnergyPerSec(baseEn, rec.activeParallel(), energyMultiplier);
            if (drawEnergyFromHatches(energyHatches, costPerSec) < costPerSec) {
                rec.setStatus(MachineStatus.NO_POWER);
                return;
            }
            rec.advanceProgressSeconds(1);
            rec.setStatus(MachineStatus.RUNNING);
            if (rec.progressSeconds() >= rec.targetSeconds()) {
                completeWasherJob(rec, world, outputBuses, kind, direct);
            }
            return;
        }

        if (!hasAnyOutputSpace(outputBuses)) {
            rec.setStatus(MachineStatus.OUTPUT_FULL);
            return;
        }

        // 掃描輸入倉尋找篩礦／礫石／靈魂沙
        ModularPhase2Bridge.WasherInputKind chosenKind = null;
        int totalMatching = 0;
        for (ModularHatchRecord ib : inputBuses) {
            for (ItemStack s : ib.itemSlots()) {
                ModularPhase2Bridge.WasherInputKind k = ModularPhase2Bridge.classifyWasherInput(s);
                if (k == null) continue;
                if (chosenKind == null) chosenKind = k;
                if (k == chosenKind) totalMatching += s.getAmount();
            }
        }
        if (chosenKind == null || totalMatching <= 0) {
            rec.setStatus(MachineStatus.IDLE);
            return;
        }

        boolean direct = (chosenKind == ModularPhase2Bridge.WasherInputKind.GRAVEL) && rec.isDirectGravelWash();
        int waterPerBatch = ModularModels.computeWasherWaterMb(washerWaterMbPerBatch, direct, 1);
        int totalWater = recipeBridge.getTotalFluidMb(fluidHatches, FluidType.WATER);
        int waterBatches = totalWater / waterPerBatch;
        if (waterBatches <= 0) {
            rec.setStatus(MachineStatus.MISSING_FLUID);
            return;
        }

        int maxPar = rec.cachedParallelMultiplier();
        int availBatches = Math.min(totalMatching, waterBatches);
        int baseEn = ModularModels.computeWasherEnergyPerSec(washerBaseEnergyPerSec, direct);
        int effParallel = ModularModels.computeEffectiveParallel(
                maxPar, availBatches, baseEn, Math.min(totalStored, totalMaxIn), energyMultiplier
        );
        if (effParallel <= 0) {
            rec.setStatus(MachineStatus.NO_POWER);
            return;
        }
        int costFirstSec = ModularModels.computeEnergyPerSec(baseEn, effParallel, energyMultiplier);
        if (drawEnergyFromHatches(energyHatches, costFirstSec) < costFirstSec) {
            rec.setStatus(MachineStatus.NO_POWER);
            return;
        }
        if (!consumeWasherInputAtomic(inputBuses, chosenKind, effParallel)) {
            rec.setStatus(MachineStatus.IDLE);
            return;
        }
        recipeBridge.consumeFluidAtomic(fluidHatches, FluidType.WATER, waterPerBatch * effParallel);

        int dur = Math.max(1, (int) Math.round(washerBaseSeconds * durationMultiplier));
        String jobId = "WASHER:" + chosenKind.name() + (direct ? ":DIRECT" : "");
        String label = direct ? "礫石直洗礦粉（兩段合一）" : chosenKind.displayName();
        rec.startJob(jobId, label, effParallel, dur, chosenKind.colorRgb());
        rec.advanceProgressSeconds(1);
        rec.setStatus(MachineStatus.RUNNING);
        if (rec.progressSeconds() >= rec.targetSeconds()) {
            completeWasherJob(rec, world, outputBuses, chosenKind, direct);
        }
    }

    private void completeWasherJob(
            ModularMachineRecord rec,
            World world,
            List<ModularHatchRecord> outputBuses,
            ModularPhase2Bridge.WasherInputKind kind,
            boolean direct
    ) {
        Random rng = ThreadLocalRandom.current();
        int batches = Math.max(1, rec.activeParallel());
        long produced = 0L;
        for (int b = 0; b < batches; b++) {
            for (ModularPhase2Bridge.DropToken tok : ModularPhase2Bridge.rollWasherDrops(kind, direct, rng)) {
                ItemStack stack = ModularPhase2Bridge.materializeDropToken(tok);
                if (stack != null && !stack.getType().isAir()) {
                    enqueueSingleOutput(rec, stack);
                    produced += stack.getAmount();
                }
            }
        }
        rec.addTotalCrafted(produced);
        rec.clearActiveJob();
        if (!flushPendingOutputs(rec, outputBuses)) {
            rec.setStatus(MachineStatus.OUTPUT_FULL);
        } else {
            for (ModularHatchRecord ob : outputBuses) {
                pushBusToAdjacentStorage(ob, world);
            }
        }
    }

    private static boolean consumeWasherInputAtomic(
            List<ModularHatchRecord> inputBuses,
            ModularPhase2Bridge.WasherInputKind kind,
            int amount
    ) {
        int have = 0;
        for (ModularHatchRecord ib : inputBuses) {
            for (ItemStack s : ib.itemSlots()) {
                if (ModularPhase2Bridge.classifyWasherInput(s) == kind) {
                    have += s.getAmount();
                }
            }
        }
        if (have < amount) return false;
        int left = amount;
        for (ModularHatchRecord ib : inputBuses) {
            ItemStack[] slots = ib.itemSlots();
            for (int i = 0; i < slots.length && left > 0; i++) {
                ItemStack s = slots[i];
                if (ModularPhase2Bridge.classifyWasherInput(s) != kind) continue;
                int take = Math.min(s.getAmount(), left);
                if (take >= s.getAmount()) {
                    slots[i] = null;
                } else {
                    s.setAmount(s.getAmount() - take);
                }
                ib.markDirty();
                left -= take;
            }
        }
        return left == 0;
    }

    private void tickGreenhouseLogic(
            ModularMachineRecord rec,
            World world,
            List<ModularHatchRecord> outputBuses,
            List<ModularHatchRecord> energyHatches,
            List<ModularHatchRecord> fluidHatches,
            int totalStored,
            int totalMaxIn
    ) {
        List<ModularPhase2Bridge.PlantProfile> activePlants = collectGreenhousePlants(rec);
        if (activePlants.isEmpty()) {
            rec.clearActiveJob();
            rec.setActiveBoneMealBoosted(false);
            rec.setStatus(MachineStatus.NO_RECIPE);
            return;
        }
        rec.setActiveGreenhouseColorRgb(activePlants.get(0).accentColorRgb());

        if (rec.hasActiveJob()) {
            int totalBaseEn = 0;
            for (ModularPhase2Bridge.PlantProfile p : activePlants) totalBaseEn += p.energyPerSec();
            int costPerSec = ModularModels.computeEnergyPerSec(Math.max(64, totalBaseEn), rec.activeParallel(), energyMultiplier);
            if (drawEnergyFromHatches(energyHatches, costPerSec) < costPerSec) {
                rec.setStatus(MachineStatus.NO_POWER);
                return;
            }
            rec.advanceProgressSeconds(1);
            rec.setStatus(MachineStatus.RUNNING);
            if (rec.progressSeconds() >= rec.targetSeconds()) {
                completeGreenhouseJob(rec, world, outputBuses, activePlants);
            }
            return;
        }

        if (!hasAnyOutputSpace(outputBuses)) {
            rec.setStatus(MachineStatus.OUTPUT_FULL);
            return;
        }

        int plantCount = activePlants.size();
        int waterPerBatch = ModularModels.computeGreenhouseWaterMb(greenhouseWaterMbPerPlant, plantCount, 1);
        int totalWater = recipeBridge.getTotalFluidMb(fluidHatches, FluidType.WATER);
        int waterBatches = totalWater / Math.max(1, waterPerBatch);
        if (waterBatches <= 0) {
            rec.setStatus(MachineStatus.MISSING_FLUID);
            return;
        }

        int totalBaseEn = 0;
        int maxBaseDur = 1;
        for (ModularPhase2Bridge.PlantProfile p : activePlants) {
            totalBaseEn += p.energyPerSec();
            maxBaseDur = Math.max(maxBaseDur, p.durationSeconds());
        }
        int effParallel = ModularModels.computeEffectiveParallel(
                rec.cachedParallelMultiplier(), waterBatches,
                Math.max(64, totalBaseEn), Math.min(totalStored, totalMaxIn), energyMultiplier
        );
        if (effParallel <= 0) {
            rec.setStatus(MachineStatus.NO_POWER);
            return;
        }
        int costFirstSec = ModularModels.computeEnergyPerSec(Math.max(64, totalBaseEn), effParallel, energyMultiplier);
        if (drawEnergyFromHatches(energyHatches, costFirstSec) < costFirstSec) {
            rec.setStatus(MachineStatus.NO_POWER);
            return;
        }
        recipeBridge.consumeFluidAtomic(fluidHatches, FluidType.WATER, waterPerBatch * effParallel);

        // 觸媒槽骨粉 1.5× 催化加速（無骨粉則維持 1.0× 不停機）
        int boneMealNeed = plantCount * effParallel;
        boolean boosted = consumeCatalystMaterialAtomic(fluidHatches, Material.BONE_MEAL, boneMealNeed);
        rec.setActiveBoneMealBoosted(boosted);

        int baseDur = Math.max(1, (int) Math.round(maxBaseDur * durationMultiplier));
        int dur = ModularModels.computeGreenhouseDuration(baseDur, boosted);
        String label = plantCount == 1
                ? activePlants.get(0).displayName()
                : activePlants.get(0).displayName() + " 等 " + plantCount + " 株同步栽培";
        rec.startJob("GREENHOUSE:" + plantCount, label, effParallel, dur, activePlants.get(0).accentColorRgb());
        rec.advanceProgressSeconds(1);
        rec.setStatus(MachineStatus.RUNNING);
        if (rec.progressSeconds() >= rec.targetSeconds()) {
            completeGreenhouseJob(rec, world, outputBuses, activePlants);
        }
    }

    private void completeGreenhouseJob(
            ModularMachineRecord rec,
            World world,
            List<ModularHatchRecord> outputBuses,
            List<ModularPhase2Bridge.PlantProfile> activePlants
    ) {
        Random rng = ThreadLocalRandom.current();
        int batches = Math.max(1, rec.activeParallel());
        long produced = 0L;
        for (ModularPhase2Bridge.PlantProfile plant : activePlants) {
            int totalAmt = 0;
            for (int b = 0; b < batches; b++) {
                totalAmt += plant.rollYield(rng);
            }
            ModularPhase2Bridge.DropToken tok = plant.outputSlimefunId() != null
                    ? ModularPhase2Bridge.DropToken.sf(plant.outputSlimefunId(), totalAmt)
                    : ModularPhase2Bridge.DropToken.vanilla(plant.outputMaterial(), totalAmt);
            ItemStack out = ModularPhase2Bridge.materializeDropToken(tok);
            if (out != null && !out.getType().isAir()) {
                enqueueSingleOutput(rec, out);
                produced += out.getAmount();
            }
            if (plant.yieldsSapBonus()) {
                ItemStack sap = ModularPhase2Bridge.resolveTreeSapBonusItem();
                sap.setAmount(batches);
                enqueueSingleOutput(rec, sap);
                produced += sap.getAmount();
            }
        }
        rec.addTotalCrafted(produced);
        rec.clearActiveJob();
        rec.setActiveBoneMealBoosted(false);
        if (!flushPendingOutputs(rec, outputBuses)) {
            rec.setStatus(MachineStatus.OUTPUT_FULL);
        } else {
            for (ModularHatchRecord ob : outputBuses) {
                pushBusToAdjacentStorage(ob, world);
            }
        }
    }

    private void tickSoulSimulatorLogic(
            ModularMachineRecord rec,
            World world,
            List<ModularHatchRecord> outputBuses,
            List<ModularHatchRecord> energyHatches,
            int totalStored,
            int totalMaxIn
    ) {
        ModularPhase2Bridge.SoulCoreValidation val = ModularPhase2Bridge.validateSoulCoreItem(
                rec.getModuleItem(0), soulSimulatorExtraBannedMobs
        );
        if (!val.valid() || val.profile() == null) {
            rec.clearActiveJob();
            rec.setActiveSoulEntityName(null);
            rec.setStatus(MachineStatus.NO_RECIPE);
            return;
        }
        ModularPhase2Bridge.SoulCoreProfile profile = val.profile();
        rec.setActiveSoulEntityName(profile.entityTypeName());

        if (rec.hasActiveJob()) {
            int costPerSec = ModularModels.computeEnergyPerSec(profile.tier().baseEnergyPerSec(), rec.activeParallel(), energyMultiplier);
            if (drawEnergyFromHatches(energyHatches, costPerSec) < costPerSec) {
                rec.setStatus(MachineStatus.NO_POWER);
                return;
            }
            rec.advanceProgressSeconds(1);
            rec.setStatus(MachineStatus.RUNNING);
            if (rec.progressSeconds() >= rec.targetSeconds()) {
                completeSoulJob(rec, world, outputBuses, profile);
            }
            return;
        }

        if (!hasAnyOutputSpace(outputBuses)) {
            rec.setStatus(MachineStatus.OUTPUT_FULL);
            return;
        }

        int effParallel = ModularModels.computeEffectiveParallel(
                rec.cachedParallelMultiplier(),
                rec.cachedParallelMultiplier(),
                profile.tier().baseEnergyPerSec(),
                Math.min(totalStored, totalMaxIn),
                energyMultiplier
        );
        if (effParallel <= 0) {
            rec.setStatus(MachineStatus.NO_POWER);
            return;
        }
        int costFirstSec = ModularModels.computeEnergyPerSec(profile.tier().baseEnergyPerSec(), effParallel, energyMultiplier);
        if (drawEnergyFromHatches(energyHatches, costFirstSec) < costFirstSec) {
            rec.setStatus(MachineStatus.NO_POWER);
            return;
        }

        int dur = Math.max(1, (int) Math.round(profile.tier().baseDurationSeconds() * durationMultiplier));
        rec.startJob("SOUL:" + profile.entityTypeName(),
                profile.displayName() + " 靈魂模擬 [" + profile.tier().label() + "]",
                effParallel, dur, profile.hologramColorRgb());
        rec.advanceProgressSeconds(1);
        rec.setStatus(MachineStatus.RUNNING);
        if (rec.progressSeconds() >= rec.targetSeconds()) {
            completeSoulJob(rec, world, outputBuses, profile);
        }
    }

    private void completeSoulJob(
            ModularMachineRecord rec,
            World world,
            List<ModularHatchRecord> outputBuses,
            ModularPhase2Bridge.SoulCoreProfile profile
    ) {
        Random rng = ThreadLocalRandom.current();
        int batches = Math.max(1, rec.activeParallel());
        long produced = 0L;
        for (int b = 0; b < batches; b++) {
            for (ModularPhase2Bridge.DropToken tok : ModularPhase2Bridge.rollSoulSimulatorDrops(profile.entityTypeName(), rng)) {
                ItemStack out = ModularPhase2Bridge.materializeDropToken(tok);
                if (out != null && !out.getType().isAir()) {
                    enqueueSingleOutput(rec, out);
                    produced += out.getAmount();
                }
            }
        }
        rec.addTotalCrafted(produced);
        rec.clearActiveJob();
        if (!flushPendingOutputs(rec, outputBuses)) {
            rec.setStatus(MachineStatus.OUTPUT_FULL);
        } else {
            for (ModularHatchRecord ob : outputBuses) {
                pushBusToAdjacentStorage(ob, world);
            }
        }
    }

    private static void enqueueSingleOutput(ModularMachineRecord rec, ItemStack stack) {
        if (stack == null || stack.getType().isAir() || stack.getAmount() <= 0) return;
        int maxStack = Math.max(1, stack.getMaxStackSize());
        int left = stack.getAmount();
        while (left > 0) {
            int amt = Math.min(maxStack, left);
            ItemStack piece = stack.clone();
            piece.setAmount(amt);
            rec.pendingOutputs().add(piece);
            left -= amt;
        }
    }

    private static boolean consumeCatalystMaterialAtomic(List<ModularHatchRecord> fluidHatches, Material mat, int amount) {
        if (amount <= 0) return true;
        int have = 0;
        for (ModularHatchRecord fh : fluidHatches) {
            for (ItemStack s : fh.itemSlots()) {
                if (s != null && s.getType() == mat) have += s.getAmount();
            }
        }
        if (have < amount) return false;
        int left = amount;
        for (ModularHatchRecord fh : fluidHatches) {
            ItemStack[] slots = fh.itemSlots();
            for (int i = 0; i < slots.length && left > 0; i++) {
                ItemStack s = slots[i];
                if (s == null || s.getType() != mat) continue;
                int take = Math.min(s.getAmount(), left);
                if (take >= s.getAmount()) {
                    slots[i] = null;
                } else {
                    s.setAmount(s.getAmount() - take);
                }
                fh.markDirty();
                left -= take;
            }
        }
        return left == 0;
    }

    public List<ModularPhase2Bridge.PlantProfile> collectGreenhousePlants(ModularMachineRecord rec) {
        List<ModularPhase2Bridge.PlantProfile> out = new ArrayList<>(ModularModels.GREENHOUSE_MOTHER_SLOTS);
        for (int i = 0; i < ModularModels.GREENHOUSE_MOTHER_SLOTS; i++) {
            ItemStack s = rec.getModuleItem(i);
            if (s == null || s.getType().isAir()) continue;
            ModularPhase2Bridge.PlantProfile p = ModularPhase2Bridge.resolvePlantProfile(s);
            if (p == null) continue;
            if (!greenhouseAllowVanilla && "Minecraft".equals(p.sourceAddon())) continue;
            out.add(p);
        }
        return out;
    }

    public int getBoundWaterMb(ModularMachineRecord rec) {
        List<ModularHatchRecord> fl = new ArrayList<>();
        for (String hk : rec.boundHatchKeys()) {
            ModularHatchRecord h = hatches.get(hk);
            if (h != null && h.kind() == HatchKind.FLUID_HATCH) fl.add(h);
        }
        return recipeBridge.getTotalFluidMb(fl, FluidType.WATER);
    }

    public boolean tryLockModuleItemFromPlayer(Player player, ModularMachineRecord rec, ItemStack clickedStack) {
        if (clickedStack == null || clickedStack.getType().isAir()) return false;
        if (rec.machineType() == MachineType.HYDROPONIC_GREENHOUSE) {
            ModularPhase2Bridge.PlantProfile profile = ModularPhase2Bridge.resolvePlantProfile(clickedStack);
            if (profile == null) {
                player.sendMessage(BaseMenu.colorizeItemText("&c此物品不是支援的植物母株（支援 ExoticGarden／Gastronomicon／FlowerPower／SlimyTreeTaps／原版作物樹苗）。"));
                return false;
            }
            if (!greenhouseAllowVanilla && "Minecraft".equals(profile.sourceAddon())) {
                player.sendMessage(BaseMenu.colorizeItemText("&c伺服器已停用水培溫室種植原版作物，請放入黏液擴充植物！"));
                return false;
            }
            int freeSlot = -1;
            for (int i = 0; i < ModularModels.GREENHOUSE_MOTHER_SLOTS; i++) {
                if (rec.getModuleItem(i) == null) { freeSlot = i; break; }
            }
            if (freeSlot < 0) {
                player.sendMessage(BaseMenu.colorizeItemText("&e4 格栽培母株槽已滿，請先點擊上方任一母株取出。"));
                return false;
            }
            ItemStack one = clickedStack.clone();
            one.setAmount(1);
            if (clickedStack.getAmount() <= 1) {
                clickedStack.setAmount(0);
            } else {
                clickedStack.setAmount(clickedStack.getAmount() - 1);
            }
            rec.setModuleItem(freeSlot, one);
            saveAllAsync();
            player.sendActionBar(BaseMenu.colorizeItemText("&a✓ 已鎖定母株 #" + (freeSlot + 1) + "：&f" + profile.displayName()
                    + " &8(" + profile.sourceAddon() + ")"));
            return true;
        }
        if (rec.machineType() == MachineType.SOUL_SIMULATOR) {
            if (rec.getModuleItem(0) != null) {
                player.sendMessage(BaseMenu.colorizeItemText("&e靈魂核心槽已裝有核心，請先點擊上方核心取出再更換。"));
                return false;
            }
            ModularPhase2Bridge.SoulCoreValidation val = ModularPhase2Bridge.validateSoulCoreItem(clickedStack, soulSimulatorExtraBannedMobs);
            if (!val.valid() || val.profile() == null) {
                player.sendMessage(BaseMenu.colorizeItemText("&c✖ " + val.errorMessage()));
                return false;
            }
            ItemStack one = clickedStack.clone();
            one.setAmount(1);
            if (clickedStack.getAmount() <= 1) {
                clickedStack.setAmount(0);
            } else {
                clickedStack.setAmount(clickedStack.getAmount() - 1);
            }
            rec.setModuleItem(0, one);
            rec.setActiveSoulEntityName(val.profile().entityTypeName());
            saveAllAsync();
            player.sendActionBar(BaseMenu.colorizeItemText("&d✓ 已載入靈魂核心：&f" + val.profile().displayName()
                    + " &8[" + val.profile().tier().label() + " · " + val.profile().tier().baseEnergyPerSec() + " J/s]"));
            return true;
        }
        return false;
    }

    public boolean retrieveModuleItemToPlayer(Player player, ModularMachineRecord rec, int slotIdx) {
        ItemStack locked = rec.getModuleItem(slotIdx);
        if (locked == null || locked.getType().isAir()) return false;
        HashMap<Integer, ItemStack> ov = player.getInventory().addItem(locked.clone());
        if (!ov.isEmpty()) {
            player.sendMessage(BaseMenu.colorizeItemText("&c背包空間不足，無法取出鎖定物品！"));
            return false;
        }
        rec.setModuleItem(slotIdx, null);
        if (rec.machineType() == MachineType.SOUL_SIMULATOR) {
            rec.setActiveSoulEntityName(null);
            rec.clearActiveJob();
        }
        saveAllAsync();
        return true;
    }

    public boolean isRecipeAllowedOnMachine(ModularMachineRecord rec, ModularRecipe recipe) {
        if (rec.machineType() != recipe.machineType()) return false;
        if (rec.machineType() == MachineType.ALCHEMY_VAT || rec.machineType() == MachineType.BLAST_FURNACE) return true;
        String scope = switch (rec.detectedCoreKind()) {
            case ADDON_SINGLE_BLOCK -> "ADDON:" + (rec.detectedAddonCoreId() == null ? "" : rec.detectedAddonCoreId());
            case ELECTRIC_MACHINE -> "ELECTRIC:" + (rec.detectedAddonCoreId() == null ? "" : rec.detectedAddonCoreId());
            default -> rec.detectedCoreKind().recipeScopeKey();
        };
        return scope != null && scope.equalsIgnoreCase(recipe.scopeKey());
    }

    private boolean flushPendingOutputs(ModularMachineRecord rec, List<ModularHatchRecord> outputBuses) {
        World w = Bukkit.getWorld(rec.worldName());
        return flushPendingOutputs(rec, w, outputBuses, List.of());
    }

    private boolean flushPendingOutputs(
            ModularMachineRecord rec,
            @Nullable World world,
            List<ModularHatchRecord> outputBuses,
            List<ModularHatchRecord> mePatternHatches
    ) {
        List<ItemStack> pending = rec.pendingOutputs();
        if (pending.isEmpty()) return true;

        // 1. 若本次作業由 SlimeAE ME 樣板聯動倉下單，優先寫回該樣板倉 WITHDRAW 槽（18..26）讓 CookingAllocator 秒收
        String patternKey = activePatternTargetByMachine.get(rec.blockKey());
        if (patternKey != null && world != null) {
            ModularHatchRecord targetPattern = hatches.get(patternKey);
            if (targetPattern != null && targetPattern.kind() == HatchKind.ME_PATTERN_HATCH) {
                BlockMenu menu = BlockStorage.getInventory(world.getBlockAt(targetPattern.x(), targetPattern.y(), targetPattern.z()));
                if (menu != null) {
                    List<ItemStack> remaining = new ArrayList<>();
                    for (ItemStack item : pending) {
                        ItemStack cur = item;
                        for (int slot : ModularSlimefunRegistry.ME_PATTERN_OUTPUT_SLOTS) {
                            if (cur == null || cur.getType().isAir() || cur.getAmount() <= 0) break;
                            cur = insertIntoBlockMenuSlot(menu, slot, cur);
                        }
                        if (cur != null && !cur.getType().isAir() && cur.getAmount() > 0) {
                            remaining.add(cur);
                        }
                    }
                    pending.clear();
                    pending.addAll(remaining);
                    rec.markDirty();
                    if (pending.isEmpty()) {
                        activePatternTargetByMachine.remove(rec.blockKey());
                        return true;
                    }
                    return false;
                }
            }
            activePatternTargetByMachine.remove(rec.blockKey());
        }

        // 2. 一般輸出：ME 輸出倉優先直寫 SlimeAE 硬碟，滿載時才落入安全緩衝槽
        List<ItemStack> remaining = new ArrayList<>();
        for (ItemStack item : pending) {
            ItemStack cur = item;
            for (ModularHatchRecord ob : outputBuses) {
                if (cur == null || cur.getType().isAir() || cur.getAmount() <= 0) break;
                if (ob.kind() == HatchKind.ME_OUTPUT_HATCH && ob.isAutoTransfer() && world != null) {
                    SlimeAEBridge.NetworkHandle meNet = SlimeAEBridge.findAdjacentNetworkHandle(
                            world.getBlockAt(ob.x(), ob.y(), ob.z()));
                    if (meNet != null) {
                        cur = meNet.pushItem(cur);
                        if (cur == null || cur.getType().isAir() || cur.getAmount() <= 0) break;
                    }
                }
                cur = AgroMachineService.insertIntoSlotArray(ob.itemSlots(), cur);
                ob.markDirty();
            }
            if (cur != null && !cur.getType().isAir() && cur.getAmount() > 0) {
                remaining.add(cur);
            }
        }
        pending.clear();
        pending.addAll(remaining);
        rec.markDirty();
        return pending.isEmpty();
    }

    /**
     * GTCEu 風格 ME 輸入倉智慧按需抽料：僅抽剛好缺少的原料進倉，不塞爆倉室。
     */
    private void smartPullMeRecipeInputs(
            ModularMachineRecord rec,
            World world,
            List<ModularHatchRecord> allInputBuses,
            List<ModularHatchRecord> meInputHatches
    ) {
        int targetBatches = Math.max(1, rec.cachedParallelMultiplier());
        for (ModularHatchRecord meIn : meInputHatches) {
            if (!meIn.isAutoTransfer()) continue;
            SlimeAEBridge.NetworkHandle meNet = SlimeAEBridge.findAdjacentNetworkHandle(
                    world.getBlockAt(meIn.x(), meIn.y(), meIn.z()));
            if (meNet == null) continue;

            for (RecipeMemorySlot slot : rec.recipeSlots()) {
                if (slot == null || !slot.enabled()) continue;
                ModularRecipe recipe = recipeBridge.getRecipeById(slot.recipeId());
                if (recipe == null || !isRecipeAllowedOnMachine(rec, recipe)) continue;
                if (recipeBridge.computeAvailableBatches(allInputBuses, recipe, targetBatches) >= targetBatches) {
                    continue;
                }
                // 逐項把缺少的原料從 ME 硬碟拉進 meIn 緩衝槽
                for (IngredientReq req : recipe.ingredients()) {
                    int have = countMatchingInBuses(allInputBuses, req);
                    int want = req.amount() * targetBatches;
                    int missing = want - have;
                    if (missing <= 0) continue;
                    List<ItemStack> pulled = meNet.takeItem(req.sampleItem(), missing);
                    for (ItemStack p : pulled) {
                        ItemStack left = AgroMachineService.insertIntoSlotArray(meIn.itemSlots(), p);
                        meIn.markDirty();
                        if (left != null && !left.getType().isAir() && left.getAmount() > 0) {
                            meNet.pushItem(left);
                        }
                    }
                }
                if (recipeBridge.computeAvailableBatches(allInputBuses, recipe, 1) > 0) {
                    return;
                }
            }
        }
    }

    private void smartPullMeWasherInputs(
            ModularMachineRecord rec,
            World world,
            List<ModularHatchRecord> allInputBuses,
            List<ModularHatchRecord> meInputHatches
    ) {
        if (meInputHatches.isEmpty()) return;
        // 已有可洗原料就不重複拉料
        for (ModularHatchRecord ib : allInputBuses) {
            for (ItemStack s : ib.itemSlots()) {
                if (ModularPhase2Bridge.classifyWasherInput(s) != null) return;
            }
        }
        int want = Math.max(1, rec.cachedParallelMultiplier());
        ItemStack siftedTpl = SlimeAEBridge.createSlimeAEItem("SIFTED_ORE", 1);
        List<ItemStack> candidates = new ArrayList<>();
        if (siftedTpl != null) candidates.add(siftedTpl);
        candidates.add(new ItemStack(Material.GRAVEL, 1));
        candidates.add(new ItemStack(Material.SOUL_SAND, 1));

        for (ModularHatchRecord meIn : meInputHatches) {
            if (!meIn.isAutoTransfer()) continue;
            SlimeAEBridge.NetworkHandle meNet = SlimeAEBridge.findAdjacentNetworkHandle(
                    world.getBlockAt(meIn.x(), meIn.y(), meIn.z()));
            if (meNet == null) continue;
            for (ItemStack tpl : candidates) {
                List<ItemStack> pulled = meNet.takeItem(tpl, want);
                if (pulled.isEmpty()) continue;
                for (ItemStack p : pulled) {
                    ItemStack left = AgroMachineService.insertIntoSlotArray(meIn.itemSlots(), p);
                    meIn.markDirty();
                    if (left != null && !left.getType().isAir() && left.getAmount() > 0) {
                        meNet.pushItem(left);
                    }
                }
                return;
            }
        }
    }

    /**
     * 檢查綁定的 ME 樣板聯動倉（SlimeAE CookingAllocator 目標）：
     * 只要其 INSERT 槽（0..8）收到原料，立即自動配對該廠房全部合法配方並啟動加工，完工後回交 WITHDRAW 槽（18..26）。
     */
    private boolean tryStartPatternHatchJob(
            ModularMachineRecord rec,
            World world,
            List<ModularHatchRecord> mePatternHatches,
            List<ModularHatchRecord> outputBuses,
            List<ModularHatchRecord> energyHatches,
            List<ModularHatchRecord> fluidHatches,
            int totalStored,
            int totalMaxIn
    ) {
        List<ModularRecipe> pool = recipeBridge.getAllRecipesForMachine(rec);
        if (pool.isEmpty()) return false;

        for (ModularHatchRecord ph : mePatternHatches) {
            BlockMenu menu = BlockStorage.getInventory(world.getBlockAt(ph.x(), ph.y(), ph.z()));
            if (menu == null) continue;

            ItemStack[] inSlots = new ItemStack[ModularSlimefunRegistry.ME_PATTERN_INPUT_SLOTS.length];
            boolean anyInput = false;
            for (int i = 0; i < inSlots.length; i++) {
                ItemStack s = menu.getItemInSlot(ModularSlimefunRegistry.ME_PATTERN_INPUT_SLOTS[i]);
                inSlots[i] = s;
                if (s != null && !s.getType().isAir() && s.getAmount() > 0) anyInput = true;
            }
            if (!anyInput) continue;

            // 確認輸出槽尚有空間
            boolean outSpace = false;
            for (int os : ModularSlimefunRegistry.ME_PATTERN_OUTPUT_SLOTS) {
                ItemStack s = menu.getItemInSlot(os);
                if (s == null || s.getType().isAir() || s.getAmount() < s.getMaxStackSize()) {
                    outSpace = true;
                    break;
                }
            }
            if (!outSpace) {
                rec.setStatus(MachineStatus.OUTPUT_FULL);
                return true;
            }

            int maxPar = rec.cachedParallelMultiplier();
            for (ModularRecipe recipe : pool) {
                int matBatches = recipeBridge.computeAvailableBatchesFromSlots(inSlots, recipe, maxPar);
                if (matBatches <= 0) continue;

                if (rec.machineType() == MachineType.ALCHEMY_VAT) {
                    if (!recipeBridge.hasRequiredCatalyst(fluidHatches, recipe)) continue;
                    if (recipe.requiredFluid() != FluidType.EMPTY && recipe.requiredFluidMb() > 0) {
                        int flBatches = recipeBridge.getTotalFluidMb(fluidHatches, recipe.requiredFluid()) / recipe.requiredFluidMb();
                        matBatches = Math.min(matBatches, flBatches);
                        if (matBatches <= 0) continue;
                    }
                }

                int effParallel = ModularModels.computeEffectiveParallel(
                        maxPar, matBatches, recipe.energyPerSec(), Math.min(totalStored, totalMaxIn), energyMultiplier
                );
                if (effParallel <= 0) {
                    rec.setStatus(MachineStatus.NO_POWER);
                    return true;
                }
                int costFirstSec = ModularModels.computeEnergyPerSec(recipe.energyPerSec(), effParallel, energyMultiplier);
                if (drawEnergyFromHatches(energyHatches, costFirstSec) < costFirstSec) {
                    rec.setStatus(MachineStatus.NO_POWER);
                    return true;
                }

                // 原子扣除 BlockMenu INSERT 槽內原料
                if (!consumeBlockMenuIngredientsAtomic(menu, ModularSlimefunRegistry.ME_PATTERN_INPUT_SLOTS, recipe, effParallel)) {
                    continue;
                }

                boolean lavaBoosted = false;
                if (rec.machineType() == MachineType.ALCHEMY_VAT
                        && recipe.requiredFluid() != FluidType.EMPTY && recipe.requiredFluidMb() > 0) {
                    recipeBridge.consumeFluidAtomic(fluidHatches, recipe.requiredFluid(), recipe.requiredFluidMb() * effParallel);
                } else if (rec.machineType() == MachineType.BLAST_FURNACE && !fluidHatches.isEmpty()) {
                    int lavaNeed = blastLavaBoostMbPerBatch * effParallel;
                    if (recipeBridge.getTotalFluidMb(fluidHatches, FluidType.LAVA) >= lavaNeed
                            && recipeBridge.consumeFluidAtomic(fluidHatches, FluidType.LAVA, lavaNeed)) {
                        lavaBoosted = true;
                    }
                }

                int baseDur = Math.max(1, (int) Math.round(recipe.durationSeconds() * durationMultiplier));
                int duration = (rec.machineType() == MachineType.BLAST_FURNACE)
                        ? ModularModels.computeBlastFurnaceDuration(baseDur, lavaBoosted)
                        : baseDur;
                activePatternTargetByMachine.put(rec.blockKey(), ph.blockKey());
                rec.setActiveLavaBoosted(lavaBoosted);
                rec.startJob(recipe.recipeId(), "[ME樣板] " + recipe.displayName(), effParallel, duration,
                        lavaBoosted ? 0xFEF08A : recipe.liquidColorRgb());
                rec.advanceProgressSeconds(1);
                rec.setStatus(MachineStatus.RUNNING);

                if (rec.progressSeconds() >= rec.targetSeconds()) {
                    long producedItems = enqueueRecipeOutputs(rec, recipe, effParallel);
                    rec.addTotalCrafted(producedItems);
                    rec.clearActiveJob();
                    rec.setActiveLavaBoosted(false);
                    if (!flushPendingOutputs(rec, world, outputBuses, mePatternHatches)) {
                        rec.setStatus(MachineStatus.OUTPUT_FULL);
                    }
                }
                return true;
            }
        }
        return false;
    }

    private int countMatchingInBuses(List<ModularHatchRecord> buses, IngredientReq req) {
        int sum = 0;
        for (ModularHatchRecord b : buses) {
            for (ItemStack s : b.itemSlots()) {
                if (s != null && !s.getType().isAir() && s.getAmount() > 0 && recipeBridge.matchesIngredientPublic(s, req)) {
                    sum += s.getAmount();
                }
            }
        }
        return sum;
    }

    private boolean consumeBlockMenuIngredientsAtomic(BlockMenu menu, int[] slots, ModularRecipe recipe, int batches) {
        ItemStack[] snap = new ItemStack[slots.length];
        for (int i = 0; i < slots.length; i++) snap[i] = menu.getItemInSlot(slots[i]);
        if (recipeBridge.computeAvailableBatchesFromSlots(snap, recipe, batches) < batches) return false;

        for (IngredientReq req : recipe.ingredients()) {
            int need = req.amount() * batches;
            for (int slot : slots) {
                if (need <= 0) break;
                ItemStack cur = menu.getItemInSlot(slot);
                if (cur == null || cur.getType().isAir() || cur.getAmount() <= 0) continue;
                if (recipeBridge.matchesIngredientPublic(cur, req)) {
                    int take = Math.min(need, cur.getAmount());
                    int left = cur.getAmount() - take;
                    menu.replaceExistingItem(slot, left <= 0 ? null : cur.asQuantity(left));
                    need -= take;
                }
            }
        }
        menu.markDirty();
        return true;
    }

    private static @Nullable ItemStack insertIntoBlockMenuSlot(BlockMenu menu, int slot, ItemStack toInsert) {
        if (toInsert == null || toInsert.getType().isAir() || toInsert.getAmount() <= 0) return null;
        ItemStack existing = menu.getItemInSlot(slot);
        int maxStack = Math.max(1, toInsert.getMaxStackSize());
        if (existing == null || existing.getType().isAir()) {
            int put = Math.min(maxStack, toInsert.getAmount());
            menu.replaceExistingItem(slot, toInsert.asQuantity(put));
            menu.markDirty();
            int left = toInsert.getAmount() - put;
            return left <= 0 ? null : toInsert.asQuantity(left);
        }
        if (existing.isSimilar(toInsert) && existing.getAmount() < maxStack) {
            int space = maxStack - existing.getAmount();
            int put = Math.min(space, toInsert.getAmount());
            menu.replaceExistingItem(slot, existing.asQuantity(existing.getAmount() + put));
            menu.markDirty();
            int left = toInsert.getAmount() - put;
            return left <= 0 ? null : toInsert.asQuantity(left);
        }
        return toInsert;
    }

    private static boolean hasAnyOutputSpace(List<ModularHatchRecord> outputBuses) {
        for (ModularHatchRecord ob : outputBuses) {
            for (ItemStack s : ob.itemSlots()) {
                if (s == null || s.getType().isAir() || s.getAmount() < s.getMaxStackSize()) {
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean hasNearbyPlayer(World world, double x, double y, double z, double radiusSq) {
        for (Player p : world.getPlayers()) {
            Location l = p.getLocation();
            double dx = l.getX() - x;
            double dy = l.getY() - y;
            double dz = l.getZ() - z;
            if (dx * dx + dy * dy + dz * dz <= radiusSq) return true;
        }
        return false;
    }

    private void closeViewersOfMachine(String blockKey) {
        for (Player p : Bukkit.getOnlinePlayers()) {
            InventoryHolder h = p.getOpenInventory().getTopInventory().getHolder();
            if (h instanceof ModularControllerMenu cm && cm.getRecord().blockKey().equals(blockKey)) {
                p.closeInventory();
            } else if (h instanceof ModularRecipePickerMenu pm && pm.getRecord().blockKey().equals(blockKey)) {
                p.closeInventory();
            }
        }
    }

    private void closeViewersOfHatch(String blockKey) {
        for (Player p : Bukkit.getOnlinePlayers()) {
            InventoryHolder h = p.getOpenInventory().getTopInventory().getHolder();
            if (h instanceof ModularHatchMenu hm && hm.getHatch().blockKey().equals(blockKey)) {
                p.closeInventory();
            }
        }
    }

    // ===== 防爆保護 =====

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onEntityExplode(EntityExplodeEvent event) {
        event.blockList().removeIf(this::isProtectedModularBlock);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBlockExplode(BlockExplodeEvent event) {
        event.blockList().removeIf(this::isProtectedModularBlock);
    }

    private boolean isProtectedModularBlock(Block b) {
        String key = ModularModels.blockKey(b.getWorld().getName(), b.getX(), b.getY(), b.getZ());
        return machines.containsKey(key) || hatches.containsKey(key);
    }
}
