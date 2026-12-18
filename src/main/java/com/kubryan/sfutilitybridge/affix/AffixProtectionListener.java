package com.kubryan.sfutilitybridge.affix;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.PrepareAnvilEvent;
import org.bukkit.event.inventory.PrepareGrindstoneEvent;
import org.bukkit.event.inventory.PrepareItemCraftEvent;
import org.bukkit.event.inventory.PrepareSmithingEvent;
import org.bukkit.inventory.AnvilInventory;
import org.bukkit.inventory.CraftingInventory;
import org.bukkit.inventory.GrindstoneInventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.SmithingInventory;

/**
 * 詞綴與寶石的原版工作站防護監聽器：
 * <ul>
 *     <li>鐵砧（HIGH）：阻擋雙詞綴裝備直接合併；單詞綴裝備修復／附魔後重新同步屬性與 Lore。</li>
 *     <li>砂輪（HIGH）：保留既有詞綴與寶石資料與 Lore，不被砂輪洗除。</li>
 *     <li>鍛造台（HIGH）：升級獄髓等裝備時完整保留詞綴／寶石並依新材質重算基底屬性。</li>
 *     <li>工作台（HIGH）：阻擋含詞綴裝備進行原版合成格二合一修復；支援同種同純度 3 顆寶石升階合成。</li>
 * </ul>
 */
public final class AffixProtectionListener implements Listener {

    private final SFUtilityBridge plugin;
    private final AffixConfig config;
    private final AffixItemCodec codec;
    private final GemItemCodec gemCodec;
    private final AffixAttributeManager attributeManager;

    public AffixProtectionListener(
            SFUtilityBridge plugin,
            AffixConfig config,
            AffixItemCodec codec,
            GemItemCodec gemCodec,
            AffixAttributeManager attributeManager
    ) {
        this.plugin = plugin;
        this.config = config;
        this.codec = codec;
        this.gemCodec = gemCodec;
        this.attributeManager = attributeManager;
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onPrepareAnvil(PrepareAnvilEvent event) {
        if (!config.isEnabled()) {
            return;
        }
        AnvilInventory inv = event.getInventory();
        ItemStack left = inv.getFirstItem();
        ItemStack right = inv.getSecondItem();

        boolean leftHas = codec.hasAffix(left);
        boolean rightHas = codec.hasAffix(right);
        if (leftHas && rightHas) {
            event.setResult(null);
            return;
        }

        ItemStack result = event.getResult();
        if (result == null || result.getType().isAir()) {
            return;
        }
        if (leftHas || rightHas) {
            ItemStack synced = result.clone();
            AffixData sourceData = leftHas ? codec.read(left) : codec.read(right);
            if (sourceData != null) {
                codec.write(synced, sourceData);
                attributeManager.syncAttributes(synced);
                event.setResult(synced);
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onPrepareGrindstone(PrepareGrindstoneEvent event) {
        if (!config.isEnabled()) {
            return;
        }
        GrindstoneInventory inv = event.getInventory();
        ItemStack upper = inv.getUpperItem();
        ItemStack lower = inv.getLowerItem();
        boolean upperHas = codec.hasAffix(upper);
        boolean lowerHas = codec.hasAffix(lower);
        if (upperHas && lowerHas) {
            event.setResult(null);
            return;
        }
        ItemStack result = event.getResult();
        if (result == null || result.getType().isAir()) {
            return;
        }
        if (upperHas || lowerHas) {
            ItemStack synced = result.clone();
            AffixData data = upperHas ? codec.read(upper) : codec.read(lower);
            if (data != null) {
                codec.write(synced, data);
                attributeManager.syncAttributes(synced);
                event.setResult(synced);
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onPrepareSmithing(PrepareSmithingEvent event) {
        if (!config.isEnabled()) {
            return;
        }
        SmithingInventory inv = event.getInventory();
        ItemStack base = inv.getInputEquipment();
        ItemStack result = event.getResult();
        if (base == null || result == null || result.getType().isAir()) {
            return;
        }
        AffixData data = codec.read(base);
        if (data == null || data.isEmpty()) {
            return;
        }
        ItemStack upgraded = result.clone();
        // 先清掉舊材質基底屬性，讓 syncAttributes 依新材質（如獄髓）補上正確原版基底屬性
        var meta = upgraded.getItemMeta();
        if (meta != null) {
            meta.setAttributeModifiers(null);
            upgraded.setItemMeta(meta);
        }
        codec.write(upgraded, data);
        attributeManager.syncAttributes(upgraded);
        event.setResult(upgraded);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onPrepareCraft(PrepareItemCraftEvent event) {
        if (!config.isEnabled()) {
            return;
        }
        CraftingInventory inv = event.getInventory();
        ItemStack[] matrix = inv.getMatrix();

        // 1. 檢查是否為 3 顆同種同純度寶石升階合成
        int nonEmptyCount = 0;
        AffixData.SocketedGem matchedGem = null;
        boolean allSameGem = true;
        boolean containsAffixItem = false;

        for (ItemStack slot : matrix) {
            if (slot == null || slot.getType().isAir()) {
                continue;
            }
            nonEmptyCount++;
            if (codec.hasAffix(slot)) {
                containsAffixItem = true;
            }
            AffixData.SocketedGem gem = gemCodec.readGem(slot);
            if (gem == null) {
                allSameGem = false;
            } else if (matchedGem == null) {
                matchedGem = gem;
            } else if (!matchedGem.equals(gem)) {
                allSameGem = false;
            }
        }

        if (nonEmptyCount == 3 && allSameGem && matchedGem != null) {
            GemPurity next = matchedGem.purity().nextTier();
            if (next != null) {
                inv.setResult(gemCodec.createGem(matchedGem.type(), next, 1));
            } else {
                inv.setResult(null);
            }
            return;
        }

        // 防止把寶石誤當原版紅染料／青金石／蜂蜜脾合成原版物品
        if (matchedGem != null) {
            inv.setResult(null);
            return;
        }

        // 2. 阻擋含詞綴裝備在工作台做原版二合一修復（會洗掉所有詞綴與寶石）
        if (containsAffixItem) {
            inv.setResult(null);
        }
    }
}
