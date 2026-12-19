package com.kubryan.sfutilitybridge.cooldown;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import org.bukkit.entity.Player;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class CooldownManager {

    public static final String PERMISSION_BYPASS = "sfutilitybridge.cooldown.bypass";

    private final SFUtilityBridge plugin;
    // actionKey -> (playerUUID -> expireTimestampMillis)
    private final Map<String, Map<UUID, Long>> cooldowns = new ConcurrentHashMap<>();

    public CooldownManager(SFUtilityBridge plugin) {
        this.plugin = plugin;
    }

    public int getConfiguredSeconds(String actionKey) {
        if (actionKey == null || actionKey.isBlank()) {
            return 0;
        }
        return Math.max(0, plugin.getConfig().getInt("cooldowns." + actionKey, 0));
    }

    public boolean hasBypass(Player player, String actionKey) {
        return player.hasPermission(PERMISSION_BYPASS)
                || player.hasPermission(PERMISSION_BYPASS + "." + actionKey);
    }

    /**
     * 取得剩餘冷卻秒數（無條件進位）；若未冷卻、已過期或具繞過權限則回傳 0。
     */
    public long getRemainingSeconds(Player player, String actionKey) {
        if (actionKey == null || actionKey.isBlank() || hasBypass(player, actionKey)) {
            return 0L;
        }

        Map<UUID, Long> actionMap = cooldowns.get(actionKey);
        if (actionMap == null) {
            return 0L;
        }

        UUID uuid = player.getUniqueId();
        Long expireAt = actionMap.get(uuid);
        if (expireAt == null) {
            return 0L;
        }

        long remainingMs = expireAt - System.currentTimeMillis();
        if (remainingMs <= 0L) {
            actionMap.remove(uuid, expireAt);
            return 0L;
        }

        return (remainingMs + 999L) / 1000L;
    }

    public boolean isOnCooldown(Player player, String actionKey) {
        return getRemainingSeconds(player, actionKey) > 0L;
    }

    public void applyCooldown(Player player, String actionKey) {
        if (actionKey == null || actionKey.isBlank() || hasBypass(player, actionKey)) {
            return;
        }

        int seconds = getConfiguredSeconds(actionKey);
        if (seconds <= 0) {
            return;
        }

        long durationMs = seconds * 1000L;
        if (plugin.getAccessoryManager() != null
                && plugin.getAccessoryManager().getEffectEngine().hasActiveBracelet(
                player,
                com.kubryan.sfutilitybridge.accessory.AccessoryType.RESTOCK_AMP_BRACELET
        )) {
            durationMs = Math.round(durationMs * 0.75);
        }

        long now = System.currentTimeMillis();
        Map<UUID, Long> actionMap = cooldowns.computeIfAbsent(actionKey, key -> new ConcurrentHashMap<>());
        if (actionMap.size() > 64) {
            actionMap.entrySet().removeIf(entry -> entry.getValue() <= now);
        }
        actionMap.put(player.getUniqueId(), now + durationMs);
    }

    /**
     * 清理所有已過期的冷卻紀錄，避免長時間開服累積無用鍵值。
     */
    public void purgeExpired() {
        long now = System.currentTimeMillis();
        cooldowns.values().forEach(map -> map.entrySet().removeIf(entry -> entry.getValue() <= now));
    }

    public void clearAll() {
        cooldowns.clear();
    }
}