package com.kubryan.sfutilitybridge.gui;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 驗證全站 GUI 與基岩版表單標題統一格式化工具（零 Bukkit Registry 依賴）。
 */
class GuiTitleFormatterTest {

    @Test
    void formatsMainMenuAndSubMenusWithConsistentBoldPrefix() {
        assertEquals(
                "&8&lSFU 終端 &7| &b&l傳送",
                GuiTitleFormatter.normalizeJavaTitle("&8&l「&bSFU 終端&8&l」 &8▸ &b&l傳送")
        );
        assertEquals(
                "&8&lSFU 終端 &7| &a&l家園系統",
                GuiTitleFormatter.normalizeJavaTitle("&8&lSFUtilityBridge &7| &a家園系統")
        );
        assertEquals(
                "&8&lSFU 終端 &7| &b&l個人功能總控面板",
                GuiTitleFormatter.normalizeJavaTitle("&b&l個人功能總控面板")
        );
    }

    @Test
    void convertsLegacyBracketsAndArrowsIntoCleanBoldSegments() {
        assertEquals(
                "&8&lSFU 終端 &7| &a&l領地管理 &7· &a&l我的領地",
                GuiTitleFormatter.normalizeJavaTitle("&8&l「&a領地管理&8&l」 &8▸ &a&l我的領地")
        );
        assertEquals(
                "&8&lSFU 終端 &7| &3&l傳送動畫主題",
                GuiTitleFormatter.normalizeJavaTitle("&8&l「&3傳送動畫主題&8&l」")
        );
        assertEquals(
                "&8&lSFU 終端 &7| &6&l粉碎磨坊 &7· &b&l主控制台",
                GuiTitleFormatter.normalizeJavaTitle("&8&l「&6⚙️ 粉碎磨坊&8&l」 &8▸ &b主控制台")
        );
    }

    @Test
    void stripsRedundantSfuPrefixAndLeadingDecorations() {
        assertEquals(
                "&8&lSFU 終端 &7| &8&l農場管理器",
                GuiTitleFormatter.normalizeJavaTitle("&8&lSFU 農場管理器")
        );
        assertEquals(
                "&8&lSFU 終端 &7| &3&l釣魚工作台",
                GuiTitleFormatter.normalizeJavaTitle("&3&l⚓ SFU 釣魚工作台")
        );
        assertEquals(
                "&8&lSFU 終端 &7| &6&l漏斗計數器統計",
                GuiTitleFormatter.normalizeJavaTitle("&8&l✦ &6&l漏斗計數器統計")
        );
        assertEquals(
                "&8&lSFU 終端 &7| &6&lmcMMO 技能總覽",
                GuiTitleFormatter.normalizeJavaTitle("&6&l⚔ mcMMO 技能總覽")
        );
    }

    @Test
    void preservesActiveColorAcrossFullwidthSeparatorAndSupportsBedrock() {
        assertEquals(
                "§8§lSFU 終端 §7| §c§l通量總控制台 §7· §c§l綁定",
                GuiTitleFormatter.normalizeBedrockTitle("§8§l「§c通量總控制台｜綁定§8§l」")
        );
        assertEquals(
                "§8§lSFU 終端 §7| §f§l主選單",
                GuiTitleFormatter.normalizeBedrockTitle("§8§l「§bSFU 終端§8§l」 §8▸ §f主選單")
        );
        assertEquals(
                "§8§lSFU 終端 §7| §f§l生態域指南針",
                GuiTitleFormatter.normalizeBedrockTitle("🧭 生態域指南針")
        );
        assertEquals(
                "§8§lSFU 終端 §7| §f§l右鍵收割",
                GuiTitleFormatter.normalizeBedrockTitle("§8§lSFUtilityBridge §7| 右鍵收割")
        );
    }

    @Test
    void ensuresBoldOnMultiColorRunsHexColorsAndIsIdempotent() {
        assertEquals(
                "§8§lSFU 終端 §7| §a§lSlimefun 分類 §7§l(1/3)",
                GuiTitleFormatter.normalizeBedrockTitle("§a§lSlimefun 分類 §7(1/3)")
        );
        assertEquals(
                "&8&lSFU 終端 &7| &#FFAA00&l黃金商店",
                GuiTitleFormatter.normalizeJavaTitle("&#ffaa00黃金商店")
        );

        String once = GuiTitleFormatter.normalizeJavaTitle("&8&lSFU 終端 &7| &b&l傳送");
        assertEquals(once, GuiTitleFormatter.normalizeJavaTitle(once));
        assertEquals("&8&lSFU 終端 &7| &b&l傳送", once);

        String bedrockOnce = GuiTitleFormatter.normalizeBedrockTitle("§8§lSFU 終端 §7| §b§l主選單");
        assertEquals(bedrockOnce, GuiTitleFormatter.normalizeBedrockTitle(bedrockOnce));
    }

    @Test
    void handlesEmptyOrBrandOnlyInputGracefully() {
        assertEquals("&8&lSFU 終端", GuiTitleFormatter.normalizeJavaTitle(""));
        assertEquals("&8&lSFU 終端", GuiTitleFormatter.normalizeJavaTitle(null));
        assertEquals("&8&lSFU 終端", GuiTitleFormatter.normalizeJavaTitle("&8&lSFUtilityBridge"));
        assertEquals("§8§lSFU 終端", GuiTitleFormatter.normalizeBedrockTitle("§8§l「§bSFU 終端§8§l」"));
    }

    @Test
    void allMainMenuCategoriesRenderUniformBoldTitles() {
        for (MainMenu.Category cat : MainMenu.Category.values()) {
            String formatted = GuiTitleFormatter.format(cat.title());
            assertTrue(formatted.startsWith("&8&lSFU 終端 &7| &"), "主選單分類標題應有統一前綴：" + formatted);
            assertFalse(formatted.contains("「") || formatted.contains("」") || formatted.contains("▸"),
                    "標題不應殘留舊角括號或箭頭：" + formatted);
        }
    }
}
