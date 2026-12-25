package com.kubryan.sfutilitybridge.squad;

import org.bukkit.configuration.ConfigurationSection;

/**
 * 對應 {@code gameplay/squad.yml}（合併至主設定 {@code squad.*}）之強型別設定物件。
 */
public final class SquadConfig {

    private boolean enabled = true;
    private int maxMembers = 8;
    private int maxSquadsPerPlayer = 1;
    private int minNameLength = 2;
    private int maxNameLength = 16;
    private int maxTagLength = 4;
    private int inviteExpireSeconds = 120;
    private int inviteCooldownSeconds = 15;
    private long chatCooldownMs = 800L;

    private boolean landAutoTrust = true;
    private boolean waypointAutoShare = true;
    private boolean portalSquadTier = true;
    private boolean dungeonPartyHook = false;

    private boolean showOnlineCount = true;
    private boolean showMemberDimension = true;
    private boolean shareCoordinatesDefault = false;

    public void load(ConfigurationSection section) {
        if (section == null) {
            return;
        }
        this.enabled = section.getBoolean("enabled", true);

        ConfigurationSection limits = section.getConfigurationSection("limits");
        if (limits != null) {
            this.maxMembers = Math.clamp(limits.getInt("max-members", 8), 2, 32);
            this.maxSquadsPerPlayer = Math.clamp(limits.getInt("max-squads-per-player", 1), 1, 5);
            this.minNameLength = Math.clamp(limits.getInt("min-name-length", 2), 1, 16);
            this.maxNameLength = Math.clamp(limits.getInt("max-name-length", 16), minNameLength, 32);
            this.maxTagLength = Math.clamp(limits.getInt("max-tag-length", 4), 1, 12);
            this.inviteExpireSeconds = Math.clamp(limits.getInt("invite-expire-seconds", 120), 15, 3600);
            this.inviteCooldownSeconds = Math.clamp(limits.getInt("invite-cooldown-seconds", 15), 0, 600);
            this.chatCooldownMs = Math.clamp(limits.getLong("chat-cooldown-ms", 800L), 0L, 10000L);
        }

        ConfigurationSection integration = section.getConfigurationSection("integration");
        if (integration != null) {
            this.landAutoTrust = integration.getBoolean("land-auto-trust", true);
            this.waypointAutoShare = integration.getBoolean("waypoint-auto-share", true);
            this.portalSquadTier = integration.getBoolean("portal-squad-tier", true);
            this.dungeonPartyHook = integration.getBoolean("dungeon-party-hook", false);
        }

        ConfigurationSection sidebar = section.getConfigurationSection("sidebar");
        if (sidebar != null) {
            this.showOnlineCount = sidebar.getBoolean("show-online-count", true);
            this.showMemberDimension = sidebar.getBoolean("show-member-dimension", true);
            this.shareCoordinatesDefault = sidebar.getBoolean("share-coordinates-default", false);
        }
    }

    public boolean isEnabled() {
        return enabled;
    }

    public int getMaxMembers() {
        return maxMembers;
    }

    public int getMaxSquadsPerPlayer() {
        return maxSquadsPerPlayer;
    }

    public int getMinNameLength() {
        return minNameLength;
    }

    public int getMaxNameLength() {
        return maxNameLength;
    }

    public int getMaxTagLength() {
        return maxTagLength;
    }

    public int getInviteExpireSeconds() {
        return inviteExpireSeconds;
    }

    public int getInviteCooldownSeconds() {
        return inviteCooldownSeconds;
    }

    public long getChatCooldownMs() {
        return chatCooldownMs;
    }

    public boolean isLandAutoTrust() {
        return landAutoTrust;
    }

    public boolean isWaypointAutoShare() {
        return waypointAutoShare;
    }

    public boolean isPortalSquadTier() {
        return portalSquadTier;
    }

    public boolean isDungeonPartyHook() {
        return dungeonPartyHook;
    }

    public boolean isShowOnlineCount() {
        return showOnlineCount;
    }

    public boolean isShowMemberDimension() {
        return showMemberDimension;
    }

    public boolean isShareCoordinatesDefault() {
        return shareCoordinatesDefault;
    }
}
