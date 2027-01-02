package com.kubryan.sfutilitybridge.preferences;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 個人功能總控管理器：
 * - 整合全部個人功能開關與輕量整數偏好（如 {@code slot_lock_mask}）並持久化至資料庫。
 * - 首次開啟時自動同步玩家既有的 PDC／個人設定（零重置無痛遷移）。
 * - 支援外部指令／獨立選單切換時即時回寫快取與資料庫，並於登出／關服時保底同步，避免重登回朔。
 */
public final class PlayerPreferencesManager implements Listener {

    private final SFUtilityBridge plugin;
    private final PreferencesRepository repository;
    private final Map<UUID, EnumMap<PreferenceKey, Boolean>> cache = new ConcurrentHashMap<>();
    private final Map<UUID, Map<String, Integer>> intCache = new ConcurrentHashMap<>();
    private final Set<UUID> applyingPlayers = ConcurrentHashMap.newKeySet();

    public PlayerPreferencesManager(SFUtilityBridge plugin) {
        this.plugin = plugin;
        this.repository = new PreferencesRepository(plugin, plugin.getDatabaseManager());
        this.repository.initialize();
    }

    public void start() {
        cache.clear();
        intCache.clear();
        Map<UUID, PreferencesRepository.PlayerPrefsData> loaded = repository.loadAllSync();
        for (Map.Entry<UUID, PreferencesRepository.PlayerPrefsData> e : loaded.entrySet()) {
            UUID uuid = e.getKey();
            PreferencesRepository.PlayerPrefsData data = e.getValue();
            if (!data.booleans().isEmpty()) {
                cache.put(uuid, new EnumMap<>(data.booleans()));
            }
            if (!data.ints().isEmpty()) {
                intCache.put(uuid, new ConcurrentHashMap<>(data.ints()));
            }
        }
    }

    public void shutdown() {
        // 關服前對已納入偏好快取的線上玩家再同步一次最新 PDC 狀態，確保 0 回朔
        try {
            for (Player online : Bukkit.getOnlinePlayers()) {
                UUID uuid = online.getUniqueId();
                if (cache.containsKey(uuid) || intCache.containsKey(uuid)) {
                    cache.put(uuid, captureLiveSnapshot(online));
                }
            }
        } catch (Throwable ignored) {
        }
        Set<UUID> allUuids = new HashSet<>(cache.keySet());
        allUuids.addAll(intCache.keySet());
        Map<UUID, PreferencesRepository.PlayerPrefsData> combined = new HashMap<>(allUuids.size());
        for (UUID uuid : allUuids) {
            EnumMap<PreferenceKey, Boolean> bools = cache.getOrDefault(uuid, new EnumMap<>(PreferenceKey.class));
            Map<String, Integer> ints = intCache.getOrDefault(uuid, Map.of());
            combined.put(uuid, new PreferencesRepository.PlayerPrefsData(bools, ints));
        }
        repository.saveAllSync(combined);
    }

    public static void notifyIfReady(@Nullable SFUtilityBridge plugin, @Nullable Player player) {
        if (plugin == null || player == null) {
            return;
        }
        PlayerPreferencesManager mgr = plugin.getPlayerPreferencesManager();
        if (mgr != null) {
            mgr.notifyLiveChanged(player);
        }
    }

    /**
     * 供各獨立功能模組在直接切換 PDC／個人設定後即時回寫，避免重登時被舊快取覆寫回朔。
     */
    public void notifyLiveChanged(@Nullable Player player) {
        if (player == null || !player.isOnline()) {
            return;
        }
        UUID uuid = player.getUniqueId();
        if (applyingPlayers.contains(uuid)) {
            return;
        }
        EnumMap<PreferenceKey, Boolean> snapshot = captureLiveSnapshot(player);
        cache.put(uuid, snapshot);
        savePlayerAsync(uuid, snapshot);
    }

    public int getInt(@Nullable Player player, String key, int defaultValue) {
        return player == null ? defaultValue : getInt(player.getUniqueId(), key, defaultValue);
    }

    public int getInt(@Nullable UUID uuid, String key, int defaultValue) {
        if (uuid == null) {
            return defaultValue;
        }
        String normalized = PreferencesRepository.normalizeIntKey(key);
        if (normalized == null) {
            return defaultValue;
        }
        Map<String, Integer> map = intCache.get(uuid);
        if (map == null) {
            return defaultValue;
        }
        Integer val = map.get(normalized);
        return val != null ? val : defaultValue;
    }

    public void setInt(@Nullable Player player, String key, int value) {
        if (player == null) {
            return;
        }
        setInt(player.getUniqueId(), key, value);
    }

    public void setInt(@Nullable UUID uuid, String key, int value) {
        if (uuid == null) {
            return;
        }
        String normalized = PreferencesRepository.normalizeIntKey(key);
        if (normalized == null) {
            return;
        }
        Map<String, Integer> map = intCache.computeIfAbsent(uuid, ignored -> new ConcurrentHashMap<>());
        if (value == 0) {
            map.remove(normalized);
        } else {
            map.put(normalized, value);
        }
        EnumMap<PreferenceKey, Boolean> bools = cache.get(uuid);
        if (bools == null) {
            Player online = Bukkit.getPlayer(uuid);
            if (online != null && online.isOnline()) {
                bools = captureLiveSnapshot(online);
                cache.put(uuid, bools);
            } else {
                bools = new EnumMap<>(PreferenceKey.class);
            }
        }
        savePlayerAsync(uuid, bools);
    }

    private void savePlayerAsync(UUID uuid, EnumMap<PreferenceKey, Boolean> booleans) {
        Map<String, Integer> ints = intCache.get(uuid);
        Map<String, Integer> intsCopy = ints == null ? Map.of() : new LinkedHashMap<>(ints);
        repository.savePlayerAsync(uuid, new EnumMap<>(booleans), intsCopy);
    }

    public List<PreferenceKey> getAvailableKeys() {
        List<PreferenceKey> list = new ArrayList<>();
        for (PreferenceKey key : PreferenceKey.values()) {
            if (key.isFeatureAvailable(plugin)) {
                list.add(key);
            }
        }
        return list;
    }

    public boolean get(Player player, PreferenceKey key) {
        return key.readLiveValue(plugin, player);
    }

    public boolean toggle(Player player, PreferenceKey key) {
        boolean next = !key.readLiveValue(plugin, player);
        set(player, key, next);
        return next;
    }

    public void set(Player player, PreferenceKey key, boolean value) {
        UUID uuid = player.getUniqueId();
        applyingPlayers.add(uuid);
        try {
            key.applyValue(plugin, player, value);
        } finally {
            applyingPlayers.remove(uuid);
        }
        EnumMap<PreferenceKey, Boolean> snapshot = captureLiveSnapshot(player);
        cache.put(uuid, snapshot);
        savePlayerAsync(uuid, snapshot);
    }

    public void applyBatch(Player player, Map<PreferenceKey, Boolean> updates) {
        UUID uuid = player.getUniqueId();
        applyingPlayers.add(uuid);
        try {
            for (Map.Entry<PreferenceKey, Boolean> e : updates.entrySet()) {
                e.getKey().applyValue(plugin, player, Boolean.TRUE.equals(e.getValue()));
            }
        } finally {
            applyingPlayers.remove(uuid);
        }
        EnumMap<PreferenceKey, Boolean> snapshot = captureLiveSnapshot(player);
        cache.put(uuid, snapshot);
        savePlayerAsync(uuid, snapshot);
    }

    private EnumMap<PreferenceKey, Boolean> captureLiveSnapshot(Player player) {
        EnumMap<PreferenceKey, Boolean> map = new EnumMap<>(PreferenceKey.class);
        for (PreferenceKey key : PreferenceKey.values()) {
            if (key.isFeatureAvailable(plugin)) {
                map.put(key, key.readLiveValue(plugin, player));
            }
        }
        return map;
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        UUID uuid = player.getUniqueId();
        EnumMap<PreferenceKey, Boolean> stored = cache.get(uuid);
        if (stored == null || stored.isEmpty()) {
            return;
        }
        // 延遲 2 ticks 待各模組初始化完成後還原資料庫儲存的個人開關
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (!player.isOnline()) return;
            EnumMap<PreferenceKey, Boolean> latest = cache.get(uuid);
            if (latest == null || latest.isEmpty()) return;
            applyingPlayers.add(uuid);
            try {
                for (Map.Entry<PreferenceKey, Boolean> e : latest.entrySet()) {
                    if (e.getKey().isFeatureAvailable(plugin)) {
                        e.getKey().applyValue(plugin, player, Boolean.TRUE.equals(e.getValue()));
                    }
                }
            } finally {
                applyingPlayers.remove(uuid);
            }
        }, 2L);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerQuit(PlayerQuitEvent event) {
        Player player = event.getPlayer();
        UUID uuid = player.getUniqueId();
        if (!cache.containsKey(uuid) && !intCache.containsKey(uuid)) {
            return;
        }
        EnumMap<PreferenceKey, Boolean> snapshot = captureLiveSnapshot(player);
        cache.put(uuid, snapshot);
        savePlayerAsync(uuid, snapshot);
    }
}
