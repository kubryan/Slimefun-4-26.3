package com.kubryan.sfutilitybridge.hud;

import org.bukkit.Bukkit;
import org.bukkit.boss.BossBar;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitRunnable;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Logger;

/**
 * SlimeHUD 軟依賴抑制橋接器：
 * 當 SFUtilityBridge 的 {@link JadeHudManager} 正在為玩家顯示 BossBar（例如 SFU 專屬機器、
 * 擴充儲桶／刷怪籠、原版方塊或實體）時，暫時暫停並隱藏 SlimeHUD 的 {@code PlayerWAILA} BossBar，
 * 徹底消除兩個插件同時顯示雙重 BossBar 的重疊問題；並在 SFU 隱藏或禮讓 SlimeHUD 時無縫恢復。
 *
 * <p>零硬依賴（純反射），未安裝 SlimeHUD 或版本不相容時自動優雅降級為 no-op。</p>
 */
final class SlimeHudSuppressor {

    interface PlayerWailaHandle {
        boolean isPaused();

        void setPaused(boolean paused);

        boolean isBarVisible();

        void setVisible(boolean visible);

        void clearPreviousFacing();

        void refreshNow();
    }

    interface SlimeHudBackend {
        boolean isAvailable();

        PlayerWailaHandle getPlayerWaila(UUID uuid);

        boolean isAllowedForPlayer(UUID uuid, String worldName);
    }

    private final SlimeHudBackend backend;
    private final Set<UUID> suppressedPlayers = ConcurrentHashMap.newKeySet();

    SlimeHudSuppressor(Logger logger) {
        this(new ReflectiveSlimeHudBackend(logger));
    }

    SlimeHudSuppressor(SlimeHudBackend backend) {
        this.backend = backend;
    }

    /**
     * 在 SFU BossBar 顯示期間抑制該玩家的 SlimeHUD，避免雙重 BossBar 同時疊加。
     */
    void suppress(Player player) {
        if (player == null) {
            return;
        }
        suppress(player.getUniqueId());
    }

    void suppress(UUID uuid) {
        if (uuid == null || !backend.isAvailable()) {
            return;
        }
        PlayerWailaHandle handle = backend.getPlayerWaila(uuid);
        if (handle == null) {
            return;
        }

        if (suppressedPlayers.contains(uuid)) {
            if (!handle.isPaused()) {
                handle.setPaused(true);
            } else if (handle.isBarVisible()) {
                handle.setVisible(false);
            }
            return;
        }

        // 若玩家原本已透過 /slimehud toggle 關閉或處於禁用世界，不介入也不記錄為由 SFU 抑制
        if (handle.isPaused()) {
            return;
        }

        suppressedPlayers.add(uuid);
        handle.setPaused(true);
    }

    /**
     * 當 SFU 隱藏 BossBar 或禮讓 SlimeHUD 時，若先前係由 SFU 抑制則即時恢復 SlimeHUD 顯示。
     */
    void restore(Player player) {
        if (player == null) {
            return;
        }
        restore(player.getUniqueId(), player.getWorld().getName());
    }

    void restore(UUID uuid, String worldName) {
        if (uuid == null || !suppressedPlayers.remove(uuid)) {
            return;
        }
        if (!backend.isAvailable()) {
            return;
        }
        PlayerWailaHandle handle = backend.getPlayerWaila(uuid);
        if (handle == null) {
            return;
        }

        // 若玩家在被抑制期間執行了 /slimehud toggle 關閉或進入了禁用世界，保持暫停不強行重開
        if (!backend.isAllowedForPlayer(uuid, worldName)) {
            if (!handle.isPaused()) {
                handle.setPaused(true);
            }
            return;
        }

        // 先清空 previousFacing 再取消暫停，避免 setPaused(false) 閃現舊方塊標題，隨後立即刷新
        handle.clearPreviousFacing();
        handle.setPaused(false);
        handle.refreshNow();
    }

    /**
     * 玩家離線時清除追蹤狀態，不對離線中玩家發送額外 BossBar 封包。
     */
    void clearPlayer(UUID uuid) {
        if (uuid != null) {
            suppressedPlayers.remove(uuid);
        }
    }

    /**
     * 停用或熱重載時恢復所有由 SFU 抑制中的線上玩家 SlimeHUD 狀態。
     */
    void restoreAll(Iterable<? extends Player> onlinePlayers) {
        if (onlinePlayers != null) {
            for (Player player : onlinePlayers) {
                if (player != null && suppressedPlayers.contains(player.getUniqueId())) {
                    restore(player);
                }
            }
        }
        suppressedPlayers.clear();
    }

    boolean isSuppressed(UUID uuid) {
        return uuid != null && suppressedPlayers.contains(uuid);
    }

    private static final class ReflectiveSlimeHudBackend implements SlimeHudBackend {

        private final Logger logger;
        private boolean initAttempted = false;
        private boolean reflectionReady = false;

        private Method slimeHudGetInstance;
        private Method slimeHudGetPlayerData;
        private Method slimeHudGetConfig;
        private Method wailaMgrGetInstance;
        private Method wailaMgrGetWailas;
        private Method wailaIsPaused;
        private Method wailaSetPaused;
        private Method wailaSetVisible;
        private Method wailaGetBar;
        private Field wailaPreviousFacingField;

        private ReflectiveSlimeHudBackend(Logger logger) {
            this.logger = logger;
        }

        @Override
        public boolean isAvailable() {
            if (!Bukkit.getPluginManager().isPluginEnabled("SlimeHUD")) {
                return false;
            }
            ensureInitialized();
            return reflectionReady;
        }

        private void ensureInitialized() {
            if (initAttempted) {
                return;
            }
            initAttempted = true;
            try {
                Class<?> slimeHudClass = Class.forName("io.github.schntgaispock.slimehud.SlimeHUD");
                slimeHudGetInstance = slimeHudClass.getMethod("getInstance");
                slimeHudGetPlayerData = slimeHudClass.getMethod("getPlayerData");
                slimeHudGetConfig = slimeHudClass.getMethod("getConfig");

                Class<?> wailaMgrClass = Class.forName("io.github.schntgaispock.slimehud.waila.WAILAManager");
                wailaMgrGetInstance = wailaMgrClass.getMethod("getInstance");
                wailaMgrGetWailas = wailaMgrClass.getMethod("getWailas");

                Class<?> playerWailaClass = Class.forName("io.github.schntgaispock.slimehud.waila.PlayerWAILA");
                wailaIsPaused = playerWailaClass.getMethod("isPaused");
                wailaSetPaused = playerWailaClass.getMethod("setPaused", boolean.class);
                wailaSetVisible = playerWailaClass.getMethod("setVisible", boolean.class);

                try {
                    wailaGetBar = playerWailaClass.getMethod("getWAILABar");
                } catch (Throwable ignored) {
                    wailaGetBar = null;
                }
                try {
                    wailaPreviousFacingField = playerWailaClass.getDeclaredField("previousFacing");
                    wailaPreviousFacingField.setAccessible(true);
                } catch (Throwable ignored) {
                    wailaPreviousFacingField = null;
                }

                reflectionReady = true;
            } catch (Throwable t) {
                reflectionReady = false;
                if (logger != null) {
                    logger.warning("[JadeHUD] 無法掛載 SlimeHUD 抑制橋接（版本結構不符，將退回預設模式）: " + t.getMessage());
                }
            }
        }

        @Override
        public PlayerWailaHandle getPlayerWaila(UUID uuid) {
            if (!reflectionReady || uuid == null) {
                return null;
            }
            try {
                Object mgr = wailaMgrGetInstance.invoke(null);
                if (mgr == null) {
                    return null;
                }
                Object rawMap = wailaMgrGetWailas.invoke(mgr);
                if (!(rawMap instanceof Map<?, ?> map)) {
                    return null;
                }
                Object waila = map.get(uuid);
                if (waila == null) {
                    return null;
                }
                return new ReflectivePlayerWailaHandle(waila);
            } catch (Throwable ignored) {
                return null;
            }
        }

        @Override
        public boolean isAllowedForPlayer(UUID uuid, String worldName) {
            if (!reflectionReady || uuid == null) {
                return false;
            }
            try {
                Object slimeHud = slimeHudGetInstance.invoke(null);
                if (slimeHud == null) {
                    return false;
                }
                Object cfgObj = slimeHudGetConfig.invoke(slimeHud);
                if (cfgObj instanceof FileConfiguration cfg) {
                    if (cfg.getBoolean("waila.disabled", false)) {
                        return false;
                    }
                    if (worldName != null) {
                        List<?> disabledWorlds = cfg.getList("waila.disabled-in", Collections.emptyList());
                        if (disabledWorlds != null && disabledWorlds.contains(worldName)) {
                            return false;
                        }
                    }
                }
                Object playerDataObj = slimeHudGetPlayerData.invoke(slimeHud);
                if (playerDataObj instanceof FileConfiguration playerData) {
                    return playerData.getBoolean(uuid.toString() + ".waila", true);
                }
                return true;
            } catch (Throwable ignored) {
                return true;
            }
        }

        private final class ReflectivePlayerWailaHandle implements PlayerWailaHandle {
            private final Object waila;

            private ReflectivePlayerWailaHandle(Object waila) {
                this.waila = waila;
            }

            @Override
            public boolean isPaused() {
                try {
                    return Boolean.TRUE.equals(wailaIsPaused.invoke(waila));
                } catch (Throwable ignored) {
                    return false;
                }
            }

            @Override
            public void setPaused(boolean paused) {
                try {
                    wailaSetPaused.invoke(waila, paused);
                } catch (Throwable ignored) {
                }
            }

            @Override
            public boolean isBarVisible() {
                if (wailaGetBar == null) {
                    return false;
                }
                try {
                    Object bar = wailaGetBar.invoke(waila);
                    return bar instanceof BossBar bossBar && bossBar.isVisible();
                } catch (Throwable ignored) {
                    return false;
                }
            }

            @Override
            public void setVisible(boolean visible) {
                try {
                    wailaSetVisible.invoke(waila, visible);
                } catch (Throwable ignored) {
                }
            }

            @Override
            public void clearPreviousFacing() {
                if (wailaPreviousFacingField == null) {
                    return;
                }
                try {
                    wailaPreviousFacingField.set(waila, "");
                } catch (Throwable ignored) {
                }
            }

            @Override
            public void refreshNow() {
                if (waila instanceof BukkitRunnable runnable) {
                    try {
                        if (!runnable.isCancelled()) {
                            runnable.run();
                        }
                    } catch (Throwable ignored) {
                    }
                }
            }
        }
    }
}
