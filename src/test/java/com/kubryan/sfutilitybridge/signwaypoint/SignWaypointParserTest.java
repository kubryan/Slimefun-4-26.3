package com.kubryan.sfutilitybridge.signwaypoint;

import org.junit.jupiter.api.Test;

import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SignWaypointParserTest {

    private static final Set<String> ALL_ALLOWED = Set.copyOf(SignWaypointAction.defaultAllowedKeys());
    private static final UUID CREATOR = UUID.fromString("11111111-2222-3333-4444-555555555555");

    @Test
    void parsesSingleLineWarpAndPreservesExtraNotes() {
        var res = SignWaypointParser.parse(
                new String[]{"[/warp 商店街]", "", "&e每日特賣", "&7歡迎光臨"},
                ALL_ALLOWED,
                true,
                CREATOR
        );
        assertEquals(SignWaypointParser.ParseKind.WAYPOINT, res.kind());
        assertNotNull(res.data());
        assertEquals(SignWaypointAction.WARP, res.data().action());
        assertEquals("商店街", res.data().argument());
        assertEquals(2, res.data().extraNotes().size());
        assertEquals("&e每日特賣", res.data().extraNotes().get(0));
        assertEquals("&7歡迎光臨", res.data().extraNotes().get(1));
        assertEquals("/warp 商店街", res.data().toCanonicalCommand());
    }

    @Test
    void parsesTwoLineLongWarpNameWithoutLeadingSlash() {
        var res = SignWaypointParser.parse(
                new String[]{"[warp]", "超級無敵大商店街主館", "免費傳送", ""},
                ALL_ALLOWED,
                true,
                CREATOR
        );
        assertEquals(SignWaypointParser.ParseKind.WAYPOINT, res.kind());
        assertNotNull(res.data());
        assertEquals(SignWaypointAction.WARP, res.data().action());
        assertEquals("超級無敵大商店街主館", res.data().argument());
        assertEquals(1, res.data().extraNotes().size());
        assertEquals("免費傳送", res.data().extraNotes().get(0));
    }

    @Test
    void parsesTitleAndMsgTagsWithBracketsAndHexColors() {
        var res = SignWaypointParser.parse(
                new String[]{"title:[&#FFAA00黃金商店]", "msg:[&a點擊立即傳送&k不要亂碼]", "[/warp shop]", ""},
                ALL_ALLOWED,
                true,
                CREATOR
        );
        assertEquals(SignWaypointParser.ParseKind.WAYPOINT, res.kind());
        assertNotNull(res.data());
        assertEquals(SignWaypointAction.WARP, res.data().action());
        assertEquals("shop", res.data().argument());
        assertEquals("&#FFAA00黃金商店", res.data().customTitle());
        assertEquals("&a點擊立即傳送不要亂碼", res.data().customMsg());

        String[] display = SignWaypointParser.formatDisplayLegacyLines(res.data(), true);
        assertEquals("&#FFAA00黃金商店", display[0]);
        assertEquals("&fshop", display[1]);
        assertEquals("&a點擊立即傳送不要亂碼", display[2]);
        assertEquals("&8✦ 快捷路牌", display[3]);
    }

    @Test
    void normalizesLandTpPrefixAndSfGuide() {
        var landRes = SignWaypointParser.parse(
                new String[]{"[/land tp 公會總部]", "", "", ""},
                ALL_ALLOWED,
                true,
                CREATOR
        );
        assertEquals(SignWaypointParser.ParseKind.WAYPOINT, landRes.kind());
        assertNotNull(landRes.data());
        assertEquals(SignWaypointAction.LAND, landRes.data().action());
        assertEquals("公會總部", landRes.data().argument());

        var guideRes = SignWaypointParser.parse(
                new String[]{"[/sf guide]", "", "", ""},
                ALL_ALLOWED,
                true,
                CREATOR
        );
        assertEquals(SignWaypointParser.ParseKind.WAYPOINT, guideRes.kind());
        assertNotNull(guideRes.data());
        assertEquals(SignWaypointAction.GUIDE, guideRes.data().action());
        assertEquals("", guideRes.data().argument());
    }

    @Test
    void detectsHelpMarkerHalfAndFullWidth() {
        assertEquals(
                SignWaypointParser.ParseKind.HELP_MARKER,
                SignWaypointParser.parse(new String[]{"[?]", "", "", ""}, ALL_ALLOWED, true, CREATOR).kind()
        );
        assertEquals(
                SignWaypointParser.ParseKind.HELP_MARKER,
                SignWaypointParser.parse(new String[]{"", "［？］", "", ""}, ALL_ALLOWED, true, CREATOR).kind()
        );
    }

    @Test
    void ignoresNormalDecorativeBracketSignsAndRejectsDisallowedSlashCommands() {
        var decorative = SignWaypointParser.parse(
                new String[]{"[我的倉庫]", "雜物與礦石", "", ""},
                ALL_ALLOWED,
                true,
                CREATOR
        );
        assertEquals(SignWaypointParser.ParseKind.NONE, decorative.kind());
        assertNull(decorative.data());

        var dangerous = SignWaypointParser.parse(
                new String[]{"[/op Steve]", "", "", ""},
                ALL_ALLOWED,
                true,
                CREATOR
        );
        assertEquals(SignWaypointParser.ParseKind.REJECTED, dangerous.kind());
        assertNotNull(dangerous.errorMessage());

        var blockedByWhitelist = SignWaypointParser.parse(
                new String[]{"[/rtp]", "", "", ""},
                Set.of("warp", "home"),
                true,
                CREATOR
        );
        assertEquals(SignWaypointParser.ParseKind.REJECTED, blockedByWhitelist.kind());
    }

    @Test
    void rejectsMissingRequiredArgument() {
        var missingWarp = SignWaypointParser.parse(
                new String[]{"[/warp]", "", "", ""},
                ALL_ALLOWED,
                true,
                CREATOR
        );
        assertEquals(SignWaypointParser.ParseKind.REJECTED, missingWarp.kind());
        assertTrue(missingWarp.errorMessage() != null && missingWarp.errorMessage().contains("目標名稱"));
    }

    @Test
    void roundTripsEditableRawLinesForSneakEdit() {
        var original = new SignWaypointParser.SignWaypointData(
                SignWaypointAction.WARP,
                "商店街",
                "&6黃金商店",
                "&7一鍵傳送",
                java.util.List.of(),
                CREATOR
        );
        String[] editable = SignWaypointParser.formatEditableRawLines(original);
        var reparsed = SignWaypointParser.parse(editable, ALL_ALLOWED, true, CREATOR);
        assertEquals(SignWaypointParser.ParseKind.WAYPOINT, reparsed.kind());
        assertNotNull(reparsed.data());
        assertEquals(SignWaypointAction.WARP, reparsed.data().action());
        assertEquals("商店街", reparsed.data().argument());
        assertEquals("&6黃金商店", reparsed.data().customTitle());
        assertEquals("&7一鍵傳送", reparsed.data().customMsg());
    }

    @Test
    void parsesDirectCommandForSignwpSet() {
        var res = SignWaypointParser.parseDirectCommand("[/land tp 農場基地]", ALL_ALLOWED, CREATOR);
        assertEquals(SignWaypointParser.ParseKind.WAYPOINT, res.kind());
        assertNotNull(res.data());
        assertEquals(SignWaypointAction.LAND, res.data().action());
        assertEquals("農場基地", res.data().argument());
    }
}
