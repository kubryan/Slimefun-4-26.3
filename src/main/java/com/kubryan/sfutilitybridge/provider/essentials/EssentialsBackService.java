package com.kubryan.sfutilitybridge.provider.essentials;

import com.earth2me.essentials.User;
import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.service.BackService;
import com.kubryan.sfutilitybridge.service.ServiceResult;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.bukkit.Bukkit;

import java.util.concurrent.CompletableFuture;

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
                return ServiceResult.noPermission();
            }
            User user = ess.getUser(player);
            Location lastLocation = (user != null) ? user.getLastLocation() : null;
            if (lastLocation == null
                    || lastLocation.getWorld() == null
                    || Bukkit.getWorld(lastLocation.getWorld().getUID()) == null) {
                return ServiceResult.fail("messages.back-no-location", "&e目前沒有可返回的先前位置。");
            }
            return executePlayerCommand(
                    player,
                    "essentials:back",
                    ServiceResult.ok("messages.back-requested", "&a正在返回上一次的位置...")
            );
        });
    }
}