package com.kubryan.sfutilitybridge.crusher;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.crusher.CrushingMillModels.CrushingMillRecord;
import com.kubryan.sfutilitybridge.crusher.CrushingMillModels.CrushingUpgradeType;
import com.kubryan.sfutilitybridge.farm.AgroMachineService;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import io.github.thebusybiscuit.slimefun4.api.items.SlimefunItem;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 巨型雙齒輪粉碎磨坊 54 格 Java 雙頁控制台（主控頁＋18進/18出儲物頁）。
 */
public final class CrushingMillMenu extends BaseMenu {

    private final CrushingMillManager manager;
    private final CrushingMillRecord record;
    private final boolean storagePage;
    private final Map<Integer, String> slotActions = new HashMap<>();

    public CrushingMillMenu(
            SFUtilityBridge plugin,
            CrushingMillManager manager,
            Player viewer,
            CrushingMillRecord record,
            boolean storagePage
    ) {
        super(
                plugin,
                viewer,
                "gui.crushing-mill",
                storagePage
                        ? "&8&l「&6⚙️ 巨型雙齒輪粉碎磨坊&8&l」 &8▸ &e進料／出料儲物頁"
                        : "&8&l「&6⚙️ 巨型雙齒輪粉碎磨坊&8&l」 &8▸ &b主控制台",
                54
        );
        this.manager = manager;
        this.record = record;
        this.storagePage = storagePage;
    }

    public CrushingMillRecord getRecord() { return record; }

    private void refresh() {
        inventory.clear();
        setupItems();
    }

    @Override
    protected void setupItems() {
        slotActions.clear();
        if (storagePage) {
            setupStoragePage();
        } else {
            setupControlPage();
        }
    }

    private void setupControlPage() {
        ItemStack frame = buildPane(Material.BLACK_STAINED_GLASS_PANE, " ");
        ItemStack accent = buildPane(Material.ORANGE_STAINED_GLASS_PANE, " ");
        for (int i = 0; i < 54; i++) {
            boolean edge = i < 9 || i >= 45 || i % 9 == 0 || i % 9 == 8;
            inventory.setItem(i, edge ? accent : frame);
        }

        boolean hasOverclock = record.hasUpgrade(CrushingUpgradeType.OVERCLOCK);
        boolean hasFortune = record.hasUpgrade(CrushingUpgradeType.FORTUNE);
        boolean hasSmelter = record.hasUpgrade(CrushingUpgradeType.SMELTER);
        int batch = CrushingRecipeCatalog.computeBatchSize(hasOverclock);
        int energyUnit = CrushingRecipeCatalog.computeEnergyPerUnit(
                record.mode(), hasOverclock, hasFortune, hasSmelter, manager.getEnergyMultiplier());

        // 槽 4：即時狀態與電網儀表板
        List<String> dashLore = new ArrayList<>();
        dashLore.add("&7運行狀態：" + record.status().badge());
        dashLore.add("&7蓄電量：&e" + record.lastCharge() + " &8/ &7" + CrushingMillModels.ENERGY_CAPACITY + " J");
        dashLore.add("&7單次批次：&b" + batch + " 個/秒 &8｜ &7單單位耗電：&c" + energyUnit + " J");
        dashLore.add("&7加工模式：" + record.mode().displayName());
        dashLore.add("&7外觀主題：" + record.theme().displayName());
        dashLore.add("&7壓縮圓石待消化佇列：&e" + record.pendingCobbleQueue() + " 顆");
        dashLore.add("&7累計已粉碎總量：&a" + record.totalProcessed() + " 單位");
        if (record.rigError() != null) {
            dashLore.add("");
            dashLore.add("&c⚠ 機座異常：" + record.rigError());
        }
        setBtn(4, "noop", Material.WAXED_CHISELED_COPPER, "&6&l⚙️ 巨型雙齒輪粉碎磨坊狀態", dashLore);

        // 槽 19：加工模式切換
        setBtn(19, "cycle_mode", record.mode().icon(), "&e&l切換加工模式", List.of(
                "&7目前：" + record.mode().displayName(),
                "&8" + record.mode().description(),
                "",
                "&f▪ 單步粉碎 &8：圓石→礫石→篩礦→九大礦粉＋小石塊＋全服 ORE_CRUSHER",
                "&f▪ 一條龍礦粉 &8：圓石／1×～5×壓縮圓石直出九大礦粉＋小石塊",
                "&f▪ 綜合精工 &8：單步礦業＋原版高倍率精工＋全服 GRIND_STONE",
                "",
                "&e▸ 點擊切換下一個模式"
        ));

        // 槽 21：4 套跨風格免費主題切換
        setBtn(21, "cycle_theme", record.theme().icon(), "&d&l切換 3D 齒輪外觀主題 &8(免費)", List.of(
                "&7目前：" + record.theme().displayName(),
                "&8" + record.theme().description(),
                "",
                "&7內建 4 套免費跨風格：工業／奧術／和風／未來科技",
                "&e▸ 點擊立即即時換裝"
        ));

        // 槽 23、24：2 格升級模組槽
        renderUpgradeSlot(23, 0);
        renderUpgradeSlot(24, 1);

        // 槽 28：旋轉雙輪朝向 90°
        setBtn(28, "rotate", Material.COMPASS, "&b&l旋轉雙齒輪朝向 90°", List.of(
                "&7目前朝向：&f" + record.facing().displayName(),
                "&7需同步將 5×5×4 兩側軸承支架對齊該方向",
                "",
                "&e▸ 點擊順時針旋轉 90°"
        ));

        // 槽 30：5×5×4 結構紅塵診斷
        setBtn(30, "diagnose", Material.REDSTONE_TORCH, "&c&l診斷 5×5×4 機座結構", List.of(
                "&7檢查底座、兩側支架與中央 3×3 巨輪空間是否完整",
                "&7若有缺塊或阻擋將以 &c紅色粒子 &7精準標示座標",
                "",
                "&e▸ 點擊執行即時診斷"
        ));

        // 槽 32：📖 全服 51 插件動態擴充整合摘要
        var bridge = manager.addonBridge();
        List<String> addonLore = new ArrayList<>();
        addonLore.add("&7已自動橋接 &a" + bridge.integratedAddonNames().size() + " &7個黏液相關擴充：");
        addonLore.add("&f▪ ORE_CRUSHER 擴充配方 &7：&e" + bridge.oreCrusherRecipes().size() + " 條");
        addonLore.add("&f▪ GRIND_STONE 研磨配方 &7：&e" + bridge.grindStoneRecipes().size() + " 條");
        addonLore.add("&f▪ 擴充金屬粉直燒金屬錠 &7：&e" + bridge.dynamicDustToIngot().size() + " 條");
        addonLore.add("&f▪ 已偵測壓縮圓石階級 &7：&e" + bridge.availableCompressedTiers().size() + " 階");
        addonLore.add("");
        addonLore.add("&e▸ 點擊於聊天欄列出所有已整合插件名稱");
        setBtn(32, "addon_info", Material.BOOK, "&a&l📖 全服擴充配方橋接狀態", addonLore);

        // 槽 34：音效靜音切換
        setBtn(34, "toggle_sound",
                record.isSoundEnabled() ? Material.NOTE_BLOCK : Material.BARRIER,
                record.isSoundEnabled() ? "&a&l機械碾壓音效：開啟" : "&7&l機械碾壓音效：靜音",
                List.of("&7控制粉碎時的低沉機械研磨聲", "", "&e▸ 點擊切換靜音狀態"));

        // 底排功能鍵
        setBtn(46, "toggle_enable",
                record.isEnabled() ? Material.LIME_DYE : Material.GRAY_DYE,
                record.isEnabled() ? "&a&l總開關：運作中" : "&c&l總開關：已暫停",
                List.of("&7暫停時齒輪完全靜止且不吸料耗電", "", "&e▸ 點擊切換啟停"));

        setBtn(48, "open_storage", Material.CHEST, "&e&l開啟 18進 / 18出 儲物頁", List.of(
                "&7手動放入原料、取回剩餘原料或領取成品",
                "&8（頂部箱子自動吸料、底部／底盤側箱自動推成品）",
                "",
                "&e▸ 點擊切換至儲物頁"
        ));

        setBtn(50, "collect_all", Material.HOPPER, "&a&l一鍵領取全部成品", List.of(
                "&7將內建 18 格出料槽內所有成品一次領回背包",
                "",
                "&e▸ 點擊領取"
        ));

        setBtn(53, "close", Material.BARRIER, "&c關閉控制台", List.of());
    }

    private void renderUpgradeSlot(int guiSlot, int upIdx) {
        CrushingUpgradeType cur = record.getUpgrade(upIdx);
        if (cur == CrushingUpgradeType.NONE) {
            setBtn(guiSlot, "upgrade_hint:" + upIdx, Material.LIGHT_GRAY_STAINED_GLASS_PANE,
                    "&7升級模組槽 #" + (upIdx + 1) + " &8(空)",
                    List.of(
                            "&7支援 3 款模組（不可放重複同款）：",
                            "&f▪ &e⚡ 超頻液壓驅動軸 &8(批次 4→12)",
                            "&f▪ &a🍀 精選磁力分選芯 &8(礦業高機率暴擊)",
                            "&f▪ &c🔥 高溫電弧燒結模塊 &8(礦粉直燒金屬錠)",
                            "",
                            "&e▸ 直接點擊下方背包裡的模組即可快速安裝！"
                    ));
        } else {
            setBtn(guiSlot, "remove_upgrade:" + upIdx, cur.icon(),
                    "&a升級模組槽 #" + (upIdx + 1) + "：" + cur.displayName(),
                    List.of(
                            "&7效果：&f" + cur.description(),
                            "&8拆機或卸下 100% 無損退還",
                            "",
                            "&e▸ 點擊無損卸下至背包"
                    ));
        }
    }

    private void setupStoragePage() {
        // 0..17：18 格進料槽
        for (int i = 0; i < CrushingMillModels.INPUT_SLOT_COUNT; i++) {
            ItemStack cur = record.inputSlots()[i];
            if (cur != null && !cur.getType().isAir()) {
                inventory.setItem(i, cur.clone());
                slotActions.put(i, "take_input:" + i);
            } else {
                slotActions.put(i, "noop");
            }
        }

        // 18..26：分隔資訊列
        for (int s = 18; s <= 26; s++) {
            inventory.setItem(s, buildPane(Material.ORANGE_STAINED_GLASS_PANE, "&6▲ 上方 18 格進料槽 ｜ ▼ 下方 18 格出料槽"));
        }
        setBtn(20, "open_control", Material.ARROW, "&e◀ 返回主控制台", List.of("&7切換模式、主題與升級模組"));
        setBtn(22, "noop", Material.PAPER, "&b進料說明", List.of(
                "&7點擊下方背包的「合法原料／壓縮圓石」快速投料",
                "&7目前壓縮圓石待消化佇列：&e" + record.pendingCobbleQueue() + " 顆",
                "&8點擊上方原料格可取回、點擊下方成品格可領出"
        ));
        setBtn(24, "collect_all", Material.HOPPER, "&a&l一鍵領取全部成品", List.of("&e▸ 點擊領取下方全部成品"));

        // 27..44：18 格出料槽
        for (int i = 0; i < CrushingMillModels.OUTPUT_SLOT_COUNT; i++) {
            ItemStack cur = record.outputSlots()[i];
            int guiSlot = 27 + i;
            if (cur != null && !cur.getType().isAir()) {
                inventory.setItem(guiSlot, cur.clone());
                slotActions.put(guiSlot, "take_output:" + i);
            } else {
                slotActions.put(guiSlot, "noop");
            }
        }

        // 45..53：底框（統一全插件慣例：Slot 49 返回、Slot 53 關閉）
        for (int s = 45; s < 54; s++) {
            inventory.setItem(s, buildPane(Material.BLACK_STAINED_GLASS_PANE, " "));
        }
        setBtn(49, "open_control", Material.ARROW, "&e◀ 返回主控制台", List.of("&7切換模式、主題與升級模組"));
        setBtn(53, "close", Material.BARRIER, "&c關閉介面", List.of());
    }

    private boolean validateAlive() {
        if (manager.getMill(record.blockKey()) != record || !manager.canOperate(viewer, record)) {
            viewer.closeInventory();
            return false;
        }
        return true;
    }

    @Override
    public void handleClick(InventoryClickEvent event) {
        if (!validateAlive()) return;
        String action = slotActions.get(event.getRawSlot());
        if (action == null || "noop".equals(action)) return;

        switch (action) {
            case "close" -> {
                playClickSound(viewer);
                viewer.closeInventory();
            }
            case "open_storage" -> {
                playClickSound(viewer);
                new CrushingMillMenu(plugin, manager, viewer, record, true).open();
            }
            case "open_control" -> {
                playClickSound(viewer);
                new CrushingMillMenu(plugin, manager, viewer, record, false).open();
            }
            case "cycle_mode" -> {
                record.setMode(record.mode().next());
                manager.saveAllAsync();
                playClickSound(viewer);
                refresh();
            }
            case "cycle_theme" -> {
                record.setTheme(record.theme().next());
                manager.saveAllAsync();
                playSuccessSound(viewer);
                refresh();
            }
            case "rotate" -> {
                record.setFacing(record.facing().rotateClockwise());
                manager.saveAllAsync();
                playClickSound(viewer);
                refresh();
            }
            case "diagnose" -> {
                playClickSound(viewer);
                manager.showRigDiagnostics(viewer, record);
                refresh();
            }
            case "addon_info" -> {
                playClickSound(viewer);
                var b = manager.addonBridge();
                String names = b.integratedAddonNames().isEmpty() ? "（僅 Slimefun 本體）" : String.join(", ", b.integratedAddonNames());
                viewer.sendMessage(colorizeItemText("&a&l[重工磨坊 · 擴充橋接摘要]"));
                viewer.sendMessage(colorizeItemText("&7已整合插件：&f" + names));
                viewer.sendMessage(colorizeItemText(
                        "&7動態配方：&eORE_CRUSHER " + b.oreCrusherRecipes().size()
                                + " &8｜ &bGRIND_STONE " + b.grindStoneRecipes().size()
                                + " &8｜ &c擴充燒結 " + b.dynamicDustToIngot().size()
                                + " &8｜ &6壓縮圓石 " + b.availableCompressedTiers().size() + " 階"));
            }
            case "toggle_sound" -> {
                record.setSoundEnabled(!record.isSoundEnabled());
                manager.saveAllAsync();
                playClickSound(viewer);
                refresh();
            }
            case "toggle_enable" -> {
                record.setEnabled(!record.isEnabled());
                manager.saveAllAsync();
                playClickSound(viewer);
                refresh();
            }
            case "collect_all" -> {
                int moved = manager.collectAllOutputs(viewer, record);
                if (moved > 0) {
                    playSuccessSound(viewer);
                } else {
                    playErrorSound(viewer);
                }
                refresh();
            }
            default -> {
                if (action.startsWith("remove_upgrade:")) {
                    int idx = Integer.parseInt(action.substring("remove_upgrade:".length()));
                    if (manager.removeUpgrade(viewer, record, idx)) {
                        refresh();
                    }
                } else if (action.startsWith("take_input:")) {
                    int idx = Integer.parseInt(action.substring("take_input:".length()));
                    takeFromSlot(record.inputSlots(), idx);
                } else if (action.startsWith("take_output:")) {
                    int idx = Integer.parseInt(action.substring("take_output:".length()));
                    takeFromSlot(record.outputSlots(), idx);
                }
            }
        }
    }

    @Override
    public void handleBottomClick(InventoryClickEvent event) {
        if (!validateAlive()) return;
        ItemStack clicked = event.getCurrentItem();
        if (clicked == null || clicked.getType().isAir() || clicked.getAmount() <= 0) return;

        // 1. 若點擊升級模組 → 直接安裝至升級槽（兩頁皆支援！）
        SlimefunItem sf = SlimefunItem.getByItem(clicked);
        if (sf != null) {
            CrushingUpgradeType up = CrushingUpgradeType.fromSlimefunId(sf.getId());
            if (up != null) {
                if (manager.installUpgrade(viewer, record, up, false)) {
                    refresh();
                } else {
                    playErrorSound(viewer);
                }
                return;
            }
        }

        // 2. 在儲物頁點擊合法原料 → 直接投入進料槽（或壓縮圓石佇列）
        if (storagePage && manager.isAcceptedInput(clicked, record.mode())) {
            int pSlot = event.getSlot();
            int compMult = (sf != null) ? manager.addonBridge().getCompressedCobbleMultiplier(sf.getId()) : 0;
            if (compMult > 0) {
                int amt = clicked.getAmount();
                record.addPendingCobble((long) amt * compMult);
                viewer.getInventory().setItem(pSlot, null);
                manager.saveAllAsync();
                playSuccessSound(viewer);
                viewer.sendActionBar(colorizeItemText("&e⚙ 已將 " + amt + " 顆壓縮圓石拆入待消化佇列（+" + ((long) amt * compMult) + " 圓石）"));
                refresh();
                return;
            }

            int orig = clicked.getAmount();
            ItemStack leftover = AgroMachineService.insertIntoSlotArray(record.inputSlots(), clicked);
            int leftAmt = leftover == null ? 0 : leftover.getAmount();
            if (leftAmt < orig) {
                viewer.getInventory().setItem(pSlot, leftover);
                record.markDirty();
                manager.saveAllAsync();
                playClickSound(viewer);
                refresh();
                return;
            }
        }

        playErrorSound(viewer);
    }

    private void takeFromSlot(ItemStack[] slots, int idx) {
        if (idx < 0 || idx >= slots.length) return;
        ItemStack cur = slots[idx];
        if (cur == null || cur.getType().isAir()) return;
        slots[idx] = null;
        record.markDirty();
        HashMap<Integer, ItemStack> overflow = viewer.getInventory().addItem(cur.clone());
        if (!overflow.isEmpty()) {
            slots[idx] = overflow.values().iterator().next();
        }
        manager.saveAllAsync();
        viewer.playSound(viewer.getLocation(), Sound.ENTITY_ITEM_PICKUP, 0.65f, 1.2f);
        refresh();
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
