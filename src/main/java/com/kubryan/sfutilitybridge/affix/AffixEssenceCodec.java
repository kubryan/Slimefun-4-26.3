package com.kubryan.sfutilitybridge.affix;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

import java.util.List;

/**
 * 3 階詞綴材料物品編解碼器：
 * 固定 PDC（{@code sfu_affix_essence = low/mid/high}）、無隨機 UUID，確保可堆疊並相容儲物網路。
 */
public final class AffixEssenceCodec {

    private final NamespacedKey essenceKey;

    public AffixEssenceCodec(SFUtilityBridge plugin) {
        this.essenceKey = new NamespacedKey(plugin, "sfu_affix_essence");
    }

    public ItemStack createEssence(AffixEssenceTier tier, int amount) {
        ItemStack stack = new ItemStack(tier.getMaterial(), Math.clamp(amount, 1, 64));
        ItemMeta meta = stack.getItemMeta();
        if (meta == null) {
            return stack;
        }
        meta.displayName(BaseMenu.colorizeItemText(tier.getDisplayName()));
        String desc = switch (tier) {
            case LOW -> "&7由拆解「普通／非凡」詞綴裝備獲得";
            case MID -> "&7由拆解「稀有／史詩」詞綴裝或 4 合 1 升階獲得";
            case HIGH -> "&7由拆解「神話」詞綴裝或 4 合 1 升階獲得";
        };
        meta.lore(List.of(
                BaseMenu.colorizeItemText(desc),
                BaseMenu.colorizeItemText("&e▸ 用於「SFU 詞綴重鑄台」進階檔位"),
                BaseMenu.colorizeItemText("&8▸ 無獨立編號，可堆疊並存入儲物網路")
        ));
        meta.setEnchantmentGlintOverride(true);
        meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
        meta.getPersistentDataContainer().set(essenceKey, PersistentDataType.STRING, tier.getId());
        stack.setItemMeta(meta);
        return stack;
    }

    public AffixEssenceTier readTier(ItemStack item) {
        if (item == null || item.getType().isAir() || !item.hasItemMeta()) {
            return null;
        }
        String raw = item.getItemMeta().getPersistentDataContainer().get(essenceKey, PersistentDataType.STRING);
        return AffixEssenceTier.fromId(raw);
    }

    public int countInInventory(Player player, AffixEssenceTier tier) {
        if (player == null || tier == null) {
            return 0;
        }
        int total = 0;
        for (ItemStack s : player.getInventory().getStorageContents()) {
            if (readTier(s) == tier) {
                total += s.getAmount();
            }
        }
        return total;
    }

    public void consumeFromInventory(Player player, AffixEssenceTier tier, int amount) {
        if (player == null || tier == null || amount <= 0) {
            return;
        }
        int remaining = amount;
        ItemStack[] contents = player.getInventory().getStorageContents();
        for (int i = 0; i < contents.length && remaining > 0; i++) {
            ItemStack s = contents[i];
            if (readTier(s) != tier) {
                continue;
            }
            int take = Math.min(remaining, s.getAmount());
            remaining -= take;
            if (s.getAmount() <= take) {
                contents[i] = null;
            } else {
                s.setAmount(s.getAmount() - take);
            }
        }
        player.getInventory().setStorageContents(contents);
    }
}
