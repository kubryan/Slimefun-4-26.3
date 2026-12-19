package com.kubryan.sfutilitybridge.affix;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Monster;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.inventory.CraftItemEvent;
import org.bukkit.event.inventory.SmithItemEvent;
import org.bukkit.inventory.ItemStack;

import java.util.List;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 詞綴裝備與拆解材料的日常取得來源監聽器：
 * <ul>
 *     <li>工作台合成與鍛造台升級：鐵／金／鑽／獄髓裝備機率直接覺醒詞綴。</li>
 *     <li>一般敵對怪物擊殺（排除刷怪籠、菁英怪與召喚小怪）：低機率掉低階詞綴裝與「凡品碎屑」。</li>
 *     <li>提供純靜態機率計算函式，供附魔台覺醒與 JUnit 5 測試共用。</li>
 * </ul>
 */
public final class AffixSourceListener implements Listener {

    private static final Set<Material> MOB_DROP_GEAR_POOL = Set.of(
            Material.IRON_SWORD, Material.IRON_AXE,
            Material.IRON_HELMET, Material.IRON_CHESTPLATE, Material.IRON_LEGGINGS, Material.IRON_BOOTS,
            Material.CHAINMAIL_HELMET, Material.CHAINMAIL_CHESTPLATE, Material.CHAINMAIL_LEGGINGS, Material.CHAINMAIL_BOOTS,
            Material.BOW, Material.CROSSBOW, Material.SHIELD
    );

    private static final List<Material> MOB_DROP_GEAR_LIST = List.copyOf(MOB_DROP_GEAR_POOL);

    private final SFUtilityBridge plugin;
    private final AffixConfig config;
    private final AffixItemCodec codec;
    private final AffixAttributeManager attributeManager;
    private final AffixEssenceCodec essenceCodec;

    public AffixSourceListener(
            SFUtilityBridge plugin,
            AffixConfig config,
            AffixItemCodec codec,
            AffixAttributeManager attributeManager,
            AffixEssenceCodec essenceCodec
    ) {
        this.plugin = plugin;
        this.config = config;
        this.codec = codec;
        this.attributeManager = attributeManager;
        this.essenceCodec = essenceCodec;
    }

    @EventHandler(priority = EventPriority.NORMAL, ignoreCancelled = true)
    public void onCraftItem(CraftItemEvent event) {
        if (!config.isEnabled() || config.getSourceCraftChance() <= 0.0) {
            return;
        }
        if (event.isShiftClick() || !(event.getWhoClicked() instanceof Player player)) {
            return;
        }
        ItemStack result = event.getCurrentItem();
        ItemStack awakened = tryAwakenCraftedItem(player, result, config.getSourceCraftChance(), 0.85);
        if (awakened != null) {
            event.setCurrentItem(awakened);
            player.playSound(player.getLocation(), Sound.BLOCK_AMETHYST_BLOCK_CHIME, 0.7f, 1.35f);
            player.sendActionBar(BaseMenu.colorizeItemText("&d✦ 打造共鳴！這件裝備覺醒了詞綴屬性！"));
        }
    }

    @EventHandler(priority = EventPriority.NORMAL, ignoreCancelled = true)
    public void onSmithItem(SmithItemEvent event) {
        if (!config.isEnabled() || config.getSourceCraftChance() <= 0.0) {
            return;
        }
        if (event.isShiftClick() || !(event.getWhoClicked() instanceof Player player)) {
            return;
        }
        ItemStack result = event.getCurrentItem();
        ItemStack awakened = tryAwakenCraftedItem(player, result, config.getSourceCraftChance(), 1.15);
        if (awakened != null) {
            event.setCurrentItem(awakened);
            player.playSound(player.getLocation(), Sound.BLOCK_AMETHYST_BLOCK_CHIME, 0.7f, 1.4f);
            player.sendActionBar(BaseMenu.colorizeItemText("&d✦ 鍛造共鳴！這件裝備覺醒了詞綴屬性！"));
        }
    }

    private ItemStack tryAwakenCraftedItem(Player player, ItemStack result, double chance, double rarityBias) {
        if (result == null || result.getType().isAir() || result.getAmount() != 1 || result.getMaxStackSize() != 1) {
            return null;
        }
        if (!isCraftAwakenMaterial(result.getType().name())) {
            return null;
        }
        if (codec.read(result) != null) {
            return null;
        }
        EquipCategory cat = EquipCategory.classify(result, config.getSlimefunWhitelist());
        if (cat == null) {
            return null;
        }
        ThreadLocalRandom rng = ThreadLocalRandom.current();
        if (rng.nextDouble() >= chance) {
            return null;
        }
        int worldTier = (plugin.getEliteManager() != null)
                ? plugin.getEliteManager().resolveEffectiveTier(player)
                : 0;
        double tierBias = com.kubryan.sfutilitybridge.elite.PersonalWorldTier.fromLevel(worldTier).getRarityBiasBonus();
        AffixData data = AffixItemCodec.rollDeterministic(
                rng.nextLong(), cat, result.getType(), config, rarityBias + tierBias, worldTier
        );
        ItemStack cloned = result.clone();
        codec.write(cloned, data);
        attributeManager.syncAttributes(cloned);
        return cloned;
    }

    @EventHandler(priority = EventPriority.NORMAL, ignoreCancelled = true)
    public void onEntityDeath(EntityDeathEvent event) {
        if (!config.isEnabled()) {
            return;
        }
        LivingEntity entity = event.getEntity();
        if (!(entity instanceof Monster)) {
            return;
        }
        Player killer = entity.getKiller();
        if (killer == null) {
            return;
        }
        // 排除刷怪籠怪（含原版、改造籠與流氓籠）、菁英怪與召喚小怪，防止重複掉落與掛機刷爆
        if (entity.fromMobSpawner()) {
            return;
        }
        if (plugin.getApotheosisManager() != null && plugin.getApotheosisManager().isExcludedFromElite(entity)) {
            return;
        }
        if (plugin.getEliteManager() != null) {
            var mobService = plugin.getEliteManager().getMobService();
            if (mobService.isElite(entity) || mobService.isMinion(entity)) {
                return;
            }
        }

        int worldTier = (plugin.getEliteManager() != null)
                ? plugin.getEliteManager().resolveEffectiveTier(killer)
                : 0;
        ThreadLocalRandom rng = ThreadLocalRandom.current();

        double extraEssence = com.kubryan.sfutilitybridge.elite.PersonalWorldTier.fromLevel(worldTier).getExtraEssenceChance();
        double essenceChance = computeMobEssenceDropChance(config.getSourceMobDropEssenceChance() + extraEssence, worldTier);
        if (config.isSalvageEnabled() && essenceChance > 0.0 && rng.nextDouble() < essenceChance) {
            event.getDrops().add(essenceCodec.createEssence(AffixEssenceTier.LOW, 1));
        }

        double gearChance = config.getSourceMobDropGearChance();
        if (gearChance > 0.0 && rng.nextDouble() < gearChance) {
            Material mat = MOB_DROP_GEAR_LIST.get(rng.nextInt(MOB_DROP_GEAR_LIST.size()));
            ItemStack gear = new ItemStack(mat, 1);
            EquipCategory cat = EquipCategory.classify(gear, config.getSlimefunWhitelist());
            if (cat != null) {
                AffixRarity rarity = (rng.nextDouble() < (0.30 + Math.min(0.25, worldTier * 0.08)))
                        ? AffixRarity.UNCOMMON
                        : AffixRarity.COMMON;
                AffixData data = AffixItemCodec.rollWithRarity(rng, rarity, cat, mat, config);
                codec.write(gear, data);
                attributeManager.syncAttributes(gear);
                event.getDrops().add(gear);
            }
        }
    }

    /**
     * 純 Java 計算：附魔台覺醒詞綴的機率（依力量與奧秘在 base～max 間線性內插）。
     */
    public static double computeEnchantAwakenChance(
            int power,
            double arcana,
            double baseChance,
            double maxChance
    ) {
        double clampedBase = Math.clamp(baseChance, 0.0, 1.0);
        double clampedMax = Math.clamp(maxChance, clampedBase, 1.0);
        double powerFactor = Math.clamp((power - 15.0) / 35.0, 0.0, 1.0);
        double arcanaFactor = Math.clamp(arcana / 100.0, 0.0, 1.0);
        double combined = Math.clamp(powerFactor * 0.5 + arcanaFactor * 0.5, 0.0, 1.0);
        return clampedBase + (clampedMax - clampedBase) * combined;
    }

    /**
     * 純 Java 計算：一般敵對怪掉落「凡品碎屑」機率（每世界階級 +1%，上限 25%）。
     */
    public static double computeMobEssenceDropChance(double baseChance, int worldTier) {
        if (baseChance <= 0.0) {
            return 0.0;
        }
        return Math.min(0.25, baseChance + Math.max(0, worldTier) * 0.01);
    }

    /**
     * 純 Java 判定：是否為可於工作台／鍛造台覺醒詞綴的裝備材質（避免木／石裝備洗詞綴）。
     */
    public static boolean isCraftAwakenMaterial(String materialName) {
        if (materialName == null || materialName.isBlank()) {
            return false;
        }
        if (materialName.equals("BOW") || materialName.equals("CROSSBOW")
                || materialName.equals("SHIELD") || materialName.equals("TRIDENT")) {
            return true;
        }
        boolean tiered = materialName.startsWith("IRON_")
                || materialName.startsWith("GOLDEN_")
                || materialName.startsWith("DIAMOND_")
                || materialName.startsWith("NETHERITE_");
        if (!tiered) {
            return false;
        }
        return materialName.endsWith("_SWORD")
                || materialName.endsWith("_AXE")
                || materialName.endsWith("_PICKAXE")
                || materialName.endsWith("_SHOVEL")
                || materialName.endsWith("_HOE")
                || materialName.endsWith("_HELMET")
                || materialName.endsWith("_CHESTPLATE")
                || materialName.endsWith("_LEGGINGS")
                || materialName.endsWith("_BOOTS");
    }

    public static Material pickRandomFishingGear(ThreadLocalRandom rng) {
        return MOB_DROP_GEAR_LIST.get(rng.nextInt(MOB_DROP_GEAR_LIST.size()));
    }
}
