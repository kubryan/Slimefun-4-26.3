package com.kubryan.sfutilitybridge.planner;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import com.kubryan.sfutilitybridge.gui.MainMenu;
import io.github.thebusybiscuit.slimefun4.api.items.SlimefunItem;
import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.List;

/**
 * 製作材料規劃器首頁選單（54 格）：
 * - 上排：搜尋物品（名稱／ID）、依 Slimefun 分類瀏覽、搜尋歷史
 * - 中下排：已手動保存的材料規劃清單（最多 16 筆，點擊即依目前背包重新計算，右鍵刪除）
 */
public class PlannerHomeMenu extends BaseMenu {

    private final MaterialPlannerManager planner;

    public PlannerHomeMenu(SFUtilityBridge plugin, Player viewer) {
        super(plugin, viewer, "gui.material-planner-home", "&8&lSFUtilityBridge &7| &6製作材料規劃器", 54);
        this.planner = plugin.getMaterialPlannerManager();
    }

    @Override
    protected void setupItems() {
        if (planner == null || !planner.isFeatureEnabled()) {
            registerButton(null, "disabled", 22, Material.BARRIER, "&c製作材料規劃器目前已停用", List.of());
            fillBackground();
            return;
        }

        List<String> history = planner.getSearchHistory(viewer);
        List<PlannerModels.SavedPlan> savedPlans = planner.getSavedPlans(viewer);
        boolean webEnabled = planner.isWebExportEnabled();

        registerButton(
                null,
                "search",
                webEnabled ? 10 : 11,
                Material.COMPASS,
                "&b&l搜尋 Slimefun 物品",
                List.of(
                        "&7支援以「物品顯示名稱」或「Slimefun ID」搜尋",
                        "&7全部物品皆可查詢（不因研究未解鎖而隱藏）",
                        "",
                        "&e▸ 點擊輸入關鍵字搜尋"
                )
        );

        registerButton(
                null,
                "browse-categories",
                webEnabled ? 12 : 13,
                Material.BOOKSHELF,
                "&a&l依 Slimefun 分類瀏覽",
                List.of(
                        "&7動態讀取伺服器全部 Slimefun 與擴充分類",
                        "&7目前共 &f" + planner.getCategories().size() + " &7個分類",
                        "",
                        "&e▸ 點擊瀏覽全部分類"
                )
        );

        registerButton(
                null,
                "search-history",
                webEnabled ? 14 : 15,
                Material.CLOCK,
                "&e&l搜尋歷史紀錄 &7(" + history.size() + "/" + MaterialPlannerManager.MAX_SEARCH_HISTORY + ")",
                List.of(
                        "&7快速重查近期搜尋過的關鍵字",
                        "&8（搜尋紀錄與手動保存規劃分開存放）",
                        "",
                        "&e▸ 點擊檢視搜尋歷史"
                )
        );

        if (webEnabled) {
            List<PlannerModels.WebCartEntry> cart = planner.getWebCart(viewer);
            ItemStack cartIcon = new ItemStack(Material.CHEST_MINECART);
            ItemMeta cartMeta = cartIcon.getItemMeta();
            if (cartMeta != null) {
                cartMeta.displayName(colorizeItemText(
                        "&b&l🛒 網頁規劃購物車 &7(" + cart.size() + "/" + MaterialPlannerManager.MAX_WEB_CART_ITEMS + ")"
                ));
                List<Component> lore = new ArrayList<>();
                lore.add(colorizeItemText("&7累積多個物品後一鍵跳出網頁圖鑑連結"));
                lore.add(colorizeItemText("&7於瀏覽器自動記錄清單與研究解鎖狀態"));
                if (!cart.isEmpty()) {
                    lore.add(Component.empty());
                    lore.add(colorizeItemText("&f目前購物車內品項："));
                    int shown = 0;
                    for (PlannerModels.WebCartEntry e : cart) {
                        if (shown++ >= 5) {
                            lore.add(colorizeItemText("&8…及其他 " + (cart.size() - 5) + " 項"));
                            break;
                        }
                        SlimefunItem sf = SlimefunItem.getById(e.targetId());
                        String name = sf != null ? MaterialKey.stripColors(sf.getItemName()) : e.targetId();
                        lore.add(colorizeItemText("&7▪ &f" + name + " &e×" + e.targetAmount()));
                    }
                }
                lore.add(Component.empty());
                lore.add(colorizeItemText("&e▸ 點擊檢視購物車、移除或產生網頁連結"));
                cartMeta.lore(lore);
                cartMeta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
                if (!cart.isEmpty()) {
                    cartMeta.setEnchantmentGlintOverride(true);
                }
                cartIcon.setItemMeta(cartMeta);
            }
            inventory.setItem(16, cartIcon);
            slotActions.put(16, "web-cart");
        }

        // 已保存的材料規劃（最多 16 筆，配置於第 3、4 排中間）
        int[] planSlots = {
                28, 29, 30, 31, 32, 33, 34,
                37, 38, 39, 40, 41, 42, 43,
                20, 24
        };

        if (savedPlans.isEmpty()) {
            registerButton(
                    null,
                    "empty-plans",
                    31,
                    Material.PAPER,
                    "&7尚未保存任何材料規劃",
                    List.of(
                            "&7查詢物品後點擊「手動保存規劃」才會加入此清單",
                            "&8（單純查詢與調整數量不會自動保存）"
                    )
            );
        } else {
            String pinnedId = planner.getPinnedPlanId(viewer);
            for (int i = 0; i < Math.min(savedPlans.size(), planSlots.length); i++) {
                PlannerModels.SavedPlan plan = savedPlans.get(i);
                int slot = planSlots[i];
                SlimefunItem sf = SlimefunItem.getById(plan.targetId());
                boolean valid = sf != null && !sf.isDisabled();
                boolean pinned = plan.planId().equals(pinnedId);

                ItemStack icon = valid ? sf.getItem().clone() : new ItemStack(Material.BARRIER);
                icon.setAmount(1);
                ItemMeta meta = icon.getItemMeta();
                if (meta != null) {
                    String title = valid
                            ? (pinned ? "&a&l[追蹤中] " : "&6&l") + MaterialKey.stripColors(sf.getItemName()) + " &ex" + plan.targetAmount()
                            : "&c&l[已失效] &7" + plan.targetId();
                    meta.displayName(colorizeItemText(title));

                    List<Component> lore = new ArrayList<>();
                    lore.add(colorizeItemText("&7物品 ID：&f" + plan.targetId()));
                    lore.add(colorizeItemText("&7計算模式：&b" + plan.mode().label()));
                    lore.add(colorizeItemText("&7目標數量：&e" + plan.targetAmount()));
                    if (valid) {
                        PlannerModels.ResearchStatus rs = planner.resolveResearchStatus(viewer, sf);
                        lore.add(colorizeItemText("&7研究狀態：" + rs.javaBadge()));
                        lore.add(colorizeItemText("&7側邊欄追蹤：" + (pinned ? "&a✔ 釘選追蹤中" : "&7未釘選")));
                        lore.add(Component.empty());
                        lore.add(colorizeItemText("&a▸ 左鍵：&f依目前背包重新計算並開啟"));
                        lore.add(colorizeItemText(pinned
                                ? "&e▸ Shift+左鍵：&7取消側邊欄進度追蹤"
                                : "&b▸ Shift+左鍵：&f釘選至側邊欄即時追蹤"));
                        lore.add(colorizeItemText("&c▸ 右鍵：&7刪除此已保存規劃"));
                    } else {
                        lore.add(colorizeItemText("&c此物品已停用或不存在"));
                        lore.add(Component.empty());
                        lore.add(colorizeItemText("&c▸ 右鍵：&7移除此失效規劃"));
                    }
                    meta.lore(lore);
                    meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
                    if (pinned && valid) {
                        meta.setEnchantmentGlintOverride(true);
                    }
                    icon.setItemMeta(meta);
                }
                inventory.setItem(slot, icon);
                slotActions.put(slot, "plan:" + i);
            }
        }

        registerButton(null, "back-main", 48, Material.ARROW, "&7&l返回主選單", List.of());
        registerButton(null, "close", 50, Material.BARRIER, "&c&l關閉選單", List.of());
        fillBackground();
    }

    @Override
    public void handleClick(InventoryClickEvent event) {
        String action = slotActions.get(event.getSlot());
        if (action == null) {
            return;
        }

        if (action.startsWith("plan:")) {
            int idx;
            try {
                idx = Integer.parseInt(action.substring(5));
            } catch (NumberFormatException ex) {
                return;
            }
            List<PlannerModels.SavedPlan> plans = planner.getSavedPlans(viewer);
            if (idx < 0 || idx >= plans.size()) {
                new PlannerHomeMenu(plugin, viewer).open();
                return;
            }
            PlannerModels.SavedPlan plan = plans.get(idx);
            if (event.isRightClick()) {
                planner.deleteSavedPlan(viewer, plan.planId());
                playClickSound(viewer);
                viewer.sendMessage(colorizeItemText("&e已刪除該已保存的材料規劃。"));
                new PlannerHomeMenu(plugin, viewer).open();
                return;
            }
            SlimefunItem sf = SlimefunItem.getById(plan.targetId());
            if (sf == null || sf.isDisabled()) {
                playErrorSound(viewer);
                viewer.sendMessage(colorizeItemText("&c該規劃目標物品已失效，請按右鍵移除。"));
                return;
            }
            if (event.isShiftClick()) {
                boolean wasPinned = plan.planId().equals(planner.getPinnedPlanId(viewer));
                if (wasPinned) {
                    planner.unpinPlan(viewer);
                    playToggleSound(viewer, false);
                    viewer.sendMessage(colorizeItemText("&e已取消側邊欄材料進度追蹤（規劃仍保留於清單中）。"));
                } else {
                    planner.pinPlan(viewer, plan.planId());
                    playToggleSound(viewer, true);
                    viewer.sendMessage(colorizeItemText("&a已釘選「&f" + MaterialKey.stripColors(sf.getItemName()) + " ×" + plan.targetAmount() + "&a」至側邊欄即時追蹤！"));
                }
                new PlannerHomeMenu(plugin, viewer).open();
                return;
            }
            playClickSound(viewer);
            new PlannerResultMenu(plugin, viewer, sf, plan.targetAmount(), plan.mode(),
                    () -> new PlannerHomeMenu(plugin, viewer).open()).open();
            return;
        }

        switch (action) {
            case "search" -> promptSearch();
            case "browse-categories" -> {
                playClickSound(viewer);
                PlannerBrowseMenu.openCategories(plugin, viewer, 0);
            }
            case "search-history" -> {
                playClickSound(viewer);
                PlannerBrowseMenu.openSearchHistory(plugin, viewer);
            }
            case "web-cart" -> {
                if (!planner.isWebExportEnabled()) {
                    playErrorSound(viewer);
                    return;
                }
                playClickSound(viewer);
                new PlannerWebCartMenu(plugin, viewer).open();
            }
            case "back-main" -> {
                playClickSound(viewer);
                new MainMenu(plugin, viewer).open();
            }
            case "close" -> {
                playClickSound(viewer);
                viewer.closeInventory();
            }
            default -> {
            }
        }
    }

    private void promptSearch() {
        playClickSound(viewer);
        plugin.getChatInputManager().requestInput(
                viewer,
                "messages.planner-search-prompt",
                "&b請輸入要規劃的 Slimefun 物品名稱或 ID（輸入 &ccancel &b取消，%timeout% 秒後逾時）：",
                query -> {
                    String trimmed = query.trim();
                    if (!trimmed.isEmpty()) {
                        planner.recordSearchHistory(viewer, trimmed);
                        PlannerBrowseMenu.openSearchResults(plugin, viewer, trimmed, 0);
                    } else {
                        new PlannerHomeMenu(plugin, viewer).open();
                    }
                },
                () -> new PlannerHomeMenu(plugin, viewer).open()
        );
    }
}
