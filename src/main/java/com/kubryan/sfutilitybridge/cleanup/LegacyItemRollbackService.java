package com.kubryan.sfutilitybridge.cleanup;

import com.google.common.collect.Multimap;
import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.lore.LoreSectionCoordinator;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TranslatableComponent;
import org.bukkit.Bukkit;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.world.EntitiesLoadEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.EnchantmentStorageMeta;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataContainer;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 已移除擴充系統（Apotheosis／菁英怪／詞綴／寶石／特殊附魔／飾品欄）之自動無損回退服務：
 * <ul>
 *     <li>保留物品原本材質、耐久、合法原版附魔、鐵砧自訂 {@code displayName}、Slimefun 屬性與無關 Lore。</li>
 *     <li>清除舊 PDC 鍵值、{@code sfu_affix_*} 修飾符（清空後呼叫 {@code setAttributeModifiers(null)} 還原預設值）、
 *         稀有度染色 {@code itemName}、{@code AFFIX} / {@code SPECIAL_ENCHANT} Lore 區段。</li>
 *     <li>將超過原版上限的附魔（裝備與附魔書）自動降回原版上限。</li>
 *     <li>清除玩家身上殘留的 {@code sfu_accessory_*} 與 {@code special_curse_heavy} 修飾符，
 *         以及舊菁英怪實體上的 {@code sfu_elite_*} 修飾符與 PDC。</li>
 * </ul>
 */
public final class LegacyItemRollbackService implements Listener {

    public static final String AFFIX_MODIFIER_PREFIX = "sfu_affix_";
    public static final String ACCESSORY_MODIFIER_PREFIX = "sfu_accessory_";
    public static final String ELITE_MODIFIER_PREFIX = "sfu_elite_";
    public static final String HEAVY_CURSE_MODIFIER_KEY = "special_curse_heavy";

    public static final Set<String> LEGACY_ITEM_PDC_KEYS = Set.of(
            "sfu_affix_rarity",
            "sfu_affix_entries",
            "sfu_affix_sockets",
            "sfu_affix_gems",
            "sfu_affix_version",
            "sfu_gem_type",
            "sfu_gem_purity",
            "sfu_gem_dust",
            "gem_dust",
            "sfu_affix_essence",
            "special_enchants",
            "special_enchant_book",
            "sfu_special_enchants",
            "special_insured_broken",
            "sfu_charm_effect",
            "sfu_charm_amp",
            "sfu_charm_seconds"
    );

    public static final Set<String> LEGACY_ENTITY_PDC_KEYS = Set.of(
            "sfu_elite_stars",
            "sfu_elite_affixes",
            "sfu_elite_world_tier",
            "sfu_elite_minion"
    );

    public record RollbackStats(int cleanedItems, int cleanedEntities, int clampedEnchants) {
    }

    private final SFUtilityBridge plugin;
    private final List<NamespacedKey> itemKeys;
    private final List<NamespacedKey> entityKeys;

    public LegacyItemRollbackService(SFUtilityBridge plugin) {
        this.plugin = plugin;
        this.itemKeys = LEGACY_ITEM_PDC_KEYS.stream()
                .map(k -> new NamespacedKey(plugin, k))
                .toList();
        this.entityKeys = LEGACY_ENTITY_PDC_KEYS.stream()
                .map(k -> new NamespacedKey(plugin, k))
                .toList();
    }

    public static final Set<String> OBSOLETE_STANDALONE_PDC_KEYS = Set.of(
            "sfu_gem_type",
            "sfu_gem_purity",
            "sfu_gem_dust",
            "gem_dust",
            "sfu_affix_essence",
            "special_enchant_book"
    );

    public static boolean isLegacyGemItemModel(String namespace, String key) {
        return "sfutilitybridge".equals(namespace) && key != null && key.startsWith("gem/");
    }

    public static boolean isObsoleteStandalonePdcKey(String keyName) {
        return keyName != null && OBSOLETE_STANDALONE_PDC_KEYS.contains(keyName);
    }

    public static boolean isUnmarkedAffixLoreLine(String plainText) {
        if (plainText == null || plainText.isEmpty()) {
            return false;
        }
        String trimmed = plainText.trim();
        return trimmed.startsWith("寶石槽：[")
                || trimmed.startsWith("✦ 詞綴品質：");
    }

    private static boolean isAffixStatBulletLine(String trimmed) {
        return trimmed.startsWith("▪") || trimmed.startsWith("•") || trimmed.startsWith("·");
    }

    /**
     * 純集合版本：清除缺乏 {@code insertion} 標記的殘留詞綴品質行、緊跟其後的屬性行，以及寶石槽行。
     * 若無任何變動回傳 {@code null}。
     */
    public static List<Component> stripUnmarkedAffixLoreLines(List<Component> lore) {
        if (lore == null || lore.isEmpty()) {
            return null;
        }
        var plain = net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer.plainText();
        List<Component> kept = new ArrayList<>(lore.size());
        boolean removed = false;
        boolean inAffixBlock = false;
        for (Component line : lore) {
            String trimmed = line != null ? plain.serialize(line).trim() : "";
            if (trimmed.startsWith("✦ 詞綴品質：")) {
                inAffixBlock = true;
                removed = true;
            } else if (trimmed.startsWith("寶石槽：[")) {
                inAffixBlock = false;
                removed = true;
            } else if (inAffixBlock && isAffixStatBulletLine(trimmed)) {
                removed = true;
            } else {
                inAffixBlock = false;
                kept.add(line);
            }
        }
        return removed ? kept : null;
    }

    /**
     * 判定是否為應直接移除的獨立舊物品（詞綴寶石、寶石粉、詞綴精華、獨立特殊附魔書）。
     * 絕不刪除任何 Slimefun 物品（含護符／背包等）。
     */
    public boolean isObsoleteStandaloneItem(ItemStack item) {
        if (item == null || item.getType().isAir() || !item.hasItemMeta()) {
            return false;
        }
        if (isSlimefunItemSafe(item)) {
            return false;
        }
        ItemMeta meta = item.getItemMeta();
        if (meta == null) {
            return false;
        }
        // 1. 尚帶 PDC 的舊寶石／寶石粉／詞綴精華／特殊附魔書
        PersistentDataContainer pdc = meta.getPersistentDataContainer();
        for (NamespacedKey key : itemKeys) {
            if (isObsoleteStandalonePdcKey(key.getKey()) && pdc.has(key)) {
                return true;
            }
        }
        // 2. 即使 PDC 已被前一版回退移除，仍可透過資源包專屬 gem/* ItemModel 精準識別寶石與寶石粉
        if (meta.hasItemModel()) {
            NamespacedKey model = meta.getItemModel();
            if (model != null && isLegacyGemItemModel(model.getNamespace(), model.getKey())) {
                return true;
            }
        }
        // 3. 檢查已被前一版回退清掉 PDC 但仍殘留特徵說明的舊寶石／精華／特殊附魔書
        List<Component> lore = meta.lore();
        if (lore != null && !lore.isEmpty()) {
            var plain = net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer.plainText();
            for (Component line : lore) {
                if (line == null) continue;
                String text = plain.serialize(line);
                if (text.contains("寶石鑲嵌台") || text.contains("詞綴重鑄台")
                        || text.contains("詞綴拆解台") || text.contains("鐵砧砸碎")
                        || text.contains("凡品碎屑") || text.contains("秘法結晶") || text.contains("神話餘燼")) {
                    return true;
                }
            }
        }
        if (meta.hasDisplayName()) {
            String plainName = net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer.plainText()
                    .serialize(meta.displayName());
            if (plainName.contains("凡品碎屑") || plainName.contains("秘法結晶")
                    || plainName.contains("神話餘燼") || plainName.contains("詞綴寶石粉")
                    || plainName.contains("特殊附魔書")) {
                return true;
            }
        }
        return false;
    }

    public static boolean isLegacyItemModifierKey(String keyName) {
        return keyName != null && keyName.startsWith(AFFIX_MODIFIER_PREFIX);
    }

    public static boolean isLegacyPlayerModifierKey(String keyName) {
        if (keyName == null) {
            return false;
        }
        return keyName.startsWith(ACCESSORY_MODIFIER_PREFIX) || keyName.equals(HEAVY_CURSE_MODIFIER_KEY);
    }

    public static boolean isLegacyEntityModifierKey(String keyName) {
        return keyName != null && keyName.startsWith(ELITE_MODIFIER_PREFIX);
    }

    public static final int LEGACY_OVERCAP_EXTRA_LEVELS = 2;
    public static final int LEGACY_OVERCAP_HARD_MAX = 8;

    public static int clampEnchantLevel(int level, int vanillaMaxLevel) {
        if (vanillaMaxLevel < 2 || level <= vanillaMaxLevel) {
            return level;
        }
        int legacyOverCapCeiling = Math.max(
                vanillaMaxLevel,
                Math.min(LEGACY_OVERCAP_HARD_MAX, vanillaMaxLevel + LEGACY_OVERCAP_EXTRA_LEVELS)
        );
        // 僅降回符合舊 Apotheosis 突破區間的等級（vanillaMax+1 ~ min(8, vanillaMax+2)）；
        // 超過此區間（如 LuckyBlocks 時運 X、活動神裝）一律保留不動。
        if (level <= legacyOverCapCeiling) {
            return vanillaMaxLevel;
        }
        return level;
    }

    private static boolean isSlimefunItemSafe(ItemStack item) {
        try {
            return io.github.thebusybiscuit.slimefun4.api.items.SlimefunItem.getByItem(item) != null;
        } catch (Throwable ignored) {
            return true;
        }
    }

    /**
     * 冪等無損回退單一物品；若物品有實際變更回傳 {@code true}。
     */
    public boolean sanitizeItem(ItemStack item, int[] clampedOut) {
        if (item == null || item.getType().isAir() || !item.hasItemMeta()) {
            return false;
        }
        ItemMeta meta = item.getItemMeta();
        if (meta == null) {
            return false;
        }

        boolean changed = false;
        boolean hadAffixPdc = false;

        // 1. 清除舊 PDC 鍵值
        PersistentDataContainer pdc = meta.getPersistentDataContainer();
        for (NamespacedKey key : itemKeys) {
            if (pdc.has(key)) {
                String name = key.getKey();
                if (name.startsWith("sfu_affix_")) {
                    hadAffixPdc = true;
                }
                pdc.remove(key);
                changed = true;
            }
        }

        // 2. 清除詞綴 AttributeModifier（清空後呼叫 setAttributeModifiers(null) 還原原版預設屬性）
        Multimap<Attribute, AttributeModifier> existingMods = meta.getAttributeModifiers();
        if (existingMods != null && !existingMods.isEmpty()) {
            List<Map.Entry<Attribute, AttributeModifier>> toRemove = new ArrayList<>();
            for (Map.Entry<Attribute, AttributeModifier> e : existingMods.entries()) {
                NamespacedKey key = e.getValue().getKey();
                if (key != null && isLegacyItemModifierKey(key.getKey())) {
                    toRemove.add(e);
                }
            }
            if (!toRemove.isEmpty()) {
                for (Map.Entry<Attribute, AttributeModifier> e : toRemove) {
                    meta.removeAttributeModifier(e.getKey(), e.getValue());
                }
                Multimap<Attribute, AttributeModifier> remaining = meta.getAttributeModifiers();
                if (remaining == null || remaining.isEmpty()) {
                    meta.setAttributeModifiers(null);
                }
                changed = true;
            }
        }

        // 3. 恢復被稀有度染色的原版 itemName（保留鐵砧自訂 displayName 與 Slimefun 名稱）
        if (!meta.hasDisplayName() && meta.hasItemName()) {
            Component itemName = meta.itemName();
            boolean isMaterialTranslatable = itemName instanceof TranslatableComponent tc
                    && tc.key().equals(item.getType().translationKey());
            if (hadAffixPdc || isMaterialTranslatable) {
                meta.itemName(null);
                changed = true;
            }
        }

        // 4. 僅對非 Slimefun 物品降級符合舊 Apotheosis 突破區間的超上限附魔（避免誤傷 LuckyBlocks 時運 X 與 Slimefun 裝）
        int clampedHere = 0;
        if (!isSlimefunItemSafe(item)) {
            for (Map.Entry<Enchantment, Integer> e : new ArrayList<>(meta.getEnchants().entrySet())) {
                Enchantment ench = e.getKey();
                int cur = e.getValue();
                int target = clampEnchantLevel(cur, ench.getMaxLevel());
                if (target < cur) {
                    meta.removeEnchant(ench);
                    meta.addEnchant(ench, target, false);
                    clampedHere++;
                    changed = true;
                }
            }
            if (meta instanceof EnchantmentStorageMeta storage) {
                for (Map.Entry<Enchantment, Integer> e : new ArrayList<>(storage.getStoredEnchants().entrySet())) {
                    Enchantment ench = e.getKey();
                    int cur = e.getValue();
                    int target = clampEnchantLevel(cur, ench.getMaxLevel());
                    if (target < cur) {
                        storage.removeStoredEnchant(ench);
                        storage.addStoredEnchant(ench, target, false);
                        clampedHere++;
                        changed = true;
                    }
                }
            }
        }

        if (changed) {
            item.setItemMeta(meta);
        }

        // 5. 移除 AFFIX 與 SPECIAL_ENCHANT Lore 區段（並補清缺乏 insertion 標記的殘留「寶石槽／詞綴品質」行）
        boolean loreChanged = false;
        loreChanged |= LoreSectionCoordinator.replaceSection(item, LoreSectionCoordinator.Section.AFFIX, List.of());
        loreChanged |= LoreSectionCoordinator.replaceSection(item, LoreSectionCoordinator.Section.SPECIAL_ENCHANT, List.of());
        loreChanged |= stripUnmarkedAffixLore(item);

        if (clampedOut != null && clampedOut.length > 0) {
            clampedOut[0] += clampedHere;
        }
        return changed || loreChanged;
    }

    private static boolean stripUnmarkedAffixLore(ItemStack item) {
        ItemMeta meta = item.getItemMeta();
        if (meta == null) {
            return false;
        }
        List<Component> lore = meta.lore();
        List<Component> kept = stripUnmarkedAffixLoreLines(lore);
        if (kept == null) {
            return false;
        }
        meta.lore(kept.isEmpty() ? null : kept);
        // 若移除的正是殘留詞綴區塊，且為無自訂 displayName 的非 Slimefun 物品，一併還原被染色的 itemName
        if (!isSlimefunItemSafe(item) && !meta.hasDisplayName() && meta.hasItemName()) {
            meta.itemName(null);
        }
        item.setItemMeta(meta);
        return true;
    }

    public boolean sanitizePlayerAttributes(Player player) {
        if (player == null) {
            return false;
        }
        boolean changed = false;
        for (Attribute attr : org.bukkit.Registry.ATTRIBUTE) {
            AttributeInstance inst = player.getAttribute(attr);
            if (inst == null) {
                continue;
            }
            List<AttributeModifier> toRemove = new ArrayList<>();
            for (AttributeModifier mod : inst.getModifiers()) {
                NamespacedKey key = mod.getKey();
                if (key != null && isLegacyPlayerModifierKey(key.getKey())) {
                    toRemove.add(mod);
                }
            }
            for (AttributeModifier mod : toRemove) {
                inst.removeModifier(mod);
                changed = true;
            }
        }
        return changed;
    }

    public boolean sanitizeEntity(Entity entity) {
        if (entity == null || entity instanceof Player) {
            return false;
        }
        boolean changed = false;
        PersistentDataContainer pdc = entity.getPersistentDataContainer();
        for (NamespacedKey key : entityKeys) {
            if (pdc.has(key)) {
                pdc.remove(key);
                changed = true;
            }
        }
        if (entity instanceof LivingEntity living) {
            for (Attribute attr : org.bukkit.Registry.ATTRIBUTE) {
                AttributeInstance inst = living.getAttribute(attr);
                if (inst == null) {
                    continue;
                }
                List<AttributeModifier> toRemove = new ArrayList<>();
                for (AttributeModifier mod : inst.getModifiers()) {
                    NamespacedKey key = mod.getKey();
                    if (key != null && isLegacyEntityModifierKey(key.getKey())) {
                        toRemove.add(mod);
                    }
                }
                for (AttributeModifier mod : toRemove) {
                    inst.removeModifier(mod);
                    changed = true;
                }
            }
        }
        return changed;
    }

    public int sanitizeInventory(Inventory inv, int[] clampedOut) {
        if (inv == null) {
            return 0;
        }
        int cleaned = 0;
        for (int i = 0; i < inv.getSize(); i++) {
            ItemStack item = inv.getItem(i);
            if (item != null && !item.getType().isAir()) {
                if (isObsoleteStandaloneItem(item)) {
                    inv.setItem(i, null);
                    cleaned++;
                } else if (sanitizeItem(item, clampedOut)) {
                    inv.setItem(i, item);
                    cleaned++;
                }
            }
        }
        return cleaned;
    }

    public RollbackStats runFullOnlineSweep() {
        int cleanedItems = 0;
        int cleanedEntities = 0;
        int[] clamped = new int[]{0};

        for (Player p : Bukkit.getOnlinePlayers()) {
            cleanedItems += sanitizeInventory(p.getInventory(), clamped);
            cleanedItems += sanitizeInventory(p.getEnderChest(), clamped);
            if (sanitizePlayerAttributes(p)) {
                cleanedEntities++;
            }
        }
        for (World world : Bukkit.getWorlds()) {
            for (Entity entity : world.getEntities()) {
                if (sanitizeEntity(entity)) {
                    cleanedEntities++;
                }
            }
        }
        return new RollbackStats(cleanedItems, cleanedEntities, clamped[0]);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (!player.isOnline()) {
                return;
            }
            sanitizePlayerAttributes(player);
            PlayerInventory inv = player.getInventory();
            int[] clamped = new int[]{0};
            int cleaned = sanitizeInventory(inv, clamped) + sanitizeInventory(player.getEnderChest(), clamped);
            if (cleaned > 0 || clamped[0] > 0) {
                plugin.getLogger().info("[Rollback] 已自動無損回退 " + player.getName()
                        + " 的 " + cleaned + " 件舊裝備（降回原版上限附魔 " + clamped[0] + " 項）。");
            }
        });
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onInventoryOpen(InventoryOpenEvent event) {
        sanitizeInventory(event.getInventory(), null);
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onPickup(EntityPickupItemEvent event) {
        ItemStack stack = event.getItem().getItemStack();
        if (isObsoleteStandaloneItem(stack)) {
            event.setCancelled(true);
            event.getItem().remove();
            return;
        }
        if (sanitizeItem(stack, null)) {
            event.getItem().setItemStack(stack);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onEntitiesLoad(EntitiesLoadEvent event) {
        for (Entity entity : event.getEntities()) {
            sanitizeEntity(entity);
        }
    }
}
