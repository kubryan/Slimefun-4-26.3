package com.kubryan.sfutilitybridge.nether;

import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Locale;
import java.util.StringJoiner;

/**
 * 地獄門 8:1 座標換算工具（{@code /portalcalc}）純邏輯類別：
 * 零 Bukkit／Paper Registry 依賴，完整支援離線 JUnit 5 測試。
 */
public final class PortalCalcLogic {

    public static final int MAX_ABS_COORD = 29_999_984;
    public static final int NETHER_MIN_Y = 5;
    public static final int NETHER_MAX_Y = 120;
    public static final int OVERWORLD_MIN_Y = -60;
    public static final int OVERWORLD_MAX_Y = 315;

    public enum DimensionKind {
        NORMAL("主世界"),
        NETHER("地獄"),
        UNSUPPORTED("不支援維度");

        private final String displayName;

        DimensionKind(String displayName) {
            this.displayName = displayName;
        }

        public String displayName() {
            return displayName;
        }
    }

    public record CalcResult(
            boolean supported,
            DimensionKind sourceDimension,
            DimensionKind targetDimension,
            int sourceX,
            int sourceY,
            int sourceZ,
            int targetX,
            int targetY,
            int targetZ,
            boolean yClamped,
            @Nullable String errorMessage
    ) {
        public static CalcResult fail(DimensionKind sourceDim, String errorMessage) {
            return new CalcResult(false, sourceDim, DimensionKind.UNSUPPORTED,
                    0, 0, 0, 0, 0, 0, false, errorMessage);
        }
    }

    public record ParsedArgs(
            boolean valid,
            boolean createWaypoint,
            boolean hasExplicitCoords,
            int x,
            int y,
            int z,
            @Nullable String customName,
            @Nullable String errorMessage
    ) {
        public static ParsedArgs fail(String errorMessage) {
            return new ParsedArgs(false, false, false, 0, 0, 0, null, errorMessage);
        }
    }

    private PortalCalcLogic() {
    }

    public static DimensionKind parseEnvironmentName(@Nullable String environmentName) {
        if (environmentName == null || environmentName.isBlank()) {
            return DimensionKind.UNSUPPORTED;
        }
        return switch (environmentName.trim().toUpperCase(Locale.ROOT)) {
            case "NORMAL" -> DimensionKind.NORMAL;
            case "NETHER" -> DimensionKind.NETHER;
            default -> DimensionKind.UNSUPPORTED;
        };
    }

    /**
     * 執行主世界 ↔ 地獄 8:1 精準換算（負座標使用 {@link Math#floorDiv(int, int)}，Y 軸自動鉗制於安全區間）。
     */
    public static CalcResult calculate(DimensionKind sourceDim, int x, int y, int z) {
        if (sourceDim == null || sourceDim == DimensionKind.UNSUPPORTED) {
            return CalcResult.fail(
                    sourceDim == null ? DimensionKind.UNSUPPORTED : sourceDim,
                    "目前所在維度不支援 8:1 地獄門座標換算（僅支援主世界 ↔ 地獄）。"
            );
        }
        if (Math.abs((long) x) > MAX_ABS_COORD || Math.abs((long) z) > MAX_ABS_COORD) {
            return CalcResult.fail(sourceDim, "輸入座標超出世界邊界（允許範圍：±29,999,984）。");
        }

        if (sourceDim == DimensionKind.NORMAL) {
            int tx = Math.floorDiv(x, 8);
            int tz = Math.floorDiv(z, 8);
            int ty = Math.max(NETHER_MIN_Y, Math.min(NETHER_MAX_Y, y));
            return new CalcResult(
                    true, DimensionKind.NORMAL, DimensionKind.NETHER,
                    x, y, z, tx, ty, tz, ty != y, null
            );
        }

        long lx = (long) x * 8L;
        long lz = (long) z * 8L;
        if (Math.abs(lx) > MAX_ABS_COORD || Math.abs(lz) > MAX_ABS_COORD) {
            return CalcResult.fail(sourceDim, "換算後的主世界座標超出世界邊界（±29,999,984）。");
        }
        int ty = Math.max(OVERWORLD_MIN_Y, Math.min(OVERWORLD_MAX_Y, y));
        return new CalcResult(
                true, DimensionKind.NETHER, DimensionKind.NORMAL,
                x, y, z, (int) lx, ty, (int) lz, ty != y, null
        );
    }

    /**
     * 解析 {@code /portalcalc} 指令參數：
     * <ul>
     *     <li>無參數：使用玩家當前座標。</li>
     *     <li>{@code <x> <z>}：指定水平座標＋玩家當前 Y。</li>
     *     <li>{@code <x> <y> <z>}：指定完整三軸座標。</li>
     *     <li>{@code wp [x] [y] [z] [名稱]}：換算並直接建立對應維度永久路徑點。</li>
     * </ul>
     */
    public static ParsedArgs parseArgs(@Nullable String[] args, int defaultX, int defaultY, int defaultZ) {
        if (args == null || args.length == 0) {
            return new ParsedArgs(true, false, false, defaultX, defaultY, defaultZ, null, null);
        }

        boolean isWp = args[0] != null && (args[0].equalsIgnoreCase("wp")
                || args[0].equalsIgnoreCase("waypoint")
                || args[0].equals("路徑點"));

        if (!isWp) {
            if (args.length == 2) {
                Integer x = parseIntStrict(args[0]);
                Integer z = parseIntStrict(args[1]);
                if (x == null || z == null) {
                    return ParsedArgs.fail("座標必須為整數。用法：/pc [x z | x y z | wp [x] [y] [z] [名稱]]");
                }
                return new ParsedArgs(true, false, true, x, defaultY, z, null, null);
            }
            if (args.length == 3) {
                Integer x = parseIntStrict(args[0]);
                Integer y = parseIntStrict(args[1]);
                Integer z = parseIntStrict(args[2]);
                if (x == null || y == null || z == null) {
                    return ParsedArgs.fail("座標必須為整數。用法：/pc [x z | x y z | wp [x] [y] [z] [名稱]]");
                }
                return new ParsedArgs(true, false, true, x, y, z, null, null);
            }
            return ParsedArgs.fail("參數格式不正確。用法：/pc [x z | x y z | wp [x] [y] [z] [名稱]]");
        }

        // wp 模式
        if (args.length == 1) {
            return new ParsedArgs(true, true, false, defaultX, defaultY, defaultZ, null, null);
        }

        Integer a1 = parseIntStrict(args[1]);
        if (a1 == null) {
            // /pc wp <自訂名稱...>
            String name = joinName(args, 1);
            return new ParsedArgs(true, true, false, defaultX, defaultY, defaultZ, name, null);
        }

        if (args.length == 2) {
            return ParsedArgs.fail("請提供完整的 X 與 Z 座標（或 X Y Z）。用法：/pc wp [x] [y] [z] [名稱]");
        }

        Integer a2 = parseIntStrict(args[2]);
        if (a2 == null) {
            return ParsedArgs.fail("座標必須為整數。用法：/pc wp [x] [y] [z] [名稱]");
        }

        if (args.length >= 4) {
            Integer a3 = parseIntStrict(args[3]);
            if (a3 != null) {
                // /pc wp <x> <y> <z> [名稱...]
                String name = args.length > 4 ? joinName(args, 4) : null;
                return new ParsedArgs(true, true, true, a1, a2, a3, name, null);
            }
            // /pc wp <x> <z> <名稱...>
            String name = joinName(args, 3);
            return new ParsedArgs(true, true, true, a1, defaultY, a2, name, null);
        }

        // /pc wp <x> <z>
        return new ParsedArgs(true, true, true, a1, defaultY, a2, null, null);
    }

    public static String defaultWaypointName(DimensionKind targetDim, int targetX, int targetZ) {
        String prefix = targetDim == DimensionKind.NETHER ? "地獄門" : "主世界門";
        return prefix + " (" + targetX + "," + targetZ + ")";
    }

    /**
     * 根據當前世界名稱與目標維度，在已載入目標維度世界清單中挑選最匹配的目標世界名稱。
     * 優先對齊原版命名慣例（{@code <base>} ↔ {@code <base>_nether}），找不到則回退至清單首個世界；清單為空回傳 {@code null}。
     */
    public static @Nullable String resolveCounterpartWorldName(
            @Nullable String currentWorldName,
            DimensionKind targetDim,
            @Nullable List<String> loadedTargetWorlds
    ) {
        if (loadedTargetWorlds == null || loadedTargetWorlds.isEmpty() || targetDim == DimensionKind.UNSUPPORTED) {
            return null;
        }
        if (currentWorldName != null && !currentWorldName.isBlank()) {
            String expected = null;
            if (targetDim == DimensionKind.NETHER) {
                expected = currentWorldName + "_nether";
            } else if (targetDim == DimensionKind.NORMAL) {
                if (currentWorldName.endsWith("_nether") && currentWorldName.length() > "_nether".length()) {
                    expected = currentWorldName.substring(0, currentWorldName.length() - "_nether".length());
                } else {
                    expected = "world";
                }
            }
            if (expected != null) {
                for (String candidate : loadedTargetWorlds) {
                    if (expected.equalsIgnoreCase(candidate)) {
                        return candidate;
                    }
                }
            }
        }
        return loadedTargetWorlds.get(0);
    }

    private static @Nullable Integer parseIntStrict(@Nullable String token) {
        if (token == null || token.isBlank()) {
            return null;
        }
        try {
            return Integer.parseInt(token.trim());
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    private static @Nullable String joinName(String[] args, int startIdx) {
        StringJoiner joiner = new StringJoiner(" ");
        for (int i = startIdx; i < args.length; i++) {
            if (args[i] != null && !args[i].isBlank()) {
                joiner.add(args[i].trim());
            }
        }
        String joined = joiner.toString().trim();
        return joined.isEmpty() ? null : joined;
    }
}
