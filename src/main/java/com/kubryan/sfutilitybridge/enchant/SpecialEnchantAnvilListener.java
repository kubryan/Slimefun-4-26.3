package com.kubryan.sfutilitybridge.enchant;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import org.bukkit.Material;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.enchantment.EnchantItemEvent;
import org.bukkit.event.inventory.PrepareAnvilEvent;
import org.bukkit.event.inventory.PrepareGrindstoneEvent;
import org.bukkit.event.player.PlayerItemMendEvent;
import org.bukkit.inventory.AnvilInventory;
import org.bukkit.inventory.GrindstoneInventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.Damageable;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.Repairable;
import org.bukkit.inventory.view.AnvilView;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 特殊附魔的鐵砧、砂輪與附魔台整合監聽器：
 * <ul>
 *     <li>鐵砧：書 + 書（同階升一級）、裝備 + 書（檢查部位與衝突）、裝備 + 裝備（合併繼承特殊附魔）、修復後解除「保險」鎖定。</li>
 *     <li>砂輪：移除一般特殊附魔，保留紅字負面詛咒；特殊附魔書放進砂輪會洗回普通書。</li>
 *     <li>附魔台：對已有特殊附魔的物品附魔時，自動過濾與其衝突的原版附魔。</li>
 * </ul>
 */
public final class SpecialEnchantAnvilListener implements Listener {

    private final SFUtilityBridge plugin;
    private final SpecialEnchantUtil util;

    public SpecialEnchantAnvilListener(SFUtilityBridge plugin, SpecialEnchantUtil util) {
        this.plugin = plugin;
        this.util = util;
    }

    @EventHandler(priority = EventPriority.NORMAL)
    public void onPrepareAnvil(PrepareAnvilEvent event) {
        AnvilInventory inv = event.getInventory();
        ItemStack left = inv.getFirstItem();
        ItemStack right = inv.getSecondItem();
        if (left == null || left.getType().isAir()) {
            return;
        }

        // 若原版產物把已修復的保險裝備修好了，自動解除待修復鎖定
        ItemStack vanillaResult = event.getResult();
        if (vanillaResult != null && !vanillaResult.getType().isAir() && util.isInsuredBroken(vanillaResult)) {
            if (!isAtMinDurability(vanillaResult)) {
                ItemStack fixed = vanillaResult.clone();
                util.setInsuredBroken(fixed, false);
                event.setResult(fixed);
                vanillaResult = fixed;
            }
        }

        if (right == null || right.getType().isAir()) {
            return;
        }

        boolean leftIsBook = util.isSpecialBook(left);
        boolean rightIsBook = util.isSpecialBook(right);
        Map<SpecialEnchantment, Integer> leftEnchants = util.getEnchants(left);
        Map<SpecialEnchantment, Integer> rightEnchants = util.getEnchants(right);

        if (leftEnchants.isEmpty() && rightEnchants.isEmpty()) {
            return;
        }

        AnvilView view = event.getView();

        // 情況 1：特殊附魔書 + 特殊附魔書
        if (leftIsBook && rightIsBook) {
            Map<SpecialEnchantment, Integer> merged = new LinkedHashMap<>(leftEnchants);
            int addedLevels = 0;
            boolean changed = false;

            for (Map.Entry<SpecialEnchantment, Integer> e : rightEnchants.entrySet()) {
                SpecialEnchantment ench = e.getKey();
                int rLvl = e.getValue();
                if (util.hasConflict(null, ench, merged)) {
                    continue;
                }
                int lLvl = merged.getOrDefault(ench, 0);
                int finalLvl;
                if (lLvl == 0) {
                    finalLvl = rLvl;
                } else if (lLvl == rLvl && lLvl < ench.getMaxLevel()) {
                    finalLvl = lLvl + 1;
                } else {
                    finalLvl = Math.max(lLvl, rLvl);
                }
                if (finalLvl > lLvl) {
                    merged.put(ench, finalLvl);
                    addedLevels += finalLvl;
                    changed = true;
                }
            }
            if (!changed) {
                return;
            }

            ItemStack resultBook = util.createSpecialBook(merged);
            int priorCost = getPriorWorkCost(left) + getPriorWorkCost(right);
            int totalCost = Math.max(1, priorCost + addedLevels * 2);
            incrementRepairCost(resultBook, left, right);
            view.setRepairCost(totalCost);
            event.setResult(resultBook);
            return;
        }

        // 情況 2：裝備／工具 + 特殊附魔書
        if (!leftIsBook && rightIsBook) {
            Map<SpecialEnchantment, Integer> merged = new LinkedHashMap<>(leftEnchants);
            int addedLevels = 0;
            boolean changed = false;

            for (Map.Entry<SpecialEnchantment, Integer> e : rightEnchants.entrySet()) {
                SpecialEnchantment ench = e.getKey();
                int rLvl = e.getValue();
                if (!ench.canApplyTo(left)) {
                    continue;
                }
                if (util.hasConflict(left, ench, merged)) {
                    continue;
                }
                int lLvl = merged.getOrDefault(ench, 0);
                int finalLvl;
                if (lLvl == 0) {
                    finalLvl = rLvl;
                } else if (lLvl == rLvl && lLvl < ench.getMaxLevel()) {
                    finalLvl = lLvl + 1;
                } else {
                    finalLvl = Math.max(lLvl, rLvl);
                }
                if (finalLvl > lLvl) {
                    merged.put(ench, finalLvl);
                    addedLevels += finalLvl;
                    changed = true;
                }
            }

            if (!changed) {
                return;
            }

            ItemStack result = left.clone();
            util.setEnchants(result, merged);
            int priorCost = getPriorWorkCost(left) + getPriorWorkCost(right);
            int totalCost = Math.max(1, priorCost + addedLevels * 2);
            incrementRepairCost(result, left, right);
            view.setRepairCost(totalCost);
            event.setResult(result);
            return;
        }

        // 情況 3：同種裝備 + 同種裝備（將右欄特殊附魔合併至原版鐵砧結果）
        if (!leftIsBook && !rightIsBook && left.getType() == right.getType() && !rightEnchants.isEmpty()) {
            ItemStack base = (vanillaResult != null && !vanillaResult.getType().isAir())
                    ? vanillaResult.clone()
                    : left.clone();
            Map<SpecialEnchantment, Integer> merged = new LinkedHashMap<>(leftEnchants);
            int addedLevels = 0;
            boolean changed = false;

            for (Map.Entry<SpecialEnchantment, Integer> e : rightEnchants.entrySet()) {
                SpecialEnchantment ench = e.getKey();
                int rLvl = e.getValue();
                if (!ench.canApplyTo(base)) {
                    continue;
                }
                if (util.hasConflict(base, ench, merged)) {
                    continue;
                }
                int lLvl = merged.getOrDefault(ench, 0);
                int finalLvl;
                if (lLvl == 0) {
                    finalLvl = rLvl;
                } else if (lLvl == rLvl && lLvl < ench.getMaxLevel()) {
                    finalLvl = lLvl + 1;
                } else {
                    finalLvl = Math.max(lLvl, rLvl);
                }
                if (finalLvl > lLvl) {
                    merged.put(ench, finalLvl);
                    addedLevels += finalLvl;
                    changed = true;
                }
            }

            if (changed) {
                util.setEnchants(base, merged);
                int baseCost = Math.max(0, view.getRepairCost());
                view.setRepairCost(Math.max(1, baseCost + addedLevels * 2));
                if (util.isInsuredBroken(base) && !isAtMinDurability(base)) {
                    util.setInsuredBroken(base, false);
                }
                event.setResult(base);
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onPrepareGrindstone(PrepareGrindstoneEvent event) {
        GrindstoneInventory inv = event.getInventory();
        ItemStack upper = inv.getUpperItem();
        ItemStack lower = inv.getLowerItem();

        boolean upperHas = upper != null && !util.getEnchants(upper).isEmpty();
        boolean lowerHas = lower != null && !util.getEnchants(lower).isEmpty();
        if (!upperHas && !lowerHas) {
            return;
        }

        // 單獨放入一本特殊附魔書：全部洗掉變回普通書
        if (upperHas && (lower == null || lower.getType().isAir()) && util.isSpecialBook(upper)) {
            event.setResult(new ItemStack(Material.BOOK, 1));
            return;
        }
        if (lowerHas && (upper == null || upper.getType().isAir()) && util.isSpecialBook(lower)) {
            event.setResult(new ItemStack(Material.BOOK, 1));
            return;
        }

        ItemStack source = upperHas ? upper : lower;
        ItemStack result = event.getResult();
        if (result == null || result.getType().isAir()) {
            // 若物品沒有原版附魔只有特殊附魔，手動建立洗魔後結果
            if ((upper == null || upper.getType().isAir()) || (lower == null || lower.getType().isAir())) {
                result = source.clone();
            } else {
                return;
            }
        } else {
            result = result.clone();
        }

        // 移除所有一般特殊附魔，僅保留負面詛咒
        Map<SpecialEnchantment, Integer> keptCurses = new LinkedHashMap<>();
        if (upperHas) {
            util.getEnchants(upper).forEach((k, v) -> {
                if (k.isCurse()) keptCurses.put(k, v);
            });
        }
        if (lowerHas) {
            util.getEnchants(lower).forEach((k, v) -> {
                if (k.isCurse()) keptCurses.merge(k, v, Math::max);
            });
        }

        // 若完全沒有一般特殊附魔可移除且原本沒有原版附魔，避免把純詛咒裝白洗一次
        boolean hadNonCurse = (upperHas && util.getEnchants(upper).keySet().stream().anyMatch(e -> !e.isCurse()))
                || (lowerHas && util.getEnchants(lower).keySet().stream().anyMatch(e -> !e.isCurse()));
        if (!hadNonCurse && event.getResult() == null) {
            return;
        }

        util.setEnchants(result, keptCurses);
        event.setResult(result);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onEnchantItem(EnchantItemEvent event) {
        ItemStack item = event.getItem();
        Map<SpecialEnchantment, Integer> specials = util.getEnchants(item);
        if (specials.isEmpty()) {
            return;
        }
        // 移除與既有特殊附魔衝突的原版附魔
        event.getEnchantsToAdd().entrySet().removeIf(entry -> {
            Enchantment vanilla = entry.getKey();
            for (SpecialEnchantment s : specials.keySet()) {
                if (s.conflictsWithVanilla(vanilla)) {
                    return true;
                }
            }
            return false;
        });
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onItemMend(PlayerItemMendEvent event) {
        ItemStack item = event.getItem();
        if (util.isInsuredBroken(item) && event.getRepairAmount() > 0) {
            plugin.getServer().getScheduler().runTask(plugin, () -> {
                if (!isAtMinDurability(item)) {
                    util.setInsuredBroken(item, false);
                }
            });
        }
    }

    private static int getPriorWorkCost(ItemStack item) {
        if (item == null || !item.hasItemMeta()) {
            return 0;
        }
        if (item.getItemMeta() instanceof Repairable rep) {
            return Math.max(0, rep.getRepairCost());
        }
        return 0;
    }

    private static void incrementRepairCost(ItemStack result, ItemStack left, ItemStack right) {
        ItemMeta meta = result.getItemMeta();
        if (meta instanceof Repairable rep) {
            int maxPrev = Math.max(getPriorWorkCost(left), getPriorWorkCost(right));
            rep.setRepairCost(maxPrev * 2 + 1);
            result.setItemMeta(meta);
        }
    }

    private static boolean isAtMinDurability(ItemStack item) {
        if (item == null || !item.hasItemMeta()) {
            return false;
        }
        int maxDur = item.getType().getMaxDurability();
        if (maxDur <= 0) {
            return false;
        }
        if (item.getItemMeta() instanceof Damageable dmg) {
            return dmg.getDamage() >= maxDur - 1;
        }
        return false;
    }
}
