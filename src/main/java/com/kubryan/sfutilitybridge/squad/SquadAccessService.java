package com.kubryan.sfutilitybridge.squad;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * 供 {@code land/}、{@code waypoint/}、{@code portal/}、{@code dungeon/} 等模組呼叫的唯讀授權介面。
 * 一律以記憶體快取優先，避免在事件熱路徑查詢資料庫。
 */
public interface SquadAccessService {

    boolean isEnabled();

    Optional<UUID> getPrimarySquadId(UUID playerUuid);

    boolean isSameSquad(UUID playerA, UUID playerB);

    boolean hasResourceAccess(SquadLinkModule module, String resourceId, UUID playerUuid);

    Optional<String> getResourceGrantLevel(SquadLinkModule module, String resourceId, UUID playerUuid);

    /** 取得某項資源目前於指定玩家所屬小隊的綁定等級（供資源擁有者 UI 顯示）。 */
    Optional<String> getOwnLinkGrantLevel(SquadLinkModule module, String resourceId, UUID ownerUuid);

    /** 取得玩家所屬小隊中所有指定模組的動態綁定項目。 */
    List<SquadModels.SquadLink> listSquadLinks(UUID playerUuid, SquadLinkModule module);
}
