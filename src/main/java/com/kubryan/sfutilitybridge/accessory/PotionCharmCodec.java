package com.kubryan.sfutilitybridge.accessory;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import io.github.thebusybiscuit.slimefun4.api.items.SlimefunItem;
import io.github.thebusybiscuit.slimefun4.implementation.items.magical.talismans.Talisman;
import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.inventory.PrepareItemCraftEvent;
import org.bukkit.inventory.CraftingInventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.PotionMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.potion.PotionType;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 藥水護符（擴充 Slimefun Talisman）充能編解碼器與工作台合成充能監聽器：
 * <ul>
 *     <li>透過工作台「Slimefun Talisman ＋ 原版藥水」充能，最高 II 級（amplifier ≤ 1）。</li>
 *     <li>黑名單排除所有負面效果與 {@code INSTANT_HEALTH}、{@code INSTANT_DAMAGE}、{@code BAD_OMEN}、{@code HERO_OF_THE_VILLAGE}。</li>
 * </ul>
 */
public final class PotionCharmCodec implements Listener {

    public record CharmData(String effectKey, int amplifier, int remainingSeconds) {
        public PotionEffectType resolveEffectType() {
            if (effectKey == null || effectKey.isBlank()) {
                return null;
            }
            NamespacedKey key = NamespacedKey.fromString(effectKey.toLowerCase(Locale.ROOT));
            return key != null ? Registry.EFFECT.get(key) : null;
        }
    }

    private static final Set<String> BLACKLISTED_EFFECT_KEYS = Set.of(
            "instant_health",
            "instant_damage",
            "bad_omen",
            "hero_of_the_village",
            "poison",
            "wither",
            "slowness",
            "mining_fatigue",
            "weakness",
            "blindness",
            "hunger",
            "nausea",
            "darkness",
            "levitation",
            "unluck",
            "infested",
            "oozing",
            "weaving",
            "wind_charged",
            "raid_omen",
            "trial_omen"
    );

    private static final Map<String, String> EFFECT_DISPLAY_NAMES = Map.ofEntries(
            Map.entry("speed", "速度"),
            Map.entry("haste", "急迫"),
            Map.entry("strength", "力量"),
            Map.entry("regeneration", "再生"),
            Map.entry("resistance", "抗性"),
            Map.entry("fire_resistance", "抗火"),
            Map.entry("water_breathing", "水下呼吸"),
            Map.entry("invisibility", "隱形"),
            Map.entry("night_vision", "夜視"),
            Map.entry("jump_boost", "跳躍提升"),
            Map.entry("health_boost", "生命提升"),
            Map.entry("absorption", "傷害吸收"),
            Map.entry("saturation", "飽和"),
            Map.entry("slow_falling", "緩降"),
            Map.entry("dolphins_grace", "海豚恩惠"),
            Map.entry("conduit_power", "海靈能量"),
            Map.entry("luck", "幸運")
    );

    private static final int MAX_CHARGE_SECONDS = 3600; // 單顆護符最高充能 60 分鐘

    private final SFUtilityBridge plugin;
    private final NamespacedKey effectKeyPdc;
    private final NamespacedKey ampKeyPdc;
    private final NamespacedKey secondsKeyPdc;

    public PotionCharmCodec(SFUtilityBridge plugin) {
        this.plugin = plugin;
        this.effectKeyPdc = new NamespacedKey(plugin, "sfu_charm_effect");
        this.ampKeyPdc = new NamespacedKey(plugin, "sfu_charm_amp");
        this.secondsKeyPdc = new NamespacedKey(plugin, "sfu_charm_seconds");
    }

    /**
     * 純 Java 黑名單檢查（便於 JUnit 5 單元測試）。
     */
    public static boolean isEffectAllowed(String effectKey) {
        if (effectKey == null || effectKey.isBlank()) {
            return false;
        }
        String normalized = effectKey.trim().toLowerCase(Locale.ROOT);
        int colon = normalized.indexOf(':');
        if (colon >= 0) {
            normalized = normalized.substring(colon + 1);
        }
        return !BLACKLISTED_EFFECT_KEYS.contains(normalized);
    }

    /**
     * 取得常見正面藥水效果的繁體中文顯示名稱。
     */
    public static String effectDisplayName(String effectKey) {
        if (effectKey == null || effectKey.isBlank()) {
            return "未知效果";
        }
        String normalized = effectKey.trim().toLowerCase(Locale.ROOT);
        int colon = normalized.indexOf(':');
        if (colon >= 0) {
            normalized = normalized.substring(colon + 1);
        }
        return EFFECT_DISPLAY_NAMES.getOrDefault(normalized, normalized);
    }

    public boolean isTalismanBase(ItemStack item) {
        if (item == null || item.getType().isAir()) {
            return false;
        }
        try {
            SlimefunItem sf = SlimefunItem.getByItem(item);
            return sf instanceof Talisman || (sf != null && sf.getId().endsWith("_TALISMAN"));
        } catch (Throwable ignored) {
            return false;
        }
    }

    public CharmData readCharm(ItemStack item) {
        if (item == null || item.getType().isAir() || !item.hasItemMeta()) {
            return null;
        }
        PersistentDataContainer pdc = item.getItemMeta().getPersistentDataContainer();
        String eff = pdc.get(effectKeyPdc, PersistentDataType.STRING);
        Integer sec = pdc.get(secondsKeyPdc, PersistentDataType.INTEGER);
        if (eff == null || eff.isBlank() || sec == null) {
            return null;
        }
        int amp = Math.clamp(pdc.getOrDefault(ampKeyPdc, PersistentDataType.INTEGER, 0), 0, 1);
        return new CharmData(eff, amp, Math.max(0, sec));
    }

    public boolean isChargedCharm(ItemStack item) {
        return readCharm(item) != null;
    }

    public void writeCharm(ItemStack item, String effectKey, int amplifier, int remainingSeconds) {
        if (item == null || item.getType().isAir()) {
            return;
        }
        ItemMeta meta = item.getItemMeta();
        if (meta == null) {
            return;
        }
        int clampedAmp = Math.clamp(amplifier, 0, 1); // 最高 II 級
        int clampedSec = Math.clamp(remainingSeconds, 0, MAX_CHARGE_SECONDS);

        PersistentDataContainer pdc = meta.getPersistentDataContainer();
        pdc.set(effectKeyPdc, PersistentDataType.STRING, effectKey);
        pdc.set(ampKeyPdc, PersistentDataType.INTEGER, clampedAmp);
        pdc.set(secondsKeyPdc, PersistentDataType.INTEGER, clampedSec);

        // 更新 Lore 末尾充能狀態行（不覆寫原本 Talisman 說明）
        List<Component> lore = meta.lore() != null ? new ArrayList<>(meta.lore()) : new ArrayList<>();
        lore.removeIf(c -> net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer.plainText()
                .serialize(c).startsWith("✦ 藥水充能："));
        String lvlText = clampedAmp == 0 ? "I" : "II";
        String displayName = effectDisplayName(effectKey);
        lore.add(BaseMenu.colorizeItemText(
                "&d✦ 藥水充能：&f" + displayName + " " + lvlText + " &7(" + clampedSec + " 秒)"
        ));
        meta.lore(lore);
        item.setItemMeta(meta);
    }

    private record CharmCraftMatch(int talismanSlot, int potionSlot, ItemStack result) {
    }

    /**
     * 工作台合成充能：1 個 Slimefun Talisman ＋ 1 瓶合法原版藥水 → 充能護符（累加秒數，最高 60 分鐘、最高 II 級）。
     */
    @EventHandler(priority = EventPriority.HIGH)
    public void onPrepareCraft(PrepareItemCraftEvent event) {
        if (plugin.getAccessoryManager() == null || !plugin.getAccessoryManager().getConfig().isEnabled()) {
            return;
        }
        CraftingInventory inv = event.getInventory();
        CharmCraftMatch match = computeCharmCraft(inv.getMatrix());
        if (match != null) {
            inv.setResult(match.result());
        }
    }

    /**
     * 安全處理無註冊配方之合成結果格點擊（防 Paper 26.3 無法領取與 Shift 刷物，並自動歸還空玻璃瓶）。
     */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onCraftResultClick(InventoryClickEvent event) {
        if (plugin.getAccessoryManager() == null || !plugin.getAccessoryManager().getConfig().isEnabled()) {
            return;
        }
        if (event.getSlotType() != InventoryType.SlotType.RESULT) {
            return;
        }
        if (!(event.getInventory() instanceof CraftingInventory inv)) {
            return;
        }
        if (!(event.getWhoClicked() instanceof Player player)) {
            return;
        }
        CharmCraftMatch match = computeCharmCraft(inv.getMatrix());
        if (match == null) {
            return;
        }
        event.setCancelled(true);

        ItemStack result = match.result().clone();
        if (event.isShiftClick()) {
            if (player.getInventory().firstEmpty() == -1) {
                player.sendMessage(BaseMenu.colorizeItemText("&c[飾品] 背包已滿，無法領取充能護符。"));
                return;
            }
            consumeAndReturnBottle(inv, player, match.talismanSlot(), match.potionSlot());
            player.getInventory().addItem(result);
        } else {
            ItemStack cursor = event.getCursor();
            if (cursor != null && !cursor.getType().isAir()) {
                return;
            }
            consumeAndReturnBottle(inv, player, match.talismanSlot(), match.potionSlot());
            event.getView().setCursor(result);
        }

        // 重新計算剩餘材料是否還能再次充能
        CharmCraftMatch next = computeCharmCraft(inv.getMatrix());
        inv.setResult(next != null ? next.result() : null);
        player.playSound(player.getLocation(), Sound.BLOCK_BREWING_STAND_BREW, 0.7f, 1.25f);
        player.updateInventory();
    }

    private void consumeAndReturnBottle(CraftingInventory inv, Player player, int talismanSlot, int potionSlot) {
        ItemStack[] matrix = inv.getMatrix();
        ItemStack t = matrix[talismanSlot];
        if (t != null) {
            if (t.getAmount() <= 1) {
                matrix[talismanSlot] = null;
            } else {
                t.setAmount(t.getAmount() - 1);
            }
        }
        ItemStack p = matrix[potionSlot];
        if (p != null) {
            if (p.getAmount() <= 1) {
                matrix[potionSlot] = new ItemStack(Material.GLASS_BOTTLE, 1);
            } else {
                p.setAmount(p.getAmount() - 1);
                Map<Integer, ItemStack> overflow = player.getInventory().addItem(new ItemStack(Material.GLASS_BOTTLE, 1));
                for (ItemStack left : overflow.values()) {
                    player.getWorld().dropItemNaturally(player.getLocation(), left);
                }
            }
        }
        inv.setMatrix(matrix);
    }

    private CharmCraftMatch computeCharmCraft(ItemStack[] matrix) {
        if (matrix == null) {
            return null;
        }
        int talismanSlot = -1;
        int potionSlot = -1;
        int count = 0;
        for (int i = 0; i < matrix.length; i++) {
            ItemStack s = matrix[i];
            if (s == null || s.getType().isAir()) continue;
            count++;
            if (talismanSlot < 0 && (isTalismanBase(s) || isChargedCharm(s))) {
                talismanSlot = i;
            } else if (potionSlot < 0 && s.getType() == Material.POTION) {
                potionSlot = i;
            }
        }
        if (count != 2 || talismanSlot < 0 || potionSlot < 0) {
            return null;
        }
        ItemStack talisman = matrix[talismanSlot];
        ItemStack potion = matrix[potionSlot];
        if (!(potion.getItemMeta() instanceof PotionMeta pm)) {
            return null;
        }

        PotionEffect primary = extractPrimaryEffect(pm);
        if (primary == null) {
            return null;
        }
        String keyStr = primary.getType().getKey().toString();
        if (!isEffectAllowed(keyStr)) {
            return null;
        }

        int addSeconds = Math.max(60, primary.getDuration() / 20);
        int newAmp = Math.clamp(primary.getAmplifier(), 0, 1);

        CharmData existing = readCharm(talisman);
        if (existing != null && !existing.effectKey().equalsIgnoreCase(keyStr)) {
            return null; // 不同藥水效果不可混充
        }
        int totalSeconds = (existing != null ? existing.remainingSeconds() : 0) + addSeconds;
        if (existing != null) {
            newAmp = Math.max(existing.amplifier(), newAmp);
        }

        ItemStack result = talisman.clone();
        result.setAmount(1);
        writeCharm(result, keyStr, newAmp, totalSeconds);
        return new CharmCraftMatch(talismanSlot, potionSlot, result);
    }

    private static PotionEffect extractPrimaryEffect(PotionMeta pm) {
        if (pm.hasCustomEffects() && !pm.getCustomEffects().isEmpty()) {
            return pm.getCustomEffects().get(0);
        }
        PotionType base = pm.getBasePotionType();
        if (base != null && !base.getPotionEffects().isEmpty()) {
            return base.getPotionEffects().get(0);
        }
        return null;
    }
}
