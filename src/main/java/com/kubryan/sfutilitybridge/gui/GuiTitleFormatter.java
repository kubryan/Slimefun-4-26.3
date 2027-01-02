package com.kubryan.sfutilitybridge.gui;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * 全站 GUI 視窗標題與基岩版表單標題統一格式化工具（純邏輯、零 Bukkit Registry 依賴）。
 *
 * <p>統一風格為「簡潔分隔線風」：
 * <ul>
 *     <li>Java GUI：{@code &8&lSFU 終端 &7| &<色>&l<功能名稱>}（多段以 {@code &7· } 分隔）</li>
 *     <li>基岩版表單：{@code §8§lSFU 終端 §7| §<色>§l<功能名稱>}（多段以 {@code §7· } 分隔）</li>
 * </ul>
 * 強制補齊前後文字粗體（{@code &l}/{@code §l}），消除 Minecraft 中英文字體與前後段粗細不一，並自動將舊版
 * {@code SFUtilityBridge | ...} 或 {@code 「SFU 終端」 ▸ ...}（含既有伺服器硬碟上的舊 {@code gui.yml}）正規化。
 */
public final class GuiTitleFormatter {

    public static final String BRAND_NAME = "SFU 終端";
    public static final String JAVA_PREFIX = "&8&l" + BRAND_NAME + " &7| ";
    public static final String BEDROCK_PREFIX = "§8§l" + BRAND_NAME + " §7| ";
    public static final String JAVA_SUB_SEPARATOR = " &7· ";
    public static final String BEDROCK_SUB_SEPARATOR = " §7· ";

    private static final Set<String> REDUNDANT_BRAND_SEGMENTS = Set.of(
            "sfu 終端",
            "sfu終端",
            "sfutilitybridge",
            "sfbridge",
            "sfu"
    );

    private static final String[] LEADING_DECORATION_PREFIXES = {
            "✦", "⚔", "🧭", "🐟", "🍽", "⚓", "🧱", "⚙️", "⚙", "🤖", "⚗", "🔥", "🌊", "🌱", "👻",
            "🏭", "🏆", "🚡", "📖", "♪"
    };

    private GuiTitleFormatter() {
    }

    /** 快捷建構統一 Java GUI 標題（等同 {@link #normalizeJavaTitle(String)}）。 */
    public static String format(String body) {
        return normalizeJavaTitle(body);
    }

    /** 將任意 Java GUI 原始標題正規化為 {@code &8&lSFU 終端 &7| &<色>&l...}（冪等）。 */
    public static String normalizeJavaTitle(String rawTitle) {
        return normalize(rawTitle, '&', "&b", JAVA_PREFIX, JAVA_SUB_SEPARATOR);
    }

    /** 將任意基岩版表單原始標題正規化為 {@code §8§lSFU 終端 §7| §<色>§l...}（冪等）。 */
    public static String normalizeBedrockTitle(String rawTitle) {
        return normalize(rawTitle, '§', "§f", BEDROCK_PREFIX, BEDROCK_SUB_SEPARATOR);
    }

    private static String normalize(
            String rawTitle,
            char codeChar,
            String defaultColor,
            String prefix,
            String subSeparator
    ) {
        if (rawTitle == null || rawTitle.isBlank()) {
            return codeChar + "8" + codeChar + "l" + BRAND_NAME;
        }

        List<Segment> rawSegments = splitIntoSegments(rawTitle, codeChar, defaultColor);
        if (rawSegments.isEmpty()) {
            return codeChar + "8" + codeChar + "l" + BRAND_NAME;
        }

        int startIdx = 0;
        while (startIdx < rawSegments.size() && isRedundantBrand(rawSegments.get(startIdx).plainText)) {
            startIdx++;
        }

        if (startIdx >= rawSegments.size()) {
            return codeChar + "8" + codeChar + "l" + BRAND_NAME;
        }

        List<String> formattedSegments = new ArrayList<>(rawSegments.size() - startIdx);
        for (int i = startIdx; i < rawSegments.size(); i++) {
            boolean isFirstKept = (i == startIdx);
            String rendered = renderBoldSegment(rawSegments.get(i), codeChar, defaultColor, isFirstKept);
            if (!rendered.isEmpty()) {
                formattedSegments.add(rendered);
            }
        }

        if (formattedSegments.isEmpty()) {
            return codeChar + "8" + codeChar + "l" + BRAND_NAME;
        }

        return prefix + String.join(subSeparator, formattedSegments);
    }

    private static boolean isRedundantBrand(String plain) {
        if (plain == null) {
            return true;
        }
        String normalized = plain.trim().toLowerCase(Locale.ROOT).replaceAll("\\s+", " ");
        return normalized.isEmpty() || REDUNDANT_BRAND_SEGMENTS.contains(normalized);
    }

    private static List<Segment> splitIntoSegments(String raw, char codeChar, String defaultColor) {
        List<Segment> result = new ArrayList<>();
        List<Run> currentRuns = new ArrayList<>();
        StringBuilder currentPlain = new StringBuilder();

        String activeColor = null;
        String lastVisibleColor = null;
        StringBuilder pendingOtherFormats = new StringBuilder();

        int len = raw.length();
        int i = 0;
        while (i < len) {
            char c = raw.charAt(i);
            if ((c == '&' || c == '§') && i + 1 < len) {
                char next = raw.charAt(i + 1);
                if (next == '#' && i + 7 < len && isHex6(raw, i + 2)) {
                    activeColor = codeChar + "#" + raw.substring(i + 2, i + 8).toUpperCase(Locale.ROOT);
                    pendingOtherFormats.setLength(0);
                    i += 8;
                    continue;
                }
                if (isColorCode(next)) {
                    activeColor = "" + codeChar + Character.toLowerCase(next);
                    pendingOtherFormats.setLength(0);
                    i += 2;
                    continue;
                }
                if (isFormatCode(next)) {
                    char lower = Character.toLowerCase(next);
                    if (lower == 'r') {
                        activeColor = null;
                        pendingOtherFormats.setLength(0);
                    } else if (lower != 'l') {
                        // 保留斜體／底線等特殊樣式（排除 &k 亂碼與重複 &l，&l 會統一補齊）
                        if (lower != 'k' && pendingOtherFormats.indexOf("" + lower) < 0) {
                            pendingOtherFormats.append(codeChar).append(lower);
                        }
                    }
                    i += 2;
                    continue;
                }
            }

            // 略過角括號
            if (c == '「' || c == '」') {
                i++;
                continue;
            }

            // 分段符號：| ｜ ▸ ·
            if (c == '|' || c == '｜' || c == '▸' || c == '·') {
                String flushedPlain = flushSegment(result, currentRuns, currentPlain);
                if (result.size() == 1 && isRedundantBrand(flushedPlain)) {
                    lastVisibleColor = null;
                }
                // 換段時清除僅為分隔符設定的顏色，下一段若未指定色碼將沿用上一段文字顏色
                activeColor = null;
                pendingOtherFormats.setLength(0);
                i++;
                continue;
            }

            if (Character.isWhitespace(c)) {
                if (currentPlain.length() > 0 && currentPlain.charAt(currentPlain.length() - 1) != ' ') {
                    String colorForSpace = activeColor != null
                            ? activeColor
                            : (lastVisibleColor != null ? lastVisibleColor : defaultColor);
                    appendRun(currentRuns, colorForSpace, pendingOtherFormats.toString(), ' ');
                    currentPlain.append(' ');
                }
                i++;
                continue;
            }

            String effectiveColor = activeColor != null
                    ? activeColor
                    : (lastVisibleColor != null ? lastVisibleColor : defaultColor);
            lastVisibleColor = effectiveColor;
            appendRun(currentRuns, effectiveColor, pendingOtherFormats.toString(), c);
            currentPlain.append(c);
            i++;
        }

        flushSegment(result, currentRuns, currentPlain);
        return result;
    }

    private static void appendRun(List<Run> runs, String color, String extraFormats, char ch) {
        if (!runs.isEmpty()) {
            Run last = runs.get(runs.size() - 1);
            if (last.color.equals(color) && last.extraFormats.equals(extraFormats)) {
                last.text.append(ch);
                return;
            }
        }
        Run run = new Run(color, extraFormats);
        run.text.append(ch);
        runs.add(run);
    }

    private static String flushSegment(List<Segment> target, List<Run> runs, StringBuilder plain) {
        String trimmedPlain = plain.toString().trim();
        if (!trimmedPlain.isEmpty()) {
            trimRuns(runs);
            if (!runs.isEmpty()) {
                target.add(new Segment(new ArrayList<>(runs), trimmedPlain));
            }
        }
        runs.clear();
        plain.setLength(0);
        return trimmedPlain;
    }

    private static void trimRuns(List<Run> runs) {
        while (!runs.isEmpty()) {
            Run first = runs.get(0);
            int idx = 0;
            while (idx < first.text.length() && Character.isWhitespace(first.text.charAt(idx))) {
                idx++;
            }
            if (idx == first.text.length()) {
                runs.remove(0);
            } else {
                if (idx > 0) {
                    first.text.delete(0, idx);
                }
                break;
            }
        }
        while (!runs.isEmpty()) {
            Run last = runs.get(runs.size() - 1);
            int end = last.text.length();
            while (end > 0 && Character.isWhitespace(last.text.charAt(end - 1))) {
                end--;
            }
            if (end == 0) {
                runs.remove(runs.size() - 1);
            } else {
                if (end < last.text.length()) {
                    last.text.setLength(end);
                }
                break;
            }
        }
    }

    private static String renderBoldSegment(
            Segment segment,
            char codeChar,
            String defaultColor,
            boolean stripRedundantSfuPrefix
    ) {
        List<Run> runs = new ArrayList<>(segment.runs.size());
        for (Run r : segment.runs) {
            Run copy = new Run(r.color, r.extraFormats);
            copy.text.append(r.text);
            runs.add(copy);
        }

        // 移除段首裝飾符號（如 ✦、⚔、🧭 等）與開頭多餘空白
        boolean changed = true;
        while (changed && !runs.isEmpty()) {
            changed = false;
            trimRuns(runs);
            if (runs.isEmpty()) {
                break;
            }
            Run first = runs.get(0);
            String s = first.text.toString();
            for (String deco : LEADING_DECORATION_PREFIXES) {
                if (s.startsWith(deco)) {
                    first.text.delete(0, deco.length());
                    changed = true;
                    break;
                }
            }
            if (!changed && stripRedundantSfuPrefix) {
                String lower = s.toLowerCase(Locale.ROOT);
                if (lower.startsWith("sfu ") && s.length() > 4) {
                    first.text.delete(0, 4);
                    changed = true;
                }
            }
        }
        trimRuns(runs);
        if (runs.isEmpty()) {
            return "";
        }

        StringBuilder out = new StringBuilder();
        String emittedColor = null;
        String emittedFormats = null;
        String boldCode = "" + codeChar + 'l';

        for (Run run : runs) {
            String color = (run.color == null || run.color.isEmpty()) ? defaultColor : run.color;
            String formats = run.extraFormats == null ? "" : run.extraFormats;
            if (!color.equals(emittedColor) || !formats.equals(emittedFormats)) {
                out.append(color).append(boldCode).append(formats);
                emittedColor = color;
                emittedFormats = formats;
            }
            out.append(run.text);
        }
        return out.toString();
    }

    private static boolean isColorCode(char c) {
        return (c >= '0' && c <= '9')
                || (c >= 'a' && c <= 'f')
                || (c >= 'A' && c <= 'F');
    }

    private static boolean isFormatCode(char c) {
        char lower = Character.toLowerCase(c);
        return (lower >= 'k' && lower <= 'o') || lower == 'r';
    }

    private static boolean isHex6(String s, int start) {
        for (int j = start; j < start + 6; j++) {
            char c = s.charAt(j);
            boolean hex = (c >= '0' && c <= '9')
                    || (c >= 'a' && c <= 'f')
                    || (c >= 'A' && c <= 'F');
            if (!hex) {
                return false;
            }
        }
        return true;
    }

    private static final class Run {
        final String color;
        final String extraFormats;
        final StringBuilder text = new StringBuilder();

        Run(String color, String extraFormats) {
            this.color = color;
            this.extraFormats = extraFormats;
        }
    }

    private record Segment(List<Run> runs, String plainText) {
    }
}
