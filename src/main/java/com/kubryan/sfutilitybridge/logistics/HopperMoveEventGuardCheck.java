package com.kubryan.sfutilitybridge.logistics;

import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.Plugin;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 物流模組共用啟動檢查：偵測 Paper 世界設定是否開啟 {@code hopper.disable-move-event: true}。
 * 供熔爐原料格守衛（#5）、漏斗過濾（#6）與漏斗計數器（#7）共用，避免重複洗版警告。
 */
public final class HopperMoveEventGuardCheck {

    private static final AtomicBoolean WARNED_THIS_RUN = new AtomicBoolean(false);

    private HopperMoveEventGuardCheck() {
    }

    public static void resetWarningState() {
        WARNED_THIS_RUN.set(false);
    }

    /**
     * 檢查伺服器與各世界 Paper 設定檔，若偵測到 {@code hopper.disable-move-event: true}，於主控台發出醒目警告（每次啟動／重載僅提醒一次）。
     */
    public static List<String> checkAndWarnOnce(Plugin plugin, String featureName) {
        List<String> offendingSources = findDisableMoveEventSources(plugin);
        if (!offendingSources.isEmpty() && WARNED_THIS_RUN.compareAndSet(false, true)) {
            plugin.getLogger().warning(
                    "[物流警告] 偵測到 Paper 設定 hopper.disable-move-event=true（來源："
                            + String.join(", ", offendingSources)
                            + "）！這會導致「" + featureName
                            + "」等漏斗事件攔截功能失效，請將該項改為 false 後重啟伺服器。"
            );
        }
        return offendingSources;
    }

    public static List<String> findDisableMoveEventSources(Plugin plugin) {
        List<String> offending = new ArrayList<>();
        File serverRoot = plugin.getServer().getWorldContainer();

        File globalPaperDefaults = new File(serverRoot, "config/paper-world-defaults.yml");
        if (globalPaperDefaults.isFile() && isDisableMoveEventEnabled(globalPaperDefaults)) {
            offending.add("config/paper-world-defaults.yml");
        }

        File legacyPaperYml = new File(serverRoot, "paper.yml");
        if (legacyPaperYml.isFile() && isLegacyDisableMoveEventEnabled(legacyPaperYml)) {
            offending.add("paper.yml");
        }

        for (World world : Bukkit.getWorlds()) {
            File worldPaper = new File(world.getWorldFolder(), "paper-world.yml");
            if (worldPaper.isFile() && isDisableMoveEventEnabled(worldPaper)) {
                offending.add(world.getName() + "/paper-world.yml");
            }
        }
        return offending;
    }

    public static boolean isDisableMoveEventEnabled(File paperWorldYml) {
        if (paperWorldYml == null || !paperWorldYml.isFile()) {
            return false;
        }
        try {
            YamlConfiguration yaml = YamlConfiguration.loadConfiguration(paperWorldYml);
            return isDisableMoveEventEnabled(yaml);
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static boolean isDisableMoveEventEnabled(YamlConfiguration yaml) {
        if (yaml == null) {
            return false;
        }
        return yaml.getBoolean("hopper.disable-move-event", false);
    }

    public static boolean isLegacyDisableMoveEventEnabled(File legacyPaperYml) {
        if (legacyPaperYml == null || !legacyPaperYml.isFile()) {
            return false;
        }
        try {
            YamlConfiguration yaml = YamlConfiguration.loadConfiguration(legacyPaperYml);
            return yaml.getBoolean("world-settings.default.hopper.disable-move-event", false);
        } catch (Throwable ignored) {
            return false;
        }
    }
}
