package com.kubryan.sfutilitybridge.planner;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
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
 * 網頁配方規劃購物車管理選單（54 格）：
 * - 顯示玩家 PDC 內已選取的目標物品（最多 12 項，離線重登不遺失）
 * - 內建「單擊移除模式」切換鈕（Slot 46），純左鍵／觸控即可完成全部操作；預設模式亦保留 Java 右鍵快速移出
 * - 支援單品返回結果頁微調、清空購物車與一鍵完成產生網頁連結
 */
public class PlannerWebCartMenu extends BaseMenu {

    private static final int[] CART_SLOTS = {
            19, 20, 21, 22, 23, 24, 25,
            28, 29, 30, 31, 32
    };

    private final MaterialPlannerManager planner;
    private boolean removeMode;

    public PlannerWebCartMenu(SFUtilityBridge plugin, Player viewer) {
        this(plugin, viewer, false);
    }

    public PlannerWebCartMenu(SFUtilityBridge plugin, Player viewer, boolean removeMode) {
        super(plugin, viewer, "gui.material-planner-web-cart", "&8&lSFU 終端 &7| &b&l網頁規劃購物車", 54);
        this.planner = plugin.getMaterialPlannerManager();
        this.removeMode = removeMode;
    }

    @Override
    protected void setupItems() {
        if (planner == null || !planner.isWebExportEnabled()) {
            registerButton(null, "disabled", 22, Material.BARRIER, "&c網頁規劃購物車目前未啟用",
                    List.of("&7請服主於 survival.yml 設定 material-planner.web-url"));
            registerButton(null, "back-home", 51, Material.ARROW, "&7&l返回規劃器首頁", List.of());
            fillBackground();
            return;
        }

        List<PlannerModels.WebCartEntry> cart = planner.getWebCart(viewer);

        registerButton(
                null,
                "summary",
                4,
                Material.FILLED_MAP,
                "&b&l🛒 網頁規劃購物車 &7(" + cart.size() + "/" + MaterialPlannerManager.MAX_WEB_CART_ITEMS + ")",
                List.of(
                        "&7目前點擊模式：" + (removeMode ? "&c&l單擊直接移出" : "&a&l點選進入微調"),
                        "&7按「完成並產生連結」會於聊天室跳出網頁連結",
                        "&7且會保留本清單方便後續隨時加減（重登不遺失）",
                        "&8（可按左下角按鈕切換單擊移出模式，無須右鍵）"
                )
        );

        if (cart.isEmpty()) {
            registerButton(
                    null,
                    "empty",
                    22,
                    Material.PAPER,
                    "&7購物車目前是空的",
                    List.of(
                            "&7請先回到規劃器搜尋或瀏覽物品",
                            "&7在單品結果頁點擊「加入網頁購物車」即可加入此清單"
                    )
            );
        } else {
            for (int i = 0; i < Math.min(cart.size(), CART_SLOTS.length); i++) {
                PlannerModels.WebCartEntry entry = cart.get(i);
                int slot = CART_SLOTS[i];
                SlimefunItem sf = SlimefunItem.getById(entry.targetId());
                boolean valid = sf != null && !sf.isDisabled();

                ItemStack icon = valid ? sf.getItem().clone() : new ItemStack(Material.BARRIER);
                icon.setAmount(Math.min(64, Math.max(1, entry.targetAmount())));
                ItemMeta meta = icon.getItemMeta();
                if (meta != null) {
                    String title = valid
                            ? (removeMode ? "&c&l[點擊移出] &f" : "&6&l")
                                    + MaterialKey.stripColors(sf.getItemName()) + " &e×" + entry.targetAmount()
                            : "&c&l[已失效] &7" + entry.targetId();
                    meta.displayName(colorizeItemText(title));

                    List<Component> lore = new ArrayList<>();
                    lore.add(colorizeItemText("&7物品 ID：&f" + entry.targetId()));
                    lore.add(colorizeItemText("&7目標數量：&e" + entry.targetAmount()));
                    lore.add(colorizeItemText("&7計算模式：&b" + entry.mode().label()));
                    if (valid) {
                        PlannerModels.ResearchStatus rs = planner.resolveResearchStatus(viewer, sf);
                        lore.add(colorizeItemText("&7研究狀態：" + rs.javaBadge()));
                        boolean inCatalog = PlannerWebExporter.isInWebCatalog(sf.getId());
                        lore.add(colorizeItemText("&7網頁顯示：" + (inCatalog ? "&a完整互動配方樹" : "&d伺服器即時擴充快照")));
                        lore.add(Component.empty());
                        if (removeMode) {
                            lore.add(colorizeItemText("&c▸ 單擊左鍵：&f立即移出購物車"));
                        } else {
                            lore.add(colorizeItemText("&a▸ 單擊左鍵：&f開啟結果頁調整數量與模式"));
                            lore.add(colorizeItemText("&c▸ 右鍵捷徑：&7直接移出購物車"));
                        }
                    } else {
                        lore.add(colorizeItemText("&c此物品已停用或不存在"));
                        lore.add(Component.empty());
                        lore.add(colorizeItemText("&c▸ 點擊：&7移出此失效品項"));
                    }
                    meta.lore(lore);
                    meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
                    icon.setItemMeta(meta);
                }
                inventory.setItem(slot, icon);
                slotActions.put(slot, "cart:" + i);
            }
        }

        // Slot 46：純單擊／觸控友善移除模式切換鈕
        ItemStack modeBtn = new ItemStack(removeMode ? Material.SHEARS : Material.LEVER);
        ItemMeta modeMeta = modeBtn.getItemMeta();
        if (modeMeta != null) {
            modeMeta.displayName(colorizeItemText(
                    removeMode ? "&c&l🛠 點擊模式：單擊直接移出" : "&e&l🛠 點擊模式：點選進入微調"
            ));
            modeMeta.lore(List.of(
                    colorizeItemText(removeMode
                            ? "&7目前點擊任一購物車物品會直接移出清單"
                            : "&7目前點擊物品會開回結果頁調整數量與模式"),
                    colorizeItemText("&8（專為單鍵／觸控操作設計，不依賴右鍵）"),
                    Component.empty(),
                    colorizeItemText(removeMode ? "&a▸ 點擊切回「點選微調」" : "&c▸ 點擊切換為「單擊直接移出」")
            ));
            modeMeta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
            if (removeMode) {
                modeMeta.setEnchantmentGlintOverride(true);
            }
            modeBtn.setItemMeta(modeMeta);
        }
        inventory.setItem(46, modeBtn);
        slotActions.put(46, "toggle-remove-mode");

        registerButton(
                null,
                "clear-cart",
                47,
                Material.RED_DYE,
                "&c&l🗑 清空購物車",
                List.of(
                        cart.isEmpty() ? "&7購物車目前已是空的" : "&7移除購物車內全部 &f" + cart.size() + " &7項物品"
                )
        );

        ItemStack exportBtn = new ItemStack(cart.isEmpty() ? Material.GRAY_DYE : Material.LIME_DYE);
        ItemMeta exportMeta = exportBtn.getItemMeta();
        if (exportMeta != null) {
            exportMeta.displayName(colorizeItemText(
                    cart.isEmpty() ? "&7&l🌐 完成並產生網頁連結（尚無品項）" : "&a&l🌐 完成並產生網頁連結"
            ));
            List<Component> lore = new ArrayList<>();
            if (cart.isEmpty()) {
                lore.add(colorizeItemText("&7請先從結果頁加入至少 1 項物品"));
            } else {
                lore.add(colorizeItemText("&7將購物車內 &f" + cart.size() + " &7項物品與研究狀態編碼為網頁連結"));
                lore.add(colorizeItemText("&7按下後自動關閉選單並於聊天室發送可點連結卡片"));
                lore.add(Component.empty());
                lore.add(colorizeItemText("&e▸ 點擊產生網頁規劃連結"));
            }
            exportMeta.lore(lore);
            exportMeta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
            if (!cart.isEmpty()) {
                exportMeta.setEnchantmentGlintOverride(true);
            }
            exportBtn.setItemMeta(exportMeta);
        }
        inventory.setItem(49, exportBtn);
        slotActions.put(49, "export-web");

        registerButton(null, "back-home", 51, Material.ARROW, "&7&l返回規劃器首頁", List.of());
        fillBackground();
    }

    @Override
    public void handleClick(InventoryClickEvent event) {
        String action = slotActions.get(event.getSlot());
        if (action == null) {
            return;
        }

        if (action.startsWith("cart:")) {
            int idx;
            try {
                idx = Integer.parseInt(action.substring(5));
            } catch (NumberFormatException ex) {
                return;
            }
            List<PlannerModels.WebCartEntry> cart = planner.getWebCart(viewer);
            if (idx < 0 || idx >= cart.size()) {
                refresh();
                return;
            }
            PlannerModels.WebCartEntry entry = cart.get(idx);
            SlimefunItem sf = SlimefunItem.getById(entry.targetId());
            boolean valid = sf != null && !sf.isDisabled();

            if (!valid || removeMode || event.isRightClick()) {
                planner.removeWebCartItem(viewer, entry.targetId());
                playClickSound(viewer);
                String label = valid ? MaterialKey.stripColors(sf.getItemName()) : entry.targetId();
                viewer.sendMessage(colorizeItemText("&e已將「&f" + label + "&e」移出網頁規劃購物車。"));
                refresh();
                return;
            }

            playClickSound(viewer);
            new PlannerResultMenu(
                    plugin,
                    viewer,
                    sf,
                    entry.targetAmount(),
                    entry.mode(),
                    () -> new PlannerWebCartMenu(plugin, viewer, false).open()
            ).open();
            return;
        }

        switch (action) {
            case "toggle-remove-mode" -> {
                removeMode = !removeMode;
                playToggleSound(viewer, removeMode);
                refresh();
            }
            case "clear-cart" -> {
                if (planner.getWebCart(viewer).isEmpty()) {
                    playClickSound(viewer);
                    return;
                }
                planner.clearWebCart(viewer);
                removeMode = false;
                playClickSound(viewer);
                viewer.sendMessage(colorizeItemText("&e已清空網頁規劃購物車。"));
                refresh();
            }
            case "export-web" -> {
                List<PlannerModels.WebCartEntry> cart = planner.getWebCart(viewer);
                if (cart.isEmpty()) {
                    playErrorSound(viewer);
                    viewer.sendMessage(colorizeItemText("&c購物車內尚無物品，請先從物品結果頁加入。"));
                    return;
                }
                PlannerWebExporter.sendJavaWebLink(plugin, viewer, cart);
            }
            case "back-home" -> {
                playClickSound(viewer);
                new PlannerHomeMenu(plugin, viewer).open();
            }
            default -> {
            }
        }
    }

    private void refresh() {
        inventory.clear();
        slotActions.clear();
        setupItems();
    }
}
