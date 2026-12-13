package com.kubryan.sfutilitybridge.config;

import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CommentPreservingYamlMergerTest {

    @Test
    void preservesExistingCommentsAndAppendsMissingSectionsAndChildKeys() throws Exception {
        String existing = """
                # 玩家自訂的頂部註解
                feature-a:
                  # 我自己的開關說明
                  enabled: false
                  cooldown: 30
                """;

        String defaults = """
                # 預設檔案說明
                feature-a:
                  # 預設開關
                  enabled: true
                  cooldown: 10
                  # 新增的子選項說明
                  max-radius: 16

                # 全新的頂層功能
                feature-b:
                  enabled: true
                  mode: safe
                """;

        CommentPreservingYamlMerger.MergeResult result = CommentPreservingYamlMerger.mergeText(existing, defaults);
        assertEquals(3, result.addedKeys());

        String merged = result.content();
        // 既有註解與使用者自訂值必須完整保留
        assertTrue(merged.contains("# 玩家自訂的頂部註解"));
        assertTrue(merged.contains("# 我自己的開關說明"));
        // 新補齊的子選項與頂層區塊註解都應保留
        assertTrue(merged.contains("# 新增的子選項說明"));
        assertTrue(merged.contains("# 全新的頂層功能"));

        YamlConfiguration parsed = new YamlConfiguration();
        parsed.loadFromString(merged);
        assertEquals(false, parsed.getBoolean("feature-a.enabled"));
        assertEquals(30, parsed.getInt("feature-a.cooldown"));
        assertEquals(16, parsed.getInt("feature-a.max-radius"));
        assertEquals(true, parsed.getBoolean("feature-b.enabled"));
        assertEquals("safe", parsed.getString("feature-b.mode"));

        // 二次執行必須冪等（不重複新增）
        CommentPreservingYamlMerger.MergeResult secondPass = CommentPreservingYamlMerger.mergeText(merged, defaults);
        assertEquals(0, secondPass.addedKeys());
        assertEquals(merged, secondPass.content());
    }

    @Test
    void handlesDeeplyNestedMissingKeys() throws Exception {
        String existing = """
                # 系統設定
                root:
                  sub:
                    # 保留這行
                    a: 1
                """;

        String defaults = """
                root:
                  sub:
                    a: 10
                    # 新增的深層設定
                    b: 20
                """;

        CommentPreservingYamlMerger.MergeResult result = CommentPreservingYamlMerger.mergeText(existing, defaults);
        assertEquals(1, result.addedKeys());
        assertTrue(result.content().contains("# 保留這行"));
        assertTrue(result.content().contains("# 新增的深層設定"));

        YamlConfiguration parsed = new YamlConfiguration();
        parsed.loadFromString(result.content());
        assertEquals(1, parsed.getInt("root.sub.a"));
        assertEquals(20, parsed.getInt("root.sub.b"));
    }
}
