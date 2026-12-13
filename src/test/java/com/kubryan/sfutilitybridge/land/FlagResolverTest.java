package com.kubryan.sfutilitybridge.land;

import org.bukkit.entity.Player;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class FlagResolverTest {

    private static Player fakePlayer(UUID uuid, boolean isAdmin) {
        return (Player) Proxy.newProxyInstance(
                Player.class.getClassLoader(),
                new Class<?>[]{Player.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "getUniqueId" -> uuid;
                    case "hasPermission" -> isAdmin;
                    case "isOp" -> isAdmin;
                    default -> false;
                }
        );
    }

    @Test
    void enforcesOwnerAdminPlayerClaimParentAndDefaultPrecedence() {
        UUID ownerId = UUID.randomUUID();
        UUID guestId = UUID.randomUUID();
        UUID friendId = UUID.randomUUID();
        UUID adminId = UUID.randomUUID();
        UUID parentId = UUID.randomUUID();
        UUID childId = UUID.randomUUID();

        Claim parent = new Claim(parentId, ownerId, "Parent", "world", null, 0, 50, 0, 50, null, 1L, 1L);
        parent.setClaimFlag(LandFlag.CONTAINER, FlagState.ALLOW);
        parent.setClaimFlag(LandFlag.PHANTOM_SPAWN, FlagState.DENY);

        Claim child = new Claim(childId, ownerId, "Child", "world", null, 10, 20, 10, 20, parentId, 2L, 2L);
        child.setPlayerFlag(friendId, LandFlag.BUILD, FlagState.ALLOW);
        child.setPlayerFlag(guestId, LandFlag.CONTAINER, FlagState.DENY);

        Map<UUID, Claim> store = Map.of(parentId, parent, childId, child);
        FlagResolver resolver = new FlagResolver(LandFlag::fallbackDefault, store::get);

        Player owner = fakePlayer(ownerId, false);
        Player friend = fakePlayer(friendId, false);
        Player guest = fakePlayer(guestId, false);
        Player admin = fakePlayer(adminId, true);

        // 1. 擁有者與管理員永遠允許
        assertTrue(resolver.isAllowed(owner, child, LandFlag.DESTROY));
        assertTrue(resolver.isAllowed(admin, child, LandFlag.DESTROY));
        // 2. 子領地環境 Flag 繼承父領地
        assertFalse(resolver.resolveEnvironmentFlag(child, LandFlag.PHANTOM_SPAWN));
        // 3. 玩家覆寫優於領地／父領地覆寫
        assertTrue(resolver.isAllowed(friend, child, LandFlag.CONTAINER));
        assertFalse(resolver.isAllowed(guest, child, LandFlag.CONTAINER));
        // 4. 好友個人 BUILD 覆寫生效，訪客則落回預設值 false
        assertTrue(resolver.isAllowed(friend, child, LandFlag.BUILD));
        assertFalse(resolver.isAllowed(guest, child, LandFlag.BUILD));
        // 5. 擴充權限判定
        child.setPlayerFlag(friendId, LandFlag.EXPAND, FlagState.ALLOW);
        assertTrue(resolver.canExpandClaim(friend, child));
        assertFalse(resolver.canExpandClaim(guest, child));
    }
}
