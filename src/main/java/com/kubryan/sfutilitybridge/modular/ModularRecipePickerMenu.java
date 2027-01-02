package com.kubryan.sfutilitybridge.modular;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import com.kubryan.sfutilitybridge.modular.ModularModels.MachineType;
import com.kubryan.sfutilitybridge.modular.ModularModels.ModularMachineRecord;
import com.kubryan.sfutilitybridge.modular.ModularModels.RecipeMemorySlot;
import com.kubryan.sfutilitybridge.modular.ModularRecipeBridge.IngredientReq;
import com.kubryan.sfutilitybridge.modular.ModularRecipeBridge.ModularRecipe;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 模塊化工業機械分頁配方圖鑑挑選器（僅列出當前核心合法之配方並即時標示研究解鎖狀態）。
 */
public final class ModularRecipePickerMenu extends BaseMenu {

    private static final int PAGE_SIZE = 36;

    private final ModularMachineryManager manager;
    private final ModularMachineRecord record;
    private final int targetSlotIndex;
    private int page;
    private @Nullable String categoryFilter;
    private final Map<Integer, ModularRecipe> slotRecipes = new HashMap<>();
    private final Map<Integer, String> slotActions = new HashMap<>();
    private List<String> availableCategories = List.of();

    public ModularRecipePickerMenu(
            SFUtilityBridge plugin,
            ModularMachineryManager manager,
            Player viewer,
            ModularMachineRecord record,
            int targetSlotIndex,
            int page,
            @Nullable String categoryFilter
    ) {
        super(
                plugin,
                viewer,
                "gui.modular-recipe-picker",
                "&8&lSFU 終端 &7| &e&l自動化配方 &7· &f&l#" + (targetSlotIndex + 1),
                54
        );
        this.manager = manager;
        this.record = record;
        this.targetSlotIndex = targetSlotIndex;
        this.page = Math.max(0, page);
        this.categoryFilter = categoryFilter;
    }

    public ModularMachineRecord getRecord() { return record; }

    private void refresh() {
        inventory.clear();
        setupItems();
    }

    @Override
    protected void setupItems() {
        slotRecipes.clear();
        slotActions.clear();

        List<ModularRecipe> fullPool = switch (record.machineType()) {
            case ASSEMBLY_LINE -> manager.recipeBridge().getRecipesForAssemblyCore(record.detectedCoreKind(), record.detectedAddonCoreId());
            case ALCHEMY_VAT -> manager.recipeBridge().getAlchemyRecipes();
            case BLAST_FURNACE -> manager.recipeBridge().getBlastFurnaceRecipes();
            case ORE_WASHER, HYDROPONIC_GREENHOUSE, SOUL_SIMULATOR -> List.of();
        };

        Set<String> cats = new LinkedHashSet<>();
        for (ModularRecipe r : fullPool) {
            cats.add(r.categoryLabel());
        }
        this.availableCategories = new ArrayList<>(cats);

        List<ModularRecipe> filtered = new ArrayList<>();
        for (ModularRecipe r : fullPool) {
            if (categoryFilter == null || categoryFilter.equals(r.categoryLabel())) {
                filtered.add(r);
            }
        }

        int totalPages = Math.max(1, (int) Math.ceil((double) filtered.size() / PAGE_SIZE));
        if (page >= totalPages) page = totalPages - 1;
        if (page < 0) page = 0;

        boolean enforceResearch = manager.isEnforceResearchFor(record.machineType());

        int start = page * PAGE_SIZE;
        int end = Math.min(filtered.size(), start + PAGE_SIZE);
        for (int i = start; i < end; i++) {
            ModularRecipe r = filtered.get(i);
            int slot = i - start;
            boolean unlocked = manager.recipeBridge().isResearchUnlocked(viewer, r, enforceResearch);
            ItemStack icon = unlocked ? r.outputTemplate().clone() : new ItemStack(Material.BARRIER);
            icon.setAmount(Math.min(64, Math.max(1, r.outputTemplate().getAmount())));
            ItemMeta meta = icon.getItemMeta();
            if (meta != null) {
                meta.displayName(colorizeItemText((unlocked ? "&f" : "&c🔒 ") + r.displayName()));
                List<String> lore = new ArrayList<>();
                lore.add("&7分類：&b" + r.categoryLabel() + " &8(" + r.sourceAddon() + ")");
                lore.add("&7工時：&f" + r.durationSeconds() + "s &8｜ &7基礎電費：&e" + r.energyPerSec() + " J/s");
                if (r.requiredFluid() != ModularModels.FluidType.EMPTY && r.requiredFluidMb() > 0) {
                    lore.add("&7流體：&9" + r.requiredFluid().displayName() + " " + r.requiredFluidMb() + " mB");
                }
                if (r.requiredCatalystMaterials() != null && !r.requiredCatalystMaterials().isEmpty()) {
                    lore.add("&7觸媒槽須備：&e" + r.requiredCatalystMaterials().iterator().next().name());
                }
                lore.add("&7原料：");
                int c = 0;
                for (IngredientReq req : r.ingredients()) {
                    if (c++ >= 5) {
                        lore.add(" &8... 共 " + r.ingredients().size() + " 種原料");
                        break;
                    }
                    lore.add(" &8• &f" + req.displayName() + " &7×" + req.amount());
                }
                if (r.outputs().size() > 1) {
                    lore.add("&7額外產物：");
                    for (int oi = 1; oi < r.outputs().size(); oi++) {
                        ItemStack extra = r.outputs().get(oi);
                        lore.add(" &8• &a" + ModularRecipeBridge.friendlyItemName(extra) + " &7×" + extra.getAmount());
                    }
                }
                lore.add("");
                lore.add(unlocked ? "&a▸ 點擊綁定至記憶槽 #" + (targetSlotIndex + 1) : "&c尚未解鎖 Slimefun 研究，無法自動化");
                meta.lore(lore.stream().map(BaseMenu::colorizeItemText).toList());
                icon.setItemMeta(meta);
            }
            inventory.setItem(slot, icon);
            slotRecipes.put(slot, r);
        }

        // 底部分隔與導覽列
        ItemStack bar = buildPane(Material.GRAY_STAINED_GLASS_PANE, " ");
        for (int s = 36; s < 54; s++) inventory.setItem(s, bar);

        if (filtered.isEmpty()) {
            setBtn(22, "noop", Material.PAPER, "&e目前核心沒有可顯示配方", List.of(
                    "&7請先在自動組裝線中央 3×3×2 腔室蓋出真實黏液工作台",
                    "&7並於主控台點擊「診斷結構」辨識核心！"
            ));
        }

        if (page > 0) {
            setBtn(45, "prev", Material.ARROW, "&e◀ 上一頁", List.of("&7第 " + page + " / " + totalPages + " 頁"));
        }
        setBtn(47, "cycle_cat", Material.HOPPER, "&b&l分類篩選", List.of(
                "&7目前：" + (categoryFilter == null ? "&a全部 (" + fullPool.size() + ")" : "&e" + categoryFilter),
                "&8點擊切換產線分類"
        ));
        setBtn(49, "back", Material.SPECTRAL_ARROW, "&e↩ 返回主控台", List.of("&7第 " + (page + 1) + " / " + totalPages + " 頁（共 " + filtered.size() + " 筆）"));
        if (page + 1 < totalPages) {
            setBtn(51, "next", Material.ARROW, "&e下一頁 ▶", List.of("&7第 " + (page + 2) + " / " + totalPages + " 頁"));
        }
        setBtn(53, "close", Material.BARRIER, "&c關閉", List.of());
    }

    @Override
    public void handleClick(InventoryClickEvent event) {
        if (manager.getMachine(record.blockKey()) == null) {
            viewer.closeInventory();
            return;
        }
        int raw = event.getRawSlot();
        ModularRecipe picked = slotRecipes.get(raw);
        if (picked != null) {
            boolean enforce = manager.isEnforceResearchFor(record.machineType());
            if (!manager.recipeBridge().isResearchUnlocked(viewer, picked, enforce)) {
                playErrorSound(viewer);
                viewer.sendActionBar(colorizeItemText("&c尚未解鎖「" + picked.displayName() + "」的 Slimefun 研究！"));
                return;
            }
            record.setRecipeSlot(targetSlotIndex, new RecipeMemorySlot(picked.recipeId(), picked.displayName(), picked.outputToken(), true));
            manager.saveAllAsync();
            playSuccessSound(viewer);
            new ModularControllerMenu(plugin, manager, viewer, record).open();
            return;
        }

        String action = slotActions.get(raw);
        if (action == null) return;
        switch (action) {
            case "prev" -> { page = Math.max(0, page - 1); playClickSound(viewer); refresh(); }
            case "next" -> { page++; playClickSound(viewer); refresh(); }
            case "cycle_cat" -> {
                if (availableCategories.isEmpty()) return;
                if (categoryFilter == null) {
                    categoryFilter = availableCategories.get(0);
                } else {
                    int idx = availableCategories.indexOf(categoryFilter);
                    categoryFilter = (idx < 0 || idx + 1 >= availableCategories.size()) ? null : availableCategories.get(idx + 1);
                }
                page = 0;
                playClickSound(viewer);
                refresh();
            }
            case "back" -> {
                playClickSound(viewer);
                new ModularControllerMenu(plugin, manager, viewer, record).open();
            }
            case "close" -> viewer.closeInventory();
            default -> { }
        }
    }

    private void setBtn(int slot, String action, Material mat, String name, List<String> lore) {
        ItemStack stack = new ItemStack(mat);
        ItemMeta meta = stack.getItemMeta();
        if (meta != null) {
            meta.displayName(colorizeItemText(name));
            if (lore != null && !lore.isEmpty()) {
                meta.lore(lore.stream().map(BaseMenu::colorizeItemText).toList());
            }
            stack.setItemMeta(meta);
        }
        inventory.setItem(slot, stack);
        slotActions.put(slot, action);
    }

    private static ItemStack buildPane(Material mat, String name) {
        ItemStack pane = new ItemStack(mat);
        ItemMeta meta = pane.getItemMeta();
        if (meta != null) {
            meta.displayName(colorizeItemText(name));
            pane.setItemMeta(meta);
        }
        return pane;
    }
}
