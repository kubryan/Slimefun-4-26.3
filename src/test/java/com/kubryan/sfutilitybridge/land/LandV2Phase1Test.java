package com.kubryan.sfutilitybridge.land;

import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.junit.jupiter.api.Test;

import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class LandV2Phase1Test {

    @Test
    void hardBlocksDungeonWorldEvenWhenWildcardAllowed() {
        assertTrue(LandSettings.isWorldAllowed("world", true, Set.of(), Set.of("sfb_dungeon"), "sfb_dungeon"));
        assertFalse(LandSettings.isWorldAllowed("sfb_dungeon", true, Set.of("sfb_dungeon"), Set.of(), "sfb_dungeon"));
        assertFalse(LandSettings.isWorldAllowed("custom_dungeon", true, Set.of(), Set.of(), "custom_dungeon"));
        assertFalse(LandSettings.isWorldAllowed("blocked_map", true, Set.of(), Set.of("blocked_map"), "sfb_dungeon"));
        assertFalse(LandSettings.isWorldAllowed("other", false, Set.of("world"), Set.of(), "sfb_dungeon"));
    }

    @Test
    void appliesAllFourFlagPresetsWithoutWipingPlayerOverrides() {
        UUID owner = UUID.randomUUID();
        UUID friend = UUID.randomUUID();
        Claim claim = new Claim(UUID.randomUUID(), owner, "Home", "world", null, 0, 10, 0, 10, null, 1L, 1L);
        claim.setPlayerFlag(friend, LandFlag.BUILD, FlagState.ALLOW);

        LandFlagPreset.PRIVATE_HOME.applyTo(claim);
        assertEquals(FlagState.DENY, claim.getClaimFlag(LandFlag.DESTROY));
        assertEquals(FlagState.ALLOW, claim.getPlayerFlag(friend, LandFlag.BUILD)); // 保留好友覆寫

        LandFlagPreset.PUBLIC_SHOP.applyTo(claim);
        assertEquals(FlagState.ALLOW, claim.getClaimFlag(LandFlag.DOOR));
        assertEquals(FlagState.ALLOW, claim.getClaimFlag(LandFlag.TRADE));
        assertEquals(FlagState.DENY, claim.getClaimFlag(LandFlag.CONTAINER));

        LandFlagPreset.COOP_BASE.applyTo(claim);
        assertEquals(FlagState.ALLOW, claim.getClaimFlag(LandFlag.BED));

        LandFlagPreset.AFK_SAFE_ZONE.applyTo(claim);
        assertEquals(FlagState.DENY, claim.getClaimFlag(LandFlag.DAMAGE));
        assertEquals(FlagState.ALLOW, claim.getClaimFlag(LandFlag.KEEP_INVENTORY));
    }

    @Test
    void roundTripsMetadataAndProtectsOwnerFromBan() {
        UUID owner = UUID.randomUUID();
        UUID griefer = UUID.randomUUID();
        Claim claim = new Claim(UUID.randomUUID(), owner, "Castle", "world", null, 0, 20, 0, 20, null, 1L, 1L);
        claim.setEnterMessage("&a歡迎 %player% 來到 %claim% (%owner%)");
        claim.setLeaveMessage("&7下次再見");
        claim.setMessageChannel(Claim.MessageChannel.TITLE);
        claim.setSpawn("world", 10.5, 65.0, 10.5, 90.0f, 0.0f);
        claim.setPublic(true);
        claim.setDescription("歡迎參觀城堡");
        assertFalse(claim.addBan(owner)); // 不可封鎖擁有者
        assertTrue(claim.addBan(griefer));
        assertTrue(claim.isBanned(griefer));
        assertFalse(claim.isBanned(owner));

        assertEquals("&a歡迎 Steve 來到 Castle (Alex)",
                Claim.formatBoundaryMessage(claim.enterMessage(), "Steve", claim.name(), "Alex"));

        // snapshotCopy 必須完整複製所有新欄位
        Claim copy = claim.snapshotCopy();
        assertEquals(Claim.MessageChannel.TITLE, copy.messageChannel());
        assertTrue(copy.hasSpawn());
        assertTrue(copy.isPublic());
        assertEquals("歡迎參觀城堡", copy.description());
        assertTrue(copy.isBanned(griefer));

        // ClaimMetadataCodec YAML round-trip
        YamlConfiguration yml = new YamlConfiguration();
        ClaimMetadataCodec.writeTo(claim, yml, "meta.");

        Claim restored = new Claim(claim.id(), owner, "Castle", "world", null, 0, 20, 0, 20, null, 1L, 1L);
        ClaimMetadataCodec.readFrom(restored, yml.getConfigurationSection("meta"));
        assertEquals(claim.enterMessage(), restored.enterMessage());
        assertEquals(claim.leaveMessage(), restored.leaveMessage());
        assertEquals(Claim.MessageChannel.TITLE, restored.messageChannel());
        assertTrue(restored.hasSpawn());
        assertEquals(10.5, restored.spawnX());
        assertTrue(restored.isPublic());
        assertEquals("歡迎參觀城堡", restored.description());
        assertTrue(restored.isBanned(griefer));
    }

    @Test
    void separatesSpecialSpawnFromNaturalAndCommandSpawns() {
        assertTrue(LandEntityProtectionListener.isSpawnReasonBypassed(CreatureSpawnEvent.SpawnReason.CUSTOM));
        assertTrue(LandEntityProtectionListener.isSpawnReasonBypassed(CreatureSpawnEvent.SpawnReason.COMMAND));
        assertFalse(LandEntityProtectionListener.isSpawnReasonBypassed(CreatureSpawnEvent.SpawnReason.SPAWNER));
        assertFalse(LandEntityProtectionListener.isSpawnReasonBypassed(CreatureSpawnEvent.SpawnReason.TRIAL_SPAWNER));
        assertFalse(LandEntityProtectionListener.isSpawnReasonBypassed(CreatureSpawnEvent.SpawnReason.ENDER_PEARL));

        assertTrue(LandEntityProtectionListener.isSpecialSpawnReason(CreatureSpawnEvent.SpawnReason.SPAWNER));
        assertTrue(LandEntityProtectionListener.isSpecialSpawnReason(CreatureSpawnEvent.SpawnReason.TRIAL_SPAWNER));
        assertTrue(LandEntityProtectionListener.isSpecialSpawnReason(CreatureSpawnEvent.SpawnReason.ENDER_PEARL));
        assertFalse(LandEntityProtectionListener.isSpecialSpawnReason(CreatureSpawnEvent.SpawnReason.NATURAL));
        assertFalse(LandEntityProtectionListener.isSpecialSpawnReason(CreatureSpawnEvent.SpawnReason.SPAWNER_EGG));

        assertTrue(LandFlag.SPECIAL_SPAWN.fallbackDefault());
        assertFalse(LandFlag.SHOOT.fallbackDefault());
        assertTrue(LandFlag.ELYTRA.fallbackDefault());
        assertTrue(LandFlag.TRUSTED_FRIEND_FLAGS.contains(LandFlag.SHOOT));
        assertTrue(LandFlag.TRUSTED_FRIEND_FLAGS.contains(LandFlag.ELYTRA));

        UUID owner = UUID.randomUUID();
        Claim claim = new Claim(UUID.randomUUID(), owner, "Shop", "world", null, 0, 10, 0, 10, null, 1L, 1L);
        LandFlagPreset.PUBLIC_SHOP.applyTo(claim);
        assertEquals(FlagState.DENY, claim.getClaimFlag(LandFlag.MONSTER_SPAWN));
        assertEquals(FlagState.DENY, claim.getClaimFlag(LandFlag.ELYTRA));
        assertEquals(FlagState.DENY, claim.getClaimFlag(LandFlag.SHOOT));
        assertEquals(FlagState.INHERIT, claim.getClaimFlag(LandFlag.SPECIAL_SPAWN));

        LandFlagPreset.AFK_SAFE_ZONE.applyTo(claim);
        assertEquals(FlagState.DENY, claim.getClaimFlag(LandFlag.SPECIAL_SPAWN));
        assertEquals(FlagState.DENY, claim.getClaimFlag(LandFlag.MOB_ENTRY));
        assertEquals(FlagState.DENY, claim.getClaimFlag(LandFlag.WITHER_SPAWN));
    }

    @Test
    void verifiesResidenceTier1FlagsAndPresets() {
        assertTrue(LandFlag.MOB_ENTRY.fallbackDefault());
        assertFalse(LandFlag.WITHER_SPAWN.fallbackDefault());
        assertTrue(LandFlag.DRY_UP.fallbackDefault());
        assertFalse(LandFlag.PRESSURE.fallbackDefault());
        assertFalse(LandFlag.DIODE.fallbackDefault());

        assertTrue(LandFlag.TRUSTED_FRIEND_FLAGS.contains(LandFlag.PRESSURE));
        assertTrue(LandFlag.TRUSTED_FRIEND_FLAGS.contains(LandFlag.DIODE));

        assertEquals(LandFlag.MOB_ENTRY, LandFlag.fromKey("mob-entry"));
        assertEquals(LandFlag.WITHER_SPAWN, LandFlag.fromKey("wither-spawn"));
        assertEquals(LandFlag.DRY_UP, LandFlag.fromKey("dry-up"));
        assertEquals(LandFlag.PRESSURE, LandFlag.fromKey("pressure"));
        assertEquals(LandFlag.DIODE, LandFlag.fromKey("diode"));

        Claim claim = new Claim(UUID.randomUUID(), UUID.randomUUID(), "Base", "world", null, 0, 10, 0, 10, null, 1L, 1L);
        LandFlagPreset.PRIVATE_HOME.applyTo(claim);
        assertEquals(FlagState.DENY, claim.getClaimFlag(LandFlag.PRESSURE));
        assertEquals(FlagState.DENY, claim.getClaimFlag(LandFlag.DIODE));
        assertEquals(FlagState.DENY, claim.getClaimFlag(LandFlag.WITHER_SPAWN));

        LandFlagPreset.PUBLIC_SHOP.applyTo(claim);
        assertEquals(FlagState.ALLOW, claim.getClaimFlag(LandFlag.PRESSURE));
        assertEquals(FlagState.DENY, claim.getClaimFlag(LandFlag.MOB_ENTRY));
    }

    @Test
    void verifiesResidenceTier2FlagsAndPresets() {
        assertTrue(LandFlag.MOB_KILLING.fallbackDefault());
        assertTrue(LandFlag.ANVIL_BREAK.fallbackDefault());
        assertFalse(LandFlag.HEALING.fallbackDefault());
        assertFalse(LandFlag.FEED.fallbackDefault());

        assertTrue(LandFlag.TRUSTED_FRIEND_FLAGS.contains(LandFlag.MOB_KILLING));

        assertEquals(LandFlag.MOB_KILLING, LandFlag.fromKey("mob-killing"));
        assertEquals(LandFlag.ANVIL_BREAK, LandFlag.fromKey("anvil-break"));
        assertEquals(LandFlag.HEALING, LandFlag.fromKey("healing"));
        assertEquals(LandFlag.FEED, LandFlag.fromKey("feed"));

        Claim claim = new Claim(UUID.randomUUID(), UUID.randomUUID(), "AFK", "world", null, 0, 10, 0, 10, null, 1L, 1L);
        LandFlagPreset.PUBLIC_SHOP.applyTo(claim);
        assertEquals(FlagState.DENY, claim.getClaimFlag(LandFlag.ANVIL_BREAK));

        LandFlagPreset.AFK_SAFE_ZONE.applyTo(claim);
        assertEquals(FlagState.ALLOW, claim.getClaimFlag(LandFlag.HEALING));
        assertEquals(FlagState.ALLOW, claim.getClaimFlag(LandFlag.FEED));
        assertEquals(FlagState.DENY, claim.getClaimFlag(LandFlag.ANVIL_BREAK));

        assertTrue(LandFlag.ITEM_DURABILITY.fallbackDefault());
        assertEquals(LandFlag.ITEM_DURABILITY, LandFlag.fromKey("item-durability"));
    }
}
