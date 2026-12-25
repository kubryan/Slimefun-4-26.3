package com.kubryan.sfutilitybridge.bedrock;

import com.kubryan.sfutilitybridge.gourmet.GourmetCodexConfig;
import com.kubryan.sfutilitybridge.gourmet.GourmetCodexManager;
import com.kubryan.sfutilitybridge.gourmet.GourmetCodexRepository;
import com.kubryan.sfutilitybridge.gourmet.GourmetEntry;
import com.kubryan.sfutilitybridge.gourmet.GourmetSource;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 基岩版（Geyser / Floodgate）跨插件美食料理圖鑑與純外觀稱號原生表單。
 */
final class BedrockGourmetCodexForms {

    private static final int FORM_PAGE_SIZE = 20;

    private final BedrockFormSupport support;

    BedrockGourmetCodexForms(BedrockFormSupport support) {
        this.support = support;
    }

    boolean openGourmetCodexForm(Player player) {
        GourmetCodexManager mgr = support.getPlugin().getGourmetCodexManager();
        if (mgr == null || !mgr.isEnabled() || !support.isAvailableFor(player)) {
            return false;
        }
        int unlocked = mgr.getUnlockedCount(player.getUniqueId());
        int total = mgr.getTotalCount();
        double pct = total > 0 ? (unlocked * 100.0 / total) : 0.0;

        List<GourmetSource> sources = mgr.getAvailableSources();
        List<String> buttons = new ArrayList<>();
        List<Runnable> actions = new ArrayList<>();

        Map<String, GourmetCodexRepository.DishRecord> mine = mgr.getRepository().getPlayerEntries(player.getUniqueId());
        for (GourmetSource src : sources) {
            List<GourmetEntry> list = mgr.getEntriesForSource(src);
            int u = 0;
            for (GourmetEntry e : list) {
                if (mine.containsKey(e.entryKey())) u++;
            }
            buttons.add("§e" + src.displayName() + " §7(" + u + "/" + list.size() + ")");
            actions.add(() -> openSourcePage(player, mgr, src, 0));
        }

        GourmetCodexConfig.MilestoneTitle equipped = mgr.getEquippedTitle(player.getUniqueId());
        buttons.add("§d✦ 美食稱號 §7(" + (equipped != null ? equipped.title() : "未配戴") + ")");
        actions.add(() -> openTitleForm(player, mgr));

        String content = "已品嚐：" + unlocked + " / " + total + "（"
                + String.format(Locale.ROOT, "%.1f%%", pct) + "）\n※ 僅收錄跨插件與 Slimefun 料理，不含原版食物。";
        return support.sendSimpleForm(
                player,
                "🍽 美食料理圖鑑",
                content,
                buttons,
                idx -> {
                    if (idx != null && idx >= 0 && idx < actions.size()) {
                        support.playClickSound(player);
                        actions.get(idx).run();
                    }
                },
                null
        );
    }

    private void openSourcePage(Player player, GourmetCodexManager mgr, GourmetSource source, int page) {
        List<GourmetEntry> all = mgr.getEntriesForSource(source);
        Map<String, GourmetCodexRepository.DishRecord> mine = mgr.getRepository().getPlayerEntries(player.getUniqueId());
        int maxPage = Math.max(0, (all.size() - 1) / FORM_PAGE_SIZE);
        int safePage = Math.clamp(page, 0, maxPage);
        int start = safePage * FORM_PAGE_SIZE;
        int end = Math.min(all.size(), start + FORM_PAGE_SIZE);

        StringBuilder sb = new StringBuilder();
        for (int i = start; i < end; i++) {
            GourmetEntry e = all.get(i);
            GourmetCodexRepository.DishRecord rec = mine.get(e.entryKey());
            if (rec != null) {
                sb.append("§a✓ ").append(e.displayName()).append(" §7(×").append(rec.eatCount()).append(")§r\n");
            } else {
                sb.append("§8？ ").append(e.displayName()).append("§r\n");
            }
        }
        if (all.isEmpty()) {
            sb.append("§7此分類目前沒有料理條目。");
        }

        List<String> buttons = new ArrayList<>();
        List<Runnable> actions = new ArrayList<>();
        if (safePage > 0) {
            buttons.add("◀ 上一頁");
            actions.add(() -> openSourcePage(player, mgr, source, safePage - 1));
        }
        if (safePage < maxPage) {
            buttons.add("下一頁 ▶");
            actions.add(() -> openSourcePage(player, mgr, source, safePage + 1));
        }
        buttons.add("返回分類清單");
        actions.add(() -> openGourmetCodexForm(player));

        support.sendSimpleForm(
                player,
                source.displayName() + " (" + (safePage + 1) + "/" + (maxPage + 1) + ")",
                sb.toString(),
                buttons,
                idx -> {
                    if (idx != null && idx >= 0 && idx < actions.size()) {
                        support.playClickSound(player);
                        actions.get(idx).run();
                    }
                },
                null
        );
    }

    private void openTitleForm(Player player, GourmetCodexManager mgr) {
        Set<String> unlocked = mgr.getRepository().getUnlockedTitles(player.getUniqueId());
        String equipped = mgr.getRepository().getEquippedTitleId(player.getUniqueId());

        List<String> buttons = new ArrayList<>();
        List<Runnable> actions = new ArrayList<>();
        for (GourmetCodexConfig.MilestoneTitle m : mgr.config().milestones()) {
            boolean has = unlocked.contains(m.id());
            boolean active = has && m.id().equalsIgnoreCase(equipped);
            if (active) {
                buttons.add("§a✔ [" + m.title() + "]（點擊卸下）");
                actions.add(() -> {
                    mgr.equipTitle(player, null);
                    openTitleForm(player, mgr);
                });
            } else if (has) {
                buttons.add("§e[" + m.title() + "]（點擊配戴）");
                actions.add(() -> {
                    mgr.equipTitle(player, m.id());
                    openTitleForm(player, mgr);
                });
            } else {
                buttons.add("§8🔒 [" + m.title() + "]（需 " + m.percent() + "%）");
                actions.add(() -> openTitleForm(player, mgr));
            }
        }
        buttons.add("返回圖鑑首頁");
        actions.add(() -> openGourmetCodexForm(player));

        support.sendSimpleForm(
                player,
                "✦ 美食里程碑稱號",
                "純外觀稱號，無任何數值或戰鬥加成；已解鎖稱號不會因移除外掛而消失。",
                buttons,
                idx -> {
                    if (idx != null && idx >= 0 && idx < actions.size()) {
                        support.playClickSound(player);
                        actions.get(idx).run();
                    }
                },
                null
        );
    }
}
