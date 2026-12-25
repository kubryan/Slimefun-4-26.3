package com.kubryan.sfutilitybridge.land;

import com.kubryan.sfutilitybridge.land.ClaimManager.ClaimNameEntry;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Residence 風格領地傳送查詢與好友／小隊共享授權單元測試。
 */
class LandTeleportAccessTest {

    @Test
    void squadGrantDetectionMatchesActiveSquadMembership() {
        UUID claimId = UUID.randomUUID();
        UUID ownerId = UUID.randomUUID();
        UUID teammateId = UUID.randomUUID();
        UUID strangerId = UUID.randomUUID();

        long now = System.currentTimeMillis();
        Claim claim = new Claim(claimId, ownerId, "基地", "world", UUID.randomUUID(), 0, 10, 0, 10, null, now, now);
        FlagResolver resolver = new FlagResolver(flag -> true, id -> claimId.equals(id) ? claim : null);
        resolver.setSquadGrantLookup((cid, uid) ->
                (claimId.equals(cid) && teammateId.equals(uid)) ? "TRUST" : null);

        assertTrue(resolver.hasSquadGrant(claim, teammateId));
        assertFalse(resolver.hasSquadGrant(claim, strangerId));
    }

    @Test
    void suggestionFormatterDisambiguatesDuplicateNamesWithOwnerPrefix() {
        List<ClaimNameEntry> entries = List.of(
                new ClaimNameEntry("家", "Alice", true),
                new ClaimNameEntry("家", "Bob", false),
                new ClaimNameEntry("商店", "Charlie", false),
                new ClaimNameEntry("農場", "Alice", true)
        );

        List<String> suggestions = ClaimManager.formatTeleportableSuggestions(entries);
        assertTrue(suggestions.contains("家"));
        assertTrue(suggestions.contains("Alice:家"));
        assertTrue(suggestions.contains("Bob:家"));
        assertTrue(suggestions.contains("商店"));
        assertTrue(suggestions.contains("農場"));
    }
}
