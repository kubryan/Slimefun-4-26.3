package com.kubryan.sfutilitybridge.tutorial;

import org.bukkit.Material;

import java.util.List;
import java.util.Locale;

/**
 * 遊戲內 Slimefun 新手教學資料模型（Java Dialog 與基岩版表單共用）。
 */
public final class TutorialModels {

    private TutorialModels() {
    }

    public enum TutorialCategory {
        MAINLINE("mainline", "新手主線", "從指南書、多方塊、電力到自動化工廠"),
        ADDON("addon", "擴充專章", "伺服器已安裝之 Slimefun 擴充玩法導覽"),
        APPENDIX("appendix", "附錄", "SFUtilityBridge 特色功能與系統導覽");

        private final String key;
        private final String displayName;
        private final String description;

        TutorialCategory(String key, String displayName, String description) {
            this.key = key;
            this.displayName = displayName;
            this.description = description;
        }

        public String key() {
            return key;
        }

        public String displayName() {
            return displayName;
        }

        public String description() {
            return description;
        }

        public static TutorialCategory fromKey(String raw) {
            if (raw == null || raw.isBlank()) {
                return MAINLINE;
            }
            String norm = raw.trim().toLowerCase(Locale.ROOT);
            for (TutorialCategory c : values()) {
                if (c.key.equals(norm)) {
                    return c;
                }
            }
            return MAINLINE;
        }
    }

    public record TutorialPage(
            String id,
            String title,
            String goal,
            String body,
            String commonMistakes,
            String nextStep,
            List<String> relatedItems,
            String source,
            String lastChecked
    ) {}

    public record TutorialChapter(
            String id,
            TutorialCategory category,
            int order,
            String title,
            Material icon,
            List<TutorialPage> pages
    ) {
        public int indexOfPage(String pageId) {
            if (pageId == null) {
                return 0;
            }
            for (int i = 0; i < pages.size(); i++) {
                if (pages.get(i).id().equals(pageId)) {
                    return i;
                }
            }
            return 0;
        }
    }
}
