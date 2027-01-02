package com.kubryan.sfutilitybridge.atlas;

import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Locale;

/**
 * 活體拓荒圖誌（Living Atlas）資料模型與零外部依賴 JSON 序列化輔助。
 */
public final class AtlasModels {

    private AtlasModels() {
    }

    public static final String COUNTER_CLAIM_VISIT = "CLAIM_VISIT";
    public static final String COUNTER_CABLEWAY_RIDE = "CABLEWAY_RIDE";
    public static final String COUNTER_PORTAL_USE = "PORTAL_USE";
    public static final String COUNTER_WARP_USE = "WARP_USE";

    public record CellCoord(String world, int cx, int cz) {
    }

    public record WeeklyCellKey(String world, String weekKey, int cx, int cz) {
    }

    public record WeeklyCellRecord(
            String world,
            String weekKey,
            int cx,
            int cz,
            int placed,
            int broken,
            int travelWalk,
            int travelVehicle,
            int travelElytra,
            String dominantBiome
    ) {
        public int net() {
            return placed - broken;
        }

        public int buildActivity() {
            return placed + broken;
        }

        public int totalTravel() {
            return travelWalk + travelVehicle + travelElytra;
        }

        public int totalActivity() {
            return buildActivity() + totalTravel();
        }
    }

    public record WorldBiomeKey(String world, String biomeKey) {
    }

    public record WorldBiomeRecord(
            String world,
            String biomeKey,
            long firstSeenAt,
            int exploredCells
    ) {
    }

    public record CounterKey(String kind, String entityId) {
    }

    public record FacilityCounterRecord(
            String kind,
            String entityId,
            String world,
            long totalCount,
            long updatedAt
    ) {
    }

    /**
     * 點對點無向移動廊道線段鍵（已正規化端點順序，確保 A↔B 與 B↔A 合併計算）。
     */
    public record TrailEdgeKey(String world, String weekKey, int ax, int az, int bx, int bz) {
        public static TrailEdgeKey normalized(String world, String weekKey, int x1, int z1, int x2, int z2) {
            if (x1 < x2 || (x1 == x2 && z1 <= z2)) {
                return new TrailEdgeKey(world, weekKey, x1, z1, x2, z2);
            }
            return new TrailEdgeKey(world, weekKey, x2, z2, x1, z1);
        }
    }

    public record WeeklyTrailRecord(
            String world,
            String weekKey,
            int ax,
            int az,
            int bx,
            int bz,
            int count
    ) {
    }

    /**
     * 輕量 RFC-8259 JSON 建構器（不引入外部函式庫）。
     */
    public static final class JsonBuilder {
        private final StringBuilder sb = new StringBuilder(4096);

        public JsonBuilder raw(String literal) {
            sb.append(literal);
            return this;
        }

        public JsonBuilder beginObject() {
            sb.append('{');
            return this;
        }

        public JsonBuilder endObject() {
            sb.append('}');
            return this;
        }

        public JsonBuilder beginArray() {
            sb.append('[');
            return this;
        }

        public JsonBuilder endArray() {
            sb.append(']');
            return this;
        }

        public JsonBuilder comma() {
            sb.append(',');
            return this;
        }

        public JsonBuilder key(String name) {
            stringValue(name);
            sb.append(':');
            return this;
        }

        public JsonBuilder stringValue(@Nullable String value) {
            if (value == null) {
                sb.append("null");
                return this;
            }
            sb.append('"');
            for (int i = 0; i < value.length(); i++) {
                char c = value.charAt(i);
                switch (c) {
                    case '"' -> sb.append("\\\"");
                    case '\\' -> sb.append("\\\\");
                    case '\b' -> sb.append("\\b");
                    case '\f' -> sb.append("\\f");
                    case '\n' -> sb.append("\\n");
                    case '\r' -> sb.append("\\r");
                    case '\t' -> sb.append("\\t");
                    default -> {
                        if (c < 0x20) {
                            sb.append(String.format(Locale.ROOT, "\\u%04x", (int) c));
                        } else {
                            sb.append(c);
                        }
                    }
                }
            }
            sb.append('"');
            return this;
        }

        public JsonBuilder numberValue(long value) {
            sb.append(value);
            return this;
        }

        public JsonBuilder numberValue(double value) {
            if (Double.isNaN(value) || Double.isInfinite(value)) {
                sb.append("0");
            } else {
                sb.append(value);
            }
            return this;
        }

        public JsonBuilder boolValue(boolean value) {
            sb.append(value ? "true" : "false");
            return this;
        }

        public JsonBuilder stringArray(List<String> values) {
            beginArray();
            for (int i = 0; i < values.size(); i++) {
                if (i > 0) comma();
                stringValue(values.get(i));
            }
            endArray();
            return this;
        }

        @Override
        public String toString() {
            return sb.toString();
        }
    }
}
