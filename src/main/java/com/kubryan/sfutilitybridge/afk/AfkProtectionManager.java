package com.kubryan.sfutilitybridge.afk;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import com.kubryan.sfutilitybridge.module.BridgeModule;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.scheduler.BukkitTask;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 智慧 AFK 掛機保護核心管理器：
 * <ul>
 *     <li>主來源：EssentialsX {@code AfkStatusChangeEvent} 與 {@code IUser#isAfk()}。</li>
 *     <li>備援來源：未安裝 EssentialsX 時自動啟用內建閒置計時器。</li>
 *     <li>平衡保護：取消怪物鎖定、防實體／活塞推擠、免疫岩漿／火焰／窒息（帶戰鬥延遲 15 秒防逃戰）。</li>
 *     <li>[AFK] Tab 與聊天前綴：自動避開與 EssentialsX 既有標記重複，解除或離線時確實還原。</li>
 *     <li>TPA／密語自動回覆：附發送者＋目標冷卻防洗頻。</li>
 * </ul>
 */
public final class AfkProtectionManager implements BridgeModule {

    private static final PlainTextComponentSerializer PLAIN = PlainTextComponentSerializer.plainText();
    private static final long TICK_INTERVAL = 20L; // 每秒巡檢 AFK 戰鬥延遲生效與備援超時
    private static final long IDLE_CHECK_EVERY_MS = 5000L;

    private record ReplyKey(UUID sender, UUID target) {
    }

    private final SFUtilityBridge plugin;
    private volatile AfkProtectionConfig config;
    private volatile @Nullable AfkEssentialsHook essentialsHook;

    private final Map<UUID, Long> afkSinceMs = new ConcurrentHashMap<>();
    private final Map<UUID, Long> lastCombatAtMs = new ConcurrentHashMap<>();
    private final Map<UUID, Long> lastActivityMs = new ConcurrentHashMap<>();
    private final Map<UUID, Boolean> protectionApplied = new ConcurrentHashMap<>();
    private final Map<UUID, Boolean> savedCollidable = new ConcurrentHashMap<>();
    private final Map<UUID, Component> savedTabNames = new ConcurrentHashMap<>();
    private final Map<ReplyKey, Long> lastAutoReplyMs = new ConcurrentHashMap<>();

    private BukkitTask monitorTask;
    private long lastIdleSweepMs = 0L;

    public AfkProtectionManager(SFUtilityBridge plugin) {
        this.plugin = plugin;
        this.config = AfkProtectionConfig.from(plugin.getConfig());
    }

    @Override
    public String id() {
        return "afk-protection";
    }

    @Override
    public String displayName() {
        return "智慧 AFK 掛機保護";
    }

    public AfkProtectionConfig config() {
        return config;
    }

    public void attachEssentialsHook(@Nullable AfkEssentialsHook hook) {
        this.essentialsHook = hook;
    }

    public boolean isUsingEssentials() {
        return config.useEssentialsIfPresent() && essentialsHook != null && essentialsHook.isAvailable();
    }

    public boolean isEnabled() {
        return config.enabled();
    }

    @Override
    public void reload() {
        AfkProtectionConfig next = AfkProtectionConfig.from(plugin.getConfig());
        this.config = next;
        if (!next.enabled()) {
            stopTask();
            restoreAllOnlinePlayers();
            clearState();
            return;
        }
        // 重載後刷新所有線上玩家的 AFK 狀態與前綴
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (isUsingEssentials()) {
                essentialsHook.syncPlayer(p);
            }
            if (afkSinceMs.containsKey(p.getUniqueId())) {
                applyTabPrefix(p);
                syncProtectionState(p, System.currentTimeMillis(), false);
            } else {
                restoreTabPrefix(p);
                restoreCollidable(p);
            }
        }
        if (plugin.isEnabled() && monitorTask == null) {
            start();
        }
    }

    public void start() {
        stopTask();
        if (!config.enabled()) {
            return;
        }
        long now = System.currentTimeMillis();
        for (Player p : Bukkit.getOnlinePlayers()) {
            lastActivityMs.putIfAbsent(p.getUniqueId(), now);
            if (isUsingEssentials()) {
                essentialsHook.syncPlayer(p);
            }
        }
        this.monitorTask = Bukkit.getScheduler().runTaskTimer(plugin, this::tick, TICK_INTERVAL, TICK_INTERVAL);
    }

    public void shutdown() {
        stopTask();
        restoreAllOnlinePlayers();
        clearState();
    }

    private void stopTask() {
        if (monitorTask != null) {
            monitorTask.cancel();
            monitorTask = null;
        }
    }

    private void clearState() {
        afkSinceMs.clear();
        lastCombatAtMs.clear();
        lastActivityMs.clear();
        protectionApplied.clear();
        savedCollidable.clear();
        savedTabNames.clear();
        lastAutoReplyMs.clear();
    }

    private void restoreAllOnlinePlayers() {
        for (Player p : Bukkit.getOnlinePlayers()) {
            restoreTabPrefix(p);
            restoreCollidable(p);
        }
    }

    // ==================== 純邏輯 Helper（供 JUnit 5 測試） ====================

    public static boolean isProtectedNow(long afkSince, long lastCombat, long nowMs, long combatGraceMs) {
        if (afkSince <= 0L) {
            return false;
        }
        return remainingGraceSeconds(lastCombat, nowMs, combatGraceMs) <= 0;
    }

    public static int remainingGraceSeconds(long lastCombat, long nowMs, long combatGraceMs) {
        if (lastCombat <= 0L || combatGraceMs <= 0L) {
            return 0;
        }
        long elapsed = nowMs - lastCombat;
        if (elapsed >= combatGraceMs) {
            return 0;
        }
        return (int) Math.max(1L, (combatGraceMs - elapsed + 999L) / 1000L);
    }

    public static boolean hasAfkTag(@Nullable String plainText) {
        return plainText != null && plainText.toLowerCase(Locale.ROOT).contains("[afk]");
    }

    public static boolean canSendAutoReply(@Nullable Long lastSentMs, long nowMs, long cooldownMs) {
        return lastSentMs == null || (nowMs - lastSentMs) >= cooldownMs;
    }

    public static boolean isFallbackIdleExpired(long lastActivity, long nowMs, long timeoutMs) {
        return lastActivity > 0L && (nowMs - lastActivity) >= timeoutMs;
    }

    public static boolean isProtectedDamageCause(@Nullable EntityDamageEvent.DamageCause cause) {
        if (cause == null) {
            return false;
        }
        return switch (cause) {
            case LAVA, FIRE, FIRE_TICK, HOT_FLOOR, SUFFOCATION -> true;
            default -> false;
        };
    }

    public static String formatAfkDuration(long afkSince, long nowMs) {
        if (afkSince <= 0L) {
            return "剛剛";
        }
        long seconds = Math.max(0L, (nowMs - afkSince) / 1000L);
        if (seconds < 60L) {
            return "未滿 1 分鐘";
        }
        long minutes = seconds / 60L;
        if (minutes < 60L) {
            return minutes + " 分鐘";
        }
        long hours = minutes / 60L;
        long remMin = minutes % 60L;
        return remMin > 0 ? (hours + " 小時 " + remMin + " 分鐘") : (hours + " 小時");
    }

    // ==================== 狀態管理與查詢 ====================

    /** 執行緒安全快取查詢（供 AsyncChatEvent 等非同步監聽器使用，絕不觸碰 Essentials 主執行緒 API）。 */
    public boolean isCachedAfk(@Nullable UUID uuid) {
        return uuid != null && config.enabled() && afkSinceMs.containsKey(uuid);
    }

    public boolean isAfk(@Nullable Player player) {
        if (player == null || !config.enabled()) {
            return false;
        }
        if (isUsingEssentials()) {
            Boolean essAfk = essentialsHook.queryIsAfk(player);
            if (essAfk != null) {
                return essAfk;
            }
        }
        return afkSinceMs.containsKey(player.getUniqueId());
    }

    public boolean isProtected(@Nullable Player player) {
        if (player == null || !config.enabled() || !isAfk(player)) {
            return false;
        }
        UUID uuid = player.getUniqueId();
        long since = afkSinceMs.getOrDefault(uuid, System.currentTimeMillis());
        long combat = lastCombatAtMs.getOrDefault(uuid, 0L);
        return isProtectedNow(since, combat, System.currentTimeMillis(), config.combatGraceMs());
    }

    public void setAfkState(Player player, boolean afk, long sinceMs, boolean notifyGrace) {
        if (player == null || !player.isOnline()) {
            return;
        }
        UUID uuid = player.getUniqueId();
        if (!config.enabled()) {
            afkSinceMs.remove(uuid);
            restoreTabPrefix(player);
            restoreCollidable(player);
            return;
        }
        if (afk) {
            long effectiveSince = sinceMs > 0L ? sinceMs : System.currentTimeMillis();
            boolean newlyAfk = afkSinceMs.putIfAbsent(uuid, effectiveSince) == null;
            if (newlyAfk) {
                applyTabPrefix(player);
            }
            syncProtectionState(player, System.currentTimeMillis(), notifyGrace && newlyAfk);
        } else {
            boolean wasAfk = afkSinceMs.remove(uuid) != null;
            protectionApplied.remove(uuid);
            restoreTabPrefix(player);
            restoreCollidable(player);
            if (wasAfk) {
                lastActivityMs.put(uuid, System.currentTimeMillis());
            }
        }
    }

    public void recordCombat(Player player) {
        if (player == null || !config.enabled()) {
            return;
        }
        UUID uuid = player.getUniqueId();
        lastCombatAtMs.put(uuid, System.currentTimeMillis());
        if (Boolean.TRUE.equals(protectionApplied.remove(uuid))) {
            restoreCollidable(player);
        }
    }

    public void recordActivity(Player player) {
        if (player == null) {
            return;
        }
        UUID uuid = player.getUniqueId();
        lastActivityMs.put(uuid, System.currentTimeMillis());
        if (!isUsingEssentials() && afkSinceMs.containsKey(uuid)) {
            setAfkState(player, false, 0L, false);
            player.sendMessage(BaseMenu.colorizeItemText("&7[AFK] &f歡迎回來，已自動解除掛機狀態。"));
        }
    }

    public void handleJoin(Player player) {
        if (player == null) {
            return;
        }
        lastActivityMs.put(player.getUniqueId(), System.currentTimeMillis());
        if (config.enabled() && isUsingEssentials()) {
            essentialsHook.syncPlayer(player);
        }
    }

    public void handleQuit(Player player) {
        if (player == null) {
            return;
        }
        UUID uuid = player.getUniqueId();
        afkSinceMs.remove(uuid);
        lastCombatAtMs.remove(uuid);
        lastActivityMs.remove(uuid);
        protectionApplied.remove(uuid);
        restoreTabPrefix(player);
        restoreCollidable(player);
        lastAutoReplyMs.keySet().removeIf(k -> k.sender().equals(uuid) || k.target().equals(uuid));
    }

    // ==================== 定期巡檢 ====================

    private void tick() {
        if (!config.enabled()) {
            return;
        }
        long now = System.currentTimeMillis();

        // 1. 更新所有 AFK 玩家的保護狀態（戰鬥延遲到期即啟動保護並清除怪物仇恨）
        for (UUID uuid : afkSinceMs.keySet()) {
            Player player = Bukkit.getPlayer(uuid);
            if (player == null || !player.isOnline()) {
                afkSinceMs.remove(uuid);
                protectionApplied.remove(uuid);
                savedCollidable.remove(uuid);
                savedTabNames.remove(uuid);
                continue;
            }
            if (isUsingEssentials() && Boolean.FALSE.equals(essentialsHook.queryIsAfk(player))) {
                setAfkState(player, false, 0L, false);
                continue;
            }
            syncProtectionState(player, now, false);
        }

        // 2. 若未串接 EssentialsX，每 5 秒執行備援閒置超時偵測
        if (!isUsingEssentials() && (now - lastIdleSweepMs) >= IDLE_CHECK_EVERY_MS) {
            lastIdleSweepMs = now;
            long timeoutMs = config.fallbackIdleTimeoutMs();
            for (Player player : Bukkit.getOnlinePlayers()) {
                UUID uuid = player.getUniqueId();
                if (afkSinceMs.containsKey(uuid)) {
                    continue;
                }
                long last = lastActivityMs.getOrDefault(uuid, now);
                if (isFallbackIdleExpired(last, now, timeoutMs)) {
                    setAfkState(player, true, now, true);
                    player.sendMessage(BaseMenu.colorizeItemText("&7[AFK] &e閒置超過 "
                            + config.fallbackIdleTimeoutSeconds() + " 秒，已自動進入掛機保護模式。"));
                }
            }
        }
    }

    private void syncProtectionState(Player player, long nowMs, boolean notifyGrace) {
        UUID uuid = player.getUniqueId();
        long since = afkSinceMs.getOrDefault(uuid, 0L);
        long combat = lastCombatAtMs.getOrDefault(uuid, 0L);
        boolean shouldProtect = isProtectedNow(since, combat, nowMs, config.combatGraceMs());

        if (shouldProtect) {
            if (protectionApplied.put(uuid, Boolean.TRUE) == null) {
                if (config.protectPush()) {
                    savedCollidable.putIfAbsent(uuid, player.isCollidable());
                    player.setCollidable(false);
                }
                if (config.protectMobTarget()) {
                    clearNearbyMobTargets(player);
                }
            }
        } else if (notifyGrace) {
            int rem = remainingGraceSeconds(combat, nowMs, config.combatGraceMs());
            if (rem > 0) {
                player.sendMessage(BaseMenu.colorizeItemText(
                        "&7[AFK] &e剛結束戰鬥，掛機保護將於 &f" + rem + " &e秒後自動啟動。"));
            }
        }
    }

    private void clearNearbyMobTargets(Player player) {
        Location loc = player.getLocation();
        if (loc.getWorld() == null) {
            return;
        }
        for (Entity entity : loc.getWorld().getNearbyEntities(loc, 32, 16, 32)) {
            if (entity instanceof Mob mob && player.equals(mob.getTarget())) {
                mob.setTarget(null);
            }
        }
    }

    // ==================== Tab 與聊天前綴（防重複） ====================

    public @Nullable Component buildChatPrefixIfNeeded(Player player, @Nullable Component currentRenderedName) {
        if (!config.enabled() || !config.chatPrefixEnabled() || !isAfk(player)) {
            return null;
        }
        String prefixRaw = config.chatPrefix();
        if (prefixRaw == null || prefixRaw.isBlank()) {
            return null;
        }
        if (currentRenderedName != null && hasAfkTag(PLAIN.serialize(currentRenderedName))) {
            return null;
        }
        if (hasAfkTag(PLAIN.serialize(player.displayName()))) {
            return null;
        }
        return BaseMenu.colorizeItemText(prefixRaw);
    }

    private void applyTabPrefix(Player player) {
        if (!config.tabPrefixEnabled()) {
            return;
        }
        String prefixRaw = config.tabPrefix();
        if (prefixRaw == null || prefixRaw.isBlank()) {
            return;
        }
        Component current = player.playerListName();
        if (hasAfkTag(PLAIN.serialize(current))) {
            return; // 已經有 [AFK]（例如 EssentialsX 自身設定）不重複疊加
        }
        savedTabNames.putIfAbsent(player.getUniqueId(), current);
        Component prefixed = BaseMenu.colorizeItemText(prefixRaw).append(current);
        player.playerListName(prefixed);
    }

    private void restoreTabPrefix(Player player) {
        Component saved = savedTabNames.remove(player.getUniqueId());
        if (saved != null && player.isOnline()) {
            player.playerListName(saved);
        }
    }

    private void restoreCollidable(Player player) {
        Boolean saved = savedCollidable.remove(player.getUniqueId());
        if (saved != null && player.isOnline()) {
            player.setCollidable(saved);
        }
    }

    // ==================== TPA／密語自動回覆 ====================

    public void notifyTpaToAfk(@Nullable Player requester, @Nullable Player target) {
        if (!config.enabled() || !config.autoReplyTpa() || requester == null || target == null) {
            return;
        }
        if (requester.getUniqueId().equals(target.getUniqueId()) || !isAfk(target)) {
            return;
        }
        sendAutoReply(requester, target, "傳送請求");
    }

    public void notifyWhisperToAfk(@Nullable Player sender, @Nullable Player target) {
        if (!config.enabled() || !config.autoReplyWhisper() || sender == null || target == null) {
            return;
        }
        if (sender.getUniqueId().equals(target.getUniqueId()) || !isAfk(target)) {
            return;
        }
        sendAutoReply(sender, target, "訊息");
    }

    private void sendAutoReply(Player sender, Player target, String actionLabel) {
        long now = System.currentTimeMillis();
        ReplyKey key = new ReplyKey(sender.getUniqueId(), target.getUniqueId());
        Long last = lastAutoReplyMs.get(key);
        if (!canSendAutoReply(last, now, config.autoReplyCooldownMs())) {
            return;
        }
        lastAutoReplyMs.put(key, now);
        long since = afkSinceMs.getOrDefault(target.getUniqueId(), 0L);
        String duration = formatAfkDuration(since, now);
        sender.sendMessage(BaseMenu.colorizeItemText(
                "&7[AFK] &e" + target.getName() + " &f目前掛機中（已掛機 &e" + duration
                        + "&f），可能無法立即回應你的" + actionLabel + "。"
        ));
    }

    public @Nullable String formatStatusLine(Player player) {
        if (!config.enabled()) {
            return "&7智慧 AFK 保護目前為停用狀態。";
        }
        String mode = isUsingEssentials() ? "EssentialsX 連動" : "內建閒置備援";
        boolean afk = isAfk(player);
        if (!afk) {
            return "&a[AFK] &f狀態：&a在線活動中 &7（來源：" + mode + "）";
        }
        long now = System.currentTimeMillis();
        long since = afkSinceMs.getOrDefault(player.getUniqueId(), now);
        long combat = lastCombatAtMs.getOrDefault(player.getUniqueId(), 0L);
        int rem = remainingGraceSeconds(combat, now, config.combatGraceMs());
        String protectText = rem > 0
                ? "&e戰鬥延遲中（" + rem + " 秒後啟動保護）"
                : "&b保護生效中";
        return "&7[AFK] &f狀態：&e掛機中（" + formatAfkDuration(since, now) + "） &7| " + protectText
                + " &7| 來源：" + mode;
    }
}
