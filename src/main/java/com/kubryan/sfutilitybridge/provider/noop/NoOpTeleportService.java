package com.kubryan.sfutilitybridge.provider.noop;

import com.kubryan.sfutilitybridge.service.ServiceResult;
import com.kubryan.sfutilitybridge.service.TeleportService;
import org.bukkit.entity.Player;

import java.util.concurrent.CompletableFuture;

public class NoOpTeleportService implements TeleportService {

    @Override
    public boolean isEnabled() {
        return false;
    }

    @Override
    public CompletableFuture<ServiceResult> sendTpa(Player sender, String targetName) {
        return CompletableFuture.completedFuture(ServiceResult.notEnabled());
    }

    @Override
    public CompletableFuture<ServiceResult> acceptTpa(Player receiver) {
        return CompletableFuture.completedFuture(ServiceResult.notEnabled());
    }

    @Override
    public CompletableFuture<ServiceResult> denyTpa(Player receiver) {
        return CompletableFuture.completedFuture(ServiceResult.notEnabled());
    }
}