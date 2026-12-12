package com.kubryan.sfutilitybridge.harvest;

import io.github.thebusybiscuit.slimefun4.api.items.SlimefunItem;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.data.Ageable;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Slimefun 與作物擴充（ExoticGarden、AlchimiaVitae、FlowerPower 等）轉接器。
 *
 * <p>設計原則：
 * <ul>
 *   <li>絕不單憑原版方塊材質猜測，必須有明確的 SlimefunItem 身分與可重置生長狀態。</li>
 *   <li>ExoticGarden 灌木與果樹（頭顱/非 Ageable 方塊）原生已支援右鍵收穫，此處自動略過避免雙倍掉落。</li>
 *   <li>透過更新 Ageable BlockData 原地重置生長，完整保留 BlockStorage 內的 Slimefun 方塊資料。</li>
 * </ul>
 */
public final class SlimefunCropAdapter implements CropAdapter {

    private static final Set<String> SUPPORTED_ADDON_NAMES = Set.of(
            "exoticgarden",
            "alchimiavitae",
            "flowerpower"
    );

    private final Map<String, CustomCropRule> configuredRules = new HashMap<>();

    public void reloadRules(FileConfiguration config) {
        configuredRules.clear();
        ConfigurationSection section = config.getConfigurationSection("right-click-harvest.slimefun-crops");
        if (section == null) {
            return;
        }
        for (String rawCropId : section.getKeys(false)) {
            ConfigurationSection entry = section.getConfigurationSection(rawCropId);
            if (entry == null) {
                continue;
            }
            String cropId = rawCropId.trim().toUpperCase(Locale.ROOT);
            String seedId = entry.getString("seed-id", "SELF").trim().toUpperCase(Locale.ROOT);
            String dropId = entry.getString("drop-id", "").trim().toUpperCase(Locale.ROOT);
            int minDrops = Math.max(1, entry.getInt("min-drops", 1));
            int maxDrops = Math.max(minDrops, entry.getInt("max-drops", 3));
            configuredRules.put(cropId, new CustomCropRule(cropId, seedId, dropId, minDrops, maxDrops));
        }
    }

    @Override
    public String id() {
        return "slimefun";
    }

    @Override
    public boolean supports(Block block, @Nullable SlimefunItem sfItem) {
        if (sfItem == null || block == null) {
            return false;
        }
        // 非 Ageable 的 Slimefun 方塊（包含 ExoticGarden 原生可右鍵摘取的果樹頭顱與灌木）一律放行原生行為
        if (!(block.getBlockData() instanceof Ageable ageable) || ageable.getMaximumAge() <= 0) {
            return false;
        }

        String sfId = sfItem.getId().toUpperCase(Locale.ROOT);
        if (configuredRules.containsKey(sfId)) {
            return true;
        }

        String addonName = sfItem.getAddon() != null
                ? sfItem.getAddon().getName().trim().toLowerCase(Locale.ROOT)
                : "";
        return SUPPORTED_ADDON_NAMES.contains(addonName) && canResolveReplantTarget(sfItem);
    }

    @Override
    public boolean isMature(Block block, @Nullable SlimefunItem sfItem) {
        if (!(block.getBlockData() instanceof Ageable ageable)) {
            return false;
        }
        return ageable.getMaximumAge() > 0 && ageable.getAge() >= ageable.getMaximumAge();
    }

    @Override
    public List<ItemStack> computeDrops(
            Block block,
            @Nullable SlimefunItem sfItem,
            ItemStack effectiveTool,
            Player player
    ) {
        List<ItemStack> drops = new ArrayList<>();
        if (sfItem == null) {
            return drops;
        }

        String sfId = sfItem.getId().toUpperCase(Locale.ROOT);
        CustomCropRule rule = configuredRules.get(sfId);
        if (rule != null && !rule.dropId().isEmpty()) {
            SlimefunItem dropSf = SlimefunItem.getById(rule.dropId());
            if (dropSf != null) {
                int fortune = effectiveTool != null
                        ? effectiveTool.getEnchantmentLevel(org.bukkit.enchantments.Enchantment.FORTUNE)
                        : 0;
                int bonus = fortune > 0 ? ThreadLocalRandom.current().nextInt(fortune + 1) : 0;
                int count = ThreadLocalRandom.current().nextInt(rule.minDrops(), rule.maxDrops() + 1) + bonus;
                ItemStack stack = dropSf.getItem().clone();
                stack.setAmount(Math.max(1, count));
                drops.add(stack);
                return drops;
            }
        }

        // 優先讀取 SlimefunItem 定義的掉落表；若僅回傳 1 個方塊本體（大多數 SlimefunItem 預設值）則改交由原版表或略過，避免扣種歸零或幸運刷本體
        Collection<ItemStack> sfDrops = sfItem.getDrops();
        if (sfDrops != null && !sfDrops.isEmpty() && !isSingleSelfBlockDrop(sfItem, sfDrops)) {
            int fortune = effectiveTool != null
                    ? effectiveTool.getEnchantmentLevel(org.bukkit.enchantments.Enchantment.FORTUNE)
                    : 0;
            for (ItemStack raw : sfDrops) {
                if (raw == null || raw.getType().isAir() || raw.getAmount() <= 0) {
                    continue;
                }
                ItemStack cloned = raw.clone();
                if (fortune > 0 && isSeedOrCropStack(cloned)) {
                    cloned.setAmount(cloned.getAmount() + ThreadLocalRandom.current().nextInt(fortune + 1));
                }
                drops.add(cloned);
            }
            if (!drops.isEmpty()) {
                return drops;
            }
        }

        // 若該擴充作物委由原版方塊戰利品表產生掉落，則依有效工具計算原版掉落
        for (ItemStack drop : block.getDrops(effectiveTool, player)) {
            if (drop != null && !drop.getType().isAir() && drop.getAmount() > 0) {
                drops.add(drop.clone());
            }
        }
        return drops;
    }

    @Override
    public boolean deductReplantCost(List<ItemStack> drops, Block block, @Nullable SlimefunItem sfItem) {
        if (sfItem == null || drops.isEmpty()) {
            return false;
        }

        String sfId = sfItem.getId().toUpperCase(Locale.ROOT);
        CustomCropRule rule = configuredRules.get(sfId);
        if (rule != null) {
            String targetId = "SELF".equals(rule.seedId()) ? sfId : rule.seedId();
            if (deductOneBySlimefunId(drops, targetId)) {
                return true;
            }
            Material mat = Material.matchMaterial(targetId);
            return mat != null && VanillaCropAdapter.deductOneByMaterial(drops, mat);
        }

        // 1. 嘗試扣除同 ID 的 Slimefun 作物／種子
        if (deductOneBySlimefunId(drops, sfId)) {
            return true;
        }

        // 2. 嘗試扣除對應名稱的 Slimefun 種子（例如 TOMATO -> TOMATO_SEED / TOMATO_SEEDS）
        for (String candidateSeedId : buildSeedCandidateIds(sfId)) {
            if (deductOneBySlimefunId(drops, candidateSeedId)) {
                return true;
            }
        }

        // 3. 若該擴充作物以原版種子補種（如底層為 WHEAT / CARROTS 等），扣除對應原版種子
        Material vanillaSeed = resolveVanillaSeedForBlock(block.getType());
        return vanillaSeed != null && VanillaCropAdapter.deductOneByMaterial(drops, vanillaSeed);
    }

    @Override
    public boolean replant(Block block, @Nullable SlimefunItem sfItem) {
        if (!(block.getBlockData() instanceof Ageable ageable)) {
            return false;
        }
        ageable.setAge(0);
        // 僅修改 Ageable 狀態，不清除 BlockStorage，確保 Slimefun 方塊資料完整保留
        block.setBlockData(ageable, true);
        return true;
    }

    private boolean canResolveReplantTarget(SlimefunItem sfItem) {
        String sfId = sfItem.getId().toUpperCase(Locale.ROOT);
        if (SlimefunItem.getById(sfId) != null) {
            for (String seedId : buildSeedCandidateIds(sfId)) {
                if (SlimefunItem.getById(seedId) != null) {
                    return true;
                }
            }
        }
        Collection<ItemStack> sfDrops = sfItem.getDrops();
        if (sfDrops != null && !isSingleSelfBlockDrop(sfItem, sfDrops)) {
            for (ItemStack drop : sfDrops) {
                if (drop != null && !drop.getType().isAir()) {
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean isSingleSelfBlockDrop(SlimefunItem sfItem, Collection<ItemStack> drops) {
        if (drops == null || drops.size() != 1) {
            return false;
        }
        ItemStack only = drops.iterator().next();
        if (only == null || only.getType().isAir() || only.getAmount() != 1) {
            return false;
        }
        SlimefunItem dropSf = SlimefunItem.getByItem(only);
        return dropSf != null && dropSf.getId().equalsIgnoreCase(sfItem.getId());
    }

    private static List<String> buildSeedCandidateIds(String cropId) {
        String base = cropId.endsWith("_CROP")
                ? cropId.substring(0, cropId.length() - 5)
                : (cropId.endsWith("_PLANT") ? cropId.substring(0, cropId.length() - 6) : cropId);
        return List.of(
                base + "_SEED",
                base + "_SEEDS",
                base
        );
    }

    private static boolean deductOneBySlimefunId(List<ItemStack> drops, String targetSfId) {
        for (int i = 0; i < drops.size(); i++) {
            ItemStack stack = drops.get(i);
            if (stack == null || stack.getType().isAir() || stack.getAmount() <= 0) {
                continue;
            }
            SlimefunItem item = SlimefunItem.getByItem(stack);
            if (item != null && item.getId().equalsIgnoreCase(targetSfId)) {
                if (stack.getAmount() == 1) {
                    drops.remove(i);
                } else {
                    stack.setAmount(stack.getAmount() - 1);
                }
                return true;
            }
        }
        return false;
    }

    private static boolean isSeedOrCropStack(ItemStack stack) {
        SlimefunItem sf = SlimefunItem.getByItem(stack);
        if (sf != null) {
            String id = sf.getId().toUpperCase(Locale.ROOT);
            return id.contains("SEED") || id.contains("BERRY") || id.contains("FRUIT") || id.contains("CROP");
        }
        Material mat = stack.getType();
        return mat == Material.WHEAT_SEEDS
                || mat == Material.BEETROOT_SEEDS
                || mat == Material.CARROT
                || mat == Material.POTATO
                || mat == Material.NETHER_WART
                || mat == Material.COCOA_BEANS;
    }

    private static @Nullable Material resolveVanillaSeedForBlock(Material blockType) {
        return switch (blockType) {
            case WHEAT -> Material.WHEAT_SEEDS;
            case CARROTS -> Material.CARROT;
            case POTATOES -> Material.POTATO;
            case BEETROOTS -> Material.BEETROOT_SEEDS;
            case NETHER_WART -> Material.NETHER_WART;
            case COCOA -> Material.COCOA_BEANS;
            default -> null;
        };
    }

    private record CustomCropRule(
            String cropId,
            String seedId,
            String dropId,
            int minDrops,
            int maxDrops
    ) {}
}