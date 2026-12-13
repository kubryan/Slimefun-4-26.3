package com.kubryan.sfutilitybridge.config;

import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 保留既有註解與排版的 YAML 設定檔自動遷移合併工具。
 * <p>
 * Bukkit 內建的 {@link YamlConfiguration#save(File)} 會清除大部分註解與空行；
 * 本工具改以「結構比對 + 原文區塊插入」的方式，只將新版預設檔中缺少的鍵值連同其註解
 * 插入對應父區塊尾端（或檔案尾端），完整保留使用者原本的中文註解、縮排與自訂值。
 */
public final class CommentPreservingYamlMerger {

    private static final Pattern KEY_LINE_PATTERN = Pattern.compile("^(\\s*)([A-Za-z0-9_.-]+|'[^']+'|\"[^\"]+\")\\s*:(.*)$");

    public record MergeResult(@NotNull String content, int addedKeys) {}

    private record KeySpan(@NotNull String path, int indent, int commentStartLine, int keyLine, int endLineExclusive) {}

    private CommentPreservingYamlMerger() {}

    /**
     * 將 {@code defaultYamlContent} 中缺少的設定鍵值合併至 {@code targetFile}，完整保留既有註解。
     *
     * @return 實際補齊的葉節點數量；若無缺漏或合併結果無效則回傳 0。
     */
    public static int mergeMissingKeys(@NotNull File targetFile, @NotNull String defaultYamlContent) throws IOException {
        if (!targetFile.exists()) {
            return 0;
        }
        String existingContent = Files.readString(targetFile.toPath(), StandardCharsets.UTF_8);
        MergeResult result = mergeText(existingContent, defaultYamlContent);
        if (result.addedKeys() > 0) {
            Files.writeString(targetFile.toPath(), result.content(), StandardCharsets.UTF_8);
        }
        return result.addedKeys();
    }

    /**
     * 純文字層級的 YAML 補齊（供單元測試與檔案合併共用）。
     */
    public static @NotNull MergeResult mergeText(@NotNull String existingContent, @NotNull String defaultYamlContent) {
        YamlConfiguration existingCfg = new YamlConfiguration();
        YamlConfiguration defaultCfg = new YamlConfiguration();
        try {
            existingCfg.loadFromString(existingContent);
            defaultCfg.loadFromString(defaultYamlContent);
        } catch (InvalidConfigurationException e) {
            return new MergeResult(existingContent, 0);
        }

        // 找出所有缺少的葉節點
        List<String> missingLeaves = new ArrayList<>();
        for (String key : defaultCfg.getKeys(true)) {
            if (defaultCfg.isConfigurationSection(key)) {
                continue;
            }
            if (!existingCfg.contains(key)) {
                missingLeaves.add(key);
            }
        }
        if (missingLeaves.isEmpty()) {
            return new MergeResult(existingContent, 0);
        }

        // 對每個缺少的葉節點，找出最淺層的缺失祖先路徑（避免同一個新區塊被拆碎插入）
        Set<String> missingRoots = new LinkedHashSet<>();
        for (String leaf : missingLeaves) {
            String shallowest = findShallowestMissingPath(existingCfg, leaf);
            missingRoots.add(shallowest);
        }

        String lineSeparator = existingContent.contains("\r\n") ? "\r\n" : "\n";
        List<String> defaultLines = splitLines(defaultYamlContent);
        Map<String, KeySpan> defaultSpans = indexKeySpans(defaultLines);

        List<String> workingLines = new ArrayList<>(splitLines(existingContent));
        int insertedBlocks = 0;

        for (String missingPath : missingRoots) {
            KeySpan span = defaultSpans.get(missingPath);
            if (span == null) {
                continue;
            }
            List<String> blockLines = extractBlock(defaultLines, span);
            if (blockLines.isEmpty()) {
                continue;
            }

            String parentPath = parentOf(missingPath);
            if (parentPath == null) {
                // 頂層新區塊：附加到檔案尾端
                trimTrailingBlankLines(workingLines);
                if (!workingLines.isEmpty()) {
                    workingLines.add("");
                }
                workingLines.addAll(blockLines);
                insertedBlocks++;
            } else {
                // 子區塊：找到既有檔中對應父區塊的結尾行並插入
                Map<String, KeySpan> currentSpans = indexKeySpans(workingLines);
                KeySpan parentSpan = currentSpans.get(parentPath);
                if (parentSpan == null) {
                    continue;
                }
                // 校正縮排（以防使用者手動改過縮排寬度）
                int expectedChildIndent = detectChildIndent(workingLines, parentSpan);
                List<String> reindented = reindentBlock(blockLines, span.indent(), expectedChildIndent);
                int insertIndex = findInsertIndexInsideParent(workingLines, parentSpan);
                workingLines.addAll(insertIndex, reindented);
                insertedBlocks++;
            }
        }

        if (insertedBlocks == 0) {
            return new MergeResult(existingContent, 0);
        }

        String merged = String.join(lineSeparator, workingLines);
        if (existingContent.endsWith("\n") && !merged.endsWith("\n")) {
            merged += lineSeparator;
        }

        // 驗證合併後的 YAML 語法合法，避免意外破壞使用者設定檔
        YamlConfiguration verify = new YamlConfiguration();
        try {
            verify.loadFromString(merged);
        } catch (InvalidConfigurationException e) {
            return new MergeResult(existingContent, 0);
        }

        return new MergeResult(merged, missingLeaves.size());
    }

    private static @NotNull String findShallowestMissingPath(@NotNull YamlConfiguration existing, @NotNull String leafPath) {
        String[] parts = leafPath.split("\\.");
        StringBuilder current = new StringBuilder();
        for (int i = 0; i < parts.length; i++) {
            if (i > 0) {
                current.append('.');
            }
            current.append(parts[i]);
            String candidate = current.toString();
            if (!existing.contains(candidate)) {
                return candidate;
            }
        }
        return leafPath;
    }

    private static @Nullable String parentOf(@NotNull String path) {
        int idx = path.lastIndexOf('.');
        return idx < 0 ? null : path.substring(0, idx);
    }

    private static @NotNull List<String> splitLines(@NotNull String text) {
        String normalized = text.replace("\r\n", "\n").replace("\r", "\n");
        String[] raw = normalized.split("\n", -1);
        List<String> lines = new ArrayList<>(raw.length);
        for (String line : raw) {
            lines.add(line);
        }
        // 移除尾端因最後換行符產生的單一空元素，統一由尾端處理
        if (!lines.isEmpty() && lines.get(lines.size() - 1).isEmpty()) {
            lines.remove(lines.size() - 1);
        }
        return lines;
    }

    private static @NotNull Map<String, KeySpan> indexKeySpans(@NotNull List<String> lines) {
        Map<String, KeySpan> spans = new LinkedHashMap<>();
        Deque<PathFrame> stack = new ArrayDeque<>();
        List<PendingSpan> pending = new ArrayList<>();

        for (int i = 0; i < lines.size(); i++) {
            String line = lines.get(i);
            String trimmed = line.trim();
            if (trimmed.isEmpty() || trimmed.startsWith("#")) {
                continue;
            }
            if (trimmed.startsWith("- ") || trimmed.equals("-")) {
                continue;
            }

            Matcher matcher = KEY_LINE_PATTERN.matcher(line);
            if (!matcher.matches()) {
                continue;
            }

            int indent = matcher.group(1).length();
            String rawKey = stripQuotes(matcher.group(2));

            // 彈出所有縮排 >= 當前縮排的父層與待結束區塊
            while (!stack.isEmpty() && stack.peek().indent >= indent) {
                stack.pop();
            }
            for (int p = pending.size() - 1; p >= 0; p--) {
                PendingSpan open = pending.get(p);
                if (open.indent >= indent) {
                    int endExclusive = trimTrailingCommentsAndBlanks(lines, open.keyLine + 1, i);
                    spans.put(open.path, new KeySpan(open.path, open.indent, open.commentStart, open.keyLine, endExclusive));
                    pending.remove(p);
                }
            }

            String fullPath = stack.isEmpty() ? rawKey : stack.peek().path + "." + rawKey;
            int commentStart = findPrecedingCommentStart(lines, i, indent);
            stack.push(new PathFrame(fullPath, indent));
            pending.add(new PendingSpan(fullPath, indent, commentStart, i));
        }

        // 收尾所有尚未關閉的區塊
        for (PendingSpan open : pending) {
            int endExclusive = trimTrailingCommentsAndBlanks(lines, open.keyLine + 1, lines.size());
            spans.put(open.path, new KeySpan(open.path, open.indent, open.commentStart, open.keyLine, endExclusive));
        }

        return spans;
    }

    private static int findPrecedingCommentStart(@NotNull List<String> lines, int keyLine, int keyIndent) {
        int start = keyLine;
        for (int i = keyLine - 1; i >= 0; i--) {
            String line = lines.get(i);
            String trimmed = line.trim();
            if (trimmed.startsWith("#")) {
                int commentIndent = leadingSpaces(line);
                if (commentIndent == keyIndent || keyIndent == 0) {
                    start = i;
                    continue;
                }
            }
            break;
        }
        return start;
    }

    private static int trimTrailingCommentsAndBlanks(@NotNull List<String> lines, int minEnd, int candidateEnd) {
        int end = candidateEnd;
        while (end > minEnd) {
            String trimmed = lines.get(end - 1).trim();
            if (trimmed.isEmpty() || trimmed.startsWith("#")) {
                end--;
            } else {
                break;
            }
        }
        return end;
    }

    private static @NotNull List<String> extractBlock(@NotNull List<String> lines, @NotNull KeySpan span) {
        List<String> out = new ArrayList<>();
        for (int i = span.commentStartLine(); i < span.endLineExclusive() && i < lines.size(); i++) {
            out.add(lines.get(i));
        }
        return out;
    }

    private static int detectChildIndent(@NotNull List<String> lines, @NotNull KeySpan parentSpan) {
        for (int i = parentSpan.keyLine() + 1; i < parentSpan.endLineExclusive() && i < lines.size(); i++) {
            String line = lines.get(i);
            String trimmed = line.trim();
            if (trimmed.isEmpty() || trimmed.startsWith("#")) {
                continue;
            }
            int indent = leadingSpaces(line);
            if (indent > parentSpan.indent()) {
                return indent;
            }
        }
        return parentSpan.indent() + 2;
    }

    private static int findInsertIndexInsideParent(@NotNull List<String> lines, @NotNull KeySpan parentSpan) {
        return Math.min(parentSpan.endLineExclusive(), lines.size());
    }

    private static @NotNull List<String> reindentBlock(@NotNull List<String> block, int fromIndent, int toIndent) {
        if (fromIndent == toIndent) {
            return block;
        }
        int delta = toIndent - fromIndent;
        List<String> result = new ArrayList<>(block.size());
        for (String line : block) {
            if (line.trim().isEmpty()) {
                result.add(line);
            } else if (delta > 0) {
                result.add(" ".repeat(delta) + line);
            } else {
                int remove = Math.min(-delta, leadingSpaces(line));
                result.add(line.substring(remove));
            }
        }
        return result;
    }

    private static void trimTrailingBlankLines(@NotNull List<String> lines) {
        while (!lines.isEmpty() && lines.get(lines.size() - 1).trim().isEmpty()) {
            lines.remove(lines.size() - 1);
        }
    }

    private static int leadingSpaces(@NotNull String line) {
        int count = 0;
        while (count < line.length() && line.charAt(count) == ' ') {
            count++;
        }
        return count;
    }

    private static @NotNull String stripQuotes(@NotNull String key) {
        if ((key.startsWith("'") && key.endsWith("'")) || (key.startsWith("\"") && key.endsWith("\""))) {
            return key.substring(1, key.length() - 1);
        }
        return key;
    }

    private record PathFrame(@NotNull String path, int indent) {}

    private record PendingSpan(@NotNull String path, int indent, int commentStart, int keyLine) {}
}
