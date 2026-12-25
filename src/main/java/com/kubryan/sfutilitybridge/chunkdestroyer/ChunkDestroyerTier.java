package com.kubryan.sfutilitybridge.chunkdestroyer;

import org.bukkit.Color;
import org.bukkit.Material;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;

/**
 * 區塊破壞器（Chunk Destroyer）T1～T5 五階定義（全階固定 1×1 區塊，無倍率通膨，專注速度與智慧進階）。
 */
public enum ChunkDestroyerTier {
    T1(
            1,
            "SFU_CHUNK_DESTROYER_T1",
            "SFU_CHUNK_DESTROYER_RIG_T1",
            "&f&lT1 鐵製區塊破壞核心",
            "&f&lT1 鐵製區塊破壞器 &8(5×5×4 多方塊)",
            Material.BLAST_FURNACE,
            Material.IRON_BLOCK,
            "鐵塊",
            Material.POLISHED_DEEPSLATE,
            "磨製深板岩",
            Material.IRON_BARS,
            "鐵柵欄",
            Material.LIGHTNING_ROD,
            "避雷針",
            1,          // 每 10 ticks (0.5s) 1 格 = 2 格/秒
            120,        // 每格耗電 J
            16_384,     // 內建電容 J
            Color.fromRGB(220, 225, 235),
            "整地挖空、27 格輸出槽、基礎雜物虛空、斷點續挖"
    ),
    T2(
            2,
            "SFU_CHUNK_DESTROYER_T2",
            "SFU_CHUNK_DESTROYER_RIG_T2",
            "&6&lT2 黃金區塊破壞核心",
            "&6&lT2 黃金區塊破壞器 &8(5×5×4 多方塊)",
            Material.BLAST_FURNACE,
            Material.GOLD_BLOCK,
            "金塊",
            Material.POLISHED_DEEPSLATE,
            "磨製深板岩",
            Material.IRON_BARS,
            "鐵柵欄",
            Material.LIGHTNING_ROD,
            "避雷針",
            2,          // 4 格/秒
            200,
            32_768,
            Color.fromRGB(255, 200, 50),
            "解鎖「精準採礦（原地換石）」＋「抽乾液體＆邊緣補玻璃防倒灌」"
    ),
    T3(
            3,
            "SFU_CHUNK_DESTROYER_T3",
            "SFU_CHUNK_DESTROYER_RIG_T3",
            "&b&lT3 鑽石區塊破壞核心",
            "&b&lT3 鑽石區塊破壞器 &8(5×5×4 多方塊)",
            Material.BLAST_FURNACE,
            Material.DIAMOND_BLOCK,
            "鑽石塊",
            Material.POLISHED_BLACKSTONE_BRICKS,
            "磨製黑石磚",
            Material.IRON_BARS,
            "鐵柵欄",
            Material.LIGHTNING_ROD,
            "避雷針",
            4,          // 8 格/秒
            320,
            65_536,
            Color.fromRGB(55, 230, 245),
            "解鎖「自訂起迄 Y 層」＋「絲綢之觸切換」＋「自動推送箱子／簡易儲物網路」"
    ),
    T4(
            4,
            "SFU_CHUNK_DESTROYER_T4",
            "SFU_CHUNK_DESTROYER_RIG_T4",
            "&5&lT4 黑曜石區塊破壞核心",
            "&5&lT4 黑曜石區塊破壞器 &8(5×5×4 多方塊)",
            Material.BLAST_FURNACE,
            Material.CRYING_OBSIDIAN,
            "哭泣的黑曜石",
            Material.POLISHED_BLACKSTONE_BRICKS,
            "磨製黑石磚",
            Material.END_ROD,
            "終界燭",
            Material.LIGHTNING_ROD,
            "避雷針",
            8,          // 16 格/秒
            500,
            131_072,
            Color.fromRGB(185, 70, 255),
            "解鎖「自訂雜物過濾白／黑名單」＋「精準模式自訂額外採集目標」"
    ),
    T5(
            5,
            "SFU_CHUNK_DESTROYER_T5",
            "SFU_CHUNK_DESTROYER_RIG_T5",
            "&3&lT5 獄髓幽匿終局破壞核心",
            "&3&lT5 獄髓幽匿區塊破壞器 &8(5×5×4 多方塊)",
            Material.BLAST_FURNACE,
            Material.NETHERITE_BLOCK,
            "獄髓塊",
            Material.POLISHED_BLACKSTONE_BRICKS,
            "磨製黑石磚",
            Material.END_ROD,
            "終界燭",
            Material.SCULK_CATALYST,
            "幽匿催化劑",
            16,         // 32 格/秒
            800,
            262_144,
            Color.fromRGB(0, 255, 215),
            "解鎖「內建本區塊自動加載（僅 1 塊，停機即釋放）」＋最高挖掘速率"
    );

    private final int level;
    private final String coreItemId;
    private final String multiblockItemId;
    private final String coreDisplayName;
    private final String rigDisplayName;
    private final Material coreBlockMaterial;
    private final Material pillarMaterial;
    private final String pillarLabel;
    private final Material frameMaterial;
    private final String frameLabel;
    private final Material trussMaterial;
    private final String trussLabel;
    private final Material capMaterial;
    private final String capLabel;
    private final int defaultBlocksPerBatch;
    private final int defaultEnergyPerBlock;
    private final int defaultCapacity;
    private final Color beamColor;
    private final String unlockSummary;

    ChunkDestroyerTier(
            int level,
            String coreItemId,
            String multiblockItemId,
            String coreDisplayName,
            String rigDisplayName,
            Material coreBlockMaterial,
            Material pillarMaterial,
            String pillarLabel,
            Material frameMaterial,
            String frameLabel,
            Material trussMaterial,
            String trussLabel,
            Material capMaterial,
            String capLabel,
            int defaultBlocksPerBatch,
            int defaultEnergyPerBlock,
            int defaultCapacity,
            Color beamColor,
            String unlockSummary
    ) {
        this.level = level;
        this.coreItemId = coreItemId;
        this.multiblockItemId = multiblockItemId;
        this.coreDisplayName = coreDisplayName;
        this.rigDisplayName = rigDisplayName;
        this.coreBlockMaterial = coreBlockMaterial;
        this.pillarMaterial = pillarMaterial;
        this.pillarLabel = pillarLabel;
        this.frameMaterial = frameMaterial;
        this.frameLabel = frameLabel;
        this.trussMaterial = trussMaterial;
        this.trussLabel = trussLabel;
        this.capMaterial = capMaterial;
        this.capLabel = capLabel;
        this.defaultBlocksPerBatch = defaultBlocksPerBatch;
        this.defaultEnergyPerBlock = defaultEnergyPerBlock;
        this.defaultCapacity = defaultCapacity;
        this.beamColor = beamColor;
        this.unlockSummary = unlockSummary;
    }

    public int level() { return level; }
    public String coreItemId() { return coreItemId; }
    public String multiblockItemId() { return multiblockItemId; }
    public String coreDisplayName() { return coreDisplayName; }
    public String rigDisplayName() { return rigDisplayName; }
    public Material coreBlockMaterial() { return coreBlockMaterial; }
    public Material pillarMaterial() { return pillarMaterial; }
    public String pillarLabel() { return pillarLabel; }
    public Material frameMaterial() { return frameMaterial; }
    public String frameLabel() { return frameLabel; }
    public Material trussMaterial() { return trussMaterial; }
    public String trussLabel() { return trussLabel; }
    public Material capMaterial() { return capMaterial; }
    public String capLabel() { return capLabel; }
    public int defaultBlocksPerBatch() { return defaultBlocksPerBatch; }
    public int defaultBlocksPerSecond() { return defaultBlocksPerBatch * 2; }
    public int defaultEnergyPerBlock() { return defaultEnergyPerBlock; }
    public int defaultCapacity() { return defaultCapacity; }
    public Color beamColor() { return beamColor; }
    public String unlockSummary() { return unlockSummary; }

    public boolean supportsOreOnlyMode() { return level >= 2; }
    public boolean supportsLiquidDrain() { return level >= 2; }
    public boolean supportsCustomYRange() { return level >= 3; }
    public boolean supportsSilkTouch() { return level >= 3; }
    public boolean supportsExternalPush() { return level >= 3; }
    public boolean supportsCustomFilter() { return level >= 4; }
    public boolean supportsSelfChunkLoading() { return level >= 5; }

    public static @Nullable ChunkDestroyerTier fromLevel(int lvl) {
        for (ChunkDestroyerTier t : values()) {
            if (t.level == lvl) {
                return t;
            }
        }
        return null;
    }

    public static @Nullable ChunkDestroyerTier fromCoreItemId(@Nullable String id) {
        if (id == null || id.isBlank()) {
            return null;
        }
        String upper = id.trim().toUpperCase(Locale.ROOT);
        for (ChunkDestroyerTier t : values()) {
            if (t.coreItemId.equals(upper)) {
                return t;
            }
        }
        return null;
    }
}
