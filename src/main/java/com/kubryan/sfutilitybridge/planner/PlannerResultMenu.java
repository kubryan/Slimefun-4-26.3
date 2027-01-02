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

import java.text.NumberFormat;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 製作材料規劃結果選單（54 格）：
 * - 第 1 排：目標數量增減（-64 / -16 / -1 / 重設 1 / 目標物品 / +1 / +16 / +64 / 手動保存規劃）
 * - 第 2 排：直接材料 ↔ 基礎材料切換、智慧扣除中間產物摘要、重新掃描背包
 * - 第 3～5 排（27 格）：材料需求清單（顯示研究狀態、總需求、背包已有、缺少與無法拆解標記；點擊 Slimefun 材料可深入子規劃）
 * - 第 6 排：翻頁、返回上層／規劃首頁
 */
public class PlannerResultMenu extends BaseMenu {

    private static final int PAGE_SIZE = 27;
    private static final int MATERIAL_START_SLOT = 18;

    private final MaterialPlannerManager planner;
    private final SlimefunItem target;
    private int targetAmount;
    private PlannerModels.PlanMode mode;
    private int page;
    private final Runnable backAction;

    private PlannerModels.PlanResult currentResult;
    private MaterialPlannerManager.CombinedInventoryScan currentScan;

    public PlannerResultMenu(
            SFUtilityBridge plugin,
            Player viewer,
            SlimefunItem target,
            int targetAmount,
            PlannerModels.PlanMode mode,
            Runnable backAction
    ) {
        this(plugin, viewer, target, targetAmount, mode, 0, backAction);
    }

    public PlannerResultMenu(
            SFUtilityBridge plugin,
            Player viewer,
            SlimefunItem target,
            int targetAmount,
            PlannerModels.PlanMode mode,
            int page,
            Runnable backAction
    ) {
        super(
                plugin,
                viewer,
                "gui.material-planner-result",
                "&8&lSFU 終端 &7| &6&l規劃 &7· &e&l" + MaterialKey.stripColors(target.getItemName()),
                54
        );
        this.planner = plugin.getMaterialPlannerManager();
        this.target = target;
        this.targetAmount = Math.clamp(targetAmount, RecipeCalculator.MIN_TARGET_AMOUNT, RecipeCalculator.MAX_TARGET_AMOUNT);
        this.mode = mode != null ? mode : PlannerModels.PlanMode.BASE;
        this.page = Math.max(0, page);
        this.backAction = backAction;
    }

    @Override
    protected void setupItems() {
        MaterialPlannerManager.PlanWithScan evaluated = planner.calculatePlanWithScan(viewer, target, targetAmount, mode);
        currentResult = evaluated.result();
        currentScan = evaluated.scan();
        boolean hasStorage = currentScan != null && currentScan.hasStorageConnected();
        NumberFormat nf = NumberFormat.getIntegerInstance(Locale.US);

        // 第 1 排：數量控制與目標物品
        registerButton(null, "qty:-64", 0, Material.RED_STAINED_GLASS_PANE, "&c&l-64", List.of("&7減少目標數量 64"));
        registerButton(null, "qty:-16", 1, Material.RED_STAINED_GLASS_PANE, "&c&l-16", List.of("&7減少目標數量 16"));
        registerButton(null, "qty:-1", 2, Material.ORANGE_STAINED_GLASS_PANE, "&e&l-1", List.of("&7減少目標數量 1"));
        registerButton(null, "qty:reset", 3, Material.LIGHT_GRAY_DYE, "&f&l重設為 1", List.of("&7將目標數量重設為 1"));

        // Slot 4: 目標物品
        ItemStack targetIcon = target.getItem().clone();
        targetIcon.setAmount(Math.min(64, Math.max(1, targetAmount)));
        ItemMeta tMeta = targetIcon.getItemMeta();
        if (tMeta != null) {
            tMeta.displayName(colorizeItemText("&6&l" + currentResult.targetName() + " &e×" + nf.format(targetAmount)));
            List<Component> lore = new ArrayList<>();
            lore.add(colorizeItemText("&7Slimefun ID：&f" + currentResult.targetId()));
            lore.add(colorizeItemText("&7研究狀態：" + currentResult.targetResearchStatus().javaBadge()));
            lore.add(colorizeItemText("&7目前模式：&b" + mode.label()));
            if (currentResult.targetUnresolvable()) {
                lore.add(Component.empty());
                lore.add(colorizeItemText("&c⚠ 此目標物品無法拆解：" + currentResult.targetUnresolvableReason()));
            }
            tMeta.lore(lore);
            tMeta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
            targetIcon.setItemMeta(tMeta);
        }
        inventory.setItem(4, targetIcon);

        registerButton(null, "qty:+1", 5, Material.LIME_STAINED_GLASS_PANE, "&a&l+1", List.of("&7增加目標數量 1"));
        registerButton(null, "qty:+16", 6, Material.GREEN_STAINED_GLASS_PANE, "&a&l+16", List.of("&7增加目標數量 16"));
        registerButton(null, "qty:+64", 7, Material.GREEN_STAINED_GLASS_PANE, "&a&l+64", List.of("&7增加目標數量 64"));
        registerButton(
                null,
                "save-plan",
                8,
                Material.WRITABLE_BOOK,
                "&a&l💾 手動保存此規劃",
                List.of(
                        "&7將目前目標、數量與模式加入規劃清單",
                        "&8（僅手動點擊才會保存，單純查詢不會自動存入）"
                )
        );

        // 第 2 排：模式切換、智慧扣除摘要與刷新
        registerButton(
                null,
                "toggle-mode",
                11,
                mode == PlannerModels.PlanMode.BASE ? Material.CRAFTING_TABLE : Material.CHEST,
                "&b&l計算模式：" + mode.label(),
                List.of(
                        "&7" + mode.description(),
                        "",
                        "&e▸ 點擊切換為「" + mode.toggle().label() + "」"
                )
        );

        List<String> deductLore = new ArrayList<>();
        if (mode == PlannerModels.PlanMode.BASE) {
            Map<MaterialKey, Long> deducted = currentResult.deductedIntermediates();
            if (deducted.isEmpty()) {
                deductLore.add("&7本次背包中沒有可直接抵銷的中間產物");
                deductLore.add("&7以下總需求為製作目標所需的基礎原料量");
            } else {
                deductLore.add("&a已智慧扣除以下背包已有中間產物（不再重複拆解）：");
                int shown = 0;
                for (Map.Entry<MaterialKey, Long> e : deducted.entrySet()) {
                    if (shown++ >= 8) {
                        deductLore.add("&8…及其他 " + (deducted.size() - 8) + " 項");
                        break;
                    }
                    deductLore.add("&f▪ " + e.getKey().getPlainDisplayName() + " &a×" + nf.format(e.getValue()));
                }
            }
        } else {
            deductLore.add("&7目前為「直接材料」模式（僅顯示第一層配方）");
            deductLore.add("&7切換為「基礎材料」即可自動智慧扣除背包中間產物");
        }
        registerButton(null, "noop", 13, Material.HOPPER, "&e&l智慧中間產物抵銷資訊", deductLore);

        if (hasStorage) {
            registerButton(
                    null,
                    "withdraw-storage",
                    14,
                    Material.ENDER_CHEST,
                    "&a&l📦 從儲物網路一鍵領料",
                    List.of(
                            "&a✔ 已偵測到背包內已綁定之無線儲物終端",
                            "&7本次規劃已自動計入儲物網路庫存（含蓬鬆桶／無盡儲存／量子儲存）",
                            "&7並自動套用原版↔黏液等價材料折抵",
                            "",
                            "&e▸ 點擊一鍵將背包尚缺的材料從儲物網路提取至背包"
                    )
            );
        } else {
            registerButton(
                    null,
                    "noop",
                    14,
                    Material.CHEST,
                    "&7&l📦 儲物網路聯動（未連線）",
                    List.of(
                            "&7背包內未偵測到已綁定且區塊已加載的無線終端",
                            "&7攜帶已綁定無線終端後將自動計入全網大桶庫存",
                            "&7並解鎖「一鍵領料」功能！"
                    )
            );
        }

        registerButton(null, "refresh", 15, Material.CLOCK, "&b&l重新掃描庫存",
                List.of(hasStorage
                        ? "&7重新掃描主背包＋已綁定無線儲物網路並重算缺料"
                        : "&7依目前主背包與快捷欄物品重新計算已有與缺少數量"));

        PlannerModels.SavedPlan currentPinned = planner.getPinnedPlan(viewer);
        boolean thisPinned = currentPinned != null
                && currentPinned.targetId().equalsIgnoreCase(target.getId())
                && currentPinned.mode() == mode;
        registerButton(
                null,
                "toggle-pin",
                16,
                thisPinned ? Material.LIME_DYE : Material.NETHER_STAR,
                thisPinned ? "&a&l📌 側邊欄追蹤：進行中" : "&b&l📌 釘選追蹤至側邊欄",
                thisPinned
                        ? List.of(
                        "&7目前正於側邊計分板即時顯示此規劃進度",
                        "&7收集完成後會自動通知並取消追蹤",
                        "",
                        "&e▸ 點擊取消側邊欄追蹤"
                )
                        : List.of(
                        "&7將此規劃保存並釘選至側邊計分板",
                        "&7隨時顯示整體進度與最缺的三種材料",
                        "",
                        "&e▸ 點擊保存並釘選追蹤"
                )
        );

        // 第 3~5 排（18..44）：材料清單
        List<PlannerModels.MaterialLine> lines = currentResult.materials();
        int totalPages = Math.max(1, (int) Math.ceil(lines.size() / (double) PAGE_SIZE));
        if (page >= totalPages) {
            page = totalPages - 1;
        }

        if (currentResult.targetUnresolvable()) {
            registerButton(
                    null, "unresolvable-target", 31, Material.BARRIER,
                    "&c&l此物品無法拆解配方",
                    List.of("&7原因：&f" + currentResult.targetUnresolvableReason())
            );
        } else if (lines.isEmpty()) {
            registerButton(
                    null, "all-covered", 31, Material.LIME_DYE,
                    "&a&l恭喜！背包已有材料已完全滿足製作需求！",
                    List.of("&7無需額外準備任何基礎原料")
            );
        } else {
            int start = page * PAGE_SIZE;
            int end = Math.min(start + PAGE_SIZE, lines.size());
            for (int i = start; i < end; i++) {
                int slot = MATERIAL_START_SLOT + (i - start);
                PlannerModels.MaterialLine line = lines.get(i);
                ItemStack icon = line.key().toDisplayItem();
                icon.setAmount((int) Math.min(64L, Math.max(1L, line.missing() > 0 ? line.missing() : line.required())));
                ItemMeta meta = icon.getItemMeta();
                if (meta != null) {
                    String prefix = line.unresolvable() ? "&e⚠ " : (line.missing() == 0 ? "&a✔ " : "&f");
                    meta.displayName(colorizeItemText(prefix + line.key().getPlainDisplayName()));
                    List<Component> lore = new ArrayList<>();
                    if (line.key().isSlimefun()) {
                        lore.add(colorizeItemText("&7Slimefun ID：&f" + line.key().getSlimefunId()));
                        lore.add(colorizeItemText("&7研究狀態：" + line.researchStatus().javaBadge()));
                    } else {
                        lore.add(colorizeItemText("&7類型：&7原版材料"));
                    }
                    lore.add(Component.empty());
                    lore.add(colorizeItemText("&7總需求：&e" + nf.format(line.required())));
                    if (hasStorage) {
                        long bagOwn = PlannerAddonCompat.peekAvailableWithEquivalence(
                                line.key(), currentScan.backpackCounts(), planner::resolveEquivalentKeys);
                        long netOwn = PlannerAddonCompat.peekAvailableWithEquivalence(
                                line.key(), currentScan.storageCounts(), planner::resolveEquivalentKeys);
                        lore.add(colorizeItemText("&7合計已有：&a" + nf.format(line.owned())
                                + " &8(背包 " + nf.format(bagOwn) + " ＋ 儲物網 " + nf.format(netOwn) + ")"));
                    } else {
                        lore.add(colorizeItemText("&7背包已有：&a" + nf.format(line.owned())));
                    }
                    lore.add(line.missing() == 0
                            ? colorizeItemText("&a還缺少：&a&l0（已充足）")
                            : colorizeItemText("&c還缺少：&c&l" + nf.format(line.missing())));

                    if (line.unresolvable()) {
                        lore.add(Component.empty());
                        lore.add(colorizeItemText("&e⚠ 無法拆解：&7" + line.unresolvableReason()));
                    } else if (line.key().isSlimefun()) {
                        lore.add(Component.empty());
                        lore.add(colorizeItemText("&b▸ 點擊查看此材料的子規劃"));
                    }
                    meta.lore(lore);
                    meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
                    icon.setItemMeta(meta);
                }
                inventory.setItem(slot, icon);
                slotActions.put(slot, "mat:" + i);
            }
        }

        // 第 6 排：翻頁、網頁購物車與返回
        if (page > 0) {
            registerButton(null, "prev", 45, Material.ARROW, "&e◀ 上一頁",
                    List.of("&7第 &f" + (page + 1) + " &7/ &f" + totalPages + " &7頁"));
        }

        if (planner.isWebExportEnabled()) {
            List<PlannerModels.WebCartEntry> cart = planner.getWebCart(viewer);
            PlannerModels.WebCartEntry existingInCart = planner.findWebCartEntry(viewer, target.getId()).orElse(null);

            ItemStack addCartBtn = new ItemStack(Material.CHEST_MINECART);
            ItemMeta addMeta = addCartBtn.getItemMeta();
            if (addMeta != null) {
                if (existingInCart != null) {
                    addMeta.displayName(colorizeItemText("&a&l🛒 更新網頁購物車 &7(" + cart.size() + "/" + MaterialPlannerManager.MAX_WEB_CART_ITEMS + ")"));
                    addMeta.lore(List.of(
                            colorizeItemText("&a✔ 此物品已在網頁購物車內（目前：&e×" + existingInCart.targetAmount()
                                    + " &8| &b" + existingInCart.mode().label() + "&a）"),
                            colorizeItemText("&7點擊覆蓋更新為目前數量（&e×" + targetAmount + "&7）與模式（&b" + mode.label() + "&7）"),
                            Component.empty(),
                            colorizeItemText("&e▸ 點擊更新購物車設定")
                    ));
                    addMeta.setEnchantmentGlintOverride(true);
                } else {
                    addMeta.displayName(colorizeItemText("&b&l🛒 加入網頁購物車 &7(" + cart.size() + "/" + MaterialPlannerManager.MAX_WEB_CART_ITEMS + ")"));
                    addMeta.lore(List.of(
                            colorizeItemText("&7將「&f" + currentResult.targetName() + " &e×" + targetAmount + "&7」加入網頁清單"),
                            colorizeItemText("&7可繼續挑選其他物品，完成後一次產生網頁連結"),
                            Component.empty(),
                            colorizeItemText("&e▸ 點擊加入購物車")
                    ));
                }
                addMeta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
                addCartBtn.setItemMeta(addMeta);
            }
            inventory.setItem(47, addCartBtn);
            slotActions.put(47, "web-cart-upsert");

            ItemStack exportBtn = new ItemStack(Material.FILLED_MAP);
            ItemMeta expMeta = exportBtn.getItemMeta();
            if (expMeta != null) {
                expMeta.displayName(colorizeItemText("&a&l🌐 完成並產生網頁連結"));
                List<Component> expLore = new ArrayList<>();
                if (cart.isEmpty()) {
                    expLore.add(colorizeItemText("&7目前購物車為空，點擊會自動將本項（&e×" + targetAmount + "&7）"));
                    expLore.add(colorizeItemText("&7加入購物車並立即於聊天室產生網頁連結"));
                } else {
                    expLore.add(colorizeItemText("&7將購物車內已選的 &f" + cart.size() + " &7項物品產生網頁連結"));
                    if (existingInCart == null) {
                        expLore.add(colorizeItemText("&e⚠ 提醒：不含當前瀏覽物品，如需包含請先點左側加入"));
                    }
                    expLore.add(colorizeItemText("&7產生連結後購物車仍會保留方便微調"));
                }
                expLore.add(Component.empty());
                expLore.add(colorizeItemText("&e▸ 點擊關閉選單並跳出網頁連結"));
                expMeta.lore(expLore);
                expMeta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
                if (!cart.isEmpty()) {
                    expMeta.setEnchantmentGlintOverride(true);
                }
                exportBtn.setItemMeta(expMeta);
            }
            inventory.setItem(51, exportBtn);
            slotActions.put(51, "web-cart-export");
        }

        registerButton(null, "back", 48, Material.ARROW, "&7&l返回上一層", List.of());
        registerButton(null, "home", 50, Material.COMPASS, "&6&l返回規劃器首頁", List.of());
        if (page + 1 < totalPages) {
            registerButton(null, "next", 53, Material.ARROW, "&e下一頁 ▶",
                    List.of("&7第 &f" + (page + 1) + " &7/ &f" + totalPages + " &7頁"));
        }

        fillBackground();
    }

    @Override
    public void handleClick(InventoryClickEvent event) {
        String action = slotActions.get(event.getSlot());
        if (action == null || action.equals("noop")) {
            return;
        }

        if (action.startsWith("qty:")) {
            String op = action.substring(4);
            if ("reset".equals(op)) {
                targetAmount = 1;
            } else {
                int delta = Integer.parseInt(op);
                targetAmount = Math.clamp(targetAmount + delta, RecipeCalculator.MIN_TARGET_AMOUNT, RecipeCalculator.MAX_TARGET_AMOUNT);
            }
            page = 0;
            playClickSound(viewer);
            refresh();
            return;
        }

        if (action.startsWith("mat:")) {
            int idx = Integer.parseInt(action.substring(4));
            if (currentResult != null && idx >= 0 && idx < currentResult.materials().size()) {
                PlannerModels.MaterialLine line = currentResult.materials().get(idx);
                if (line.key().isSlimefun() && !line.unresolvable()) {
                    SlimefunItem subSf = line.key().resolveSlimefunItem();
                    if (subSf != null) {
                        int subAmount = (int) Math.clamp(line.missing() > 0 ? line.missing() : line.required(), 1L, RecipeCalculator.MAX_TARGET_AMOUNT);
                        playClickSound(viewer);
                        Runnable returnToParent = () -> new PlannerResultMenu(
                                plugin, viewer, target, targetAmount, mode, page, backAction
                        ).open();
                        new PlannerResultMenu(plugin, viewer, subSf, subAmount, mode, 0, returnToParent).open();
                    }
                }
            }
            return;
        }

        switch (action) {
            case "toggle-mode" -> {
                mode = mode.toggle();
                page = 0;
                playToggleSound(viewer, mode == PlannerModels.PlanMode.BASE);
                refresh();
            }
            case "save-plan" -> {
                boolean saved = planner.savePlan(viewer, target.getId(), targetAmount, mode);
                if (saved) {
                    playSuccessSound(viewer);
                    viewer.sendMessage(colorizeItemText("&a已保存材料規劃「&f" + currentResult.targetName() + " ×" + targetAmount + "&a」（" + mode.label() + "）。"));
                } else {
                    playErrorSound(viewer);
                    viewer.sendMessage(colorizeItemText("&c已保存規劃已達上限（最多 " + MaterialPlannerManager.MAX_SAVED_PLANS + " 筆），請先於規劃器首頁刪除舊規劃。"));
                }
            }
            case "withdraw-storage" -> {
                if (currentResult == null || currentResult.targetUnresolvable()) {
                    playErrorSound(viewer);
                    return;
                }
                MaterialPlannerManager.WithdrawSummary ws = planner.withdrawNeededFromStorage(viewer, currentResult);
                if (!ws.connected()) {
                    playErrorSound(viewer);
                    viewer.sendMessage(colorizeItemText("&c[材料規劃] 無線儲物網路目前未連線或收發器區塊未加載。"));
                } else if (ws.totalItemsPulled() <= 0) {
                    playClickSound(viewer);
                    viewer.sendMessage(colorizeItemText(ws.bagFull()
                            ? "&e[材料規劃] 背包空間已滿，無法再從儲物網路提取材料。"
                            : "&e[材料規劃] 背包已具備所需材料，或儲物網路內暫無可提取之缺料。"));
                } else {
                    playSuccessSound(viewer);
                    String fullNote = ws.bagFull() ? " &e（背包空間已滿，部分材料留在儲物網）" : "";
                    viewer.sendMessage(colorizeItemText("&a[材料規劃] 已從儲物網路一鍵提取 &e" + ws.itemTypesPulled()
                            + " 種&a材料（共 &f" + ws.totalItemsPulled() + " 件&a）至背包！" + fullNote));
                }
                refresh();
            }
            case "refresh" -> {
                playClickSound(viewer);
                refresh();
            }
            case "toggle-pin" -> {
                PlannerModels.SavedPlan currentPinned = planner.getPinnedPlan(viewer);
                boolean thisPinned = currentPinned != null
                        && currentPinned.targetId().equalsIgnoreCase(target.getId())
                        && currentPinned.mode() == mode;
                if (thisPinned) {
                    planner.unpinPlan(viewer);
                    playToggleSound(viewer, false);
                    viewer.sendMessage(colorizeItemText("&e已取消側邊欄材料進度追蹤（規劃仍保留於清單中）。"));
                } else {
                    String pinnedId = planner.saveAndPinPlan(viewer, target.getId(), targetAmount, mode);
                    if (pinnedId != null) {
                        playToggleSound(viewer, true);
                        viewer.sendMessage(colorizeItemText("&a已保存並釘選「&f" + currentResult.targetName() + " ×" + targetAmount + "&a」至側邊欄即時追蹤！"));
                    } else {
                        playErrorSound(viewer);
                        viewer.sendMessage(colorizeItemText("&c已保存規劃已達上限（最多 " + MaterialPlannerManager.MAX_SAVED_PLANS + " 筆），請先刪除舊規劃。"));
                    }
                }
                refresh();
            }
            case "web-cart-upsert" -> {
                if (!planner.isWebExportEnabled()) {
                    playErrorSound(viewer);
                    return;
                }
                PlannerModels.CartUpsertResult res = planner.upsertWebCartItem(viewer, target.getId(), targetAmount, mode);
                switch (res) {
                    case ADDED -> {
                        playSuccessSound(viewer);
                        viewer.sendMessage(colorizeItemText("&a已將「&f" + currentResult.targetName() + " ×" + targetAmount
                                + "&a」（" + mode.label() + "）加入網頁規劃購物車！"));
                    }
                    case UPDATED -> {
                        playSuccessSound(viewer);
                        viewer.sendMessage(colorizeItemText("&b已更新網頁規劃購物車中的「&f" + currentResult.targetName()
                                + " ×" + targetAmount + "&b」（" + mode.label() + "）。"));
                    }
                    case FULL -> {
                        playErrorSound(viewer);
                        viewer.sendMessage(colorizeItemText("&c網頁規劃購物車已達上限（最多 "
                                + MaterialPlannerManager.MAX_WEB_CART_ITEMS + " 項），請先於購物車移出部分品項。"));
                    }
                    case INVALID -> playErrorSound(viewer);
                }
                refresh();
            }
            case "web-cart-export" -> {
                if (!planner.isWebExportEnabled()) {
                    playErrorSound(viewer);
                    return;
                }
                List<PlannerModels.WebCartEntry> cart = planner.getWebCart(viewer);
                if (cart.isEmpty()) {
                    planner.upsertWebCartItem(viewer, target.getId(), targetAmount, mode);
                    cart = planner.getWebCart(viewer);
                }
                PlannerWebExporter.sendJavaWebLink(plugin, viewer, cart);
            }
            case "prev" -> {
                if (page > 0) {
                    page--;
                    playClickSound(viewer);
                    refresh();
                }
            }
            case "next" -> {
                page++;
                playClickSound(viewer);
                refresh();
            }
            case "back" -> {
                playClickSound(viewer);
                if (backAction != null) {
                    backAction.run();
                } else {
                    new PlannerHomeMenu(plugin, viewer).open();
                }
            }
            case "home" -> {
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
