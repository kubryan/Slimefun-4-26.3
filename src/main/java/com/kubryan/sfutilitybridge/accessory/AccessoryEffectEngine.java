package com.kubryan.sfutilitybridge.accessory;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.affix.AffixData;
import com.kubryan.sfutilitybridge.affix.AffixManager;
import com.kubryan.sfutilitybridge.affix.AffixType;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import io.github.thebusybiscuit.slimefun4.api.items.SlimefunItem;
import org.bukkit.Bukkit;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerExpChangeEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitTask;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 飾品欄效果排程、玩家實體屬性冪等清理引擎與戰鬥／靈魂出竅安全邊界：
 * <ul>
 *     <li>屬性掛載於 {@code Player#getAttribute()}，命名空間 {@code sfu_accessory_<page>_<slot>_<stat>}；每次變更先全數清除再重算，卸下加血飾品安全夾緊目前血量。</li>
 *     <li>藥水護符：同效果只生效最高級且只耗一顆秒數；剩餘秒數暫存記憶體每 20 秒刷回 PDC；低於 60 秒單次 ActionBar＋輕音效警告。</li>
 *     <li>探索寶物：夜鷹目鏡 320t 防閃爍；羽落披羽於蹲下／鞘翅滑翔／噴射背包啟動自動暫停；熔岩護心墜與潮汐貝殼僅套原版藥水效果，不繞過 Galactifun 星球環境機制。</li>
 *     <li>戰鬥鎖定（10 秒）強制關閉飾品介面；靈魂出竅期間禁止開啟與操作。</li>
 * </ul>
 */
public final class AccessoryEffectEngine implements Listener {

    private static final String MODIFIER_PREFIX = "sfu_accessory_";

    private static Attribute[] managedAttributes() {
        return new Attribute[]{
                Attribute.MAX_HEALTH,
                Attribute.ARMOR,
                Attribute.ARMOR_TOUGHNESS,
                Attribute.MOVEMENT_SPEED,
                Attribute.KNOCKBACK_RESISTANCE
        };
    }

    private final SFUtilityBridge plugin;
    private final AccessoryConfig config;
    private final AccessoryRepository repository;
    private final PotionCharmCodec charmCodec;

    /** playerId -> 最後戰鬥時間（毫秒） */
    private final Map<UUID, Long> lastCombatMillis = new ConcurrentHashMap<>();
    /** "playerId:slot" -> 記憶體暫存護符剩餘秒數 */
    private final Map<String, Integer> bufferedCharmSeconds = new ConcurrentHashMap<>();
    /** "playerId:slot" -> 是否已發出過低電量提醒（防洗頻） */
    private final Set<String> lowChargeWarned = ConcurrentHashMap.newKeySet();

    private BukkitTask scanTask;
    private int scanTickCounter = 0;

    public AccessoryEffectEngine(
            SFUtilityBridge plugin,
            AccessoryConfig config,
            AccessoryRepository repository,
            PotionCharmCodec charmCodec
    ) {
        this.plugin = plugin;
        this.config = config;
        this.repository = repository;
        this.charmCodec = charmCodec;
    }

    public void start() {
        stopTask();
        int interval = config.getScanIntervalTicks();
        scanTask = Bukkit.getScheduler().runTaskTimer(plugin, this::tickAllOnlinePlayers, interval, interval);
    }

    public void shutdown() {
        stopTask();
        for (Player p : Bukkit.getOnlinePlayers()) {
            flushCharmBufferToProfile(p.getUniqueId());
            clearAllAccessoryAttributes(p);
        }
        bufferedCharmSeconds.clear();
        lowChargeWarned.clear();
        lastCombatMillis.clear();
    }

    private void stopTask() {
        if (scanTask != null) {
            scanTask.cancel();
            scanTask = null;
        }
    }

    // ==================== 戰鬥與靈魂出竅檢查 ====================

    public boolean isInCombatLock(UUID playerId) {
        return isInCombatLock(lastCombatMillis.get(playerId), System.currentTimeMillis(), config.isLockInCombat(), config.getCombatLockMillis());
    }

    public static boolean isInCombatLock(Long lastCombatMs, long nowMs, boolean lockEnabled, long lockDurationMs) {
        if (!lockEnabled || lastCombatMs == null || lockDurationMs <= 0L) {
            return false;
        }
        return (nowMs - lastCombatMs) < lockDurationMs;
    }

    public long remainingCombatLockSeconds(UUID playerId) {
        Long last = lastCombatMillis.get(playerId);
        if (!config.isLockInCombat() || last == null) {
            return 0L;
        }
        long rem = config.getCombatLockMillis() - (System.currentTimeMillis() - last);
        return rem > 0L ? Math.max(1L, (rem + 999L) / 1000L) : 0L;
    }

    public boolean isBlockedFromAccessoryUi(Player player, boolean sendFeedback) {
        if (player == null) {
            return true;
        }
        if (plugin.getSoulProjectionManager() != null && plugin.getSoulProjectionManager().isProjecting(player)) {
            if (sendFeedback) {
                player.sendMessage(BaseMenu.colorizeItemText("&c[飾品] 靈魂出竅期間禁止開啟或變更飾品欄。"));
            }
            return true;
        }
        if (isInCombatLock(player.getUniqueId())) {
            if (sendFeedback) {
                player.sendMessage(BaseMenu.colorizeItemText(
                        "&c[飾品] 戰鬥中禁止操作飾品欄（剩餘 " + remainingCombatLockSeconds(player.getUniqueId()) + " 秒）。"
                ));
            }
            return true;
        }
        return false;
    }

    // ==================== 玩家實體屬性冪等重算 ====================

    public void clearAllAccessoryAttributes(Player player) {
        if (player == null) {
            return;
        }
        for (Attribute attr : managedAttributes()) {
            AttributeInstance inst = player.getAttribute(attr);
            if (inst == null) continue;
            for (AttributeModifier mod : new ArrayList<>(inst.getModifiers())) {
                NamespacedKey key = mod.getKey();
                if (key != null && key.getKey().startsWith(MODIFIER_PREFIX)) {
                    inst.removeModifier(mod);
                }
            }
        }
        clampHealthToMax(player);
    }

    public void recalculatePlayerAttributes(Player player) {
        if (player == null || !player.isOnline()) {
            return;
        }
        clearAllAccessoryAttributes(player);
        if (!config.isEnabled()) {
            return;
        }
        if (plugin.getSoulProjectionManager() != null && plugin.getSoulProjectionManager().isProjecting(player)) {
            return;
        }

        AccessoryProfile profile = repository.getOrLoad(player.getUniqueId());
        AffixManager affixMgr = plugin.getAffixManager();

        // 1. 探索與機能頁：疾步靴飾輕量移速加成
        for (int i = 0; i < AccessoryPage.RELIC.slotCount(); i++) {
            if (!profile.isSlotEnabled(AccessoryPage.RELIC, i)) continue;
            ItemStack item = profile.getItem(AccessoryPage.RELIC, i);
            if (AccessoryType.fromItem(item) == AccessoryType.STRIDER_ANKLET) {
                addModifier(player, Attribute.MOVEMENT_SPEED, "relic_" + i + "_stride", 0.08, AttributeModifier.Operation.ADD_SCALAR);
            }
        }

        // 2. 戰鬥飾品頁：套用靜態詞綴屬性（受全域 caps 上限管制）
        if (affixMgr != null && affixMgr.getConfig().isEnabled()) {
            for (int i = 0; i < AccessoryPage.COMBAT.slotCount(); i++) {
                if (!profile.isSlotEnabled(AccessoryPage.COMBAT, i)) continue;
                ItemStack item = profile.getItem(AccessoryPage.COMBAT, i);
                if (item == null || item.getType().isAir()) continue;
                AffixData data = affixMgr.getCodec().read(item);
                if (data == null || data.isEmpty()) continue;
                Map<AffixType, Double> bonuses = affixMgr.getAttributeManager().aggregateItemBonuses(item, data);
                for (Map.Entry<AffixType, Double> e : bonuses.entrySet()) {
                    applyCombatAccessoryStat(player, i, e.getKey(), e.getValue());
                }
            }
        }
        clampHealthToMax(player);
    }

    private void applyCombatAccessoryStat(Player player, int slot, AffixType type, double value) {
        if (!type.isStaticAttribute() || value <= 0.0) {
            return;
        }
        Attribute attr = switch (type) {
            case VITALITY -> Attribute.MAX_HEALTH;
            case IRONCLAD -> Attribute.ARMOR;
            case TOUGH_SKIN -> Attribute.ARMOR_TOUGHNESS;
            case STRIDE -> Attribute.MOVEMENT_SPEED;
            case KNOCKBACK_RESIST -> Attribute.KNOCKBACK_RESISTANCE;
            default -> null;
        };
        if (attr == null) return;
        AttributeModifier.Operation op = type.isPercentage()
                ? AttributeModifier.Operation.ADD_SCALAR
                : AttributeModifier.Operation.ADD_NUMBER;
        double amount = type.isPercentage() ? (value / 100.0) : value;
        addModifier(player, attr, "combat_" + slot + "_" + type.getId(), amount, op);
    }

    private void addModifier(Player player, Attribute attr, String suffix, double amount, AttributeModifier.Operation op) {
        AttributeInstance inst = player.getAttribute(attr);
        if (inst == null || Math.abs(amount) < 0.0001) {
            return;
        }
        inst.addModifier(new AttributeModifier(new NamespacedKey(plugin, MODIFIER_PREFIX + suffix), amount, op));
    }

    private static void clampHealthToMax(Player player) {
        AttributeInstance maxHp = player.getAttribute(Attribute.MAX_HEALTH);
        if (maxHp != null && player.getHealth() > maxHp.getValue()) {
            player.setHealth(Math.max(1.0, maxHp.getValue()));
        }
    }

    // ==================== 定時掃描（藥水護符耗秒 ＋ 探索寶物被動） ====================

    private void tickAllOnlinePlayers() {
        if (!config.isEnabled()) {
            return;
        }
        scanTickCounter++;
        boolean shouldFlushPdc = (scanTickCounter % 13 == 0); // 約每 20 秒刷回 PDC 一次
        int deltaSeconds = Math.max(1, config.getScanIntervalTicks() / 20);

        for (Player player : Bukkit.getOnlinePlayers()) {
            if (!player.isOnline() || player.isDead()) {
                continue;
            }
            if (plugin.getSoulProjectionManager() != null && plugin.getSoulProjectionManager().isProjecting(player)) {
                continue;
            }
            AccessoryProfile profile = repository.getOrLoad(player.getUniqueId());
            tickRelics(player, profile);
            tickCharms(player, profile, deltaSeconds, shouldFlushPdc);
        }
    }

    private void tickRelics(Player player, AccessoryProfile profile) {
        int nvTicks = config.getNightVisionDurationTicks();
        int passiveTicks = Math.max(80, config.getScanIntervalTicks() + 60);
        boolean suppressSlowFall = shouldPauseSlowFalling(
                player.isSneaking(),
                player.isGliding(),
                isWearingJetpack(player),
                config.isPauseSlowFallingWhileGliding()
        );

        for (int i = 0; i < AccessoryPage.RELIC.slotCount(); i++) {
            if (!profile.isSlotEnabled(AccessoryPage.RELIC, i)) continue;
            AccessoryType type = AccessoryType.fromItem(profile.getItem(AccessoryPage.RELIC, i));
            if (type == null) continue;
            switch (type) {
                case NIGHT_GOGGLES -> applyNonDowngradingEffect(player, PotionEffectType.NIGHT_VISION, nvTicks, 0);
                case MAGMA_HEART -> applyNonDowngradingEffect(player, PotionEffectType.FIRE_RESISTANCE, passiveTicks, 0);
                case TIDAL_SHELL -> applyNonDowngradingEffect(player, PotionEffectType.WATER_BREATHING, passiveTicks, 0);
                case STRIDER_ANKLET -> {
                    if (player.isInWater()) {
                        applyNonDowngradingEffect(player, PotionEffectType.DOLPHINS_GRACE, passiveTicks, 0);
                    }
                }
                case FEATHER_CLOAK -> {
                    if (!suppressSlowFall) {
                        applyNonDowngradingEffect(player, PotionEffectType.SLOW_FALLING, passiveTicks, 0);
                    } else {
                        player.removePotionEffect(PotionEffectType.SLOW_FALLING);
                    }
                }
                default -> {
                }
            }
        }
    }

    /**
     * 純 Java 羽落暫停判定（便於 JUnit 5 單元測試）。
     */
    public static boolean shouldPauseSlowFalling(
            boolean sneaking,
            boolean gliding,
            boolean wearingJetpack,
            boolean pauseWhileGlidingConfig
    ) {
        if (sneaking) {
            return true;
        }
        return pauseWhileGlidingConfig && (gliding || wearingJetpack);
    }

    private static boolean isWearingJetpack(Player player) {
        ItemStack chest = player.getInventory().getChestplate();
        if (chest == null || chest.getType().isAir()) {
            return false;
        }
        try {
            SlimefunItem sf = SlimefunItem.getByItem(chest);
            return sf != null && sf.getId().contains("JETPACK");
        } catch (Throwable ignored) {
            return false;
        }
    }

    private void tickCharms(Player player, AccessoryProfile profile, int deltaSeconds, boolean flushToPdc) {
        // 同效果多件只生效最高等級、只消耗一件秒數
        Map<String, Integer> chosenSlotByEffect = new HashMap<>();
        Map<String, PotionCharmCodec.CharmData> chosenDataByEffect = new HashMap<>();

        for (int i = 0; i < AccessoryPage.CHARM.slotCount(); i++) {
            if (!profile.isSlotEnabled(AccessoryPage.CHARM, i)) continue;
            ItemStack item = profile.getItem(AccessoryPage.CHARM, i);
            PotionCharmCodec.CharmData data = charmCodec.readCharm(item);
            if (data == null || !PotionCharmCodec.isEffectAllowed(data.effectKey())) continue;

            String bufKey = player.getUniqueId() + ":" + i;
            int remaining = bufferedCharmSeconds.computeIfAbsent(bufKey, k -> data.remainingSeconds());
            if (remaining <= 0) continue;

            PotionCharmCodec.CharmData existing = chosenDataByEffect.get(data.effectKey());
            if (existing == null || data.amplifier() > existing.amplifier()) {
                chosenDataByEffect.put(data.effectKey(), new PotionCharmCodec.CharmData(data.effectKey(), data.amplifier(), remaining));
                chosenSlotByEffect.put(data.effectKey(), i);
            }
        }

        int durationTicks = Math.max(80, config.getScanIntervalTicks() + 60);
        for (Map.Entry<String, Integer> entry : chosenSlotByEffect.entrySet()) {
            int slot = entry.getValue();
            PotionCharmCodec.CharmData data = chosenDataByEffect.get(entry.getKey());
            PotionEffectType type = data.resolveEffectType();
            if (type == null) continue;

            applyNonDowngradingEffect(player, type, durationTicks, data.amplifier());

            String bufKey = player.getUniqueId() + ":" + slot;
            int nextSec = Math.max(0, data.remainingSeconds() - deltaSeconds);
            bufferedCharmSeconds.put(bufKey, nextSec);

            // 低電量單次提醒
            if (nextSec > 0 && nextSec <= config.getLowChargeWarnSeconds() && lowChargeWarned.add(bufKey)) {
                player.sendActionBar(BaseMenu.colorizeItemText(
                        "&e⚠ 藥水護符（槽 #" + (slot + 1) + "）剩餘電量低於 " + nextSec + " 秒，請記得補充！"
                ));
                player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.7f, 0.8f);
            } else if (nextSec > config.getLowChargeWarnSeconds()) {
                lowChargeWarned.remove(bufKey);
            }

            if (flushToPdc || nextSec == 0) {
                ItemStack item = profile.getItem(AccessoryPage.CHARM, slot);
                if (item != null) {
                    charmCodec.writeCharm(item, data.effectKey(), data.amplifier(), nextSec);
                    profile.setItem(AccessoryPage.CHARM, slot, item);
                    repository.saveProfileAsync(profile);
                }
            }
        }
    }

    public void flushCharmBufferToProfile(UUID playerId) {
        AccessoryProfile profile = repository.getOrLoad(playerId);
        boolean dirty = false;
        for (int i = 0; i < AccessoryPage.CHARM.slotCount(); i++) {
            String bufKey = playerId + ":" + i;
            Integer rem = bufferedCharmSeconds.remove(bufKey);
            lowChargeWarned.remove(bufKey);
            if (rem != null) {
                ItemStack item = profile.getItem(AccessoryPage.CHARM, i);
                PotionCharmCodec.CharmData data = charmCodec.readCharm(item);
                if (item != null && data != null) {
                    charmCodec.writeCharm(item, data.effectKey(), data.amplifier(), rem);
                    profile.setItem(AccessoryPage.CHARM, i, item);
                    dirty = true;
                }
            }
        }
        if (dirty) {
            repository.saveProfileSync(profile);
        }
    }

    private static void applyNonDowngradingEffect(Player player, PotionEffectType type, int durationTicks, int amplifier) {
        PotionEffect existing = player.getPotionEffect(type);
        if (existing != null && existing.getAmplifier() > amplifier) {
            return; // 不覆蓋既有更高等級藥水效果
        }
        player.addPotionEffect(new PotionEffect(type, durationTicks, amplifier, true, false, true));
    }

    // ==================== 事件監聽 ====================

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onCombat(EntityDamageByEntityEvent event) {
        if (!config.isEnabled() || !config.isLockInCombat()) {
            return;
        }
        long now = System.currentTimeMillis();
        if (event.getEntity() instanceof Player victim) {
            markCombatAndCloseUi(victim, now);
        }
        if (event.getDamager() instanceof Player attacker) {
            markCombatAndCloseUi(attacker, now);
        }
    }

    private void markCombatAndCloseUi(Player player, long now) {
        lastCombatMillis.put(player.getUniqueId(), now);
        var top = player.getOpenInventory().getTopInventory().getHolder();
        if (top instanceof AccessoryHubMenu || top instanceof AccessoryPageMenu) {
            player.closeInventory();
            player.sendMessage(BaseMenu.colorizeItemText("&c[飾品] 進入戰鬥狀態，已自動關閉飾品介面。"));
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onRightClickAirQuickOpen(PlayerInteractEvent event) {
        if (!config.isEnabled() || event.getHand() != EquipmentSlot.HAND) {
            return;
        }
        if (event.getAction() != Action.RIGHT_CLICK_AIR) {
            return;
        }
        if (event.useItemInHand() == org.bukkit.event.Event.Result.DENY) {
            return;
        }
        Player player = event.getPlayer();
        ItemStack hand = player.getInventory().getItemInMainHand();
        if (hand.getType().isAir()) {
            return;
        }
        AccessoryPage targetPage = detectAccessoryPage(hand);
        if (targetPage == null) {
            return;
        }
        event.setCancelled(true);
        if (plugin.getAccessoryManager() != null) {
            plugin.getAccessoryManager().openPage(player, targetPage);
        }
    }

    public AccessoryPage detectAccessoryPage(ItemStack item) {
        if (item == null || item.getType().isAir()) {
            return null;
        }
        AccessoryType type = AccessoryType.fromItem(item);
        if (type != null) {
            return type.getSlotType().getPage();
        }
        if (charmCodec.isChargedCharm(item)) {
            return AccessoryPage.CHARM;
        }
        return null;
    }

    public boolean hasActiveBracelet(Player player, AccessoryType targetType) {
        if (player == null || targetType == null || !config.isEnabled()) {
            return false;
        }
        AccessoryProfile profile = repository.getOrLoad(player.getUniqueId());
        for (int i = 0; i < AccessoryPage.RELIC.slotCount(); i++) {
            if (!profile.isSlotEnabled(AccessoryPage.RELIC, i)) continue;
            if (AccessoryType.fromItem(profile.getItem(AccessoryPage.RELIC, i)) == targetType) {
                return true;
            }
        }
        return false;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPlayerExpGain(PlayerExpChangeEvent event) {
        if (!config.isEnabled() || event.getAmount() <= 1) {
            return;
        }
        Player player = event.getPlayer();
        if (plugin.getXpBankManager() == null || !plugin.getXpBankManager().isFeatureEnabled()) {
            return;
        }
        if (!hasActiveBracelet(player, AccessoryType.XP_RESONANCE_BRACELET)) {
            return;
        }
        int share = Math.max(1, event.getAmount() / 4); // 分流 25% 至經驗銀行
        int deposited = plugin.getXpBankManager().depositRawExperience(player, share);
        if (deposited > 0) {
            event.setAmount(Math.max(0, event.getAmount() - deposited));
        }
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        repository.getOrLoad(player.getUniqueId());
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (player.isOnline()) {
                recalculatePlayerAttributes(player);
                sanitizeLegacyLoreForPlayer(player);
            }
        }, 10L);
    }

    private void sanitizeLegacyLoreForPlayer(Player player) {
        if (player == null) return;
        int cleaned = 0;
        PlayerInventory inv = player.getInventory();
        for (int i = 0; i < inv.getSize(); i++) {
            ItemStack item = inv.getItem(i);
            if (com.kubryan.sfutilitybridge.lore.LoreSectionCoordinator.sanitizeLegacyMarkers(item)) {
                inv.setItem(i, item);
                cleaned++;
            }
        }
        AccessoryProfile profile = repository.getOrLoad(player.getUniqueId());
        boolean accChanged = false;
        for (AccessoryPage page : AccessoryPage.values()) {
            for (int i = 0; i < page.slotCount(); i++) {
                ItemStack it = profile.getItem(page, i);
                if (com.kubryan.sfutilitybridge.lore.LoreSectionCoordinator.sanitizeLegacyMarkers(it)) {
                    accChanged = true;
                    cleaned++;
                }
            }
        }
        if (accChanged) {
            repository.saveProfileAsync(profile);
        }
        if (cleaned > 0) {
            plugin.getLogger().info("已為玩家 " + player.getName() + " 自動清理 " + cleaned + " 件舊版裝備的 [ZWSP] Lore 標記。");
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        UUID id = event.getPlayer().getUniqueId();
        if (plugin.getAccessoryManager() != null) {
            plugin.getAccessoryManager().releaseOpenLock(id);
        }
        flushCharmBufferToProfile(id);
        clearAllAccessoryAttributes(event.getPlayer());
        lastCombatMillis.remove(id);
        repository.evictAndFlush(id);
    }

    @EventHandler
    public void onDeath(PlayerDeathEvent event) {
        Player player = event.getEntity();
        if (!config.isEnabled() || !config.isDropOnDeath()) {
            return;
        }
        AccessoryProfile profile = repository.getOrLoad(player.getUniqueId());
        boolean changed = false;
        for (AccessoryPage page : AccessoryPage.values()) {
            for (int i = 0; i < page.slotCount(); i++) {
                ItemStack it = profile.getItem(page, i);
                if (it != null && !it.getType().isAir()) {
                    event.getDrops().add(it.clone());
                    profile.setItem(page, i, null);
                    changed = true;
                }
            }
        }
        if (changed) {
            repository.saveProfileSync(profile);
            clearAllAccessoryAttributes(player);
        }
    }
}
