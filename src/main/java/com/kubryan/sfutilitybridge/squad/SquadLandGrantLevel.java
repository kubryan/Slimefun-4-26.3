package com.kubryan.sfutilitybridge.squad;

import com.kubryan.sfutilitybridge.land.LandFlag;

import java.util.Collections;
import java.util.EnumSet;
import java.util.Locale;
import java.util.Set;

/**
 * 領地綁定小隊時的授權等級：
 * <ul>
 *     <li>{@link #TRUST}：進出、傳送、門／按鈕／拉桿／壓力板／中繼比較器、床、村民交易、鐵砧、烽火台、撿丟物品。</li>
 *     <li>{@link #COOP}：包含 TRUST 全部，外加建造、破壞、放置、容器、剪毛／栓繩／騎乘、Slimefun 機器使用與拆除／貨運／Android（不含 ADMIN／EXPAND／IGNITE）。</li>
 * </ul>
 */
public enum SquadLandGrantLevel {
    TRUST("基礎信任 (TRUST)", buildTrustFlags()),
    COOP("協力共居 (COOP)", buildCoopFlags());

    private final String displayName;
    private final Set<LandFlag> allowedFlags;

    SquadLandGrantLevel(String displayName, Set<LandFlag> allowedFlags) {
        this.displayName = displayName;
        this.allowedFlags = Collections.unmodifiableSet(allowedFlags);
    }

    public String displayName() {
        return displayName;
    }

    public Set<LandFlag> allowedFlags() {
        return allowedFlags;
    }

    public boolean grants(LandFlag flag) {
        return flag != null && allowedFlags.contains(flag);
    }

    public SquadLandGrantLevel nextOrNull() {
        return switch (this) {
            case TRUST -> COOP;
            case COOP -> null;
        };
    }

    public static SquadLandGrantLevel fromString(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return valueOf(raw.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }

    private static Set<LandFlag> buildTrustFlags() {
        EnumSet<LandFlag> set = EnumSet.of(
                LandFlag.MOVE,
                LandFlag.TP,
                LandFlag.USE,
                LandFlag.DOOR,
                LandFlag.BUTTON,
                LandFlag.PRESSURE,
                LandFlag.LEVER,
                LandFlag.DIODE,
                LandFlag.ANVIL,
                LandFlag.BEACON,
                LandFlag.TRADE,
                LandFlag.BED,
                LandFlag.ENDER_PEARL,
                LandFlag.ITEM_PICKUP,
                LandFlag.ITEM_DROP
        );
        return set;
    }

    private static Set<LandFlag> buildCoopFlags() {
        EnumSet<LandFlag> set = EnumSet.copyOf(buildTrustFlags());
        set.add(LandFlag.BUILD);
        set.add(LandFlag.DESTROY);
        set.add(LandFlag.PLACE);
        set.add(LandFlag.CONTAINER);
        set.add(LandFlag.SHEAR);
        set.add(LandFlag.LEASH);
        set.add(LandFlag.RIDING);
        set.add(LandFlag.SF_MACHINE_USE);
        set.add(LandFlag.SF_MACHINE_BREAK);
        set.add(LandFlag.SF_CARGO);
        set.add(LandFlag.SF_ANDROID);
        return set;
    }
}
