package com.kubryan.sfutilitybridge.enchant;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import com.kubryan.sfutilitybridge.lore.LoreSectionCoordinator;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 特殊附魔 PDC 讀寫、Lore 同步與特殊附魔書建立工具。
 */
public final class SpecialEnchantUtil {

    private final SFUtilityBridge plugin;
    private final NamespacedKey enchantsKey;
    private final NamespacedKey bookFlagKey;
    private final NamespacedKey insuredBrokenKey;

    public SpecialEnchantUtil(SFUtilityBridge plugin) {
        this.plugin = plugin;
        this.enchantsKey = new NamespacedKey(plugin, "special_enchants");
        this.bookFlagKey = new NamespacedKey(plugin, "special_enchant_book");
        this.insuredBrokenKey = new NamespacedKey(plugin, "special_insured_broken");
        LoreSectionCoordinator.registerSpecialEnchantDetector(this::isSpecialEnchantLoreLine);
    }

    public boolean isSpecialBook(ItemStack item) {
        if (item == null || item.getType() != Material.ENCHANTED_BOOK || !item.hasItemMeta()) {
            return false;
        }
        return item.getItemMeta().getPersistentDataContainer().has(bookFlagKey, PersistentDataType.BYTE);
    }

    public boolean isInsuredBroken(ItemStack item) {
        if (item == null || item.getType().isAir() || !item.hasItemMeta()) {
            return false;
        }
        return item.getItemMeta().getPersistentDataContainer().has(insuredBrokenKey, PersistentDataType.BYTE);
    }

    public void setInsuredBroken(ItemStack item, boolean broken) {
        if (item == null || item.getType().isAir()) {
            return;
        }
        ItemMeta meta = item.getItemMeta();
        if (meta == null) {
            return;
        }
        PersistentDataContainer pdc = meta.getPersistentDataContainer();
        if (broken) {
            pdc.set(insuredBrokenKey, PersistentDataType.BYTE, (byte) 1);
        } else {
            pdc.remove(insuredBrokenKey);
        }
        item.setItemMeta(meta);
        rebuildLore(item);
        if (plugin.getAffixManager() != null) {
            plugin.getAffixManager().syncItemAttributesAndLore(item);
        }
    }

    public Map<SpecialEnchantment, Integer> getEnchants(ItemStack item) {
        Map<SpecialEnchantment, Integer> map = new LinkedHashMap<>();
        if (item == null || item.getType().isAir() || !item.hasItemMeta()) {
            return map;
        }
        String raw = item.getItemMeta().getPersistentDataContainer().get(enchantsKey, PersistentDataType.STRING);
        if (raw == null || raw.isBlank()) {
            return map;
        }
        for (String entry : raw.split(",")) {
            String[] parts = entry.split(":");
            if (parts.length != 2) continue;
            SpecialEnchantment ench = SpecialEnchantment.fromId(parts[0]);
            if (ench == null) continue;
            try {
                int lvl = Math.clamp(Integer.parseInt(parts[1]), 1, ench.getMaxLevel());
                map.put(ench, lvl);
            } catch (NumberFormatException ignored) {
            }
        }
        return map;
    }

    public int getLevel(ItemStack item, SpecialEnchantment enchant) {
        if (item == null || enchant == null) {
            return 0;
        }
        return getEnchants(item).getOrDefault(enchant, 0);
    }

    public boolean hasEnchant(ItemStack item, SpecialEnchantment enchant) {
        return getLevel(item, enchant) > 0;
    }

    public void setEnchants(ItemStack item, Map<SpecialEnchantment, Integer> enchants) {
        if (item == null || item.getType().isAir()) {
            return;
        }
        ItemMeta meta = item.getItemMeta();
        if (meta == null) {
            return;
        }
        PersistentDataContainer pdc = meta.getPersistentDataContainer();
        if (enchants == null || enchants.isEmpty()) {
            pdc.remove(enchantsKey);
            if (!meta.hasEnchants()) {
                meta.setEnchantmentGlintOverride(null);
            }
        } else {
            StringBuilder sb = new StringBuilder();
            for (Map.Entry<SpecialEnchantment, Integer> e : enchants.entrySet()) {
                if (e.getValue() == null || e.getValue() <= 0) continue;
                if (!sb.isEmpty()) sb.append(',');
                int lvl = Math.clamp(e.getValue(), 1, e.getKey().getMaxLevel());
                sb.append(e.getKey().getId()).append(':').append(lvl);
            }
            if (sb.isEmpty()) {
                pdc.remove(enchantsKey);
            } else {
                pdc.set(enchantsKey, PersistentDataType.STRING, sb.toString());
                meta.setEnchantmentGlintOverride(true);
            }
        }
        item.setItemMeta(meta);
        rebuildLore(item);
        if (plugin.getAffixManager() != null) {
            plugin.getAffixManager().syncItemAttributesAndLore(item);
        }
    }

    /**
     * 建立一本帶有指定特殊附魔的「特殊附魔書」。
     */
    public ItemStack createSpecialBook(Map<SpecialEnchantment, Integer> enchants) {
        ItemStack book = new ItemStack(Material.ENCHANTED_BOOK, 1);
        ItemMeta meta = book.getItemMeta();
        if (meta != null) {
            boolean hasOnlyCurse = !enchants.isEmpty() && enchants.keySet().stream().allMatch(SpecialEnchantment::isCurse);
            meta.displayName(BaseMenu.colorizeItemText(hasOnlyCurse ? "&c&l特殊詛咒附魔書" : "&d&l特殊附魔書"));
            meta.getPersistentDataContainer().set(bookFlagKey, PersistentDataType.BYTE, (byte) 1);
            meta.setEnchantmentGlintOverride(true);
            book.setItemMeta(meta);
        }
        setEnchants(book, enchants);
        return book;
    }

    public ItemStack createSingleBook(SpecialEnchantment enchant, int level) {
        return createSingleBook(enchant, level, false);
    }

    public ItemStack createSingleBook(SpecialEnchantment enchant, int level, boolean compactForBedrock) {
        Map<SpecialEnchantment, Integer> map = new LinkedHashMap<>();
        map.put(enchant, Math.clamp(level, 1, enchant.getMaxLevel()));
        ItemStack book = createSpecialBook(map);
        if (compactForBedrock) {
            applyCompactBookLore(book, enchant, Math.clamp(level, 1, enchant.getMaxLevel()));
        }
        return book;
    }

    private void applyCompactBookLore(ItemStack book, SpecialEnchantment ench, int level) {
        ItemMeta meta = book.getItemMeta();
        if (meta == null) return;
        List<Component> compact = new ArrayList<>();
        compact.add(BaseMenu.colorizeItemText(ench.formatDisplayLine(level) + " &8[" + ench.getTargetGroup().getLabel() + "]"));
        compact.add(BaseMenu.colorizeItemText("&7" + ench.getDescription()));
        meta.lore(compact);
        book.setItemMeta(meta);
    }

    /**
     * 檢查特殊附魔是否與目標物品現有的原版附魔或特殊附魔衝突。
     */
    public boolean hasConflict(ItemStack target, SpecialEnchantment candidate, Map<SpecialEnchantment, Integer> existingSpecials) {
        if (target != null && target.hasItemMeta()) {
            for (Enchantment vanilla : target.getEnchantments().keySet()) {
                if (candidate.conflictsWithVanilla(vanilla)) {
                    return true;
                }
            }
        }
        if (existingSpecials != null) {
            for (SpecialEnchantment other : existingSpecials.keySet()) {
                if (candidate.conflictsWithSpecial(other)) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * 乾淨重繪物品上的特殊附魔 Lore（透過 LoreSectionCoordinator 保留原版／Slimefun／詞綴／飽食度等區段）。
     */
    public void rebuildLore(ItemStack item) {
        if (item == null || item.getType().isAir()) {
            return;
        }
        ItemMeta meta = item.getItemMeta();
        if (meta == null) {
            return;
        }
        boolean isBook = isSpecialBook(item);
        Map<SpecialEnchantment, Integer> enchants = getEnchants(item);
        boolean broken = isInsuredBroken(item);

        if (isBook) {
            List<Component> newLore = new ArrayList<>();
            for (Map.Entry<SpecialEnchantment, Integer> e : enchants.entrySet()) {
                SpecialEnchantment ench = e.getKey();
                int lvl = e.getValue();
                newLore.add(BaseMenu.colorizeItemText(ench.formatDisplayLine(lvl)));
                newLore.add(BaseMenu.colorizeItemText("&8  ▸ " + ench.getDescription()));
                newLore.add(BaseMenu.colorizeItemText("&8  ▸ 適用部位：&f" + ench.getTargetGroup().getLabel()
                        + (ench.isCurse() ? " &c（砂輪無法移除）" : "")));
            }
            newLore.add(BaseMenu.colorizeItemText("&8&m────────────────────"));
            newLore.add(BaseMenu.colorizeItemText("&e▸ 鐵砧可敲上對應裝備，或同階合書升一級"));
            meta.lore(newLore.isEmpty() ? null : newLore);
            item.setItemMeta(meta);
            return;
        }

        // 一般裝備／工具：透過 LoreSectionCoordinator 寫入最上方 SPECIAL_ENCHANT 區段
        List<Component> specialSection = new ArrayList<>();
        for (Map.Entry<SpecialEnchantment, Integer> e : enchants.entrySet()) {
            specialSection.add(BaseMenu.colorizeItemText(e.getKey().formatDisplayLine(e.getValue())));
        }
        if (broken) {
            specialSection.add(BaseMenu.colorizeItemText("&c[保險觸發・待修復] 請修復耐久後恢復使用"));
        }
        LoreSectionCoordinator.replaceSection(item, LoreSectionCoordinator.Section.SPECIAL_ENCHANT, specialSection);
    }

    private boolean isSpecialEnchantLoreLine(Component line) {
        String plain = PlainTextComponentSerializer.plainText().serialize(line).trim();
        if (plain.startsWith("[保險觸發・待修復]")
                || plain.startsWith("▸ 適用部位：")
                || plain.startsWith("▸ 鐵砧可敲上對應裝備")) {
            return true;
        }
        for (SpecialEnchantment e : SpecialEnchantment.values()) {
            if (plain.equals(e.getDisplayName()) || plain.startsWith(e.getDisplayName() + " ")) {
                return true;
            }
            if (plain.contains(e.getDescription())) {
                return true;
            }
        }
        return false;
    }
}
