package com.kubryan.sfutilitybridge.naming;

import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class SpecialNamingTagTest {

    @Test
    void parsesValidTagsWithSpacesBracketsOrChineseText() {
        assertEquals(Set.of(SpecialNamingTag.ND), SpecialNamingTag.parseTags("小黑 nd"));
        assertEquals(Set.of(SpecialNamingTag.ND), SpecialNamingTag.parseTags("小黑[nd]"));
        assertEquals(Set.of(SpecialNamingTag.ND), SpecialNamingTag.parseTags("小黑nd"));
        assertEquals(
                Set.of(SpecialNamingTag.ND, SpecialNamingTag.NATK, SpecialNamingTag.SILENT, SpecialNamingTag.NMOVE),
                SpecialNamingTag.parseTags("展示怪 [ND] (natk) silent nmove")
        );
        assertEquals(Set.of(SpecialNamingTag.NBR, SpecialNamingTag.NED), SpecialNamingTag.parseTags("凋零 nbr ned"));
    }

    @Test
    void doesNotFalseTriggerInsideNormalEnglishWordsOrNumbers() {
        assertTrue(SpecialNamingTag.parseTags("Panda").isEmpty());
        assertTrue(SpecialNamingTag.parseTags("Friend").isEmpty());
        assertTrue(SpecialNamingTag.parseTags("Cindy").isEmpty());
        assertTrue(SpecialNamingTag.parseTags("SilentHill").isEmpty());
        assertTrue(SpecialNamingTag.parseTags("2nd").isEmpty());
        assertTrue(SpecialNamingTag.parseTags("nd2").isEmpty());
    }
}
