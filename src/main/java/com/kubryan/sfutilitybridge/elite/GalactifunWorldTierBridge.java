package com.kubryan.sfutilitybridge.elite;

import org.bukkit.Bukkit;
import org.bukkit.World;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

/**
 * Galactifun 外星世界難度階級橋接（純反射隔離，無編譯期依賴，未安裝 Galactifun 時安全回傳 {@code null}）。
 * <p>
 * 優先順序：
 * <ol>
 *     <li>{@code elite.galactifun.planet-tiers} 明確設定的星球 ID</li>
 *     <li>呼叫 {@code PlanetaryObject#distanceTo(BaseUniverse.EARTH)}（單位為光年）乘上 {@code KM_PER_LY} 換算為公里後對照公里門檻</li>
 * </ol>
 */
public final class GalactifunWorldTierBridge {

    /** 1 光年對應公里數（與 Galactifun Util.KM_PER_LY 一致） */
    public static final double KM_PER_LIGHT_YEAR = 9.4607304725808E12;

    private boolean initialized = false;
    private boolean available = false;
    private Method worldManagerMethod;
    private Method getWorldMethod;
    private Method getIdMethod;
    private Method distanceToMethod;
    private Object earthObject;

    public Integer resolveTier(World world, EliteConfig config) {
        if (world == null || config == null) {
            return null;
        }
        ensureInitialized();
        if (!available) {
            return null;
        }
        try {
            Object wm = worldManagerMethod.invoke(null);
            if (wm == null) {
                return null;
            }
            Object planetaryWorld = getWorldMethod.invoke(wm, world);
            if (planetaryWorld == null) {
                return null;
            }
            if (getIdMethod != null) {
                Object idObj = getIdMethod.invoke(planetaryWorld);
                if (idObj instanceof String id && !id.isBlank()) {
                    Integer manualPlanet = config.getGalactifunPlanetTier(id);
                    if (manualPlanet != null) {
                        return manualPlanet;
                    }
                }
            }
            if (distanceToMethod != null && earthObject != null) {
                Object distObj = distanceToMethod.invoke(planetaryWorld, earthObject);
                if (distObj instanceof Number n) {
                    double distKm = Math.max(0.0, n.doubleValue()) * KM_PER_LIGHT_YEAR;
                    return config.resolveDistanceTierKm(distKm);
                }
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    private void ensureInitialized() {
        if (initialized) {
            return;
        }
        initialized = true;
        if (!Bukkit.getPluginManager().isPluginEnabled("Galactifun")) {
            available = false;
            return;
        }
        try {
            Class<?> galactifunClass = Class.forName("io.github.addoncommunity.galactifun.Galactifun");
            this.worldManagerMethod = galactifunClass.getMethod("worldManager");
            Class<?> worldManagerClass = Class.forName("io.github.addoncommunity.galactifun.core.managers.WorldManager");
            this.getWorldMethod = worldManagerClass.getMethod("getWorld", World.class);

            Class<?> universalObjClass = Class.forName("io.github.addoncommunity.galactifun.api.universe.UniversalObject");
            this.getIdMethod = universalObjClass.getMethod("getId");
            this.distanceToMethod = universalObjClass.getMethod("distanceTo", universalObjClass);

            Class<?> baseUniverseClass = Class.forName("io.github.addoncommunity.galactifun.base.BaseUniverse");
            Field earthField = baseUniverseClass.getField("EARTH");
            this.earthObject = earthField.get(null);

            this.available = true;
        } catch (Throwable ignored) {
            this.available = false;
        }
    }
}
