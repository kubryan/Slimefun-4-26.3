package com.kubryan.sfutilitybridge.fishing;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import com.kubryan.sfutilitybridge.land.Claim;
import com.kubryan.sfutilitybridge.land.ClaimManager;
import com.kubryan.sfutilitybridge.land.LandFlag;
import io.github.thebusybiscuit.slimefun4.api.events.PlayerRightClickEvent;
import io.github.thebusybiscuit.slimefun4.api.items.ItemGroup;
import io.github.thebusybiscuit.slimefun4.api.items.SlimefunItem;
import io.github.thebusybiscuit.slimefun4.api.items.SlimefunItemStack;
import io.github.thebusybiscuit.slimefun4.api.recipes.RecipeType;
import io.github.thebusybiscuit.slimefun4.core.handlers.BlockUseHandler;
import io.github.thebusybiscuit.slimefun4.core.handlers.ItemConsumptionHandler;
import io.github.thebusybiscuit.slimefun4.implementation.SlimefunItems;
import io.github.thebusybiscuit.slimefun4.implementation.items.SimpleSlimefunItem;
import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * 生態釣魚與料理 Slimefun 註冊器：
 * <ul>
 *     <li>釣魚工作台（{@code SFU_FISHING_WORKBENCH}）</li>
 *     <li>五階生態釣竿（槽位 1 → 1 → 2 → 2 → 3）＋ 12 種功能模組</li>
 *     <li>中間材料（魚鱗、精煉魚油、秘境魚餌）</li>
 *     <li>自建輕量 8 道魚料理（標準 {@link SlimefunItem} 實作 {@code getFoodValue}/{@code getSaturation} 供 {@code FoodTooltipManager} 自動渲染）</li>
 * </ul>
 */
public final class FishingSlimefunRegistry {

    public static final String WORKBENCH_ID = "SFU_FISHING_WORKBENCH";
    public static final String FISH_SCALES_ID = "SFU_FISH_SCALES";
    public static final String FISH_OIL_ID = "SFU_REFINED_FISH_OIL";
    public static final String BAIT_RARE_ID = "SFU_FISHING_BAIT_RARE";

    private final SFUtilityBridge plugin;
    private final FishingManager fishingManager;

    public FishingSlimefunRegistry(SFUtilityBridge plugin, FishingManager fishingManager) {
        this.plugin = plugin;
        this.fishingManager = fishingManager;
    }

    public void register() {
        ItemGroup group = com.kubryan.sfutilitybridge.slimefun.SfuGuideCategoryRegistry.getSubGroup(
                plugin,
                com.kubryan.sfutilitybridge.slimefun.SfuGuideCategoryRegistry.SfuSubCategory.FISHING
        );
        ItemGroup foodGroup = com.kubryan.sfutilitybridge.slimefun.SfuGuideCategoryRegistry.getSubGroup(
                plugin,
                com.kubryan.sfutilitybridge.slimefun.SfuGuideCategoryRegistry.SfuSubCategory.FISHING_FOOD
        );

        // 1. 中間材料：魚鱗、精煉魚油、秘境魚餌（平衡配方，需收集魚類與基礎 Slimefun 加工材料）
        SlimefunItemStack scalesItem = new SlimefunItemStack(
                FISH_SCALES_ID, Material.PRISMARINE_SHARD,
                "&b魚鱗", "&7生態魚類加工材料，用於生態釣竿升階與模組製作"
        );
        new SlimefunItem(group, scalesItem, RecipeType.ENHANCED_CRAFTING_TABLE, new ItemStack[]{
                new ItemStack(Material.TROPICAL_FISH), new ItemStack(Material.FLINT), new ItemStack(Material.TROPICAL_FISH),
                new ItemStack(Material.KELP), SlimefunItems.SIFTED_ORE, new ItemStack(Material.KELP),
                new ItemStack(Material.TROPICAL_FISH), new ItemStack(Material.IRON_NUGGET), new ItemStack(Material.TROPICAL_FISH)
        }, new SlimefunItemStack(scalesItem, 2)).register(plugin);

        SlimefunItemStack oilItem = new SlimefunItemStack(
                FISH_OIL_ID, Material.HONEY_BOTTLE,
                "&e精煉魚油", "&7生態魚類精煉油脂，用於進階釣竿升階與鮮魚料理"
        );
        new SlimefunItem(group, oilItem, RecipeType.ENHANCED_CRAFTING_TABLE, new ItemStack[]{
                scalesItem, new ItemStack(Material.BLAZE_POWDER), scalesItem,
                new ItemStack(Material.TROPICAL_FISH), new ItemStack(Material.GLASS_BOTTLE), new ItemStack(Material.TROPICAL_FISH),
                scalesItem, new ItemStack(Material.MAGMA_CREAM), scalesItem
        }).register(plugin);

        SlimefunItemStack rareBaitItem = new SlimefunItemStack(
                BAIT_RARE_ID, Material.GLOW_BERRIES,
                "&d&l秘境魚餌", "&7放於副手釣魚時自動消耗，顯著提高稀有／史詩／傳說機率"
        );
        ItemMeta baitMeta = rareBaitItem.getItemMeta();
        if (baitMeta != null) {
            baitMeta.getPersistentDataContainer().set(
                    new NamespacedKey(plugin, "sfu_fishing_bait_boost"),
                    PersistentDataType.DOUBLE,
                    0.85
            );
            rareBaitItem.setItemMeta(baitMeta);
        }
        new com.kubryan.sfutilitybridge.slimefun.NotPlaceableSlimefunItem(group, rareBaitItem, RecipeType.ENHANCED_CRAFTING_TABLE, new ItemStack[]{
                scalesItem, new ItemStack(Material.GLOW_INK_SAC), scalesItem,
                oilItem, new ItemStack(Material.GLOW_BERRIES), oilItem,
                SlimefunItems.MAGIC_LUMP_2, new ItemStack(Material.TROPICAL_FISH), SlimefunItems.MAGIC_LUMP_2
        }, new SlimefunItemStack(rareBaitItem, 4)).register(plugin);

        // 2. 釣魚工作台（右鍵開啟升階與模組裝卸 GUI）
        SlimefunItemStack workbenchItem = new SlimefunItemStack(
                WORKBENCH_ID, Material.CARTOGRAPHY_TABLE,
                "&3&lSFU 釣魚工作台",
                "&7專用於生態釣竿升階（T1→T5，保留附魔與模組）",
                "&7以及安裝／拆卸功能型釣竿模組（槽位 1→1→2→2→3）",
                "",
                "&e▸ 手持生態釣竿右鍵本方塊開啟面板"
        );
        new SimpleSlimefunItem<BlockUseHandler>(group, workbenchItem, RecipeType.ENHANCED_CRAFTING_TABLE, new ItemStack[]{
                new ItemStack(Material.PRISMARINE_BRICKS), new ItemStack(Material.SEA_LANTERN), new ItemStack(Material.PRISMARINE_BRICKS),
                scalesItem, new ItemStack(Material.CARTOGRAPHY_TABLE), oilItem,
                SlimefunItems.HARDENED_METAL_INGOT, SlimefunItems.REINFORCED_ALLOY_INGOT, SlimefunItems.HARDENED_METAL_INGOT
        }) {
            @Override
            public @NotNull BlockUseHandler getItemHandler() {
                return event -> onWorkbenchUse(event);
            }
        }.register(plugin);

        // 3. T1 生態釣竿（T2～T5 於釣魚工作台原竿升階保留附魔與模組）
        SlimefunItemStack rodT1 = new SlimefunItemStack(
                "SFU_FISHING_ROD_T1", Material.FISHING_ROD,
                "&a&lT1 生態釣竿",
                "&7收集魚觸發率：&f40% &8| &7模組槽：&f1 格",
                "&7可解鎖史詩與傳說級收集魚",
                "&e▸ 手持右鍵「SFU 釣魚工作台」可升階至 T5"
        );
        FishingRodModule.writeRodData(plugin, rodT1, 1, List.of());
        ItemMeta rodT1Meta = rodT1.getItemMeta();
        if (rodT1Meta != null) {
            rodT1Meta.setItemModel(new NamespacedKey("sfutilitybridge", "rod/tier1"));
            rodT1.setItemMeta(rodT1Meta);
        }
        new SlimefunItem(group, rodT1, RecipeType.ENHANCED_CRAFTING_TABLE, new ItemStack[]{
                null, scalesItem, SlimefunItems.DAMASCUS_STEEL_INGOT,
                oilItem, SlimefunItems.DAMASCUS_STEEL_INGOT, SlimefunItems.REINFORCED_CLOTH,
                SlimefunItems.REINFORCED_ALLOY_INGOT, new ItemStack(Material.NAUTILUS_SHELL), SlimefunItems.REINFORCED_CLOTH
        }).register(plugin);

        // 4. 12 種功能型釣竿模組（各自具備專屬主題核心材料）
        for (FishingRodModule mod : FishingRodModule.values()) {
            SlimefunItemStack modStack = new SlimefunItemStack(
                    mod.slimefunId(),
                    mod.isCoreModule() ? Material.PRISMARINE_CRYSTALS : Material.AMETHYST_SHARD,
                    "&b&l" + mod.getDisplayName(),
                    "&7" + mod.getDescription(),
                    "&8▸ 於 SFU 釣魚工作台安裝至生態釣竿"
            );
            ItemStack coreMat = resolveModuleCoreMaterial(mod);
            new SlimefunItem(group, modStack, RecipeType.ENHANCED_CRAFTING_TABLE, new ItemStack[]{
                    scalesItem, SlimefunItems.REINFORCED_ALLOY_INGOT, scalesItem,
                    oilItem, coreMat, oilItem,
                    SlimefunItems.MAGIC_LUMP_3, SlimefunItems.ENDER_LUMP_2, SlimefunItems.MAGIC_LUMP_3
            }).register(plugin);
        }

        // 5. 8 道生態魚料理（與 FoodTooltipManager 自動相容，皆為 6～9 格完整料理配方，歸入「生態漁獲料理」子分類）
        registerDish(foodGroup, "SFU_DISH_SASHIMI", Material.COOKED_SALMON, "&f鮮切生魚片", 8, 8.0f,
                new ItemStack[]{
                        new ItemStack(Material.TROPICAL_FISH), new ItemStack(Material.KELP), new ItemStack(Material.TROPICAL_FISH),
                        new ItemStack(Material.DRIED_KELP), new ItemStack(Material.BOWL), new ItemStack(Material.DRIED_KELP),
                        null, new ItemStack(Material.ICE), null
                },
                null, false);
        registerDish(foodGroup, "SFU_DISH_HERB_STEAK", Material.COOKED_COD, "&a香草烤魚排", 10, 10.0f,
                new ItemStack[]{
                        new ItemStack(Material.TROPICAL_FISH), new ItemStack(Material.SWEET_BERRIES), new ItemStack(Material.TROPICAL_FISH),
                        new ItemStack(Material.BAKED_POTATO), oilItem, new ItemStack(Material.BAKED_POTATO),
                        new ItemStack(Material.WHEAT), new ItemStack(Material.BLAZE_POWDER), new ItemStack(Material.WHEAT)
                },
                List.of(new PotionEffect(PotionEffectType.REGENERATION, 100, 0)), false);
        registerDish(foodGroup, "SFU_DISH_TROPICAL_SALSA", Material.MUSHROOM_STEW, "&e熱帶鮮果魚莎莎", 7, 6.0f,
                new ItemStack[]{
                        new ItemStack(Material.APPLE), new ItemStack(Material.TROPICAL_FISH), new ItemStack(Material.MELON_SLICE),
                        new ItemStack(Material.SWEET_BERRIES), new ItemStack(Material.BOWL), new ItemStack(Material.GLOW_BERRIES),
                        new ItemStack(Material.SUGAR), oilItem, new ItemStack(Material.SUGAR)
                },
                List.of(new PotionEffect(PotionEffectType.HASTE, 3600, 0)), false);
        registerDish(foodGroup, "SFU_DISH_CAVE_SOUP", Material.BEETROOT_SOUP, "&b洞穴螢光魚湯", 8, 7.0f,
                new ItemStack[]{
                        new ItemStack(Material.GLOW_BERRIES), new ItemStack(Material.TROPICAL_FISH), new ItemStack(Material.GLOW_BERRIES),
                        new ItemStack(Material.BROWN_MUSHROOM), new ItemStack(Material.BOWL), new ItemStack(Material.RED_MUSHROOM),
                        new ItemStack(Material.GLOW_INK_SAC), oilItem, new ItemStack(Material.AMETHYST_SHARD)
                },
                List.of(new PotionEffect(PotionEffectType.NIGHT_VISION, 6000, 0)), false);
        registerDish(foodGroup, "SFU_DISH_DEEPSEA_PANCAKE", Material.PUMPKIN_PIE, "&9深海魚油煎餅", 9, 9.0f,
                new ItemStack[]{
                        new ItemStack(Material.WHEAT), new ItemStack(Material.TROPICAL_FISH), new ItemStack(Material.WHEAT),
                        oilItem, new ItemStack(Material.EGG), oilItem,
                        new ItemStack(Material.PRISMARINE_CRYSTALS), new ItemStack(Material.SUGAR), new ItemStack(Material.PRISMARINE_CRYSTALS)
                },
                List.of(new PotionEffect(PotionEffectType.WATER_BREATHING, 3600, 0),
                        new PotionEffect(PotionEffectType.DOLPHINS_GRACE, 3600, 0)), false);
        registerDish(foodGroup, "SFU_DISH_ARCTIC_ROLL", Material.COOKED_SALMON, "&f極地鮭魚卷", 8, 7.5f,
                new ItemStack[]{
                        new ItemStack(Material.DRIED_KELP), new ItemStack(Material.TROPICAL_FISH), new ItemStack(Material.DRIED_KELP),
                        new ItemStack(Material.PACKED_ICE), new ItemStack(Material.SALMON), new ItemStack(Material.PACKED_ICE),
                        new ItemStack(Material.FEATHER), oilItem, new ItemStack(Material.FEATHER)
                },
                List.of(new PotionEffect(PotionEffectType.SLOW_FALLING, 3600, 0)), false);
        registerDish(foodGroup, "SFU_DISH_SWAMP_STEW", Material.RABBIT_STEW, "&2沼澤解毒魚鍋", 12, 12.0f,
                new ItemStack[]{
                        new ItemStack(Material.NETHER_WART), new ItemStack(Material.TROPICAL_FISH), new ItemStack(Material.NETHER_WART),
                        new ItemStack(Material.MILK_BUCKET), new ItemStack(Material.BOWL), new ItemStack(Material.HONEY_BOTTLE),
                        new ItemStack(Material.SLIME_BALL), oilItem, new ItemStack(Material.BROWN_MUSHROOM)
                },
                null, true);
        registerDish(foodGroup, "SFU_DISH_ANGLER_BROTH", Material.SUSPICIOUS_STEW, "&6漁夫特調鮮湯", 10, 10.0f,
                new ItemStack[]{
                        new ItemStack(Material.TROPICAL_FISH), new ItemStack(Material.GOLDEN_CARROT), new ItemStack(Material.TROPICAL_FISH),
                        oilItem, new ItemStack(Material.BOWL), oilItem,
                        scalesItem, new ItemStack(Material.EMERALD), scalesItem
                },
                List.of(new PotionEffect(PotionEffectType.LUCK, 6000, 0)), false);
    }

    private static ItemStack resolveModuleCoreMaterial(FishingRodModule mod) {
        return switch (mod) {
            case NIGHT -> new ItemStack(Material.PHANTOM_MEMBRANE);
            case DEEP_WATER -> new ItemStack(Material.HEART_OF_THE_SEA);
            case RAIN -> new ItemStack(Material.LIGHTNING_ROD);
            case BIOME -> new ItemStack(Material.COMPASS);
            case DOUBLE_CATCH -> new ItemStack(Material.ECHO_SHARD);
            case CODEX -> new ItemStack(Material.WRITABLE_BOOK);
            case GIANT -> new ItemStack(Material.GHAST_TEAR);
            case SENSE_REEL -> new ItemStack(Material.SCULK_SENSOR);
            case TREASURE -> new ItemStack(Material.EMERALD_BLOCK);
            case BAIT_SAVER -> new ItemStack(Material.SLIME_BLOCK);
            case EXP_BOOST -> new ItemStack(Material.EXPERIENCE_BOTTLE);
            case PURIFY -> new ItemStack(Material.SPONGE);
        };
    }

    private void registerDish(
            ItemGroup group,
            String id,
            Material mat,
            String name,
            int nutrition,
            float saturation,
            ItemStack[] recipe,
            List<PotionEffect> effects,
            boolean clearDebuffs
    ) {
        List<String> lore = new ArrayList<>();
        lore.add("&7生態鮮魚料理 &8｜ &a飽食 +" + nutrition + " &7／ &e飽和 +" + String.format(java.util.Locale.ROOT, "%.1f", saturation));
        if (clearDebuffs) {
            lore.add("&b✦ 食用效果：&f解除中毒與飢餓並補滿飽食度");
        }
        if (effects != null) {
            for (PotionEffect eff : effects) {
                lore.add("&b✦ 食用效果：&f" + formatDishEffect(eff));
            }
        }
        SlimefunItemStack item = new SlimefunItemStack(id, mat, name, lore.toArray(new String[0]));
        new EcologyFishDish(group, item, RecipeType.ENHANCED_CRAFTING_TABLE, recipe, nutrition, saturation, effects, clearDebuffs)
                .register(plugin);
    }

    private static String formatDishEffect(PotionEffect eff) {
        int sec = Math.max(1, eff.getDuration() / 20);
        String time = (sec >= 60 && sec % 60 == 0) ? ((sec / 60) + " 分鐘") : (sec + " 秒");
        String label = switch (eff.getType().getKey().getKey()) {
            case "regeneration" -> "生命回復";
            case "haste" -> "挖掘加速";
            case "night_vision" -> "夜視";
            case "water_breathing" -> "水下呼吸";
            case "dolphins_grace" -> "海豚的恩惠";
            case "slow_falling" -> "緩降";
            case "luck" -> "幸運";
            default -> eff.getType().getKey().getKey();
        };
        int lv = eff.getAmplifier() + 1;
        return label + (lv > 1 ? (" " + lv) : "") + "（" + time + "）";
    }

    private void onWorkbenchUse(PlayerRightClickEvent event) {
        Player player = event.getPlayer();
        if (player.isSneaking()) {
            return;
        }
        event.cancel();
        Optional<Block> opt = event.getClickedBlock();
        if (opt.isPresent()) {
            ClaimManager cm = plugin.getClaimManager();
            if (cm != null && cm.settings().isEnabled()) {
                Claim claim = cm.getClaimAt(opt.get().getLocation());
                if (claim != null && !cm.flagResolver().isAllowed(player, claim, LandFlag.USE)) {
                    player.sendMessage(BaseMenu.colorizeItemText("&c[領地] 你沒有權限使用此領地內的釣魚工作台。"));
                    return;
                }
            }
        }
        new FishingWorkbenchGui(plugin, player).open();
    }

    public static void refreshRodLoreAndName(
            SFUtilityBridge plugin,
            ItemStack rod,
            int tier,
            List<FishingRodModule> modules
    ) {
        ItemMeta meta = rod.getItemMeta();
        if (meta == null) return;
        String color = switch (Math.clamp(tier, 1, 5)) {
            case 1 -> "&a";
            case 2 -> "&b";
            case 3 -> "&9";
            case 4 -> "&5";
            default -> "&6";
        };
        meta.displayName(BaseMenu.colorizeItemText(color + "&lT" + tier + " 生態釣竿"));
        meta.setItemModel(new NamespacedKey("sfutilitybridge", "rod/tier" + Math.clamp(tier, 1, 5)));
        int maxSlots = FishingRodModule.slotsForRodTier(tier);
        List<Component> lore = new ArrayList<>();
        lore.add(BaseMenu.colorizeItemText("&7階級：&fT" + tier + " &8| &7模組槽：&f" + modules.size() + "/" + maxSlots));
        if (modules.isEmpty()) {
            lore.add(BaseMenu.colorizeItemText("&8• 尚未安裝任何模組"));
        } else {
            for (FishingRodModule m : modules) {
                lore.add(BaseMenu.colorizeItemText("&b• " + m.getDisplayName()));
            }
        }
        lore.add(BaseMenu.colorizeItemText("&e▸ 右鍵「SFU 釣魚工作台」可升階或管理模組"));
        meta.lore(lore);
        rod.setItemMeta(meta);
    }

    /**
     * 自訂魚料理 SlimefunItem：暴露 {@code getFoodValue()} 與 {@code getSaturation()} 供 {@code FoodTooltipManager} 自動偵測。
     */
    public static final class EcologyFishDish extends SimpleSlimefunItem<ItemConsumptionHandler> {
        private final int foodValue;
        private final float saturation;
        private final List<PotionEffect> effects;
        private final boolean clearDebuffs;

        EcologyFishDish(
                ItemGroup group,
                SlimefunItemStack item,
                RecipeType recipeType,
                ItemStack[] recipe,
                int foodValue,
                float saturation,
                List<PotionEffect> effects,
                boolean clearDebuffs
        ) {
            super(group, item, recipeType, recipe);
            this.foodValue = foodValue;
            this.saturation = saturation;
            this.effects = effects != null ? effects : List.of();
            this.clearDebuffs = clearDebuffs;
        }

        public int getFoodValue() {
            return foodValue;
        }

        public float getSaturation() {
            return saturation;
        }

        @Override
        public @NotNull ItemConsumptionHandler getItemHandler() {
            return (event, player, item) -> {
                int beforeFood = player.getFoodLevel();
                float beforeSat = player.getSaturation();
                // 1 tick 後依本料理自訂的 foodValue 與 saturation 補齊至正確數值（不受底材原版飽食度拖累）
                org.bukkit.Bukkit.getScheduler().runTask(
                        org.bukkit.plugin.java.JavaPlugin.getPlugin(SFUtilityBridge.class),
                        () -> {
                            if (!player.isOnline() || player.isDead()) return;
                            int targetFood = clearDebuffs ? 20 : Math.min(20, beforeFood + foodValue);
                            if (player.getFoodLevel() < targetFood) {
                                player.setFoodLevel(targetFood);
                            }
                            float targetSat = Math.min(player.getFoodLevel(), beforeSat + saturation);
                            if (player.getSaturation() < targetSat) {
                                player.setSaturation(targetSat);
                            }
                        }
                );
                if (clearDebuffs) {
                    player.removePotionEffect(PotionEffectType.POISON);
                    player.removePotionEffect(PotionEffectType.HUNGER);
                    player.setFoodLevel(20);
                }
                for (PotionEffect effect : effects) {
                    player.addPotionEffect(effect);
                }
            };
        }
    }
}
