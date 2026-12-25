package com.kubryan.sfutilitybridge.bedrock;

import com.kubryan.sfutilitybridge.multiblock.MultiblockHologramManager;
import com.kubryan.sfutilitybridge.multiblock.PonderCatalog;
import com.kubryan.sfutilitybridge.multiblock.PonderStep;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;

/**
 * 基岩版（Geyser / Floodgate）Ponder 多方塊逐格組裝教學原生控制盤。
 */
final class BedrockPonderForms {

    private final BedrockFormSupport support;

    BedrockPonderForms(BedrockFormSupport support) {
        this.support = support;
    }

    boolean openPonderForm(Player player) {
        var plugin = support.getPlugin();
        MultiblockHologramManager holo = plugin.getMultiblockHologramManager();
        if (holo == null || !support.isAvailableFor(player)) {
            return false;
        }
        PonderStep.StatusSnapshot active = holo.getPonderStatus(player);
        if (active != null) {
            String desc = "目前教學：" + active.entryName()
                    + "\n步驟：" + (active.stepIndex() + 1) + "/" + active.totalSteps()
                    + "（第 " + (active.currentLayerY() + 1) + "/" + active.totalLayers() + " 層）"
                    + "\n應放置：" + active.currentBlockLabel()
                    + "\n模式：" + active.mode().label() + "｜朝向：" + active.rotation().label();
            List<String> buttons = List.of(
                    active.playing() ? "§e⏸ 暫停自動播放" : "§a▶ 開始自動播放",
                    "§e◀ 上一步",
                    "§e下一步 ▶",
                    "§b↻ 旋轉 90°",
                    "§d切換模式（" + active.mode().label() + "）",
                    "§c✖ 關閉教學投影",
                    "§f切換其他多方塊教學"
            );
            return support.sendSimpleForm(
                    player,
                    "🧱 Ponder 教學控制盤",
                    desc,
                    buttons,
                    idx -> {
                        if (idx == null) return;
                        support.playClickSound(player);
                        switch (idx) {
                            case 0 -> { holo.ponderPlayPause(player); openPonderForm(player); }
                            case 1 -> { holo.ponderPrev(player); openPonderForm(player); }
                            case 2 -> { holo.ponderNext(player); openPonderForm(player); }
                            case 3 -> { holo.ponderRotate(player); openPonderForm(player); }
                            case 4 -> { holo.ponderCycleMode(player); openPonderForm(player); }
                            case 5 -> holo.clearProjection(player);
                            case 6 -> openCatalogForm(player, holo);
                        }
                    },
                    null
            );
        }
        return openCatalogForm(player, holo);
    }

    private boolean openCatalogForm(Player player, MultiblockHologramManager holo) {
        List<PonderStep.PonderEntry> all = PonderCatalog.collectAll(support.getPlugin());
        List<String> buttons = new ArrayList<>(all.size() + 1);
        for (PonderStep.PonderEntry e : all) {
            String tag = e.builtinSlimefun() ? " [SF]" : " [SFU]";
            buttons.add(e.displayName() + tag);
        }
        buttons.add("關閉");

        return support.sendSimpleForm(
                player,
                "🧱 Ponder 多方塊教學",
                "點選任一多方塊，將在你面前 3 格投影逐格動畫：",
                buttons,
                idx -> {
                    if (idx == null || idx >= all.size()) return;
                    support.playClickSound(player);
                    holo.beginPonderInFront(player, all.get(idx));
                },
                null
        );
    }
}
