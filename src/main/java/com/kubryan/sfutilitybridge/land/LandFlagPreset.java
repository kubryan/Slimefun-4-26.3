package com.kubryan.sfutilitybridge.land;

import java.util.EnumMap;
import java.util.Locale;
import java.util.Map;

/**
 * 領地 Flag 快速範本（Residence 風格一鍵預設，僅覆寫領地全域 Flags，保留個別好友信任名單）。
 */
public enum LandFlagPreset {
    PRIVATE_HOME(
            "home",
            "純保護家園",
            "全面防盜防炸防偷，適合個人主基地",
            buildPrivateHome()
    ),
    PUBLIC_SHOP(
            "shop",
            "公開商店／市集",
            "開放訪客進出、開門、按鈕與交易，防盜防炸",
            buildPublicShop()
    ),
    COOP_BASE(
            "coop",
            "好友合住基地",
            "開放進出、門／拉桿／按鈕／床鋪，保留防炸防偷",
            buildCoopBase()
    ),
    AFK_SAFE_ZONE(
            "afk",
            "安全掛機房",
            "關閉 PvP／受傷／摔傷／飢餓／生怪，開啟死亡不噴",
            buildAfkSafeZone()
    );

    private final String id;
    private final String displayName;
    private final String description;
    private final Map<LandFlag, FlagState> flags;

    LandFlagPreset(String id, String displayName, String description, Map<LandFlag, FlagState> flags) {
        this.id = id;
        this.displayName = displayName;
        this.description = description;
        this.flags = Map.copyOf(flags);
    }

    public String id() {
        return id;
    }

    public String displayName() {
        return displayName;
    }

    public String description() {
        return description;
    }

    public Map<LandFlag, FlagState> flags() {
        return flags;
    }

    /** 套用至領地全域 Flags（不清空 {@code playerFlags} 信任名單）。 */
    public void applyTo(Claim claim) {
        if (claim == null) {
            return;
        }
        for (Map.Entry<LandFlag, FlagState> entry : flags.entrySet()) {
            claim.setClaimFlag(entry.getKey(), entry.getValue());
        }
    }

    public static LandFlagPreset fromId(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String key = raw.trim().toLowerCase(Locale.ROOT);
        for (LandFlagPreset preset : values()) {
            if (preset.id.equals(key) || preset.name().toLowerCase(Locale.ROOT).equals(key)) {
                return preset;
            }
        }
        return null;
    }

    private static Map<LandFlag, FlagState> buildPrivateHome() {
        EnumMap<LandFlag, FlagState> m = new EnumMap<>(LandFlag.class);
        m.put(LandFlag.MOVE, FlagState.ALLOW);
        m.put(LandFlag.TP, FlagState.ALLOW);
        m.put(LandFlag.TRADE, FlagState.ALLOW);
        m.put(LandFlag.BUILD, FlagState.DENY);
        m.put(LandFlag.DESTROY, FlagState.DENY);
        m.put(LandFlag.PLACE, FlagState.DENY);
        m.put(LandFlag.CONTAINER, FlagState.DENY);
        m.put(LandFlag.USE, FlagState.DENY);
        m.put(LandFlag.DOOR, FlagState.DENY);
        m.put(LandFlag.BUTTON, FlagState.DENY);
        m.put(LandFlag.PRESSURE, FlagState.DENY);
        m.put(LandFlag.LEVER, FlagState.DENY);
        m.put(LandFlag.DIODE, FlagState.DENY);
        m.put(LandFlag.BED, FlagState.DENY);
        m.put(LandFlag.ANIMAL_DAMAGE, FlagState.DENY);
        m.put(LandFlag.SHOOT, FlagState.DENY);
        m.put(LandFlag.PVP, FlagState.DENY);
        m.put(LandFlag.EXPLOSION_DAMAGE, FlagState.DENY);
        m.put(LandFlag.FIRE_SPREAD, FlagState.DENY);
        m.put(LandFlag.MOB_GRIEF, FlagState.DENY);
        m.put(LandFlag.FLUID_FLOW, FlagState.DENY);
        m.put(LandFlag.PISTON_PUSH, FlagState.DENY);
        m.put(LandFlag.CROP_TRAMPLE, FlagState.DENY);
        m.put(LandFlag.PHANTOM_SPAWN, FlagState.DENY);
        m.put(LandFlag.WITHER_SPAWN, FlagState.DENY);
        m.put(LandFlag.SF_MACHINE_USE, FlagState.DENY);
        m.put(LandFlag.SF_MACHINE_BREAK, FlagState.DENY);
        m.put(LandFlag.SF_CARGO, FlagState.DENY);
        m.put(LandFlag.SF_ANDROID, FlagState.DENY);
        return m;
    }

    private static Map<LandFlag, FlagState> buildPublicShop() {
        EnumMap<LandFlag, FlagState> m = new EnumMap<>(buildPrivateHome());
        m.put(LandFlag.USE, FlagState.ALLOW);
        m.put(LandFlag.DOOR, FlagState.ALLOW);
        m.put(LandFlag.BUTTON, FlagState.ALLOW);
        m.put(LandFlag.PRESSURE, FlagState.ALLOW);
        m.put(LandFlag.TRADE, FlagState.ALLOW);
        m.put(LandFlag.ANVIL, FlagState.ALLOW);
        m.put(LandFlag.ANVIL_BREAK, FlagState.DENY);
        m.put(LandFlag.BEACON, FlagState.ALLOW);
        m.put(LandFlag.ITEM_PICKUP, FlagState.ALLOW);
        m.put(LandFlag.ITEM_DROP, FlagState.ALLOW);
        m.put(LandFlag.MONSTER_SPAWN, FlagState.DENY);
        m.put(LandFlag.MOB_ENTRY, FlagState.DENY);
        m.put(LandFlag.ELYTRA, FlagState.DENY);
        return m;
    }

    private static Map<LandFlag, FlagState> buildCoopBase() {
        EnumMap<LandFlag, FlagState> m = new EnumMap<>(buildPrivateHome());
        m.put(LandFlag.DOOR, FlagState.ALLOW);
        m.put(LandFlag.BUTTON, FlagState.ALLOW);
        m.put(LandFlag.PRESSURE, FlagState.ALLOW);
        m.put(LandFlag.LEVER, FlagState.ALLOW);
        m.put(LandFlag.BED, FlagState.ALLOW);
        m.put(LandFlag.RIDING, FlagState.ALLOW);
        return m;
    }

    private static Map<LandFlag, FlagState> buildAfkSafeZone() {
        EnumMap<LandFlag, FlagState> m = new EnumMap<>(buildPrivateHome());
        m.put(LandFlag.DAMAGE, FlagState.DENY);
        m.put(LandFlag.FALL_DAMAGE, FlagState.DENY);
        m.put(LandFlag.HUNGER, FlagState.DENY);
        m.put(LandFlag.HEALING, FlagState.ALLOW);
        m.put(LandFlag.FEED, FlagState.ALLOW);
        m.put(LandFlag.ANVIL_BREAK, FlagState.DENY);
        m.put(LandFlag.MONSTER_SPAWN, FlagState.DENY);
        m.put(LandFlag.SPECIAL_SPAWN, FlagState.DENY);
        m.put(LandFlag.MOB_ENTRY, FlagState.DENY);
        m.put(LandFlag.PHANTOM_SPAWN, FlagState.DENY);
        m.put(LandFlag.KEEP_INVENTORY, FlagState.ALLOW);
        m.put(LandFlag.KEEP_EXP, FlagState.ALLOW);
        return m;
    }
}
