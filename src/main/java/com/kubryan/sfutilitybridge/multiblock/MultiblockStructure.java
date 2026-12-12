package com.kubryan.sfutilitybridge.multiblock;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * 任意尺寸分層多方塊結構定義模型。
 * <p>
 * 保留字元語意：
 * <ul>
 *     <li>{@code ' '}（半形空白）：不檢查（任意方塊或空氣皆可）</li>
 *     <li>{@code '_'}（底線）：必須為空氣（{@link BlockMatcher#air()}）</li>
 * </ul>
 * <p>
 * 範例：
 * <pre>{@code
 * MultiblockStructure structure = MultiblockStructure.builder()
 *         .layer("SSS", "SDS", "SSS") // 第 0 層（最底層）
 *         .layer(" S ", "STS", " S ") // 第 1 層
 *         .key('S', BlockMatcher.tag(Tag.STONE_BRICKS, "任意石磚"))
 *         .key('D', BlockMatcher.material(Material.DISPENSER, "發射器"))
 *         .key('T', BlockMatcher.material(Material.SMITHING_TABLE, "鍛造台"))
 *         .trigger('T')
 *         .build();
 * }</pre>
 */
public final class MultiblockStructure {

    public static final char CHAR_IGNORE = ' ';
    public static final char CHAR_MUST_AIR = '_';
    public static final int MAX_DIMENSION = 15;
    public static final int MAX_VOLUME = 15 * 15 * 15;

    public record Cell(
            char symbol,
            int layerY,
            int rowZ,
            int colX,
            int relX,
            int relY,
            int relZ,
            BlockMatcher matcher,
            boolean isTrigger
    ) {}

    public record MaterialSummary(BlockMatcher matcher, int count) {}

    private final List<String[]> layers;
    private final Map<Character, BlockMatcher> keyMap;
    private final char triggerChar;
    private final int triggerX;
    private final int triggerY;
    private final int triggerZ;
    private final int width;
    private final int height;
    private final int depth;
    private final List<Cell> cells;
    private final BlockMatcher triggerMatcher;

    private MultiblockStructure(
            List<String[]> layers,
            Map<Character, BlockMatcher> keyMap,
            char triggerChar,
            int triggerX,
            int triggerY,
            int triggerZ,
            int width,
            int height,
            int depth,
            List<Cell> cells,
            BlockMatcher triggerMatcher
    ) {
        this.layers = layers;
        this.keyMap = keyMap;
        this.triggerChar = triggerChar;
        this.triggerX = triggerX;
        this.triggerY = triggerY;
        this.triggerZ = triggerZ;
        this.width = width;
        this.height = height;
        this.depth = depth;
        this.cells = cells;
        this.triggerMatcher = triggerMatcher;
    }

    public static Builder builder() {
        return new Builder();
    }

    public List<String[]> getLayers() { return layers; }
    public Map<Character, BlockMatcher> getKeyMap() { return keyMap; }
    public char getTriggerChar() { return triggerChar; }
    public int getTriggerX() { return triggerX; }
    public int getTriggerY() { return triggerY; }
    public int getTriggerZ() { return triggerZ; }
    public int getWidth() { return width; }
    public int getHeight() { return height; }
    public int getDepth() { return depth; }
    public List<Cell> getCells() { return cells; }
    public BlockMatcher getTriggerMatcher() { return triggerMatcher; }

    /**
     * 彙整建造此多方塊所需的實體材料總表（自動排除空氣規則）。
     */
    public List<MaterialSummary> computeMaterialSummary() {
        Map<String, BlockMatcher> matcherByKey = new LinkedHashMap<>();
        Map<String, Integer> counts = new LinkedHashMap<>();
        for (Cell cell : cells) {
            if (cell.matcher().isAirRule()) {
                continue;
            }
            String key = cell.matcher().summaryKey();
            matcherByKey.putIfAbsent(key, cell.matcher());
            counts.merge(key, 1, Integer::sum);
        }
        List<MaterialSummary> list = new ArrayList<>(counts.size());
        for (Map.Entry<String, Integer> e : counts.entrySet()) {
            list.add(new MaterialSummary(matcherByKey.get(e.getKey()), e.getValue()));
        }
        return list;
    }

    public static final class Builder {
        private final List<String[]> rawLayers = new ArrayList<>();
        private final Map<Character, BlockMatcher> keyMap = new LinkedHashMap<>();
        private Character triggerChar;

        /**
         * 新增一層平面圖案（由最底層 Y=0 依序往上加；每列由北向南、每字元由西向東）。
         */
        public Builder layer(String... rows) {
            if (rows == null || rows.length == 0) {
                throw new IllegalArgumentException("多方塊結構每一層至少須包含 1 列。");
            }
            rawLayers.add(rows.clone());
            return this;
        }

        public Builder key(char symbol, BlockMatcher matcher) {
            if (symbol == CHAR_IGNORE || symbol == CHAR_MUST_AIR) {
                throw new IllegalArgumentException("字元 '" + symbol + "' 為保留字元，不可覆寫。");
            }
            keyMap.put(symbol, Objects.requireNonNull(matcher, "matcher"));
            return this;
        }

        public Builder trigger(char symbol) {
            this.triggerChar = symbol;
            return this;
        }

        public MultiblockStructure build() {
            if (rawLayers.isEmpty()) {
                throw new IllegalStateException("多方塊結構至少須定義 1 層。");
            }
            if (triggerChar == null) {
                throw new IllegalStateException("多方塊結構必須以 trigger(char) 指定唯一觸發方塊字元。");
            }
            BlockMatcher triggerMatcher = keyMap.get(triggerChar);
            if (triggerMatcher == null) {
                throw new IllegalStateException("觸發方塊字元 '" + triggerChar + "' 尚未透過 key(...) 綁定 BlockMatcher。");
            }

            int height = rawLayers.size();
            int depth = 0;
            int width = 0;
            for (String[] layer : rawLayers) {
                depth = Math.max(depth, layer.length);
                for (String row : layer) {
                    if (row != null) {
                        width = Math.max(width, row.length());
                    }
                }
            }

            if (width <= 0 || depth <= 0 || height <= 0) {
                throw new IllegalStateException("多方塊結構尺寸不可為零。");
            }
            if (width > MAX_DIMENSION || depth > MAX_DIMENSION || height > MAX_DIMENSION
                    || (long) width * depth * height > MAX_VOLUME) {
                throw new IllegalStateException("多方塊結構尺寸超過上限（單邊最大 " + MAX_DIMENSION + " 格）。");
            }

            // 正規化各層每列長度（右側自動以空白補齊）並定位唯一觸發點
            List<String[]> normalizedLayers = new ArrayList<>(height);
            int triggerCount = 0;
            int tX = 0, tY = 0, tZ = 0;

            for (int y = 0; y < height; y++) {
                String[] rawRows = rawLayers.get(y);
                String[] normRows = new String[depth];
                for (int z = 0; z < depth; z++) {
                    String src = (z < rawRows.length && rawRows[z] != null) ? rawRows[z] : "";
                    StringBuilder padded = new StringBuilder(src);
                    while (padded.length() < width) {
                        padded.append(CHAR_IGNORE);
                    }
                    String rowStr = padded.toString();
                    normRows[z] = rowStr;

                    for (int x = 0; x < width; x++) {
                        char ch = rowStr.charAt(x);
                        if (ch == CHAR_IGNORE || ch == CHAR_MUST_AIR) {
                            continue;
                        }
                        if (!keyMap.containsKey(ch)) {
                            throw new IllegalStateException("結構字元 '" + ch + "'（第 " + y + " 層）未定義對應的 BlockMatcher。");
                        }
                        if (ch == triggerChar) {
                            triggerCount++;
                            tX = x;
                            tY = y;
                            tZ = z;
                        }
                    }
                }
                normalizedLayers.add(normRows);
            }

            if (triggerCount != 1) {
                throw new IllegalStateException("觸發方塊字元 '" + triggerChar + "' 在結構中必須剛好出現 1 次（目前出現 " + triggerCount + " 次）。");
            }

            BlockMatcher airMatcher = BlockMatcher.air();
            List<Cell> cells = new ArrayList<>();
            for (int y = 0; y < height; y++) {
                String[] rows = normalizedLayers.get(y);
                for (int z = 0; z < depth; z++) {
                    String row = rows[z];
                    for (int x = 0; x < width; x++) {
                        char ch = row.charAt(x);
                        if (ch == CHAR_IGNORE) {
                            continue;
                        }
                        BlockMatcher m = (ch == CHAR_MUST_AIR) ? airMatcher : keyMap.get(ch);
                        boolean isTrig = (x == tX && y == tY && z == tZ);
                        cells.add(new Cell(ch, y, z, x, x - tX, y - tY, z - tZ, m, isTrig));
                    }
                }
            }

            return new MultiblockStructure(
                    Collections.unmodifiableList(normalizedLayers),
                    Collections.unmodifiableMap(new LinkedHashMap<>(keyMap)),
                    triggerChar,
                    tX, tY, tZ,
                    width, height, depth,
                    Collections.unmodifiableList(cells),
                    triggerMatcher
            );
        }
    }
}
