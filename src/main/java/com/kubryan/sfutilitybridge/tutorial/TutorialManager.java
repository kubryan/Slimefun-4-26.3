package com.kubryan.sfutilitybridge.tutorial;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.bedrock.BedrockFormManager;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import io.github.thebusybiscuit.slimefun4.api.items.SlimefunItem;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.ItemStack;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.logging.Level;

/**
 * 遊戲內 Slimefun 新手教學管理器：
 * - 載入並驗證 content/tutorial.yml
 * - 統一提供章節、頁面與相關 Slimefun 物品解析
 * - 依玩家平台自動分派至 Java Paper Dialog 或基岩版原生表單
 * - 處理玩家首次進服時的溫和教學提示（不強制彈窗干擾）
 */
public class TutorialManager implements Listener {

    public static final String RESOURCE_PATH = "content/tutorial.yml";

    private final SFUtilityBridge plugin;
    private final TutorialProgressManager progressManager;
    private final TutorialDialog dialogRenderer;
    private final File tutorialFile;

    private boolean featureEnabled = true;
    private boolean firstJoinPromptEnabled = true;
    private long firstJoinPromptDelayTicks = 80L;

    private List<TutorialModels.TutorialChapter> chapters = List.of();
    private Map<String, TutorialModels.TutorialChapter> chapterById = Map.of();

    public TutorialManager(SFUtilityBridge plugin) {
        this.plugin = plugin;
        this.progressManager = new TutorialProgressManager(plugin);
        this.dialogRenderer = new TutorialDialog(plugin, this, progressManager);
        this.tutorialFile = new File(plugin.getDataFolder(), RESOURCE_PATH);
        reload();
    }

    public void reload() {
        ensureTutorialFileExists();
        try {
            YamlConfiguration yaml = YamlConfiguration.loadConfiguration(tutorialFile);
            boolean enabled = yaml.getBoolean("settings.enabled", true);
            boolean promptEnabled = yaml.getBoolean("settings.first-join-prompt-enabled", true);
            long promptDelay = Math.max(20L, yaml.getLong("settings.first-join-prompt-delay-ticks", 80L));

            List<Map<?, ?>> rawChapters = yaml.getMapList("chapters");
            List<TutorialModels.TutorialChapter> loaded = new ArrayList<>();
            Map<String, TutorialModels.TutorialChapter> byId = new LinkedHashMap<>();
            Set<String> seenChapterIds = new HashSet<>();

            for (Map<?, ?> rawChapter : rawChapters) {
                String chId = str(rawChapter.get("id"), "").trim();
                String chTitle = str(rawChapter.get("title"), "").trim();
                if (chId.isEmpty() || chTitle.isEmpty()) {
                    plugin.getLogger().warning("[Tutorial] 略過缺少 id 或 title 的章節設定。");
                    continue;
                }
                if (!seenChapterIds.add(chId)) {
                    plugin.getLogger().warning("[Tutorial] 偵測到重複的章節 ID：" + chId + "，已略過重複項。");
                    continue;
                }

                TutorialModels.TutorialCategory category = TutorialModels.TutorialCategory.fromKey(str(rawChapter.get("category"), "mainline"));
                int order = intVal(rawChapter.get("order"), loaded.size() + 1);
                Material icon = resolveMaterial(str(rawChapter.get("icon"), "BOOK"), Material.BOOK);

                List<TutorialModels.TutorialPage> pages = new ArrayList<>();
                Set<String> seenPageIds = new HashSet<>();
                Object pagesObj = rawChapter.get("pages");
                if (pagesObj instanceof List<?> rawPages) {
                    for (Object po : rawPages) {
                        if (!(po instanceof Map<?, ?> rawPage)) {
                            continue;
                        }
                        String pId = str(rawPage.get("id"), "").trim();
                        String pTitle = str(rawPage.get("title"), "").trim();
                        String pBody = str(rawPage.get("body"), "").trim();
                        if (pId.isEmpty() || pTitle.isEmpty() || pBody.isEmpty()) {
                            plugin.getLogger().warning("[Tutorial] 章節 " + chId + " 存在缺少 id/title/body 的頁面，已略過。");
                            continue;
                        }
                        if (!seenPageIds.add(pId)) {
                            plugin.getLogger().warning("[Tutorial] 章節 " + chId + " 存在重複頁面 ID：" + pId + "，已略過。");
                            continue;
                        }
                        String goal = str(rawPage.get("goal"), "").trim();
                        String mistakes = str(rawPage.get("common-mistakes"), "").trim();
                        String nextStep = str(rawPage.get("next-step"), "").trim();
                        String source = str(rawPage.get("source"), "").trim();
                        String lastChecked = str(rawPage.get("last-checked"), "").trim();

                        List<String> related = new ArrayList<>();
                        Object relObj = rawPage.get("related-items");
                        if (relObj instanceof List<?> relList) {
                            for (Object r : relList) {
                                if (r != null && !r.toString().isBlank()) {
                                    related.add(r.toString().trim());
                                }
                            }
                        }

                        pages.add(new TutorialModels.TutorialPage(
                                pId, pTitle, goal, pBody, mistakes, nextStep,
                                Collections.unmodifiableList(related), source, lastChecked
                        ));
                    }
                }

                if (pages.isEmpty()) {
                    plugin.getLogger().warning("[Tutorial] 章節 " + chId + " 沒有任何有效頁面，已略過。");
                    continue;
                }

                TutorialModels.TutorialChapter chapter = new TutorialModels.TutorialChapter(
                        chId, category, order, chTitle, icon, Collections.unmodifiableList(pages)
                );
                loaded.add(chapter);
                byId.put(chId, chapter);
            }

            loaded.sort(Comparator.comparingInt(TutorialModels.TutorialChapter::order)
                    .thenComparing(TutorialModels.TutorialChapter::id));

            this.featureEnabled = enabled;
            this.firstJoinPromptEnabled = promptEnabled;
            this.firstJoinPromptDelayTicks = promptDelay;
            if (!loaded.isEmpty()) {
                this.chapters = Collections.unmodifiableList(loaded);
                this.chapterById = Collections.unmodifiableMap(byId);
                plugin.getLogger().info("[Tutorial] 已載入 " + loaded.size() + " 個 Slimefun 新手教學章節。");
            } else {
                plugin.getLogger().warning("[Tutorial] content/tutorial.yml 沒有任何有效章節，保留上一份可用內容。");
            }
        } catch (Throwable ex) {
            plugin.getLogger().log(Level.WARNING, "[Tutorial] 載入 content/tutorial.yml 失敗，保留上一份可用內容。", ex);
        }
    }

    private void ensureTutorialFileExists() {
        if (tutorialFile.exists()) {
            return;
        }
        if (tutorialFile.getParentFile() != null && !tutorialFile.getParentFile().exists()) {
            tutorialFile.getParentFile().mkdirs();
        }
        if (plugin.getResource(RESOURCE_PATH) != null) {
            plugin.saveResource(RESOURCE_PATH, false);
        }
    }

    public boolean isFeatureEnabled() {
        return featureEnabled && !chapters.isEmpty();
    }

    public TutorialProgressManager getProgressManager() {
        return progressManager;
    }

    public List<TutorialModels.TutorialChapter> getAllChapters() {
        return chapters;
    }

    public List<TutorialModels.TutorialChapter> getChaptersByCategory(TutorialModels.TutorialCategory category) {
        List<TutorialModels.TutorialChapter> result = new ArrayList<>();
        for (TutorialModels.TutorialChapter ch : chapters) {
            if (ch.category() == category) {
                result.add(ch);
            }
        }
        return result;
    }

    public TutorialModels.TutorialChapter getChapter(String chapterId) {
        return chapterId == null ? null : chapterById.get(chapterId);
    }

    public TutorialModels.TutorialChapter getNextChapter(String currentChapterId) {
        for (int i = 0; i < chapters.size() - 1; i++) {
            if (chapters.get(i).id().equals(currentChapterId)) {
                return chapters.get(i + 1);
            }
        }
        return null;
    }

    public int countReadChapters(Player player) {
        Set<String> read = progressManager.getReadChapterIds(player);
        int count = 0;
        for (TutorialModels.TutorialChapter ch : chapters) {
            if (read.contains(ch.id())) {
                count++;
            }
        }
        return count;
    }

    /**
     * 解析教學頁面的相關物品清單（支援 Slimefun ID 與原版 Material，若未安裝該擴充則靜默略過）。
     */
    public List<ItemStack> resolveRelatedItemStacks(TutorialModels.TutorialPage page) {
        List<ItemStack> stacks = new ArrayList<>();
        if (page == null || page.relatedItems().isEmpty()) {
            return stacks;
        }
        for (String token : page.relatedItems()) {
            ItemStack resolved = resolveSingleItem(token);
            if (resolved != null && !resolved.getType().isAir()) {
                stacks.add(resolved);
            }
        }
        return stacks;
    }

    private ItemStack resolveSingleItem(String token) {
        if (token == null || token.isBlank()) {
            return null;
        }
        String key = token.trim().toUpperCase(Locale.ROOT);
        try {
            SlimefunItem sf = SlimefunItem.getById(key);
            if (sf != null && !sf.isDisabled()) {
                return sf.getItem().clone();
            }
        } catch (Throwable ignored) {
        }
        Material mat = Material.matchMaterial(key);
        if (mat != null && mat.isItem() && !mat.isAir()) {
            return new ItemStack(mat);
        }
        return null;
    }

    /**
     * 依玩家平台開啟教學首頁：基岩版使用原生表單，Java 版使用 Paper Dialog（失敗時自動退回聊天指引）。
     */
    public void openTutorialHome(Player player) {
        if (!isFeatureEnabled() || player == null || !player.isOnline()) {
            if (player != null) {
                BaseMenu.sendConfigMessage(plugin, player, "messages.feature-not-enabled", "&e新手教學系統目前已停用。");
            }
            return;
        }
        BedrockFormManager bedrock = plugin.getBedrockFormManager();
        if (bedrock != null && bedrock.isAvailableFor(player)) {
            if (bedrock.openTutorialHomeForm(player)) {
                return;
            }
        }
        dialogRenderer.openHome(player);
    }

    @EventHandler
    public void onPlayerJoin(PlayerJoinEvent event) {
        if (!isFeatureEnabled() || !firstJoinPromptEnabled) {
            return;
        }
        Player player = event.getPlayer();
        if (progressManager.hasSeenFirstJoinPrompt(player)) {
            return;
        }
        progressManager.markFirstJoinPromptShown(player);

        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (!player.isOnline()) {
                return;
            }
            BedrockFormManager bedrock = plugin.getBedrockFormManager();
            if (bedrock != null && bedrock.isAvailableFor(player)) {
                player.sendMessage(BaseMenu.colorizeItemText(
                        "&b&l[新手教學] &f歡迎加入伺服器！隨時可輸入 &e/sfu &f開啟主選單，進入「&b黏液新手教學&f」快速上手黏液科技與各擴充玩法。"
                ));
                return;
            }

            Component msg = Component.text("[新手教學] ", NamedTextColor.AQUA, TextDecoration.BOLD)
                    .append(Component.text("歡迎加入！第一次接觸 Slimefun 嗎？ ", NamedTextColor.WHITE))
                    .append(Component.text("[📖 點此開啟遊戲內新手教學]", NamedTextColor.GREEN, TextDecoration.BOLD)
                            .clickEvent(ClickEvent.runCommand("/sfbridge tutorial"))
                            .hoverEvent(HoverEvent.showText(Component.text("開啟 Slimefun 新手教學 Dialog（隨時也可從 /sfu 主選單進入）", NamedTextColor.YELLOW))));
            player.sendMessage(msg);
        }, firstJoinPromptDelayTicks);
    }

    private static Material resolveMaterial(String raw, Material fallback) {
        if (raw == null || raw.isBlank()) {
            return fallback;
        }
        Material mat = Material.matchMaterial(raw.trim().toUpperCase(Locale.ROOT));
        return (mat != null && mat.isItem() && !mat.isAir()) ? mat : fallback;
    }

    private static String str(Object obj, String fallback) {
        return obj == null ? fallback : String.valueOf(obj);
    }

    private static int intVal(Object obj, int fallback) {
        if (obj instanceof Number n) {
            return n.intValue();
        }
        if (obj != null) {
            try {
                return Integer.parseInt(obj.toString().trim());
            } catch (NumberFormatException ignored) {
            }
        }
        return fallback;
    }
}
