package com.kubryan.sfutilitybridge.gui;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class MenuSessionManager {

    private final Map<UUID, String> selectedTeleportTargets = new ConcurrentHashMap<>();

    public String getSelectedTarget(UUID playerId) {
        return selectedTeleportTargets.get(playerId);
    }

    public void onClose(org.bukkit.entity.Player player, BaseMenu menu) {
        // 預留選單關閉時的狀態追蹤掛鉤；傳送目標保留至玩家離線或手動覆蓋
    }

    public void clearPlayer(UUID playerId) {
        selectedTeleportTargets.remove(playerId);
    }

    public void clearAll() {
        selectedTeleportTargets.clear();
    }
}