package com.kubryan.sfutilitybridge.bedrock;

import com.kubryan.sfutilitybridge.fishing.FishBiomePool;
import com.kubryan.sfutilitybridge.fishing.FishSpecies;
import com.kubryan.sfutilitybridge.fishing.FishingCodexRepository;
import com.kubryan.sfutilitybridge.fishing.FishingManager;
import com.kubryan.sfutilitybridge.fishing.FishingTitleManager;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 基岩版（Geyser / Floodgate）生態釣魚圖鑑、排行榜與稱號原生表單。
 */
final class BedrockFishingForms {

    private final BedrockFormSupport support;

    BedrockFishingForms(BedrockFormSupport support) {
        this.support = support;
    }

    boolean openFishingCodexForm(Player player) {
        FishingManager mgr = support.getPlugin().getFishingManager();
        if (mgr == null || !support.isAvailableFor(player)) {
            return false;
        }
        int unlocked = mgr.getRepository().getUniqueUnlockedCount(player.getUniqueId());
        int total = FishSpecies.getActiveSpecies().size();

        List<String> buttons = new ArrayList<>();
        FishBiomePool[] pools = {
                FishBiomePool.OCEAN, FishBiomePool.RIVER, FishBiomePool.SWAMP,
                FishBiomePool.SNOW, FishBiomePool.CAVE, FishBiomePool.END
        };
        for (FishBiomePool pool : pools) {
            buttons.add("查看魚池：" + pool.getDisplayName());
        }
        buttons.add("🏆 傳說釣手排行榜");
        buttons.add("✦ 切換釣魚稱號");

        return support.sendSimpleForm(
                player,
                "🐟 生態釣魚圖鑑 (" + unlocked + "/" + total + ")",
                "請選擇要查看的魚池或排行榜：",
                buttons,
                idx -> {
                    if (idx == null || idx < 0) return;
                    if (idx < pools.length) {
                        openPoolDetailForm(player, mgr, pools[idx]);
                    } else if (idx == pools.length) {
                        openLeaderboardForm(player, mgr);
                    } else if (idx == pools.length + 1) {
                        openTitleForm(player, mgr);
                    }
                },
                null
        );
    }

    private void openPoolDetailForm(Player player, FishingManager mgr, FishBiomePool pool) {
        Map<FishSpecies, FishingCodexRepository.CodexEntry> codex = mgr.getRepository().getPlayerCodex(player.getUniqueId());
        StringBuilder sb = new StringBuilder();
        for (FishSpecies sp : FishSpecies.getActiveSpecies()) {
            if (sp.getPool() != pool) continue;
            FishingCodexRepository.CodexEntry e = codex.get(sp);
            if (e != null) {
                sb.append("✔ ").append(sp.getDisplayName())
                        .append(" [").append(sp.getRarity().getDisplayName()).append("] - 最大 ")
                        .append(String.format(Locale.ROOT, "%.1fcm", e.maxSizeCm()))
                        .append(" (").append(e.catchCount()).append("條)\n");
            } else {
                sb.append("✖ ？？？ [").append(sp.getRarity().getDisplayName()).append("] - ")
                        .append(sp.getCondition().getHint()).append("\n");
            }
        }
        support.sendSimpleForm(
                player,
                "魚池：" + pool.getDisplayName(),
                sb.toString(),
                List.of("← 返回圖鑑"),
                idx -> openFishingCodexForm(player),
                null
        );
    }

    private void openLeaderboardForm(Player player, FishingManager mgr) {
        var top = mgr.getRepository().getTopLegendaryCatchers(10);
        StringBuilder sb = new StringBuilder("全服傳說魚累計釣獲前十名：\n\n");
        if (top.isEmpty()) {
            sb.append("目前尚無任何傳說魚紀錄。");
        } else {
            for (int i = 0; i < top.size(); i++) {
                var e = top.get(i);
                sb.append("#").append(i + 1).append(" ").append(e.getKey())
                        .append(" — ").append(e.getValue()).append(" 條\n");
            }
        }
        support.sendSimpleForm(
                player,
                "🏆 傳說釣手排行榜",
                sb.toString(),
                List.of("← 返回圖鑑"),
                idx -> openFishingCodexForm(player),
                null
        );
    }

    private void openTitleForm(Player player, FishingManager mgr) {
        var unlocked = mgr.getTitleManager().getUnlockedTitles(player.getUniqueId());
        List<String> buttons = new ArrayList<>();
        for (FishingTitleManager.FishingTitle t : unlocked) {
            buttons.add("套用稱號：" + t.getDisplayName());
        }
        buttons.add("隱藏釣魚稱號");
        buttons.add("← 返回圖鑑");

        support.sendSimpleForm(
                player,
                "✦ 釣魚稱號管理",
                "已解鎖 " + unlocked.size() + " 個稱號（不覆蓋原權限組前綴）：",
                buttons,
                idx -> {
                    if (idx == null || idx < 0) return;
                    if (idx < unlocked.size()) {
                        var chosen = unlocked.get(idx);
                        mgr.getTitleManager().selectAndApplyTitle(player, chosen);
                        player.sendMessage(BaseMenu.colorizeItemText("&a[釣魚稱號] 已套用：" + chosen.getPrefix()));
                    } else if (idx == unlocked.size()) {
                        mgr.getTitleManager().selectAndApplyTitle(player, null);
                        player.sendMessage(BaseMenu.colorizeItemText("&7[釣魚稱號] 已隱藏釣魚稱號。"));
                    } else {
                        openFishingCodexForm(player);
                    }
                },
                null
        );
    }
}
