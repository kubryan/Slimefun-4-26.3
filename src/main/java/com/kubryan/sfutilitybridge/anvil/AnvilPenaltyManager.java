package com.kubryan.sfutilitybridge.anvil;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import com.kubryan.sfutilitybridge.land.Claim;
import com.kubryan.sfutilitybridge.land.ClaimManager;
import com.kubryan.sfutilitybridge.land.LandFlag;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.GameMode;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.SignChangeEvent;
import org.bukkit.event.inventory.PrepareAnvilEvent;
import org.bukkit.inventory.AnvilInventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.EnchantmentStorageMeta;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.Repairable;
import org.bukkit.inventory.view.AnvilView;

import java.util.Map;
import java.util.regex.Pattern;

/**
 * 鐵砧懲罰管理、「太貴了！」上限解除、純改名免懲罰與彩色文字（鐵砧＋告示牌）系統：
 * <ul>
 *     <li>提供手持物品鐵砧懲罰等級查詢（搭配 {@code /rct} 指令）。</li>
 *     <li>於 {@link PrepareAnvilEvent} 放寬鐵砧最大花費上限（預設 999 級），並可選封頂實際花費。</li>
 *     <li>純改名（右側格位為空）固定只花費設定等級（預設 1 級），且不增加 {@code RepairCost} 懲罰值。</li>
 *     <li>鐵砧改名與告示牌編輯皆支援安全 {@code &} 彩色與樣式碼（{@code &0~&f, &l, &m, &n, &o, &r}，阻擋 {@code &k} 亂碼）。</li>
 * </ul>
 */
public final class AnvilPenaltyManager implements Listener {

    private static final Pattern DISALLOWED_MAGIC_CODE = Pattern.compile("[&§][kK]");
    private static final Pattern ALLOWED_COLOR_CODE = Pattern.compile("&[0-9a-fA-FlLmMnNoOrR]");
    private static final LegacyComponentSerializer AMPERSAND_SERIALIZER = LegacyComponentSerializer.legacyAmpersand();
    private static final PlainTextComponentSerializer PLAIN_SERIALIZER = PlainTextComponentSerializer.plainText();

    private final SFUtilityBridge plugin;

    private boolean enabled;
    private boolean removeTooExpensiveCap;
    private boolean blockOverMaxEnchantCapBypass;
    private int maxRepairCost;
    private int capActualCost;
    private boolean renameNoPenalty;
    private int renameCost;
    private boolean anvilColorCodes;
    private boolean signColorCodes;

    public AnvilPenaltyManager(SFUtilityBridge plugin) {
        this.plugin = plugin;
        reload();
    }

    public void reload() {
        this.enabled = plugin.getConfig().getBoolean("anvil-penalty.enabled", true);
        this.removeTooExpensiveCap = plugin.getConfig().getBoolean("anvil-penalty.remove-too-expensive-cap", true);
        this.blockOverMaxEnchantCapBypass = plugin.getConfig().getBoolean("anvil-penalty.block-over-max-enchant-cap-bypass", true);
        this.maxRepairCost = Math.max(40, plugin.getConfig().getInt("anvil-penalty.max-repair-cost", 999));
        this.capActualCost = Math.max(0, plugin.getConfig().getInt("anvil-penalty.cap-actual-cost", 0));
        this.renameNoPenalty = plugin.getConfig().getBoolean("anvil-penalty.rename-no-penalty", true);
        this.renameCost = Math.clamp(plugin.getConfig().getInt("anvil-penalty.rename-cost", 1), 1, 10);
        this.anvilColorCodes = plugin.getConfig().getBoolean("anvil-penalty.anvil-color-codes", true);
        this.signColorCodes = plugin.getConfig().getBoolean("anvil-penalty.sign-color-codes", true);
    }

    public boolean isFeatureEnabled() {
        return enabled;
    }

    public boolean isRemoveTooExpensiveCap() {
        return removeTooExpensiveCap;
    }

    public boolean isBlockOverMaxEnchantCapBypass() {
        return blockOverMaxEnchantCapBypass;
    }

    public int getMaxRepairCost() {
        return maxRepairCost;
    }

    public int getCapActualCost() {
        return capActualCost;
    }

    public boolean isRenameNoPenalty() {
        return renameNoPenalty;
    }

    public int getRenameCost() {
        return renameCost;
    }

    public boolean isAnvilColorCodes() {
        return anvilColorCodes;
    }

    public boolean isSignColorCodes() {
        return signColorCodes;
    }

    /**
     * 讀取物品目前的鐵砧懲罰等級（RepairCost）。
     */
    public static int getItemRepairCost(ItemStack item) {
        if (item == null || item.getType().isAir()) {
            return 0;
        }
        ItemMeta meta = item.getItemMeta();
        if (meta instanceof Repairable repairable) {
            return Math.max(0, repairable.getRepairCost());
        }
        return 0;
    }

    /**
     * 依原版鐵砧懲罰公式 {@code 2^n - 1} 反推已操作次數（若非標準值則取最接近次方）。
     */
    public static int estimateWorkCount(int repairCost) {
        if (repairCost <= 0) {
            return 0;
        }
        int count = 0;
        int threshold = 0;
        while (threshold < repairCost && count < 30) {
            threshold = threshold * 2 + 1;
            count++;
        }
        return count;
    }

    /**
     * 計算再操作一次後的鐵砧懲罰等級（原版公式 {@code cost * 2 + 1}）。
     */
    public static int nextRepairCost(int currentCost) {
        if (currentCost < 0) {
            return 1;
        }
        long next = (long) currentCost * 2L + 1L;
        return (int) Math.min(Integer.MAX_VALUE, next);
    }

    /**
     * 移除不允許的亂碼樣式（{@code &k}/{@code §k}），保留安全的色彩與樣式碼。
     */
    public static String stripDisallowedColorCodes(String raw) {
        if (raw == null || raw.isEmpty()) {
            return "";
        }
        return DISALLOWED_MAGIC_CODE.matcher(raw).replaceAll("");
    }

    /**
     * 判斷輸入文字是否包含允許的 {@code &} 色彩或樣式碼（排除 {@code &k} 與非色碼字元）。
     */
    public static boolean containsAllowedColorCode(String raw) {
        if (raw == null || raw.isEmpty()) {
            return false;
        }
        String sanitized = stripDisallowedColorCodes(raw);
        return ALLOWED_COLOR_CODE.matcher(sanitized).find();
    }

    public static boolean containsDisallowedMagicCode(String raw) {
        return raw != null && DISALLOWED_MAGIC_CODE.matcher(raw).find();
    }

    /**
     * 將安全色碼文字轉為 Adventure Component（未主動使用 {@code &o} 時自動取消原版斜體）。
     */
    public static Component parseSafeColoredComponent(String raw) {
        String sanitized = stripDisallowedColorCodes(raw);
        return AMPERSAND_SERIALIZER.deserialize(sanitized)
                .decorationIfAbsent(TextDecoration.ITALIC, TextDecoration.State.FALSE);
    }

    /**
     * 純邏輯判定是否為「純改名」操作（左格有物、右格為空）。
     */
    public static boolean isPureRenameSlots(boolean hasFirstItem, boolean hasSecondItem) {
        return hasFirstItem && !hasSecondItem;
    }

    /**
     * 純邏輯計算最終鐵砧花費（供離線單元測試）。
     */
    public static int computeEffectiveRepairCost(
            int vanillaCost,
            boolean pureRename,
            boolean renameNoPenalty,
            int configuredRenameCost,
            int configuredCapActualCost
    ) {
        int cost = (pureRename && renameNoPenalty) ? Math.max(1, configuredRenameCost) : vanillaCost;
        if (configuredCapActualCost > 0 && cost > configuredCapActualCost) {
            cost = configuredCapActualCost;
        }
        return cost;
    }

    /**
     * 純邏輯判定是否應放寬原版鐵砧 40 級上限（含超原版上限附魔之合併／修補維持原版 40 級上限，須用黏液自動鐵砧）。
     */
    public static boolean shouldRelaxAnvilCap(
            boolean removeTooExpensiveCap,
            boolean blockOverMaxBypass,
            boolean pureRename,
            boolean anyOverMaxEnchant
    ) {
        if (!removeTooExpensiveCap) {
            return false;
        }
        if (blockOverMaxBypass && !pureRename && anyOverMaxEnchant) {
            return false;
        }
        return true;
    }

    /**
     * 檢查物品（含裝備附魔與附魔書儲存附魔）是否帶有任一超過原版最高等級的附魔（例如幸運方塊時運 X、效率 X）。
     */
    public static boolean hasOverMaxVanillaEnchant(ItemStack stack) {
        if (stack == null || stack.getType().isAir() || !stack.hasItemMeta()) {
            return false;
        }
        ItemMeta meta = stack.getItemMeta();
        if (meta == null) {
            return false;
        }
        if (containsOverMax(meta.getEnchants())) {
            return true;
        }
        if (meta instanceof EnchantmentStorageMeta storage) {
            return containsOverMax(storage.getStoredEnchants());
        }
        return false;
    }

    private static boolean containsOverMax(Map<Enchantment, Integer> enchants) {
        if (enchants == null || enchants.isEmpty()) {
            return false;
        }
        for (Map.Entry<Enchantment, Integer> entry : enchants.entrySet()) {
            Enchantment ench = entry.getKey();
            Integer level = entry.getValue();
            if (ench != null && level != null && level > ench.getMaxLevel()) {
                return true;
            }
        }
        return false;
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onPrepareAnvil(PrepareAnvilEvent event) {
        if (!enabled) {
            return;
        }
        AnvilView view = event.getView();
        AnvilInventory inv = event.getInventory();
        ItemStack first = inv.getFirstItem();
        ItemStack second = inv.getSecondItem();
        boolean hasFirst = (first != null && !first.getType().isAir());
        boolean hasSecond = (second != null && !second.getType().isAir());
        boolean pureRename = isPureRenameSlots(hasFirst, hasSecond);
        ItemStack result = event.getResult();
        boolean anyOverMax = hasOverMaxVanillaEnchant(first)
                || hasOverMaxVanillaEnchant(second)
                || hasOverMaxVanillaEnchant(result);

        boolean relaxCap = shouldRelaxAnvilCap(removeTooExpensiveCap, blockOverMaxEnchantCapBypass, pureRename, anyOverMax);
        // 維持放寬上限供原版計算；若命中超限附魔攔截則於下方主動清空 result 並設回 40，
        // 同時避免「新開鐵砧 ActionBar 提示消失」與「切回正常裝備延遲一拍顯示過於昂貴」
        if (removeTooExpensiveCap) {
            view.setMaximumRepairCost(relaxCap ? maxRepairCost : 40);
        }

        int rawCost = view.getRepairCost();
        if (!relaxCap && blockOverMaxEnchantCapBypass && !pureRename && anyOverMax && rawCost >= 40) {
            if (view.getPlayer() instanceof Player player && player.getGameMode() != GameMode.CREATIVE) {
                event.setResult(null);
                view.setMaximumRepairCost(40);
                player.sendActionBar(BaseMenu.colorizeItemText(
                        "&e⚠ 含有超原版上限附魔，原版鐵砧維持 40 級上限（請使用黏液科技「自動鐵砧」操作）"
                ));
                return;
            }
        }

        if (result == null || result.getType().isAir()) {
            return;
        }

        boolean resultModified = false;

        // 1. 純改名免疊加懲罰值（恢復原物品 RepairCost，避免改名導致「太貴了！」）
        if (pureRename && renameNoPenalty) {
            int originalPenalty = getItemRepairCost(first);
            ItemMeta meta = result.getItemMeta();
            if (meta instanceof Repairable rep && rep.getRepairCost() != originalPenalty) {
                rep.setRepairCost(originalPenalty);
                result.setItemMeta(meta);
                resultModified = true;
            }
        }

        // 2. 鐵砧安全彩色改名（支援 &0~&f 與 &l/&m/&n/&o/&r，阻擋 &k 亂碼）
        String renameText = view.getRenameText();
        if (anvilColorCodes && renameText != null && !renameText.isBlank()
                && (containsAllowedColorCode(renameText) || containsDisallowedMagicCode(renameText))) {
            ItemMeta meta = result.getItemMeta();
            if (meta != null) {
                if (containsAllowedColorCode(renameText)) {
                    meta.displayName(parseSafeColoredComponent(renameText));
                } else {
                    // 僅含 &k 亂碼時移除亂碼字元；若清洗後為空字串則還原預設名稱，不產生隱形空白名稱
                    String cleaned = stripDisallowedColorCodes(renameText);
                    meta.displayName(cleaned.isBlank() ? null : Component.text(cleaned));
                }
                result.setItemMeta(meta);
                resultModified = true;
            }
        }

        if (resultModified) {
            event.setResult(result);
        }

        // 3. 計算最終經驗花費（純改名固定 1 級，一般合成依上限設定；超限附魔合併不套用封頂）
        int originalCost = view.getRepairCost();
        int finalCost = computeEffectiveRepairCost(
                originalCost,
                pureRename,
                renameNoPenalty,
                renameCost,
                relaxCap ? capActualCost : 0
        );
        if (finalCost != originalCost) {
            view.setRepairCost(finalCost);
        }

        if (relaxCap && finalCost >= 40 && view.getPlayer() instanceof Player player) {
            player.sendActionBar(BaseMenu.colorizeItemText(
                    "&e鐵砧實際花費：&6&l" + finalCost + " 級 &7（已解除 40 級上限，直接點擊產物即可合成）"
            ));
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onSignChange(SignChangeEvent event) {
        if (!enabled || !signColorCodes) {
            return;
        }
        Player player = event.getPlayer();
        ClaimManager cm = plugin.getClaimManager();
        if (cm != null && cm.settings().isEnabled()) {
            Claim claim = cm.getClaimAt(event.getBlock().getLocation());
            if (claim != null && !cm.flagResolver().isAllowed(player, claim, LandFlag.BUILD)) {
                return;
            }
        }

        for (int i = 0; i < 4; i++) {
            Component comp = event.line(i);
            if (comp == null) {
                continue;
            }
            String plain = PLAIN_SERIALIZER.serialize(comp);
            if (plain.isEmpty()) {
                continue;
            }
            if (containsAllowedColorCode(plain)) {
                event.line(i, parseSafeColoredComponent(plain));
            } else if (containsDisallowedMagicCode(plain)) {
                event.line(i, Component.text(stripDisallowedColorCodes(plain)));
            }
        }
    }
}
