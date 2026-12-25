package com.kubryan.sfutilitybridge.afk;

import org.bukkit.configuration.file.FileConfiguration;

/**
 * 智慧 AFK 掛機保護設定快照（不可變紀錄，對應 {@code gameplay/afk-protection.yml}）。
 */
public record AfkProtectionConfig(
        boolean enabled,
        boolean useEssentialsIfPresent,
        int fallbackIdleTimeoutSeconds,
        boolean tabPrefixEnabled,
        String tabPrefix,
        boolean chatPrefixEnabled,
        String chatPrefix,
        int combatGraceSeconds,
        boolean protectMobTarget,
        boolean protectPush,
        boolean protectLavaFireSuffocation,
        boolean autoReplyTpa,
        boolean autoReplyWhisper,
        int autoReplyCooldownSeconds
) {

    public static AfkProtectionConfig from(FileConfiguration cfg) {
        String p = "afk-protection.";
        return new AfkProtectionConfig(
                cfg.getBoolean(p + "enabled", true),
                cfg.getBoolean(p + "use-essentials-if-present", true),
                Math.clamp(cfg.getInt(p + "fallback-idle-timeout-seconds", 300), 30, 3600),
                cfg.getBoolean(p + "tab-prefix-enabled", true),
                cfg.getString(p + "tab-prefix", "&7[AFK] &r"),
                cfg.getBoolean(p + "chat-prefix-enabled", true),
                cfg.getString(p + "chat-prefix", "&7[AFK] &r"),
                Math.clamp(cfg.getInt(p + "combat-grace-seconds", 15), 0, 120),
                cfg.getBoolean(p + "protect-mob-target", true),
                cfg.getBoolean(p + "protect-push", true),
                cfg.getBoolean(p + "protect-lava-fire-suffocation", true),
                cfg.getBoolean(p + "auto-reply-tpa", true),
                cfg.getBoolean(p + "auto-reply-whisper", true),
                Math.clamp(cfg.getInt(p + "auto-reply-cooldown-seconds", 30), 5, 300)
        );
    }

    public long fallbackIdleTimeoutMs() {
        return fallbackIdleTimeoutSeconds * 1000L;
    }

    public long combatGraceMs() {
        return combatGraceSeconds * 1000L;
    }

    public long autoReplyCooldownMs() {
        return autoReplyCooldownSeconds * 1000L;
    }
}
