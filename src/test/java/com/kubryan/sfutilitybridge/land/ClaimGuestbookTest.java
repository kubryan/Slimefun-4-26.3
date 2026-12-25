package com.kubryan.sfutilitybridge.land;

import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 領地訪客留言板資料模型、消毒、上限裁切與 YAML 編解碼離線單元測試。
 */
class ClaimGuestbookTest {

    private static Claim sampleClaim() {
        long now = System.currentTimeMillis();
        return new Claim(
                UUID.randomUUID(), UUID.randomUUID(), "星辰小鎮", "world", null,
                0, 32, 0, 32, null, now, now
        );
    }

    @Test
    void sanitizesMessagesCapsAt27AndCountsPerAuthor() {
        Claim claim = sampleClaim();
        UUID visitorA = UUID.randomUUID();
        UUID visitorB = UUID.randomUUID();

        // Strips &k magic code and newlines, clamps to 60 chars
        String raw = "&b&k歡迎\n參觀" + "A".repeat(80);
        Claim.GuestbookEntry e1 = claim.addGuestbookEntry(visitorA, "Alex", raw, 1000L);
        assertNotNull(e1);
        assertFalse(e1.message().contains("&k"));
        assertFalse(e1.message().contains("\n"));
        assertEquals(Claim.MAX_GUESTBOOK_MESSAGE_LENGTH, e1.message().length());
        assertEquals(1, claim.countGuestbookByAuthor(visitorA));

        assertNull(claim.addGuestbookEntry(visitorA, "Alex", "   &k  ", 2000L));

        // Add 30 more entries -> capped at MAX_GUESTBOOK_ENTRIES (27), newest first
        for (int i = 0; i < 30; i++) {
            claim.addGuestbookEntry(visitorB, "Steve", "msg-" + i, 3000L + i);
        }
        assertEquals(Claim.MAX_GUESTBOOK_ENTRIES, claim.getGuestbookView().size());
        assertEquals("msg-29", claim.getGuestbookView().get(0).message());

        UUID firstId = claim.getGuestbookView().get(0).id();
        assertTrue(claim.removeGuestbookEntry(firstId));
        assertEquals(Claim.MAX_GUESTBOOK_ENTRIES - 1, claim.getGuestbookView().size());
    }

    @Test
    void metadataCodecRoundTripsGuestbookAndEnabledFlag() {
        Claim original = sampleClaim();
        original.setGuestbookEnabled(false);
        UUID author = UUID.randomUUID();
        original.addGuestbookEntry(author, "Builder", "&a蓋得真棒！", 123456789L);

        YamlConfiguration yaml = new YamlConfiguration();
        ClaimMetadataCodec.writeTo(original, yaml, "");

        Claim restored = sampleClaim();
        ClaimMetadataCodec.readFrom(restored, yaml);

        assertFalse(restored.isGuestbookEnabled());
        assertEquals(1, restored.getGuestbookView().size());
        Claim.GuestbookEntry entry = restored.getGuestbookView().get(0);
        assertEquals(author, entry.authorUuid());
        assertEquals("Builder", entry.authorName());
        assertEquals("&a蓋得真棒！", entry.message());
        assertEquals(123456789L, entry.createdAt());

        // snapshotCopy preserves guestbook independently
        Claim snapshot = restored.snapshotCopy();
        restored.clearGuestbook();
        assertEquals(0, restored.getGuestbookView().size());
        assertEquals(1, snapshot.getGuestbookView().size());
    }
}
