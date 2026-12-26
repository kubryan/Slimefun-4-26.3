package com.kubryan.sfutilitybridge.phantom;

import com.destroystokyo.paper.event.entity.PhantomPreSpawnEvent;
import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.land.Claim;
import com.kubryan.sfutilitybridge.land.ClaimManager;
import com.kubryan.sfutilitybridge.land.LandFlag;
import org.bukkit.NamespacedKey;
import org.bukkit.Statistic;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Phantom;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.persistence.PersistentDataType;

/**
 * 夜魅控制系統（/pt toggle、/pt info + 領地 PHANTOM_SPAWN Flag 連動）：
 * <ul>
 *     <li>個人開關預設「開啟生成」，玩家可輸入 {@code /pt toggle} 關閉個人夜魅生成。</li>
 *     <li>若夜魅生成位置或目標玩家所在領地的 {@link LandFlag#PHANTOM_SPAWN} 為禁止，同樣自動攔截生成。</li>
 * </ul>
 */
public final class PhantomControlManager implements Listener {

    private final SFUtilityBridge plugin;
    private final NamespacedKey spawnEnabledKey;

    private boolean featureEnabled;
    private boolean defaultSpawnEnabled;

    public PhantomControlManager(SFUtilityBridge plugin) {
        this.plugin = plugin;
        this.spawnEnabledKey = new NamespacedKey(plugin, "phantom_spawn_enabled");
        reload();
    }

    public void reload() {
        this.featureEnabled = plugin.getConfig().getBoolean("phantom-control.enabled", true);
        this.defaultSpawnEnabled = plugin.getConfig().getBoolean("phantom-control.default-spawn-enabled", true);
    }

    public boolean isFeatureEnabled() {
        return featureEnabled;
    }

    /**
     * 回傳該玩家是否允許夜魅在自身附近生成（預設 true）。
     */
    public boolean isPhantomSpawnEnabledFor(Player player) {
        if (player == null) {
            return true;
        }
        Byte stored = player.getPersistentDataContainer().get(spawnEnabledKey, PersistentDataType.BYTE);
        if (stored == null) {
            return defaultSpawnEnabled;
        }
        return stored == (byte) 1;
    }

    public boolean togglePhantomSpawn(Player player) {
        boolean next = !isPhantomSpawnEnabledFor(player);
        player.getPersistentDataContainer().set(spawnEnabledKey, PersistentDataType.BYTE, next ? (byte) 1 : (byte) 0);
        com.kubryan.sfutilitybridge.preferences.PlayerPreferencesManager.notifyIfReady(plugin, player);
        return next;
    }

    public int getTimeSinceRestTicks(Player player) {
        if (player == null) {
            return 0;
        }
        try {
            return Math.max(0, player.getStatistic(Statistic.TIME_SINCE_REST));
        } catch (Throwable ex) {
            return 0;
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPhantomPreSpawn(PhantomPreSpawnEvent event) {
        Entity spawningFor = event.getSpawningEntity();
        if (featureEnabled && spawningFor instanceof Player player && !isPhantomSpawnEnabledFor(player)) {
            event.setCancelled(true);
            return;
        }

        // 領地 PHANTOM_SPAWN Flag 判定（生成點或目標玩家所在領地任一禁止即攔截）
        ClaimManager cm = plugin.getClaimManager();
        if (cm != null && cm.settings().isEnabled()) {
            Claim spawnClaim = cm.getClaimAt(event.getSpawnLocation());
            if (spawnClaim != null && !cm.flagResolver().resolveEnvironmentFlag(spawnClaim, LandFlag.PHANTOM_SPAWN)) {
                event.setCancelled(true);
                return;
            }
            if (spawningFor != null) {
                Claim targetClaim = cm.getClaimAt(spawningFor.getLocation());
                if (targetClaim != null && !cm.flagResolver().resolveEnvironmentFlag(targetClaim, LandFlag.PHANTOM_SPAWN)) {
                    event.setCancelled(true);
                }
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPhantomCreatureSpawn(CreatureSpawnEvent event) {
        if (!(event.getEntity() instanceof Phantom)) {
            return;
        }
        CreatureSpawnEvent.SpawnReason reason = event.getSpawnReason();
        if (reason == CreatureSpawnEvent.SpawnReason.CUSTOM || reason == CreatureSpawnEvent.SpawnReason.COMMAND) {
            return;
        }
        ClaimManager cm = plugin.getClaimManager();
        if (cm != null && cm.settings().isEnabled()) {
            Claim claim = cm.getClaimAt(event.getLocation());
            if (claim != null && !cm.flagResolver().resolveEnvironmentFlag(claim, LandFlag.PHANTOM_SPAWN)) {
                event.setCancelled(true);
            }
        }
    }
}
