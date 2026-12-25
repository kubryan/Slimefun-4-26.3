package com.kubryan.sfutilitybridge.land;

import com.kubryan.sfutilitybridge.music.provider.LandMusicProvider;
import com.kubryan.sfutilitybridge.music.provider.WorldMusicProvider;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class ClaimMusicMetadataTest {

    @Test
    void normalizesAndCopiesMusicTrackId() {
        Claim claim = new Claim(
                UUID.randomUUID(),
                UUID.randomUUID(),
                "Home",
                "world",
                UUID.randomUUID(),
                0, 10, 0, 10,
                null,
                1000L,
                1000L
        );

        assertNull(claim.musicTrackId());

        claim.setMusicTrackId("  SMP_Morning  ");
        assertEquals("smp_morning", claim.musicTrackId());

        Claim copy = claim.snapshotCopy();
        assertEquals("smp_morning", copy.musicTrackId());

        claim.setMusicTrackId("   ");
        assertNull(claim.musicTrackId());
        assertEquals("smp_morning", copy.musicTrackId());
    }

    @Test
    void roundTripsMusicTrackIdThroughClaimMetadataCodec() {
        UUID id = UUID.randomUUID();
        UUID owner = UUID.randomUUID();
        Claim source = new Claim(id, owner, "MusicClaim", "world", null, 0, 16, 0, 16, null, 1L, 1L);
        source.setMusicTrackId("Disc_Relic");

        YamlConfiguration yaml = new YamlConfiguration();
        ClaimMetadataCodec.writeTo(source, yaml, "claim.");
        assertEquals("disc_relic", yaml.getString("claim.music-track-id"));

        Claim loaded = new Claim(id, owner, "MusicClaim", "world", null, 0, 16, 0, 16, null, 1L, 1L);
        ClaimMetadataCodec.readFrom(loaded, yaml.getConfigurationSection("claim"));
        assertEquals("disc_relic", loaded.musicTrackId());

        // 清空後重新序列化應移除欄位
        loaded.setMusicTrackId(null);
        ClaimMetadataCodec.writeTo(loaded, yaml, "claim.");
        assertNull(yaml.getString("claim.music-track-id"));
    }

    @Test
    void landMusicProviderOutranksWorldMusicProvider() {
        LandMusicProvider landProvider = new LandMusicProvider(null);
        WorldMusicProvider worldProvider = new WorldMusicProvider(() -> null);

        assertEquals("land", landProvider.id());
        assertEquals(200, landProvider.priority());
        assertTrue(landProvider.priority() > worldProvider.priority());
        assertNull(landProvider.match(null));
    }
}
