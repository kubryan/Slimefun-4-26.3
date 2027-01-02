package com.kubryan.sfutilitybridge.furniture;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.furniture.FurnitureDefinition.RecipeIngredient;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import com.kubryan.sfutilitybridge.slimefun.NotPlaceableSlimefunItem;
import com.kubryan.sfutilitybridge.slimefun.SfuGuideCategoryRegistry;
import com.kubryan.sfutilitybridge.slimefun.SfuGuideCategoryRegistry.SfuSubCategory;
import io.github.thebusybiscuit.slimefun4.api.items.ItemGroup;
import io.github.thebusybiscuit.slimefun4.api.items.SlimefunItem;
import io.github.thebusybiscuit.slimefun4.api.items.SlimefunItemStack;
import io.github.thebusybiscuit.slimefun4.api.recipes.RecipeType;
import io.github.thebusybiscuit.slimefun4.implementation.SlimefunItems;
import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.logging.Level;

/**
 * 傢俱系統 Slimefun 物品註冊器與 PDC 外觀變體讀寫器：
 * <ul>
 *     <li>木工傢俱工作台與傢俱調整扳手於 {@code ENHANCED_CRAFTING_TABLE} 製作。</li>
 *     <li>全套 22 件內建傢俱（與 YAML 自訂傢俱）註冊為 {@link NotPlaceableSlimefunItem}，
 *     歸屬 {@link SfuSubCategory#FURNITURE}，配方類型為專屬「木工傢俱工作台」。</li>
 *     <li>收回傢俱時將自訂木種與配色寫入物品 PDC 與 Lore，下次放置自動延續外觀，同外觀物品可正常堆疊。</li>
 * </ul>
 */
public final class FurnitureSlimefunRegistry {

    private final SFUtilityBridge plugin;
    private final FurnitureRegistry registry;
    private final NamespacedKey woodPdcKey;
    private final NamespacedKey dyePdcKey;
    private RecipeType workbenchRecipeType;
    private boolean registered = false;

    public FurnitureSlimefunRegistry(SFUtilityBridge plugin, FurnitureRegistry registry) {
        this.plugin = plugin;
        this.registry = registry;
        this.woodPdcKey = new NamespacedKey(plugin, "furniture_wood");
        this.dyePdcKey = new NamespacedKey(plugin, "furniture_dye");
    }

    public void registerAll() {
        if (registered) {
            return;
        }
        try {
            ItemGroup group = SfuGuideCategoryRegistry.getSubGroup(plugin, SfuSubCategory.FURNITURE);

            // 1. 註冊「木工傢俱工作台」
            SlimefunItemStack workbenchItem = buildBaseSlimefunStack(
                    FurnitureBuiltinDefinitions.WORKBENCH_SF_ID,
                    Material.CRAFTING_TABLE,
                    "&6&l木工傢俱工作台",
                    List.of(
                            "&7放置後點擊開啟雙端分類傢俱製作介面",
                            "&7支援原版與 Slimefun 材料一鍵打造 22+ 款精選傢俱",
                            "&8• 也可輸入 &f/furniture &8隨時遠端瀏覽圖鑑"
                    )
            );
            applyItemModelPath(workbenchItem, FurnitureBuiltinDefinitions.WORKBENCH_ICON_MODEL_PATH);
            ItemStack[] workbenchRecipe = new ItemStack[]{
                    new ItemStack(Material.OAK_PLANKS), new ItemStack(Material.IRON_AXE), new ItemStack(Material.OAK_PLANKS),
                    new ItemStack(Material.CRAFTING_TABLE), SlimefunItems.STEEL_INGOT, new ItemStack(Material.CRAFTING_TABLE),
                    new ItemStack(Material.OAK_LOG), new ItemStack(Material.OAK_PLANKS), new ItemStack(Material.OAK_LOG)
            };
            registerIfAbsent(new NotPlaceableSlimefunItem(
                    group, workbenchItem, RecipeType.ENHANCED_CRAFTING_TABLE, workbenchRecipe
            ));

            // 2. 註冊「傢俱調整扳手」
            SlimefunItemStack wrenchItem = buildBaseSlimefunStack(
                    FurnitureBuiltinDefinitions.WRENCH_SF_ID,
                    Material.BLAZE_ROD,
                    "&e&l傢俱調整扳手",
                    List.of(
                            "&7手持點擊任意已放置傢俱直開編輯面板",
                            "&7支援旋轉 ±15°/±90°、三軸微調、換木種／換色與收回",
                            "&8• 點擊空氣可快速切換「佈置模式」"
                    )
            );
            applyItemModelPath(wrenchItem, FurnitureBuiltinDefinitions.WRENCH_ICON_MODEL_PATH);
            ItemStack[] wrenchRecipe = new ItemStack[]{
                    null, new ItemStack(Material.GOLD_INGOT), new ItemStack(Material.IRON_INGOT),
                    null, new ItemStack(Material.STICK), new ItemStack(Material.GOLD_INGOT),
                    new ItemStack(Material.STICK), null, null
            };
            registerIfAbsent(new NotPlaceableSlimefunItem(
                    group, wrenchItem, RecipeType.ENHANCED_CRAFTING_TABLE, wrenchRecipe
            ));

            // 3. 建立專屬 RecipeType「木工傢俱工作台」
            this.workbenchRecipeType = new RecipeType(
                    new NamespacedKey(plugin, "furniture_workbench_recipe"),
                    workbenchItem,
                    "&6木工傢俱工作台",
                    "&7請在「木工傢俱工作台」內消耗下方材料製作"
            );

            // 4. 註冊全部目錄傢俱（內建 22 件＋YAML 自訂）
            for (FurnitureDefinition def : registry.catalogDefinitions()) {
                registerFurnitureItem(group, def);
            }

            registered = true;
        } catch (Throwable t) {
            plugin.getLogger().log(Level.WARNING, "[Furniture] 註冊 Slimefun 傢俱物品失敗", t);
        }
    }

    private void registerFurnitureItem(ItemGroup group, FurnitureDefinition def) {
        if (SlimefunItem.getById(def.slimefunId()) != null) {
            return;
        }
        Material icon = FurnitureRenderer.resolveMaterialOrFallback(def.iconMaterial(), Material.OAK_STAIRS);
        List<String> lore = buildItemLoreLines(def, null, null);
        SlimefunItemStack sfStack = buildBaseSlimefunStack(def.slimefunId(), icon, "&6" + def.displayName(), lore);
        if (def.hasCustomItemModel()) {
            NamespacedKey mk = NamespacedKey.fromString(def.itemModelOverride());
            ItemMeta meta = sfStack.getItemMeta();
            if (mk != null && meta != null) {
                meta.setItemModel(mk);
                sfStack.setItemMeta(meta);
            }
        } else {
            applyItemModelPath(sfStack, FurnitureBuiltinDefinitions.defaultIconModelPath(def.id()));
        }
        ItemStack[] previewGrid = buildNineSlotPreviewRecipe(def.recipeIngredients());
        registerIfAbsent(new NotPlaceableSlimefunItem(group, sfStack, workbenchRecipeType, previewGrid));
    }

    static void applyItemModelPath(ItemStack stack, @Nullable String modelPath) {
        if (stack == null || modelPath == null || modelPath.isBlank()) {
            return;
        }
        ItemMeta meta = stack.getItemMeta();
        if (meta != null) {
            meta.setItemModel(new NamespacedKey("sfutilitybridge", modelPath));
            stack.setItemMeta(meta);
        }
    }

    private void registerIfAbsent(SlimefunItem item) {
        if (SlimefunItem.getById(item.getId()) == null) {
            item.register(plugin);
        }
    }

    private SlimefunItemStack buildBaseSlimefunStack(String sfId, Material mat, String name, List<String> lore) {
        String[] loreArr = lore.toArray(new String[0]);
        return new SlimefunItemStack(sfId, mat, name, loreArr);
    }

    /** 依木工台材料清單組裝 3×3 指南預覽配方（僅供 Slimefun 指南視覺展示，實際合成依工作台清單扣料）。 */
    private ItemStack[] buildNineSlotPreviewRecipe(List<RecipeIngredient> ingredients) {
        ItemStack[] grid = new ItemStack[9];
        int idx = 0;
        for (RecipeIngredient ing : ingredients) {
            if (idx >= 9) {
                break;
            }
            ItemStack resolved = resolveIngredientPreviewStack(ing);
            if (resolved != null) {
                grid[idx++] = resolved;
            }
        }
        return grid;
    }

    @Nullable
    public static ItemStack resolveIngredientPreviewStack(RecipeIngredient ing) {
        if (ing == null) {
            return null;
        }
        if (ing.slimefunItem()) {
            SlimefunItem sf = SlimefunItem.getById(ing.key());
            if (sf != null) {
                ItemStack clone = sf.getItem().clone();
                clone.setAmount(Math.min(64, Math.max(1, ing.amount())));
                return clone;
            }
            return null;
        }
        Material mat = FurnitureRenderer.resolveMaterialOrFallback(ing.key(), null);
        if (mat == null || mat.isAir()) {
            return null;
        }
        return new ItemStack(mat, Math.min(64, Math.max(1, ing.amount())));
    }

    // ==================== 物品實例建構與 PDC 外觀變體保留 ====================

    /** 建構可發放給玩家的傢俱物品（可附帶保留之自訂木種／配色 PDC）。 */
    @Nullable
    public ItemStack createFurnitureItemStack(
            FurnitureDefinition def,
            @Nullable FurnitureWoodType customWood,
            @Nullable FurnitureDyeColor customDye,
            int amount
    ) {
        if (def == null) {
            return null;
        }
        SlimefunItem sf = SlimefunItem.getById(def.slimefunId());
        if (sf == null) {
            return null;
        }
        ItemStack stack = sf.getItem().clone();
        stack.setAmount(Math.max(1, Math.min(64, amount)));

        boolean hasCustomWood = def.supportsWood() && customWood != null && customWood != def.defaultWood();
        boolean hasCustomDye = def.supportsDye() && customDye != null && customDye != def.defaultDye();
        if (hasCustomWood || hasCustomDye) {
            ItemMeta meta = stack.getItemMeta();
            if (meta != null) {
                PersistentDataContainer pdc = meta.getPersistentDataContainer();
                if (hasCustomWood) {
                    pdc.set(woodPdcKey, PersistentDataType.STRING, customWood.name());
                }
                if (hasCustomDye) {
                    pdc.set(dyePdcKey, PersistentDataType.STRING, customDye.name());
                }
                List<Component> lore = new ArrayList<>();
                for (String line : buildItemLoreLines(def, hasCustomWood ? customWood : null, hasCustomDye ? customDye : null)) {
                    lore.add(BaseMenu.colorizeItemText(line));
                }
                meta.lore(lore);
                stack.setItemMeta(meta);
            }
        }
        return stack;
    }

    @Nullable
    public ItemStack createWrenchItemStack(int amount) {
        SlimefunItem sf = SlimefunItem.getById(FurnitureBuiltinDefinitions.WRENCH_SF_ID);
        if (sf == null) {
            return null;
        }
        ItemStack stack = sf.getItem().clone();
        stack.setAmount(Math.max(1, Math.min(64, amount)));
        return stack;
    }

    public boolean isWrenchItem(@Nullable ItemStack item) {
        if (item == null || item.getType().isAir()) {
            return false;
        }
        SlimefunItem sf = SlimefunItem.getByItem(item);
        return sf != null && FurnitureBuiltinDefinitions.WRENCH_SF_ID.equals(sf.getId());
    }

    @Nullable
    public FurnitureDefinition resolveFurnitureDefinition(@Nullable ItemStack item) {
        if (item == null || item.getType().isAir()) {
            return null;
        }
        SlimefunItem sf = SlimefunItem.getByItem(item);
        if (sf == null) {
            return null;
        }
        return registry.getBySlimefunId(sf.getId());
    }

    public FurnitureWoodType readWoodVariant(@Nullable ItemStack item, FurnitureDefinition def) {
        if (item == null || !item.hasItemMeta()) {
            return def.defaultWood();
        }
        String raw = item.getItemMeta().getPersistentDataContainer().get(woodPdcKey, PersistentDataType.STRING);
        return FurnitureWoodType.parseOrDefault(raw, def.defaultWood());
    }

    public FurnitureDyeColor readDyeVariant(@Nullable ItemStack item, FurnitureDefinition def) {
        if (item == null || !item.hasItemMeta()) {
            return def.defaultDye();
        }
        String raw = item.getItemMeta().getPersistentDataContainer().get(dyePdcKey, PersistentDataType.STRING);
        return FurnitureDyeColor.parseOrDefault(raw, def.defaultDye());
    }

    private List<String> buildItemLoreLines(
            FurnitureDefinition def,
            @Nullable FurnitureWoodType customWood,
            @Nullable FurnitureDyeColor customDye
    ) {
        List<String> lore = new ArrayList<>();
        lore.add("&7分類：&f" + def.category().plainName());
        lore.add("&7" + def.description());
        List<String> tags = new ArrayList<>();
        if (def.isSeat()) {
            tags.add("可坐(" + def.seatOffsets().size() + "人)");
        }
        if (def.isLightToggleable()) {
            tags.add("真實光源(" + def.lightLevel() + ")");
        }
        if (def.fireplace()) {
            tags.add("可點火壁爐");
        }
        if (def.clock()) {
            tags.add("報時落地鐘");
        }
        if (def.musicPlayer()) {
            tags.add("留聲機音樂聯動");
        }
        if (def.flowerPot()) {
            tags.add("可插花盆");
        } else if (def.hasDisplaySlots()) {
            tags.add("展示位(" + def.displaySlots().size() + "格)");
        }
        if (!tags.isEmpty()) {
            lore.add("&e特性：&f" + String.join(" / ", tags));
        }
        if (customWood != null) {
            lore.add("&a已保留木種：&f" + customWood.displayName());
        }
        if (customDye != null) {
            lore.add("&a已保留配色：&f" + customDye.displayName());
        }
        lore.add("&8• 右鍵方塊放置；開啟佈置模式或持扳手點擊編輯");
        return lore;
    }
}
