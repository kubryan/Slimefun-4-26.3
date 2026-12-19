package com.kubryan.sfutilitybridge.apotheosis;

import org.bukkit.Material;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.PrepareAnvilEvent;
import org.bukkit.inventory.AnvilInventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.EnchantmentStorageMeta;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.Repairable;
import org.bukkit.inventory.view.AnvilView;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 鐵砧突破原版附魔上限合成監聽器：
 * <ul>
 *     <li>支援「書 + 書」、「裝備 + 書」、「裝備 + 同類裝備」三種組合。</li>
 *     <li>保留已突破上限的等級不被原版鐵砧截斷，並允許同階滿等附魔向上合併至設定上限（預設 +2、硬上限 8）。</li>
 *     <li>僅當輸入或輸出包含超上限附魔時介入，避免干擾一般原版鐵砧配方與花費。</li>
 *     <li>於 {@link EventPriority#NORMAL} 執行，交由 {@code AnvilPenaltyManager}（{@code HIGH}）接續解除 40 級上限與提示實際花費。</li>
 * </ul>
 */
public final class OverCapAnvilListener implements Listener {

    private final ApotheosisConfig config;

    public OverCapAnvilListener(ApotheosisConfig config) {
        this.config = config;
    }

    @EventHandler(priority = EventPriority.NORMAL)
    public void onPrepareAnvil(PrepareAnvilEvent event) {
        if (!config.isOverCapEnabled()) {
            return;
        }
        AnvilInventory inv = event.getInventory();
        ItemStack left = inv.getFirstItem();
        ItemStack right = inv.getSecondItem();
        if (left == null || left.getType().isAir() || right == null || right.getType().isAir()) {
            return;
        }

        boolean leftIsBook = left.getType() == Material.ENCHANTED_BOOK;
        boolean rightIsBook = right.getType() == Material.ENCHANTED_BOOK;
        boolean sameItem = left.getType() == right.getType();
        if (!rightIsBook && !sameItem) {
            return;
        }

        Map<Enchantment, Integer> leftEnchants = readEnchants(left, leftIsBook);
        Map<Enchantment, Integer> rightEnchants = readEnchants(right, rightIsBook);
        if (leftEnchants.isEmpty() && rightEnchants.isEmpty()) {
            return;
        }

        int extraLevels = config.getOverCapExtraLevels();
        int hardMax = config.getOverCapHardMaxLevel();
        int costPerOver = config.getOverCapAnvilExtraCostPerLevel();

        Map<Enchantment, Integer> merged = new LinkedHashMap<>(leftEnchants);
        boolean involvesOverCap = containsOverCap(leftEnchants) || containsOverCap(rightEnchants);
        boolean changed = false;
        int surcharge = 0;

        for (Map.Entry<Enchantment, Integer> entry : rightEnchants.entrySet()) {
            Enchantment ench = entry.getKey();
            int rLvl = entry.getValue();
            if (rLvl <= 0) {
                continue;
            }
            if (!leftIsBook && !ench.canEnchantItem(left)) {
                continue;
            }
            if (hasConflict(ench, merged)) {
                continue;
            }
            int vanillaMax = ench.getMaxLevel();
            int effectiveMax = OverCapEnchantCalculator.effectiveMaxLevel(vanillaMax, extraLevels, hardMax);
            int lLvl = merged.getOrDefault(ench, 0);
            int targetLvl = OverCapEnchantCalculator.mergedLevel(lLvl, rLvl, vanillaMax, effectiveMax);

            if (targetLvl > vanillaMax) {
                involvesOverCap = true;
            }
            if (targetLvl > lLvl) {
                merged.put(ench, targetLvl);
                changed = true;
                surcharge += OverCapEnchantCalculator.computeOverLevelSurcharge(targetLvl, vanillaMax, costPerOver);
            }
        }

        if (!involvesOverCap) {
            return;
        }

        // 若既有左側附魔本身超上限且右側未帶來變化（例如純改名或修耐久），僅在原版結果被降級時補回超上限等級
        ItemStack vanillaResult = event.getResult();
        if (!changed) {
            if (vanillaResult == null || vanillaResult.getType().isAir()) {
                return;
            }
            Map<Enchantment, Integer> resultEnchants = readEnchants(vanillaResult, leftIsBook);
            boolean clampedByVanilla = false;
            for (Map.Entry<Enchantment, Integer> e : merged.entrySet()) {
                if (resultEnchants.getOrDefault(e.getKey(), 0) < e.getValue()) {
                    clampedByVanilla = true;
                    break;
                }
            }
            if (!clampedByVanilla) {
                return;
            }
        }

        ItemStack result = (vanillaResult != null && !vanillaResult.getType().isAir())
                ? vanillaResult.clone()
                : left.clone();
        if (leftIsBook) {
            result.setAmount(1);
        }

        writeEnchants(result, leftIsBook, merged);

        AnvilView view = event.getView();
        int baseCost = (vanillaResult != null && !vanillaResult.getType().isAir())
                ? Math.max(1, view.getRepairCost())
                : Math.max(1, getPriorWorkCost(left) + getPriorWorkCost(right) + countAddedLevels(leftEnchants, merged));
        int finalCost = baseCost + surcharge;

        if (vanillaResult == null || vanillaResult.getType().isAir()) {
            incrementRepairCost(result, left, right);
        }
        view.setRepairCost(finalCost);
        event.setResult(result);
    }

    private static Map<Enchantment, Integer> readEnchants(ItemStack item, boolean isBook) {
        ItemMeta meta = item.getItemMeta();
        if (meta == null) {
            return Map.of();
        }
        if (isBook && meta instanceof EnchantmentStorageMeta storage) {
            return new LinkedHashMap<>(storage.getStoredEnchants());
        }
        return new LinkedHashMap<>(meta.getEnchants());
    }

    private static void writeEnchants(ItemStack item, boolean isBook, Map<Enchantment, Integer> enchants) {
        ItemMeta meta = item.getItemMeta();
        if (meta == null) {
            return;
        }
        if (isBook && meta instanceof EnchantmentStorageMeta storage) {
            for (Enchantment old : new LinkedHashMap<>(storage.getStoredEnchants()).keySet()) {
                storage.removeStoredEnchant(old);
            }
            for (Map.Entry<Enchantment, Integer> e : enchants.entrySet()) {
                storage.addStoredEnchant(e.getKey(), e.getValue(), true);
            }
            item.setItemMeta(storage);
            return;
        }
        for (Enchantment old : new LinkedHashMap<>(meta.getEnchants()).keySet()) {
            meta.removeEnchant(old);
        }
        for (Map.Entry<Enchantment, Integer> e : enchants.entrySet()) {
            meta.addEnchant(e.getKey(), e.getValue(), true);
        }
        item.setItemMeta(meta);
    }

    private static boolean containsOverCap(Map<Enchantment, Integer> enchants) {
        for (Map.Entry<Enchantment, Integer> e : enchants.entrySet()) {
            if (e.getValue() > e.getKey().getMaxLevel()) {
                return true;
            }
        }
        return false;
    }

    private static boolean hasConflict(Enchantment candidate, Map<Enchantment, Integer> existing) {
        for (Enchantment other : existing.keySet()) {
            if (!other.equals(candidate) && candidate.conflictsWith(other)) {
                return true;
            }
        }
        return false;
    }

    private static int countAddedLevels(Map<Enchantment, Integer> before, Map<Enchantment, Integer> after) {
        int added = 0;
        for (Map.Entry<Enchantment, Integer> e : after.entrySet()) {
            int diff = e.getValue() - before.getOrDefault(e.getKey(), 0);
            if (diff > 0) {
                added += diff;
            }
        }
        return Math.max(1, added);
    }

    private static int getPriorWorkCost(ItemStack item) {
        if (item != null && item.getItemMeta() instanceof Repairable repairable) {
            return Math.max(0, repairable.getRepairCost());
        }
        return 0;
    }

    private static void incrementRepairCost(ItemStack result, ItemStack left, ItemStack right) {
        if (result.getItemMeta() instanceof Repairable repairable) {
            int prior = Math.max(getPriorWorkCost(left), getPriorWorkCost(right));
            repairable.setRepairCost(prior * 2 + 1);
            result.setItemMeta(repairable);
        }
    }
}
