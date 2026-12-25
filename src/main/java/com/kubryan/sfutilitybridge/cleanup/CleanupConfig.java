package com.kubryan.sfutilitybridge.cleanup;

import org.bukkit.configuration.ConfigurationSection;

import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * 對應 {@code system/cleanup.yml}（合併至主設定 {@code cleanup.*}）之強型別設定物件。
 */
public final class CleanupConfig {

    private boolean enabled = true;
    private int intervalSeconds = 300;
    private boolean chatWarningsEnabled = false;
    private Set<Integer> chatWarningSeconds = Set.of(60, 30, 10, 3, 2, 1);
    private boolean broadcastCleanResultChat = true;
    private int actionBarWarningThresholdSeconds = 10;
    private boolean actionBarCleanResult = true;
    private boolean soundEnabled = true;

    private boolean clearItems = true;
    private boolean clearStuckArrows = true;
    private boolean clearExpOrbs = true;

    private int minItemAgeSeconds = 10;
    private int minArrowAgeSeconds = 10;
    private int minExpOrbAgeSeconds = 10;
    private int deathProtectSeconds = 300;

    private boolean protectSoulbound = true;
    private boolean protectSlimefunBackpacks = true;
    private boolean protectShulkerBoxes = true;
    private boolean protectBundles = false;
    private boolean protectNamedItems = false;
    private boolean protectEnchantedItems = false;
    private Set<String> protectAffixRarities = Set.of();

    private Set<String> excludedWorlds = Set.of("sfb_dungeon");

    public void load(ConfigurationSection section) {
        if (section == null) {
            return;
        }
        this.enabled = section.getBoolean("enabled", true);
        this.intervalSeconds = Math.clamp(section.getInt("interval-seconds", 300), 30, 7200);
        this.chatWarningsEnabled = section.getBoolean("chat-warnings-enabled", false);
        List<Integer> rawWarn = section.getIntegerList("chat-warning-seconds");
        if (!rawWarn.isEmpty()) {
            Set<Integer> parsed = new HashSet<>();
            for (Integer sec : rawWarn) {
                if (sec != null && sec > 0 && sec < intervalSeconds) {
                    parsed.add(sec);
                }
            }
            this.chatWarningSeconds = Set.copyOf(parsed);
        } else {
            this.chatWarningSeconds = Set.of(60, 30, 10, 3, 2, 1);
        }
        this.broadcastCleanResultChat = section.getBoolean("broadcast-clean-result-chat", true);
        this.actionBarWarningThresholdSeconds = Math.clamp(
                section.getInt("actionbar-warning-threshold-seconds", 10), 0, 60);
        this.actionBarCleanResult = section.getBoolean("actionbar-clean-result", true);
        this.soundEnabled = section.getBoolean("sound-enabled", true);

        ConfigurationSection targets = section.getConfigurationSection("targets");
        if (targets != null) {
            this.clearItems = targets.getBoolean("clear-items", true);
            this.clearStuckArrows = targets.getBoolean("clear-stuck-arrows", true);
            this.clearExpOrbs = targets.getBoolean("clear-exp-orbs", true);
        }

        ConfigurationSection prot = section.getConfigurationSection("protection");
        if (prot != null) {
            this.minItemAgeSeconds = Math.clamp(prot.getInt("min-item-age-seconds", 10), 0, 600);
            this.minArrowAgeSeconds = Math.clamp(prot.getInt("min-arrow-age-seconds", 10), 0, 600);
            this.minExpOrbAgeSeconds = Math.clamp(prot.getInt("min-exp-orb-age-seconds", 10), 0, 600);
            this.deathProtectSeconds = Math.clamp(prot.getInt("death-protect-seconds", 300), 0, 3600);
            this.protectSoulbound = prot.getBoolean("protect-soulbound", true);
            this.protectSlimefunBackpacks = prot.getBoolean("protect-slimefun-backpacks", true);
            this.protectShulkerBoxes = prot.getBoolean("protect-shulker-boxes", true);
            this.protectBundles = prot.getBoolean("protect-bundles", false);
            this.protectNamedItems = prot.getBoolean("protect-named-items", false);
            this.protectEnchantedItems = prot.getBoolean("protect-enchanted-items", false);
            List<String> rarities = prot.getStringList("protect-affix-rarities");
            Set<String> norm = new HashSet<>();
            for (String r : rarities) {
                if (r != null && !r.isBlank()) {
                    norm.add(r.trim().toUpperCase(Locale.ROOT));
                }
            }
            this.protectAffixRarities = Set.copyOf(norm);
        }

        List<String> worlds = section.getStringList("excluded-worlds");
        Set<String> worldSet = new HashSet<>();
        for (String w : worlds) {
            if (w != null && !w.isBlank()) {
                worldSet.add(w.trim().toLowerCase(Locale.ROOT));
            }
        }
        this.excludedWorlds = Set.copyOf(worldSet);
    }

    public boolean isEnabled() { return enabled; }
    public int getIntervalSeconds() { return intervalSeconds; }
    public boolean isChatWarningsEnabled() { return chatWarningsEnabled; }
    public Set<Integer> getChatWarningSeconds() { return chatWarningSeconds; }
    public boolean isBroadcastCleanResultChat() { return broadcastCleanResultChat; }
    public int getActionBarWarningThresholdSeconds() { return actionBarWarningThresholdSeconds; }
    public boolean isActionBarCleanResult() { return actionBarCleanResult; }
    public boolean isSoundEnabled() { return soundEnabled; }
    public boolean isClearItems() { return clearItems; }
    public boolean isClearStuckArrows() { return clearStuckArrows; }
    public boolean isClearExpOrbs() { return clearExpOrbs; }
    public int getMinItemAgeSeconds() { return minItemAgeSeconds; }
    public int getMinArrowAgeSeconds() { return minArrowAgeSeconds; }
    public int getMinExpOrbAgeSeconds() { return minExpOrbAgeSeconds; }
    public int getDeathProtectSeconds() { return deathProtectSeconds; }
    public boolean isProtectSoulbound() { return protectSoulbound; }
    public boolean isProtectSlimefunBackpacks() { return protectSlimefunBackpacks; }
    public boolean isProtectShulkerBoxes() { return protectShulkerBoxes; }
    public boolean isProtectBundles() { return protectBundles; }
    public boolean isProtectNamedItems() { return protectNamedItems; }
    public boolean isProtectEnchantedItems() { return protectEnchantedItems; }
    public Set<String> getProtectAffixRarities() { return protectAffixRarities; }
    public Set<String> getExcludedWorlds() { return excludedWorlds; }

    public boolean isWorldExcluded(String worldName) {
        if (worldName == null || worldName.isBlank()) {
            return true;
        }
        return excludedWorlds.contains(worldName.toLowerCase(Locale.ROOT));
    }
}
