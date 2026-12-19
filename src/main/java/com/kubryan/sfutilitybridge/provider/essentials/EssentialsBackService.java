package com.kubryan.sfutilitybridge.provider.essentials;

import com.earth2me.essentials.User;
import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import com.kubryan.sfutilitybridge.service.BackService;
import com.kubryan.sfutilitybridge.service.ServiceResult;
import com.kubryan.sfutilitybridge.teleport.HomeTeleportAnimationManager;
import com.kubryan.sfutilitybridge.teleport.HomeTeleportAnimationSession;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.util.concurrent.CompletableFuture;
import java.util.logging.Level;

public class EssentialsBackService extends EssentialsServiceSupport implements BackService {

    public EssentialsBackService(SFUtilityBridge plugin, Plugin essPlugin) {
        super(plugin, essPlugin);
    }

    @Override
    public boolean isEnabled() {
        return true;
    }

    @Override
    public CompletableFuture<ServiceResult> teleportBack(Player player) {
        return supplyOnMainThread(() -> {
            if (!player.hasPermission("essentials.back")) {
                return CompletableFuture.completedFuture(ServiceResult.noPermission());
            }
            User user = ess.getUser(player);
            Location lastLocation = (user != null) ? user.getLastLocation() : null;
            if (lastLocation == null
                    || lastLocation.getWorld() == null
                    || Bukkit.getWorld(lastLocation.getWorld().getUID()) == null) {
                return CompletableFuture.completedFuture(
                        ServiceResult.fail("messages.back-no-location", "&e目前沒有可返回的先前位置。")
                );
            }

            if (!player.getWorld().equals(lastLocation.getWorld())
                    && ess.getSettings().isWorldTeleportPermissions()
                    && !user.isAuthorized("essentials.worlds." + lastLocation.getWorld().getName())) {
                return CompletableFuture.completedFuture(ServiceResult.noPermission());
            }

            if (plugin.getSoulProjectionManager() != null) {
                plugin.getSoulProjectionManager().forceReturnBeforeTeleport(player);
            }
            if (plugin.getDungeonManager() != null && plugin.getDungeonManager().isDungeonWorld(lastLocation.getWorld())) {
                return CompletableFuture.completedFuture(
                        ServiceResult.fail("messages.dungeon-teleport-blocked", "&c[地牢] 無法透過 /back 返回地牢實例。")
                );
            }
            HomeTeleportAnimationManager animManager = plugin.getHomeTeleportAnimationManager();
            if (animManager != null && animManager.isAnimationEnabledFor(player)) {
                Location origin = player.getLocation().clone();
                String worldLabel = BaseMenu.formatWorldDisplay(plugin, lastLocation.getWorld().getName(), true)
                        .replaceAll("&[0-9a-fk-orA-FK-OR]", "");
                return animManager.startTeleport(
                        player,
                        HomeTeleportAnimationSession.TeleportKind.BACK,
                        worldLabel,
                        lastLocation.clone(),
                        () -> completeBackArrival(player, origin)
                );
            }

            return CompletableFuture.completedFuture(executePlayerCommand(
                    player,
                    "essentials:back",
                    ServiceResult.ok("messages.back-requested", "&a正在返回上一次的位置...")
            ));
        }).thenCompose(future -> future);
    }

    private void completeBackArrival(Player player, Location origin) {
        if (player == null || !player.isOnline()) {
            return;
        }
        try {
            User liveUser = ess.getUser(player);
            if (liveUser == null) {
                return;
            }
            if (origin != null && origin.getWorld() != null
                    && (plugin.getDungeonManager() == null || !plugin.getDungeonManager().isDungeonWorld(origin.getWorld()))
                    && liveUser.isAuthorized("essentials.back.onteleport")) {
                liveUser.setLastLocation(origin);
            }
            liveUser.setLastTeleportTimestamp(System.currentTimeMillis());
            liveUser.enableInvulnerabilityAfterTeleport();
        } catch (Exception ex) {
            plugin.getLogger().log(Level.WARNING, "同步 Essentials Back 抵達狀態時發生錯誤", ex);
        }
    }
}
