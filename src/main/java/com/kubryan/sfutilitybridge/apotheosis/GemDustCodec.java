package com.kubryan.sfutilitybridge.apotheosis;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.affix.GemPurity;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

import java.util.List;

/**
 * 寶石粉物品編解碼器：
 * 固定 PDC（{@code sfu_gem_dust = 1}）、絕不寫入獨立 UUID，確保在原版箱子、Networks 與簡易儲物網路中完全可堆疊。
 */
public final class GemDustCodec {

    private final NamespacedKey gemDustKey;
    private final ApotheosisConfig config;

    public GemDustCodec(SFUtilityBridge plugin, ApotheosisConfig config) {
        this.gemDustKey = new NamespacedKey(plugin, "sfu_gem_dust");
        this.config = config;
    }

    public ItemStack createDust(int amount) {
        ItemStack stack = new ItemStack(Material.GLOWSTONE_DUST, Math.clamp(amount, 1, 64));
        ItemMeta meta = stack.getItemMeta();
        if (meta == null) {
            return stack;
        }
        meta.displayName(BaseMenu.colorizeItemText("&d&l✦ 詞綴寶石粉"));
        meta.lore(List.of(
                BaseMenu.colorizeItemText("&7由鐵砧砸碎詞綴寶石所獲得的純淨結晶粉末"),
                BaseMenu.colorizeItemText("&e▸ 可作為詞綴重鑄台（高階檔位）強化素材"),
                BaseMenu.colorizeItemText("&8▸ 無獨立編號，可堆疊並存入儲物網路")
        ));
        meta.setEnchantmentGlintOverride(true);
        meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
        meta.setItemModel(new NamespacedKey("sfutilitybridge", "gem/gem_dust"));
        int cmd = config.getGemDustCustomModelData();
        if (cmd > 0) {
            meta.setCustomModelData(cmd);
        }
        meta.getPersistentDataContainer().set(gemDustKey, PersistentDataType.BYTE, (byte) 1);
        stack.setItemMeta(meta);
        return stack;
    }

    public boolean isGemDust(ItemStack item) {
        if (item == null || item.getType().isAir() || !item.hasItemMeta()) {
            return false;
        }
        return item.getItemMeta().getPersistentDataContainer().has(gemDustKey, PersistentDataType.BYTE);
    }

    public int countInInventory(Player player) {
        if (player == null) {
            return 0;
        }
        int total = 0;
        for (ItemStack s : player.getInventory().getStorageContents()) {
            if (isGemDust(s)) {
                total += s.getAmount();
            }
        }
        return total;
    }

    public void consumeFromInventory(Player player, int amount) {
        if (player == null || amount <= 0) {
            return;
        }
        int remaining = amount;
        ItemStack[] contents = player.getInventory().getStorageContents();
        for (int i = 0; i < contents.length && remaining > 0; i++) {
            ItemStack s = contents[i];
            if (!isGemDust(s)) {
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

    /**
     * 純 Java 計算：將一組指定純度的寶石整組砸碎後應產出的寶石粉總數。
     */
    public static int computeTotalYield(GemPurity purity, int stackAmount, ApotheosisConfig config) {
        if (purity == null || stackAmount <= 0 || config == null) {
            return 0;
        }
        return config.getDustYield(purity) * stackAmount;
    }
}
