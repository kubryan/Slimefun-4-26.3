package com.kubryan.sfutilitybridge.signwaypoint;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * 快捷路牌（Sign Waypoint）純邏輯解析與排版工具：
 * <ul>
 *     <li>支援單行 {@code [/warp 商店]} 與雙行 {@code [/warp]} + 下一行 {@code 商店} 寫法。</li>
 *     <li>支援無前導斜線（如 {@code [warp 商店]}）與全形括號（如 {@code ［/warp 商店］}）。</li>
 *     <li>支援 {@code title:[文字]} / {@code title:文字}、{@code msg:[文字]} / {@code msg:文字} 自訂外觀標籤與 {@code &} / {@code &#RRGGBB} 色碼。</li>
 *     <li>嚴格排除一般裝飾括號（例如 {@code [倉庫]}、{@code [歡迎]}）不誤判；但以 {@code [/...]} 開頭的非白名單指令會明確拒絕並提示。</li>
 * </ul>
 */
public final class SignWaypointParser {

    private static final LegacyComponentSerializer AMPERSAND_HEX =
            LegacyComponentSerializer.builder().character('&').hexColors().build();

    /** 阻擋 &k / §k 閃爍亂碼 */
    private static final Pattern DISALLOWED_MAGIC = Pattern.compile("(?i)[&§]k");
    /** 移除所有顏色代碼（用於比對結構標籤） */
    private static final Pattern STRIP_COLOR_PATTERN = Pattern.compile("(?i)(?:[&§]#[0-9a-f]{6}|[&§][0-9a-fk-or])");

    /** 供 [?] 範例輪播使用的 5 組範本 */
    public record HelpExample(String label, String line1, String line2, String line3, String suggestCommand) {
    }

    public static final List<HelpExample> HELP_EXAMPLES = List.of(
            new HelpExample("公開地標傳送", "&b[/warp 地標名]", "&7title:&6黃金商店", "&8點聊天按鈕直接套用", "/signwp set /warp "),
            new HelpExample("返回個人家園", "&a[/home]", "&7msg:&f一鍵回到家園", "&8點聊天按鈕直接套用", "/signwp set /home"),
            new HelpExample("前往指定領地", "&2[/land 領地名]", "&7title:&a公會基地", "&8點聊天按鈕直接套用", "/signwp set /land "),
            new HelpExample("隨機荒野傳送", "&e[/rtp]", "&7msg:&e出發探索新世界", "&8點聊天按鈕直接套用", "/signwp set /rtp"),
            new HelpExample("開啟橋接終端", "&b[/menu]", "&7title:&b✦ 快捷選單", "&8點聊天按鈕直接套用", "/signwp set /menu")
    );

    public enum ParseKind {
        NONE,
        HELP_MARKER,
        WAYPOINT,
        REJECTED
    }

    public record SignWaypointData(
            SignWaypointAction action,
            String argument,
            @Nullable String customTitle,
            @Nullable String customMsg,
            List<String> extraNotes,
            @Nullable UUID creatorUuid
    ) {
        public SignWaypointData {
            argument = (argument == null) ? "" : argument.trim();
            customTitle = normalizeOptional(customTitle);
            customMsg = normalizeOptional(customMsg);
            extraNotes = (extraNotes == null) ? List.of() : List.copyOf(extraNotes);
        }

        public String toCanonicalCommand() {
            if (argument.isEmpty()) {
                return "/" + action.configKey();
            }
            return "/" + action.configKey() + " " + argument;
        }

        public SignWaypointData withCommand(SignWaypointAction newAction, String newArg) {
            return new SignWaypointData(newAction, newArg, customTitle, customMsg, extraNotes, creatorUuid);
        }

        public SignWaypointData withCustomTitle(@Nullable String newTitle) {
            return new SignWaypointData(action, argument, newTitle, customMsg, extraNotes, creatorUuid);
        }

        public SignWaypointData withCustomMsg(@Nullable String newMsg) {
            return new SignWaypointData(action, argument, customTitle, newMsg, extraNotes, creatorUuid);
        }

        public SignWaypointData withCreator(@Nullable UUID newCreator) {
            return new SignWaypointData(action, argument, customTitle, customMsg, extraNotes, newCreator);
        }
    }

    public record ParseResult(
            ParseKind kind,
            @Nullable SignWaypointData data,
            @Nullable String errorMessage
    ) {
        public static ParseResult none() {
            return new ParseResult(ParseKind.NONE, null, null);
        }

        public static ParseResult helpMarker() {
            return new ParseResult(ParseKind.HELP_MARKER, null, null);
        }

        public static ParseResult waypoint(SignWaypointData data) {
            return new ParseResult(ParseKind.WAYPOINT, data, null);
        }

        public static ParseResult rejected(String errorMessage) {
            return new ParseResult(ParseKind.REJECTED, null, errorMessage);
        }
    }

    private SignWaypointParser() {
    }

    /**
     * 解析 4 行原始告示牌文字。
     */
    public static ParseResult parse(
            String[] rawLines,
            Set<String> allowedActionKeys,
            boolean allowColorCodes,
            @Nullable UUID creatorUuid
    ) {
        String[] lines = new String[4];
        for (int i = 0; i < 4; i++) {
            String raw = (rawLines != null && i < rawLines.length && rawLines[i] != null) ? rawLines[i].trim() : "";
            lines[i] = sanitizeColorCodes(raw, allowColorCodes);
        }

        boolean foundHelpMarker = false;
        String customTitle = null;
        String customMsg = null;

        int cmdLineIndex = -1;
        String cmdBracketInner = null;
        boolean cmdHadExplicitSlash = false;

        boolean[] consumed = new boolean[4];

        for (int i = 0; i < 4; i++) {
            String line = lines[i];
            if (line.isEmpty()) {
                continue;
            }
            String plain = stripColors(line).trim();
            if (plain.isEmpty()) {
                continue;
            }

            // 檢查 [?] / [？] 範例精靈標記
            if (isHelpMarkerToken(plain)) {
                foundHelpMarker = true;
                consumed[i] = true;
                continue;
            }

            // 檢查 title: / 標題: 標籤
            String titleVal = extractTagValue(line, "title:", "標題:");
            if (titleVal != null) {
                customTitle = titleVal;
                consumed[i] = true;
                continue;
            }

            // 檢查 msg: / 說明: / 備註: 標籤
            String msgVal = extractTagValue(line, "msg:", "說明:", "備註:");
            if (msgVal != null) {
                customMsg = msgVal;
                consumed[i] = true;
                continue;
            }

            // 檢查第一個 [...] 或 ［...］ 指令行
            if (cmdLineIndex < 0) {
                String bracketInner = extractBracketInner(plain);
                if (bracketInner != null) {
                    boolean explicitSlash = bracketInner.startsWith("/");
                    if (explicitSlash || isRecognizedCommandBracket(bracketInner)) {
                        cmdLineIndex = i;
                        cmdBracketInner = bracketInner;
                        cmdHadExplicitSlash = explicitSlash;
                        consumed[i] = true;
                    }
                }
            }
        }

        if (cmdLineIndex < 0) {
            if (foundHelpMarker) {
                return ParseResult.helpMarker();
            }
            return ParseResult.none();
        }

        ParsedCommand parsedCmd = parseCommandExpression(cmdBracketInner);
        if (parsedCmd == null || parsedCmd.action == null) {
            if (cmdHadExplicitSlash) {
                return ParseResult.rejected("不支援的快捷指令「" + cmdBracketInner + "」，請寫 [?] 查看可用白名單。");
            }
            return ParseResult.none();
        }

        SignWaypointAction action = parsedCmd.action;
        String argument = parsedCmd.argument;

        // 雙行容錯：若指令本身未附參數且支援參數，且下一行未消費且非空，則將下一行併為目標參數
        if (argument.isEmpty() && action.acceptsArg() && cmdLineIndex + 1 < 4 && !consumed[cmdLineIndex + 1]) {
            String nextRaw = lines[cmdLineIndex + 1];
            String nextPlain = stripColors(nextRaw).trim();
            if (!nextPlain.isEmpty()
                    && extractTagValue(nextRaw, "title:", "標題:") == null
                    && extractTagValue(nextRaw, "msg:", "說明:", "備註:") == null
                    && extractBracketInner(nextPlain) == null) {
                argument = normalizeActionArgument(action, nextPlain);
                consumed[cmdLineIndex + 1] = true;
            }
        }

        if (allowedActionKeys == null || !allowedActionKeys.contains(action.configKey())) {
            return ParseResult.rejected("指令 /" + action.configKey() + " 目前未在伺服器白名單內。");
        }

        if (action.requiresArg() && argument.isEmpty()) {
            return ParseResult.rejected("請填寫目標名稱！範例：" + action.exampleCommand()
                    + "，或第 1 行寫 [/" + action.configKey() + "]、第 2 行填名稱。");
        }

        List<String> extraNotes = new ArrayList<>(2);
        for (int i = 0; i < 4; i++) {
            if (!consumed[i] && !lines[i].isEmpty()) {
                extraNotes.add(lines[i]);
            }
        }

        SignWaypointData data = new SignWaypointData(
                action,
                argument,
                customTitle,
                customMsg,
                extraNotes,
                creatorUuid
        );
        return ParseResult.waypoint(data);
    }

    /**
     * 解析單條指令字串（供 /signwp set 與互動精靈使用），支援 /warp 商店、[/warp 商店]、warp 商店。
     */
    public static ParseResult parseDirectCommand(
            String rawCommand,
            Set<String> allowedActionKeys,
            @Nullable UUID creatorUuid
    ) {
        if (rawCommand == null || rawCommand.isBlank()) {
            return ParseResult.rejected("請輸入要綁定的快捷指令，例如：/warp 商店街");
        }
        String trimmed = stripColors(rawCommand).trim();
        String inner = extractBracketInner(trimmed);
        String expr = (inner != null) ? inner : trimmed;
        ParsedCommand parsed = parseCommandExpression(expr);
        if (parsed == null || parsed.action == null) {
            return ParseResult.rejected("不支援的快捷指令「" + expr + "」，請輸入 /signwp help 查看白名單。");
        }
        if (allowedActionKeys == null || !allowedActionKeys.contains(parsed.action.configKey())) {
            return ParseResult.rejected("指令 /" + parsed.action.configKey() + " 目前未在伺服器白名單內。");
        }
        if (parsed.action.requiresArg() && parsed.argument.isEmpty()) {
            return ParseResult.rejected("此指令需要填寫目標名稱，範例：" + parsed.action.exampleCommand());
        }
        return ParseResult.waypoint(new SignWaypointData(
                parsed.action,
                parsed.argument,
                null,
                null,
                List.of(),
                creatorUuid
        ));
    }

    /**
     * 將已解析的快捷路牌資料排版為 4 行美化後的 legacy 字串（含 & / &#RRGGBB 色碼）。
     */
    public static String[] formatDisplayLegacyLines(SignWaypointData data, boolean allowColorCodes) {
        String[] out = new String[]{"", "", "", ""};
        SignWaypointAction action = data.action();
        String header = (data.customTitle() != null)
                ? sanitizeColorCodes(data.customTitle(), allowColorCodes)
                : (action.defaultHeaderColor() + "&l[" + action.defaultDisplayTitle() + "]");

        boolean hasArg = !data.argument().isEmpty();
        String customMsg = (data.customMsg() != null)
                ? sanitizeColorCodes(data.customMsg(), allowColorCodes)
                : null;
        List<String> notes = data.extraNotes();

        out[0] = header;
        if (hasArg) {
            out[1] = "&f" + data.argument();
            if (customMsg != null) {
                out[2] = customMsg;
                out[3] = !notes.isEmpty() ? sanitizeColorCodes(notes.get(0), allowColorCodes) : "&8✦ 快捷路牌";
            } else if (!notes.isEmpty()) {
                out[2] = sanitizeColorCodes(notes.get(0), allowColorCodes);
                out[3] = (notes.size() >= 2) ? sanitizeColorCodes(notes.get(1), allowColorCodes) : "&8✦ 快捷路牌";
            } else {
                out[2] = action.defaultSubtitle();
                out[3] = "&8✦ 快捷路牌";
            }
        } else {
            if (customMsg != null) {
                out[1] = customMsg;
                out[2] = !notes.isEmpty() ? sanitizeColorCodes(notes.get(0), allowColorCodes) : action.defaultSubtitle();
                out[3] = (notes.size() >= 2) ? sanitizeColorCodes(notes.get(1), allowColorCodes) : "&8✦ 快捷路牌";
            } else if (!notes.isEmpty()) {
                out[1] = sanitizeColorCodes(notes.get(0), allowColorCodes);
                out[2] = (notes.size() >= 2) ? sanitizeColorCodes(notes.get(1), allowColorCodes) : action.defaultSubtitle();
                out[3] = "&8✦ 快捷路牌";
            } else {
                out[1] = action.defaultSubtitle();
                out[2] = "&8✦ 快捷路牌";
                out[3] = "";
            }
        }
        return out;
    }

    /**
     * 將 4 行美化後的 legacy 字串轉為 Adventure Component 陣列。
     */
    public static Component[] formatDisplayComponents(SignWaypointData data, boolean allowColorCodes) {
        String[] legacy = formatDisplayLegacyLines(data, allowColorCodes);
        Component[] comps = new Component[4];
        for (int i = 0; i < 4; i++) {
            comps[i] = toComponent(legacy[i]);
        }
        return comps;
    }

    /**
     * 產生「[?] 待設定快捷路牌」的 4 行顯示文字。
     */
    public static Component[] formatHelpWaitingComponents() {
        return new Component[]{
                toComponent("&e&l[? 快捷路牌]"),
                toComponent("&f蹲下+左鍵 或 右鍵"),
                toComponent("&7開啟範例教學精靈"),
                toComponent("&8✦ SFU 快捷路牌")
        };
    }

    /**
     * 產生「[?] 輪播範例」第 index 組（0-based）的 4 行顯示文字。
     */
    public static Component[] formatHelpExampleComponents(int index) {
        int safeIdx = Math.floorMod(index, HELP_EXAMPLES.size());
        HelpExample ex = HELP_EXAMPLES.get(safeIdx);
        return new Component[]{
                toComponent("&e&l[範例 " + (safeIdx + 1) + "/" + HELP_EXAMPLES.size() + "]"),
                toComponent(ex.line1()),
                toComponent(ex.line2()),
                toComponent(ex.line3())
        };
    }

    /**
     * 還原為可編輯的原始 4 行純語法文字（供建立者蹲下 + 右鍵原地編輯）。
     */
    public static String[] formatEditableRawLines(SignWaypointData data) {
        String[] lines = new String[]{"", "", "", ""};
        int cursor = 0;
        String singleCmd = "[" + data.toCanonicalCommand() + "]";
        if (singleCmd.length() <= 16 || data.argument().isEmpty()) {
            lines[cursor++] = singleCmd;
        } else {
            lines[cursor++] = "[/" + data.action().configKey() + "]";
            lines[cursor++] = data.argument();
        }
        if (data.customTitle() != null && cursor < 4) {
            lines[cursor++] = "title:" + data.customTitle();
        }
        if (data.customMsg() != null && cursor < 4) {
            lines[cursor++] = "msg:" + data.customMsg();
        }
        for (String note : data.extraNotes()) {
            if (cursor >= 4) {
                break;
            }
            lines[cursor++] = note;
        }
        return lines;
    }

    public static Component toComponent(@Nullable String legacyText) {
        if (legacyText == null || legacyText.isEmpty()) {
            return Component.empty();
        }
        return AMPERSAND_HEX.deserialize(legacyText);
    }

    public static String sanitizeColorCodes(@Nullable String raw, boolean allowColorCodes) {
        if (raw == null || raw.isEmpty()) {
            return "";
        }
        String noMagic = DISALLOWED_MAGIC.matcher(raw).replaceAll("");
        if (!allowColorCodes) {
            return stripColors(noMagic);
        }
        return noMagic.replace('§', '&');
    }

    public static String stripColors(@Nullable String raw) {
        if (raw == null || raw.isEmpty()) {
            return "";
        }
        return STRIP_COLOR_PATTERN.matcher(raw).replaceAll("");
    }

    private static boolean isHelpMarkerToken(String plain) {
        return "[?]".equals(plain) || "[？]".equals(plain) || "［?］".equals(plain) || "［？］".equals(plain);
    }

    private static @Nullable String extractBracketInner(String plain) {
        if (plain.length() < 3) {
            return null;
        }
        char first = plain.charAt(0);
        char last = plain.charAt(plain.length() - 1);
        boolean asciiBracket = (first == '[' && last == ']');
        boolean fullBracket = (first == '［' && last == '］');
        if (!asciiBracket && !fullBracket) {
            return null;
        }
        String inner = plain.substring(1, plain.length() - 1).trim();
        return inner.isEmpty() ? null : inner;
    }

    private static @Nullable String extractTagValue(String line, String... prefixes) {
        String plain = stripColors(line).trim();
        String lowerPlain = plain.toLowerCase(Locale.ROOT);
        for (String prefix : prefixes) {
            String lowerPrefix = prefix.toLowerCase(Locale.ROOT);
            if (lowerPlain.startsWith(lowerPrefix)) {
                int colonIdx = line.indexOf(':');
                if (colonIdx < 0) {
                    colonIdx = line.indexOf('：');
                }
                if (colonIdx < 0) {
                    return null;
                }
                String value = line.substring(colonIdx + 1).trim();
                // 相容玩家照範例輸入 title:[黃金商店] 或 msg:[點擊傳送]
                if (value.length() >= 2
                        && ((value.startsWith("[") && value.endsWith("]"))
                        || (value.startsWith("［") && value.endsWith("］")))) {
                    value = value.substring(1, value.length() - 1).trim();
                }
                return value.isEmpty() ? null : value;
            }
        }
        // 也相容全形冒號（如 標題：xxx、title：xxx）
        for (String prefix : prefixes) {
            String fullPrefix = prefix.replace(":", "：").toLowerCase(Locale.ROOT);
            if (lowerPlain.startsWith(fullPrefix)) {
                int colonIdx = line.indexOf('：');
                if (colonIdx < 0) {
                    return null;
                }
                String value = line.substring(colonIdx + 1).trim();
                if (value.length() >= 2
                        && ((value.startsWith("[") && value.endsWith("]"))
                        || (value.startsWith("［") && value.endsWith("］")))) {
                    value = value.substring(1, value.length() - 1).trim();
                }
                return value.isEmpty() ? null : value;
            }
        }
        return null;
    }

    private static boolean isRecognizedCommandBracket(String inner) {
        ParsedCommand parsed = parseCommandExpression(inner);
        return parsed != null && parsed.action != null;
    }

    private record ParsedCommand(@Nullable SignWaypointAction action, String argument) {
    }

    private static @Nullable ParsedCommand parseCommandExpression(@Nullable String expr) {
        if (expr == null) {
            return null;
        }
        String trimmed = expr.trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        if (trimmed.startsWith("/")) {
            trimmed = trimmed.substring(1).trim();
        }
        if (trimmed.isEmpty()) {
            return null;
        }

        String[] parts = trimmed.split("\\s+", 2);
        String cmd = parts[0].toLowerCase(Locale.ROOT);
        String rest = (parts.length > 1) ? parts[1].trim() : "";

        // 特例：/sf guide 或 /slimefun guide
        if ("sf".equals(cmd) || "slimefun".equals(cmd)) {
            if (rest.isEmpty() || "guide".equalsIgnoreCase(rest)) {
                return new ParsedCommand(SignWaypointAction.GUIDE, "");
            }
            return new ParsedCommand(null, "");
        }

        SignWaypointAction action = SignWaypointAction.matchCommandToken(cmd);
        if (action == null) {
            return new ParsedCommand(null, "");
        }
        String arg = action.acceptsArg() ? normalizeActionArgument(action, rest) : "";
        return new ParsedCommand(action, arg);
    }

    private static String normalizeActionArgument(SignWaypointAction action, String rawArg) {
        if (rawArg == null) {
            return "";
        }
        String trimmed = rawArg.trim();
        if (action == SignWaypointAction.LAND) {
            String lower = trimmed.toLowerCase(Locale.ROOT);
            if (lower.startsWith("tp ")) {
                trimmed = trimmed.substring(3).trim();
            } else if (trimmed.startsWith("傳送 ")) {
                trimmed = trimmed.substring(3).trim();
            }
        }
        return trimmed;
    }

    private static @Nullable String normalizeOptional(@Nullable String s) {
        if (s == null) {
            return null;
        }
        String trimmed = s.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
