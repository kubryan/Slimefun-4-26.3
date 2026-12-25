package com.kubryan.sfutilitybridge.bedrock;

import com.kubryan.sfutilitybridge.compass.BiomeCompassCatalog;
import com.kubryan.sfutilitybridge.compass.BiomeCompassManager;
import com.kubryan.sfutilitybridge.waypoint.WaypointManager;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;

/**
 * 基岩版（Geyser / Floodgate）生態域指南針原生表單。
 */
final class BedrockBiomeCompassForms {

    private final BedrockFormSupport support;

    BedrockBiomeCompassForms(BedrockFormSupport support) {
        this.support = support;
    }

    boolean openBiomeCompassForm(Player player) {
        BiomeCompassManager mgr = support.getPlugin().getBiomeCompassManager();
        if (mgr == null || !mgr.isEnabled() || !support.isAvailableFor(player)) {
            return false;
        }
        WaypointManager wm = support.getPlugin().getWaypointManager();
        WaypointManager.Waypoint temp = (wm != null) ? wm.getTemporaryTarget(player.getUniqueId()) : null;
        String status = (temp != null)
                ? "目前追蹤：" + temp.name() + "（" + temp.x() + ", " + temp.y() + ", " + temp.z() + "）"
                : "目前沒有進行中的暫存羅盤目標。";

        List<String> buttons = List.of(
                "§a搜尋生態域（當前維度）",
                "§e搜尋原版遺蹟（當前維度）",
                "§b管理目前追蹤目標"
        );
        return support.sendSimpleForm(
                player,
                "🧭 生態域指南針",
                status + "\n※ 暫存目標不佔用個人路徑點上限。",
                buttons,
                idx -> {
                    if (idx == null) return;
                    support.playClickSound(player);
                    switch (idx) {
                        case 0 -> openTargetList(player, mgr, BiomeCompassCatalog.TargetKind.BIOME);
                        case 1 -> openTargetList(player, mgr, BiomeCompassCatalog.TargetKind.STRUCTURE);
                        case 2 -> openActiveForm(player, mgr);
                    }
                },
                null
        );
    }

    private void openTargetList(Player player, BiomeCompassManager mgr, BiomeCompassCatalog.TargetKind kind) {
        var targets = BiomeCompassCatalog.getAvailableTargets(
                kind, player.getWorld().getEnvironment(), mgr.config().disabledTargets());
        if (targets.isEmpty()) {
            support.sendSimpleForm(
                    player,
                    kind.displayName(),
                    "目前所在維度沒有可搜尋的目標。",
                    List.of("返回"),
                    idx -> openBiomeCompassForm(player),
                    null
            );
            return;
        }
        List<String> buttons = new ArrayList<>(targets.size() + 1);
        for (BiomeCompassCatalog.TargetSpec spec : targets) {
            buttons.add(spec.displayName());
        }
        buttons.add("返回");

        support.sendSimpleForm(
                player,
                "搜尋" + kind.displayName(),
                "請選擇要搜尋的目標（搜尋冷卻 " + mgr.config().cooldownSeconds() + " 秒）：",
                buttons,
                idx -> {
                    if (idx == null) return;
                    support.playClickSound(player);
                    if (idx < targets.size()) {
                        mgr.locateAndTrack(player, targets.get(idx));
                    } else {
                        openBiomeCompassForm(player);
                    }
                },
                null
        );
    }

    private void openActiveForm(Player player, BiomeCompassManager mgr) {
        WaypointManager wm = support.getPlugin().getWaypointManager();
        WaypointManager.Waypoint temp = (wm != null) ? wm.getTemporaryTarget(player.getUniqueId()) : null;
        if (temp == null) {
            support.sendSimpleForm(
                    player,
                    "目前追蹤目標",
                    "目前沒有進行中的暫存羅盤目標。",
                    List.of("返回"),
                    idx -> openBiomeCompassForm(player),
                    null
            );
            return;
        }
        String worldAlias = support.getPlugin().getConfig().getString("world-aliases." + temp.worldName(), temp.worldName());
        support.sendSimpleForm(
                player,
                "追蹤管理：" + temp.name(),
                "世界：" + worldAlias + "\n座標：" + temp.x() + ", " + temp.y() + ", " + temp.z(),
                List.of("§a存成永久路徑點", "§e分享座標給小隊", "§c停止追蹤", "返回"),
                idx -> {
                    if (idx == null) return;
                    support.playClickSound(player);
                    switch (idx) {
                        case 0 -> mgr.saveCurrentTargetAsWaypoint(player);
                        case 1 -> mgr.shareCurrentTargetToSquad(player);
                        case 2 -> mgr.stopCurrentTracking(player);
                        default -> openBiomeCompassForm(player);
                    }
                },
                null
        );
    }
}
