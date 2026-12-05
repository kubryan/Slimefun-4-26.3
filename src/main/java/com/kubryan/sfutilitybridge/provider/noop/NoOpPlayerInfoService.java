package com.kubryan.sfutilitybridge.provider.noop;

import com.kubryan.sfutilitybridge.service.PlayerInfoService;
import com.kubryan.sfutilitybridge.service.ServiceResult;
import org.bukkit.entity.Player;

import java.util.concurrent.CompletableFuture;

public class NoOpPlayerInfoService implements PlayerInfoService {

    @Override
    public boolean isEnabled() {
        return false;
    }

    @Override
    public CompletableFuture<ServiceResult> showPlayerInfo(Player player) {
        return CompletableFuture.completedFuture(ServiceResult.notEnabled());
    }
}