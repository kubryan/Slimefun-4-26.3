package com.kubryan.sfutilitybridge.service;

import org.bukkit.entity.Player;

import java.util.concurrent.CompletableFuture;

public interface PlayerInfoService {

    boolean isEnabled();

    CompletableFuture<ServiceResult> showPlayerInfo(Player player);
}