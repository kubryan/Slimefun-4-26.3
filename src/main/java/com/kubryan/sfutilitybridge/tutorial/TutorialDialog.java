package com.kubryan.sfutilitybridge.tutorial;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.gui.MainMenu;
import io.papermc.paper.dialog.Dialog;
import io.papermc.paper.registry.data.dialog.ActionButton;
import io.papermc.paper.registry.data.dialog.DialogBase;
import io.papermc.paper.registry.data.dialog.action.DialogAction;
import io.papermc.paper.registry.data.dialog.body.DialogBody;
import io.papermc.paper.registry.data.dialog.type.DialogType;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickCallback;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.logging.Level;

/**
 * Java 版原生 Paper Dialog 教學渲染器。
 * 支援首頁、分類目錄、逐頁閱讀（含 Slimefun 相關物品圖示與 Tooltip）、繼續上次進度與已讀標記；
 * 若因客戶端版本不支援 Dialog 而發生例外，自動降級輸出文字摘要不讓玩家無反應。
 */
@SuppressWarnings("UnstableApiUsage")
public final class TutorialDialog {

    private static final int BODY_WIDTH = 360;
    private static final ClickCallback.Options CALLBACK_OPTIONS = ClickCallback.Options.builder()
            .uses(1)
            .lifetime(Duration.ofMinutes(15))
            .build();

    private final SFUtilityBridge plugin;
    private final TutorialManager manager;
    private final TutorialProgressManager progress;

    public TutorialDialog(SFUtilityBridge plugin, TutorialManager manager, TutorialProgressManager progress) {
        this.plugin = plugin;
        this.manager = manager;
        this.progress = progress;
    }

    public void openHome(Player player) {
        if (player == null || !player.isOnline()) {
            return;
        }
        int totalChapters = manager.getAllChapters().size();
        int readChapters = manager.countReadChapters(player);

        List<DialogBody> bodies = new ArrayList<>();
        bodies.add(DialogBody.plainMessage(
                Component.text("歡迎使用遊戲內 Slimefun 繁體中文新手教學！\n", NamedTextColor.AQUA, TextDecoration.BOLD)
                        .append(Component.text("無需打開瀏覽器，即可循序漸進掌握 Slimefun 本體與本服所有擴充玩法。\n", NamedTextColor.GRAY))
                        .append(Component.text("閱讀進度：", NamedTextColor.WHITE))
                        .append(Component.text(readChapters + " / " + totalChapters + " 章已讀", NamedTextColor.GREEN, TextDecoration.BOLD)),
                BODY_WIDTH
        ));

        List<ActionButton> actions = new ArrayList<>();

        // 繼續上次進度
        String lastChId = progress.getLastChapterId(player);
        TutorialModels.TutorialChapter lastCh = manager.getChapter(lastChId);
        if (lastCh != null) {
            int lastIdx = lastCh.indexOfPage(progress.getLastPageId(player));
            actions.add(actionButton(
                    Component.text("▶ 繼續上次進度：" + lastCh.title(), NamedTextColor.GREEN, TextDecoration.BOLD),
                    Component.text("回到上次閱讀的第 " + (lastIdx + 1) + " 頁", NamedTextColor.GRAY),
                    260,
                    p -> openPage(p, lastCh, lastIdx)
            ));
        }

        for (TutorialModels.TutorialCategory cat : TutorialModels.TutorialCategory.values()) {
            List<TutorialModels.TutorialChapter> catChapters = manager.getChaptersByCategory(cat);
            if (catChapters.isEmpty()) {
                continue;
            }
            int catRead = 0;
            for (TutorialModels.TutorialChapter ch : catChapters) {
                if (progress.isChapterRead(player, ch.id())) {
                    catRead++;
                }
            }
            NamedTextColor color = switch (cat) {
                case MAINLINE -> NamedTextColor.GOLD;
                case ADDON -> NamedTextColor.AQUA;
                case APPENDIX -> NamedTextColor.LIGHT_PURPLE;
            };
            actions.add(actionButton(
                    Component.text(cat.displayName() + "（" + catRead + "/" + catChapters.size() + " 已讀）", color, TextDecoration.BOLD),
                    Component.text(cat.description(), NamedTextColor.GRAY),
                    260,
                    p -> openCategoryDirectory(p, cat)
            ));
        }

        actions.add(actionButton(
                Component.text("↩ 返回 SFU 主選單", NamedTextColor.YELLOW),
                Component.text("回到 SFUtilityBridge 實用橋接終端", NamedTextColor.GRAY),
                260,
                p -> new MainMenu(plugin, p).open()
        ));

        ActionButton closeBtn = ActionButton.builder(Component.text("關閉", NamedTextColor.RED))
                .width(120)
                .build();

        showDialogSafely(
                player,
                Component.text("📖 Slimefun 新手教學總覽", NamedTextColor.GOLD, TextDecoration.BOLD),
                bodies,
                actions,
                closeBtn,
                1,
                "§b[新手教學] §f共 " + totalChapters + " 章（已讀 " + readChapters + " 章）。請確認客戶端支援 Paper Dialog。"
        );
    }

    public void openCategoryDirectory(Player player, TutorialModels.TutorialCategory category) {
        if (player == null || !player.isOnline()) {
            return;
        }
        List<TutorialModels.TutorialChapter> list = manager.getChaptersByCategory(category);
        List<DialogBody> bodies = List.of(
                DialogBody.plainMessage(
                        Component.text(category.description() + "\n", NamedTextColor.GRAY)
                                .append(Component.text("點擊下方章節開始閱讀（已讀章節仍可隨時重讀）：", NamedTextColor.WHITE)),
                        BODY_WIDTH
                )
        );

        List<ActionButton> actions = new ArrayList<>();
        for (TutorialModels.TutorialChapter ch : list) {
            boolean read = progress.isChapterRead(player, ch.id());
            Component label = Component.text(read ? "✔ " : "○ ", read ? NamedTextColor.GREEN : NamedTextColor.YELLOW)
                    .append(Component.text(ch.title(), read ? NamedTextColor.GRAY : NamedTextColor.WHITE));
            Component tip = Component.text(read ? "已讀（點擊重新閱讀）" : "未讀（共 " + ch.pages().size() + " 頁）", NamedTextColor.GRAY);
            actions.add(actionButton(label, tip, 280, p -> openPage(p, ch, 0)));
        }

        actions.add(actionButton(
                Component.text("↩ 返回教學首頁", NamedTextColor.YELLOW),
                Component.text("回到分類總覽", NamedTextColor.GRAY),
                280,
                this::openHome
        ));

        ActionButton closeBtn = ActionButton.builder(Component.text("關閉", NamedTextColor.RED))
                .width(120)
                .build();

        showDialogSafely(
                player,
                Component.text("📚 " + category.displayName(), NamedTextColor.AQUA, TextDecoration.BOLD),
                bodies,
                actions,
                closeBtn,
                1,
                "§b[新手教學] §f" + category.displayName() + " 共 " + list.size() + " 章。"
        );
    }

    public void openPage(Player player, TutorialModels.TutorialChapter chapter, int pageIndex) {
        if (player == null || !player.isOnline() || chapter == null || chapter.pages().isEmpty()) {
            return;
        }
        int safeIdx = Math.max(0, Math.min(pageIndex, chapter.pages().size() - 1));
        TutorialModels.TutorialPage page = chapter.pages().get(safeIdx);
        progress.saveLastProgress(player, chapter.id(), page.id());

        boolean chapterRead = progress.isChapterRead(player, chapter.id());
        boolean isLastPage = (safeIdx == chapter.pages().size() - 1);

        List<DialogBody> bodies = new ArrayList<>();

        // 頁次與狀態標頭
        Component metaLine = Component.text("第 " + (safeIdx + 1) + " / " + chapter.pages().size() + " 頁  ", NamedTextColor.YELLOW)
                .append(Component.text(chapterRead ? "[✔ 本章已讀]" : "[閱讀中]",
                        chapterRead ? NamedTextColor.GREEN : NamedTextColor.GRAY));
        bodies.add(DialogBody.plainMessage(metaLine, BODY_WIDTH));

        // 本頁目標
        if (!page.goal().isEmpty()) {
            bodies.add(DialogBody.plainMessage(
                    Component.text("🎯 本頁目標：", NamedTextColor.GOLD, TextDecoration.BOLD)
                            .append(Component.text(page.goal(), NamedTextColor.WHITE)),
                    BODY_WIDTH
            ));
        }

        // 內文
        bodies.add(DialogBody.plainMessage(
                Component.text(page.body(), NamedTextColor.WHITE),
                BODY_WIDTH
        ));

        // 相關 Slimefun 物品圖示（最多顯示 3 個，滑鼠懸停可看真實 Tooltip）
        List<ItemStack> relatedStacks = manager.resolveRelatedItemStacks(page);
        int shownItems = Math.min(relatedStacks.size(), 3);
        for (int i = 0; i < shownItems; i++) {
            ItemStack stack = relatedStacks.get(i);
            Component itemLabel = resolveItemDisplayName(stack);
            bodies.add(DialogBody.item(stack)
                    .description(DialogBody.plainMessage(
                            Component.text("相關物品：", NamedTextColor.GRAY).append(itemLabel),
                            260
                    ))
                    .showDecorations(true)
                    .showTooltip(true)
                    .build());
        }

        // 常見錯誤
        if (!page.commonMistakes().isEmpty()) {
            bodies.add(DialogBody.plainMessage(
                    Component.text("⚠ 常見錯誤：", NamedTextColor.RED, TextDecoration.BOLD)
                            .append(Component.text(page.commonMistakes(), NamedTextColor.GRAY)),
                    BODY_WIDTH
            ));
        }

        // 下一步
        if (!page.nextStep().isEmpty()) {
            bodies.add(DialogBody.plainMessage(
                    Component.text("➡ 下一步：", NamedTextColor.GREEN, TextDecoration.BOLD)
                            .append(Component.text(page.nextStep(), NamedTextColor.GRAY)),
                    BODY_WIDTH
            ));
        }

        List<ActionButton> actions = new ArrayList<>();
        if (safeIdx > 0) {
            int prevIdx = safeIdx - 1;
            actions.add(actionButton(
                    Component.text("◀ 上一頁", NamedTextColor.YELLOW),
                    Component.text("回到第 " + (prevIdx + 1) + " 頁", NamedTextColor.GRAY),
                    130,
                    p -> openPage(p, chapter, prevIdx)
            ));
        }

        if (!isLastPage) {
            int nextIdx = safeIdx + 1;
            actions.add(actionButton(
                    Component.text("下一頁 ▶", NamedTextColor.GREEN, TextDecoration.BOLD),
                    Component.text("前往第 " + (nextIdx + 1) + " 頁", NamedTextColor.GRAY),
                    130,
                    p -> openPage(p, chapter, nextIdx)
            ));
        } else {
            TutorialModels.TutorialChapter nextChapter = manager.getNextChapter(chapter.id());
            if (nextChapter != null) {
                actions.add(actionButton(
                        Component.text("✔ 完成並前往下一章 ▶", NamedTextColor.GREEN, TextDecoration.BOLD),
                        Component.text("標記本章已讀並閱讀：" + nextChapter.title(), NamedTextColor.GRAY),
                        180,
                        p -> {
                            progress.markChapterRead(p, chapter.id());
                            p.playSound(p.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.7f, 1.3f);
                            openPage(p, nextChapter, 0);
                        }
                ));
            } else {
                actions.add(actionButton(
                        Component.text("✔ 標記本章已讀", NamedTextColor.GREEN, TextDecoration.BOLD),
                        Component.text("完成本章閱讀並返回目錄", NamedTextColor.GRAY),
                        160,
                        p -> {
                            progress.markChapterRead(p, chapter.id());
                            p.playSound(p.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.7f, 1.3f);
                            openCategoryDirectory(p, chapter.category());
                        }
                ));
            }
        }

        actions.add(actionButton(
                Component.text("📚 章節目錄", NamedTextColor.AQUA),
                Component.text("回到 " + chapter.category().displayName(), NamedTextColor.GRAY),
                130,
                p -> openCategoryDirectory(p, chapter.category())
        ));

        ActionButton closeBtn = ActionButton.builder(Component.text("關閉", NamedTextColor.RED))
                .width(120)
                .build();

        showDialogSafely(
                player,
                Component.text(chapter.title() + " — " + page.title(), NamedTextColor.GOLD, TextDecoration.BOLD),
                bodies,
                actions,
                closeBtn,
                2,
                "§6[" + chapter.title() + "] §f" + page.title() + "\n§7" + page.body()
        );
    }

    private ActionButton actionButton(
            Component label,
            Component tooltip,
            int width,
            java.util.function.Consumer<Player> onClick
    ) {
        return ActionButton.builder(label)
                .tooltip(tooltip)
                .width(width)
                .action(DialogAction.customClick((view, audience) -> {
                    if (audience instanceof Player p) {
                        Bukkit.getScheduler().runTask(plugin, () -> {
                            if (p.isOnline()) {
                                onClick.accept(p);
                            }
                        });
                    }
                }, CALLBACK_OPTIONS))
                .build();
    }

    private void showDialogSafely(
            Player player,
            Component title,
            List<DialogBody> bodies,
            List<ActionButton> actions,
            ActionButton exitAction,
            int columns,
            String fallbackChatText
    ) {
        try {
            Dialog dialog = Dialog.create(factory -> factory.empty()
                    .base(DialogBase.builder(title)
                            .canCloseWithEscape(true)
                            .pause(false)
                            .afterAction(DialogBase.DialogAfterAction.CLOSE)
                            .body(bodies)
                            .build())
                    .type(DialogType.multiAction(actions, exitAction, columns))
            );
            player.showDialog(dialog);
        } catch (Throwable ex) {
            plugin.getLogger().log(Level.WARNING, "顯示 Paper Dialog 新手教學失敗，已自動降級為聊天室訊息", ex);
            player.sendMessage(fallbackChatText);
        }
    }

    private static Component resolveItemDisplayName(ItemStack stack) {
        ItemMeta meta = stack.getItemMeta();
        if (meta != null && meta.hasDisplayName() && meta.displayName() != null) {
            return meta.displayName();
        }
        return Component.text(stack.getType().name(), NamedTextColor.AQUA);
    }
}
