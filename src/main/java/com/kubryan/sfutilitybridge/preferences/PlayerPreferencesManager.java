package com.kubryan.sfutilitybridge.preferences;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 個人功能總控管理器：
 * - 整合全部 14 項個人功能開關並持久化至資料庫。
 * - 首次開啟時自動同步玩家既有的 PDC／個人設定（零重置無痛遷移）。
 */
public final class PlayerPreferencesManager implements Listener {

    private final SFUtilityBridge plugin;
    private final PreferencesRepository repository;
    private final Map<UUID, EnumMap<PreferenceKey, Boolean>> cache = new ConcurrentHashMap<>();

    public PlayerPreferencesManager(SFUtilityBridge plugin) {
        this.plugin = plugin;
        this.repository = new PreferencesRepository(plugin, plugin.getDatabaseManager());
        this.repository.initialize();
    }

    public void start() {
        cache.clear();
        cache.putAll(repository.loadAllSync());
    }

    public void shutdown() {
        repository.saveAllSync(cache);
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
        key.applyValue(plugin, player, value);
        EnumMap<PreferenceKey, Boolean> snapshot = captureLiveSnapshot(player);
        cache.put(player.getUniqueId(), snapshot);
        repository.savePlayerAsync(player.getUniqueId(), new EnumMap<>(snapshot));
    }

    public void applyBatch(Player player, Map<PreferenceKey, Boolean> updates) {
        for (Map.Entry<PreferenceKey, Boolean> e : updates.entrySet()) {
            e.getKey().applyValue(plugin, player, Boolean.TRUE.equals(e.getValue()));
        }
        EnumMap<PreferenceKey, Boolean> snapshot = captureLiveSnapshot(player);
        cache.put(player.getUniqueId(), snapshot);
        repository.savePlayerAsync(player.getUniqueId(), new EnumMap<>(snapshot));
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
        EnumMap<PreferenceKey, Boolean> stored = cache.get(player.getUniqueId());
        if (stored == null || stored.isEmpty()) {
            return;
        }
        // 延遲 2 ticks 待各模組初始化完成後還原資料庫儲存的個人開關
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (!player.isOnline()) return;
            for (Map.Entry<PreferenceKey, Boolean> e : stored.entrySet()) {
                if (e.getKey().isFeatureAvailable(plugin)) {
                    e.getKey().applyValue(plugin, player, Boolean.TRUE.equals(e.getValue()));
                }
            }
        }, 2L);
    }
}
