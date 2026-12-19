package com.kubryan.sfutilitybridge.soul;

import org.bukkit.GameMode;
import org.bukkit.Location;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class SoulProjectionSessionTest {

    @Test
    void detectsDoubleSneakWithinWindowAndIgnoresStartupGrace() {
        SoulProjectionSession session = new SoulProjectionSession(
                UUID.randomUUID(),
                new Location(null, 0, 64, 0),
                GameMode.SURVIVAL,
                false,
                false,
                0.1f,
                0.0f,
                null
        );
        long start = session.startedAtMillis();

        // 啟動保護期間內即使連按也不誤觸回魂
        assertFalse(session.registerSneakPress(start + 100L, 400L, 800L));
        assertFalse(session.registerSneakPress(start + 250L, 400L, 800L));

        // 超過保護期：單次按下回傳 false
        long t1 = start + 1_000L;
        assertFalse(session.registerSneakPress(t1, 400L, 800L));
        // 超過 400ms 視窗再按一次，視為新一次起點
        long t2 = t1 + 500L;
        assertFalse(session.registerSneakPress(t2, 400L, 800L));
        // 400ms 內再按一次，成功觸發回魂
        assertTrue(session.registerSneakPress(t2 + 300L, 400L, 800L));
        // 觸發後應重置，第三次單按不會立刻再次觸發
        assertFalse(session.registerSneakPress(t2 + 350L, 400L, 800L));
    }
}
