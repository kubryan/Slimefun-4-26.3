package com.kubryan.sfutilitybridge.affix;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import net.kyori.adventure.text.Component;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;

import java.util.ArrayList;
import java.util.List;

/**
 * 寶石物品建立與 PDC 讀寫工具。
 * 刻意不寫入任何 UUID，確保相同 {@code (GemType, GemPurity)} 的寶石在原版箱子、Networks、簡易儲物網路中完全可堆疊。
 */
public final class GemItemCodec {

    private final NamespacedKey gemTypeKey;
    private final NamespacedKey gemPurityKey;
    private final AffixConfig config;

    public GemItemCodec(SFUtilityBridge plugin, AffixConfig config) {
        this.gemTypeKey = new NamespacedKey(plugin, "sfu_gem_type");
        this.gemPurityKey = new NamespacedKey(plugin, "sfu_gem_purity");
        this.config = config;
    }

    public ItemStack createGem(GemType type, GemPurity purity, int amount) {
        ItemStack stack = new ItemStack(type.getMaterial(), Math.clamp(amount, 1, 64));
        ItemMeta meta = stack.getItemMeta();
        if (meta == null) {
            return stack;
        }
        meta.displayName(BaseMenu.colorizeItemText(
                purity.getColorCode() + "【" + purity.getDisplayName() + "】" + type.getColorCode() + "&l" + type.getDisplayName()
        ));

        double mult = config.getGlobalMultiplier();
        List<Component> lore = new ArrayList<>();
        lore.add(BaseMenu.colorizeItemText("&8詞綴寶石・" + purity.getColorCode() + purity.getDisplayName() + "純度"));
        lore.add(BaseMenu.colorizeItemText("&7▸ 近戰：" + formatPreview(type, EquipCategory.MELEE, purity, mult)));
        lore.add(BaseMenu.colorizeItemText("&7▸ 護甲：" + formatPreview(type, EquipCategory.ARMOR, purity, mult)));
        lore.add(BaseMenu.colorizeItemText("&7▸ 工具：" + formatPreview(type, EquipCategory.TOOL, purity, mult)));
        GemPurity next = purity.nextTier();
        if (next != null) {
            lore.add(BaseMenu.colorizeItemText("&e▸ 工作台 3 顆合成升階為 " + next.getColorCode() + next.getDisplayName()));
        } else {
            lore.add(BaseMenu.colorizeItemText("&6▸ 已達最高純度（可於寶石鑲嵌台鑲入裝備）"));
        }
        meta.lore(lore);
        meta.setEnchantmentGlintOverride(purity.getTierIndex() >= GemPurity.FLAWLESS.getTierIndex());
        meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);

        meta.setItemModel(new NamespacedKey("sfutilitybridge", "gem/gem_" + type.getId()));
        int cmd = config.getCustomModelData("gem_" + type.getId());
        if (cmd > 0) {
            meta.setCustomModelData(cmd);
        }

        PersistentDataContainer pdc = meta.getPersistentDataContainer();
        pdc.set(gemTypeKey, PersistentDataType.STRING, type.getId());
        pdc.set(gemPurityKey, PersistentDataType.STRING, purity.getId());
        stack.setItemMeta(meta);
        return stack;
    }

    private static String formatPreview(GemType type, EquipCategory cat, GemPurity purity, double mult) {
        AffixType affix = type.resolveAffixFor(cat);
        double val = type.computeValue(cat, purity, mult);
        return "&f" + affix.formatValueText(val);
    }

    public AffixData.SocketedGem readGem(ItemStack item) {
        if (item == null || item.getType().isAir() || !item.hasItemMeta()) {
            return null;
        }
        PersistentDataContainer pdc = item.getItemMeta().getPersistentDataContainer();
        String typeId = pdc.get(gemTypeKey, PersistentDataType.STRING);
        String purityId = pdc.get(gemPurityKey, PersistentDataType.STRING);
        if (typeId == null || purityId == null) {
            return null;
        }
        GemType type = GemType.fromId(typeId);
        GemPurity purity = GemPurity.fromId(purityId);
        if (type == null || purity == null) {
            return null;
        }
        return new AffixData.SocketedGem(type, purity);
    }

    public boolean isGem(ItemStack item) {
        return readGem(item) != null;
    }
}
