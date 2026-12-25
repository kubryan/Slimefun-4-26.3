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
                            case 6 -> openCatalogForm(player, holo, 0);
                        }
                    },
                    null
            );
        }
        return openCatalogForm(player, holo, 0);
    }

    private boolean openCatalogForm(Player player, MultiblockHologramManager holo, int page) {
        List<PonderStep.PonderEntry> all = PonderCatalog.collectAll(support.getPlugin());
        int perPage = 15;
        int totalPages = Math.max(1, (all.size() + perPage - 1) / perPage);
        int safePage = Math.clamp(page, 0, totalPages - 1);
        int start = safePage * perPage;
        int end = Math.min(all.size(), start + perPage);

        List<String> buttons = new ArrayList<>();
        List<Runnable> actions = new ArrayList<>();
        for (int i = start; i < end; i++) {
            PonderStep.PonderEntry e = all.get(i);
            buttons.add(e.displayName() + " §8" + e.bedrockBadge());
            actions.add(() -> holo.beginPonderInFront(player, e));
        }
        if (safePage > 0) {
            buttons.add("§e◀ 上一頁 (" + safePage + "/" + totalPages + ")");
            actions.add(() -> openCatalogForm(player, holo, safePage - 1));
        }
        if (safePage + 1 < totalPages) {
            buttons.add("§e下一頁 ▶ (" + (safePage + 2) + "/" + totalPages + ")");
            actions.add(() -> openCatalogForm(player, holo, safePage + 1));
        }
        buttons.add("§7關閉");

        return support.sendSimpleForm(
                player,
                "🧱 Ponder 多方塊教學 (" + (safePage + 1) + "/" + totalPages + ")",
                "共收錄 " + all.size() + " 座多方塊（含核心與擴充），點選即可在面前 3 格投影逐格動畫：",
                buttons,
                idx -> {
                    if (idx == null || idx < 0 || idx >= actions.size()) return;
                    support.playClickSound(player);
                    actions.get(idx).run();
                },
                null
        );
    }
}
