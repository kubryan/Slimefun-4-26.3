package com.kubryan.sfutilitybridge.fishing;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 生態收集魚物品建立與 PDC 讀寫工具：
 * <ul>
 *     <li>基底材質採用不可烹飪的 {@link Material#TROPICAL_FISH}，並套用 {@code ItemModel = sfutilitybridge:fish/<id>} 對應 36 張 32×32 貼圖。</li>
 *     <li>Lore 絕不出現 {@code "飽食度："} 字樣，避免與 {@code FoodTooltipManager} 衝突。</li>
 *     <li>傳說魚保留原釣獲者署名、日期與尺寸，可供交易與展示框紀念收藏。</li>
 * </ul>
 */
public final class FishItemCodec {

    public record FishRecord(
            FishSpecies species,
            double sizeCm,
            String catcherName,
            String catchDate
    ) {
    }

    private final NamespacedKey fishIdKey;
    private final NamespacedKey fishRarityKey;
    private final NamespacedKey fishSizeKey;
    private final NamespacedKey fishCatcherKey;
    private final NamespacedKey fishDateKey;

    public FishItemCodec(SFUtilityBridge plugin) {
        this.fishIdKey = new NamespacedKey(plugin, "sfu_fish_id");
        this.fishRarityKey = new NamespacedKey(plugin, "sfu_fish_rarity");
        this.fishSizeKey = new NamespacedKey(plugin, "sfu_fish_size_cm");
        this.fishCatcherKey = new NamespacedKey(plugin, "sfu_fish_catcher");
        this.fishDateKey = new NamespacedKey(plugin, "sfu_fish_date");
    }

    public ItemStack createFish(FishSpecies species, double sizeCm, String catcherName) {
        ItemStack stack = new ItemStack(Material.TROPICAL_FISH, 1);
        ItemMeta meta = stack.getItemMeta();
        if (meta == null) {
            return stack;
        }
        String today = LocalDate.now().toString();
        FishRarity rarity = species.getRarity();

        meta.displayName(BaseMenu.colorizeItemText(
                rarity.getColorCode() + (rarity == FishRarity.LEGENDARY ? "&l✦ " : "") + species.getDisplayName()
        ));

        List<Component> lore = new ArrayList<>();
        lore.add(BaseMenu.colorizeItemText(rarity.getColorCode() + "【" + rarity.getDisplayName() + "】"
                + " &8| " + species.getPool().getColorCode() + species.getPool().getDisplayName()));
        lore.add(BaseMenu.colorizeItemText("&7尺寸：&f" + String.format(Locale.ROOT, "%.1f cm", sizeCm)));

        if (rarity == FishRarity.LEGENDARY) {
            lore.add(BaseMenu.colorizeItemText("&6★ 原釣獲者：&f" + (catcherName != null ? catcherName : "未知")));
            lore.add(BaseMenu.colorizeItemText("&6★ 釣獲日期：&f" + today));
            lore.add(BaseMenu.colorizeItemText("&8▸ 傳說收藏品（不可烹飪／不可分解，可交易與展示）"));
            meta.setEnchantmentGlintOverride(true);
        } else if (rarity == FishRarity.EPIC) {
            lore.add(BaseMenu.colorizeItemText("&5▸ 史詩珍稀魚獲（建議收藏展示）"));
        } else {
            lore.add(BaseMenu.colorizeItemText("&7▸ 可於生態料理台烹調或加工為魚鱗／精煉魚油"));
        }
        meta.lore(lore);
        meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);

        // 套用 1.21.4+ / Paper 26.3 原生 ItemModel，對應 resourcepack/java/assets/sfutilitybridge/items/fish/<id>.json
        meta.setItemModel(new NamespacedKey("sfutilitybridge", "fish/" + species.getId()));

        PersistentDataContainer pdc = meta.getPersistentDataContainer();
        pdc.set(fishIdKey, PersistentDataType.STRING, species.getId());
        pdc.set(fishRarityKey, PersistentDataType.STRING, rarity.getId());
        pdc.set(fishSizeKey, PersistentDataType.DOUBLE, sizeCm);
        if (catcherName != null && !catcherName.isBlank()) {
            pdc.set(fishCatcherKey, PersistentDataType.STRING, catcherName);
        }
        pdc.set(fishDateKey, PersistentDataType.STRING, today);

        stack.setItemMeta(meta);
        return stack;
    }

    public FishRecord readFish(ItemStack item) {
        if (item == null || item.getType().isAir() || !item.hasItemMeta()) {
            return null;
        }
        PersistentDataContainer pdc = item.getItemMeta().getPersistentDataContainer();
        String id = pdc.get(fishIdKey, PersistentDataType.STRING);
        if (id == null || id.isBlank()) {
            return null;
        }
        FishSpecies species = FishSpecies.fromId(id);
        if (species == null) {
            return null;
        }
        double size = pdc.getOrDefault(fishSizeKey, PersistentDataType.DOUBLE, (double) species.getMinCm());
        String catcher = pdc.get(fishCatcherKey, PersistentDataType.STRING);
        String date = pdc.get(fishDateKey, PersistentDataType.STRING);
        return new FishRecord(species, size, catcher, date);
    }

    public boolean isFish(ItemStack item) {
        return readFish(item) != null;
    }
}
