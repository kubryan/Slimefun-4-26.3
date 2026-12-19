package com.kubryan.sfutilitybridge.dungeon;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.dungeon.DungeonModels.DungeonInstance;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.plugin.Plugin;

import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 地牢四層傳送防白嫖守衛：
 * <ol>
 *     <li>{@link PlayerTeleportEvent}（HIGHEST）：進入 {@code sfb_dungeon} 必須持有一次性合法入場憑證；攔截跨實例非法傳送。</li>
 *     <li>{@link PlayerCommandPreprocessEvent}（HIGH）：地牢內封鎖 {@code /sethome /setwarp /tpa /tpahere /tpaccept /rtp /tpr /back /soul}（含 {@code e} 前綴與命名空間）。</li>
 *     <li>{@link PlayerTeleportEvent}（MONITOR）：離開 {@code sfb_dungeon} 時清洗 EssentialsX {@code lastLocation}，防止 {@code /back} 免費重進。</li>
 *     <li>{@link PlayerJoinEvent}：登入時若滯留 {@code sfb_dungeon} 但實例已失效，立即安全送回主世界出生點；若實例仍有效則提示一鍵重返。</li>
 * </ol>
 */
public final class DungeonTeleportGuard implements Listener {

    public static final String PERMISSION_BYPASS = "sfutilitybridge.dungeon.bypass";

    private final SFUtilityBridge plugin;
    private final DungeonManager manager;
    /** 一次性合法入場／內部重傳憑證（傳送完成即消耗） */
    private final Set<UUID> authorizedEntries = ConcurrentHashMap.newKeySet();

    public DungeonTeleportGuard(SFUtilityBridge plugin, DungeonManager manager) {
        this.plugin = plugin;
        this.manager = manager;
    }

    public void authorizeTeleport(UUID playerId) {
        if (playerId != null) {
            authorizedEntries.add(playerId);
        }
    }

    public void revokeTeleport(UUID playerId) {
        if (playerId != null) {
            authorizedEntries.remove(playerId);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onPlayerTeleport(PlayerTeleportEvent event) {
        Player player = event.getPlayer();
        Location from = event.getFrom();
        Location to = event.getTo();
        if (to == null || to.getWorld() == null) {
            return;
        }
        boolean toDungeon = manager.isDungeonWorld(to.getWorld());
        boolean fromDungeon = from.getWorld() != null && manager.isDungeonWorld(from.getWorld());

        if (!toDungeon) {
            return;
        }

        if (player.hasPermission(PERMISSION_BYPASS)) {
            authorizedEntries.remove(player.getUniqueId());
            return;
        }

        // 1. 合法持有一次性憑證 → 放行並消耗
        if (authorizedEntries.remove(player.getUniqueId())) {
            return;
        }

        // 2. 若已在同實例內且目的地未跳出所屬實例邊界 → 放行小幅校正
        if (fromDungeon) {
            DungeonInstance inst = manager.getInstanceOfPlayer(player.getUniqueId());
            if (inst != null && inst.containsXZ(to.getX(), to.getZ())) {
                return;
            }
        }

        // 3. 無憑證進入或跨實例傳送 → 攔截！
        event.setCancelled(true);
        player.sendMessage(BaseMenu.colorizeItemText("&c[地牢] 無法透過一般傳送進入或跨越地牢實例（請使用 /dungeon 入場）。"));
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onLeaveDungeonScrubBack(PlayerTeleportEvent event) {
        Location from = event.getFrom();
        Location to = event.getTo();
        if (from.getWorld() == null || to == null || to.getWorld() == null) {
            return;
        }
        if (manager.isDungeonWorld(from.getWorld()) && !manager.isDungeonWorld(to.getWorld())) {
            scrubEssentialsLastLocation(event.getPlayer(), to);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onCommandPreprocess(PlayerCommandPreprocessEvent event) {
        Player player = event.getPlayer();
        if (!manager.isDungeonWorld(player.getWorld()) || player.hasPermission(PERMISSION_BYPASS)) {
            return;
        }
        if (DungeonModels.isBlockedDungeonCommand(event.getMessage())) {
            event.setCancelled(true);
            player.sendMessage(BaseMenu.colorizeItemText("&c[地牢] 地牢實例內禁止使用此傳送／設點指令，請先從藍色出口或輸入 /dungeon leave 離開。"));
        }
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (!player.isOnline()) return;
            DungeonInstance inst = manager.getInstanceOfPlayer(player.getUniqueId());
            if (inst != null && inst.getState() != DungeonModels.DungeonState.CLEANING
                    && inst.getState() != DungeonModels.DungeonState.FAILED) {
                inst.setDisconnectedAtMillis(0L);
                if (!manager.isDungeonWorld(player.getWorld())) {
                    player.sendMessage(BaseMenu.colorizeItemText("&e[地牢] 偵測到你仍有進行中的地牢實例，輸入 &a/dungeon return &e即可重返入口！"));
                }
                return;
            }
            if (manager.isDungeonWorld(player.getWorld())) {
                Location fallback = manager.getWorldManager().getSafeFallbackLocation();
                if (fallback != null) {
                    player.teleport(fallback);
                    player.sendMessage(BaseMenu.colorizeItemText("&e[地牢] 你的前次地牢實例已結束或回收，已將你安全送回出生點。"));
                }
            }
        }, 5L);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        UUID id = event.getPlayer().getUniqueId();
        authorizedEntries.remove(id);
        DungeonInstance inst = manager.getInstanceOfPlayer(id);
        if (inst != null) {
            inst.setDisconnectedAtMillis(System.currentTimeMillis());
        }
    }

    private void scrubEssentialsLastLocation(Player player, Location safeDestination) {
        Plugin essPlugin = Bukkit.getPluginManager().getPlugin("Essentials");
        if (essPlugin == null || !essPlugin.isEnabled()) {
            return;
        }
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (!player.isOnline()) return;
            try {
                Object ess = essPlugin;
                var getUser = ess.getClass().getMethod("getUser", Player.class);
                Object user = getUser.invoke(ess, player);
                if (user == null) return;
                var getLast = user.getClass().getMethod("getLastLocation");
                Object lastLocObj = getLast.invoke(user);
                if (lastLocObj instanceof Location lastLoc
                        && lastLoc.getWorld() != null
                        && manager.isDungeonWorld(lastLoc.getWorld())) {
                    var setLast = user.getClass().getMethod("setLastLocation", Location.class);
                    setLast.invoke(user, safeDestination);
                }
            } catch (Throwable ignored) {
            }
        }, 2L);
    }
}
