package com.kubryan.sfutilitybridge.crusher;

import com.kubryan.sfutilitybridge.crusher.CrushingMillModels.CrushingMode;
import org.bukkit.Material;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 巨型雙齒輪粉碎磨坊純邏輯配方、倍率、耗電、壓縮圓石貪婪退款與反循環守衛引擎（零 Bukkit Registry 靜態依賴，支援離線 JUnit 5 完整測試）。
 * <ul>
 *     <li>100% 尊重 Slimefun4 原版礦石倍率（{@code *_ORE = 2×}、{@code RAW_* = 1×}）。</li>
 *     <li>100% 還原 Slimefun4 洗礦機同步產出 {@code STONE_CHUNK} 與高溫電弧燒結 {@code GOLD_4K}／{@code COPPER_INGOT}。</li>
 *     <li>磁力分選芯暴擊嚴格限縮於原版礦、Slimefun 九大礦業主線與 {@code SlimefunOreChunks}，絕不對終局稀有擴充或成品翻倍防刷物。</li>
 * </ul>
 */
public final class CrushingRecipeCatalog {

    public static final int BASE_BATCH_SIZE = 4;
    public static final int OVERCLOCK_BATCH_SIZE = 12;

    public static final String SF_SIFTED_ORE = "SIFTED_ORE";
    public static final String SF_STONE_CHUNK = "STONE_CHUNK";

    public static final List<String> NINE_SLIMEFUN_DUSTS = List.of(
            "IRON_DUST",
            "GOLD_DUST",
            "COPPER_DUST",
            "TIN_DUST",
            "SILVER_DUST",
            "LEAD_DUST",
            "ALUMINUM_DUST",
            "ZINC_DUST",
            "MAGNESIUM_DUST"
    );

    /**
     * 高溫電弧燒結模塊內建對照：100% 貼合 Slimefun4 冶煉爐產物（鐵→原版鐵錠、金→4K金錠、銅→黏液銅錠、其餘六金屬→對應 Slimefun 錠）。
     */
    private static final Map<String, OutputToken> BUILTIN_DUST_TO_INGOT = Map.of(
            "IRON_DUST", OutputToken.vanilla(Material.IRON_INGOT, 1),
            "GOLD_DUST", OutputToken.slimefun("GOLD_4K", 1),
            "COPPER_DUST", OutputToken.slimefun("COPPER_INGOT", 1),
            "TIN_DUST", OutputToken.slimefun("TIN_INGOT", 1),
            "SILVER_DUST", OutputToken.slimefun("SILVER_INGOT", 1),
            "LEAD_DUST", OutputToken.slimefun("LEAD_INGOT", 1),
            "ALUMINUM_DUST", OutputToken.slimefun("ALUMINUM_INGOT", 1),
            "ZINC_DUST", OutputToken.slimefun("ZINC_INGOT", 1),
            "MAGNESIUM_DUST", OutputToken.slimefun("MAGNESIUM_INGOT", 1)
    );

    private CrushingRecipeCatalog() {
    }

    /** 跨原版／Slimefun 物品標準化鍵值（例如 {@code VANILLA:COBBLESTONE} 或 {@code SF:SIFTED_ORE}） */
    public static String toTokenKey(@Nullable String slimefunId, @Nullable Material vanillaMat) {
        if (slimefunId != null && !slimefunId.isBlank()) {
            return "SF:" + slimefunId.trim().toUpperCase(Locale.ROOT);
        }
        if (vanillaMat != null && vanillaMat != Material.AIR
                && vanillaMat != Material.CAVE_AIR && vanillaMat != Material.VOID_AIR) {
            return "VANILLA:" + vanillaMat.name();
        }
        return "";
    }

    public record OutputToken(
            @Nullable String slimefunId,
            @Nullable Material vanillaMaterial,
            int amount
    ) {
        public static OutputToken vanilla(Material mat, int amount) {
            return new OutputToken(null, mat, Math.max(1, amount));
        }

        public static OutputToken slimefun(String sfId, int amount) {
            return new OutputToken(sfId.trim().toUpperCase(Locale.ROOT), null, Math.max(1, amount));
        }

        public String key() {
            return toTokenKey(slimefunId, vanillaMaterial);
        }

        public OutputToken withAmount(int newAmount) {
            return new OutputToken(slimefunId, vanillaMaterial, Math.max(1, newAmount));
        }
    }

    /**
     * 動態從 Slimefun Registry 掃描匯入的單格安全擴充配方。
     */
    public record DynamicAddonRecipe(
            String inputKey,
            int inputAmount,
            OutputToken output,
            String sourceAddonName,
            boolean isGrindStone,
            boolean fortuneEligible
    ) {
    }

    /**
     * 壓縮圓石階級定義（依真實倍率排序，用於一條龍進料分批佇列與拆機貪婪打包退款）。
     */
    public record CompressedTier(
            String slimefunId,
            int cobbleMultiplier
    ) {
    }

    public record RepackEntry(
            @Nullable String slimefunId,
            @Nullable Material vanillaMaterial,
            int count
    ) {
    }

    /**
     * 單次單單位輸入的解析結果。
     */
    public record ResolvedCrush(
            List<OutputToken> outputs,
            boolean fortuneEligible,
            boolean randomNineMetalDust,
            boolean emitStoneChunk,
            boolean canApplySmelter
    ) {
    }

    // ==================== 能量、批次與轉速數學 ====================

    public static int computeBatchSize(boolean hasOverclock) {
        return hasOverclock ? OVERCLOCK_BATCH_SIZE : BASE_BATCH_SIZE;
    }

    public static int computeEnergyPerUnit(
            CrushingMode mode,
            boolean hasOverclock,
            boolean hasFortune,
            boolean hasSmelter,
            double configMultiplier
    ) {
        double e = (mode != null ? mode : CrushingMode.SINGLE_STAGE).baseEnergyPerUnit();
        if (hasOverclock) e *= 2.0;
        if (hasFortune) e *= 1.25;
        if (hasSmelter) e *= 1.40;
        e *= Math.clamp(configMultiplier, 0.25, 4.0);
        return Math.max(8, (int) Math.round(e));
    }

    public static float computeAngularStepRadPer2Ticks(boolean activeCrushing, boolean idlePowered, boolean hasOverclock) {
        if (!activeCrushing && !idlePowered) {
            return 0.0f;
        }
        if (!activeCrushing) {
            // 有電待命：優雅低速空轉
            return hasOverclock ? 0.055f : 0.035f;
        }
        // 高速咬合粉碎
        return hasOverclock ? 0.34f : 0.20f;
    }

    // ==================== 反循環／防刷物動態配方過濾器 ====================

    /**
     * 判斷某項 Slimefun 擴充輸入是否屬於允許套用「磁力分選芯暴擊」的礦業白名單（僅限 {@code SlimefunOreChunks} 礦塊，嚴格排除太空／終局稀有擴充）。
     */
    public static boolean isAddonFortuneEligible(@Nullable String addonName, @Nullable String inputSfId) {
        if (addonName != null && addonName.toLowerCase(Locale.ROOT).contains("orechunk")) {
            return true;
        }
        return inputSfId != null && inputSfId.toUpperCase(Locale.ROOT).endsWith("_ORE_CHUNK");
    }

    /**
     * 過濾動態掃描出的擴充配方：
     * <ol>
     *     <li>拒絕空鍵、自循環（{@code A → A}）與服主黑名單項目。</li>
     *     <li>斬斷雙向循環配方（若同時存在 {@code A → B} 與 {@code B → A}，兩者皆排除以杜絕來回刷暴擊漏洞）。</li>
     *     <li>保留 {@code COBBLESTONE} 與 {@code GRAVEL} 的核心主線優先權，防止 {@code GRAVEL → DIRT} 覆蓋篩礦路線。</li>
     * </ol>
     */
    public static Map<String, DynamicAddonRecipe> filterSafeDynamicRecipes(
            List<DynamicAddonRecipe> rawCandidates,
            Set<String> disabledInputOrOutputIds
    ) {
        if (rawCandidates == null || rawCandidates.isEmpty()) {
            return Map.of();
        }
        Set<String> blacklist = new HashSet<>();
        if (disabledInputOrOutputIds != null) {
            for (String s : disabledInputOrOutputIds) {
                if (s != null && !s.isBlank()) {
                    blacklist.add(s.trim().toUpperCase(Locale.ROOT));
                }
            }
        }

        // 第一步：初篩單格合法配方並建立有向邊集合
        List<DynamicAddonRecipe> stage1 = new ArrayList<>();
        Map<String, Set<String>> edges = new HashMap<>();
        for (DynamicAddonRecipe r : rawCandidates) {
            if (r == null || r.inputKey() == null || r.inputKey().isBlank() || r.output() == null) continue;
            if (r.inputAmount() != 1) continue;
            String outKey = r.output().key();
            if (outKey.isBlank() || r.inputKey().equals(outKey)) continue;
            if (isProtectedCoreMineralInput(r.inputKey())) continue;
            if (isBlacklisted(r.inputKey(), blacklist) || isBlacklisted(outKey, blacklist)) continue;
            stage1.add(r);
            edges.computeIfAbsent(r.inputKey(), k -> new HashSet<>()).add(outKey);
        }

        // 第二步：斬斷雙向 2-cycle（A→B 且 B→A）
        Map<String, DynamicAddonRecipe> safe = new LinkedHashMap<>();
        for (DynamicAddonRecipe r : stage1) {
            String inKey = r.inputKey();
            String outKey = r.output().key();
            Set<String> reverseTargets = edges.get(outKey);
            if (reverseTargets != null && reverseTargets.contains(inKey)) {
                continue;
            }
            safe.putIfAbsent(inKey, r);
        }
        return safe;
    }

    private static boolean isProtectedCoreMineralInput(String key) {
        // 保護本機組的核心圓石／礫石／篩礦與原版金屬礦石主線，不被擴充或 GRIND_STONE 的 GRAVEL→DIRT 搶佔
        return "VANILLA:COBBLESTONE".equals(key)
                || "VANILLA:COBBLED_DEEPSLATE".equals(key)
                || "VANILLA:GRAVEL".equals(key)
                || "SF:SIFTED_ORE".equals(key);
    }

    private static boolean isBlacklisted(String tokenKey, Set<String> upperBlacklist) {
        if (upperBlacklist.isEmpty()) return false;
        if (upperBlacklist.contains(tokenKey)) return true;
        int colon = tokenKey.indexOf(':');
        if (colon >= 0 && upperBlacklist.contains(tokenKey.substring(colon + 1))) {
            return true;
        }
        return false;
    }

    // ==================== 壓縮圓石貪婪打包無損退款 ====================

    /**
     * 拆機時將剩餘 {@code pendingCobbleQueue} 優先貪婪折算回最高階可用壓縮圓石，剩餘零頭才退普通圓石，
     * 確保 100% 零吃料且絕不因萬顆普通圓石掉落卡爆伺服器。
     */
    public static List<RepackEntry> repackCompressedQueue(long remainingCobble, List<CompressedTier> availableTiers) {
        List<RepackEntry> result = new ArrayList<>();
        if (remainingCobble <= 0L) {
            return result;
        }
        long left = remainingCobble;
        if (availableTiers != null && !availableTiers.isEmpty()) {
            List<CompressedTier> sorted = new ArrayList<>(availableTiers);
            sorted.sort(Comparator.comparingInt(CompressedTier::cobbleMultiplier).reversed());
            for (CompressedTier tier : sorted) {
                if (tier.cobbleMultiplier() <= 1 || tier.slimefunId() == null || tier.slimefunId().isBlank()) {
                    continue;
                }
                long cnt = left / tier.cobbleMultiplier();
                if (cnt > 0L) {
                    result.add(new RepackEntry(tier.slimefunId(), null, (int) Math.min(Integer.MAX_VALUE, cnt)));
                    left %= tier.cobbleMultiplier();
                }
            }
        }
        if (left > 0L) {
            result.add(new RepackEntry(null, Material.COBBLESTONE, (int) Math.min(Integer.MAX_VALUE, left)));
        }
        return result;
    }

    // ==================== 高溫電弧燒結解析 ====================

    /**
     * 查詢金屬礦粉對應的燒結金屬錠（優先內建 Slimefun 九大金屬規則，再查擴充單格 1:1 燒煉表）。
     */
    public static @Nullable OutputToken resolveSmeltedIngot(
            OutputToken produced,
            @Nullable Map<String, OutputToken> dynamicDustToIngot
    ) {
        if (produced == null || produced.slimefunId() == null) {
            return null;
        }
        String sfId = produced.slimefunId().toUpperCase(Locale.ROOT);
        OutputToken builtin = BUILTIN_DUST_TO_INGOT.get(sfId);
        if (builtin != null) {
            return builtin.withAmount(produced.amount());
        }
        if (dynamicDustToIngot != null) {
            OutputToken ext = dynamicDustToIngot.get(sfId);
            if (ext != null) {
                return ext.withAmount(produced.amount() * ext.amount());
            }
        }
        return null;
    }

    // ==================== 統一粉碎配方查詢（支援 3 模式＋擴充橋接） ====================

    public static @Nullable ResolvedCrush resolveRecipe(
            @Nullable String inputSfId,
            @Nullable Material inputMat,
            CrushingMode mode,
            @Nullable Map<String, DynamicAddonRecipe> dynamicOreCrusher,
            @Nullable Map<String, DynamicAddonRecipe> dynamicGrindStone
    ) {
        String key = toTokenKey(inputSfId, inputMat);
        if (key.isBlank()) {
            return null;
        }
        CrushingMode safeMode = (mode != null) ? mode : CrushingMode.SINGLE_STAGE;

        // 1. 篩礦（所有模式皆支援：完整還原 Slimefun 洗礦機產出九大礦粉＋STONE_CHUNK）
        if ("SF:SIFTED_ORE".equals(key)) {
            return new ResolvedCrush(List.of(), true, true, true, true);
        }

        // 2. 圓石／深板岩／花崗閃長安山岩／礫石：依模式走「單步」或「一條龍直出礦粉」
        if (inputSfId == null && inputMat != null) {
            if (isPipelineStone(inputMat)) {
                if (safeMode == CrushingMode.ORE_PIPELINE) {
                    return new ResolvedCrush(List.of(), true, true, true, true);
                }
                return new ResolvedCrush(List.of(OutputToken.vanilla(Material.GRAVEL, 1)), false, false, false, false);
            }
            if (inputMat == Material.GRAVEL) {
                if (safeMode == CrushingMode.ORE_PIPELINE) {
                    return new ResolvedCrush(List.of(), true, true, true, true);
                }
                return new ResolvedCrush(List.of(OutputToken.slimefun(SF_SIFTED_ORE, 1)), true, false, false, false);
            }

            // 3. 原版礦石方塊與粗礦（100% 尊重 Slimefun4 原版倍率：*_ORE = 2×、RAW_* = 1×）
            ResolvedCrush vanillaOre = resolveVanillaOreRecipe(inputMat);
            if (vanillaOre != null) {
                return vanillaOre;
            }

            // 4. 常見原版石材粉碎（所有模式）
            ResolvedCrush stoneCrush = resolveCommonStoneCrush(inputMat);
            if (stoneCrush != null) {
                return stoneCrush;
            }
        }

        // 5. 動態匯入之全服擴充 ORE_CRUSHER 單格配方（全模式皆支援，含 SlimefunOreChunks / Galactifun / DynaTech 等）
        if (dynamicOreCrusher != null) {
            DynamicAddonRecipe dyn = dynamicOreCrusher.get(key);
            if (dyn != null) {
                return new ResolvedCrush(List.of(dyn.output()), dyn.fortuneEligible(), false, false, true);
            }
        }

        // 6. 綜合精工模式（ALL_IN_ONE）：原版高倍率批量精工 ＋ 全服擴充 GRIND_STONE 研磨配方
        if (safeMode == CrushingMode.ALL_IN_ONE) {
            if (inputSfId == null && inputMat != null) {
                ResolvedCrush craft = resolveVanillaUtilityGrind(inputMat);
                if (craft != null) {
                    return craft;
                }
            }
            if (dynamicGrindStone != null) {
                DynamicAddonRecipe dynGrind = dynamicGrindStone.get(key);
                if (dynGrind != null) {
                    return new ResolvedCrush(List.of(dynGrind.output()), false, false, false, false);
                }
            }
        }

        return null;
    }

    public static boolean isPipelineStone(@Nullable Material mat) {
        return mat == Material.COBBLESTONE
                || mat == Material.COBBLED_DEEPSLATE
                || mat == Material.GRANITE
                || mat == Material.DIORITE
                || mat == Material.ANDESITE;
    }

    private static @Nullable ResolvedCrush resolveVanillaOreRecipe(Material mat) {
        return switch (mat) {
            // Slimefun4 原版礦石粉碎機標準倍率：礦石方塊 2×、粗礦 1×
            case IRON_ORE, DEEPSLATE_IRON_ORE ->
                    new ResolvedCrush(List.of(OutputToken.slimefun("IRON_DUST", 2)), true, false, false, true);
            case GOLD_ORE, DEEPSLATE_GOLD_ORE ->
                    new ResolvedCrush(List.of(OutputToken.slimefun("GOLD_DUST", 2)), true, false, false, true);
            case NETHER_GOLD_ORE ->
                    new ResolvedCrush(List.of(OutputToken.slimefun("GOLD_DUST", 1)), true, false, false, true);
            case COPPER_ORE, DEEPSLATE_COPPER_ORE ->
                    new ResolvedCrush(List.of(OutputToken.slimefun("COPPER_DUST", 2)), true, false, false, true);
            case RAW_IRON ->
                    new ResolvedCrush(List.of(OutputToken.slimefun("IRON_DUST", 1)), true, false, false, true);
            case RAW_GOLD ->
                    new ResolvedCrush(List.of(OutputToken.slimefun("GOLD_DUST", 1)), true, false, false, true);
            case RAW_COPPER ->
                    new ResolvedCrush(List.of(OutputToken.slimefun("COPPER_DUST", 1)), true, false, false, true);
            case COAL_ORE, DEEPSLATE_COAL_ORE ->
                    new ResolvedCrush(List.of(OutputToken.vanilla(Material.COAL, 2)), true, false, false, false);
            case LAPIS_ORE, DEEPSLATE_LAPIS_ORE ->
                    new ResolvedCrush(List.of(OutputToken.vanilla(Material.LAPIS_LAZULI, 7)), true, false, false, false);
            case REDSTONE_ORE, DEEPSLATE_REDSTONE_ORE ->
                    new ResolvedCrush(List.of(OutputToken.vanilla(Material.REDSTONE, 6)), true, false, false, false);
            case DIAMOND_ORE, DEEPSLATE_DIAMOND_ORE ->
                    new ResolvedCrush(List.of(OutputToken.vanilla(Material.DIAMOND, 2)), true, false, false, false);
            case EMERALD_ORE, DEEPSLATE_EMERALD_ORE ->
                    new ResolvedCrush(List.of(OutputToken.vanilla(Material.EMERALD, 2)), true, false, false, false);
            case NETHER_QUARTZ_ORE ->
                    new ResolvedCrush(List.of(OutputToken.vanilla(Material.QUARTZ, 2)), true, false, false, false);
            default -> null;
        };
    }

    private static @Nullable ResolvedCrush resolveCommonStoneCrush(Material mat) {
        return switch (mat) {
            case SANDSTONE, CHISELED_SANDSTONE, CUT_SANDSTONE, SMOOTH_SANDSTONE ->
                    new ResolvedCrush(List.of(OutputToken.vanilla(Material.SAND, 4)), false, false, false, false);
            case RED_SANDSTONE, CHISELED_RED_SANDSTONE, CUT_RED_SANDSTONE, SMOOTH_RED_SANDSTONE ->
                    new ResolvedCrush(List.of(OutputToken.vanilla(Material.RED_SAND, 4)), false, false, false, false);
            case QUARTZ_BLOCK, CHISELED_QUARTZ_BLOCK, QUARTZ_PILLAR, SMOOTH_QUARTZ ->
                    new ResolvedCrush(List.of(OutputToken.vanilla(Material.QUARTZ, 4)), false, false, false, false);
            case GLOWSTONE ->
                    new ResolvedCrush(List.of(OutputToken.vanilla(Material.GLOWSTONE_DUST, 4)), false, false, false, false);
            case AMETHYST_BLOCK ->
                    new ResolvedCrush(List.of(OutputToken.vanilla(Material.AMETHYST_SHARD, 4)), false, false, false, false);
            case CLAY ->
                    new ResolvedCrush(List.of(OutputToken.vanilla(Material.CLAY_BALL, 4)), false, false, false, false);
            case NETHERRACK ->
                    new ResolvedCrush(List.of(OutputToken.slimefun("SULFATE", 1)), false, false, false, false);
            default -> null;
        };
    }

    private static @Nullable ResolvedCrush resolveVanillaUtilityGrind(Material mat) {
        String name = mat.name();
        if (name.endsWith("_WOOL")) {
            return new ResolvedCrush(List.of(OutputToken.vanilla(Material.STRING, 4)), false, false, false, false);
        }
        Material planks = logToPlanks(mat);
        if (planks != null) {
            return new ResolvedCrush(List.of(OutputToken.vanilla(planks, 6)), false, false, false, false);
        }
        return switch (mat) {
            case BONE -> new ResolvedCrush(List.of(OutputToken.vanilla(Material.BONE_MEAL, 5)), false, false, false, false);
            case BONE_BLOCK -> new ResolvedCrush(List.of(OutputToken.vanilla(Material.BONE_MEAL, 12)), false, false, false, false);
            case BLAZE_ROD -> new ResolvedCrush(List.of(OutputToken.vanilla(Material.BLAZE_POWDER, 3)), false, false, false, false);
            case SUGAR_CANE -> new ResolvedCrush(List.of(OutputToken.vanilla(Material.SUGAR, 3)), false, false, false, false);
            case PRISMARINE -> new ResolvedCrush(List.of(OutputToken.vanilla(Material.PRISMARINE_SHARD, 4)), false, false, false, false);
            case SEA_LANTERN -> new ResolvedCrush(List.of(
                    OutputToken.vanilla(Material.PRISMARINE_SHARD, 4),
                    OutputToken.vanilla(Material.PRISMARINE_CRYSTALS, 5)
            ), false, false, false, false);
            case WHEAT -> new ResolvedCrush(List.of(OutputToken.slimefun("WHEAT_FLOUR", 1)), false, false, false, false);
            default -> null;
        };
    }

    private static @Nullable Material logToPlanks(Material log) {
        return switch (log) {
            case OAK_LOG, STRIPPED_OAK_LOG, OAK_WOOD -> Material.OAK_PLANKS;
            case SPRUCE_LOG, STRIPPED_SPRUCE_LOG, SPRUCE_WOOD -> Material.SPRUCE_PLANKS;
            case BIRCH_LOG, STRIPPED_BIRCH_LOG, BIRCH_WOOD -> Material.BIRCH_PLANKS;
            case JUNGLE_LOG, STRIPPED_JUNGLE_LOG, JUNGLE_WOOD -> Material.JUNGLE_PLANKS;
            case ACACIA_LOG, STRIPPED_ACACIA_LOG, ACACIA_WOOD -> Material.ACACIA_PLANKS;
            case DARK_OAK_LOG, STRIPPED_DARK_OAK_LOG, DARK_OAK_WOOD -> Material.DARK_OAK_PLANKS;
            case CHERRY_LOG, STRIPPED_CHERRY_LOG, CHERRY_WOOD -> Material.CHERRY_PLANKS;
            case MANGROVE_LOG, STRIPPED_MANGROVE_LOG, MANGROVE_WOOD -> Material.MANGROVE_PLANKS;
            case CRIMSON_STEM, STRIPPED_CRIMSON_STEM -> Material.CRIMSON_PLANKS;
            case WARPED_STEM, STRIPPED_WARPED_STEM -> Material.WARPED_PLANKS;
            case BAMBOO_BLOCK, STRIPPED_BAMBOO_BLOCK -> Material.BAMBOO_PLANKS;
            case PALE_OAK_LOG, STRIPPED_PALE_OAK_LOG, PALE_OAK_WOOD -> Material.matchMaterial("PALE_OAK_PLANKS");
            default -> null;
        };
    }

    /**
     * 實際滾動計算 1 單位粉碎的最終產物清單（套用磁力分選芯與高溫電弧燒結模塊）。
     */
    public static List<OutputToken> rollOutputsForSingleUnit(
            ResolvedCrush recipe,
            boolean hasFortune,
            boolean hasSmelter,
            @Nullable Map<String, OutputToken> dynamicDustToIngot,
            ThreadLocalRandom rng
    ) {
        List<OutputToken> produced = new ArrayList<>();

        if (recipe.randomNineMetalDust()) {
            String dustId = NINE_SLIMEFUN_DUSTS.get(rng.nextInt(NINE_SLIMEFUN_DUSTS.size()));
            int qty = 1;
            if (hasFortune && recipe.fortuneEligible() && rng.nextDouble() < 0.30) {
                qty++;
            }
            produced.add(OutputToken.slimefun(dustId, qty));
            if (recipe.emitStoneChunk()) {
                produced.add(OutputToken.slimefun(SF_STONE_CHUNK, 1));
            }
        } else {
            for (OutputToken base : recipe.outputs()) {
                int qty = base.amount();
                if (hasFortune && recipe.fortuneEligible() && rng.nextDouble() < 0.35) {
                    qty++;
                }
                produced.add(base.withAmount(qty));
            }
        }

        if (!hasSmelter || !recipe.canApplySmelter()) {
            return produced;
        }

        List<OutputToken> smelted = new ArrayList<>(produced.size());
        for (OutputToken token : produced) {
            OutputToken ingot = resolveSmeltedIngot(token, dynamicDustToIngot);
            smelted.add(ingot != null ? ingot : token);
        }
        return smelted;
    }
}
