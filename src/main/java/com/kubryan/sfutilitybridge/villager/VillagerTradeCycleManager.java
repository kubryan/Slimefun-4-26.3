package com.kubryan.sfutilitybridge.villager;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import com.kubryan.sfutilitybridge.land.Claim;
import com.kubryan.sfutilitybridge.land.ClaimManager;
import com.kubryan.sfutilitybridge.land.LandFlag;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.entity.HumanEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Villager;
import org.bukkit.entity.memory.MemoryKey;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.InventoryView;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.MenuType;
import org.bukkit.inventory.MerchantInventory;
import org.bukkit.inventory.MerchantRecipe;
import org.bukkit.inventory.view.MerchantView;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.scheduler.BukkitTask;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;

/**
 * 純伺服器端類 Trade Cycling 村民交易無縫刷新系統：
 * - Java 玩家：在未鎖定職業村民的原生交易視窗內按 F（SWAP_OFFHAND）即時重置交易並無縫重開原生視窗。
 * - 基岩版／跨端通用：可於 Shift + 右鍵村民背包介面點擊第 9 格綠寶石，或直接執行 /vt 刷新並開啟交易視窗。
 * - 交易視窗標題列動態顯示操作提示、3 秒冷卻倒數與珍稀／個人關注附魔防刷過頭警告。
 * - 嚴格對齊 Trade Cycling 規則：僅限成年、未交易過（經驗 0 且 Lv.1）、擁有合法已綁定工作方塊的職業村民，整合領地 CONTAINER 權限。
 */
public final class VillagerTradeCycleManager implements Listener {

    private static final double MAX_INTERACT_DIST_SQ = 64.0;
    private static final LegacyComponentSerializer LEGACY = LegacyComponentSerializer.legacySection();

    private final SFUtilityBridge plugin;
    private final NamespacedKey fKeyEnabledPdcKey;
    private final NamespacedKey personalTargetsPdcKey;

    /** playerUuid -> 最後一次成功刷新交易的時間戳（毫秒） */
    private final Map<UUID, Long> lastCycleAtMs = new ConcurrentHashMap<>();
    /** playerUuid -> 防刷過頭二次確認狀態 */
    private final Map<UUID, PendingConfirm> pendingConfirms = new ConcurrentHashMap<>();
    /** playerUuid -> 目前開啟的增強版原生交易視窗會話（用於標題列即時倒數與狀態刷新） */
    private final Map<UUID, TradeSession> activeSessions = new ConcurrentHashMap<>();

    private BukkitTask titleUpdaterTask;

    private boolean enabled;
    private long cooldownMs;
    private long confirmWindowMs;
    private int maxPersonalTargets;
    private List<VillagerTradeCatalog.ProtectedRule> builtinRules = List.of();

    public VillagerTradeCycleManager(SFUtilityBridge plugin) {
        this.plugin = plugin;
        this.fKeyEnabledPdcKey = new NamespacedKey(plugin, "villager_trade_f_enabled");
        this.personalTargetsPdcKey = new NamespacedKey(plugin, "villager_trade_targets");
        reload();
    }

    public void reload() {
        this.enabled = plugin.getConfig().getBoolean("villager-trade-cycle.enabled", true);
        this.cooldownMs = Math.max(0L, plugin.getConfig().getLong("villager-trade-cycle.cooldown-ms", 3000L));
        this.confirmWindowMs = Math.max(2000L, plugin.getConfig().getLong("villager-trade-cycle.confirm-window-ms", 8000L));
        this.maxPersonalTargets = Math.max(1, Math.min(20,
                plugin.getConfig().getInt("villager-trade-cycle.max-personal-targets",
                        VillagerTradeCatalog.DEFAULT_MAX_PERSONAL_TARGETS)));

        List<String> rawRules = plugin.getConfig().getStringList("villager-trade-cycle.protected-enchantments");
        if (rawRules.isEmpty() && !plugin.getConfig().contains("villager-trade-cycle.protected-enchantments")) {
            rawRules = VillagerTradeCatalog.defaultProtectedRuleStrings();
        }
        this.builtinRules = VillagerTradeCatalog.parseProtectedRules(rawRules);

        if (!enabled) {
            stopTitleUpdater();
            activeSessions.clear();
            pendingConfirms.clear();
        }
    }

    public void shutdown() {
        stopTitleUpdater();
        activeSessions.clear();
        pendingConfirms.clear();
        lastCycleAtMs.clear();
    }

    public boolean isFeatureEnabled() {
        return enabled;
    }

    public long getCooldownMs() {
        return cooldownMs;
    }

    public long getConfirmWindowMs() {
        return confirmWindowMs;
    }

    public int getMaxPersonalTargets() {
        return maxPersonalTargets;
    }

    public List<VillagerTradeCatalog.ProtectedRule> getBuiltinRules() {
        return builtinRules;
    }

    // =========================================================================
    // 玩家個人偏好（PDC 持久化：交易內 F 鍵開關 + 個人關注附魔清單）
    // =========================================================================

    public boolean isFKeyEnabled(Player player) {
        if (player == null) {
            return true;
        }
        Byte stored = player.getPersistentDataContainer().get(fKeyEnabledPdcKey, PersistentDataType.BYTE);
        return stored == null || stored != 0;
    }

    public boolean toggleFKeyEnabled(Player player) {
        boolean next = !isFKeyEnabled(player);
        player.getPersistentDataContainer().set(fKeyEnabledPdcKey, PersistentDataType.BYTE, (byte) (next ? 1 : 0));
        return next;
    }

    public List<String> getPersonalTargets(Player player) {
        if (player == null) {
            return List.of();
        }
        String raw = player.getPersistentDataContainer().get(personalTargetsPdcKey, PersistentDataType.STRING);
        return Collections.unmodifiableList(VillagerTradeCatalog.deserializePersonalTargets(raw, maxPersonalTargets));
    }

    public TargetEditResult addPersonalTarget(Player player, String rawInput) {
        String key = VillagerTradeCatalog.resolveEnchantKey(rawInput);
        if (key == null) {
            return new TargetEditResult(TargetEditStatus.UNKNOWN_ENCHANT, null);
        }
        PersistentDataContainer pdc = player.getPersistentDataContainer();
        List<String> current = VillagerTradeCatalog.deserializePersonalTargets(
                pdc.get(personalTargetsPdcKey, PersistentDataType.STRING), maxPersonalTargets);
        if (current.contains(key)) {
            return new TargetEditResult(TargetEditStatus.ALREADY_EXISTS, key);
        }
        if (current.size() >= maxPersonalTargets) {
            return new TargetEditResult(TargetEditStatus.LIMIT_REACHED, key);
        }
        current.add(key);
        pdc.set(personalTargetsPdcKey, PersistentDataType.STRING, VillagerTradeCatalog.serializePersonalTargets(current));
        return new TargetEditResult(TargetEditStatus.ADDED, key);
    }

    public TargetEditResult removePersonalTarget(Player player, String rawInput) {
        String key = VillagerTradeCatalog.resolveEnchantKey(rawInput);
        if (key == null) {
            return new TargetEditResult(TargetEditStatus.UNKNOWN_ENCHANT, null);
        }
        PersistentDataContainer pdc = player.getPersistentDataContainer();
        List<String> current = VillagerTradeCatalog.deserializePersonalTargets(
                pdc.get(personalTargetsPdcKey, PersistentDataType.STRING), maxPersonalTargets);
        if (!current.remove(key)) {
            return new TargetEditResult(TargetEditStatus.NOT_FOUND, key);
        }
        if (current.isEmpty()) {
            pdc.remove(personalTargetsPdcKey);
        } else {
            pdc.set(personalTargetsPdcKey, PersistentDataType.STRING, VillagerTradeCatalog.serializePersonalTargets(current));
        }
        return new TargetEditResult(TargetEditStatus.REMOVED, key);
    }

    public int clearPersonalTargets(Player player) {
        PersistentDataContainer pdc = player.getPersistentDataContainer();
        List<String> current = VillagerTradeCatalog.deserializePersonalTargets(
                pdc.get(personalTargetsPdcKey, PersistentDataType.STRING), maxPersonalTargets);
        int count = current.size();
        pdc.remove(personalTargetsPdcKey);
        return count;
    }

    public enum TargetEditStatus {
        ADDED,
        REMOVED,
        ALREADY_EXISTS,
        NOT_FOUND,
        LIMIT_REACHED,
        UNKNOWN_ENCHANT
    }

    public record TargetEditResult(TargetEditStatus status, String resolvedKey) {
    }

    // =========================================================================
    // 資格驗證（嚴格對齊 Trade Cycling 規則，不限白天／夜晚工作時段）
    // =========================================================================

    public record EligibilityResult(boolean eligible, String reasonMessage) {
        public static EligibilityResult ok() {
            return new EligibilityResult(true, null);
        }

        public static EligibilityResult deny(String reasonMessage) {
            return new EligibilityResult(false, reasonMessage);
        }
    }

    public EligibilityResult checkEligibility(Player player, Villager villager) {
        if (!enabled) {
            return EligibilityResult.deny("&c村民交易刷新功能目前已停用。");
        }
        if (player == null || !player.isOnline()) {
            return EligibilityResult.deny("&c玩家狀態無效。");
        }
        if (plugin.getSoulProjectionManager() != null && plugin.getSoulProjectionManager().isProjecting(player)) {
            return EligibilityResult.deny("&c靈魂出竅狀態下無法刷新村民交易。");
        }
        if (villager == null || !villager.isValid() || villager.isDead()) {
            return EligibilityResult.deny("&c目標村民已不存在或超出範圍。");
        }
        if (villager.hasMetadata("NPC")) {
            return EligibilityResult.deny("&c伺服器 NPC 村民無法刷新交易。");
        }
        if (!villager.isAdult()) {
            return EligibilityResult.deny("&e幼年村民尚未就職，無法刷新交易。");
        }
        if (!player.getWorld().equals(villager.getWorld())
                || player.getLocation().distanceSquared(villager.getLocation()) > MAX_INTERACT_DIST_SQ) {
            return EligibilityResult.deny("&e你距離這隻村民太遠了，請靠近一點再刷新。");
        }
        HumanEntity currentTrader = villager.getTrader();
        if (currentTrader != null && !currentTrader.getUniqueId().equals(player.getUniqueId())) {
            return EligibilityResult.deny("&e目前已有其他玩家正在與這隻村民交易，請稍候再試。");
        }
        if (villager.getVillagerExperience() > 0 || villager.getVillagerLevel() > 1) {
            return EligibilityResult.deny("&c此村民已經交易過並鎖定職業，無法再刷新交易內容。");
        }
        Villager.Profession profession = villager.getProfession();
        if (profession == Villager.Profession.NONE || profession == Villager.Profession.NITWIT) {
            return EligibilityResult.deny("&e此村民目前沒有職業，請先為他放置對應的工作方塊。");
        }
        if (!hasValidJobSite(villager, profession)) {
            return EligibilityResult.deny("&e此村民目前沒有綁定有效的工作方塊，請確認對應工作台已放置在附近。");
        }
        ClaimManager cm = plugin.getClaimManager();
        if (cm != null && cm.settings().isEnabled()) {
            Claim claim = cm.getClaimAt(villager.getLocation());
            if (claim != null && !cm.flagResolver().isAllowed(player, claim, LandFlag.CONTAINER)) {
                return EligibilityResult.deny("&c你在此領地沒有容器權限，無法刷新這隻村民的交易。");
            }
        }
        return EligibilityResult.ok();
    }

    private boolean hasValidJobSite(Villager villager, Villager.Profession profession) {
        Location jobSite = villager.getMemory(MemoryKey.JOB_SITE);
        if (jobSite == null) {
            return false;
        }
        World world = jobSite.getWorld();
        if (world == null || !world.equals(villager.getWorld())) {
            return false;
        }
        if (!world.isChunkLoaded(jobSite.getBlockX() >> 4, jobSite.getBlockZ() >> 4)) {
            return false;
        }
        Set<Material> expected = VillagerTradeCatalog.expectedJobSites(profession);
        if (expected.isEmpty()) {
            return false;
        }
        return expected.contains(jobSite.getBlock().getType());
    }

    // =========================================================================
    // 核心入口：一般右鍵強化原生標題 + 交易內按 F 觸發刷新 + /vt / 綠寶石入口
    // =========================================================================

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPlayerInteractEntity(PlayerInteractEntityEvent event) {
        if (!enabled || event.getHand() != EquipmentSlot.HAND) {
            return;
        }
        Player player = event.getPlayer();
        if (player.isSneaking()) {
            return;
        }
        Material mainHand = player.getInventory().getItemInMainHand().getType();
        if (mainHand == Material.LEAD || mainHand == Material.NAME_TAG) {
            return;
        }
        if (!(event.getRightClicked() instanceof Villager villager)) {
            return;
        }

        // 不符資格的村民（例如已鎖定交易、無工作方塊或 NPC）交還原版交易視窗處理，絕不干擾正常交易
        EligibilityResult eligibility = checkEligibility(player, villager);
        if (!eligibility.eligible()) {
            return;
        }

        boolean bedrock = isBedrockPlayer(player);
        // 若 Java 玩家主動關閉交易內 F 鍵且非基岩版，仍直接開啟強化標題讓防刷過頭/狀態顯示一致；
        // 但標題僅在 F 鍵啟用時顯示「按 F 刷新」，關閉時顯示「/vt 刷新」
        event.setCancelled(true);
        openEnhancedMerchantView(player, villager, bedrock);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onInventoryClick(InventoryClickEvent event) {
        if (!enabled) {
            return;
        }
        if (!(event.getWhoClicked() instanceof Player player)) {
            return;
        }
        if (!(event.getView().getTopInventory() instanceof MerchantInventory merchantInv)) {
            return;
        }
        if (event.getClick() != ClickType.SWAP_OFFHAND) {
            return;
        }
        if (!isFKeyEnabled(player)) {
            return;
        }
        if (!(merchantInv.getMerchant() instanceof Villager villager)) {
            return;
        }

        // 攔截原生交易視窗內的 F 鍵交換副手事件，轉為無縫刷新村民交易
        event.setCancelled(true);
        tryCycleTrade(player, villager, true);
    }

    @EventHandler
    public void onInventoryClose(InventoryCloseEvent event) {
        if (event.getPlayer() instanceof Player player) {
            activeSessions.remove(player.getUniqueId());
            maybeStopTitleUpdater();
        }
    }

    @EventHandler
    public void onEntityDeath(EntityDeathEvent event) {
        UUID entityId = event.getEntity().getUniqueId();
        activeSessions.values().removeIf(s -> s.villagerUuid.equals(entityId));
        pendingConfirms.values().removeIf(c -> c.villagerUuid.equals(entityId));
        maybeStopTitleUpdater();
    }

    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent event) {
        UUID uuid = event.getPlayer().getUniqueId();
        activeSessions.remove(uuid);
        pendingConfirms.remove(uuid);
        lastCycleAtMs.remove(uuid);
        maybeStopTitleUpdater();
    }

    /**
     * 嘗試刷新指定村民的交易內容。
     *
     * @param player        操作玩家
     * @param villager      目標村民
     * @param reopenTradeUi 刷新後是否自動開啟／無縫重開原生交易視窗
     * @return true 代表本次實際執行了交易重置；false 代表被資格、冷卻或防刷過頭保護攔截
     */
    public boolean tryCycleTrade(Player player, Villager villager, boolean reopenTradeUi) {
        EligibilityResult eligibility = checkEligibility(player, villager);
        if (!eligibility.eligible()) {
            player.sendMessage(BaseMenu.colorizeItemText(eligibility.reasonMessage()));
            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.7f, 1.0f);
            return false;
        }

        long now = System.currentTimeMillis();
        long remainingMs = getRemainingCooldownMs(player.getUniqueId(), now);
        if (remainingMs > 0L) {
            String secText = String.format("%.1f", remainingMs / 1000.0);
            player.sendMessage(BaseMenu.colorizeItemText("&e刷新冷卻中，請再等 &f" + secText + " 秒&e。"));
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.55f, 0.75f);
            refreshActiveSessionTitle(player, villager);
            return false;
        }

        // 防刷過頭檢查：比對目前交易是否命中內建珍稀附魔或玩家個人關注清單
        Set<String> personalTargets = new LinkedHashSet<>(getPersonalTargets(player));
        List<VillagerTradeCatalog.MatchedOffer> currentHits =
                VillagerTradeCatalog.matchVillagerRecipes(villager.getRecipes(), builtinRules, personalTargets);
        if (!currentHits.isEmpty()) {
            String sig = buildMatchSignature(currentHits);
            PendingConfirm existing = pendingConfirms.get(player.getUniqueId());
            boolean confirmed = existing != null
                    && existing.villagerUuid.equals(villager.getUniqueId())
                    && existing.signature.equals(sig)
                    && now <= existing.expiresAtMs;
            if (!confirmed) {
                String primaryLabel = currentHits.get(0).shortLabel();
                pendingConfirms.put(player.getUniqueId(),
                        new PendingConfirm(villager.getUniqueId(), sig, primaryLabel, now + confirmWindowMs));
                long winSec = Math.max(1L, Math.round(confirmWindowMs / 1000.0));
                player.sendMessage(BaseMenu.colorizeItemText(
                        "&6&l⚠ 防刷過頭保護！ &e目前交易包含 " + formatHitsSummary(currentHits)
                                + "&e，若確定要放棄請在 &f" + winSec + " 秒&e內再按一次確認刷新。"));
                player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 0.85f, 1.45f);
                refreshActiveSessionTitle(player, villager);
                return false;
            }
        }

        // 確認通過：清除二次確認狀態，安全退回交易格內未完成交易的物品，避免重置視窗時遺失或複製
        pendingConfirms.remove(player.getUniqueId());
        returnMerchantInputItems(player);

        // 執行原版交易重置並立即取得新一輪交易表
        villager.resetOffers();
        List<MerchantRecipe> freshRecipes = villager.getRecipes();
        lastCycleAtMs.put(player.getUniqueId(), now);

        // 檢查新一輪交易是否命中珍稀／個人關注附魔
        List<VillagerTradeCatalog.MatchedOffer> newHits =
                VillagerTradeCatalog.matchVillagerRecipes(freshRecipes, builtinRules, personalTargets);

        // 粒子與音效回饋
        Location fxLoc = villager.getLocation().add(0.0, 1.5, 0.0);
        if (!newHits.isEmpty()) {
            player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.75f, 1.35f);
            villager.getWorld().spawnParticle(Particle.HAPPY_VILLAGER, fxLoc, 14, 0.45, 0.45, 0.45, 0.05);
            player.sendMessage(BaseMenu.colorizeItemText(
                    "&6&l★ 刷出稀有／關注交易！ &f" + VillagerTradeCatalog.formatProfession(villager.getProfession())
                            + " &7▸ " + formatHitsSummary(newHits)));
        } else {
            player.playSound(villager.getLocation(), Sound.ITEM_BOOK_PAGE_TURN, 0.85f, 1.15f);
            villager.getWorld().spawnParticle(Particle.HAPPY_VILLAGER, fxLoc, 6, 0.35, 0.35, 0.35, 0.02);
        }

        if (reopenTradeUi) {
            boolean bedrock = isBedrockPlayer(player);
            // 排程於下一個 tick 重新開啟原生交易視窗，確保客戶端完整收到最新交易表與標題列狀態
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (!player.isOnline() || !villager.isValid() || villager.isDead()) {
                    return;
                }
                if (!player.getWorld().equals(villager.getWorld())
                        || player.getLocation().distanceSquared(villager.getLocation()) > MAX_INTERACT_DIST_SQ) {
                    return;
                }
                openEnhancedMerchantView(player, villager, bedrock);
            });
        }
        return true;
    }

    // =========================================================================
    // 原生交易視窗開啟與動態標題列更新（Paper 26.3 MenuType.MERCHANT）
    // =========================================================================

    public void openEnhancedMerchantView(Player player, Villager villager, boolean bedrock) {
        Component titleComp = buildTradeTitle(player, villager, bedrock, System.currentTimeMillis());
        try {
            MerchantView view = MenuType.MERCHANT.builder()
                    .merchant(villager)
                    .title(titleComp)
                    .checkReachable(true)
                    .build(player);
            player.openInventory(view);
            TradeSession session = new TradeSession(
                    player.getUniqueId(),
                    villager.getUniqueId(),
                    view,
                    bedrock,
                    LEGACY.serialize(titleComp)
            );
            activeSessions.put(player.getUniqueId(), session);
            ensureTitleUpdaterRunning();
        } catch (Throwable t) {
            plugin.getLogger().log(Level.WARNING, "開啟強化版原生村民交易視窗失敗，退回原版開啟方式", t);
            player.openMerchant(villager, true);
        }
    }

    private void refreshActiveSessionTitle(Player player, Villager villager) {
        TradeSession session = activeSessions.get(player.getUniqueId());
        if (session == null || !session.villagerUuid.equals(villager.getUniqueId())) {
            return;
        }
        updateSessionTitle(player, villager, session, System.currentTimeMillis());
    }

    private void updateSessionTitle(Player player, Villager villager, TradeSession session, long now) {
        InventoryView currentView = player.getOpenInventory();
        if (currentView != session.view
                || !(currentView.getTopInventory() instanceof MerchantInventory mi)
                || mi.getMerchant() != villager) {
            activeSessions.remove(player.getUniqueId(), session);
            return;
        }
        Component titleComp = buildTradeTitle(player, villager, session.bedrock, now);
        String legacy = LEGACY.serialize(titleComp);
        if (!legacy.equals(session.lastTitleLegacy)) {
            session.lastTitleLegacy = legacy;
            try {
                session.view.setTitle(legacy);
            } catch (Throwable ignored) {
                // 若客戶端剛關閉視窗或版本不支援即時更新，忽略即可
            }
        }
    }

    private Component buildTradeTitle(Player player, Villager villager, boolean bedrock, long now) {
        String profName = VillagerTradeCatalog.formatProfession(villager.getProfession());
        // 1) 檢查是否處於防刷過頭二次確認窗口
        PendingConfirm confirm = pendingConfirms.get(player.getUniqueId());
        if (confirm != null) {
            if (now > confirm.expiresAtMs) {
                pendingConfirms.remove(player.getUniqueId(), confirm);
            } else if (confirm.villagerUuid.equals(villager.getUniqueId())) {
                return BaseMenu.colorizeItemText(
                        "&c&l⚠ 放棄" + confirm.primaryLabel + "？再按確認");
            }
        }

        // 2) 檢查目前交易是否命中珍稀或個人關注附魔
        Set<String> personalTargets = new LinkedHashSet<>(getPersonalTargets(player));
        List<VillagerTradeCatalog.MatchedOffer> hits =
                VillagerTradeCatalog.matchVillagerRecipes(villager.getRecipes(), builtinRules, personalTargets);
        long remainingMs = getRemainingCooldownMs(player.getUniqueId(), now);
        if (!hits.isEmpty()) {
            String topHit = hits.get(0).shortLabel();
            if (remainingMs > 0L) {
                long sec = (remainingMs + 999L) / 1000L;
                return BaseMenu.colorizeItemText("&6&l★ " + topHit + " &7(" + sec + "s)");
            }
            return BaseMenu.colorizeItemText("&8" + profName + " &7| &6&l★ " + topHit + "！");
        }

        // 3) 冷卻中倒數
        if (remainingMs > 0L) {
            long sec = (remainingMs + 999L) / 1000L;
            return BaseMenu.colorizeItemText("&8" + profName + " &7| &e冷卻中 " + sec + "s");
        }

        // 4) 就緒提示（依 Java／基岩版自動分流）
        if (bedrock) {
            return BaseMenu.colorizeItemText("&8" + profName + " &7| &a蹲下右鍵點綠寶石刷新");
        }
        if (isFKeyEnabled(player)) {
            return BaseMenu.colorizeItemText("&8" + profName + " &7| &a按 F 刷新");
        }
        return BaseMenu.colorizeItemText("&8" + profName + " &7| &7/vt 刷新");
    }

    private void ensureTitleUpdaterRunning() {
        if (titleUpdaterTask != null && !titleUpdaterTask.isCancelled()) {
            return;
        }
        titleUpdaterTask = Bukkit.getScheduler().runTaskTimer(plugin, this::tickActiveSessions, 10L, 10L);
    }

    private void maybeStopTitleUpdater() {
        if (activeSessions.isEmpty()) {
            stopTitleUpdater();
        }
    }

    private void stopTitleUpdater() {
        if (titleUpdaterTask != null) {
            titleUpdaterTask.cancel();
            titleUpdaterTask = null;
        }
    }

    private void tickActiveSessions() {
        if (activeSessions.isEmpty()) {
            stopTitleUpdater();
            return;
        }
        long now = System.currentTimeMillis();
        for (var entry : new ArrayList<>(activeSessions.entrySet())) {
            UUID playerId = entry.getKey();
            TradeSession session = entry.getValue();
            Player player = Bukkit.getPlayer(playerId);
            if (player == null || !player.isOnline()) {
                activeSessions.remove(playerId, session);
                continue;
            }
            if (!(player.getOpenInventory().getTopInventory() instanceof MerchantInventory mi)
                    || !(mi.getMerchant() instanceof Villager villager)
                    || !villager.getUniqueId().equals(session.villagerUuid)
                    || !villager.isValid() || villager.isDead()) {
                activeSessions.remove(playerId, session);
                continue;
            }
            // 若玩家剛剛實際完成了交易導致村民鎖定，移除會話並恢復乾淨職業標題
            if (villager.getVillagerExperience() > 0 || villager.getVillagerLevel() > 1) {
                activeSessions.remove(playerId, session);
                try {
                    session.view.setTitle(VillagerTradeCatalog.formatProfession(villager.getProfession()));
                } catch (Throwable ignored) {
                }
                continue;
            }
            updateSessionTitle(player, villager, session, now);
        }
        maybeStopTitleUpdater();
    }

    // =========================================================================
    // 工具方法
    // =========================================================================

    private long getRemainingCooldownMs(UUID playerUuid, long now) {
        if (cooldownMs <= 0L) {
            return 0L;
        }
        Long last = lastCycleAtMs.get(playerUuid);
        if (last == null) {
            return 0L;
        }
        long elapsed = now - last;
        return Math.max(0L, cooldownMs - elapsed);
    }

    private void returnMerchantInputItems(Player player) {
        InventoryView view = player.getOpenInventory();
        if (!(view.getTopInventory() instanceof MerchantInventory merchantInv)) {
            return;
        }
        for (int slot = 0; slot <= 1; slot++) {
            ItemStack item = merchantInv.getItem(slot);
            if (item == null || item.getType().isAir()) {
                continue;
            }
            merchantInv.setItem(slot, null);
            Map<Integer, ItemStack> leftovers = player.getInventory().addItem(item);
            for (ItemStack drop : leftovers.values()) {
                if (drop != null && !drop.getType().isAir()) {
                    player.getWorld().dropItemNaturally(player.getLocation(), drop);
                }
            }
        }
    }

    private boolean isBedrockPlayer(Player player) {
        return plugin.getBedrockFormManager() != null && plugin.getBedrockFormManager().isBedrockPlayer(player);
    }

    private static String buildMatchSignature(List<VillagerTradeCatalog.MatchedOffer> hits) {
        StringBuilder sb = new StringBuilder();
        for (VillagerTradeCatalog.MatchedOffer hit : hits) {
            if (!sb.isEmpty()) {
                sb.append('|');
            }
            sb.append(hit.enchantKey()).append(':').append(hit.level());
        }
        return sb.toString();
    }

    private static String formatHitsSummary(List<VillagerTradeCatalog.MatchedOffer> hits) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < hits.size(); i++) {
            if (i > 0) {
                sb.append("&7、");
            }
            VillagerTradeCatalog.MatchedOffer hit = hits.get(i);
            String badge = hit.personalTarget() ? "&d[關注]&e" : "&6[珍稀]&e";
            sb.append(badge).append(hit.detailLabel());
        }
        return sb.toString();
    }

    private record PendingConfirm(UUID villagerUuid, String signature, String primaryLabel, long expiresAtMs) {
    }

    private static final class TradeSession {
        private final UUID playerUuid;
        private final UUID villagerUuid;
        private final MerchantView view;
        private final boolean bedrock;
        private String lastTitleLegacy;

        private TradeSession(UUID playerUuid, UUID villagerUuid, MerchantView view, boolean bedrock, String lastTitleLegacy) {
            this.playerUuid = playerUuid;
            this.villagerUuid = villagerUuid;
            this.view = view;
            this.bedrock = bedrock;
            this.lastTitleLegacy = lastTitleLegacy;
        }
    }
}
