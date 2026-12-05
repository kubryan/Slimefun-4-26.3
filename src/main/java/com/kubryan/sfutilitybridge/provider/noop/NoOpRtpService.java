package com.kubryan.sfutilitybridge.provider.noop;

import com.kubryan.sfutilitybridge.service.RtpService;
import com.kubryan.sfutilitybridge.service.ServiceResult;
import org.bukkit.entity.Player;

import java.util.concurrent.CompletableFuture;

public class NoOpRtpService implements RtpService {

    @Override
    public boolean isEnabled() {
        return false;
    }

    @Override
    public CompletableFuture<ServiceResult> randomTeleport(Player player) {
        return CompletableFuture.completedFuture(ServiceResult.notEnabled());
    }
}