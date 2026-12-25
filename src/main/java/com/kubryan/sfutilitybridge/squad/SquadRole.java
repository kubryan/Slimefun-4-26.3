package com.kubryan.sfutilitybridge.squad;

import java.util.Locale;

/**
 * 小隊職位與對應權限矩陣（純 Java，便於 JUnit 5 單元測試）。
 */
public enum SquadRole {
    OWNER("隊長", "&6"),
    OFFICER("幹部", "&b"),
    MEMBER("隊員", "&7");

    private final String displayName;
    private final String colorCode;

    SquadRole(String displayName, String colorCode) {
        this.displayName = displayName;
        this.colorCode = colorCode;
    }

    public String displayName() {
        return displayName;
    }

    public String colorCode() {
        return colorCode;
    }

    public String coloredDisplayName() {
        return colorCode + displayName;
    }

    public boolean canInvite() {
        return this == OWNER || this == OFFICER;
    }

    public boolean canKick(SquadRole targetRole) {
        if (targetRole == null) {
            return false;
        }
        return switch (this) {
            case OWNER -> targetRole != OWNER;
            case OFFICER -> targetRole == MEMBER;
            case MEMBER -> false;
        };
    }

    public boolean canManageRoles() {
        return this == OWNER;
    }

    public boolean canEditMeta() {
        return this == OWNER;
    }

    public boolean canTransfer() {
        return this == OWNER;
    }

    public boolean canDisband() {
        return this == OWNER;
    }

    public boolean canLeaveDirectly() {
        return this != OWNER;
    }

    public static SquadRole fromString(String raw) {
        if (raw == null || raw.isBlank()) {
            return MEMBER;
        }
        try {
            return valueOf(raw.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ignored) {
            return MEMBER;
        }
    }
}
