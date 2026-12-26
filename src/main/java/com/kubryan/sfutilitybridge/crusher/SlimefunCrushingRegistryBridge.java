package com.kubryan.sfutilitybridge.crusher;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.crusher.CrushingRecipeCatalog.CompressedTier;
import com.kubryan.sfutilitybridge.crusher.CrushingRecipeCatalog.DynamicAddonRecipe;
import com.kubryan.sfutilitybridge.crusher.CrushingRecipeCatalog.OutputToken;
import io.github.thebusybiscuit.slimefun4.api.items.SlimefunItem;
import io.github.thebusybiscuit.slimefun4.api.recipes.RecipeType;
import io.github.thebusybiscuit.slimefun4.implementation.Slimefun;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 執行期零硬依賴 Slimefun 51 插件深度整合橋接器：
 * <ul>
 *     <li>自動掃描 {@code Slimefun.getRegistry().getEnabledSlimefunItems()} 並匯入所有已安裝擴充註冊於
 *     {@code ORE_CRUSHER} 與 {@code GRIND_STONE} 的單格安全配方（附雙向循環反刷守衛與設定黑名單）。</li>
 *     <li>自動掃描擴充單格 1:1 {@code *_DUST / *_POWDER → *_INGOT} 冶煉配方，支援高溫電弧燒結模塊。</li>
 *     <li>自動偵測 {@code InfinityExpansion}、{@code CompressionCraft}、{@code FluffyMachines} 之 1×～5× 壓縮圓石 ID。</li>
 * </ul>
 */
public final class SlimefunCrushingRegistryBridge {

    private final SFUtilityBridge plugin;

    private volatile Map<String, DynamicAddonRecipe> oreCrusherMap = Map.of();
    private volatile Map<String, DynamicAddonRecipe> grindStoneMap = Map.of();
    private volatile Map<String, OutputToken> dynamicDustToIngot = Map.of();
    private volatile Map<String, Integer> compressedCobbleMultipliers = Map.of();
    private volatile List<CompressedTier> availableCompressedTiers = List.of();
    private volatile Set<String> integratedAddonNames = Set.of();

    public SlimefunCrushingRegistryBridge(SFUtilityBridge plugin) {
        this.plugin = plugin;
    }

    public Map<String, DynamicAddonRecipe> oreCrusherRecipes() { return oreCrusherMap; }
    public Map<String, DynamicAddonRecipe> grindStoneRecipes() { return grindStoneMap; }
    public Map<String, OutputToken> dynamicDustToIngot() { return dynamicDustToIngot; }
    public List<CompressedTier> availableCompressedTiers() { return availableCompressedTiers; }
    public Set<String> integratedAddonNames() { return integratedAddonNames; }

    public int getCompressedCobbleMultiplier(@Nullable String slimefunId) {
        if (slimefunId == null || slimefunId.isBlank()) return 0;
        return compressedCobbleMultipliers.getOrDefault(slimefunId.trim().toUpperCase(Locale.ROOT), 0);
    }

    public @Nullable ItemStack createOutputItem(OutputToken token) {
        if (token == null || token.amount() <= 0) return null;
        if (token.slimefunId() != null) {
            SlimefunItem sf = SlimefunItem.getById(token.slimefunId());
            if (sf == null || sf.getItem() == null || sf.getItem().getType().isAir()) {
                return null;
            }
            ItemStack out = sf.getItem().clone();
            out.setAmount(Math.min(out.getMaxStackSize(), token.amount()));
            return out;
        }
        if (token.vanillaMaterial() != null && !token.vanillaMaterial().isAir()) {
            return new ItemStack(token.vanillaMaterial(), Math.min(token.vanillaMaterial().getMaxStackSize(), token.amount()));
        }
        return null;
    }

    public void rebuildFromRegistry() {
        if (!Bukkit.getPluginManager().isPluginEnabled("Slimefun")) {
            clearAll();
            return;
        }

        var cfg = plugin.getConfig();
        boolean importOreCrusher = cfg.getBoolean("crushing-mill.addons.import-ore-crusher", true);
        boolean importGrindStone = cfg.getBoolean("crushing-mill.addons.import-grind-stone", true);
        boolean importAddonSmelt = cfg.getBoolean("crushing-mill.addons.import-addon-smelting", true);
        Set<String> blacklist = new HashSet<>();
        for (String id : cfg.getStringList("crushing-mill.addons.disabled-recipe-ids")) {
            if (id != null && !id.isBlank()) {
                blacklist.add(id.trim().toUpperCase(Locale.ROOT));
            }
        }

        List<DynamicAddonRecipe> rawOre = new ArrayList<>();
        List<DynamicAddonRecipe> rawGrind = new ArrayList<>();
        Map<String, OutputToken> extSmelt = new HashMap<>();
        Set<String> addons = new LinkedHashSet<>();

        List<SlimefunItem> allItems;
        try {
            allItems = Slimefun.getRegistry().getEnabledSlimefunItems();
        } catch (Throwable ex) {
            plugin.getLogger().warning("[CrushingMill] 掃描 Slimefun Registry 失敗：" + ex.getMessage());
            clearAll();
            return;
        }

        for (SlimefunItem item : allItems) {
            if (item == null || item.getItem() == null || item.getItem().getType().isAir()) continue;
            RecipeType rt = item.getRecipeType();
            if (rt == null || rt.getKey() == null) continue;
            String rtKey = rt.getKey().getKey().toLowerCase(Locale.ROOT);
            String addonName = (item.getAddon() != null && item.getAddon().getName() != null)
                    ? item.getAddon().getName()
                    : "Slimefun";

            ItemStack[] recipe = item.getRecipe();
            SingleInput single = extractSingleInput(recipe);
            if (single == null) continue;

            ItemStack outStack = item.getRecipeOutput();
            if (outStack == null || outStack.getType().isAir() || outStack.getAmount() <= 0) {
                outStack = item.getItem();
            }
            SlimefunItem outSf = SlimefunItem.getByItem(outStack);
            OutputToken outToken = (outSf != null)
                    ? OutputToken.slimefun(outSf.getId(), outStack.getAmount())
                    : OutputToken.vanilla(outStack.getType(), outStack.getAmount());

            if (importOreCrusher && "ore_crusher".equals(rtKey)) {
                boolean fortuneOk = CrushingRecipeCatalog.isAddonFortuneEligible(addonName, single.sfId());
                rawOre.add(new DynamicAddonRecipe(single.tokenKey(), single.amount(), outToken, addonName, false, fortuneOk));
                addons.add(addonName);
            } else if (importGrindStone && "grind_stone".equals(rtKey)) {
                rawGrind.add(new DynamicAddonRecipe(single.tokenKey(), single.amount(), outToken, addonName, true, false));
                addons.add(addonName);
            } else if (importAddonSmelt && ("smeltery".equals(rtKey) || "furnace".equals(rtKey) || "electric_ingot_factory".equals(rtKey))) {
                // 嚴格只收錄「單格 1:1 擴充金屬粉 → 金屬錠」配方，絕不納入多料合金或非金屬加工
                if (single.amount() == 1 && single.sfId() != null && outStack.getAmount() == 1) {
                    String inId = single.sfId().toUpperCase(Locale.ROOT);
                    String outId = (outSf != null) ? outSf.getId().toUpperCase(Locale.ROOT) : outStack.getType().name();
                    if ((inId.endsWith("_DUST") || inId.endsWith("_POWDER"))
                            && outId.endsWith("_INGOT")
                            && !inId.equals(outId)) {
                        extSmelt.putIfAbsent(inId, outToken);
                        addons.add(addonName);
                    }
                }
            }
        }

        this.oreCrusherMap = Collections.unmodifiableMap(
                CrushingRecipeCatalog.filterSafeDynamicRecipes(rawOre, blacklist)
        );
        this.grindStoneMap = Collections.unmodifiableMap(
                CrushingRecipeCatalog.filterSafeDynamicRecipes(rawGrind, blacklist)
        );
        this.dynamicDustToIngot = Collections.unmodifiableMap(extSmelt);

        // 掃描伺服器已實際安裝的壓縮圓石 ID（支援 InfinityExpansion / CompressionCraft / FluffyMachines 1×～5×）
        Map<String, Integer> compMap = new LinkedHashMap<>();
        List<CompressedTier> tiers = new ArrayList<>();
        ConfigurationSection compSec = cfg.getConfigurationSection("crushing-mill.compressed-cobblestone");
        Map<String, Integer> configured = new LinkedHashMap<>();
        if (compSec != null && !compSec.getKeys(false).isEmpty()) {
            for (String k : compSec.getKeys(false)) {
                int mult = compSec.getInt(k, 0);
                if (mult >= 9 && mult <= 100_000) {
                    configured.put(k.trim().toUpperCase(Locale.ROOT), mult);
                }
            }
        } else {
            // 內建預設覆蓋 InfinityExpansion / CompressionCraft / FluffyMachines 常見壓縮圓石 ID
            configured.put("COMPRESSED_COBBLESTONE_1", 9);
            configured.put("COMPRESSED_COBBLESTONE_2", 81);
            configured.put("COMPRESSED_COBBLESTONE_3", 729);
            configured.put("COMPRESSED_COBBLESTONE_4", 6561);
            configured.put("COMPRESSED_COBBLESTONE_5", 59049);
            configured.put("COBBLESTONE_1", 9);
            configured.put("COBBLESTONE_2", 81);
            configured.put("COBBLESTONE_3", 729);
            configured.put("COBBLESTONE_4", 6561);
            configured.put("COBBLESTONE_5", 59049);
        }

        // 每個倍率選 1 個實際存在於伺服器 Slimefun Registry 的代表 ID（供拆機貪婪打包退款用）
        Map<Integer, String> bestRepPerMult = new HashMap<>();
        for (Map.Entry<String, Integer> entry : configured.entrySet()) {
            SlimefunItem sf = SlimefunItem.getById(entry.getKey());
            if (sf != null && !sf.isDisabled()) {
                compMap.put(entry.getKey(), entry.getValue());
                bestRepPerMult.putIfAbsent(entry.getValue(), entry.getKey());
                if (sf.getAddon() != null && sf.getAddon().getName() != null) {
                    addons.add(sf.getAddon().getName());
                }
            }
        }
        for (Map.Entry<Integer, String> e : bestRepPerMult.entrySet()) {
            tiers.add(new CompressedTier(e.getValue(), e.getKey()));
        }
        tiers.sort(Comparator.comparingInt(CompressedTier::cobbleMultiplier).reversed());

        this.compressedCobbleMultipliers = Collections.unmodifiableMap(compMap);
        this.availableCompressedTiers = Collections.unmodifiableList(tiers);
        this.integratedAddonNames = Collections.unmodifiableSet(addons);

        plugin.getLogger().info(
                "[CrushingMill] Slimefun 擴充橋接完成：整合 " + addons.size() + " 個插件（"
                        + oreCrusherMap.size() + " 條 ORE_CRUSHER、"
                        + grindStoneMap.size() + " 條 GRIND_STONE、"
                        + dynamicDustToIngot.size() + " 條擴充燒結、"
                        + compMap.size() + " 種壓縮圓石）。"
        );
    }

    private void clearAll() {
        this.oreCrusherMap = Map.of();
        this.grindStoneMap = Map.of();
        this.dynamicDustToIngot = Map.of();
        this.compressedCobbleMultipliers = Map.of();
        this.availableCompressedTiers = List.of();
        this.integratedAddonNames = Set.of();
    }

    private record SingleInput(String tokenKey, @Nullable String sfId, int amount) {
    }

    private static @Nullable SingleInput extractSingleInput(@Nullable ItemStack[] recipe) {
        if (recipe == null || recipe.length == 0) return null;
        ItemStack found = null;
        for (ItemStack slot : recipe) {
            if (slot == null || slot.getType().isAir() || slot.getAmount() <= 0) continue;
            if (found != null) {
                // 多格配方不屬於單格粉碎／研磨
                return null;
            }
            found = slot;
        }
        if (found == null) return null;
        SlimefunItem sf = SlimefunItem.getByItem(found);
        String sfId = (sf != null) ? sf.getId() : null;
        String key = CrushingRecipeCatalog.toTokenKey(sfId, found.getType());
        if (key.isBlank()) return null;
        return new SingleInput(key, sfId, found.getAmount());
    }
}
