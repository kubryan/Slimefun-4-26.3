package com.kubryan.sfutilitybridge.hud;

import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/**
 * {@link SlimeHudSuppressor} 純邏輯單元測試（模擬 SlimeHUD {@code PlayerWAILA} 完整生命週期與邊界情境）。
 */
class SlimeHudSuppressorTest {

    private static final class FakeWaila implements SlimeHudSuppressor.PlayerWailaHandle {
        boolean paused = false;
        boolean visible = false;
        String currentFacing = "";
        String previousFacing = "";
        String renderedTitle = "";
        boolean everFlashedStaleTitle = false;
        int refreshCount = 0;

        /**
         * 模擬 SlimeHUD {@code PlayerWAILA#run()} 真實行為。
         */
        void tickSlimeHud() {
            if (paused) {
                return;
            }
            if (currentFacing.equals(previousFacing)) {
                return;
            }
            previousFacing = currentFacing;
            if (currentFacing.isEmpty()) {
                visible = false;
            } else {
                visible = true;
                renderedTitle = currentFacing;
            }
        }

        @Override
        public boolean isPaused() {
            return paused;
        }

        @Override
        public void setPaused(boolean paused) {
            boolean nextVisible = !previousFacing.isEmpty() && !paused;
            if (nextVisible && !previousFacing.equals(currentFacing)) {
                everFlashedStaleTitle = true;
            }
            setVisible(nextVisible);
            this.paused = paused;
        }

        @Override
        public boolean isBarVisible() {
            return visible;
        }

        @Override
        public void setVisible(boolean visible) {
            this.visible = visible;
        }

        @Override
        public void clearPreviousFacing() {
            this.previousFacing = "";
        }

        @Override
        public void refreshNow() {
            refreshCount++;
            tickSlimeHud();
        }
    }

    private static final class FakeBackend implements SlimeHudSuppressor.SlimeHudBackend {
        boolean available = true;
        final Map<UUID, FakeWaila> wailas = new HashMap<>();
        final Map<UUID, Boolean> playerPrefs = new HashMap<>();
        final Set<String> disabledWorlds = new HashSet<>();

        @Override
        public boolean isAvailable() {
            return available;
        }

        @Override
        public SlimeHudSuppressor.PlayerWailaHandle getPlayerWaila(UUID uuid) {
            return wailas.get(uuid);
        }

        @Override
        public boolean isAllowedForPlayer(UUID uuid, String worldName) {
            if (worldName != null && disabledWorlds.contains(worldName)) {
                return false;
            }
            return playerPrefs.getOrDefault(uuid, true);
        }
    }

    @Test
    void suppressHidesSlimeHudAndRestoreHandsOffToRegularSlimefunBlockWithoutFlash() {
        FakeBackend backend = new FakeBackend();
        UUID player = UUID.randomUUID();
        FakeWaila waila = new FakeWaila();
        backend.wailas.put(player, waila);

        // SlimeHUD 先看到 SFU 林業管理器並顯示了 BossBar
        waila.currentFacing = "SFU 林業管理器";
        waila.tickSlimeHud();
        assertTrue(waila.visible);
        assertEquals("SFU 林業管理器", waila.renderedTitle);

        // SFU JadeHudManager 接管顯示進階 HUD -> 應立即抑制 SlimeHUD
        SlimeHudSuppressor suppressor = new SlimeHudSuppressor(backend);
        suppressor.suppress(player);
        assertTrue(waila.paused);
        assertFalse(waila.visible);
        assertTrue(suppressor.isSuppressed(player));

        // 玩家轉向一般黏液機器（禮讓給 SlimeHUD）
        waila.currentFacing = "電動熔爐 | 加工中";
        suppressor.restore(player, "world");

        assertFalse(suppressor.isSuppressed(player));
        assertFalse(waila.paused);
        assertTrue(waila.visible);
        assertEquals("電動熔爐 | 加工中", waila.renderedTitle);
        assertFalse(waila.everFlashedStaleTitle, "恢復 SlimeHUD 時不可閃現舊方塊標題");
        assertEquals(1, waila.refreshCount);
    }

    @Test
    void restoreWhenLookingAtAirKeepsSlimeHudHiddenWithoutStaleFlash() {
        FakeBackend backend = new FakeBackend();
        UUID player = UUID.randomUUID();
        FakeWaila waila = new FakeWaila();
        backend.wailas.put(player, waila);

        waila.currentFacing = "SFU 林業管理器";
        waila.tickSlimeHud();

        SlimeHudSuppressor suppressor = new SlimeHudSuppressor(backend);
        suppressor.suppress(player);
        assertFalse(waila.visible);

        // 玩家移開準星看向空氣
        waila.currentFacing = "";
        suppressor.restore(player, "world");

        assertFalse(waila.paused);
        assertFalse(waila.visible);
        assertFalse(waila.everFlashedStaleTitle);
    }

    @Test
    void respectsPlayerWhoAlreadyManuallyDisabledSlimeHud() {
        FakeBackend backend = new FakeBackend();
        UUID player = UUID.randomUUID();
        FakeWaila waila = new FakeWaila();
        waila.paused = true;
        waila.visible = false;
        backend.wailas.put(player, waila);
        backend.playerPrefs.put(player, false);

        SlimeHudSuppressor suppressor = new SlimeHudSuppressor(backend);
        suppressor.suppress(player);
        assertFalse(suppressor.isSuppressed(player));

        waila.currentFacing = "電動熔爐";
        suppressor.restore(player, "world");
        assertTrue(waila.paused, "原本手動關閉 SlimeHUD 的玩家不可被意外重新開啟");
        assertFalse(waila.visible);
        assertEquals(0, waila.refreshCount);
    }

    @Test
    void respectsToggleOffOrDisabledWorldWhileSuppressed() {
        FakeBackend backend = new FakeBackend();
        UUID player = UUID.randomUUID();
        FakeWaila waila = new FakeWaila();
        backend.wailas.put(player, waila);
        backend.disabledWorlds.add("world_nether");

        SlimeHudSuppressor suppressor = new SlimeHudSuppressor(backend);

        // 情境 1：抑制期間玩家手動執行 /slimehud toggle 關閉
        suppressor.suppress(player);
        backend.playerPrefs.put(player, false);
        waila.currentFacing = "電動熔爐";
        suppressor.restore(player, "world");
        assertTrue(waila.paused);
        assertFalse(waila.visible);

        // 情境 2：抑制期間玩家切換到 SlimeHUD 禁用世界
        backend.playerPrefs.put(player, true);
        waila.paused = false;
        suppressor.suppress(player);
        suppressor.restore(player, "world_nether");
        assertTrue(waila.paused);
        assertFalse(waila.visible);
    }

    @Test
    void reSuppressesIfExternallyUnpausedWhileSfuBarStillActive() {
        FakeBackend backend = new FakeBackend();
        UUID player = UUID.randomUUID();
        FakeWaila waila = new FakeWaila();
        backend.wailas.put(player, waila);

        SlimeHudSuppressor suppressor = new SlimeHudSuppressor(backend);
        suppressor.suppress(player);
        assertTrue(waila.paused);

        // 模擬外部將 SlimeHUD 取消暫停並顯示
        waila.currentFacing = "SFU 林業管理器";
        waila.setPaused(false);
        waila.tickSlimeHud();
        assertTrue(waila.visible);

        // 下一輪輪詢再次呼叫 suppress 應立即壓回隱藏
        suppressor.suppress(player);
        assertTrue(waila.paused);
        assertFalse(waila.visible);
    }

    @Test
    void clearPlayerAndUnavailableBackendAreSafeNoOps() {
        FakeBackend backend = new FakeBackend();
        UUID player = UUID.randomUUID();
        FakeWaila waila = new FakeWaila();
        backend.wailas.put(player, waila);

        SlimeHudSuppressor suppressor = new SlimeHudSuppressor(backend);
        suppressor.suppress(player);
        assertTrue(suppressor.isSuppressed(player));

        suppressor.clearPlayer(player);
        assertFalse(suppressor.isSuppressed(player));
        suppressor.restore(player, "world");
        assertEquals(0, waila.refreshCount);

        // 未安裝 SlimeHUD 時安全略過
        backend.available = false;
        waila.paused = false;
        suppressor.suppress(player);
        assertFalse(suppressor.isSuppressed(player));
        assertFalse(waila.paused);
    }
}
