package com.kubryan.sfutilitybridge.portal;

import com.kubryan.sfutilitybridge.portal.PortalModels.BlockPos;
import com.kubryan.sfutilitybridge.portal.PortalModels.PortalFrameBounds;
import com.kubryan.sfutilitybridge.portal.PortalTeleportService.CooldownTracker;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class PortalTeleportServiceTest {

    @Test
    void preventsPingPongLoopUntilCooldownExpiresAndPlayerLeavesDestinationBox() {
        CooldownTracker tracker = new CooldownTracker();
        UUID player = UUID.randomUUID();
        long t0 = 10_000L;

        // 傳送到目標節點 B，冷卻 4 秒並鎖定 B
        tracker.recordTeleportArrival(player, "node-b", t0, 4);

        // 冷卻期間留在 B 或離開再進都不可觸發
        assertFalse(tracker.canTrigger(player, "node-b", t0 + 1_000L));
        assertFalse(tracker.canTrigger(player, "node-b", t0 + 3_999L));

        // 就算已超過 4 秒，若從未離開 B 門洞仍不可立即回傳（防原地鬼打牆）
        assertFalse(tracker.canTrigger(player, "node-b", t0 + 5_000L));

        // 先離開 B（傳入 null）後解除滯留鎖，再次踏入且冷卻已過才允許觸發
        assertFalse(tracker.canTrigger(player, null, t0 + 5_100L));
        assertTrue(tracker.canTrigger(player, "node-b", t0 + 5_200L));
    }

    @Test
    void filtersCompanionPeacefulAllowlistStrictly() {
        assertTrue(PortalTeleportService.isPeacefulLeashCandidate(false, false, false, true));
        assertFalse(PortalTeleportService.isPeacefulLeashCandidate(true, false, false, true));   // 敵對怪拒絕
        assertFalse(PortalTeleportService.isPeacefulLeashCandidate(false, true, false, true));   // Boss 拒絕
        assertFalse(PortalTeleportService.isPeacefulLeashCandidate(false, false, true, true));   // 菁英怪拒絕
        assertFalse(PortalTeleportService.isPeacefulLeashCandidate(false, false, false, false)); // 非白名單生物拒絕
    }

    @Test
    void checksInnerPortalAabbOnBothAxes() {
        PortalFrameBounds xBounds = new PortalFrameBounds(PortalAxis.X, 10, 0, 3, 64, 68, new BlockPos(1, 64, 10));
        assertTrue(PortalTeleportService.isInsidePortalAabb(1.5, 65.5, 10.5, xBounds));
        assertFalse(PortalTeleportService.isInsidePortalAabb(1.5, 65.5, 11.5, xBounds)); // 在門外
        assertFalse(PortalTeleportService.isInsidePortalAabb(0.5, 65.5, 10.5, xBounds)); // 在門框上

        PortalFrameBounds zBounds = new PortalFrameBounds(PortalAxis.Z, 5, 20, 24, 64, 69, new BlockPos(5, 64, 21));
        assertTrue(PortalTeleportService.isInsidePortalAabb(5.5, 66.0, 22.0, zBounds));
        assertFalse(PortalTeleportService.isInsidePortalAabb(6.5, 66.0, 22.0, zBounds));
    }

    @Test
    void hardBlocksDungeonAndNonWhitelistedWorlds() {
        PortalConfig cfg = new PortalConfig(
                true,
                java.util.Set.of("world", "world_nether", "world_the_end", "sfb_dungeon"),
                org.bukkit.Material.DEEPSLATE_BRICKS,
                org.bukkit.Material.LODESTONE,
                -96,
                PortalConfig.FrameLimits.defaults(),
                6,
                10,
                15,
                PortalColor.CYAN,
                4,
                4,
                true,
                true,
                5.0,
                0.4
        );
        assertTrue(cfg.isWorldAllowed("world", "sfb_dungeon"));
        assertTrue(cfg.isWorldAllowed("world_nether", "sfb_dungeon"));
        assertFalse(cfg.isWorldAllowed("sfb_dungeon", "sfb_dungeon")); // 即使誤填白名單仍硬封鎖
        assertFalse(cfg.isWorldAllowed("galactifun_moon", "sfb_dungeon"));
    }
}
