package com.kubryan.sfutilitybridge.music;

import org.bukkit.entity.Player;
import org.jetbrains.annotations.Nullable;

/**
 * 區域／情境 BGM 擴充介面（Phase 1：World；Phase 2 可直接接入 Land／Environment／Fishing）。
 * 優先權重建議：World=10、Environment=100、Land=200、Event/Boss=300。
 */
public interface MusicContextProvider {

    String id();

    int priority();

    @Nullable MusicModels.MusicContextMatch match(Player player);
}
