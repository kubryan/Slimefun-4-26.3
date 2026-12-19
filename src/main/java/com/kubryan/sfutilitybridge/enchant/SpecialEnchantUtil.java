package com.kubryan.sfutilitybridge.enchant;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import com.kubryan.sfutilitybridge.lore.LoreSectionCoordinator;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.Damageable;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 特殊附魔 PDC 讀寫、Lore 同步、特殊附魔書建立與跨模組共用效果工具。
 */
public final class SpecialEnchantUtil {

    public static final Map<Material, Material> SMELT_MAP = Map.ofEntries(
            Map.entry(Material.RAW_IRON, Material.IRON_INGOT),
            Map.entry(Material.RAW_GOLD, Material.GOLD_INGOT),
            Map.entry(Material.RAW_COPPER, Material.COPPER_INGOT),
            Map.entry(Material.ANCIENT_DEBRIS, Material.NETHERITE_SCRAP),
            Map.entry(Material.COBBLESTONE, Material.STONE),
            Map.entry(Material.COBBLED_DEEPSLATE, Material.DEEPSLATE),
            Map.entry(Material.SAND, Material.GLASS),
            Map.entry(Material.RED_SAND, Material.GLASS),
            Map.entry(Material.CLAY_BALL, Material.BRICK),
            Map.entry(Material.NETHERRACK, Material.NETHER_BRICK),
            Map.entry(Material.WET_SPONGE, Material.SPONGE)
    );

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

    /**
     * 跨模組共用：處理連鎖挖礦／連鎖砍樹／右鍵收割的「自動冶煉」與「磁力吸附」。
     * 回傳未能收入背包、仍需掉落到地面上的物品清單。
     */
    public List<ItemStack> processHarvestedDrops(Player player, ItemStack tool, Location effectLoc, Collection<ItemStack> drops) {
        List<ItemStack> remaining = new ArrayList<>();
        if (drops == null || drops.isEmpty()) {
            return remaining;
        }
        boolean usableTool = tool != null && !tool.getType().isAir() && !isInsuredBroken(tool);
        boolean autoSmelt = usableTool && hasEnchant(tool, SpecialEnchantment.AUTO_SMELT)
                && tool.getEnchantmentLevel(Enchantment.SILK_TOUCH) <= 0;
        boolean magnet = usableTool && hasEnchant(tool, SpecialEnchantment.MAGNET);

        boolean smeltedAny = false;
        for (ItemStack raw : drops) {
            if (raw == null || raw.getType().isAir() || raw.getAmount() <= 0) {
                continue;
            }
            ItemStack stack = raw;
            if (autoSmelt) {
                Material smelted = SMELT_MAP.get(stack.getType());
                if (smelted != null) {
                    stack = new ItemStack(smelted, stack.getAmount());
                    smeltedAny = true;
                }
            }
            if (magnet && player != null) {
                HashMap<Integer, ItemStack> overflow = player.getInventory().addItem(stack);
                remaining.addAll(overflow.values());
            } else {
                remaining.add(stack);
            }
        }
        if (smeltedAny && effectLoc != null && effectLoc.getWorld() != null) {
            effectLoc.getWorld().spawnParticle(Particle.FLAME, effectLoc, 6, 0.25, 0.25, 0.25, 0.02);
        }
        return remaining;
    }

    /**
     * 計算工具在手動扣耐久時受到「脆弱詛咒」影響後的實際扣耐基數。
     */
    public int adjustRawToolDamageForCurse(ItemStack tool, int rawDamage) {
        if (tool == null || rawDamage <= 0) {
            return rawDamage;
        }
        if (hasEnchant(tool, SpecialEnchantment.CURSE_FRAGILE) && ThreadLocalRandom.current().nextDouble() < 0.30) {
            return rawDamage + 1;
        }
        return rawDamage;
    }

    /**
     * 手動扣耐久路徑專用：若物品擁有「保險」且即將損毀，鎖定為待修復狀態並回傳 {@code true}（表示已攔截）。
     */
    public boolean tryTriggerInsuranceLock(Player player, ItemStack item, int nextDamage, int maxDurability) {
        if (item == null || maxDurability <= 0 || nextDamage < maxDurability || !hasEnchant(item, SpecialEnchantment.INSURANCE)) {
            return false;
        }
        ItemMeta meta = item.getItemMeta();
        if (!(meta instanceof Damageable dmg) || meta.isUnbreakable()) {
            return false;
        }
        dmg.setDamage(Math.max(0, maxDurability - 1));
        item.setItemMeta(dmg);
        setInsuredBroken(item, true);
        if (player != null) {
            player.playSound(player.getLocation(), Sound.BLOCK_ANVIL_LAND, 0.6f, 1.4f);
            player.sendActionBar(BaseMenu.colorizeItemText("&e[保險觸發] 物品耐久已耗盡並鎖定保護，請修復後繼續使用！"));
        }
        return true;
    }

    /**
     * 套用「鈍鋒詛咒」效果（短暫挖掘疲勞 I）。
     */
    public void applyBluntCurseIfPresent(Player player, ItemStack tool) {
        if (player != null && tool != null && !isInsuredBroken(tool) && hasEnchant(tool, SpecialEnchantment.CURSE_BLUNT)) {
            player.addPotionEffect(new PotionEffect(PotionEffectType.MINING_FATIGUE, 60, 0, true, false));
        }
    }

    /**
     * 依「厄運詛咒」縮減經驗掉落（-25%）。
     */
    public int adjustExpForMisfortune(ItemStack tool, int exp) {
        if (exp <= 0 || tool == null || isInsuredBroken(tool)) {
            return exp;
        }
        return hasEnchant(tool, SpecialEnchantment.CURSE_MISFORTUNE)
                ? Math.max(0, (int) Math.floor(exp * 0.75))
                : exp;
    }

    /**
     * 計算物品上突破原版上限的原版附魔條數（供拆解台警示用）。
     */
    public static int countOverCapVanillaEnchants(ItemStack item) {
        if (item == null || item.getType().isAir()) {
            return 0;
        }
        int count = 0;
        for (Map.Entry<Enchantment, Integer> e : item.getEnchantments().entrySet()) {
            if (e.getKey() != null && e.getValue() > e.getKey().getMaxLevel()) {
                count++;
            }
        }
        return count;
    }

    /**
     * 彙總玩家目前穿戴 6 部位（主手／副手／4 件護甲）的特殊附魔最高等級（排除保險鎖定物品）。
     */
    public Map<SpecialEnchantment, Integer> collectEquippedSpecialEnchants(Player player) {
        Map<SpecialEnchantment, Integer> active = new LinkedHashMap<>();
        if (player == null) {
            return active;
        }
        var inv = player.getInventory();
        ItemStack[] equipped = {
                inv.getItemInMainHand(),
                inv.getItemInOffHand(),
                inv.getHelmet(),
                inv.getChestplate(),
                inv.getLeggings(),
                inv.getBoots()
        };
        for (ItemStack item : equipped) {
            if (item == null || item.getType().isAir() || isInsuredBroken(item)) {
                continue;
            }
            for (Map.Entry<SpecialEnchantment, Integer> e : getEnchants(item).entrySet()) {
                active.merge(e.getKey(), e.getValue(), Math::max);
            }
        }
        return active;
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
