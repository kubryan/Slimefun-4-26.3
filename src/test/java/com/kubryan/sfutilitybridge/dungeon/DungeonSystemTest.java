package com.kubryan.sfutilitybridge.dungeon;

import com.kubryan.sfutilitybridge.dungeon.DungeonModels.RoomCategory;
import com.kubryan.sfutilitybridge.dungeon.DungeonModels.RoomTemplateDef;
import org.bukkit.Material;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Random;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class DungeonSystemTest {

    @Test
    void slotOriginsNeverOverlap() {
        int spacing = 256;
        int[] o0 = DungeonModels.computeSlotOrigin(0, spacing);
        int[] o1 = DungeonModels.computeSlotOrigin(1, spacing);
        int[] o8 = DungeonModels.computeSlotOrigin(8, spacing);
        assertEquals(0, o0[0]);
        assertEquals(0, o0[2]);
        assertEquals(256, o1[0]);
        assertEquals(0, o1[2]);
        assertEquals(0, o8[0]);
        assertEquals(256, o8[2]);
    }

    @Test
    void bossDamageCapEnforcesMaxPercent() {
        assertEquals(18.0, DungeonModels.applyBossDamageCap(999.0, 200.0, 0.09), 0.0001);
        assertEquals(10.0, DungeonModels.applyBossDamageCap(10.0, 200.0, 0.09), 0.0001);
        assertEquals(0.0, DungeonModels.applyBossDamageCap(-5.0, 200.0, 0.09), 0.0001);
    }

    @Test
    void markerWoolWhitelistExcludesDecorativePinkWool() {
        Set<Material> whitelist = Set.of(
                Material.RED_WOOL,
                Material.YELLOW_WOOL,
                Material.PURPLE_WOOL,
                Material.LIME_WOOL,
                Material.CYAN_WOOL,
                Material.ORANGE_WOOL
        );
        assertTrue(DungeonModels.isWhitelistedMarkerWool(Material.RED_WOOL, whitelist));
        assertTrue(DungeonModels.isWhitelistedMarkerWool(Material.CYAN_WOOL, whitelist));
        // 玫瑰塔裝飾用粉紅羊毛絕對不可被掃描器誤刪
        assertFalse(DungeonModels.isWhitelistedMarkerWool(Material.PINK_WOOL, whitelist));
        assertFalse(DungeonModels.isWhitelistedMarkerWool(Material.WHITE_WOOL, whitelist));
    }

    @Test
    void blockedDungeonCommandsCatchAliasesAndNamespaces() {
        assertTrue(DungeonModels.isBlockedDungeonCommand("/sethome base"));
        assertTrue(DungeonModels.isBlockedDungeonCommand("/esethome base"));
        assertTrue(DungeonModels.isBlockedDungeonCommand("/essentials:setwarp boss"));
        assertTrue(DungeonModels.isBlockedDungeonCommand("/tpa Steve"));
        assertTrue(DungeonModels.isBlockedDungeonCommand("/tpahere Alex"));
        assertTrue(DungeonModels.isBlockedDungeonCommand("/essentials:rtp"));
        assertTrue(DungeonModels.isBlockedDungeonCommand("/back"));
        assertTrue(DungeonModels.isBlockedDungeonCommand("/soul"));

        assertFalse(DungeonModels.isBlockedDungeonCommand("/dungeon leave"));
        assertFalse(DungeonModels.isBlockedDungeonCommand("/acc"));
        assertFalse(DungeonModels.isBlockedDungeonCommand("/msg Steve hi"));
    }

    @Test
    void roomChainSkipsDisabledTrapCorridorInPhase1() {
        List<RoomTemplateDef> rooms = List.of(
                new RoomTemplateDef("dungeon_entrance", RoomCategory.ENTRANCE, "入口", 11, 7, 11, 0, 0, true, "", List.of()),
                new RoomTemplateDef("dungeon_corridor", RoomCategory.CORRIDOR, "走廊", 5, 6, 9, 10, 0, true, "", List.of()),
                new RoomTemplateDef("dungeon_corridor_trap", RoomCategory.CORRIDOR, "陷阱", 5, 6, 13, 10, 0, false, "", List.of()),
                new RoomTemplateDef("dungeon_combat", RoomCategory.COMBAT, "試煉", 15, 8, 15, 10, 1, true, "", List.of()),
                new RoomTemplateDef("dungeon_boss", RoomCategory.BOSS, "古殿", 17, 10, 17, 10, 0, true, "iron_warden", List.of())
        );
        List<RoomTemplateDef> chain = DungeonTemplateBuilder.selectRoomChain(() -> rooms, 3, new Random(42));
        assertEquals(RoomCategory.ENTRANCE, chain.get(0).category());
        assertEquals(RoomCategory.BOSS, chain.get(chain.size() - 1).category());
        assertTrue(chain.stream().noneMatch(r -> r.id().equals("dungeon_corridor_trap")));
    }
}
