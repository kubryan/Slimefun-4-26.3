package com.kubryan.sfutilitybridge.service;

import org.bukkit.entity.Player;

import java.util.concurrent.CompletableFuture;

public interface TeleportService {

    boolean isEnabled();

    CompletableFuture<ServiceResult> sendTpa(Player sender, String targetName);

    CompletableFuture<ServiceResult> acceptTpa(Player receiver);

    CompletableFuture<ServiceResult> denyTpa(Player receiver);
}