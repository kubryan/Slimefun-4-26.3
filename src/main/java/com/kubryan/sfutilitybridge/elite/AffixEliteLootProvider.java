package com.kubryan.sfutilitybridge.elite;

import com.kubryan.sfutilitybridge.affix.AffixData;
import com.kubryan.sfutilitybridge.affix.AffixItemCodec;
import com.kubryan.sfutilitybridge.affix.AffixManager;
import com.kubryan.sfutilitybridge.affix.EquipCategory;
import com.kubryan.sfutilitybridge.affix.GemPurity;
import com.kubryan.sfutilitybridge.affix.GemType;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Part 1 與 Part 2 的掉落橋接實作：
 * 擊殺菁英怪時依星級與世界階級產出單一共享掉落池（詞綴寶石＋機率附詞綴裝備）。
 */
public final class AffixEliteLootProvider implements EliteLootProvider {

    private static final Material[] DROP_EQUIP_POOL = {
            Material.IRON_SWORD, Material.DIAMOND_SWORD,
            Material.BOW, Material.CROSSBOW,
            Material.IRON_HELMET, Material.IRON_CHESTPLATE, Material.IRON_LEGGINGS, Material.IRON_BOOTS,
            Material.DIAMOND_HELMET, Material.DIAMOND_CHESTPLATE, Material.DIAMOND_LEGGINGS, Material.DIAMOND_BOOTS,
            Material.SHIELD, Material.IRON_PICKAXE, Material.DIAMOND_PICKAXE
    };

    private final AffixManager affixManager;
    private volatile com.kubryan.sfutilitybridge.enchant.SpecialEnchantManager specialEnchantManager;

    public AffixEliteLootProvider(AffixManager affixManager) {
        this.affixManager = affixManager;
    }

    public void setSpecialEnchantManager(com.kubryan.sfutilitybridge.enchant.SpecialEnchantManager specialEnchantManager) {
        this.specialEnchantManager = specialEnchantManager;
    }

    @Override
    public List<ItemStack> generateSharedDrops(
            EliteTier tier,
            int worldTier,
            Location deathLocation,
            Set<Player> contributors
    ) {
        List<ItemStack> drops = new ArrayList<>();
        if (affixManager == null || !affixManager.getConfig().isEnabled()) {
            return drops;
        }
        ThreadLocalRandom rng = ThreadLocalRandom.current();

        // 1. 必掉 1 顆寶石（★3/★4 額外機率再掉 1 顆）
        int gemCount = 1 + (tier.getStars() >= 3 && rng.nextDouble() < 0.45 ? 1 : 0);
        GemType[] gemTypes = GemType.values();
        for (int i = 0; i < gemCount; i++) {
            GemType type = gemTypes[rng.nextInt(gemTypes.length)];
            GemPurity purity = rollGemPurity(tier, worldTier, rng);
            drops.add(affixManager.getGemCodec().createGem(type, purity, 1));
        }

        // 2. 機率掉落 1 件附帶隨機詞綴的原版裝備
        double equipChance = Math.min(0.85, 0.15 + tier.getStars() * 0.15 + worldTier * 0.05);
        if (rng.nextDouble() < equipChance) {
            Material mat = DROP_EQUIP_POOL[rng.nextInt(DROP_EQUIP_POOL.length)];
            EquipCategory cat = EquipCategory.fromMaterial(mat);
            if (cat != null) {
                ItemStack equip = new ItemStack(mat, 1);
                double bias = 1.0 + (tier.getStars() - 1) * 0.6;
                AffixData data = AffixItemCodec.rollDeterministic(
                        rng.nextLong(), cat, mat, affixManager.getConfig(), bias, worldTier
                );
                affixManager.getCodec().write(equip, data);
                affixManager.getAttributeManager().syncAttributes(equip);
                drops.add(equip);
            }
        }

        // 3. 高星菁英怪機率掉落 1 件不可合成探索寶物
        if (tier.getStars() >= 2 && rng.nextDouble() < (0.06 + tier.getStars() * 0.04)) {
            var relics = com.kubryan.sfutilitybridge.accessory.AccessoryType.explorationRelics();
            var chosen = relics.get(rng.nextInt(relics.size()));
            var sfItem = io.github.thebusybiscuit.slimefun4.api.items.SlimefunItem.getById(chosen.getSlimefunId());
            if (sfItem != null) {
                drops.add(sfItem.getItem().clone());
            }
        }

        // 4. ★2 以上菁英怪機率掉落 1 本 SFU 特殊附魔書（★4 產出高階書）
        var sem = this.specialEnchantManager;
        if (sem != null && sem.isFeatureEnabled() && tier.getStars() >= 2) {
            double bookChance = switch (tier.getStars()) {
                case 2 -> 0.12;
                case 3 -> 0.22;
                default -> 0.35;
            };
            if (rng.nextDouble() < bookChance) {
                drops.add(sem.rollSpecialBook(tier.getStars() >= 4, true, false));
            }
        }

        return drops;
    }

    private static GemPurity rollGemPurity(EliteTier tier, int worldTier, ThreadLocalRandom rng) {
        int score = tier.getStars() + Math.min(2, worldTier);
        double r = rng.nextDouble();
        if (score >= 5 && r < 0.12) {
            return GemPurity.PERFECT;
        }
        if (score >= 4 && r < 0.30) {
            return GemPurity.FLAWLESS;
        }
        if (score >= 3 && r < 0.55) {
            return GemPurity.NORMAL;
        }
        if (r < 0.70) {
            return GemPurity.FLAWED;
        }
        return GemPurity.CRACKED;
    }
}
