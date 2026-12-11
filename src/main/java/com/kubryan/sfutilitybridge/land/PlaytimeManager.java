package com.kubryan.sfutilitybridge.land;

import com.earth2me.essentials.IEssentials;
import com.earth2me.essentials.User;
import com.kubryan.sfutilitybridge.SFUtilityBridge;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Statistic;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;

import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;

/**
 * 有效遊玩時間管理器：優先結合 EssentialsX AFK 狀態與本地閒置門檻，首次啟用自動匯入一次原版遊玩時間。
 */
public final class PlaytimeManager implements Listener {

    private static final long CHECK_INTERVAL_SECONDS = 5L;

    private final SFUtilityBridge plugin;
    private final LandSettings settings;
    private final Function<UUID, PlayerLandProfile> profileProvider;
    private final Runnable dirtyCallback;

    private final Map<UUID, Long> lastActivityMs = new ConcurrentHashMap<>();
    private final Map<UUID, BlockPosSnapshot> lastBlockPos = new ConcurrentHashMap<>();
    private BukkitTask task;

    public PlaytimeManager(
            SFUtilityBridge plugin,
            LandSettings settings,
            Function<UUID, PlayerLandProfile> profileProvider,
            Runnable dirtyCallback
    ) {
        this.plugin = Objects.requireNonNull(plugin, "plugin");
        this.settings = Objects.requireNonNull(settings, "settings");
        this.profileProvider = Objects.requireNonNull(profileProvider, "profileProvider");
        this.dirtyCallback = Objects.requireNonNull(dirtyCallback, "dirtyCallback");
    }

    public void start() {
        stop();
        long now = System.currentTimeMillis();
        for (Player player : Bukkit.getOnlinePlayers()) {
            initializeOnlinePlayer(player, now);
        }
        long periodTicks = CHECK_INTERVAL_SECONDS * 20L;
        this.task = Bukkit.getScheduler().runTaskTimer(plugin, this::tickOnlinePlayers, periodTicks, periodTicks);
    }

    public void stop() {
        if (task != null) {
            task.cancel();
            task = null;
        }
        lastActivityMs.clear();
        lastBlockPos.clear();
    }

    public boolean isIdle(Player player) {
        if (player == null || !player.isOnline()) {
            return true;
        }
        if (isEssentialsAfk(player)) {
            return true;
        }
        long last = lastActivityMs.getOrDefault(player.getUniqueId(), 0L);
        if (last <= 0L) {
            return true;
        }
        long idleThresholdMs = settings.idleTimeoutMinutes() * 60_000L;
        return (System.currentTimeMillis() - last) >= idleThresholdMs;
    }

    public void recordActivity(Player player) {
        if (player == null) {
            return;
        }
        lastActivityMs.put(player.getUniqueId(), System.currentTimeMillis());
    }

    private boolean isEssentialsAfk(Player player) {
        Plugin essPlugin = Bukkit.getPluginManager().getPlugin("Essentials");
        if (essPlugin != null && essPlugin.isEnabled() && essPlugin instanceof IEssentials ess) {
            User user = ess.getUser(player);
            return user != null && user.isAfk();
        }
        return false;
    }

    private void initializeOnlinePlayer(Player player, long nowMs) {
        UUID uuid = player.getUniqueId();
        PlayerLandProfile profile = profileProvider.apply(uuid);
        if (settings.importVanillaPlaytimeOnFirstUse() && !profile.importedVanillaPlaytime()) {
            long vanillaTicks = Math.max(0, player.getStatistic(Statistic.PLAY_ONE_MINUTE));
            long vanillaSeconds = vanillaTicks / 20L;
            profile.markVanillaPlaytimeImported(vanillaSeconds);
            dirtyCallback.run();
        }
        lastActivityMs.put(uuid, nowMs);
        lastBlockPos.put(uuid, BlockPosSnapshot.from(player.getLocation()));
    }

    private void tickOnlinePlayers() {
        if (!settings.isEnabled()) {
            return;
        }
        long now = System.currentTimeMillis();
        long idleThresholdMs = settings.idleTimeoutMinutes() * 60_000L;
        boolean anyUpdated = false;

        for (Player player : Bukkit.getOnlinePlayers()) {
            UUID uuid = player.getUniqueId();
            BlockPosSnapshot currentPos = BlockPosSnapshot.from(player.getLocation());
            BlockPosSnapshot previousPos = lastBlockPos.put(uuid, currentPos);
            if (previousPos != null && !previousPos.equals(currentPos)) {
                lastActivityMs.put(uuid, now);
            }

            if (isEssentialsAfk(player)) {
                continue;
            }

            long lastActive = lastActivityMs.getOrDefault(uuid, now);
            if ((now - lastActive) < idleThresholdMs) {
                PlayerLandProfile profile = profileProvider.apply(uuid);
                profile.addActivePlaytimeSeconds(CHECK_INTERVAL_SECONDS);
                anyUpdated = true;
            }
        }

        if (anyUpdated) {
            dirtyCallback.run();
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(PlayerJoinEvent event) {
        initializeOnlinePlayer(event.getPlayer(), System.currentTimeMillis());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent event) {
        UUID uuid = event.getPlayer().getUniqueId();
        lastActivityMs.remove(uuid);
        lastBlockPos.remove(uuid);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBlockBreak(BlockBreakEvent event) {
        recordActivity(event.getPlayer());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBlockPlace(BlockPlaceEvent event) {
        recordActivity(event.getPlayer());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onInteract(PlayerInteractEvent event) {
        recordActivity(event.getPlayer());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onInventoryClick(InventoryClickEvent event) {
        if (event.getWhoClicked() instanceof Player player) {
            recordActivity(player);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onCommand(PlayerCommandPreprocessEvent event) {
        recordActivity(event.getPlayer());
    }

    private record BlockPosSnapshot(UUID worldId, int x, int y, int z) {
        static BlockPosSnapshot from(Location loc) {
            UUID wid = (loc.getWorld() != null) ? loc.getWorld().getUID() : null;
            return new BlockPosSnapshot(wid, loc.getBlockX(), loc.getBlockY(), loc.getBlockZ());
        }
    }
}