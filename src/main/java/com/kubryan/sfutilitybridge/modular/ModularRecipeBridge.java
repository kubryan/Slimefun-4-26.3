package com.kubryan.sfutilitybridge.modular;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import com.kubryan.sfutilitybridge.modular.ModularModels.AssemblyCoreKind;
import com.kubryan.sfutilitybridge.modular.ModularModels.FluidType;
import com.kubryan.sfutilitybridge.modular.ModularModels.MachineType;
import com.kubryan.sfutilitybridge.modular.ModularModels.ModularMachineRecord;
import com.kubryan.sfutilitybridge.slimeae.SlimeAEBridge;
import com.kubryan.sfutilitybridge.slimefun.RecipeEquivalenceManager;
import io.github.thebusybiscuit.slimefun4.api.items.SlimefunItem;
import io.github.thebusybiscuit.slimefun4.api.player.PlayerProfile;
import io.github.thebusybiscuit.slimefun4.api.recipes.RecipeType;
import io.github.thebusybiscuit.slimefun4.api.researches.Research;
import io.github.thebusybiscuit.slimefun4.core.attributes.EnergyNetComponent;
import io.github.thebusybiscuit.slimefun4.core.attributes.RecipeDisplayItem;
import io.github.thebusybiscuit.slimefun4.core.networks.energy.EnergyNetComponentType;
import io.github.thebusybiscuit.slimefun4.implementation.Slimefun;
import me.mrCookieSlime.Slimefun.Objects.SlimefunItem.abstractItems.AContainer;
import me.mrCookieSlime.Slimefun.Objects.SlimefunItem.abstractItems.MachineRecipe;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.inventory.BlastingRecipe;
import org.bukkit.inventory.CookingRecipe;
import org.bukkit.inventory.FurnaceRecipe;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.Recipe;
import org.bukkit.inventory.RecipeChoice;
import org.bukkit.inventory.ShapedRecipe;
import org.bukkit.inventory.ShapelessRecipe;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.PotionMeta;
import org.bukkit.potion.PotionType;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * 模塊化工業機械跨 51 插件動態配方解析與等價匹配橋接器：
 * <ul>
 *     <li>自動組裝線：依中央腔室辨識之真實工作台核心（原版／增強／魔法／鍛造／高壓艙／古代祭壇／擴充單方塊工作台），嚴格專機專用過濾合法配方。</li>
 *     <li>工業煉金與發酵蒸餾槽：整合原版全藥水釀造、ExoticGarden／Gastronomicon 榨汁與飲品、PotionExpansion／AlchimiaVitae、SlimyTreeTaps、BreweryMenu 控溫發酵與 SFU 靈魂批次轉化。</li>
 *     <li>全面相容 {@link RecipeEquivalenceManager}（原版↔黏液等價料）與 Slimefun 研究解鎖／黑名單防護。</li>
 * </ul>
 */
public final class ModularRecipeBridge {

    public record IngredientReq(
            String token,
            String displayName,
            int amount,
            ItemStack sampleItem
    ) {
    }

    public record ModularRecipe(
            String recipeId,
            MachineType machineType,
            String scopeKey,
            String categoryLabel,
            String displayName,
            String outputToken,
            List<ItemStack> outputs,
            List<IngredientReq> ingredients,
            FluidType requiredFluid,
            int requiredFluidMb,
            @Nullable Set<Material> requiredCatalystMaterials,
            int durationSeconds,
            int energyPerSec,
            int liquidColorRgb,
            @Nullable String slimefunResearchItemId,
            String sourceAddon
    ) {
        public ModularRecipe(
                String recipeId,
                MachineType machineType,
                String scopeKey,
                String categoryLabel,
                String displayName,
                String outputToken,
                ItemStack singleOutput,
                List<IngredientReq> ingredients,
                FluidType requiredFluid,
                int requiredFluidMb,
                @Nullable Set<Material> requiredCatalystMaterials,
                int durationSeconds,
                int energyPerSec,
                int liquidColorRgb,
                @Nullable String slimefunResearchItemId,
                String sourceAddon
        ) {
            this(recipeId, machineType, scopeKey, categoryLabel, displayName, outputToken,
                    List.of(singleOutput), ingredients, requiredFluid, requiredFluidMb,
                    requiredCatalystMaterials, durationSeconds, energyPerSec, liquidColorRgb,
                    slimefunResearchItemId, sourceAddon);
        }

        public ItemStack outputTemplate() {
            return outputs.get(0);
        }
    }

    private static final Set<String> EXCLUDED_ADDON_CORE_RT_KEYS = Set.of(
            "null", "mob_drop", "geo_miner", "gold_pan", "barter_drop",
            "ore_crusher", "grind_stone", "ore_washer", "smeltery",
            "enhanced_crafting_table", "magic_workbench", "armor_forge",
            "pressure_chamber", "ancient_altar", "juicer"
    );

    private final SFUtilityBridge plugin;

    private volatile Map<String, ModularRecipe> recipeById = Map.of();
    private volatile Map<String, List<ModularRecipe>> assemblyByScope = Map.of();
    private volatile Map<String, String> addonCoreDisplayNames = Map.of();
    private volatile Map<String, String> electricCoreDisplayNames = Map.of();
    private volatile List<ModularRecipe> alchemyRecipes = List.of();
    private volatile List<ModularRecipe> blastFurnaceRecipes = List.of();
    private volatile Set<String> integratedAddons = Set.of();

    public ModularRecipeBridge(SFUtilityBridge plugin) {
        this.plugin = plugin;
    }

    public @Nullable ModularRecipe getRecipeById(@Nullable String recipeId) {
        if (recipeId == null || recipeId.isBlank()) return null;
        return recipeById.get(recipeId);
    }

    public @Nullable String recognizeAddonCoreName(@Nullable String slimefunBlockId) {
        if (slimefunBlockId == null || slimefunBlockId.isBlank()) return null;
        return addonCoreDisplayNames.get(slimefunBlockId.trim().toUpperCase(Locale.ROOT));
    }

    public @Nullable String recognizeElectricCoreName(@Nullable String slimefunBlockId) {
        if (slimefunBlockId == null || slimefunBlockId.isBlank()) return null;
        return electricCoreDisplayNames.get(slimefunBlockId.trim().toUpperCase(Locale.ROOT));
    }

    public int electricCoreCount() { return electricCoreDisplayNames.size(); }

    public Set<String> integratedAddons() { return integratedAddons; }

    public int totalRecipeCount() { return recipeById.size(); }

    public List<ModularRecipe> getRecipesForAssemblyCore(AssemblyCoreKind coreKind, @Nullable String addonCoreId) {
        if (coreKind == null || coreKind == AssemblyCoreKind.NONE) return List.of();
        String scope = switch (coreKind) {
            case ADDON_SINGLE_BLOCK -> "ADDON:" + (addonCoreId == null ? "" : addonCoreId.toUpperCase(Locale.ROOT));
            case ELECTRIC_MACHINE -> "ELECTRIC:" + (addonCoreId == null ? "" : addonCoreId.toUpperCase(Locale.ROOT));
            default -> coreKind.recipeScopeKey();
        };
        if (scope == null) return List.of();
        return assemblyByScope.getOrDefault(scope, List.of());
    }

    public List<ModularRecipe> getAlchemyRecipes() {
        return alchemyRecipes;
    }

    public List<ModularRecipe> getBlastFurnaceRecipes() {
        return blastFurnaceRecipes;
    }

    public List<ModularRecipe> getAllRecipesForMachine(ModularMachineRecord rec) {
        if (rec == null) return List.of();
        return switch (rec.machineType()) {
            case ASSEMBLY_LINE -> getRecipesForAssemblyCore(rec.detectedCoreKind(), rec.detectedAddonCoreId());
            case ALCHEMY_VAT -> getAlchemyRecipes();
            case BLAST_FURNACE -> getBlastFurnaceRecipes();
            default -> List.of();
        };
    }

    /**
     * 在指定槽位集合內，計算可滿足該配方的最大批次（供 ME 樣板聯動倉即時匹配使用）。
     */
    public int computeAvailableBatchesFromSlots(ItemStack[] slots, ModularRecipe recipe, int maxCap) {
        if (slots == null || recipe == null || recipe.ingredients().isEmpty() || maxCap <= 0) return 0;
        List<ItemStack> pool = new ArrayList<>();
        List<Integer> counts = new ArrayList<>();
        for (ItemStack s : slots) {
            if (s != null && !s.getType().isAir() && s.getAmount() > 0) {
                pool.add(s);
                counts.add(s.getAmount());
            }
        }
        if (pool.isEmpty()) return 0;
        int batches = 0;
        while (batches < maxCap) {
            int[] tempCounts = new int[counts.size()];
            for (int i = 0; i < counts.size(); i++) tempCounts[i] = counts.get(i);
            boolean ok = true;
            for (IngredientReq req : recipe.ingredients()) {
                int need = req.amount();
                for (int i = 0; i < pool.size() && need > 0; i++) {
                    if (tempCounts[i] <= 0) continue;
                    if (matchesIngredient(pool.get(i), req)) {
                        int take = Math.min(need, tempCounts[i]);
                        tempCounts[i] -= take;
                        need -= take;
                    }
                }
                if (need > 0) { ok = false; break; }
            }
            if (!ok) break;
            for (int i = 0; i < counts.size(); i++) counts.set(i, tempCounts[i]);
            batches++;
        }
        return batches;
    }

    public boolean matchesIngredientPublic(ItemStack candidate, IngredientReq req) {
        return matchesIngredient(candidate, req);
    }

    /**
     * 根據玩家手持樣品物品，在指定機台＋核心範圍內尋找對應合法配方。
     */
    public @Nullable ModularRecipe findRecipeByOutputSample(
            MachineType machineType,
            AssemblyCoreKind coreKind,
            @Nullable String addonCoreId,
            @Nullable ItemStack sample
    ) {
        if (sample == null || sample.getType().isAir()) return null;
        String targetToken = itemToken(sample);
        List<ModularRecipe> pool = switch (machineType) {
            case ASSEMBLY_LINE -> getRecipesForAssemblyCore(coreKind, addonCoreId);
            case ALCHEMY_VAT -> getAlchemyRecipes();
            case BLAST_FURNACE -> getBlastFurnaceRecipes();
            case ORE_WASHER, HYDROPONIC_GREENHOUSE, SOUL_SIMULATOR -> List.of();
        };
        for (ModularRecipe r : pool) {
            if (r.outputToken().equalsIgnoreCase(targetToken)) {
                // 若為藥水，額外比對 PotionType 避免全部藥水撞成第一個
                if (sample.getItemMeta() instanceof PotionMeta pm1
                        && r.outputTemplate().getItemMeta() instanceof PotionMeta pm2) {
                    if (pm1.getBasePotionType() != pm2.getBasePotionType()) {
                        continue;
                    }
                }
                return r;
            }
        }
        return null;
    }

    /**
     * 檢查玩家是否已解鎖該配方的 Slimefun 研究（OP 與 bypass 權限放行；無研究需求直接放行）。
     */
    public boolean isResearchUnlocked(Player player, ModularRecipe recipe, boolean enforceResearch) {
        if (!enforceResearch || player == null || recipe == null) return true;
        if (player.isOp() || player.hasPermission("sfutilitybridge.modular.bypass")) return true;
        String sfId = recipe.slimefunResearchItemId();
        if (sfId == null || sfId.isBlank()) return true;
        try {
            SlimefunItem sf = SlimefunItem.getById(sfId);
            if (sf == null) return true;
            Research research = sf.getResearch();
            if (research == null || !research.isEnabled()) return true;
            Optional<PlayerProfile> profile = PlayerProfile.find(player);
            return profile.map(p -> p.hasUnlocked(research)).orElse(false);
        } catch (Throwable ignored) {
            return true;
        }
    }

    /**
     * 判斷輸入倉中的物品是否滿足指定原料（包含 {@link RecipeEquivalenceManager} 原版↔黏液等價群組）。
     */
    public boolean matchesIngredient(@Nullable ItemStack candidate, IngredientReq req) {
        if (candidate == null || candidate.getType().isAir() || candidate.getAmount() <= 0 || req == null) {
            return false;
        }
        String candToken = itemToken(candidate);
        if (candToken.equalsIgnoreCase(req.token())) {
            return true;
        }
        RecipeEquivalenceManager eq = plugin.getRecipeEquivalenceManager();
        if (eq != null && eq.isFeatureEnabled()) {
            Set<String> equivalents = eq.getEquivalentTokens(req.token());
            if (!equivalents.isEmpty() && equivalents.contains(candToken.toUpperCase(Locale.ROOT))) {
                return true;
            }
        }
        return false;
    }

    /**
     * 計算多個輸入倉內，最多可同時支撐該配方多少個並行批次（純唯讀計算，不修改槽位）。
     */
    public int computeAvailableBatches(List<ModularHatchRecord> inputBuses, ModularRecipe recipe, int maxCap) {
        if (inputBuses == null || inputBuses.isEmpty() || recipe == null || recipe.ingredients().isEmpty() || maxCap <= 0) {
            return 0;
        }
        // 對每個槽位快照剩餘可用數量，避免同一格物品同時滿足兩個不同等價群組而被重複計數
        List<ItemStack> pool = new ArrayList<>();
        List<Integer> counts = new ArrayList<>();
        for (ModularHatchRecord bus : inputBuses) {
            for (ItemStack s : bus.itemSlots()) {
                if (s != null && !s.getType().isAir() && s.getAmount() > 0) {
                    pool.add(s);
                    counts.add(s.getAmount());
                }
            }
        }
        int batches = 0;
        while (batches < maxCap) {
            int[] tempCounts = new int[counts.size()];
            for (int i = 0; i < counts.size(); i++) tempCounts[i] = counts.get(i);
            boolean ok = true;
            for (IngredientReq req : recipe.ingredients()) {
                int need = req.amount();
                for (int i = 0; i < pool.size() && need > 0; i++) {
                    if (tempCounts[i] <= 0) continue;
                    if (matchesIngredient(pool.get(i), req)) {
                        int take = Math.min(need, tempCounts[i]);
                        tempCounts[i] -= take;
                        need -= take;
                    }
                }
                if (need > 0) {
                    ok = false;
                    break;
                }
            }
            if (!ok) break;
            for (int i = 0; i < counts.size(); i++) counts.set(i, tempCounts[i]);
            batches++;
        }
        return batches;
    }

    /**
     * 原子性從輸入倉扣除指定批次的原料（呼叫前應確認 {@link #computeAvailableBatches} 足夠）。
     */
    public boolean consumeIngredientsAtomic(List<ModularHatchRecord> inputBuses, ModularRecipe recipe, int batches) {
        if (batches <= 0) return false;
        if (computeAvailableBatches(inputBuses, recipe, batches) < batches) {
            return false;
        }
        for (IngredientReq req : recipe.ingredients()) {
            int need = req.amount() * batches;
            for (ModularHatchRecord bus : inputBuses) {
                ItemStack[] slots = bus.itemSlots();
                for (int i = 0; i < slots.length && need > 0; i++) {
                    ItemStack cur = slots[i];
                    if (cur == null || cur.getType().isAir() || cur.getAmount() <= 0) continue;
                    if (matchesIngredient(cur, req)) {
                        int take = Math.min(need, cur.getAmount());
                        int left = cur.getAmount() - take;
                        if (left <= 0) {
                            slots[i] = null;
                        } else {
                            cur.setAmount(left);
                        }
                        bus.markDirty();
                        need -= take;
                    }
                }
            }
        }
        return true;
    }

    /**
     * 檢查流體／觸媒倉是否備妥配方所需之非消耗觸媒（如烈焰粉、靈魂燈籠／靈魂營火）。
     */
    public boolean hasRequiredCatalyst(List<ModularHatchRecord> fluidHatches, ModularRecipe recipe) {
        Set<Material> required = recipe.requiredCatalystMaterials();
        if (required == null || required.isEmpty()) return true;
        for (ModularHatchRecord fh : fluidHatches) {
            for (ItemStack slot : fh.itemSlots()) {
                if (slot != null && !slot.getType().isAir() && required.contains(slot.getType())) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * 檢查所有流體倉合計是否具備足夠流體（mB）。
     */
    public int getTotalFluidMb(List<ModularHatchRecord> fluidHatches, FluidType type) {
        if (type == null || type == FluidType.EMPTY) return Integer.MAX_VALUE;
        int sum = 0;
        for (ModularHatchRecord fh : fluidHatches) {
            if (fh.fluidType() == type) {
                sum += fh.fluidAmountMb();
            }
        }
        return sum;
    }

    /**
     * 原子性跨流體倉扣除指定量流體。
     */
    public boolean consumeFluidAtomic(List<ModularHatchRecord> fluidHatches, FluidType type, int amountMb) {
        if (type == null || type == FluidType.EMPTY || amountMb <= 0) return true;
        if (getTotalFluidMb(fluidHatches, type) < amountMb) return false;
        int need = amountMb;
        for (ModularHatchRecord fh : fluidHatches) {
            if (need <= 0) break;
            if (fh.fluidType() == type && fh.fluidAmountMb() > 0) {
                int take = Math.min(need, fh.fluidAmountMb());
                if (fh.consumeFluid(type, take)) {
                    need -= take;
                }
            }
        }
        return need <= 0;
    }

    // ===== 動態掃描重建全服 51 插件配方索引 =====

    public void rebuildFromRegistry() {
        var cfg = plugin.getConfig();
        int assemblyBaseEnergy = Math.clamp(cfg.getInt("modular-machinery.assembly.base-energy-per-sec", 1280), 64, 50_000);
        int assemblyBaseSeconds = Math.clamp(cfg.getInt("modular-machinery.assembly.base-craft-seconds", 4), 1, 60);
        boolean allowVanilla = cfg.getBoolean("modular-machinery.assembly.allow-vanilla-workbench", true);
        boolean allowAddonCore = cfg.getBoolean("modular-machinery.assembly.allow-addon-single-block-cores", true);
        boolean allowElectricCore = cfg.getBoolean("modular-machinery.assembly.allow-electric-machine-cores", true);
        boolean allowRecipeDisplayAddonCore = cfg.getBoolean("modular-machinery.assembly.allow-recipe-display-addon-cores", true);
        double electricOverhead = Math.clamp(cfg.getDouble("modular-machinery.assembly.electric-core-energy-overhead", 1.25), 1.0, 4.0);
        int addonElectricBaseEnergy = Math.clamp(cfg.getInt("modular-machinery.assembly.addon-electric-defaults.base-energy-per-sec", 1200), 64, 50_000);
        int addonElectricBaseSeconds = Math.clamp(cfg.getInt("modular-machinery.assembly.addon-electric-defaults.base-craft-seconds", 4), 1, 120);

        Map<String, int[]> coreOverrides = new HashMap<>();
        ConfigurationSection ovSec = cfg.getConfigurationSection("modular-machinery.assembly.electric-core-overrides");
        if (ovSec != null) {
            for (String key : ovSec.getKeys(false)) {
                ConfigurationSection sub = ovSec.getConfigurationSection(key);
                if (sub != null) {
                    int ovE = sub.getInt("energy-per-sec", 0);
                    int ovS = sub.getInt("craft-seconds", 0);
                    coreOverrides.put(key.trim().toUpperCase(Locale.ROOT), new int[]{ovE, ovS});
                }
            }
        }

        int alchemyBaseEnergy = Math.clamp(cfg.getInt("modular-machinery.alchemy.base-energy-per-sec", 1600), 64, 50_000);
        int blastBaseEnergy = Math.clamp(cfg.getInt("modular-machinery.blast-furnace.base-energy-per-sec", 1920), 64, 50_000);
        int blastBaseSeconds = Math.clamp(cfg.getInt("modular-machinery.blast-furnace.base-smelt-seconds", 6), 1, 120);
        boolean enBlastSfSmeltery = cfg.getBoolean("modular-machinery.blast-furnace.enable-slimefun-smeltery", true);
        boolean enBlastAddonAlloy = cfg.getBoolean("modular-machinery.blast-furnace.enable-addon-alloying", true);
        boolean enBlastVanilla = cfg.getBoolean("modular-machinery.blast-furnace.enable-vanilla-smelting", true);
        Set<String> blastDisabledIds = toUpperSet(cfg.getStringList("modular-machinery.blast-furnace.disabled-recipe-ids"));
        Set<String> blastDisabledAddons = toLowerSet(cfg.getStringList("modular-machinery.blast-furnace.disabled-addons"));
        int brewerySeconds = Math.clamp(cfg.getInt("modular-machinery.alchemy.brewery-ferment-seconds", 60), 10, 600);
        boolean enVanillaPotions = cfg.getBoolean("modular-machinery.alchemy.enable-vanilla-potions", true);
        boolean enJuicerDrinks = cfg.getBoolean("modular-machinery.alchemy.enable-juicer-and-drinks", true);
        boolean enAddonAlchemy = cfg.getBoolean("modular-machinery.alchemy.enable-addon-alchemy", true);
        boolean enTreeTaps = cfg.getBoolean("modular-machinery.alchemy.enable-tree-taps", true);
        boolean enBrewery = cfg.getBoolean("modular-machinery.alchemy.enable-brewery-ferment", true);
        boolean enSoulFire = cfg.getBoolean("modular-machinery.alchemy.enable-soul-fire-batch", true);

        Set<String> asmDisabledIds = toUpperSet(cfg.getStringList("modular-machinery.assembly.disabled-recipe-ids"));
        Set<String> asmDisabledAddons = toLowerSet(cfg.getStringList("modular-machinery.assembly.disabled-addons"));
        Set<String> disabledElectricCores = toUpperSet(cfg.getStringList("modular-machinery.assembly.disabled-electric-core-ids"));
        Set<String> alcDisabledIds = toUpperSet(cfg.getStringList("modular-machinery.alchemy.disabled-recipe-ids"));
        Set<String> alcDisabledAddons = toLowerSet(cfg.getStringList("modular-machinery.alchemy.disabled-addons"));

        Map<String, ModularRecipe> allMap = new LinkedHashMap<>();
        Map<String, List<ModularRecipe>> asmMap = new HashMap<>();
        Map<String, String> addonCores = new HashMap<>();
        Map<String, String> electricCores = new HashMap<>();
        List<ModularRecipe> alcList = new ArrayList<>();
        List<ModularRecipe> blastList = new ArrayList<>();
        Set<String> addonsSeen = new LinkedHashSet<>();

        // 1. 掃描 Slimefun 全服已啟用物品（本體 + 全部擴充插件）
        if (Bukkit.getPluginManager().isPluginEnabled("Slimefun")) {
            List<SlimefunItem> sfItems = List.of();
            try {
                sfItems = Slimefun.getRegistry().getEnabledSlimefunItems();
            } catch (Throwable ex) {
                plugin.getLogger().warning("[ModularMachinery] 讀取 Slimefun Registry 失敗：" + ex.getMessage());
            }

            for (SlimefunItem item : sfItems) {
                if (item == null || item.getItem() == null || item.getItem().getType().isAir()) continue;
                String sfId = item.getId().toUpperCase(Locale.ROOT);
                String addonName = (item.getAddon() != null && item.getAddon().getName() != null)
                        ? item.getAddon().getName() : "Slimefun";
                String addonLower = addonName.toLowerCase(Locale.ROOT);

                RecipeType rt = item.getRecipeType();
                if (rt == null || rt.getKey() == null) continue;
                String rtKey = rt.getKey().getKey().toLowerCase(Locale.ROOT);

                ItemStack out = item.getRecipeOutput();
                if (out == null || out.getType().isAir() || out.getAmount() <= 0) {
                    out = item.getItem();
                }
                List<IngredientReq> reqs = aggregateSlimefunIngredients(item.getRecipe());
                if (reqs.isEmpty()) continue;

                String cleanName = stripColor(item.getItemName());
                if (cleanName.isBlank()) cleanName = sfId;

                // 1A. 自動組裝線配方路由（嚴格專機專用）
                if (!asmDisabledIds.contains(sfId) && !asmDisabledAddons.contains(addonLower)) {
                    String scope = mapCoreScope(rtKey);
                    int craftSec = assemblyBaseSeconds;
                    int energy = assemblyBaseEnergy;
                    String catLabel = null;

                    if (scope != null) {
                        catLabel = switch (scope) {
                            case "ENHANCED_CRAFTING_TABLE" -> "增強型合成台";
                            case "MAGIC_WORKBENCH" -> { craftSec = assemblyBaseSeconds + 1; yield "魔法工作台"; }
                            case "ARMOR_FORGE" -> { craftSec = assemblyBaseSeconds + 2; yield "裝甲鍛造台"; }
                            case "PRESSURE_CHAMBER" -> { craftSec = assemblyBaseSeconds + 2; yield "高壓艙"; }
                            case "ANCIENT_ALTAR" -> { craftSec = assemblyBaseSeconds + 4; energy = (int) (assemblyBaseEnergy * 1.5); yield "古代祭壇"; }
                            default -> scope;
                        };
                    } else if (allowAddonCore && !EXCLUDED_ADDON_CORE_RT_KEYS.contains(rtKey)) {
                        // 檢查此 RecipeType 是否有對應的 Slimefun 單方塊工作台機器
                        SlimefunItem machineSf = rt.getMachine();
                        if (machineSf != null && machineSf.getItem() != null && machineSf.getItem().getType().isBlock()) {
                            String coreId = machineSf.getId().toUpperCase(Locale.ROOT);
                            scope = "ADDON:" + coreId;
                            String coreLabel = stripColor(machineSf.getItemName());
                            if (coreLabel.isBlank()) coreLabel = coreId;
                            addonCores.putIfAbsent(coreId, coreLabel);
                            catLabel = coreLabel;
                            craftSec = assemblyBaseSeconds + 3;
                            energy = (int) (assemblyBaseEnergy * 1.4);
                        }
                    }

                    if (scope != null) {
                        String recId = "ASM:" + scope + ":" + sfId;
                        ModularRecipe r = new ModularRecipe(
                                recId, MachineType.ASSEMBLY_LINE, scope, catLabel,
                                cleanName, "SF:" + sfId, out.clone(),
                                reqs, FluidType.EMPTY, 0, null,
                                craftSec, energy, 0x38BDF8, sfId, addonName
                        );
                        allMap.put(recId, r);
                        asmMap.computeIfAbsent(scope, k -> new ArrayList<>()).add(r);
                        addonsSeen.add(addonName);
                    }
                }

                // 1B. 工業煉金與發酵蒸餾槽動態擴充路由
                if (!alcDisabledIds.contains(sfId) && !alcDisabledAddons.contains(addonLower)) {
                    ModularRecipe alcRec = tryBuildAddonAlchemyRecipe(
                            item, sfId, cleanName, out, reqs, rtKey, addonName, addonLower,
                            alchemyBaseEnergy, enJuicerDrinks, enAddonAlchemy, enTreeTaps
                    );
                    if (alcRec != null) {
                        allMap.put(alcRec.recipeId(), alcRec);
                        alcList.add(alcRec);
                        addonsSeen.add(addonName);
                    }
                }

                // 1D. 工業電弧高爐：Slimefun 全合金 SMELTERY／電動鑄錠機／SlimeTinker 熔鑄整合
                if (!blastDisabledIds.contains(sfId) && !blastDisabledAddons.contains(addonLower)) {
                    ModularRecipe blastRec = tryBuildBlastFurnaceSlimefunRecipe(
                            sfId, cleanName, out, reqs, rtKey, addonName, addonLower,
                            blastBaseEnergy, blastBaseSeconds, enBlastSfSmeltery, enBlastAddonAlloy
                    );
                    if (blastRec != null && !allMap.containsKey(blastRec.recipeId())) {
                        allMap.put(blastRec.recipeId(), blastRec);
                        blastList.add(blastRec);
                        addonsSeen.add(addonName);
                    }
                }

                // 1C. 黏液科技原版／全擴充 AContainer 電動加工機核心（如電力碎礦機 I～III、碳壓機、電動冶煉爐、電動鑄錠機等）
                if (allowElectricCore
                        && !disabledElectricCores.contains(sfId)
                        && !asmDisabledIds.contains(sfId)
                        && !asmDisabledAddons.contains(addonLower)
                        && ModularModels.isSafeElectricCoreCandidate(sfId, item.getClass().getSimpleName())) {
                    int[] ov = coreOverrides.get(sfId);
                    int ovEnergy = ov != null ? ov[0] : 0;
                    int ovSeconds = ov != null ? ov[1] : 0;
                    if (item instanceof AContainer ac) {
                        indexElectricContainerCore(
                                ac, sfId, cleanName, addonName, electricOverhead, ovEnergy, ovSeconds,
                                asmDisabledIds, allMap, asmMap, electricCores, addonsSeen
                        );
                    } else if (allowRecipeDisplayAddonCore
                            && item.getItem().getType().isBlock()
                            && item instanceof EnergyNetComponent enc
                            && enc.getEnergyComponentType() == EnergyNetComponentType.CONSUMER) {
                        indexGenericAddonElectricCore(
                                item, sfId, cleanName, addonName, electricOverhead,
                                addonElectricBaseEnergy, addonElectricBaseSeconds, ovEnergy, ovSeconds,
                                asmDisabledIds, allMap, asmMap, electricCores, addonsSeen
                        );
                    }
                }
            }
        }

        // 2. 原版工作台配方（組裝線原版核心專用）
        if (allowVanilla) {
            int vanillaAdded = 0;
            Set<String> seenVanillaOut = new HashSet<>();
            Iterator<Recipe> it = Bukkit.recipeIterator();
            while (it.hasNext()) {
                Recipe r = it.next();
                ItemStack res = r.getResult();
                if (res == null || res.getType().isAir() || res.getAmount() <= 0) continue;
                if (SlimefunItem.getByItem(res) != null) continue;
                String matName = res.getType().name();
                if (asmDisabledIds.contains(matName) || asmDisabledIds.contains("VANILLA:" + matName)) continue;
                if (!seenVanillaOut.add(matName)) continue;

                List<IngredientReq> reqs = extractVanillaIngredients(r);
                if (reqs.isEmpty()) continue;

                String recId = "ASM:VANILLA_CRAFTING:" + matName;
                ModularRecipe mr = new ModularRecipe(
                        recId, MachineType.ASSEMBLY_LINE, "VANILLA_CRAFTING", "原版工作台",
                        friendlyMaterialName(res.getType()), "VANILLA:" + matName, res.clone(),
                        reqs, FluidType.EMPTY, 0, null,
                        Math.max(2, assemblyBaseSeconds - 1),
                        Math.max(480, (int) (assemblyBaseEnergy * 0.75)),
                        0xF59E0B, null, "Minecraft"
                );
                allMap.put(recId, mr);
                asmMap.computeIfAbsent("VANILLA_CRAFTING", k -> new ArrayList<>()).add(mr);
                vanillaAdded++;
                if (vanillaAdded >= 400) break;
            }
        }

        // 3. 煉金發酵槽：原版全藥水釀造產線
        if (enVanillaPotions) {
            for (ModularRecipe pot : buildVanillaPotionRecipes(alchemyBaseEnergy, alcDisabledIds)) {
                allMap.put(pot.recipeId(), pot);
                alcList.add(pot);
            }
        }

        // 4. 煉金發酵槽：BreweryMenu 控溫發酵產線
        if (enBrewery) {
            for (ModularRecipe brew : buildBreweryFermentRecipes(alchemyBaseEnergy, brewerySeconds, alcDisabledIds)) {
                allMap.put(brew.recipeId(), brew);
                alcList.add(brew);
            }
        }

        // 5. 煉金發酵槽：靈魂火焰工業批次轉化產線
        if (enSoulFire) {
            for (ModularRecipe soul : buildSoulFireBatchRecipes(alchemyBaseEnergy, alcDisabledIds)) {
                allMap.put(soul.recipeId(), soul);
                alcList.add(soul);
            }
        }

        // 5b. 煉金發酵槽：SlimeAE 正統高壓水培結晶產線（拿到首顆 GEO 水晶後即可穩定培育賽特斯與福魯伊克斯）
        if (plugin.getConfig().getBoolean("slimeae-integration.alchemy-crystal-growth", true)
                && SlimeAEBridge.isSlimeAEEnabled()) {
            for (ModularRecipe cry : buildSlimeAECrystalRecipes(alchemyBaseEnergy, alcDisabledIds)) {
                allMap.put(cry.recipeId(), cry);
                alcList.add(cry);
            }
        }

        // 6. 工業電弧高爐：原版熔爐／高爐 1:1 非食物燒煉（原礦維持 1:1，不搶重型粉碎磨坊礦粉翻倍飯碗）
        if (enBlastVanilla) {
            for (ModularRecipe vs : buildVanillaBlastFurnaceRecipes(blastBaseEnergy, Math.max(2, blastBaseSeconds - 2), blastDisabledIds)) {
                if (!allMap.containsKey(vs.recipeId())) {
                    allMap.put(vs.recipeId(), vs);
                    blastList.add(vs);
                }
            }
        }

        // 排序讓圖鑑挑選器整齊好找
        Comparator<ModularRecipe> byCatAndName = Comparator.comparing(ModularRecipe::categoryLabel)
                .thenComparing(ModularRecipe::displayName);
        for (List<ModularRecipe> list : asmMap.values()) {
            list.sort(byCatAndName);
        }
        alcList.sort(byCatAndName);
        blastList.sort(byCatAndName);

        this.recipeById = Map.copyOf(allMap);
        this.assemblyByScope = asmMap;
        this.addonCoreDisplayNames = Map.copyOf(addonCores);
        this.electricCoreDisplayNames = Map.copyOf(electricCores);
        this.alchemyRecipes = List.copyOf(alcList);
        this.blastFurnaceRecipes = List.copyOf(blastList);
        this.integratedAddons = Set.copyOf(addonsSeen);

        plugin.getLogger().info("[ModularMachinery] 動態配方橋接完成：共索引 " + allMap.size()
                + " 條配方（電弧高爐 " + blastList.size() + " 條、煉金槽 " + alcList.size()
                + " 條、電動機器核心 " + electricCores.size() + " 種、擴充工作台核心 " + addonCores.size()
                + " 種、已整合 " + addonsSeen.size() + " 個插件）。");
    }

    /**
     * 深度解析 Slimefun4 原版與全擴充 {@link AContainer} 電動機器內部 {@link MachineRecipe}：
     * 完整繼承該機階級之真實速度（{@code getSpeed()}）與耗電基準（{@code getEnergyConsumption()}），
     * 支援多輸入／多產物輸出、同產物多來源消歧名稱與重啟穩定 ID。
     */
    private void indexElectricContainerCore(
            AContainer container,
            String machineSfId,
            String cleanMachineName,
            String addonName,
            double energyOverhead,
            int overrideEnergyPerSec,
            int overrideCraftSeconds,
            Set<String> asmDisabledIds,
            Map<String, ModularRecipe> allMap,
            Map<String, List<ModularRecipe>> asmMap,
            Map<String, String> electricCores,
            Set<String> addonsSeen
    ) {
        List<MachineRecipe> rawRecipes;
        try {
            rawRecipes = container.getMachineRecipes();
        } catch (Throwable ignored) {
            return;
        }
        if (rawRecipes == null || rawRecipes.isEmpty()) return;

        int speed = Math.max(1, container.getSpeed());
        int rawJPerSec = Math.max(1, container.getEnergyConsumption()) * 2;
        int modularEnergyPerSec = ModularModels.resolveAddonElectricEnergyPerSec(
                overrideEnergyPerSec, container.getEnergyConsumption(), energyOverhead, rawJPerSec);
        String coreLabel = cleanMachineName + " [速度 " + speed + "× · " + rawJPerSec + " J/s]";
        registerElectricMachineRecipes(
                rawRecipes, machineSfId, cleanMachineName, coreLabel, addonName,
                modularEnergyPerSec, overrideCraftSeconds, -1, speed,
                asmDisabledIds, allMap, asmMap, electricCores, addonsSeen
        );
    }

    /**
     * 深度解析非 {@link AContainer} 的 51 插件擴充電動機器（如 InfinityExpansion、Galactifun、DynaTech、
     * SlimefunWarfare、TranscEndence、Gastronomicon 等）：
     * 優先透過安全反射讀取 {@code getMachineRecipes()}，否則嚴格解析 {@link RecipeDisplayItem#getDisplayRecipes()}
     * 成對真實物品配方（強制過濾非註冊假展示道具），並以「覆寫 ＞ 原機反射偵測 ＞ 統一擴充基底」決定工時與電費。
     */
    private void indexGenericAddonElectricCore(
            SlimefunItem item,
            String machineSfId,
            String cleanMachineName,
            String addonName,
            double energyOverhead,
            int baselineEnergyPerSec,
            int baselineCraftSeconds,
            int overrideEnergyPerSec,
            int overrideCraftSeconds,
            Set<String> asmDisabledIds,
            Map<String, ModularRecipe> allMap,
            Map<String, List<ModularRecipe>> asmMap,
            Map<String, String> electricCores,
            Set<String> addonsSeen
    ) {
        int detectedEnergySfTick = probePositiveIntMethod(item,
                "getEnergyConsumption", "getEnergyPerTick", "energyPerTick");
        int detectedSpeed = Math.max(1, probePositiveIntMethod(item,
                "getSpeed", "getProcessingSpeed", "speed"));
        int modularEnergyPerSec = ModularModels.resolveAddonElectricEnergyPerSec(
                overrideEnergyPerSec, detectedEnergySfTick, energyOverhead, baselineEnergyPerSec);

        // 路徑 A：反射嘗試讀取自訂擴充機器的 getMachineRecipes()（支援多輸入／多產物）
        List<MachineRecipe> reflectedRecipes = probeMachineRecipes(item);
        if (!reflectedRecipes.isEmpty()) {
            String badge = detectedEnergySfTick > 0
                    ? ("[速度 " + detectedSpeed + "× · " + (detectedEnergySfTick * 2) + " J/s]")
                    : ("[擴充基底 · " + modularEnergyPerSec + " J/s]");
            registerElectricMachineRecipes(
                    reflectedRecipes, machineSfId, cleanMachineName, cleanMachineName + " " + badge, addonName,
                    modularEnergyPerSec, overrideCraftSeconds, baselineCraftSeconds, detectedSpeed,
                    asmDisabledIds, allMap, asmMap, electricCores, addonsSeen
            );
            return;
        }

        // 路徑 B：嚴格解析 RecipeDisplayItem.getDisplayRecipes() 成對 [輸入, 輸出]
        if (!(item instanceof RecipeDisplayItem rdi)) return;
        List<ItemStack> display;
        try {
            display = rdi.getDisplayRecipes();
        } catch (Throwable ignored) {
            return;
        }
        if (display == null || display.size() < 2 || (display.size() % 2) != 0) return;

        int durationSec = ModularModels.resolveAddonElectricDurationSeconds(
                overrideCraftSeconds, -1, detectedSpeed, baselineCraftSeconds);
        List<MachineRecipe> pairs = new ArrayList<>();
        for (int i = 0; i < display.size(); i += 2) {
            ItemStack in = display.get(i);
            ItemStack out = display.get(i + 1);
            if (!isGenuineObtainableItem(in) || !isGenuineObtainableItem(out)) continue;
            pairs.add(new MachineRecipe(Math.max(0, durationSec * 2 - 1), new ItemStack[]{in.clone()}, new ItemStack[]{out.clone()}));
        }
        if (pairs.isEmpty()) return;

        String badge = detectedEnergySfTick > 0
                ? ("[擴充核心 · " + (detectedEnergySfTick * 2) + " J/s]")
                : ("[擴充基底 · " + modularEnergyPerSec + " J/s]");
        registerElectricMachineRecipes(
                pairs, machineSfId, cleanMachineName, cleanMachineName + " " + badge, addonName,
                modularEnergyPerSec, overrideCraftSeconds, baselineCraftSeconds, detectedSpeed,
                asmDisabledIds, allMap, asmMap, electricCores, addonsSeen
        );
    }

    private void registerElectricMachineRecipes(
            List<MachineRecipe> rawRecipes,
            String machineSfId,
            String cleanMachineName,
            String coreLabel,
            String addonName,
            int modularEnergyPerSec,
            int overrideCraftSeconds,
            int fallbackCraftSeconds,
            int detectedSpeed,
            Set<String> asmDisabledIds,
            Map<String, ModularRecipe> allMap,
            Map<String, List<ModularRecipe>> asmMap,
            Map<String, String> electricCores,
            Set<String> addonsSeen
    ) {
        String scope = "ELECTRIC:" + machineSfId;

        record PendingElectricRecipe(
                List<IngredientReq> reqs,
                List<ItemStack> outputs,
                String primaryOutToken,
                String primaryOutName,
                @Nullable String researchSfId,
                int durationSeconds,
                String inputSig
        ) {}

        List<PendingElectricRecipe> validList = new ArrayList<>();
        Map<String, Integer> outputTokenFrequency = new HashMap<>();

        for (MachineRecipe mr : rawRecipes) {
            if (mr == null) continue;
            ItemStack[] rawIn = mr.getInput();
            ItemStack[] rawOut = mr.getOutput();
            if (rawIn == null || rawIn.length == 0 || rawOut == null || rawOut.length == 0) continue;

            List<IngredientReq> reqs = aggregateSlimefunIngredients(rawIn);
            List<ItemStack> outputs = extractValidOutputs(rawOut);
            if (reqs.isEmpty() || outputs.isEmpty()) continue;

            if (containsPlaceholderItem(rawIn) || containsPlaceholderItem(rawOut)) continue;
            String primaryOutToken = itemToken(outputs.get(0));
            if (reqs.size() == 1 && outputs.size() == 1
                    && reqs.get(0).token().equalsIgnoreCase(primaryOutToken)
                    && reqs.get(0).amount() == outputs.get(0).getAmount()) {
                continue;
            }

            SlimefunItem outSf = null;
            try {
                outSf = SlimefunItem.getByItem(outputs.get(0));
            } catch (Throwable ignored) {
            }
            String outSfId = outSf != null ? outSf.getId().toUpperCase(Locale.ROOT) : null;
            if (outSfId != null && asmDisabledIds.contains(outSfId)) continue;
            if (outSfId == null && asmDisabledIds.contains(outputs.get(0).getType().name())) continue;

            int durationSec = (overrideCraftSeconds > 0)
                    ? overrideCraftSeconds
                    : (fallbackCraftSeconds > 0 && mr.getTicks() < 0
                    ? ModularModels.resolveAddonElectricDurationSeconds(0, -1, detectedSpeed, fallbackCraftSeconds)
                    : ModularModels.computeElectricContainerDurationSeconds(mr.getTicks()));
            String primaryOutName = friendlyItemName(outputs.get(0));
            if (outputs.get(0).getAmount() > 1) {
                primaryOutName = primaryOutName + " ×" + outputs.get(0).getAmount();
            }
            String inputSig = buildInputSignature(reqs);
            validList.add(new PendingElectricRecipe(
                    reqs, outputs, primaryOutToken, primaryOutName, outSfId, durationSec, inputSig
            ));
            outputTokenFrequency.merge(primaryOutToken, 1, Integer::sum);
        }

        if (validList.isEmpty()) return;

        electricCores.put(machineSfId, coreLabel);
        List<ModularRecipe> scopeList = asmMap.computeIfAbsent(scope, k -> new ArrayList<>());

        for (PendingElectricRecipe p : validList) {
            String recId = "ASM:ELECTRIC:" + machineSfId + ":" + p.primaryOutToken() + ":" + p.inputSig();
            if (allMap.containsKey(recId)) continue;

            String display = p.primaryOutName();
            if (outputTokenFrequency.getOrDefault(p.primaryOutToken(), 0) > 1 && !p.reqs().isEmpty()) {
                display = display + " ← " + p.reqs().get(0).displayName();
            }

            ModularRecipe built = new ModularRecipe(
                    recId, MachineType.ASSEMBLY_LINE, scope, cleanMachineName,
                    display, p.primaryOutToken(), p.outputs(),
                    p.reqs(), FluidType.EMPTY, 0, null,
                    p.durationSeconds(), modularEnergyPerSec, 0x38BDF8,
                    p.researchSfId(), addonName
            );
            allMap.put(recId, built);
            scopeList.add(built);
        }
        addonsSeen.add(addonName);
    }

    /**
     * 嚴格驗證 {@link RecipeDisplayItem} 展示項是否為真實可取得物品（阻擋 CustomItemStack 純文字說明牌／玻璃板／空屏障）。
     */
    private static boolean isGenuineObtainableItem(@Nullable ItemStack item) {
        if (item == null || item.getType().isAir() || item.getAmount() <= 0) return false;
        Material mat = item.getType();
        if (mat == Material.BARRIER || mat == Material.STRUCTURE_VOID || mat.name().endsWith("_STAINED_GLASS_PANE")) {
            return false;
        }
        try {
            if (SlimefunItem.getByItem(item) != null) {
                return true;
            }
        } catch (Throwable ignored) {
        }
        if (item.getItemMeta() instanceof PotionMeta) {
            return true;
        }
        // 非 Slimefun 註冊品卻帶有自訂名稱或 Lore → 高度可能是擴充用來寫說明的假圖示（CustomItemStack），直接過濾
        ItemMeta meta = item.getItemMeta();
        return meta == null || (!meta.hasDisplayName() && !meta.hasLore());
    }

    private static int probePositiveIntMethod(Object target, String... methodNames) {
        for (String name : methodNames) {
            try {
                var m = target.getClass().getMethod(name);
                if (m.getParameterCount() == 0 && (m.getReturnType() == int.class || m.getReturnType() == Integer.class)) {
                    Object val = m.invoke(target);
                    if (val instanceof Integer iv && iv > 0) return iv;
                }
            } catch (Throwable ignored) {
            }
        }
        return -1;
    }

    @SuppressWarnings("unchecked")
    private static List<MachineRecipe> probeMachineRecipes(Object target) {
        try {
            var m = target.getClass().getMethod("getMachineRecipes");
            if (m.getParameterCount() == 0) {
                Object val = m.invoke(target);
                if (val instanceof List<?> raw && !raw.isEmpty()) {
                    List<MachineRecipe> out = new ArrayList<>();
                    for (Object o : raw) {
                        if (o instanceof MachineRecipe mr) out.add(mr);
                    }
                    return out;
                }
            }
        } catch (Throwable ignored) {
        }
        return List.of();
    }

    private static List<ItemStack> extractValidOutputs(ItemStack[] rawOut) {
        List<ItemStack> out = new ArrayList<>();
        for (ItemStack s : rawOut) {
            if (s != null && !s.getType().isAir() && s.getAmount() > 0) {
                out.add(s.clone());
            }
        }
        return out;
    }

    private static boolean containsPlaceholderItem(ItemStack[] arr) {
        for (ItemStack s : arr) {
            if (s == null || s.getType().isAir()) continue;
            Material m = s.getType();
            if (m == Material.BARRIER || m == Material.STRUCTURE_VOID) {
                return true;
            }
        }
        return false;
    }

    private static String buildInputSignature(List<IngredientReq> reqs) {
        StringBuilder sb = new StringBuilder();
        for (IngredientReq r : reqs) {
            if (!sb.isEmpty()) sb.append('+');
            sb.append(r.token()).append('x').append(r.amount());
        }
        String raw = sb.toString();
        if (raw.length() <= 36) return raw;
        return Integer.toHexString(raw.hashCode());
    }

    private static @Nullable String mapCoreScope(String rtKey) {
        return switch (rtKey) {
            case "enhanced_crafting_table" -> "ENHANCED_CRAFTING_TABLE";
            case "magic_workbench" -> "MAGIC_WORKBENCH";
            case "armor_forge" -> "ARMOR_FORGE";
            case "pressure_chamber" -> "PRESSURE_CHAMBER";
            case "ancient_altar" -> "ANCIENT_ALTAR";
            default -> null;
        };
    }

    private static @Nullable ModularRecipe tryBuildBlastFurnaceSlimefunRecipe(
            String sfId,
            String cleanName,
            ItemStack out,
            List<IngredientReq> reqs,
            String rtKey,
            String addonName,
            String addonLower,
            int baseEnergy,
            int baseSeconds,
            boolean enSfSmeltery,
            boolean enAddonAlloy
    ) {
        boolean isSmeltery = "smeltery".equals(rtKey) || "makeshift_smeltery".equals(rtKey)
                || "electric_ingot_factory".equals(rtKey);
        boolean isTinkerAlloy = addonLower.contains("slimetinker")
                && (rtKey.contains("smeltery") || rtKey.contains("alloy") || rtKey.contains("foundry") || rtKey.contains("cast"));
        if (!isSmeltery && !isTinkerAlloy) return null;
        if (isSmeltery && "slimefun".equals(addonLower) && !enSfSmeltery) return null;
        if ((!"slimefun".equals(addonLower) || isTinkerAlloy) && !enAddonAlloy) return null;

        String cat = isTinkerAlloy ? "SlimeTinker 熔鑄合金"
                : ("slimefun".equals(addonLower) ? "黏液原版冶煉合金" : addonName + " 擴充合金");
        int sec = Math.max(2, baseSeconds + Math.max(0, reqs.size() - 1));
        return new ModularRecipe(
                "BF:SF:" + sfId, MachineType.BLAST_FURNACE, "BLAST_FURNACE", cat,
                cleanName + (out.getAmount() > 1 ? " ×" + out.getAmount() : ""),
                "SF:" + sfId, out.clone(), reqs,
                FluidType.EMPTY, 0, null,
                sec, baseEnergy, 0xEA580C, sfId, addonName
        );
    }

    private static List<ModularRecipe> buildVanillaBlastFurnaceRecipes(int baseEnergy, int baseSeconds, Set<String> disabled) {
        List<ModularRecipe> out = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        Iterator<Recipe> it = Bukkit.recipeIterator();
        while (it.hasNext()) {
            Recipe r = it.next();
            if (!(r instanceof BlastingRecipe) && !(r instanceof FurnaceRecipe)) continue;
            CookingRecipe<?> cr = (CookingRecipe<?>) r;
            ItemStack res = cr.getResult();
            if (res == null || res.getType().isAir() || res.getAmount() <= 0) continue;
            // 排除食物烹飪（交由原版煙燻爐／廚藝產線，高爐專職金屬礦石與工業建材）
            if (res.getType().isEdible()) continue;
            String outName = res.getType().name();
            if (disabled.contains(outName) || disabled.contains("VANILLA:" + outName)) continue;

            Material inMat = null;
            RecipeChoice choice = cr.getInputChoice();
            if (choice instanceof RecipeChoice.MaterialChoice mc && !mc.getChoices().isEmpty()) {
                inMat = mc.getChoices().get(0);
            } else {
                ItemStack inStack = cr.getInput();
                if (inStack != null && !inStack.getType().isAir()) inMat = inStack.getType();
            }
            if (inMat == null || inMat.isAir() || inMat.isEdible()) continue;
            String key = inMat.name() + "->" + outName;
            if (!seen.add(key)) continue;

            String recId = "BF:VANILLA:" + inMat.name() + ":" + outName;
            String label = friendlyMaterialName(res.getType()) + " ← " + friendlyMaterialName(inMat);
            out.add(new ModularRecipe(
                    recId, MachineType.BLAST_FURNACE, "BLAST_FURNACE", "原版工業燒煉 (1:1)",
                    label, "VANILLA:" + outName, new ItemStack(res.getType(), res.getAmount()),
                    List.of(vanillaReq(inMat, friendlyMaterialName(inMat), 1)),
                    FluidType.EMPTY, 0, null,
                    Math.max(2, baseSeconds), Math.max(640, (int) (baseEnergy * 0.65)),
                    0xF97316, null, "Minecraft"
            ));
            if (out.size() >= 150) break;
        }
        return out;
    }

    private static @Nullable ModularRecipe tryBuildAddonAlchemyRecipe(
            SlimefunItem item,
            String sfId,
            String cleanName,
            ItemStack out,
            List<IngredientReq> reqs,
            String rtKey,
            String addonName,
            String addonLower,
            int baseEnergy,
            boolean enJuicerDrinks,
            boolean enAddonAlchemy,
            boolean enTreeTaps
    ) {
        if (enJuicerDrinks && ("juicer".equals(rtKey)
                || (addonLower.contains("exoticgarden") && (out.getType() == Material.POTION || rtKey.contains("kitchen") || sfId.contains("JUICE") || sfId.contains("SMOOTHIE") || sfId.contains("TEA") || sfId.contains("CIDER")))
                || (addonLower.contains("gastronomicon") && (out.getType() == Material.POTION || rtKey.contains("ferment") || rtKey.contains("brew") || sfId.contains("SOUP") || sfId.contains("JUICE") || sfId.contains("TEA") || sfId.contains("WINE") || sfId.contains("BEER"))))) {
            return new ModularRecipe(
                    "ALC:DRINK:" + sfId, MachineType.ALCHEMY_VAT, "ALCHEMY_VAT", "榨汁與飲品產線",
                    cleanName, "SF:" + sfId, out.clone(),
                    reqs, FluidType.WATER, 250, null,
                    12, baseEnergy, 0xF59E0B, sfId, addonName
            );
        }
        if (enAddonAlchemy && (addonLower.contains("potionexpansion") || addonLower.contains("alchimiavitae"))) {
            return new ModularRecipe(
                    "ALC:ADDON:" + sfId, MachineType.ALCHEMY_VAT, "ALCHEMY_VAT", "進階煉金擴充",
                    cleanName, "SF:" + sfId, out.clone(),
                    reqs, FluidType.WATER, 500, Set.of(Material.BLAZE_POWDER),
                    24, (int) (baseEnergy * 1.35), 0xA855F7, sfId, addonName
            );
        }
        if (enTreeTaps && addonLower.contains("slimytreetaps")) {
            return new ModularRecipe(
                    "ALC:SAP:" + sfId, MachineType.ALCHEMY_VAT, "ALCHEMY_VAT", "樹液樹脂提煉",
                    cleanName, "SF:" + sfId, out.clone(),
                    reqs, FluidType.TREE_SAP, 250, null,
                    15, baseEnergy, 0x45B354, sfId, addonName
            );
        }
        return null;
    }

    private static List<ModularRecipe> buildVanillaPotionRecipes(int baseEnergy, Set<String> disabled) {
        record PotionDef(String id, String name, PotionType type, Material mainReagent, @Nullable Material modifier, boolean splash, boolean lingering, int color, int sec) {}
        List<PotionDef> defs = List.of(
                new PotionDef("NIGHT_VISION", "夜視藥水", PotionType.NIGHT_VISION, Material.GOLDEN_CARROT, null, false, false, 0x1F1FA1, 14),
                new PotionDef("LONG_NIGHT_VISION", "延長夜視藥水", PotionType.LONG_NIGHT_VISION, Material.GOLDEN_CARROT, Material.REDSTONE, false, false, 0x1F1FA1, 18),
                new PotionDef("FIRE_RESISTANCE", "抗火藥水", PotionType.FIRE_RESISTANCE, Material.MAGMA_CREAM, null, false, false, 0xE49A3A, 14),
                new PotionDef("LONG_FIRE_RESISTANCE", "延長抗火藥水", PotionType.LONG_FIRE_RESISTANCE, Material.MAGMA_CREAM, Material.REDSTONE, false, false, 0xE49A3A, 18),
                new PotionDef("SWIFTNESS", "迅捷藥水", PotionType.SWIFTNESS, Material.SUGAR, null, false, false, 0x7CAFC6, 14),
                new PotionDef("STRONG_SWIFTNESS", "迅捷藥水 II", PotionType.STRONG_SWIFTNESS, Material.SUGAR, Material.GLOWSTONE_DUST, false, false, 0x7CAFC6, 18),
                new PotionDef("LONG_SWIFTNESS", "延長迅捷藥水", PotionType.LONG_SWIFTNESS, Material.SUGAR, Material.REDSTONE, false, false, 0x7CAFC6, 18),
                new PotionDef("WATER_BREATHING", "水下呼吸藥水", PotionType.WATER_BREATHING, Material.PUFFERFISH, null, false, false, 0x2E5299, 14),
                new PotionDef("LONG_WATER_BREATHING", "延長水下呼吸藥水", PotionType.LONG_WATER_BREATHING, Material.PUFFERFISH, Material.REDSTONE, false, false, 0x2E5299, 18),
                new PotionDef("HEALING", "治療藥水", PotionType.HEALING, Material.GLISTERING_MELON_SLICE, null, false, false, 0xF82423, 14),
                new PotionDef("STRONG_HEALING", "治療藥水 II", PotionType.STRONG_HEALING, Material.GLISTERING_MELON_SLICE, Material.GLOWSTONE_DUST, false, false, 0xF82423, 18),
                new PotionDef("SPLASH_STRONG_HEALING", "噴濺治療藥水 II", PotionType.STRONG_HEALING, Material.GLISTERING_MELON_SLICE, Material.GLOWSTONE_DUST, true, false, 0xF82423, 20),
                new PotionDef("REGENERATION", "回復藥水", PotionType.REGENERATION, Material.GHAST_TEAR, null, false, false, 0xCD5CAB, 16),
                new PotionDef("STRONG_REGENERATION", "回復藥水 II", PotionType.STRONG_REGENERATION, Material.GHAST_TEAR, Material.GLOWSTONE_DUST, false, false, 0xCD5CAB, 20),
                new PotionDef("STRENGTH", "力量藥水", PotionType.STRENGTH, Material.BLAZE_POWDER, null, false, false, 0x932423, 16),
                new PotionDef("STRONG_STRENGTH", "力量藥水 II", PotionType.STRONG_STRENGTH, Material.BLAZE_POWDER, Material.GLOWSTONE_DUST, false, false, 0x932423, 20),
                new PotionDef("LONG_STRENGTH", "延長力量藥水", PotionType.LONG_STRENGTH, Material.BLAZE_POWDER, Material.REDSTONE, false, false, 0x932423, 20),
                new PotionDef("LEAPING", "跳躍藥水", PotionType.LEAPING, Material.RABBIT_FOOT, null, false, false, 0x22FF4C, 14),
                new PotionDef("STRONG_LEAPING", "跳躍藥水 II", PotionType.STRONG_LEAPING, Material.RABBIT_FOOT, Material.GLOWSTONE_DUST, false, false, 0x22FF4C, 18),
                new PotionDef("SLOW_FALLING", "緩降藥水", PotionType.SLOW_FALLING, Material.PHANTOM_MEMBRANE, null, false, false, 0xF3CFB9, 16),
                new PotionDef("LONG_SLOW_FALLING", "延長緩降藥水", PotionType.LONG_SLOW_FALLING, Material.PHANTOM_MEMBRANE, Material.REDSTONE, false, false, 0xF3CFB9, 20),
                new PotionDef("SPLASH_WEAKNESS", "噴濺虛弱藥水（治療殭屍村民）", PotionType.WEAKNESS, Material.FERMENTED_SPIDER_EYE, null, true, false, 0x484D48, 16),
                new PotionDef("POISON", "劇毒藥水", PotionType.POISON, Material.SPIDER_EYE, null, false, false, 0x4E9331, 14),
                new PotionDef("LINGERING_STRONG_HEALING", "滯留治療藥水 II", PotionType.STRONG_HEALING, Material.GLISTERING_MELON_SLICE, Material.GLOWSTONE_DUST, false, true, 0xF82423, 24)
        );

        List<ModularRecipe> out = new ArrayList<>();
        for (PotionDef d : defs) {
            String recId = "ALC:POTION:" + d.id;
            if (disabled.contains(recId) || disabled.contains(d.id)) continue;
            Material bottleMat = d.lingering ? Material.LINGERING_POTION
                    : (d.splash ? Material.SPLASH_POTION : Material.POTION);
            ItemStack potion = new ItemStack(bottleMat, 3);
            if (potion.getItemMeta() instanceof PotionMeta pm) {
                pm.setBasePotionType(d.type);
                potion.setItemMeta(pm);
            }
            List<IngredientReq> reqs = new ArrayList<>();
            reqs.add(vanillaReq(Material.GLASS_BOTTLE, "玻璃瓶", 3));
            if (d.type != PotionType.WEAKNESS) {
                reqs.add(vanillaReq(Material.NETHER_WART, "地獄疙瘩", 1));
            }
            reqs.add(vanillaReq(d.mainReagent, friendlyMaterialName(d.mainReagent), 1));
            if (d.modifier != null) {
                reqs.add(vanillaReq(d.modifier, friendlyMaterialName(d.modifier), 1));
            }
            if (d.splash || d.lingering) {
                reqs.add(vanillaReq(Material.GUNPOWDER, "火藥", 1));
            }
            if (d.lingering) {
                reqs.add(vanillaReq(Material.DRAGON_BREATH, "龍息", 1));
            }

            out.add(new ModularRecipe(
                    recId, MachineType.ALCHEMY_VAT, "ALCHEMY_VAT", "原版全自動釀藥",
                    d.name + " ×3", "VANILLA:" + bottleMat.name(), potion,
                    reqs, FluidType.WATER, 750, Set.of(Material.BLAZE_POWDER),
                    d.sec, baseEnergy, d.color, null, "Minecraft"
            ));
        }
        return out;
    }

    private static List<ModularRecipe> buildBreweryFermentRecipes(int baseEnergy, int fermentSec, Set<String> disabled) {
        record BrewDef(String id, String name, String lore, List<IngredientReq> reqs, FluidType fluid, int mb, int color, PotionType basePotion) {}
        List<BrewDef> defs = List.of(
                new BrewDef("WHEAT_ALE", "控溫小麥精釀麥酒", "&7由 SFU 工業發酵槽恆溫熟成，麥香濃郁",
                        List.of(vanillaReq(Material.WHEAT, "小麥", 6), vanillaReq(Material.GLASS_BOTTLE, "玻璃瓶", 3)),
                        FluidType.WATER, 750, 0xD99B26, PotionType.WATER),
                new BrewDef("GOLDEN_CIDER", "秘釀黃金蘋果酒", "&7嚴選金蘋果恆溫發酵，入口回甘",
                        List.of(vanillaReq(Material.APPLE, "蘋果", 6), vanillaReq(Material.SUGAR, "糖", 2), vanillaReq(Material.GLASS_BOTTLE, "玻璃瓶", 3)),
                        FluidType.WATER, 750, 0xE6B84C, PotionType.REGENERATION),
                new BrewDef("HONEY_MEAD", "琥珀蜂蜜酒", "&7純天然蜂蜜原液慢速發酵熟成",
                        List.of(vanillaReq(Material.SUGAR, "糖", 3), vanillaReq(Material.GLASS_BOTTLE, "玻璃瓶", 3)),
                        FluidType.HONEY, 750, 0xF5B32E, PotionType.SWIFTNESS),
                new BrewDef("NETHER_RUM", "烈焰黑蘭姆酒", "&7地獄甘蔗與烈焰香料高溫蒸餾",
                        List.of(vanillaReq(Material.SUGAR_CANE, "甘蔗", 8), vanillaReq(Material.BLAZE_POWDER, "烈焰粉", 1), vanillaReq(Material.GLASS_BOTTLE, "玻璃瓶", 3)),
                        FluidType.WATER, 750, 0xB83A1C, PotionType.FIRE_RESISTANCE)
        );
        List<ModularRecipe> out = new ArrayList<>();
        for (BrewDef d : defs) {
            String recId = "ALC:BREW:" + d.id;
            if (disabled.contains(recId) || disabled.contains(d.id)) continue;
            ItemStack bottle = new ItemStack(Material.POTION, 3);
            if (bottle.getItemMeta() instanceof PotionMeta pm) {
                pm.setBasePotionType(d.basePotion);
                pm.displayName(BaseMenu.colorizeItemText("&6&l🍺 " + d.name));
                pm.lore(List.of(
                        BaseMenu.colorizeItemText(d.lore),
                        BaseMenu.colorizeItemText("&8工業控溫發酵原液（相容酒館與美食生態）")
                ));
                bottle.setItemMeta(pm);
            }
            out.add(new ModularRecipe(
                    recId, MachineType.ALCHEMY_VAT, "ALCHEMY_VAT", "控溫酒液發酵",
                    d.name + " ×3", "VANILLA:POTION", bottle,
                    d.reqs, d.fluid, d.mb, null,
                    fermentSec, (int) (baseEnergy * 1.2), d.color, null, "Brewery"
            ));
        }
        return out;
    }

    private static List<ModularRecipe> buildSoulFireBatchRecipes(int baseEnergy, Set<String> disabled) {
        record SoulDef(String id, Material in, String inName, Material out, String outName) {}
        List<SoulDef> defs = List.of(
                new SoulDef("SOUL_SAND", Material.SAND, "沙子", Material.SOUL_SAND, "靈魂沙"),
                new SoulDef("SOUL_SAND_RED", Material.RED_SAND, "紅沙", Material.SOUL_SAND, "靈魂沙"),
                new SoulDef("SOUL_SOIL", Material.DIRT, "泥土", Material.SOUL_SOIL, "靈魂土"),
                new SoulDef("SOUL_TORCH", Material.TORCH, "火把", Material.SOUL_TORCH, "靈魂火把"),
                new SoulDef("SOUL_LANTERN", Material.LANTERN, "燈籠", Material.SOUL_LANTERN, "靈魂燈籠"),
                new SoulDef("SOUL_CAMPFIRE", Material.CAMPFIRE, "營火", Material.SOUL_CAMPFIRE, "靈魂營火")
        );
        Set<Material> soulCatalysts = Set.of(Material.SOUL_LANTERN, Material.SOUL_CAMPFIRE);
        List<ModularRecipe> out = new ArrayList<>();
        for (SoulDef d : defs) {
            String recId = "ALC:SOUL:" + d.id;
            if (disabled.contains(recId) || disabled.contains(d.id)) continue;
            out.add(new ModularRecipe(
                    recId, MachineType.ALCHEMY_VAT, "ALCHEMY_VAT", "靈魂火焰批次轉化",
                    d.outName + " ×8", "VANILLA:" + d.out.name(), new ItemStack(d.out, 8),
                    List.of(vanillaReq(d.in, d.inName, 8)),
                    FluidType.EMPTY, 0, soulCatalysts,
                    6, (int) (baseEnergy * 0.8), 0x22D3EE, null, "SFUtilityBridge"
            ));
        }
        return out;
    }

    private static List<ModularRecipe> buildSlimeAECrystalRecipes(int baseEnergy, Set<String> disabled) {
        List<ModularRecipe> out = new ArrayList<>();
        ItemStack chargedCertus = SlimeAEBridge.createSlimeAEItem(SlimeAEBridge.ID_CHARGED_CRYSTAL_CERTUS_QUARTZ, 1);
        ItemStack certusDust = SlimeAEBridge.createSlimeAEItem(SlimeAEBridge.ID_CERTUS_QUARTZ_DUST, 1);
        ItemStack certusOut = SlimeAEBridge.createSlimeAEItem(SlimeAEBridge.ID_CRYSTAL_CERTUS_QUARTZ, 2);
        ItemStack fluixOut = SlimeAEBridge.createSlimeAEItem(SlimeAEBridge.ID_CRYSTAL_FLUIX, 2);

        if (chargedCertus != null && certusDust != null && certusOut != null) {
            String recId = "ALC:SLIMEAE:CERTUS_GROWTH";
            if (!disabled.contains(recId) && !disabled.contains(SlimeAEBridge.ID_CRYSTAL_CERTUS_QUARTZ)) {
                out.add(new ModularRecipe(
                        recId, MachineType.ALCHEMY_VAT, "ALCHEMY_VAT", "SlimeAE 高壓結晶培育",
                        "賽特斯石英水晶 ×2（水培複製）", "SF:" + SlimeAEBridge.ID_CRYSTAL_CERTUS_QUARTZ, certusOut,
                        List.of(
                                new IngredientReq("SF:" + SlimeAEBridge.ID_CHARGED_CRYSTAL_CERTUS_QUARTZ, "充能賽特斯石英水晶", 1, chargedCertus),
                                new IngredientReq("SF:" + SlimeAEBridge.ID_CERTUS_QUARTZ_DUST, "賽特斯石英粉", 1, certusDust)
                        ),
                        FluidType.WATER, 500, null,
                        12, baseEnergy, 0x38BDF8, SlimeAEBridge.ID_CRYSTAL_CERTUS_QUARTZ, "SlimeAEPlugin"
                ));
            }
        }

        if (chargedCertus != null && fluixOut != null) {
            String recId = "ALC:SLIMEAE:FLUIX_GROWTH";
            if (!disabled.contains(recId) && !disabled.contains(SlimeAEBridge.ID_CRYSTAL_FLUIX)) {
                out.add(new ModularRecipe(
                        recId, MachineType.ALCHEMY_VAT, "ALCHEMY_VAT", "SlimeAE 高壓結晶培育",
                        "福魯伊克斯水晶 ×2（水培催化）", "SF:" + SlimeAEBridge.ID_CRYSTAL_FLUIX, fluixOut,
                        List.of(
                                new IngredientReq("SF:" + SlimeAEBridge.ID_CHARGED_CRYSTAL_CERTUS_QUARTZ, "充能賽特斯石英水晶", 1, chargedCertus),
                                vanillaReq(Material.QUARTZ, "下界石英", 1),
                                vanillaReq(Material.REDSTONE, "紅石粉", 1)
                        ),
                        FluidType.WATER, 500, null,
                        8, baseEnergy, 0xC084FC, SlimeAEBridge.ID_CRYSTAL_FLUIX, "SlimeAEPlugin"
                ));
            }
        }
        return out;
    }

    private static IngredientReq vanillaReq(Material mat, String name, int amount) {
        return new IngredientReq("VANILLA:" + mat.name(), name, amount, new ItemStack(mat, 1));
    }

    private static List<IngredientReq> aggregateSlimefunIngredients(@Nullable ItemStack[] recipe) {
        if (recipe == null || recipe.length == 0) return List.of();
        Map<String, IngredientReq> grouped = new LinkedHashMap<>();
        for (ItemStack slot : recipe) {
            if (slot == null || slot.getType().isAir() || slot.getAmount() <= 0) continue;
            String tok = itemToken(slot);
            int amt = slot.getAmount();
            IngredientReq existing = grouped.get(tok);
            if (existing != null) {
                grouped.put(tok, new IngredientReq(tok, existing.displayName(), existing.amount() + amt, existing.sampleItem()));
            } else {
                ItemStack sample = slot.clone();
                sample.setAmount(1);
                grouped.put(tok, new IngredientReq(tok, friendlyItemName(slot), amt, sample));
            }
        }
        return new ArrayList<>(grouped.values());
    }

    private static List<IngredientReq> extractVanillaIngredients(Recipe recipe) {
        List<RecipeChoice> choices = new ArrayList<>();
        if (recipe instanceof ShapedRecipe shaped) {
            Map<Character, RecipeChoice> map = shaped.getChoiceMap();
            for (String row : shaped.getShape()) {
                for (int i = 0; i < row.length(); i++) {
                    RecipeChoice ch = map.get(row.charAt(i));
                    if (ch != null) choices.add(ch);
                }
            }
        } else if (recipe instanceof ShapelessRecipe shapeless) {
            choices.addAll(shapeless.getChoiceList());
        } else {
            return List.of();
        }

        Map<String, IngredientReq> grouped = new LinkedHashMap<>();
        for (RecipeChoice ch : choices) {
            Material chosen = null;
            if (ch instanceof RecipeChoice.MaterialChoice mc && !mc.getChoices().isEmpty()) {
                chosen = mc.getChoices().get(0);
            } else if (ch instanceof RecipeChoice.ExactChoice ec && !ec.getChoices().isEmpty()) {
                ItemStack first = ec.getChoices().get(0);
                if (first != null && !first.getType().isAir()) chosen = first.getType();
            }
            if (chosen == null || chosen.isAir()) return List.of();
            String tok = "VANILLA:" + chosen.name();
            IngredientReq existing = grouped.get(tok);
            if (existing != null) {
                grouped.put(tok, new IngredientReq(tok, existing.displayName(), existing.amount() + 1, existing.sampleItem()));
            } else {
                grouped.put(tok, new IngredientReq(tok, friendlyMaterialName(chosen), 1, new ItemStack(chosen, 1)));
            }
        }
        return new ArrayList<>(grouped.values());
    }

    public static String itemToken(ItemStack stack) {
        if (stack == null || stack.getType().isAir()) return "VANILLA:AIR";
        try {
            SlimefunItem sf = SlimefunItem.getByItem(stack);
            if (sf != null) {
                return "SF:" + sf.getId().toUpperCase(Locale.ROOT);
            }
        } catch (Throwable ignored) {
        }
        return "VANILLA:" + stack.getType().name();
    }

    public static String friendlyItemName(ItemStack stack) {
        if (stack == null || stack.getType().isAir()) return "空";
        try {
            SlimefunItem sf = SlimefunItem.getByItem(stack);
            if (sf != null) {
                String n = stripColor(sf.getItemName());
                if (!n.isBlank()) return n;
            }
        } catch (Throwable ignored) {
        }
        ItemMeta meta = stack.getItemMeta();
        if (meta != null && meta.hasDisplayName() && meta.displayName() != null) {
            String n = stripColor(net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer.plainText().serialize(meta.displayName()));
            if (!n.isBlank()) return n;
        }
        return friendlyMaterialName(stack.getType());
    }

    public static String friendlyMaterialName(Material mat) {
        if (mat == null) return "物品";
        return mat.name().toLowerCase(Locale.ROOT).replace('_', ' ');
    }

    private static String stripColor(@Nullable String raw) {
        if (raw == null) return "";
        return raw.replaceAll("§[0-9a-fk-orxA-FK-ORX]", "")
                .replaceAll("&[0-9a-fk-orxA-FK-ORX]", "")
                .trim();
    }

    private static Set<String> toUpperSet(List<String> raw) {
        Set<String> s = new HashSet<>();
        if (raw != null) {
            for (String v : raw) {
                if (v != null && !v.isBlank()) s.add(v.trim().toUpperCase(Locale.ROOT));
            }
        }
        return s;
    }

    private static Set<String> toLowerSet(List<String> raw) {
        Set<String> s = new HashSet<>();
        if (raw != null) {
            for (String v : raw) {
                if (v != null && !v.isBlank()) s.add(v.trim().toLowerCase(Locale.ROOT));
            }
        }
        return s;
    }
}
