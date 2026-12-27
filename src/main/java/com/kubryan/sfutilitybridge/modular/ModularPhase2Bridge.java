package com.kubryan.sfutilitybridge.modular;

import com.kubryan.sfutilitybridge.modular.ModularModels.SoulMobTier;
import io.github.thebusybiscuit.slimefun4.api.items.SlimefunItem;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.block.CreatureSpawner;
import org.bukkit.entity.EntityType;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.BlockStateMeta;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * SFU 模塊化重工二期三座專業廠房之核心加工與跨擴充解析引擎：
 * <ul>
 *     <li><b>工業離心洗礦廠（ORE_WASHER）</b>：嚴格忠於 Slimefun4 原版洗礦機／淘金盤／地獄淘金盤機率表，選配「礫石直洗兩段合一」。</li>
 *     <li><b>巨型無塵水培溫室（HYDROPONIC_GREENHOUSE）</b>：整合 ExoticGarden／Gastronomicon／FlowerPower／SlimyTreeTaps 與原版作物，支援 4 格多母株同步收成。</li>
 *     <li><b>電磁靈魂模擬塔（SOUL_SIMULATOR）</b>：嚴格驗證滿階 SoulJars 靈魂罐或已綁定 ElectricSpawners／強化刷怪籠，禁用 Boss，按生物危險度 4 階分級重電＋忠實掉落表。</li>
 * </ul>
 */
public final class ModularPhase2Bridge {

    private static final PlainTextComponentSerializer PLAIN = PlainTextComponentSerializer.plainText();
    private static final Pattern PAREN_PATTERN = Pattern.compile("[\\(（]([^()（）]{2,40})[\\)）]");
    private static final Pattern TYPE_LINE_PATTERN = Pattern.compile("(?i)(?:type|mob|entity|生物|種類|類型)\\s*[:：]\\s*([a-zA-Z0-9_\\s\\u4e00-\\u9fff-]+)");

    public static final List<String> NINE_SLIMEFUN_DUSTS = List.of(
            "IRON_DUST", "GOLD_DUST", "TIN_DUST",
            "COPPER_DUST", "SILVER_DUST", "ALUMINUM_DUST",
            "LEAD_DUST", "ZINC_DUST", "MAGNESIUM_DUST"
    );

    private ModularPhase2Bridge() {
    }

    // =========================================================================
    // 1. 工業離心洗礦廠（ORE_WASHER）：原版忠實機率表
    // =========================================================================

    public enum WasherInputKind {
        SIFTED_ORE("篩礦洗滌（9 種金屬粉＋石塊）", 0x38BDF8),
        GRAVEL("礫石淘金（篩礦／燧石／黏土／鐵粒）", 0x94A3B8),
        SOUL_SAND_OR_SOIL("地獄淘金（下界石英／金粒／烈焰粉等）", 0xC084FC);

        private final String displayName;
        private final int colorRgb;

        WasherInputKind(String displayName, int colorRgb) {
            this.displayName = displayName;
            this.colorRgb = colorRgb;
        }

        public String displayName() { return displayName; }
        public int colorRgb() { return colorRgb; }
    }

    /** 純 Java 產出代幣（便於離線單元測試與執行期具現化）。 */
    public record DropToken(@Nullable String slimefunId, @Nullable Material material, int amount) {
        public static DropToken sf(String id, int amount) {
            return new DropToken(id, null, Math.max(1, amount));
        }

        public static DropToken vanilla(Material mat, int amount) {
            return new DropToken(null, mat, Math.max(1, amount));
        }
    }

    public static @Nullable WasherInputKind classifyWasherInput(@Nullable ItemStack stack) {
        if (stack == null || stack.getType().isAir() || stack.getAmount() <= 0) return null;
        try {
            SlimefunItem sf = SlimefunItem.getByItem(stack);
            if (sf != null) {
                if ("SIFTED_ORE".equalsIgnoreCase(sf.getId())) {
                    return WasherInputKind.SIFTED_ORE;
                }
                return null;
            }
        } catch (Throwable ignored) {
        }
        return switch (stack.getType()) {
            case GRAVEL -> WasherInputKind.GRAVEL;
            case SOUL_SAND, SOUL_SOIL -> WasherInputKind.SOUL_SAND_OR_SOIL;
            default -> null;
        };
    }

    /**
     * 嚴格忠於 Slimefun4 原版機率擲骰一次洗礦／淘金產出（100% 離線可單元測試）。
     */
    public static List<DropToken> rollWasherDrops(WasherInputKind kind, boolean directGravelWash, Random rng) {
        List<DropToken> out = new ArrayList<>(2);
        switch (kind) {
            case SIFTED_ORE -> {
                String dust = NINE_SLIMEFUN_DUSTS.get(rng.nextInt(NINE_SLIMEFUN_DUSTS.size()));
                out.add(DropToken.sf(dust, 1));
                out.add(DropToken.sf("STONE_CHUNK", 1));
            }
            case GRAVEL -> {
                // Slimefun4 GoldPan 忠實權重：40% 燧石、35% 篩礦、20% 黏土球、5% 鐵粒
                int r = rng.nextInt(100);
                if (r < 40) {
                    out.add(DropToken.vanilla(Material.FLINT, 1));
                } else if (r < 75) {
                    if (directGravelWash) {
                        String dust = NINE_SLIMEFUN_DUSTS.get(rng.nextInt(NINE_SLIMEFUN_DUSTS.size()));
                        out.add(DropToken.sf(dust, 1));
                        out.add(DropToken.sf("STONE_CHUNK", 1));
                    } else {
                        out.add(DropToken.sf("SIFTED_ORE", 1));
                    }
                } else if (r < 95) {
                    out.add(DropToken.vanilla(Material.CLAY_BALL, 1));
                } else {
                    out.add(DropToken.vanilla(Material.IRON_NUGGET, 1));
                }
            }
            case SOUL_SAND_OR_SOIL -> {
                // Slimefun4 NetherGoldPan 忠實權重：50% 石英、25% 金粒、10% 地獄疙瘩、8% 烈焰粉、5% 螢石粉、2% 惡魂之淚
                int r = rng.nextInt(100);
                if (r < 50) {
                    out.add(DropToken.vanilla(Material.QUARTZ, 1));
                } else if (r < 75) {
                    out.add(DropToken.vanilla(Material.GOLD_NUGGET, 1));
                } else if (r < 85) {
                    out.add(DropToken.vanilla(Material.NETHER_WART, 1));
                } else if (r < 93) {
                    out.add(DropToken.vanilla(Material.BLAZE_POWDER, 1));
                } else if (r < 98) {
                    out.add(DropToken.vanilla(Material.GLOWSTONE_DUST, 1));
                } else {
                    out.add(DropToken.vanilla(Material.GHAST_TEAR, 1));
                }
            }
        }
        return out;
    }

    public static @Nullable ItemStack materializeDropToken(DropToken token) {
        if (token == null || token.amount() <= 0) return null;
        if (token.slimefunId() != null) {
            try {
                SlimefunItem sf = SlimefunItem.getById(token.slimefunId());
                if (sf != null) {
                    ItemStack item = sf.getItem().clone();
                    item.setAmount(token.amount());
                    return item;
                }
            } catch (Throwable ignored) {
            }
            return null;
        }
        if (token.material() != null && !token.material().isAir()) {
            return new ItemStack(token.material(), token.amount());
        }
        return null;
    }

    // =========================================================================
    // 2. 巨型無塵水培溫室（HYDROPONIC_GREENHOUSE）：全擴充植物母株解析
    // =========================================================================

    public record PlantProfile(
            String key,
            String displayName,
            String sourceAddon,
            int durationSeconds,
            int energyPerSec,
            int accentColorRgb,
            boolean yieldsSapBonus,
            @Nullable String outputSlimefunId,
            @Nullable Material outputMaterial,
            int minYield,
            int maxYield
    ) {
        public int rollYield(Random rng) {
            if (maxYield <= minYield) return Math.max(1, minYield);
            return minYield + rng.nextInt(maxYield - minYield + 1);
        }
    }

    public static @Nullable PlantProfile resolvePlantProfile(@Nullable ItemStack motherStack) {
        if (motherStack == null || motherStack.getType().isAir() || motherStack.getAmount() <= 0) return null;
        try {
            SlimefunItem sf = SlimefunItem.getByItem(motherStack);
            if (sf != null) {
                String addon = sf.getAddon() != null ? sf.getAddon().getName() : "Slimefun";
                String sfId = sf.getId();
                String resolvedOutputId = resolveAddonPlantHarvestId(sfId, addon);
                if (resolvedOutputId == null) {
                    return null;
                }
                SlimefunItem outSf = SlimefunItem.getById(resolvedOutputId);
                String name = outSf != null ? stripColor(outSf.getItemName()) : stripColor(sf.getItemName());
                return buildAddonPlantProfile(sfId, resolvedOutputId, name, addon);
            }
        } catch (Throwable ignored) {
        }
        return resolveVanillaPlantProfile(motherStack.getType());
    }

    /**
     * 純 Java 擴充植物識別與收成 ID 推導（支援 ExoticGarden／Gastronomicon／FlowerPower／SlimyTreeTaps）。
     */
    public static @Nullable PlantProfile buildAddonPlantProfile(
            String motherSfId,
            String harvestSfId,
            String displayName,
            String addonName
    ) {
        String addonLow = addonName == null ? "" : addonName.toLowerCase(Locale.ROOT);
        String idUp = motherSfId.toUpperCase(Locale.ROOT);

        if (addonLow.contains("slimytreetaps") || idUp.contains("RUBBER_SAPLING") || idUp.contains("SLIMY_SAPLING")) {
            return new PlantProfile(
                    "ADDON:" + motherSfId, displayName, addonName,
                    7, 140, 0x65A30D, true, harvestSfId, null, 2, 3
            );
        }
        if (addonLow.contains("exoticgarden")) {
            return new PlantProfile(
                    "ADDON:" + motherSfId, displayName, "ExoticGarden",
                    7, 130, 0x22C55E, false, harvestSfId, null, 2, 4
            );
        }
        if (addonLow.contains("gastronomicon")) {
            return new PlantProfile(
                    "ADDON:" + motherSfId, displayName, "Gastronomicon",
                    7, 130, 0x84CC16, false, harvestSfId, null, 2, 3
            );
        }
        if (addonLow.contains("flowerpower")) {
            return new PlantProfile(
                    "ADDON:" + motherSfId, displayName, "FlowerPower",
                    8, 150, 0xF472B6, false, harvestSfId, null, 1, 2
            );
        }
        return new PlantProfile(
                "ADDON:" + motherSfId, displayName, addonName,
                8, 140, 0x4ADE80, false, harvestSfId, null, 1, 2
        );
    }

    private static @Nullable String resolveAddonPlantHarvestId(String sfId, String addonName) {
        String id = sfId.toUpperCase(Locale.ROOT);
        String addonLow = addonName == null ? "" : addonName.toLowerCase(Locale.ROOT);

        // 禁止把機器、工具、鍋具、料理成品放進溫室複製
        String[] forbidden = {
                "MACHINE", "GENERATOR", "FURNACE", "KITCHEN", "POT", "PAN", "KNIFE", "SPOON",
                "PIE", "CAKE", "SMOOTHIE", "JUICE", "SOUP", "STEW", "SALAD", "SANDWICH",
                "BURGER", "PIZZA", "BREAD", "COOKIE", "SWORD", "AXE", "PICKAXE", "HOE",
                "ARMOR", "HELMET", "CHESTPLATE", "LEGGINGS", "BOOTS", "TAP", "BUCKET"
        };
        for (String kw : forbidden) {
            if (id.contains(kw)) return null;
        }

        boolean isKnownPlantAddon = addonLow.contains("exoticgarden")
                || addonLow.contains("gastronomicon")
                || addonLow.contains("flowerpower")
                || addonLow.contains("slimytreetaps");

        if (id.endsWith("_SAPLING") || id.endsWith("_BUSH") || id.endsWith("_SEEDS") || id.endsWith("_SEED")) {
            String base = id.replaceAll("_(SAPLING|BUSH|SEEDS|SEED)$", "");
            if (SlimefunItem.getById(base) != null) {
                return base;
            }
            return sfId;
        }

        if (isKnownPlantAddon) {
            if (id.endsWith("_PLANT") || id.endsWith("_CROP") || id.endsWith("_FRUIT")
                    || id.endsWith("_BERRY") || id.endsWith("_FLOWER") || id.endsWith("_LEAF")
                    || id.endsWith("_HERB") || id.endsWith("_SPICE")
                    || addonLow.contains("exoticgarden")
                    || addonLow.contains("flowerpower")) {
                return sfId;
            }
            // Gastronomicon：若存在 <ID>_SEEDS 則代表它本身就是農作物
            if (SlimefunItem.getById(id + "_SEEDS") != null || SlimefunItem.getById(id + "_SEED") != null) {
                return sfId;
            }
        }
        return null;
    }

    /**
     * 查找 SlimyTreeTaps 樹液／橡膠副產物（執行期動態匹配，沒裝插件時安全降級為黏液球）。
     */
    public static ItemStack resolveTreeSapBonusItem() {
        String[] candidates = {"STICKY_RESIN", "RUBBER", "TREE_SAP", "SAP", "RAW_RUBBER", "SLIMY_RESIN"};
        for (String id : candidates) {
            try {
                SlimefunItem sf = SlimefunItem.getById(id);
                if (sf != null) {
                    ItemStack item = sf.getItem().clone();
                    item.setAmount(1);
                    return item;
                }
            } catch (Throwable ignored) {
            }
        }
        return new ItemStack(Material.SLIME_BALL, 1);
    }

    /**
     * 原版作物與原版樹苗（刻意設定較慢週期 10s 與 180 J/s 耗電，確保前期戶外農林系統仍有高性價比）。
     */
    public static @Nullable PlantProfile resolveVanillaPlantProfile(@Nullable Material mat) {
        if (mat == null || mat == Material.AIR || mat == Material.CAVE_AIR || mat == Material.VOID_AIR) return null;
        return switch (mat) {
            case WHEAT_SEEDS, WHEAT -> vanillaPlant("小麥", Material.WHEAT, 2, 3, 0xEAB308);
            case CARROT -> vanillaPlant("胡蘿蔔", Material.CARROT, 2, 4, 0xF97316);
            case POTATO -> vanillaPlant("馬鈴薯", Material.POTATO, 2, 4, 0xD97706);
            case BEETROOT_SEEDS, BEETROOT -> vanillaPlant("甜菜根", Material.BEETROOT, 2, 3, 0xDC2626);
            case MELON_SEEDS, MELON_SLICE -> vanillaPlant("西瓜片", Material.MELON_SLICE, 3, 5, 0xEF4444);
            case PUMPKIN_SEEDS, PUMPKIN -> vanillaPlant("南瓜", Material.PUMPKIN, 1, 2, 0xEA580C);
            case SUGAR_CANE -> vanillaPlant("甘蔗", Material.SUGAR_CANE, 2, 4, 0x84CC16);
            case CACTUS -> vanillaPlant("仙人掌", Material.CACTUS, 2, 3, 0x16A34A);
            case BAMBOO -> vanillaPlant("竹子", Material.BAMBOO, 3, 6, 0x65A30D);
            case COCOA_BEANS -> vanillaPlant("可可豆", Material.COCOA_BEANS, 2, 3, 0x92400E);
            case KELP -> vanillaPlant("海帶", Material.KELP, 3, 5, 0x059669);
            case NETHER_WART -> vanillaPlant("地獄疙瘩", Material.NETHER_WART, 2, 3, 0xB91C1C);
            case SWEET_BERRIES -> vanillaPlant("甜莓", Material.SWEET_BERRIES, 2, 4, 0xE11D48);
            case GLOW_BERRIES -> vanillaPlant("發光莓", Material.GLOW_BERRIES, 2, 3, 0xF59E0B);
            case CHORUS_FLOWER, CHORUS_FRUIT -> vanillaPlant("紫頌果", Material.CHORUS_FRUIT, 2, 3, 0xA855F7);
            case RED_MUSHROOM -> vanillaPlant("紅色蘑菇", Material.RED_MUSHROOM, 2, 3, 0xEF4444);
            case BROWN_MUSHROOM -> vanillaPlant("棕色蘑菇", Material.BROWN_MUSHROOM, 2, 3, 0xA16207);
            case CRIMSON_FUNGUS -> vanillaPlant("緋紅蕈菇", Material.CRIMSON_FUNGUS, 2, 3, 0xBE123C);
            case WARPED_FUNGUS -> vanillaPlant("詭異蕈菇", Material.WARPED_FUNGUS, 2, 3, 0x0D9488);
            case OAK_SAPLING -> vanillaPlant("橡木原木", Material.OAK_LOG, 2, 3, 0x65A30D);
            case SPRUCE_SAPLING -> vanillaPlant("雲杉原木", Material.SPRUCE_LOG, 2, 3, 0x15803D);
            case BIRCH_SAPLING -> vanillaPlant("樺木原木", Material.BIRCH_LOG, 2, 3, 0xA3E635);
            case JUNGLE_SAPLING -> vanillaPlant("叢林原木", Material.JUNGLE_LOG, 2, 3, 0x16A34A);
            case ACACIA_SAPLING -> vanillaPlant("相思木原木", Material.ACACIA_LOG, 2, 3, 0x84CC16);
            case DARK_OAK_SAPLING -> vanillaPlant("黑橡木原木", Material.DARK_OAK_LOG, 2, 3, 0x166534);
            case CHERRY_SAPLING -> vanillaPlant("櫻花原木", Material.CHERRY_LOG, 2, 3, 0xF472B6);
            case MANGROVE_PROPAGULE -> vanillaPlant("紅樹林原木", Material.MANGROVE_LOG, 2, 3, 0x4D7C0F);
            // 普通觀賞花朵（刻意排除凋零玫瑰防破平衡）
            case DANDELION, POPPY, BLUE_ORCHID, ALLIUM, AZURE_BLUET,
                    RED_TULIP, ORANGE_TULIP, WHITE_TULIP, PINK_TULIP,
                    OXEYE_DAISY, CORNFLOWER, LILY_OF_THE_VALLEY,
                    SUNFLOWER, LILAC, ROSE_BUSH, PEONY ->
                    vanillaPlant(mat.name(), mat, 2, 3, 0xF472B6);
            default -> null;
        };
    }

    private static PlantProfile vanillaPlant(String name, Material outMat, int min, int max, int rgb) {
        return new PlantProfile("VANILLA:" + outMat.name(), name, "Minecraft", 10, 180, rgb, false, null, outMat, min, max);
    }

    // =========================================================================
    // 3. 電磁靈魂模擬塔（SOUL_SIMULATOR）：SoulJars / ElectricSpawners 驗證與掉落表
    // =========================================================================

    public record SoulCoreProfile(
            String entityTypeName,
            String displayName,
            SoulMobTier tier,
            String sourceLabel,
            int hologramColorRgb
    ) {
    }

    public record SoulCoreValidation(boolean valid, @Nullable SoulCoreProfile profile, @Nullable String errorMessage) {
        public static SoulCoreValidation ok(SoulCoreProfile profile) {
            return new SoulCoreValidation(true, profile, null);
        }

        public static SoulCoreValidation fail(String msg) {
            return new SoulCoreValidation(false, null, msg);
        }
    }

    public static SoulCoreValidation validateSoulCoreItem(
            @Nullable ItemStack coreItem,
            @Nullable Set<String> extraBannedMobs
    ) {
        if (coreItem == null || coreItem.getType().isAir() || coreItem.getAmount() <= 0) {
            return SoulCoreValidation.fail("尚未放入靈魂核心（請放入已集滿的 SoulJar 或電動／修復刷怪籠）");
        }

        String sfId = null;
        String addonName = "";
        try {
            SlimefunItem sf = SlimefunItem.getByItem(coreItem);
            if (sf != null) {
                sfId = sf.getId();
                addonName = sf.getAddon() != null ? sf.getAddon().getName() : "Slimefun";
            }
        } catch (Throwable ignored) {
        }

        String displayName = "";
        List<String> loreLines = new ArrayList<>();
        String spawnerEntityFromBlockState = null;
        String pdcEntityHint = null;
        Integer pdcSouls = null;

        ItemMeta meta = coreItem.getItemMeta();
        if (meta != null) {
            if (meta.hasDisplayName() && meta.displayName() != null) {
                displayName = PLAIN.serialize(meta.displayName());
            }
            if (meta.hasLore() && meta.lore() != null) {
                for (Component c : meta.lore()) {
                    loreLines.add(PLAIN.serialize(c));
                }
            }
            if (meta instanceof BlockStateMeta bsm && bsm.getBlockState() instanceof CreatureSpawner cs) {
                if (cs.getSpawnedType() != null) {
                    spawnerEntityFromBlockState = cs.getSpawnedType().name();
                }
            }
            PersistentDataContainer pdc = meta.getPersistentDataContainer();
            for (NamespacedKey key : pdc.getKeys()) {
                String k = key.getKey().toLowerCase(Locale.ROOT);
                if (k.contains("entity") || k.contains("mob") || k.contains("spawner") || k.equals("type")) {
                    String v = pdc.get(key, PersistentDataType.STRING);
                    if (v != null && !v.isBlank()) pdcEntityHint = v;
                } else if (k.contains("soul")) {
                    Integer iv = pdc.get(key, PersistentDataType.INTEGER);
                    if (iv != null) pdcSouls = iv;
                }
            }
        }

        return validateSoulCoreMetadata(
                sfId, addonName, coreItem.getType(), displayName, loreLines,
                spawnerEntityFromBlockState, pdcEntityHint, pdcSouls, extraBannedMobs
        );
    }

    /**
     * 純 Java 靈魂核心驗證邏輯（100% 離線可單元測試）。
     */
    public static SoulCoreValidation validateSoulCoreMetadata(
            @Nullable String slimefunId,
            @Nullable String addonName,
            Material material,
            String displayName,
            List<String> loreLines,
            @Nullable String blockStateEntity,
            @Nullable String pdcEntityHint,
            @Nullable Integer pdcSouls,
            @Nullable Set<String> extraBannedMobs
    ) {
        String id = slimefunId == null ? "" : slimefunId.trim().toUpperCase(Locale.ROOT);
        String addon = addonName == null ? "" : addonName.toLowerCase(Locale.ROOT);

        if ("BROKEN_SPAWNER".equals(id)) {
            return SoulCoreValidation.fail("破損刷怪籠無法直接使用，請先修復為「強化／修復刷怪籠」或電動刷怪籠");
        }

        boolean isSoulJar = id.contains("SOUL_JAR") || addon.contains("souljars");
        boolean isElectricOrRepairedSpawner = id.contains("ELECTRIC_SPAWNER")
                || id.contains("POWERED_SPAWNER")
                || "REPAIRED_SPAWNER".equals(id)
                || addon.contains("electricspawners")
                || material == Material.SPAWNER;

        if (!isSoulJar && !isElectricOrRepairedSpawner) {
            return SoulCoreValidation.fail("僅接受「已集滿的 SoulJar 靈魂罐」、「ElectricSpawners 電動刷怪籠」或「已綁定強化刷怪籠」");
        }

        if (isSoulJar) {
            boolean filled = id.startsWith("FILLED_")
                    || containsFilledMarker(displayName, loreLines, pdcSouls);
            if (!filled) {
                return SoulCoreValidation.fail("此 SoulJar 靈魂罐尚未集滿靈魂，請先在野外擊殺對應生物集滿！");
            }
        }

        String entity = extractEntityTypeName(id, blockStateEntity, pdcEntityHint, displayName, loreLines);
        if (entity == null) {
            return SoulCoreValidation.fail("無法辨識此核心綁定的怪物種類（請確認非空白刷怪籠或空靈魂罐）");
        }
        if (ModularModels.isBannedSoulEntity(entity, extraBannedMobs)) {
            return SoulCoreValidation.fail("禁止模擬 Boss 或特殊受保護生物：" + entity);
        }
        if (!MOB_LOOT_TABLES.containsKey(entity)) {
            return SoulCoreValidation.fail("目前不支援模擬該生物：" + entity);
        }

        SoulMobTier tier = ModularModels.classifySoulMobTier(entity);
        String sourceLabel = isSoulJar ? "SoulJar 滿階靈魂罐" : "電動／強化刷怪籠";
        return SoulCoreValidation.ok(new SoulCoreProfile(
                entity,
                friendlyMobName(entity),
                tier,
                sourceLabel,
                hologramColorForMob(entity)
        ));
    }

    private static boolean containsFilledMarker(String displayName, List<String> loreLines, @Nullable Integer pdcSouls) {
        StringBuilder all = new StringBuilder(displayName == null ? "" : displayName);
        for (String l : loreLines) {
            all.append('\n').append(l);
        }
        String text = all.toString();
        String lower = text.toLowerCase(Locale.ROOT);
        if (lower.contains("filled") || lower.contains("已滿") || lower.contains("滿階") || lower.contains("100%")) {
            return true;
        }
        // 解析 "X / Y" 進度格式（例如 "Killed Souls: 128 / 128" 或 "靈魂: 64/64"）
        Matcher frac = Pattern.compile("(\\d+)\\s*/\\s*(\\d+)").matcher(text);
        if (frac.find()) {
            try {
                int cur = Integer.parseInt(frac.group(1));
                int max = Integer.parseInt(frac.group(2));
                return max > 0 && cur >= max;
            } catch (NumberFormatException ignored) {
            }
        }
        return pdcSouls != null && pdcSouls >= 64;
    }

    public static @Nullable String extractEntityTypeName(
            String slimefunId,
            @Nullable String blockStateEntity,
            @Nullable String pdcEntityHint,
            String displayName,
            List<String> loreLines
    ) {
        String candidate = normalizeMobName(blockStateEntity);
        if (candidate != null) return candidate;

        candidate = normalizeMobName(pdcEntityHint);
        if (candidate != null) return candidate;

        // Slimefun ID 後綴（例如 FILLED_ZOMBIE_SOUL_JAR / ELECTRIC_SPAWNER_BLAZE / WITHER_SKELETON_SOUL_JAR）
        if (slimefunId != null && !slimefunId.isBlank()) {
            String stripped = slimefunId.toUpperCase(Locale.ROOT)
                    .replace("FILLED_", "")
                    .replace("ELECTRIC_SPAWNER_", "")
                    .replace("POWERED_SPAWNER_", "")
                    .replace("_ELECTRIC_SPAWNER", "")
                    .replace("_POWERED_SPAWNER", "")
                    .replace("SOUL_JAR_", "")
                    .replace("_SOUL_JAR", "");
            candidate = normalizeMobName(stripped);
            if (candidate != null) return candidate;
        }

        // 名稱與 Lore 括號或 Type: 標記
        List<String> texts = new ArrayList<>();
        if (displayName != null && !displayName.isBlank()) texts.add(displayName);
        if (loreLines != null) texts.addAll(loreLines);

        for (String line : texts) {
            Matcher mType = TYPE_LINE_PATTERN.matcher(line);
            if (mType.find()) {
                candidate = normalizeMobName(mType.group(1));
                if (candidate != null) return candidate;
            }
            Matcher mParen = PAREN_PATTERN.matcher(line);
            while (mParen.find()) {
                candidate = normalizeMobName(mParen.group(1));
                if (candidate != null) return candidate;
            }
        }
        return null;
    }

    private static final Map<String, String> CHINESE_MOB_ALIASES = Map.ofEntries(
            Map.entry("殭屍", "ZOMBIE"), Map.entry("僵尸", "ZOMBIE"),
            Map.entry("骷髏", "SKELETON"), Map.entry("骷髅", "SKELETON"),
            Map.entry("苦力怕", "CREEPER"), Map.entry("爬行者", "CREEPER"),
            Map.entry("蜘蛛", "SPIDER"), Map.entry("洞穴蜘蛛", "CAVE_SPIDER"),
            Map.entry("終界使者", "ENDERMAN"), Map.entry("末影人", "ENDERMAN"),
            Map.entry("烈焰人", "BLAZE"), Map.entry("烈焰使者", "BLAZE"),
            Map.entry("凋零骷髏", "WITHER_SKELETON"), Map.entry("凋灵骷髅", "WITHER_SKELETON"),
            Map.entry("史萊姆", "SLIME"), Map.entry("史莱姆", "SLIME"),
            Map.entry("岩漿立方怪", "MAGMA_CUBE"), Map.entry("岩浆怪", "MAGMA_CUBE"),
            Map.entry("女巫", "WITCH"),
            Map.entry("惡魂", "GHAST"), Map.entry("恶魂", "GHAST"),
            Map.entry("界伏蚌", "SHULKER"), Map.entry("潜影贝", "SHULKER"),
            Map.entry("守護者", "GUARDIAN"), Map.entry("守卫者", "GUARDIAN"),
            Map.entry("幻翼", "PHANTOM"),
            Map.entry("沉屍", "DROWNED"), Map.entry("溺尸", "DROWNED"),
            Map.entry("豬布林", "PIGLIN"), Map.entry("猪灵", "PIGLIN"),
            Map.entry("殭屍豬布林", "ZOMBIFIED_PIGLIN"), Map.entry("僵尸猪灵", "ZOMBIFIED_PIGLIN"),
            Map.entry("喚魔者", "EVOKER"), Map.entry("唤魔者", "EVOKER"),
            Map.entry("掠奪者", "PILLAGER"), Map.entry("衛道士", "VINDICATOR"),
            Map.entry("牛", "COW"), Map.entry("豬", "PIG"), Map.entry("猪", "PIG"),
            Map.entry("羊", "SHEEP"), Map.entry("綿羊", "SHEEP"),
            Map.entry("雞", "CHICKEN"), Map.entry("鸡", "CHICKEN"),
            Map.entry("魷魚", "SQUID"), Map.entry("發光魷魚", "GLOW_SQUID"),
            Map.entry("兔子", "RABBIT"), Map.entry("微風", "BREEZE"),
            Map.entry("凋零", "WITHER"), Map.entry("終界龍", "ENDER_DRAGON"),
            Map.entry("伏守者", "WARDEN"), Map.entry("遠古守護者", "ELDER_GUARDIAN"),
            Map.entry("鐵魔像", "IRON_GOLEM"), Map.entry("村民", "VILLAGER")
    );

    public static @Nullable String normalizeMobName(@Nullable String raw) {
        if (raw == null || raw.isBlank()) return null;
        String trimmed = raw.trim();
        String cn = CHINESE_MOB_ALIASES.get(trimmed);
        if (cn != null) return cn;

        String norm = trimmed.toUpperCase(Locale.ROOT)
                .replace('-', '_')
                .replace(' ', '_')
                .replaceAll("[^A-Z0-9_]", "");
        if (norm.isEmpty()) return null;
        if ("PIG_ZOMBIE".equals(norm) || "ZOMBIE_PIGMAN".equals(norm)) return "ZOMBIFIED_PIGLIN";
        if ("MUSHROOM_COW".equals(norm)) return "MOOSHROOM";

        // 確認為已知合法生物（支援離線測試不依賴 Registry）
        if (MOB_LOOT_TABLES.containsKey(norm) || ModularModels.isBannedSoulEntity(norm, null)) {
            return norm;
        }
        try {
            EntityType et = EntityType.valueOf(norm);
            return et.name();
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }

    public record LootEntry(Material material, int minAmt, int maxAmt, double chance) {
    }

    private static final Map<String, List<LootEntry>> MOB_LOOT_TABLES = buildMobLootTables();

    private static Map<String, List<LootEntry>> buildMobLootTables() {
        Map<String, List<LootEntry>> m = new LinkedHashMap<>();
        // T1 和平／低階生物
        m.put("COW", List.of(new LootEntry(Material.BEEF, 1, 3, 1.0), new LootEntry(Material.LEATHER, 1, 2, 0.85)));
        m.put("MOOSHROOM", List.of(new LootEntry(Material.BEEF, 1, 3, 1.0), new LootEntry(Material.LEATHER, 1, 2, 0.85), new LootEntry(Material.RED_MUSHROOM, 1, 2, 0.50)));
        m.put("PIG", List.of(new LootEntry(Material.PORKCHOP, 1, 3, 1.0)));
        m.put("SHEEP", List.of(new LootEntry(Material.WHITE_WOOL, 1, 1, 1.0), new LootEntry(Material.MUTTON, 1, 2, 1.0)));
        m.put("CHICKEN", List.of(new LootEntry(Material.CHICKEN, 1, 1, 1.0), new LootEntry(Material.FEATHER, 1, 2, 0.90)));
        m.put("RABBIT", List.of(new LootEntry(Material.RABBIT, 1, 1, 0.90), new LootEntry(Material.RABBIT_HIDE, 1, 1, 0.70), new LootEntry(Material.RABBIT_FOOT, 1, 1, 0.10)));
        m.put("SQUID", List.of(new LootEntry(Material.INK_SAC, 1, 3, 1.0)));
        m.put("GLOW_SQUID", List.of(new LootEntry(Material.GLOW_INK_SAC, 1, 3, 1.0)));

        // T2 常見敵對生物
        m.put("ZOMBIE", List.of(new LootEntry(Material.ROTTEN_FLESH, 1, 2, 1.0), new LootEntry(Material.IRON_INGOT, 1, 1, 0.025), new LootEntry(Material.CARROT, 1, 1, 0.025), new LootEntry(Material.POTATO, 1, 1, 0.025)));
        m.put("HUSK", List.of(new LootEntry(Material.ROTTEN_FLESH, 1, 2, 1.0), new LootEntry(Material.SAND, 1, 2, 0.35)));
        m.put("DROWNED", List.of(new LootEntry(Material.ROTTEN_FLESH, 1, 2, 1.0), new LootEntry(Material.COPPER_INGOT, 1, 1, 0.11), new LootEntry(Material.NAUTILUS_SHELL, 1, 1, 0.03)));
        m.put("SKELETON", List.of(new LootEntry(Material.BONE, 1, 2, 1.0), new LootEntry(Material.ARROW, 1, 2, 0.85)));
        m.put("STRAY", List.of(new LootEntry(Material.BONE, 1, 2, 1.0), new LootEntry(Material.ARROW, 1, 2, 0.85)));
        m.put("BOGGED", List.of(new LootEntry(Material.BONE, 1, 2, 1.0), new LootEntry(Material.ARROW, 1, 2, 0.85)));
        m.put("CREEPER", List.of(new LootEntry(Material.GUNPOWDER, 1, 2, 1.0)));
        m.put("SPIDER", List.of(new LootEntry(Material.STRING, 1, 2, 1.0), new LootEntry(Material.SPIDER_EYE, 1, 1, 0.33)));
        m.put("CAVE_SPIDER", List.of(new LootEntry(Material.STRING, 1, 2, 1.0), new LootEntry(Material.SPIDER_EYE, 1, 1, 0.50)));
        m.put("SLIME", List.of(new LootEntry(Material.SLIME_BALL, 1, 2, 1.0)));

        // T3 地獄／終界中階
        m.put("BLAZE", List.of(new LootEntry(Material.BLAZE_ROD, 1, 1, 0.70)));
        m.put("ENDERMAN", List.of(new LootEntry(Material.ENDER_PEARL, 1, 1, 0.65)));
        m.put("MAGMA_CUBE", List.of(new LootEntry(Material.MAGMA_CREAM, 1, 2, 0.80)));
        m.put("WITCH", List.of(new LootEntry(Material.REDSTONE, 1, 2, 0.45), new LootEntry(Material.GLOWSTONE_DUST, 1, 2, 0.45), new LootEntry(Material.SUGAR, 1, 2, 0.40), new LootEntry(Material.GLASS_BOTTLE, 1, 2, 0.35), new LootEntry(Material.GUNPOWDER, 1, 2, 0.30)));
        m.put("ZOMBIFIED_PIGLIN", List.of(new LootEntry(Material.ROTTEN_FLESH, 1, 1, 0.85), new LootEntry(Material.GOLD_NUGGET, 1, 2, 0.75), new LootEntry(Material.GOLD_INGOT, 1, 1, 0.025)));
        m.put("PIGLIN", List.of(new LootEntry(Material.GOLD_NUGGET, 1, 2, 0.65), new LootEntry(Material.LEATHER, 1, 1, 0.35)));
        m.put("HOGLIN", List.of(new LootEntry(Material.PORKCHOP, 2, 4, 1.0), new LootEntry(Material.LEATHER, 1, 2, 0.70)));
        m.put("GUARDIAN", List.of(new LootEntry(Material.PRISMARINE_SHARD, 1, 2, 1.0), new LootEntry(Material.PRISMARINE_CRYSTALS, 1, 1, 0.40), new LootEntry(Material.COD, 1, 1, 0.40)));
        m.put("PHANTOM", List.of(new LootEntry(Material.PHANTOM_MEMBRANE, 1, 1, 0.75)));
        m.put("PILLAGER", List.of(new LootEntry(Material.ARROW, 1, 2, 0.85), new LootEntry(Material.EMERALD, 1, 1, 0.25)));

        // T4 終局菁英（不吃掠奪加成，嚴格控制稀有頭顱機率）
        m.put("WITHER_SKELETON", List.of(new LootEntry(Material.COAL, 1, 1, 0.60), new LootEntry(Material.BONE, 1, 2, 0.90), new LootEntry(Material.WITHER_SKELETON_SKULL, 1, 1, 0.025)));
        m.put("SHULKER", List.of(new LootEntry(Material.SHULKER_SHELL, 1, 1, 0.50)));
        m.put("GHAST", List.of(new LootEntry(Material.GUNPOWDER, 1, 2, 0.85), new LootEntry(Material.GHAST_TEAR, 1, 1, 0.60)));
        m.put("EVOKER", List.of(new LootEntry(Material.EMERALD, 1, 2, 0.90), new LootEntry(Material.TOTEM_OF_UNDYING, 1, 1, 0.12)));
        m.put("VINDICATOR", List.of(new LootEntry(Material.EMERALD, 1, 1, 0.75)));
        m.put("RAVAGER", List.of(new LootEntry(Material.SADDLE, 1, 1, 0.35), new LootEntry(Material.LEATHER, 2, 4, 1.0)));
        m.put("BREEZE", List.of(new LootEntry(Material.BREEZE_ROD, 1, 2, 0.80)));
        return m;
    }

    /**
     * 依原版忠實掉落表擲骰單次模擬產出（不吃武器掠奪加成）＋ 35% 附產 1 瓶經驗瓶。
     */
    public static List<DropToken> rollSoulSimulatorDrops(String entityTypeName, Random rng) {
        List<DropToken> out = new ArrayList<>();
        List<LootEntry> entries = MOB_LOOT_TABLES.get(entityTypeName.toUpperCase(Locale.ROOT));
        if (entries == null) return out;
        for (LootEntry e : entries) {
            if (rng.nextDouble() < e.chance()) {
                int amt = e.maxAmt() <= e.minAmt()
                        ? e.minAmt()
                        : e.minAmt() + rng.nextInt(e.maxAmt() - e.minAmt() + 1);
                if (amt > 0) {
                    out.add(DropToken.vanilla(e.material(), amt));
                }
            }
        }
        // 保底至少掉落表首項（避免玩家繳高額電費卻空車）
        if (out.isEmpty() && !entries.isEmpty()) {
            LootEntry first = entries.get(0);
            out.add(DropToken.vanilla(first.material(), Math.max(1, first.minAmt())));
        }
        // 35% 機率附產 1 瓶經驗瓶
        if (rng.nextDouble() < 0.35) {
            out.add(DropToken.vanilla(Material.EXPERIENCE_BOTTLE, 1));
        }
        return out;
    }

    public static String friendlyMobName(String entityTypeName) {
        return switch (entityTypeName.toUpperCase(Locale.ROOT)) {
            case "COW" -> "牛";
            case "MOOSHROOM" -> "哞菇";
            case "PIG" -> "豬";
            case "SHEEP" -> "綿羊";
            case "CHICKEN" -> "雞";
            case "RABBIT" -> "兔子";
            case "SQUID" -> "魷魚";
            case "GLOW_SQUID" -> "發光魷魚";
            case "ZOMBIE" -> "殭屍";
            case "HUSK" -> "屍殼";
            case "DROWNED" -> "沉屍";
            case "SKELETON" -> "骷髏";
            case "STRAY" -> "流髑";
            case "BOGGED" -> "沼骸";
            case "CREEPER" -> "苦力怕";
            case "SPIDER" -> "蜘蛛";
            case "CAVE_SPIDER" -> "洞穴蜘蛛";
            case "SLIME" -> "史萊姆";
            case "BLAZE" -> "烈焰人";
            case "ENDERMAN" -> "終界使者";
            case "MAGMA_CUBE" -> "岩漿立方怪";
            case "WITCH" -> "女巫";
            case "ZOMBIFIED_PIGLIN" -> "殭屍豬布林";
            case "PIGLIN" -> "豬布林";
            case "HOGLIN" -> "豬布獸";
            case "GUARDIAN" -> "守護者";
            case "PHANTOM" -> "幻翼";
            case "PILLAGER" -> "掠奪者";
            case "WITHER_SKELETON" -> "凋零骷髏";
            case "SHULKER" -> "界伏蚌";
            case "GHAST" -> "惡魂";
            case "EVOKER" -> "喚魔者";
            case "VINDICATOR" -> "衛道士";
            case "RAVAGER" -> "劫毀獸";
            case "BREEZE" -> "微風";
            default -> entityTypeName;
        };
    }

    public static int hologramColorForMob(String entityTypeName) {
        return switch (entityTypeName.toUpperCase(Locale.ROOT)) {
            case "BLAZE", "MAGMA_CUBE" -> 0xF97316;
            case "ENDERMAN", "SHULKER", "WITCH" -> 0xA855F7;
            case "WITHER_SKELETON" -> 0x64748B;
            case "CREEPER", "SLIME", "ZOMBIE" -> 0x22C55E;
            case "GUARDIAN", "DROWNED", "BREEZE" -> 0x38BDF8;
            case "GHAST", "SKELETON" -> 0xE2E8F0;
            default -> 0xC084FC;
        };
    }

    public static Material hologramBlockForMob(@Nullable String entityTypeName) {
        if (entityTypeName == null) return Material.AMETHYST_BLOCK;
        return switch (entityTypeName.toUpperCase(Locale.ROOT)) {
            case "BLAZE", "MAGMA_CUBE" -> Material.MAGMA_BLOCK;
            case "ENDERMAN", "SHULKER", "WITCH" -> Material.PURPUR_BLOCK;
            case "WITHER_SKELETON" -> Material.COAL_BLOCK;
            case "CREEPER", "SLIME", "ZOMBIE" -> Material.SLIME_BLOCK;
            case "GUARDIAN", "DROWNED", "BREEZE" -> Material.PRISMARINE;
            case "GHAST", "SKELETON" -> Material.BONE_BLOCK;
            default -> Material.AMETHYST_BLOCK;
        };
    }

    private static String stripColor(@Nullable String raw) {
        if (raw == null) return "";
        return raw.replaceAll("§[0-9a-fk-orxA-FK-ORX]", "").replaceAll("&[0-9a-fk-orA-FK-OR]", "").trim();
    }
}
