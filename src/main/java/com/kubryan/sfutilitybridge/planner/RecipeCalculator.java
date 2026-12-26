package com.kubryan.sfutilitybridge.planner;

import io.github.thebusybiscuit.slimefun4.api.items.SlimefunItem;
import io.github.thebusybiscuit.slimefun4.api.recipes.RecipeType;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

/**
 * 獨立的 Slimefun 配方拆解與智慧庫存扣除計算引擎（不依賴任何 GUI）。
 * <ul>
 *     <li>支援直接材料與基礎材料兩種模式。</li>
 *     <li>支援配方單批多產出換算批次，相同材料先合併後取整。</li>
 *     <li>基礎材料模式以「波次彙總」方式智慧扣除玩家背包已有中間產物，同一份庫存只扣一次且重複利用批次餘數。</li>
 *     <li>無法可靠拆解或出現循環配方時安全停止並標記「無法拆解」，絕不無窮遞迴或猜測配方。</li>
 * </ul>
 */
public final class RecipeCalculator {

    public static final int MIN_TARGET_AMOUNT = 1;
    public static final int MAX_TARGET_AMOUNT = 10000;
    private static final int MAX_EXPANSION_WAVES = 24;

    private static final Set<String> NON_CRAFTABLE_RECIPE_KEYS = Set.of(
            "null", "mob_drop", "geo_miner", "gold_pan", "multiblock",
            "barter_drop", "ore_washer", "ancient_altar_drop", "loot", "world_gen"
    );

    private RecipeCalculator() {
    }

    /**
     * 掃描玩家主背包與快捷欄（0..35）的物品數量（不讀取裝備、終界箱或附近箱子，唯讀不修改）。
     */
    public static Map<MaterialKey, Long> scanPlayerInventory(Player player) {
        Map<MaterialKey, Long> counts = new HashMap<>();
        if (player == null) {
            return counts;
        }
        Inventory inv = player.getInventory();
        for (int slot = 0; slot < 36; slot++) {
            ItemStack stack = inv.getItem(slot);
            if (stack == null || stack.getType().isAir() || stack.getAmount() <= 0) {
                continue;
            }
            MaterialKey key = MaterialKey.fromItemStack(stack);
            if (key != null) {
                counts.merge(key, (long) stack.getAmount(), Long::sum);
            }
        }
        return counts;
    }

    public static PlannerModels.PlanResult calculate(
            SlimefunItem target,
            int rawAmount,
            PlannerModels.PlanMode mode,
            Map<MaterialKey, Long> inventorySnapshot,
            Function<SlimefunItem, PlannerModels.ResearchStatus> researchResolver
    ) {
        return calculate(target, rawAmount, mode, inventorySnapshot, researchResolver, null);
    }

    public static PlannerModels.PlanResult calculate(
            SlimefunItem target,
            int rawAmount,
            PlannerModels.PlanMode mode,
            Map<MaterialKey, Long> inventorySnapshot,
            Function<SlimefunItem, PlannerModels.ResearchStatus> researchResolver,
            Function<MaterialKey, List<MaterialKey>> equivalentsResolver
    ) {
        int amount = Math.clamp(rawAmount, MIN_TARGET_AMOUNT, MAX_TARGET_AMOUNT);
        String targetId = target.getId();
        String targetName = MaterialKey.stripColors(target.getItemName());
        PlannerModels.ResearchStatus targetResearch = researchResolver.apply(target);

        ParsedRecipe rootRecipe = parseRecipe(target);
        if (!rootRecipe.valid()) {
            return new PlannerModels.PlanResult(
                    targetId,
                    targetName,
                    amount,
                    mode,
                    true,
                    rootRecipe.unresolvableReason(),
                    targetResearch,
                    List.of(),
                    Map.of()
            );
        }

        long rootBatches = ceilDiv(amount, rootRecipe.outputAmount());
        Map<MaterialKey, Long> initialDemands = new LinkedHashMap<>();
        for (Map.Entry<MaterialKey, Long> ing : rootRecipe.ingredients().entrySet()) {
            initialDemands.merge(ing.getKey(), safeMul(ing.getValue(), rootBatches), Long::sum);
        }

        if (mode == PlannerModels.PlanMode.DIRECT) {
            List<PlannerModels.MaterialLine> lines = buildMaterialLines(
                    initialDemands,
                    new HashMap<>(inventorySnapshot),
                    Map.of(),
                    researchResolver,
                    equivalentsResolver
            );
            return new PlannerModels.PlanResult(
                    targetId, targetName, amount, mode,
                    false, null, targetResearch,
                    lines, Map.of()
            );
        }

        // ==================== 基礎材料模式（波次彙總＋智慧單次扣除中間產物） ====================
        Map<MaterialKey, Long> remainingInventory = new HashMap<>(inventorySnapshot);
        Map<MaterialKey, Long> deductedIntermediates = new LinkedHashMap<>();
        Map<MaterialKey, Long> surplusOutputs = new HashMap<>();
        Map<MaterialKey, String> unresolvableReasons = new HashMap<>();
        Map<MaterialKey, Long> currentDemands = new LinkedHashMap<>(initialDemands);

        // 防止目標本身或中途出現循環配方
        Set<String> expandedIds = new HashSet<>();
        expandedIds.add(targetId.toUpperCase(Locale.ROOT));

        for (int wave = 0; wave < MAX_EXPANSION_WAVES; wave++) {
            Map<MaterialKey, Long> nextDemands = new LinkedHashMap<>();
            boolean expandedAny = false;

            for (Map.Entry<MaterialKey, Long> entry : currentDemands.entrySet()) {
                MaterialKey key = entry.getKey();
                long demand = entry.getValue();
                if (demand <= 0L) {
                    continue;
                }

                // 原版物品直接視為基礎材料
                if (!key.isSlimefun()) {
                    nextDemands.merge(key, demand, Long::sum);
                    continue;
                }

                // 已標記無法拆解則直接保留
                if (unresolvableReasons.containsKey(key)) {
                    nextDemands.merge(key, demand, Long::sum);
                    continue;
                }

                SlimefunItem sf = key.resolveSlimefunItem();
                if (sf == null) {
                    unresolvableReasons.put(key, "物品不存在或擴充未載入");
                    nextDemands.merge(key, demand, Long::sum);
                    continue;
                }

                ParsedRecipe subRecipe = parseRecipe(sf);
                if (!subRecipe.valid()) {
                    unresolvableReasons.put(key, subRecipe.unresolvableReason());
                    nextDemands.merge(key, demand, Long::sum);
                    continue;
                }

                // 偵測循環配方：若該中間產物曾被展開且配方依賴自身（或反覆迴圈超過深度）
                if (expandedIds.contains(sf.getId().toUpperCase(Locale.ROOT))) {
                    // 檢查是否真的直接或間接循環，避免重複共用同一合法零件被誤判為循環
                    if (hasCycleTo(sf.getId(), new HashSet<>())) {
                        unresolvableReasons.put(key, "偵測到循環配方");
                        nextDemands.merge(key, demand, Long::sum);
                        continue;
                    }
                }

                // 1. 先扣先前批次取整產生的餘數
                long surplus = surplusOutputs.getOrDefault(key, 0L);
                if (surplus > 0L) {
                    long usedSurplus = Math.min(demand, surplus);
                    demand -= usedSurplus;
                    surplusOutputs.put(key, surplus - usedSurplus);
                }

                // 2. 智慧扣除玩家背包／儲物網路已有的中間產物（支援原版↔黏液等價折抵且同一份庫存僅扣一次）
                if (demand > 0L) {
                    long usedInv = PlannerAddonCompat.deductAvailableWithEquivalence(
                            key, demand, remainingInventory, equivalentsResolver);
                    if (usedInv > 0L) {
                        demand -= usedInv;
                        deductedIntermediates.merge(key, usedInv, Long::sum);
                    }
                }

                if (demand <= 0L) {
                    expandedAny = true;
                    continue;
                }

                // 3. 僅將仍缺少的部分往下一層拆解
                long batches = ceilDiv(demand, subRecipe.outputAmount());
                long produced = safeMul(batches, subRecipe.outputAmount());
                if (produced > demand) {
                    surplusOutputs.merge(key, produced - demand, Long::sum);
                }

                expandedIds.add(sf.getId().toUpperCase(Locale.ROOT));
                for (Map.Entry<MaterialKey, Long> subIng : subRecipe.ingredients().entrySet()) {
                    nextDemands.merge(subIng.getKey(), safeMul(subIng.getValue(), batches), Long::sum);
                }
                expandedAny = true;
            }

            currentDemands = nextDemands;
            if (!expandedAny) {
                break;
            }
        }

        // 若超過最大深度仍有未展開的 Slimefun 物品，標記避免截斷
        for (MaterialKey k : currentDemands.keySet()) {
            if (k.isSlimefun() && !unresolvableReasons.containsKey(k)) {
                unresolvableReasons.put(k, "配方層級過深或循環");
            }
        }

        List<PlannerModels.MaterialLine> lines = buildMaterialLines(
                currentDemands,
                remainingInventory,
                unresolvableReasons,
                researchResolver,
                equivalentsResolver
        );
        return new PlannerModels.PlanResult(
                targetId, targetName, amount, mode,
                false, null, targetResearch,
                lines, deductedIntermediates
        );
    }

    private static List<PlannerModels.MaterialLine> buildMaterialLines(
            Map<MaterialKey, Long> demands,
            Map<MaterialKey, Long> inventoryMap,
            Map<MaterialKey, String> unresolvableReasons,
            Function<SlimefunItem, PlannerModels.ResearchStatus> researchResolver,
            Function<MaterialKey, List<MaterialKey>> equivalentsResolver
    ) {
        // 先複製一份剩餘庫存供等價折抵單次分配，確保同一份原版銅錠不會被重複抵扣多條需求
        Map<MaterialKey, Long> workingStock = new HashMap<>(inventoryMap);
        List<PlannerModels.MaterialLine> lines = new ArrayList<>(demands.size());
        for (Map.Entry<MaterialKey, Long> entry : demands.entrySet()) {
            MaterialKey key = entry.getKey();
            long required = entry.getValue();
            if (required <= 0L) {
                continue;
            }
            long owned;
            if (equivalentsResolver != null) {
                long used = PlannerAddonCompat.deductAvailableWithEquivalence(key, required, workingStock, equivalentsResolver);
                long extra = PlannerAddonCompat.peekAvailableWithEquivalence(key, workingStock, equivalentsResolver);
                owned = used + extra;
            } else {
                owned = workingStock.getOrDefault(key, 0L);
            }
            long missing = Math.max(0L, required - owned);
            String reason = unresolvableReasons.get(key);
            boolean unresolvable = reason != null;
            PlannerModels.ResearchStatus research = key.isSlimefun()
                    ? researchResolver.apply(key.resolveSlimefunItem())
                    : PlannerModels.ResearchStatus.NONE;
            lines.add(new PlannerModels.MaterialLine(key, required, owned, missing, unresolvable, reason, research));
        }
        // 缺少最多的排最前，已充足的排後面
        lines.sort(Comparator.comparingLong(PlannerModels.MaterialLine::missing).reversed()
                .thenComparing(Comparator.comparingLong(PlannerModels.MaterialLine::required).reversed())
                .thenComparing(l -> l.key().getPlainDisplayName(), String.CASE_INSENSITIVE_ORDER));
        return lines;
    }

    private static boolean hasCycleTo(String startId, Set<String> visited) {
        return dfsCycle(startId.toUpperCase(Locale.ROOT), startId.toUpperCase(Locale.ROOT), visited, 0);
    }

    private static boolean dfsCycle(String targetId, String currentId, Set<String> visited, int depth) {
        if (depth > MAX_EXPANSION_WAVES) {
            return true;
        }
        if (!visited.add(currentId)) {
            return false;
        }
        SlimefunItem sf = SlimefunItem.getById(currentId);
        if (sf == null) {
            return false;
        }
        ParsedRecipe parsed = parseRecipe(sf);
        if (!parsed.valid()) {
            return false;
        }
        for (MaterialKey ing : parsed.ingredients().keySet()) {
            if (!ing.isSlimefun()) {
                continue;
            }
            String nextId = ing.getSlimefunId();
            if (nextId.equals(targetId)) {
                return true;
            }
            if (dfsCycle(targetId, nextId, visited, depth + 1)) {
                return true;
            }
        }
        return false;
    }

    public static ParsedRecipe parseRecipe(SlimefunItem item) {
        if (item == null) {
            return ParsedRecipe.invalid("物品不存在");
        }
        RecipeType type = item.getRecipeType();
        if (type == null || type == RecipeType.NULL || type == RecipeType.MOB_DROP
                || type == RecipeType.GEO_MINER || type == RecipeType.GOLD_PAN
                || type == RecipeType.MULTIBLOCK || type == RecipeType.BARTER_DROP
                || type == RecipeType.ORE_WASHER) {
            String keyName = (type != null && type.getKey() != null) ? type.getKey().getKey() : "未知來源";
            return ParsedRecipe.invalid("非一般合成取得 (" + keyName + ")");
        }
        if (type.getKey() != null) {
            String ns = type.getKey().getNamespace();
            String rk = type.getKey().getKey();
            if (NON_CRAFTABLE_RECIPE_KEYS.contains(rk.toLowerCase(Locale.ROOT))
                    || PlannerAddonCompat.isNonCraftableRecipeTypeKey(ns, rk)) {
                return ParsedRecipe.invalid("非一般合成取得 (" + rk + ")");
            }
        }

        ItemStack[] rawRecipe = item.getRecipe();
        if (rawRecipe == null || rawRecipe.length == 0) {
            return ParsedRecipe.invalid("無可讀取配方");
        }

        Map<MaterialKey, Long> merged = new LinkedHashMap<>();
        for (ItemStack slot : rawRecipe) {
            if (slot == null || slot.getType().isAir() || slot.getAmount() <= 0) {
                continue;
            }
            MaterialKey key = MaterialKey.fromItemStack(slot);
            if (key == null) {
                continue;
            }
            // 過濾擴充教學佔位說明物（自訂改名紙張／玻璃板／屏障等），不誤濾真正的原版紙張／書本原料
            String customName = (slot.hasItemMeta() && slot.getItemMeta() != null && slot.getItemMeta().hasDisplayName())
                    ? MaterialKey.plainDisplayNameOf(slot)
                    : null;
            if (PlannerAddonCompat.isDummyInstructionItem(slot.getType(), customName, key.isSlimefun())) {
                continue;
            }
            // 自引用單一配方直接視為無法拆解
            if (key.isSlimefun() && key.getSlimefunId().equalsIgnoreCase(item.getId())) {
                return ParsedRecipe.invalid("配方自引用");
            }
            merged.merge(key, (long) slot.getAmount(), Long::sum);
        }

        // InfinityExpansion 奇點真實消耗量（反射讀取 Singularity.amount，不再誤報成 1 個）
        int singularityAmount = PlannerAddonCompat.resolveSingularityRequiredAmount(item);
        if (singularityAmount > 1) {
            PlannerAddonCompat.applySingularityOverride(merged, singularityAmount);
        }

        if (merged.isEmpty()) {
            return ParsedRecipe.invalid("配方為空");
        }

        ItemStack output = item.getRecipeOutput();
        int outputAmount = (output != null && !output.getType().isAir() && output.getAmount() > 0)
                ? output.getAmount()
                : 1;

        return new ParsedRecipe(true, merged, outputAmount, null);
    }

    private static long ceilDiv(long numerator, long denominator) {
        long den = Math.max(1L, denominator);
        return (numerator + den - 1L) / den;
    }

    private static long safeMul(long a, long b) {
        if (a <= 0L || b <= 0L) return 0L;
        if (a > Long.MAX_VALUE / b) return Long.MAX_VALUE / 4L;
        return a * b;
    }

    public record ParsedRecipe(
            boolean valid,
            Map<MaterialKey, Long> ingredients,
            int outputAmount,
            String unresolvableReason
    ) {
        public static ParsedRecipe invalid(String reason) {
            return new ParsedRecipe(false, Map.of(), 1, reason);
        }
    }
}
