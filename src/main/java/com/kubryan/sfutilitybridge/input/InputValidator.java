package com.kubryan.sfutilitybridge.input;

import java.util.regex.Pattern;

public final class InputValidator {

    // 允許原版 Minecraft 玩家名稱及常見基岩版前綴（.）
    private static final Pattern PLAYER_NAME_PATTERN = Pattern.compile("^[A-Za-z0-9_.]{3,16}$");

    // 允許英數、底線、連字號與繁簡中文（1~16 字元），阻擋空白與特殊指令字元
    private static final Pattern HOME_NAME_PATTERN = Pattern.compile("^[A-Za-z0-9_\\u4e00-\\u9fff-]{1,16}$");

    private InputValidator() {
    }

    public static boolean isValidPlayerName(String input) {
        return input != null && PLAYER_NAME_PATTERN.matcher(input).matches();
    }

    public static boolean isValidHomeName(String input) {
        return input != null && HOME_NAME_PATTERN.matcher(input).matches();
    }
}