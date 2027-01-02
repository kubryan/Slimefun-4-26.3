package com.kubryan.sfutilitybridge.furniture;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.furniture.FurnitureDefinition.RecipeIngredient;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import com.kubryan.sfutilitybridge.gui.MainMenu;
import com.kubryan.sfutilitybridge.service.ServiceResult;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 雙用途 Java GUI（54 格）：
 * <ul>
 *     <li>{@code craftMode = true}（點擊木工傢俱工作台開啟）：五大主題分類頁籤＋單擊直接製作傢俱。</li>
 *     <li>{@code craftMode = false}（{@code /furniture} 或主選單開啟）：遠端瀏覽傢俱圖鑑與配方，並可一鍵切換「佈置模式」。</li>
 * </ul>
 */
public final class FurnitureWorkbenchMenu extends BaseMenu {

    private final FurnitureManager manager;
    private FurnitureCategory activeCategory;
    private final boolean craftMode;
    private final Map<Integer, FurnitureDefinition> slotToDef = new HashMap<>();

    public FurnitureWorkbenchMenu(
            SFUtilityBridge plugin,
            FurnitureManager manager,
            Player viewer,
            FurnitureCategory activeCategory,
            boolean craftMode
    ) {
        super(
                plugin,
                viewer,
                null,
                craftMode ? "&8&lSFU 終端 &7| &6&l木工傢俱工作台" : "&8&lSFU 終端 &7| &6&l傢俱裝潢圖鑑",
                54
        );
        this.manager = manager;
        this.activeCategory = activeCategory != null ? activeCategory : FurnitureCategory.LIVING_ROOM;
        this.craftMode = craftMode;
    }

    @Override
    protected void setupItems() {
        slotToDef.clear();
        fillBorder(Material.GRAY_STAINED_GLASS_PANE);

        // 頂排分類頁籤（Slot 1..5）
        FurnitureCategory[] cats = FurnitureCategory.values();
        for (int i = 0; i < cats.length && i < 5; i++) {
            FurnitureCategory cat = cats[i];
            int slot = 1 + i;
            boolean selected = cat == activeCategory;
            Material icon = categoryTabMaterial(cat);
            String tabModelPath = categoryTabModelPath(cat);
            int count = manager.getRegistry().catalogByCategory(cat).size();
            List<String> lore = new ArrayList<>();
            lore.add("&7" + cat.description());
            lore.add("&7收錄件數：&f" + count + " &7款");
            lore.add("");
            lore.add(selected ? "&a✔ 目前瀏覽中" : "&e▸ 單擊切換至此分類");
            var tabItem = guiItem(
                    icon,
                    (selected ? "&a&l▶ " : "&f") + cat.plainName() + " &7(" + count + ")",
                    lore
            );
            FurnitureSlimefunRegistry.applyItemModelPath(tabItem, tabModelPath);
            inventory.setItem(slot, tabItem);
            slotActions.put(slot, "cat:" + cat.id());
        }

        // 頂排右側：佈置模式開關（Slot 7）
        boolean layoutOn = manager.isLayoutMode(viewer);
        var layoutItem = guiItem(
                layoutOn ? Material.LIME_DYE : Material.BLAZE_ROD,
                layoutOn ? "&a&l佈置模式：開啟中" : "&e&l佈置模式：已關閉",
                List.of(
                        "&7開啟後點擊任何有權限的傢俱",
                        "&7將直接進入旋轉／微調／換色／收回編輯面板",
                        "&8（手機基岩／Java 皆無需右鍵或潛行）",
                        "",
                        layoutOn ? "&e▸ 單擊關閉佈置模式" : "&a▸ 單擊開啟佈置模式"
                )
        );
        if (!layoutOn) {
            FurnitureSlimefunRegistry.applyItemModelPath(layoutItem, FurnitureBuiltinDefinitions.WRENCH_ICON_MODEL_PATH);
        }
        inventory.setItem(7, layoutItem);
        slotActions.put(7, "toggle-layout");

        // 中央區域（Slot 10..16, 19..25, 28..34, 37..43）：顯示當前分類傢俱
        int[] contentSlots = {
                10, 11, 12, 13, 14, 15, 16,
                19, 20, 21, 22, 23, 24, 25,
                28, 29, 30, 31, 32, 33, 34,
                37, 38, 39, 40, 41, 42, 43
        };
        List<FurnitureDefinition> defs = manager.getRegistry().catalogByCategory(activeCategory);
        boolean creative = viewer.getGameMode() == GameMode.CREATIVE;

        for (int i = 0; i < defs.size() && i < contentSlots.length; i++) {
            FurnitureDefinition def = defs.get(i);
            int slot = contentSlots[i];
            Material icon = FurnitureRenderer.resolveMaterialOrFallback(def.iconMaterial(), Material.OAK_STAIRS);

            List<String> lore = new ArrayList<>();
            lore.add("&7" + def.description());
            lore.add("");
            lore.add("&6所需材料：");
            boolean allEnough = true;
            for (RecipeIngredient ing : def.recipeIngredients()) {
                int have = creative ? ing.amount() : manager.countIngredient(viewer.getInventory(), ing);
                boolean ok = creative || have >= ing.amount();
                if (!ok) {
                    allEnough = false;
                }
                lore.add((ok ? "&a✔ " : "&c✖ ") + "&f" + ing.displayLabel()
                        + " &7×" + ing.amount() + (creative ? " &8(創造)" : " &8(背包 " + have + ")"));
            }
            lore.add("");
            List<String> tags = new ArrayList<>();
            if (def.supportsWood()) tags.add("11種木種");
            if (def.supportsDye()) tags.add("16色換色");
            if (def.isSeat()) tags.add("可坐" + def.seatOffsets().size() + "人");
            if (def.lightLevel() > 0) tags.add("光源" + def.lightLevel());
            if (def.hasDisplaySlots()) tags.add(def.flowerPot() ? "可插花" : "展示" + def.displaySlots().size() + "格");
            if (def.musicPlayer()) tags.add("音樂聯動");
            if (def.clock()) tags.add("報時");
            if (!tags.isEmpty()) {
                lore.add("&b特性：&7" + String.join(" · ", tags));
            }
            if (craftMode) {
                lore.add(allEnough ? "&a▸ 單擊立即製作" : "&c▸ 材料不足（仍可點擊確認缺少項目）");
            } else {
                lore.add("&e▸ 請於「木工傢俱工作台」製作此傢俱");
            }

            var displayItem = guiItem(icon, "&6&l" + def.displayName(), lore);
            if (def.hasCustomItemModel()) {
                org.bukkit.NamespacedKey mk = org.bukkit.NamespacedKey.fromString(def.itemModelOverride());
                org.bukkit.inventory.meta.ItemMeta meta = displayItem.getItemMeta();
                if (mk != null && meta != null) {
                    meta.setItemModel(mk);
                    displayItem.setItemMeta(meta);
                }
            } else {
                FurnitureSlimefunRegistry.applyItemModelPath(displayItem, FurnitureBuiltinDefinitions.defaultIconModelPath(def.id()));
            }
            inventory.setItem(slot, displayItem);
            slotToDef.put(slot, def);
            slotActions.put(slot, "def:" + def.id());
        }

        // 底排：返回主選單（Slot 45）與關閉（Slot 49）
        if (!craftMode) {
            inventory.setItem(45, guiItem(Material.ARROW, "&e返回主選單", List.of("&7回到 SFUtilityBridge 主選單")));
            slotActions.put(45, "back-main");
        }
        inventory.setItem(49, guiItem(Material.BARRIER, "&c關閉介面", List.of("&7點擊關閉")));
        slotActions.put(49, "close");
    }

    @Override
    public void handleClick(InventoryClickEvent event) {
        event.setCancelled(true);
        ClickType ct = event.getClick();
        if (ct == ClickType.DROP || ct == ClickType.CONTROL_DROP || ct == ClickType.NUMBER_KEY
                || ct == ClickType.SWAP_OFFHAND || ct == ClickType.DOUBLE_CLICK) {
            return;
        }
        int slot = event.getRawSlot();
        String action = slotActions.get(slot);
        if (action == null) {
            return;
        }
        if ("close".equals(action)) {
            viewer.closeInventory();
            return;
        }
        if ("back-main".equals(action)) {
            playClickSound(viewer);
            new MainMenu(plugin, viewer, MainMenu.Category.LIFESTYLE).open();
            return;
        }
        if ("toggle-layout".equals(action)) {
            manager.toggleLayoutMode(viewer);
            open();
            return;
        }
        if (action.startsWith("cat:")) {
            String catId = action.substring(4);
            this.activeCategory = FurnitureCategory.parseOrDefault(catId, activeCategory);
            playClickSound(viewer);
            open();
            return;
        }
        if (action.startsWith("def:")) {
            FurnitureDefinition def = slotToDef.get(slot);
            if (def == null) {
                return;
            }
            if (!craftMode) {
                playClickSound(viewer);
                viewer.sendMessage(colorizeItemText(
                        "&6[傢俱圖鑑] &f「" + def.displayName() + "」請於已放置的 &e木工傢俱工作台 &f製作（指南分類：傢俱裝潢工坊）。"
                ));
                return;
            }
            ServiceResult res = manager.craftFromWorkbench(viewer, def);
            FurnitureManager.sendResult(viewer, res);
            if (res.status() != ServiceResult.Status.SUCCESS) {
                playErrorSound(viewer);
            }
            open();
        }
    }

    private void fillBorder(Material pane) {
        var filler = guiItem(pane, " ", List.of());
        for (int i = 0; i < 54; i++) {
            int row = i / 9;
            int col = i % 9;
            if (row == 0 || row == 5 || col == 0 || col == 8) {
                inventory.setItem(i, filler);
            }
        }
    }

    private static Material categoryTabMaterial(FurnitureCategory cat) {
        return switch (cat) {
            case LIVING_ROOM -> Material.RED_WOOL;
            case DINING -> Material.DARK_OAK_PLANKS;
            case STUDY_LEISURE -> Material.LECTERN;
            case LIGHTING -> Material.LANTERN;
            case GARDEN -> Material.FLOWER_POT;
        };
    }

    private static String categoryTabModelPath(FurnitureCategory cat) {
        return switch (cat) {
            case LIVING_ROOM -> "furniture/sofa";
            case DINING -> "furniture/dining_table";
            case STUDY_LEISURE -> "furniture/study_desk";
            case LIGHTING -> "furniture/table_lamp";
            case GARDEN -> "furniture/large_planter";
        };
    }

    static org.bukkit.inventory.ItemStack guiItem(Material material, String name, List<String> loreLines) {
        org.bukkit.inventory.ItemStack item = new org.bukkit.inventory.ItemStack(material != null ? material : Material.PAPER);
        org.bukkit.inventory.meta.ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.displayName(BaseMenu.colorizeItemText(name));
            if (loreLines != null && !loreLines.isEmpty()) {
                List<net.kyori.adventure.text.Component> comps = new ArrayList<>(loreLines.size());
                for (String line : loreLines) {
                    comps.add(BaseMenu.colorizeItemText(line));
                }
                meta.lore(comps);
            }
            meta.addItemFlags(org.bukkit.inventory.ItemFlag.HIDE_ATTRIBUTES, org.bukkit.inventory.ItemFlag.HIDE_ENCHANTS);
            item.setItemMeta(meta);
        }
        return item;
    }
}
