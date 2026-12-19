package com.kubryan.sfutilitybridge.accessory;

import org.bukkit.configuration.file.FileConfiguration;

/**
 * 對應 {@code gameplay/accessories.yml} 的飾品欄設定模型。
 */
public final class AccessoryConfig {

    private boolean enabled = true;
    private boolean dropOnDeath = false;
    private boolean lockInCombat = true;
    private int combatLockSeconds = 10;
    private int scanIntervalTicks = 30;
    private int lowChargeWarnSeconds = 60;
    private int nightVisionDurationTicks = 320;
    private boolean pauseSlowFallingWhileGliding = true;
    private boolean salvageDuplicateRelics = true;
    private int salvageRelicDustYield = 6;
    private int guideTier = -93;

    public void load(FileConfiguration cfg) {
        if (cfg == null) {
            return;
        }
        String p = "accessories";
        this.enabled = cfg.getBoolean(p + ".enabled", true);
        this.dropOnDeath = cfg.getBoolean(p + ".drop-on-death", false);
        this.lockInCombat = cfg.getBoolean(p + ".lock-in-combat", true);
        this.combatLockSeconds = Math.clamp(cfg.getInt(p + ".combat-lock-seconds", 10), 0, 60);
        this.scanIntervalTicks = Math.clamp(cfg.getInt(p + ".scan-interval-ticks", 30), 10, 100);
        this.lowChargeWarnSeconds = Math.clamp(cfg.getInt(p + ".low-charge-warn-seconds", 60), 10, 600);
        this.nightVisionDurationTicks = Math.clamp(cfg.getInt(p + ".night-vision-duration-ticks", 320), 220, 600);
        this.pauseSlowFallingWhileGliding = cfg.getBoolean(p + ".pause-slow-falling-while-gliding", true);
        this.salvageDuplicateRelics = cfg.getBoolean(p + ".salvage-duplicate-relics", true);
        this.salvageRelicDustYield = Math.clamp(cfg.getInt(p + ".salvage-relic-dust-yield", 6), 1, 64);
        this.guideTier = cfg.getInt(p + ".guide-tier", -93);
    }

    public boolean isEnabled() { return enabled; }
    public boolean isDropOnDeath() { return dropOnDeath; }
    public boolean isLockInCombat() { return lockInCombat; }
    public int getCombatLockSeconds() { return combatLockSeconds; }
    public long getCombatLockMillis() { return combatLockSeconds * 1000L; }
    public int getScanIntervalTicks() { return scanIntervalTicks; }
    public int getLowChargeWarnSeconds() { return lowChargeWarnSeconds; }
    public int getNightVisionDurationTicks() { return nightVisionDurationTicks; }
    public boolean isPauseSlowFallingWhileGliding() { return pauseSlowFallingWhileGliding; }
    public boolean isSalvageDuplicateRelics() { return salvageDuplicateRelics; }
    public int getSalvageRelicDustYield() { return salvageRelicDustYield; }
    public int getGuideTier() { return guideTier; }
}
