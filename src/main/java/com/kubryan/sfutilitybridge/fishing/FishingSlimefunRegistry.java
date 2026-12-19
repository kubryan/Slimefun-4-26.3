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
        ItemStack icon = new ItemStack(Material.FISHING_ROD);
        ItemMeta iconMeta = icon.getItemMeta();
        if (iconMeta != null) {
            iconMeta.displayName(BaseMenu.colorizeItemText("&3&l生態釣魚與料理"));
            iconMeta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
            icon.setItemMeta(iconMeta);
        }
        ItemGroup group = new ItemGroup(
                new NamespacedKey(plugin, "sfu_ecology_fishing"),
                icon,
                fishingManager.getConfig().getGuideTier()
        );

        // 1. 中間材料：魚鱗、精煉魚油、秘境魚餌
        SlimefunItemStack scalesItem = new SlimefunItemStack(
                FISH_SCALES_ID, Material.PRISMARINE_SHARD,
                "&b魚鱗", "&7生態魚類加工材料，用於生態釣竿升階與模組製作"
        );
        new SlimefunItem(group, scalesItem, RecipeType.ENHANCED_CRAFTING_TABLE, new ItemStack[]{
                new ItemStack(Material.TROPICAL_FISH), new ItemStack(Material.TROPICAL_FISH), null,
                null, null, null, null, null, null
        }, new SlimefunItemStack(scalesItem, 2)).register(plugin);

        SlimefunItemStack oilItem = new SlimefunItemStack(
                FISH_OIL_ID, Material.HONEY_BOTTLE,
                "&e精煉魚油", "&7生態魚類精煉油脂，用於進階釣竿升階與鮮魚料理"
        );
        new SlimefunItem(group, oilItem, RecipeType.ENHANCED_CRAFTING_TABLE, new ItemStack[]{
                scalesItem, new ItemStack(Material.GLASS_BOTTLE), scalesItem,
                null, new ItemStack(Material.COAL), null, null, null, null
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
        new SlimefunItem(group, rareBaitItem, RecipeType.NULL, new ItemStack[9]).register(plugin);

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
                new ItemStack(Material.OAK_PLANKS), new ItemStack(Material.FISHING_ROD), new ItemStack(Material.OAK_PLANKS),
                scalesItem, new ItemStack(Material.CRAFTING_TABLE), scalesItem,
                new ItemStack(Material.BARREL), SlimefunItems.STEEL_INGOT, new ItemStack(Material.BARREL)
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
                null, null, SlimefunItems.STEEL_INGOT,
                null, SlimefunItems.STEEL_INGOT, new ItemStack(Material.STRING),
                SlimefunItems.STEEL_INGOT, scalesItem, new ItemStack(Material.STRING)
        }).register(plugin);

        // 4. 12 種功能型釣竿模組
        for (FishingRodModule mod : FishingRodModule.values()) {
            SlimefunItemStack modStack = new SlimefunItemStack(
                    mod.slimefunId(),
                    mod.isCoreModule() ? Material.PRISMARINE_CRYSTALS : Material.AMETHYST_SHARD,
                    "&b&l" + mod.getDisplayName(),
                    "&7" + mod.getDescription(),
                    "&8▸ 於 SFU 釣魚工作台安裝至生態釣竿"
            );
            new SlimefunItem(group, modStack, RecipeType.ENHANCED_CRAFTING_TABLE, new ItemStack[]{
                    scalesItem, new ItemStack(Material.LAPIS_LAZULI), scalesItem,
                    oilItem, SlimefunItems.MAGIC_LUMP_1, oilItem,
                    scalesItem, new ItemStack(Material.STRING), scalesItem
            }).register(plugin);
        }

        // 5. 8 道生態魚料理（與 FoodTooltipManager 自動相容）
        registerDish(group, "SFU_DISH_SASHIMI", Material.COOKED_SALMON, "&f鮮切生魚片", 8, 8.0f,
                new ItemStack[]{new ItemStack(Material.TROPICAL_FISH), new ItemStack(Material.KELP), null, null, null, null, null, null, null},
                null, false);
        registerDish(group, "SFU_DISH_HERB_STEAK", Material.COOKED_COD, "&a香草烤魚排", 10, 10.0f,
                new ItemStack[]{new ItemStack(Material.TROPICAL_FISH), new ItemStack(Material.BAKED_POTATO), oilItem, null, null, null, null, null, null},
                List.of(new PotionEffect(PotionEffectType.REGENERATION, 100, 0)), false);
        registerDish(group, "SFU_DISH_TROPICAL_SALSA", Material.MUSHROOM_STEW, "&e熱帶鮮果魚莎莎", 7, 6.0f,
                new ItemStack[]{new ItemStack(Material.TROPICAL_FISH), new ItemStack(Material.APPLE), new ItemStack(Material.SWEET_BERRIES), null, null, null, null, null, null},
                List.of(new PotionEffect(PotionEffectType.HASTE, 3600, 0)), false);
        registerDish(group, "SFU_DISH_CAVE_SOUP", Material.BEETROOT_SOUP, "&b洞穴螢光魚湯", 8, 7.0f,
                new ItemStack[]{new ItemStack(Material.TROPICAL_FISH), new ItemStack(Material.BROWN_MUSHROOM), new ItemStack(Material.GLOW_BERRIES), null, null, null, null, null, null},
                List.of(new PotionEffect(PotionEffectType.NIGHT_VISION, 6000, 0)), false);
        registerDish(group, "SFU_DISH_DEEPSEA_PANCAKE", Material.PUMPKIN_PIE, "&9深海魚油煎餅", 9, 9.0f,
                new ItemStack[]{new ItemStack(Material.TROPICAL_FISH), oilItem, new ItemStack(Material.WHEAT), null, null, null, null, null, null},
                List.of(new PotionEffect(PotionEffectType.WATER_BREATHING, 3600, 0),
                        new PotionEffect(PotionEffectType.DOLPHINS_GRACE, 3600, 0)), false);
        registerDish(group, "SFU_DISH_ARCTIC_ROLL", Material.COOKED_SALMON, "&f極地鮭魚卷", 8, 7.5f,
                new ItemStack[]{new ItemStack(Material.TROPICAL_FISH), new ItemStack(Material.DRIED_KELP), new ItemStack(Material.SNOWBALL), null, null, null, null, null, null},
                List.of(new PotionEffect(PotionEffectType.SLOW_FALLING, 3600, 0)), false);
        registerDish(group, "SFU_DISH_SWAMP_STEW", Material.RABBIT_STEW, "&2沼澤解毒魚鍋", 12, 12.0f,
                new ItemStack[]{new ItemStack(Material.TROPICAL_FISH), new ItemStack(Material.NETHER_WART), new ItemStack(Material.BOWL), null, null, null, null, null, null},
                null, true);
        registerDish(group, "SFU_DISH_ANGLER_BROTH", Material.SUSPICIOUS_STEW, "&6漁夫特調鮮湯", 10, 10.0f,
                new ItemStack[]{new ItemStack(Material.TROPICAL_FISH), new ItemStack(Material.TROPICAL_FISH), oilItem, null, null, null, null, null, null},
                List.of(new PotionEffect(PotionEffectType.LUCK, 6000, 0)), false);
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
        SlimefunItemStack item = new SlimefunItemStack(id, mat, name, "&7生態鮮魚料理");
        new EcologyFishDish(group, item, RecipeType.ENHANCED_CRAFTING_TABLE, recipe, nutrition, saturation, effects, clearDebuffs)
                .register(plugin);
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
