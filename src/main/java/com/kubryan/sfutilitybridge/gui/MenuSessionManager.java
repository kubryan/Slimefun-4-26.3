package com.kubryan.sfutilitybridge.gui;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class MenuSessionManager {

    private final Map<UUID, String> selectedTeleportTargets = new ConcurrentHashMap<>();

    public void setSelectedTarget(UUID playerId, String targetName) {
        if (targetName == null || targetName.isBlank()) {
            selectedTeleportTargets.remove(playerId);
        } else {
            selectedTeleportTargets.put(playerId, targetName);
        }
    }

    public String getSelectedTarget(UUID playerId) {
        return selectedTeleportTargets.get(playerId);
    }

    public void clearPlayer(UUID playerId) {
        selectedTeleportTargets.remove(playerId);
    }

    public void clearAll() {
        selectedTeleportTargets.clear();
    }
}