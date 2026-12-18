package com.kubryan.sfutilitybridge.bedrock;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.chop.TreeChopManager;
import com.kubryan.sfutilitybridge.discord.DiscordBridgeManager;
import com.kubryan.sfutilitybridge.discord.DiscordLinkManager;
import com.kubryan.sfutilitybridge.discord.DiscordLinkRepository;
import com.kubryan.sfutilitybridge.durability.DurabilityGuardManager;
import com.kubryan.sfutilitybridge.filter.TrashFilterManager;
import com.kubryan.sfutilitybridge.harvest.RightClickHarvestManager;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import com.kubryan.sfutilitybridge.gui.HomeMenu;
import com.kubryan.sfutilitybridge.gui.LandDetailMenu;
import com.kubryan.sfutilitybridge.gui.MainMenu;
import com.kubryan.sfutilitybridge.gui.QuestMenu;
import com.kubryan.sfutilitybridge.durability.HeadEquipGuardManager;
import com.kubryan.sfutilitybridge.land.*;
import io.github.thebusybiscuit.slimefun4.core.guide.SlimefunGuide;
import io.github.thebusybiscuit.slimefun4.core.guide.SlimefunGuideMode;
import com.kubryan.sfutilitybridge.gui.ResearchMenu;
import com.kubryan.sfutilitybridge.gui.ScoreboardSettingsMenu;
import com.kubryan.sfutilitybridge.hud.ScoreboardModule;
import com.kubryan.sfutilitybridge.gui.AutoSortMenu;
import com.kubryan.sfutilitybridge.sort.AutoSortManager;
import com.kubryan.sfutilitybridge.sort.SortCategory;
import com.kubryan.sfutilitybridge.gui.TeleportMenu;
import com.kubryan.sfutilitybridge.gui.TrashFilterMenu;
import com.kubryan.sfutilitybridge.gui.WarpMenu;
import com.kubryan.sfutilitybridge.gui.WaypointMenu;
import com.kubryan.sfutilitybridge.hud.JadeHudManager;
import com.kubryan.sfutilitybridge.hud.SidebarInfoManager;
import com.kubryan.sfutilitybridge.input.InputValidator;
import com.kubryan.sfutilitybridge.manager.LinkedInventoryManager;
import com.kubryan.sfutilitybridge.mining.VeinMinerManager;
import com.kubryan.sfutilitybridge.quest.QuestManager;
import com.kubryan.sfutilitybridge.research.ResearchSyncManager;
import com.kubryan.sfutilitybridge.resourcepack.ResourcePackManager;
import com.kubryan.sfutilitybridge.restock.AutoRestockManager;
import com.kubryan.sfutilitybridge.service.HomeService;
import com.kubryan.sfutilitybridge.service.RtpService;
import com.kubryan.sfutilitybridge.service.ServiceManager;
import com.kubryan.sfutilitybridge.service.ServiceResult;
import com.kubryan.sfutilitybridge.service.TeleportService;
import com.kubryan.sfutilitybridge.service.WarpService;
import com.kubryan.sfutilitybridge.slimefun.MultiblockBatchListener;
import com.kubryan.sfutilitybridge.system.AutoRestartManager;
import com.kubryan.sfutilitybridge.teleport.HomeTeleportAnimationManager;
import com.kubryan.sfutilitybridge.teleport.HomeTeleportAnimationSession;
import com.kubryan.sfutilitybridge.tpa.TpaRequestManager;
import com.kubryan.sfutilitybridge.tutorial.TutorialManager;
import com.kubryan.sfutilitybridge.tutorial.TutorialModels;
import com.kubryan.sfutilitybridge.tutorial.TutorialProgressManager;
import com.kubryan.sfutilitybridge.planner.MaterialKey;
import com.kubryan.sfutilitybridge.planner.MaterialPlannerManager;
import com.kubryan.sfutilitybridge.planner.PlannerModels;
import com.kubryan.sfutilitybridge.planner.RecipeCalculator;
import com.kubryan.sfutilitybridge.debugstick.DebugStickManager;
import com.kubryan.sfutilitybridge.debugstick.DebugStickProperty;
import com.kubryan.sfutilitybridge.backpack.BackpackQuickService;
import io.github.thebusybiscuit.slimefun4.api.items.SlimefunItem;
import com.kubryan.sfutilitybridge.waypoint.WaypointManager;
import com.kubryan.sfutilitybridge.xp.XpBankManager;
import org.bukkit.*;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.logging.Level;

/**
 * 新手教學原生表單（首頁、分類頁、章節內容頁）。
 */
final class BedrockTutorialForms {

    private final SFUtilityBridge plugin;
    private final BedrockFormSupport support;
    private final BedrockFormManager manager;

    BedrockTutorialForms(BedrockFormSupport support, BedrockFormManager manager) {
        this.plugin = support.getPlugin();
        this.support = support;
        this.manager = manager;
    }

    boolean openTutorialHomeForm(Player player) {
        TutorialManager tm = plugin.getTutorialManager();
        if (tm == null || !tm.isFeatureEnabled() || !support.isAvailableFor(player)) {
            return false;
        }
        TutorialProgressManager progress = tm.getProgressManager();
        int total = tm.getAllChapters().size();
        int read = tm.countReadChapters(player);

        List<String> buttons = new ArrayList<>();
        List<Runnable> actions = new ArrayList<>();

        String lastChId = progress.getLastChapterId(player);
        TutorialModels.TutorialChapter lastCh = tm.getChapter(lastChId);
        if (lastCh != null) {
            int lastIdx = lastCh.indexOfPage(progress.getLastPageId(player));
            buttons.add("§a§l[繼續] 上次進度：" + BedrockFormSupport.toBedrockSafeText(lastCh.title()) + "§r\n§8回到第 " + (lastIdx + 1) + " 頁");
            actions.add(() -> {
                support.playClickSound(player);
                openTutorialPageForm(player, lastCh, lastIdx);
            });
        }

        for (TutorialModels.TutorialCategory cat : TutorialModels.TutorialCategory.values()) {
            List<TutorialModels.TutorialChapter> catList = tm.getChaptersByCategory(cat);
            if (catList.isEmpty()) {
                continue;
            }
            int catRead = 0;
            for (TutorialModels.TutorialChapter ch : catList) {
                if (progress.isChapterRead(player, ch.id())) {
                    catRead++;
                }
            }
            buttons.add("§b§l[" + cat.displayName() + "] §7(" + catRead + "/" + catList.size() + " 已讀)§r\n§8" + cat.description());
            actions.add(() -> {
                support.playClickSound(player);
                openTutorialCategoryForm(player, cat);
            });
        }

        buttons.add("§7返回主選單");
        actions.add(() -> {
            support.playClickSound(player);
            manager.openMainForm(player);
        });

        String content = "§7免開瀏覽器，直接在遊戲內學習 Slimefun 與本服所有擴充玩法！\n"
                + "§7目前閱讀進度：§a§l" + read + " / " + total + " 章已讀";

        return support.sendSimpleForm(
                player,
                "§6§lSlimefun 新手教學總覽",
                content,
                buttons,
                idx -> {
                    if (idx >= 0 && idx < actions.size()) {
                        actions.get(idx).run();
                    }
                },
                () -> manager.openMainForm(player)
        );
    }

    boolean openTutorialCategoryForm(Player player, TutorialModels.TutorialCategory category) {
        TutorialManager tm = plugin.getTutorialManager();
        if (tm == null || !tm.isFeatureEnabled() || !support.isAvailableFor(player)) {
            return false;
        }
        TutorialProgressManager progress = tm.getProgressManager();
        List<TutorialModels.TutorialChapter> list = tm.getChaptersByCategory(category);

        List<String> buttons = new ArrayList<>();
        for (TutorialModels.TutorialChapter ch : list) {
            boolean read = progress.isChapterRead(player, ch.id());
            String tag = read ? "§a✔ " : "§e○ ";
            buttons.add(tag + "§f" + BedrockFormSupport.toBedrockSafeText(ch.title()) + "§r\n§8" + (read ? "已讀（點擊可重讀）" : "共 " + ch.pages().size() + " 頁"));
        }
        buttons.add("§7返回教學首頁");

        return support.sendSimpleForm(
                player,
                "§b§l" + category.displayName(),
                "§7" + category.description(),
                buttons,
                idx -> {
                    if (idx >= 0 && idx < list.size()) {
                        support.playClickSound(player);
                        openTutorialPageForm(player, list.get(idx), 0);
                    } else {
                        support.playClickSound(player);
                        openTutorialHomeForm(player);
                    }
                },
                () -> openTutorialHomeForm(player)
        );
    }

    boolean openTutorialPageForm(Player player, TutorialModels.TutorialChapter chapter, int pageIndex) {
        TutorialManager tm = plugin.getTutorialManager();
        if (tm == null || chapter == null || chapter.pages().isEmpty() || !support.isAvailableFor(player)) {
            return false;
        }
        TutorialProgressManager progress = tm.getProgressManager();
        int safeIdx = Math.max(0, Math.min(pageIndex, chapter.pages().size() - 1));
        TutorialModels.TutorialPage page = chapter.pages().get(safeIdx);
        progress.saveLastProgress(player, chapter.id(), page.id());

        boolean read = progress.isChapterRead(player, chapter.id());
        boolean isLast = (safeIdx == chapter.pages().size() - 1);

        StringBuilder content = new StringBuilder();
        content.append("§e第 ").append(safeIdx + 1).append(" / ").append(chapter.pages().size()).append(" 頁  ")
                .append(read ? "§a[已讀]" : "§7[閱讀中]").append("\n\n");
        if (!page.goal().isEmpty()) {
            content.append("§6§l■ 本頁目標\n§f").append(page.goal()).append("\n\n");
        }
        content.append("§b§l■ 教學說明\n§f").append(page.body()).append("\n\n");
        if (!page.commonMistakes().isEmpty()) {
            content.append("§c§l■ 常見錯誤\n§7").append(page.commonMistakes()).append("\n\n");
        }
        if (!page.nextStep().isEmpty()) {
            content.append("§a§l■ 下一步\n§7").append(page.nextStep());
        }

        List<String> buttons = new ArrayList<>();
        List<Runnable> actions = new ArrayList<>();

        if (safeIdx > 0) {
            int prevIdx = safeIdx - 1;
            buttons.add("§e◀ 上一頁");
            actions.add(() -> {
                support.playClickSound(player);
                openTutorialPageForm(player, chapter, prevIdx);
            });
        }
        if (!isLast) {
            int nextIdx = safeIdx + 1;
            buttons.add("§a§l下一頁 ▶");
            actions.add(() -> {
                support.playClickSound(player);
                openTutorialPageForm(player, chapter, nextIdx);
            });
        } else {
            TutorialModels.TutorialChapter nextChapter = tm.getNextChapter(chapter.id());
            if (nextChapter != null) {
                buttons.add("§a§l✔ 完成本章並前往下一章 ▶");
                actions.add(() -> {
                    progress.markChapterRead(player, chapter.id());
                    support.playSuccessSound(player);
                    openTutorialPageForm(player, nextChapter, 0);
                });
            } else {
                buttons.add("§a§l✔ 標記本章已讀");
                actions.add(() -> {
                    progress.markChapterRead(player, chapter.id());
                    support.playSuccessSound(player);
                    openTutorialCategoryForm(player, chapter.category());
                });
            }
        }

        buttons.add("§b返回章節目錄");
        actions.add(() -> {
            support.playClickSound(player);
            openTutorialCategoryForm(player, chapter.category());
        });

        buttons.add("§7返回教學首頁");
        actions.add(() -> {
            support.playClickSound(player);
            openTutorialHomeForm(player);
        });

        return support.sendSimpleForm(
                player,
                "§6§l" + BedrockFormSupport.toBedrockSafeText(page.title()),
                content.toString(),
                buttons,
                idx -> {
                    if (idx >= 0 && idx < actions.size()) {
                        actions.get(idx).run();
                    }
                },
                () -> openTutorialCategoryForm(player, chapter.category())
        );
    }
}