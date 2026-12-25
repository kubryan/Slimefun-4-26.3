package com.kubryan.sfutilitybridge.waypoint;

import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 小隊隊友即時羅盤追蹤純邏輯離線單元測試。
 */
class SquadTeammateCompassTest {

    @Test
    void squadMemberTrackIdRoundTripsSafely() {
        UUID id = UUID.randomUUID();
        String trackId = WaypointManager.squadMemberTrackId(id);

        assertTrue(trackId.startsWith(WaypointManager.SQUAD_MEMBER_TRACK_PREFIX));
        assertEquals(id, WaypointManager.parseSquadMemberTrackId(trackId));

        assertNull(WaypointManager.parseSquadMemberTrackId(null));
        assertNull(WaypointManager.parseSquadMemberTrackId("sq:abc"));
        assertNull(WaypointManager.parseSquadMemberTrackId("sqmem:not-a-uuid"));
    }

    @Test
    void heightDeltaFormattingHandlesUpDownAndLevel() {
        assertEquals("同高度", WaypointManager.formatHeightDelta(0));
        assertEquals("▲ +12m", WaypointManager.formatHeightDelta(12));
        assertEquals("▼ -8m", WaypointManager.formatHeightDelta(-8));
    }
}
