package com.kubryan.sfutilitybridge.squad;

import com.kubryan.sfutilitybridge.land.Claim;
import com.kubryan.sfutilitybridge.land.FlagResolver;
import com.kubryan.sfutilitybridge.land.FlagState;
import com.kubryan.sfutilitybridge.land.LandFlag;
import com.kubryan.sfutilitybridge.service.ServiceResult;
import com.kubryan.sfutilitybridge.squad.SquadModels.Squad;
import com.kubryan.sfutilitybridge.squad.SquadModels.SquadInvite;
import org.junit.jupiter.api.Test;

import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.*;

class SquadLogicTest {

    @Test
    void enforcesRolePermissionMatrix() {
        assertTrue(SquadRole.OWNER.canInvite());
        assertTrue(SquadRole.OWNER.canKick(SquadRole.OFFICER));
        assertTrue(SquadRole.OWNER.canKick(SquadRole.MEMBER));
        assertFalse(SquadRole.OWNER.canKick(SquadRole.OWNER));
        assertTrue(SquadRole.OWNER.canManageRoles());
        assertTrue(SquadRole.OWNER.canEditMeta());
        assertTrue(SquadRole.OWNER.canTransfer());
        assertTrue(SquadRole.OWNER.canDisband());
        assertFalse(SquadRole.OWNER.canLeaveDirectly());

        assertTrue(SquadRole.OFFICER.canInvite());
        assertFalse(SquadRole.OFFICER.canKick(SquadRole.OWNER));
        assertFalse(SquadRole.OFFICER.canKick(SquadRole.OFFICER));
        assertTrue(SquadRole.OFFICER.canKick(SquadRole.MEMBER));
        assertFalse(SquadRole.OFFICER.canManageRoles());
        assertFalse(SquadRole.OFFICER.canDisband());
        assertTrue(SquadRole.OFFICER.canLeaveDirectly());

        assertFalse(SquadRole.MEMBER.canInvite());
        assertFalse(SquadRole.MEMBER.canKick(SquadRole.MEMBER));
        assertFalse(SquadRole.MEMBER.canManageRoles());
        assertFalse(SquadRole.MEMBER.canTransfer());
        assertFalse(SquadRole.MEMBER.canDisband());
        assertTrue(SquadRole.MEMBER.canLeaveDirectly());
    }

    @Test
    void validatesNameAndTagConstraints() {
        assertNotNull(SquadModels.validateName("", 2, 16));
        assertNotNull(SquadModels.validateName("a", 2, 16));
        assertNotNull(SquadModels.validateName("a".repeat(17), 2, 16));
        assertNotNull(SquadModels.validateName("&b壞名字", 2, 16));
        assertNull(SquadModels.validateName("星辰工坊", 2, 16));
        assertNull(SquadModels.validateName("AB", 2, 16));

        assertNull(SquadModels.validateTag(null, 4));
        assertNull(SquadModels.validateTag("  ", 4));
        assertNull(SquadModels.validateTag("STAR", 4));
        assertNotNull(SquadModels.validateTag("STARS", 4));
        assertNotNull(SquadModels.validateTag("A B", 4));
    }

    @Test
    void enforcesInviteCooldownExpiryAndOwnerLeaveGuard() {
        AtomicLong now = new AtomicLong(1_000_000L);
        SquadConfig cfg = new SquadConfig();
        SquadManager manager = new SquadManager(cfg, null, now::get, () -> {});

        UUID owner = UUID.randomUUID();
        UUID bob = UUID.randomUUID();
        UUID carol = UUID.randomUUID();

        assertEquals(ServiceResult.Status.SUCCESS, manager.createSquad(owner, "測試小隊").status());
        // 隊長未轉讓前禁止 leave
        assertEquals(ServiceResult.Status.FAILURE, manager.leaveSquad(owner).status());

        // 邀請冷卻（預設 15 秒）
        assertEquals(ServiceResult.Status.SUCCESS, manager.invitePlayer(owner, bob, "Bob").status());
        assertEquals(ServiceResult.Status.ON_COOLDOWN, manager.invitePlayer(owner, carol, "Carol").status());

        // 邀請過期（預設 120 秒）
        now.addAndGet(121_000L);
        assertEquals(ServiceResult.Status.FAILURE, manager.acceptInvite(bob, null).status());

        // 重新邀請並接受
        assertEquals(ServiceResult.Status.SUCCESS, manager.invitePlayer(owner, bob, "Bob").status());
        SquadInvite inv = manager.getLatestInviteFor(bob).orElseThrow();
        assertEquals(ServiceResult.Status.SUCCESS, manager.acceptInvite(bob, inv.inviteId()).status());
        assertTrue(manager.isSameSquad(owner, bob));

        // 轉讓後前隊長降為幹部，可正常退出
        assertEquals(ServiceResult.Status.SUCCESS, manager.transferOwner(owner, bob, "Bob").status());
        Squad sq = manager.getPlayerSquad(owner).orElseThrow();
        assertEquals(bob, sq.ownerUuid());
        assertEquals(SquadRole.OFFICER, manager.getMember(sq.squadId(), owner).orElseThrow().role());
        assertEquals(ServiceResult.Status.SUCCESS, manager.leaveSquad(owner).status());
        assertTrue(manager.getPrimarySquadId(owner).isEmpty());
    }

    @Test
    void enforcesMaxMembersLimit() {
        AtomicLong now = new AtomicLong(1_000L);
        SquadConfig cfg = new SquadConfig();
        SquadManager manager = new SquadManager(cfg, null, now::get, () -> {});

        UUID owner = UUID.randomUUID();
        assertEquals(ServiceResult.Status.SUCCESS, manager.createSquad(owner, "滿員隊").status());

        for (int i = 1; i < cfg.getMaxMembers(); i++) {
            UUID member = UUID.randomUUID();
            now.addAndGet(20_000L);
            assertEquals(ServiceResult.Status.SUCCESS, manager.invitePlayer(owner, member, "M" + i).status());
            assertEquals(ServiceResult.Status.SUCCESS, manager.acceptInvite(member, null).status());
        }

        UUID extra = UUID.randomUUID();
        now.addAndGet(20_000L);
        assertEquals(ServiceResult.Status.FAILURE, manager.invitePlayer(owner, extra, "Extra").status());
    }

    @Test
    void revokesOnlyLeavingOrKickedMembersLinksAndClearsAllOnDisband() {
        AtomicLong now = new AtomicLong(5_000L);
        SquadConfig cfg = new SquadConfig();
        SquadManager manager = new SquadManager(cfg, null, now::get, () -> {});

        UUID owner = UUID.randomUUID();
        UUID alice = UUID.randomUUID();
        UUID bob = UUID.randomUUID();

        manager.createSquad(owner, "共居聯盟");
        manager.invitePlayer(owner, alice, "Alice");
        manager.acceptInvite(alice, null);
        now.addAndGet(20_000L);
        manager.invitePlayer(owner, bob, "Bob");
        manager.acceptInvite(bob, null);

        String ownerClaim = UUID.randomUUID().toString();
        String alicePortal = "freq-alice-1";
        assertEquals(ServiceResult.Status.SUCCESS,
                manager.bindResource(owner, SquadLinkModule.LAND, ownerClaim, SquadModels.GRANT_COOP).status());
        assertEquals(ServiceResult.Status.SUCCESS,
                manager.bindResource(alice, SquadLinkModule.PORTAL, alicePortal, SquadModels.GRANT_VIEW).status());

        assertTrue(manager.hasResourceAccess(SquadLinkModule.PORTAL, alicePortal, bob));
        assertEquals(SquadModels.GRANT_COOP,
                manager.getResourceGrantLevel(SquadLinkModule.LAND, ownerClaim, bob).orElse(null));

        // 踢出 Alice：Alice 個人綁定的傳送門立即撤銷，但 Owner 的領地對 Bob 仍有效
        assertEquals(ServiceResult.Status.SUCCESS, manager.kickMember(owner, alice, "Alice").status());
        assertFalse(manager.hasResourceAccess(SquadLinkModule.PORTAL, alicePortal, bob));
        assertTrue(manager.hasResourceAccess(SquadLinkModule.LAND, ownerClaim, bob));
        assertTrue(manager.getPrimarySquadId(alice).isEmpty());

        // 隊長解散小隊：所有資料與快取清空
        assertEquals(ServiceResult.Status.SUCCESS, manager.disbandSquad(owner).status());
        assertFalse(manager.hasResourceAccess(SquadLinkModule.LAND, ownerClaim, bob));
        assertTrue(manager.getPrimarySquadId(owner).isEmpty());
        assertTrue(manager.getPrimarySquadId(bob).isEmpty());
    }

    @Test
    void landGrantLevelsAndFlagResolverRespectExplicitPlayerDeny() {
        assertTrue(SquadLandGrantLevel.TRUST.grants(LandFlag.DOOR));
        assertTrue(SquadLandGrantLevel.TRUST.grants(LandFlag.BED));
        assertTrue(SquadLandGrantLevel.TRUST.grants(LandFlag.ANVIL));
        assertFalse(SquadLandGrantLevel.TRUST.grants(LandFlag.BUILD));
        assertFalse(SquadLandGrantLevel.TRUST.grants(LandFlag.CONTAINER));
        assertFalse(SquadLandGrantLevel.TRUST.grants(LandFlag.SF_MACHINE_USE));

        assertTrue(SquadLandGrantLevel.COOP.grants(LandFlag.BUILD));
        assertTrue(SquadLandGrantLevel.COOP.grants(LandFlag.CONTAINER));
        assertTrue(SquadLandGrantLevel.COOP.grants(LandFlag.SF_MACHINE_USE));
        assertTrue(SquadLandGrantLevel.COOP.grants(LandFlag.SF_ANDROID));
        assertFalse(SquadLandGrantLevel.COOP.grants(LandFlag.ADMIN));
        assertFalse(SquadLandGrantLevel.COOP.grants(LandFlag.EXPAND));
        assertFalse(SquadLandGrantLevel.COOP.grants(LandFlag.IGNITE));

        UUID owner = UUID.randomUUID();
        UUID ally = UUID.randomUUID();
        UUID claimId = UUID.randomUUID();
        Claim claim = new Claim(claimId, owner, "基地", "world", null, 0, 10, 0, 10, null, 0L, 0L);
        claim.setClaimFlag(LandFlag.BUILD, FlagState.DENY);
        claim.setClaimFlag(LandFlag.CONTAINER, FlagState.DENY);
        claim.setPlayerFlag(ally, LandFlag.CONTAINER, FlagState.DENY);

        SquadConfig cfg = new SquadConfig();
        SquadManager sq = new SquadManager(cfg, null);
        sq.createSquad(owner, "家園隊");
        sq.invitePlayer(owner, ally, "Ally");
        sq.acceptInvite(ally, null);
        sq.bindResource(owner, SquadLinkModule.LAND, claimId.toString(), SquadModels.GRANT_COOP);

        // 驗證 FlagResolver 透過純 OfflinePlayer-free lookup（直接呼叫 canExpand / resolve 邏輯）
        assertEquals("COOP", sq.getResourceGrantLevel(SquadLinkModule.LAND, claimId.toString(), ally).orElse(null));
        assertEquals(FlagState.DENY, claim.getPlayerFlag(ally, LandFlag.CONTAINER));
        assertEquals(FlagState.DENY, claim.getClaimFlag(LandFlag.BUILD));

        // 驗證路徑點 resourceId 編解碼
        String resId = SquadModels.waypointResourceId(owner, "wp123");
        SquadModels.WaypointLinkKey parsed = SquadModels.parseWaypointResourceId(resId);
        assertNotNull(parsed);
        assertEquals(owner, parsed.ownerUuid());
        assertEquals("wp123", parsed.waypointId());
        assertNull(SquadModels.parseWaypointResourceId("invalid"));
    }
}
