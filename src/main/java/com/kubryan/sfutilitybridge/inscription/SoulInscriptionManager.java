package com.kubryan.sfutilitybridge.inscription;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import com.kubryan.sfutilitybridge.input.InputValidator;
import com.kubryan.sfutilitybridge.inscription.SoulInscriptionModels.ForgeSession;
import com.kubryan.sfutilitybridge.inscription.SoulInscriptionModels.InscriptionData;
import com.kubryan.sfutilitybridge.inscription.SoulInscriptionModels.ValidationResult;
import com.kubryan.sfutilitybridge.land.Claim;
import com.kubryan.sfutilitybridge.land.ClaimManager;
import com.kubryan.sfutilitybridge.land.LandFlag;
import com.kubryan.sfutilitybridge.module.BridgeModule;
import com.kubryan.sfutilitybridge.multiblock.MultiblockStructure;
import com.kubryan.sfutilitybridge.multiblock.MultiblockValidator;
import com.kubryan.sfutilitybridge.service.ServiceResult;
import io.github.thebusybiscuit.slimefun4.api.items.SlimefunItem;
import io.github.thebusybiscuit.slimefun4.core.attributes.EnergyNetComponent;
import io.github.thebusybiscuit.slimefun4.core.attributes.ProtectiveArmor;
import io.github.thebusybiscuit.slimefun4.implementation.Slimefun;
import io.github.thebusybiscuit.slimefun4.implementation.items.armor.SlimefunArmorPiece;
import me.mrCookieSlime.Slimefun.api.BlockStorage;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.block.BlockPistonExtendEvent;
import org.bukkit.event.block.BlockPistonRetractEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Transformation;
import org.jetbrains.annotations.Nullable;
import org.joml.AxisAngle4f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 鑄魂銘刻台（Soul Inscription Forge）核心管理器（{@link BridgeModule} id = {@code "soul-inscription"}）：
 * <ul>
 *     <li>管理 3×3×2 多方塊驗證、電力消耗與斷電暫停／續跑進度、原子化鎖料與防複製。</li>
 *     <li>管理世界中央漂浮 {@link ItemDisplay}、{@link TextDisplay} 全息進度條與靈魂粒子（基岩自動降密）。</li>
 * </ul>
 */
public final class SoulInscriptionManager implements BridgeModule, Listener {

    public static final String ADMIN_PERM = "sfutilitybridge.admin";

    private final SFUtilityBridge plugin;
    private SoulInscriptionRepository repository;
    private SoulInscriptionSlimefunRegistry slimefunRegistry;
    private SoulInscriptionEffectListener effectListener;

    private final Map<String, ForgeSession> sessionsByKey = new ConcurrentHashMap<>();
    private final Map<String, WorldVisual> activeVisuals = new ConcurrentHashMap<>();

    private BukkitTask processTask;
    private BukkitTask autoSaveTask;
    private boolean started = false;

    // 設定值
    private boolean enabled = true;
    private int energyPerTick = 512;
    private int totalProcessTicks = 40; // 40 sf-ticks × 0.5s = 20 秒
    private double elytraCostMultiplier = 1.0;
    private final Set<String> extraBlacklist = ConcurrentHashMap.newKeySet();
    private final Set<String> extraBlacklistAddons = ConcurrentHashMap.newKeySet();

    public SoulInscriptionManager(SFUtilityBridge plugin) {
        this.plugin = plugin;
        loadConfig();
    }

    @Override
    public String id() {
        return "soul-inscription";
    }

    @Override
    public String displayName() {
        return "鑄魂銘刻台";
    }

    public boolean isFeatureEnabled() {
        return enabled;
    }

    public int getEnergyPerTick() {
        return energyPerTick;
    }

    public int getTotalProcessTicks() {
        return totalProcessTicks;
    }

    public double getElytraCostMultiplier() {
        return elytraCostMultiplier;
    }

    public int getEnergyPerTickFor(boolean isElytraSource) {
        if (!isElytraSource || elytraCostMultiplier == 1.0) {
            return energyPerTick;
        }
        return Math.max(16, (int) Math.round(energyPerTick * elytraCostMultiplier));
    }

    public int getProcessTicksFor(boolean isElytraSource) {
        if (!isElytraSource || elytraCostMultiplier == 1.0) {
            return totalProcessTicks;
        }
        return Math.max(4, (int) Math.round(totalProcessTicks * elytraCostMultiplier));
    }

    public static boolean isVanillaElytraStack(@Nullable ItemStack stack) {
        return stack != null && stack.getType() == Material.ELYTRA && SlimefunItem.getByItem(stack) == null;
    }

    public Set<String> getExtraBlacklist() {
        return Collections.unmodifiableSet(extraBlacklist);
    }

    public Set<String> getExtraBlacklistAddons() {
        return Collections.unmodifiableSet(extraBlacklistAddons);
    }

    public SoulInscriptionEffectListener getEffectListener() {
        if (effectListener == null) {
            effectListener = new SoulInscriptionEffectListener(plugin, this);
        }
        return effectListener;
    }

    public void loadConfig() {
        ConfigurationSection sec = plugin.getConfig().getConfigurationSection("soul-inscription");
        extraBlacklist.clear();
        extraBlacklistAddons.clear();
        if (sec == null) {
            enabled = true;
            energyPerTick = 512;
            totalProcessTicks = 40;
            elytraCostMultiplier = 1.0;
            return;
        }
        enabled = sec.getBoolean("enabled", true);
        energyPerTick = Math.max(16, sec.getInt("energy-per-sf-tick", 512));
        int durationSeconds = Math.max(2, sec.getInt("process-seconds", 20));
        totalProcessTicks = Math.max(4, durationSeconds * 2);
        elytraCostMultiplier = Math.clamp(sec.getDouble("elytra-cost-multiplier", 1.0), 0.1, 10.0);

        List<String> rawBl = sec.getStringList("blacklist-ids");
        for (String id : rawBl) {
            if (id != null && !id.isBlank()) {
                extraBlacklist.add(id.trim().toUpperCase(Locale.ROOT));
            }
        }
        List<String> rawAddonBl = sec.getStringList("blacklist-addons");
        for (String addon : rawAddonBl) {
            if (addon != null && !addon.isBlank()) {
                extraBlacklistAddons.add(addon.trim().toLowerCase(Locale.ROOT));
            }
        }
    }

    public void initializeDatabase() {
        this.repository = new SoulInscriptionRepository(plugin, plugin.getDatabaseManager());
        this.repository.initialize();
        sessionsByKey.clear();
        for (ForgeSession s : repository.loadAllSync()) {
            s.clearDirty();
            sessionsByKey.put(s.getBlockKey(), s);
        }
        plugin.getLogger().info("[SoulInscription] 已載入 " + sessionsByKey.size() + " 筆鑄魂銘刻工作階段。");
    }

    public void registerSlimefunItems() {
        if (!Bukkit.getPluginManager().isPluginEnabled("Slimefun")) {
            return;
        }
        if (slimefunRegistry == null) {
            slimefunRegistry = new SoulInscriptionSlimefunRegistry(plugin, this);
        }
        slimefunRegistry.register();
    }

    public void start() {
        if (started) {
            return;
        }
        started = true;
        validateBlacklistAtStartup();
        getEffectListener().start();
        int tickRate = resolveSlimefunTickRate();
        processTask = Bukkit.getScheduler().runTaskTimer(plugin, this::tickAllForges, tickRate, tickRate);
        autoSaveTask = Bukkit.getScheduler().runTaskTimer(plugin, this::flushDirtyIfNeeded, 600L, 600L);
    }

    @Override
    public void reload() {
        loadConfig();
        validateBlacklistAtStartup();
    }

    public void shutdown() {
        if (processTask != null) {
            processTask.cancel();
            processTask = null;
        }
        if (autoSaveTask != null) {
            autoSaveTask.cancel();
            autoSaveTask = null;
        }
        if (effectListener != null) {
            effectListener.stop();
        }
        clearAllVisuals();
        started = false;
        if (repository != null) {
            repository.saveAllSync(sessionsByKey.values());
        }
    }

    private void validateBlacklistAtStartup() {
        if (!Bukkit.getPluginManager().isPluginEnabled("Slimefun") || extraBlacklist.isEmpty()) {
            return;
        }
        List<String> missing = new ArrayList<>();
        for (String id : extraBlacklist) {
            if (SlimefunItem.getById(id) == null) {
                missing.add(id);
            }
        }
        if (!missing.isEmpty()) {
            plugin.getLogger().warning("[SoulInscription] 自訂黑名單中有 " + missing.size()
                    + " 個尚未安裝的 Slimefun ID（已安全忽略）：" + String.join(", ", missing));
        }
    }

    private int resolveSlimefunTickRate() {
        try {
            if (Bukkit.getPluginManager().isPluginEnabled("Slimefun") && Slimefun.getTickerTask() != null) {
                return Math.max(1, Slimefun.getTickerTask().getTickRate());
            }
        } catch (Throwable ignored) {
        }
        return 10;
    }

    private void flushDirtyIfNeeded() {
        if (repository == null) return;
        boolean any = false;
        for (ForgeSession s : sessionsByKey.values()) {
            if (s.isDirty()) {
                s.clearDirty();
                any = true;
            }
        }
        if (any) {
            repository.saveAllAsync(sessionsByKey.values());
        }
    }

    private void persistImmediatelyAsync() {
        if (repository == null) return;
        for (ForgeSession s : sessionsByKey.values()) {
            s.clearDirty();
        }
        repository.saveAllAsync(sessionsByKey.values());
    }

    // ==================== 領地與結構驗證 ====================

    private boolean isAdmin(Player player) {
        return player != null && (player.isOp() || player.hasPermission(ADMIN_PERM));
    }

    public boolean canPlaceCore(Player player, Block block) {
        if (isAdmin(player)) return true;
        ClaimManager cm = plugin.getClaimManager();
        if (cm != null && cm.settings().isEnabled()) {
            Claim claim = cm.getClaimAt(block.getLocation());
            if (claim != null && !cm.flagResolver().isAllowed(player, claim, LandFlag.PLACE)) {
                player.sendMessage(BaseMenu.colorizeItemText("&c你沒有在此領地放置鑄魂銘刻核心的權限。"));
                return false;
            }
        }
        return true;
    }

    public boolean canBreakCore(Player player, Block block) {
        if (isAdmin(player)) return true;
        ClaimManager cm = plugin.getClaimManager();
        if (cm != null && cm.settings().isEnabled()) {
            Claim claim = cm.getClaimAt(block.getLocation());
            if (claim != null) {
                boolean allowed = cm.flagResolver().isAllowed(player, claim, LandFlag.DESTROY)
                        && cm.flagResolver().isAllowed(player, claim, LandFlag.SF_MACHINE_BREAK);
                if (!allowed) {
                    player.sendMessage(BaseMenu.colorizeItemText("&c你沒有在此領地破壞鑄魂銘刻核心的權限。"));
                    return false;
                }
            }
        }
        return true;
    }

    public boolean canUseForge(Player player, Block coreBlock) {
        if (!enabled) {
            BaseMenu.sendConfigMessage(plugin, player, "messages.feature-not-enabled", "&e鑄魂銘刻台目前已停用。");
            return false;
        }
        if (plugin.getSoulProjectionManager() != null && plugin.getSoulProjectionManager().isProjecting(player)) {
            BaseMenu.sendConfigMessage(plugin, player, "messages.soul-action-blocked", "&e靈魂出竅期間無法操作鑄魂銘刻台，請先回魂！");
            return false;
        }
        if (isAdmin(player)) return true;
        ClaimManager cm = plugin.getClaimManager();
        if (cm != null && cm.settings().isEnabled()) {
            Claim claim = cm.getClaimAt(coreBlock.getLocation());
            if (claim != null) {
                boolean allowed = cm.flagResolver().isAllowed(player, claim, LandFlag.BUILD)
                        || (cm.flagResolver().isAllowed(player, claim, LandFlag.USE)
                                && cm.flagResolver().isAllowed(player, claim, LandFlag.SF_MACHINE_USE));
                if (!allowed) {
                    player.sendMessage(BaseMenu.colorizeItemText("&c你沒有在此領地操作他人鑄魂銘刻台的權限。"));
                    return false;
                }
            }
        }
        return true;
    }

    public boolean isStructureComplete(Block coreBlock) {
        if (coreBlock == null || slimefunRegistry == null) {
            return false;
        }
        MultiblockStructure struct = slimefunRegistry.getStructure();
        return MultiblockValidator.validate(struct, coreBlock, org.bukkit.block.BlockFace.NORTH).valid();
    }

    public void handleCoreInteract(Player player, Block coreBlock) {
        if (!canUseForge(player, coreBlock)) {
            return;
        }
        SoulInscriptionSlimefunRegistry.disableWardenSummon(coreBlock);
        if (!isStructureComplete(coreBlock)) {
            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.7f, 1.0f);
            player.sendMessage(BaseMenu.colorizeItemText(
                    "&e[鑄魂銘刻台] &73×3×2 祭壇結構尚未完成！請確認底層（四角哭泣黑曜石、四邊拋光黑石磚、中央靈魂土）與上層四角靈魂燈籠皆已正確擺放。"
                            + "\n&8提示：可手持 SFU 診斷板手右鍵核心檢查缺件，或輸入 &b/ponder &8觀看 3D 組裝動畫。"
            ));
            return;
        }
        String key = SoulInscriptionModels.makeBlockKey(coreBlock.getLocation());
        ForgeSession session = sessionsByKey.computeIfAbsent(key, k -> new ForgeSession(
                k,
                coreBlock.getWorld().getName(),
                coreBlock.getX(),
                coreBlock.getY(),
                coreBlock.getZ(),
                player.getUniqueId(),
                null, null, null, 0, totalProcessTicks, false
        ));
        new SoulInscriptionMenu(plugin, player, session.getBlockKey()).open();
    }

    public void handleCoreBroken(Block coreBlock, @Nullable Player breaker) {
        if (coreBlock == null) return;
        String key = SoulInscriptionModels.makeBlockKey(coreBlock.getLocation());
        removeVisual(key);
        ForgeSession removed = sessionsByKey.remove(key);
        if (removed == null) return;

        // 原子退還所有鎖定中的材料與成品，絕不遺失或複製
        Location dropLoc = coreBlock.getLocation().add(0.5, 0.5, 0.5);
        List<ItemStack> toReturn = new ArrayList<>();
        if (removed.getBaseItem() != null) toReturn.add(removed.getBaseItem());
        if (removed.getSourceItem() != null) toReturn.add(removed.getSourceItem());
        if (removed.getOutputItem() != null) toReturn.add(removed.getOutputItem());

        // 立即清空舊工作階段欄位並關閉所有正在檢視此核心的介面，徹底杜絕拆機瞬間點擊刷物
        removed.setRunning(false);
        removed.setPausedNoPower(false);
        removed.setProgressTicks(0);
        removed.setBaseItem(null);
        removed.setSourceItem(null);
        removed.setOutputItem(null);
        for (Player online : Bukkit.getOnlinePlayers()) {
            if (online.getOpenInventory().getTopInventory().getHolder() instanceof SoulInscriptionMenu menu
                    && key.equals(menu.getBlockKey())) {
                online.closeInventory();
            }
        }

        for (ItemStack item : toReturn) {
            if (breaker != null && breaker.isOnline()) {
                Map<Integer, ItemStack> left = breaker.getInventory().addItem(item);
                for (ItemStack extra : left.values()) {
                    coreBlock.getWorld().dropItemNaturally(dropLoc, extra);
                }
            } else {
                coreBlock.getWorld().dropItemNaturally(dropLoc, item);
            }
        }
        persistImmediatelyAsync();
    }

    // ==================== 原子化放料／取料／啟動／取消／領取 ====================

    public @Nullable ForgeSession getSession(String blockKey) {
        return blockKey != null ? sessionsByKey.get(blockKey) : null;
    }

    public int getCoreStoredEnergy(ForgeSession session) {
        Location loc = toLoadedLocation(session);
        if (loc == null) return 0;
        SlimefunItem sf = BlockStorage.check(loc);
        if (sf instanceof EnergyNetComponent comp && SoulInscriptionModels.FORGE_CORE_ID.equals(sf.getId())) {
            return comp.getCharge(loc);
        }
        return 0;
    }

    public int getCoreCapacity() {
        int peakPerTick = Math.max(energyPerTick, getEnergyPerTickFor(true));
        return Math.max(8_192, peakPerTick * 4);
    }

    private boolean isActiveSession(@Nullable ForgeSession session) {
        return session != null && sessionsByKey.get(session.getBlockKey()) == session;
    }

    public ServiceResult tryInsertFromPlayerSlot(Player player, ForgeSession session, int playerInvSlot) {
        if (!isActiveSession(session)) return ServiceResult.fail("messages.internal-error", "&c找不到銘刻台工作階段，核心可能已被拆除。");
        if (session.isRunning()) {
            return ServiceResult.fail("messages.soul-forge-locked", "&e鑄魂加工進行中，材料已鎖定；請先中止加工再更換材料。");
        }
        if (session.getOutputItem() != null) {
            return ServiceResult.fail("messages.soul-forge-claim-first", "&e請先點擊中央槽位領取已完成的銘刻成品！");
        }

        ItemStack clicked = player.getInventory().getItem(playerInvSlot);
        if (clicked == null || clicked.getType().isAir()) {
            return ServiceResult.fail("messages.soul-forge-empty-slot", "&7請點擊背包中的原版盔甲或 Slimefun 盔甲。");
        }
        if (clicked.getAmount() != 1) {
            return ServiceResult.fail("messages.soul-forge-single-only", "&c僅能放入單件（堆疊數為 1）的盔甲裝備。");
        }

        SlimefunItem sf = SlimefunItem.getByItem(clicked);
        boolean isSlimefun = sf != null;
        if (!isSlimefun) {
            // 純原版鞘翅自動投入右側來源槽（供原版胸甲融合）
            if (clicked.getType() == Material.ELYTRA) {
                if (session.getSourceItem() != null) {
                    return ServiceResult.fail("messages.soul-forge-source-occupied", "&e來源槽已有裝備，請先單擊來源槽取回後再更換。");
                }
                ItemStack moved = clicked.clone();
                player.getInventory().setItem(playerInvSlot, null);
                session.setSourceItem(moved);
                session.setOwnerUuid(player.getUniqueId());
                persistImmediatelyAsync();
                return ServiceResult.ok("messages.soul-forge-source-placed", "&a已放入原版鞘翅作為滑翔來源（需搭配左側原版胸甲）！");
            }
            if (SoulInscriptionModels.ArmorSlot.fromArmorMaterial(clicked.getType()) == null) {
                return ServiceResult.fail("messages.soul-forge-not-armor",
                        "&c僅接受四部位原版盔甲（頭盔／胸甲／護腿／靴子）或純原版鞘翅。");
            }
            if (session.getBaseItem() != null) {
                return ServiceResult.fail("messages.soul-forge-base-occupied", "&e基底槽已有裝備，請先單擊基底槽取回後再更換。");
            }
            ItemStack moved = clicked.clone();
            player.getInventory().setItem(playerInvSlot, null);
            session.setBaseItem(moved);
            session.setOwnerUuid(player.getUniqueId());
            persistImmediatelyAsync();
            return ServiceResult.ok("messages.soul-forge-base-placed", "&a已放入原版基底裝備！");
        } else {
            if (clicked.getType() == Material.ELYTRA) {
                return ServiceResult.fail("messages.soul-forge-sf-elytra-blocked",
                        "&c僅限純原版鞘翅作為滑翔來源（禁止使用 Slimefun 特殊鞘翅，避免遺失其專屬能力）。");
            }
            boolean isArmorOrProtective = (sf instanceof SlimefunArmorPiece) || (sf instanceof ProtectiveArmor);
            if (SoulInscriptionModels.ArmorSlot.fromSourceMaterial(clicked.getType(), true, isArmorOrProtective) == null) {
                return ServiceResult.fail("messages.soul-forge-source-not-armor",
                        "&c效果來源僅接受四部位 Slimefun 盔甲（含頭顱材質擴充頭盔）或純原版鞘翅。");
            }
            if (SoulInscriptionRules.isBlacklistedSlimefunItem(sf, extraBlacklist, extraBlacklistAddons)) {
                return ServiceResult.fail("messages.soul-forge-blacklisted",
                        "&c此 Slimefun 盔甲位於禁止銘刻黑名單（噴射裝／太空衣／彩虹裝，或 SlimeTinker／FoxyMachines／Obsidian-Armor 自訂事件甲）。");
            }
            if (session.getSourceItem() != null) {
                return ServiceResult.fail("messages.soul-forge-source-occupied", "&e來源槽已有裝備，請先單擊來源槽取回後再更換。");
            }
            ItemStack moved = clicked.clone();
            player.getInventory().setItem(playerInvSlot, null);
            session.setSourceItem(moved);
            session.setOwnerUuid(player.getUniqueId());
            persistImmediatelyAsync();
            return ServiceResult.ok("messages.soul-forge-source-placed", "&a已放入 Slimefun 效果來源裝備！");
        }
    }

    public ServiceResult withdrawBase(Player player, ForgeSession session) {
        if (!isActiveSession(session) || session.getBaseItem() == null) {
            return ServiceResult.fail("messages.soul-forge-empty", "&7基底槽目前為空。");
        }
        if (session.isRunning()) {
            return ServiceResult.fail("messages.soul-forge-locked", "&e加工中材料已鎖定，請先點「中止並退回材料」。");
        }
        ItemStack item = session.getBaseItem();
        session.setBaseItem(null);
        giveOrDrop(player, item);
        persistImmediatelyAsync();
        return ServiceResult.ok("messages.soul-forge-withdrawn", "&e已取回原版基底裝備。");
    }

    public ServiceResult withdrawSource(Player player, ForgeSession session) {
        if (!isActiveSession(session) || session.getSourceItem() == null) {
            return ServiceResult.fail("messages.soul-forge-empty", "&7來源槽目前為空。");
        }
        if (session.isRunning()) {
            return ServiceResult.fail("messages.soul-forge-locked", "&e加工中材料已鎖定，請先點「中止並退回材料」。");
        }
        ItemStack item = session.getSourceItem();
        session.setSourceItem(null);
        giveOrDrop(player, item);
        persistImmediatelyAsync();
        return ServiceResult.ok("messages.soul-forge-withdrawn", "&e已取回 Slimefun 來源裝備。");
    }

    public ServiceResult startForging(Player player, ForgeSession session) {
        if (!isActiveSession(session)) return ServiceResult.fail("messages.internal-error", "&c找不到銘刻台，核心可能已被拆除。");
        if (!enabled) return ServiceResult.fail("messages.feature-not-enabled", "&e鑄魂銘刻台目前已停用。");
        if (session.isRunning()) return ServiceResult.fail("messages.soul-forge-already-running", "&e鑄魂加工正在進行中。");
        if (session.getOutputItem() != null) {
            return ServiceResult.fail("messages.soul-forge-claim-first", "&e請先領取已完成之成品！");
        }

        Location loc = toLoadedLocation(session);
        if (loc == null || !isStructureComplete(loc.getBlock())) {
            return ServiceResult.fail("messages.soul-forge-incomplete", "&c多方塊祭壇結構不完整，無法啟動鑄魂！");
        }

        ValidationResult check = SoulInscriptionRules.validateRuntimePair(
                plugin, session.getBaseItem(), session.getSourceItem(), extraBlacklist, extraBlacklistAddons
        );
        if (!check.valid()) {
            return ServiceResult.fail("messages.soul-forge-invalid", check.message());
        }

        boolean isElytra = SoulInscriptionModels.isElytraGliderSource(check.sourceId());
        int reqTicks = getProcessTicksFor(isElytra);
        int reqEnergyPerTick = getEnergyPerTickFor(isElytra);

        session.setOwnerUuid(player.getUniqueId());
        session.setProgressTicks(0);
        session.setTotalTicks(reqTicks);
        session.setRunning(true);
        session.setPausedNoPower(false);
        persistImmediatelyAsync();

        loc.getWorld().playSound(loc, Sound.BLOCK_BEACON_ACTIVATE, 0.75f, 1.35f);
        updateWorldVisual(session, loc);
        return ServiceResult.ok("messages.soul-forge-started",
                "&3✦ 已啟動鑄魂銘刻！&7消耗 &b" + (reqEnergyPerTick * reqTicks)
                        + " J &7｜ 約 &e" + Math.max(1, reqTicks / 2) + " 秒（斷電將自動暫停不吃料）。");
    }

    public ServiceResult cancelForging(Player player, ForgeSession session) {
        if (!isActiveSession(session) || !session.isRunning()) {
            return ServiceResult.fail("messages.soul-forge-not-running", "&7目前沒有進行中的鑄魂加工。");
        }
        ItemStack base = session.getBaseItem();
        ItemStack source = session.getSourceItem();
        session.setRunning(false);
        session.setProgressTicks(0);
        session.setPausedNoPower(false);
        session.setBaseItem(null);
        session.setSourceItem(null);

        if (base != null) giveOrDrop(player, base);
        if (source != null) giveOrDrop(player, source);
        removeVisual(session.getBlockKey());
        persistImmediatelyAsync();
        return ServiceResult.ok("messages.soul-forge-cancelled", "&e已中止鑄魂加工，原版基底與 Slimefun 來源裝備皆已原樣退還。");
    }

    public ServiceResult claimOutput(Player player, ForgeSession session) {
        if (!isActiveSession(session) || session.getOutputItem() == null) {
            return ServiceResult.fail("messages.soul-forge-no-output", "&7目前尚無可領取的銘刻成品。");
        }
        ItemStack output = session.getOutputItem();
        session.setOutputItem(null);
        session.setProgressTicks(0);
        session.setRunning(false);
        session.setPausedNoPower(false);

        giveOrDrop(player, output);
        removeVisual(session.getBlockKey());
        persistImmediatelyAsync();
        return ServiceResult.ok("messages.soul-forge-claimed", "&a✦ 已成功領取鑄魂銘刻成品！");
    }

    private static void giveOrDrop(Player player, ItemStack item) {
        Map<Integer, ItemStack> left = player.getInventory().addItem(item);
        for (ItemStack extra : left.values()) {
            player.getWorld().dropItemNaturally(player.getLocation(), extra);
        }
    }

    // ==================== 供電加工迴圈與世界全息／粒子 ====================

    private void tickAllForges() {
        if (!Bukkit.getPluginManager().isPluginEnabled("Slimefun")) {
            return;
        }
        for (ForgeSession session : sessionsByKey.values()) {
            Location loc = toLoadedLocation(session);
            if (loc == null) {
                removeVisual(session.getBlockKey());
                continue;
            }
            if (!session.isRunning()) {
                if (session.getOutputItem() != null) {
                    updateWorldVisual(session, loc);
                } else {
                    removeVisual(session.getBlockKey());
                }
                continue;
            }
            if (!enabled) {
                session.setPausedNoPower(true);
                updateWorldVisual(session, loc);
                continue;
            }
            Block coreBlock = loc.getBlock();
            SlimefunItem sf = BlockStorage.check(coreBlock);
            if (!(sf instanceof EnergyNetComponent coreComp) || !SoulInscriptionModels.FORGE_CORE_ID.equals(sf.getId())) {
                continue;
            }
            if (!isStructureComplete(coreBlock)) {
                session.setPausedNoPower(true);
                updateWorldVisual(session, loc);
                continue;
            }

            int stepEnergy = getEnergyPerTickFor(isVanillaElytraStack(session.getSourceItem()));
            int charge = coreComp.getCharge(loc);
            if (charge < stepEnergy) {
                session.setPausedNoPower(true);
                updateWorldVisual(session, loc);
                continue;
            }

            // 原子扣電並推進進度
            coreComp.removeCharge(loc, stepEnergy);
            session.setPausedNoPower(false);
            session.setProgressTicks(session.getProgressTicks() + 1);

            spawnForgeParticles(loc);

            if (session.getProgressTicks() >= session.getTotalTicks()) {
                completeForgeAtomically(session, loc);
            } else {
                updateWorldVisual(session, loc);
            }
        }
    }

    private void completeForgeAtomically(ForgeSession session, Location loc) {
        ItemStack base = session.getBaseItem();
        ItemStack source = session.getSourceItem();
        ValidationResult check = SoulInscriptionRules.validateRuntimePair(
                plugin, base, source, extraBlacklist, extraBlacklistAddons
        );
        if (!check.valid() || base == null || source == null) {
            // 防呆：若條件已失效，暫停並保留材料
            session.setRunning(false);
            session.setProgressTicks(0);
            removeVisual(session.getBlockKey());
            persistImmediatelyAsync();
            return;
        }

        InscriptionData data = new InscriptionData(check.sourceId(), check.sourceDisplayName(), check.setId());
        ItemStack crafted = SoulInscriptionRules.applyInscription(plugin, base, data);

        // 原子清除材料並生成成品（防複製）
        session.setBaseItem(null);
        session.setSourceItem(null);
        session.setOutputItem(crafted);
        session.setRunning(false);
        session.setPausedNoPower(false);
        session.setProgressTicks(session.getTotalTicks());
        persistImmediatelyAsync();

        World w = loc.getWorld();
        w.playSound(loc, Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.7f, 1.2f);
        w.spawnParticle(Particle.SOUL, loc.clone().add(0.5, 1.3, 0.5), 18, 0.4, 0.4, 0.4, 0.04);
        updateWorldVisual(session, loc);
    }

    private void spawnForgeParticles(Location coreLoc) {
        World world = coreLoc.getWorld();
        if (world == null) return;
        Location center = coreLoc.clone().add(0.5, 1.25, 0.5);
        for (Player p : world.getPlayers()) {
            if (p.getLocation().distanceSquared(center) > 24.0 * 24.0) {
                continue;
            }
            boolean bedrock = InputValidator.isBedrockPlayer(p);
            int flameCount = bedrock ? 2 : 6;
            int enchantCount = bedrock ? 3 : 10;
            p.spawnParticle(Particle.SOUL_FIRE_FLAME, center, flameCount, 0.45, 0.25, 0.45, 0.015);
            p.spawnParticle(Particle.ENCHANT, center, enchantCount, 0.75, 0.5, 0.75, 0.3);
        }
    }

    private void updateWorldVisual(ForgeSession session, Location coreLoc) {
        String key = session.getBlockKey();
        WorldVisual visual = activeVisuals.get(key);
        World world = coreLoc.getWorld();
        if (world == null) return;

        ItemStack displayStack = (session.getOutputItem() != null) ? session.getOutputItem() : session.getBaseItem();
        if (displayStack == null) {
            removeVisual(key);
            return;
        }

        if (visual == null || !visual.isValid()) {
            removeVisual(key);
            Location itemLoc = coreLoc.clone().add(0.5, 1.35, 0.5);
            Location textLoc = coreLoc.clone().add(0.5, 1.95, 0.5);

            ItemDisplay itemDisp = world.spawn(itemLoc, ItemDisplay.class, d -> {
                d.setPersistent(false);
                d.setItemStack(displayStack);
                d.setBillboard(Display.Billboard.VERTICAL);
                d.setTransformation(new Transformation(
                        new Vector3f(0f, 0f, 0f),
                        new AxisAngle4f(0f, 0f, 1f, 0f),
                        new Vector3f(0.65f, 0.65f, 0.65f),
                        new AxisAngle4f(0f, 0f, 1f, 0f)
                ));
            });
            TextDisplay textDisp = world.spawn(textLoc, TextDisplay.class, t -> {
                t.setPersistent(false);
                t.setBillboard(Display.Billboard.CENTER);
                t.setBackgroundColor(Color.fromARGB(130, 10, 18, 28));
                t.setSeeThrough(false);
            });
            visual = new WorldVisual(itemDisp.getUniqueId(), textDisp.getUniqueId());
            activeVisuals.put(key, visual);
        }

        Entity rawItem = Bukkit.getEntity(visual.itemDisplayUuid());
        if (rawItem instanceof ItemDisplay itemDisp) {
            itemDisp.setItemStack(displayStack);
        }
        Entity rawText = Bukkit.getEntity(visual.textDisplayUuid());
        if (rawText instanceof TextDisplay textDisp) {
            String label;
            if (session.getOutputItem() != null) {
                label = "&a&l✔ 鑄魂銘刻完成\n&e點擊核心領取成品";
            } else if (session.isPausedNoPower()) {
                int pct = (int) Math.round(session.progressRatio() * 100.0);
                label = "&c⚡ 電力不足／結構不完整（已暫停 " + pct + "%）\n&7恢復供電後將無縫續跑";
            } else {
                int pct = (int) Math.round(session.progressRatio() * 100.0);
                label = "&3✦ 鑄魂銘刻中 &b" + pct + "%\n" + buildProgressBar(session.progressRatio());
            }
            textDisp.text(BaseMenu.colorizeItemText(label));
        }
    }

    private static String buildProgressBar(double ratio) {
        int filled = (int) Math.round(Math.max(0.0, Math.min(1.0, ratio)) * 10.0);
        return "&b" + "█".repeat(filled) + "&8" + "█".repeat(10 - filled);
    }

    private void removeVisual(String blockKey) {
        WorldVisual v = activeVisuals.remove(blockKey);
        if (v == null) return;
        Entity e1 = Bukkit.getEntity(v.itemDisplayUuid());
        if (e1 != null) e1.remove();
        Entity e2 = Bukkit.getEntity(v.textDisplayUuid());
        if (e2 != null) e2.remove();
    }

    private void clearAllVisuals() {
        for (String key : new ArrayList<>(activeVisuals.keySet())) {
            removeVisual(key);
        }
    }

    private @Nullable Location toLoadedLocation(ForgeSession session) {
        if (session == null) return null;
        World w = Bukkit.getWorld(session.getWorldName());
        if (w == null || !w.isChunkLoaded(session.getX() >> 4, session.getZ() >> 4)) {
            return null;
        }
        return new Location(w, session.getX(), session.getY(), session.getZ());
    }

    // ==================== 爆炸與活塞保護 ====================

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPistonExtend(BlockPistonExtendEvent event) {
        for (Block b : event.getBlocks()) {
            if (isForgeCoreBlock(b)) {
                event.setCancelled(true);
                return;
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPistonRetract(BlockPistonRetractEvent event) {
        for (Block b : event.getBlocks()) {
            if (isForgeCoreBlock(b)) {
                event.setCancelled(true);
                return;
            }
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onEntityExplode(EntityExplodeEvent event) {
        for (Block b : event.blockList()) {
            if (sessionsByKey.containsKey(SoulInscriptionModels.makeBlockKey(b.getLocation()))) {
                handleCoreBroken(b, null);
            }
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBlockExplode(BlockExplodeEvent event) {
        for (Block b : event.blockList()) {
            if (sessionsByKey.containsKey(SoulInscriptionModels.makeBlockKey(b.getLocation()))) {
                handleCoreBroken(b, null);
            }
        }
    }

    private boolean isForgeCoreBlock(Block b) {
        if (sessionsByKey.containsKey(SoulInscriptionModels.makeBlockKey(b.getLocation()))) {
            return true;
        }
        try {
            SlimefunItem sf = BlockStorage.check(b);
            return sf != null && SoulInscriptionModels.FORGE_CORE_ID.equals(sf.getId());
        } catch (Throwable ignored) {
            return false;
        }
    }

    private record WorldVisual(UUID itemDisplayUuid, UUID textDisplayUuid) {
        boolean isValid() {
            Entity e1 = Bukkit.getEntity(itemDisplayUuid);
            Entity e2 = Bukkit.getEntity(textDisplayUuid);
            return e1 != null && e1.isValid() && e2 != null && e2.isValid();
        }
    }
}
