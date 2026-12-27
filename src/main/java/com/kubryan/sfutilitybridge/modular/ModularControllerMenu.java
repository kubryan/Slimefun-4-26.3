package com.kubryan.sfutilitybridge.modular;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import com.kubryan.sfutilitybridge.modular.ModularModels.MachineType;
import com.kubryan.sfutilitybridge.modular.ModularModels.ModularMachineRecord;
import com.kubryan.sfutilitybridge.modular.ModularModels.RecipeMemorySlot;
import com.kubryan.sfutilitybridge.modular.ModularRecipeBridge.IngredientReq;
import com.kubryan.sfutilitybridge.modular.ModularRecipeBridge.ModularRecipe;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 模塊化工業機械 54 格主控台 GUI（多擴充自動組裝線／工業煉金與發酵蒸餾槽共用）：
 * <ul>
 *     <li>總覽結構狀態、綁定倉室統計、能源儲量與當前並行倍數。</li>
 *     <li>內建 9 格配方記憶槽（左鍵開啟圖鑑挑選、右鍵啟停、Shift+右鍵清除、點擊背包成品樣品直接錄製）。</li>
 * </ul>
 */
public final class ModularControllerMenu extends BaseMenu {

    private static final int[] MEMORY_SLOTS = {18, 19, 20, 21, 22, 23, 24, 25, 26};
    private static final int[] GREENHOUSE_SLOTS = {20, 21, 23, 24};
    private static final int SOUL_CORE_GUI_SLOT = 22;
    private static final int WASHER_DIRECT_TOGGLE_SLOT = 22;

    private final ModularMachineryManager manager;
    private final ModularMachineRecord record;
    private final Map<Integer, String> slotActions = new HashMap<>();

    public ModularControllerMenu(
            SFUtilityBridge plugin,
            ModularMachineryManager manager,
            Player viewer,
            ModularMachineRecord record
    ) {
        super(
                plugin,
                viewer,
                "gui.modular-controller",
                switch (record.machineType()) {
                    case ASSEMBLY_LINE -> "&8&l「&b🤖 自動組裝線&8&l」 &8▸ &f模塊化主控台";
                    case ALCHEMY_VAT -> "&8&l「&d⚗ 工業煉金發酵槽&8&l」 &8▸ &f模塊化主控台";
                    case BLAST_FURNACE -> "&8&l「&6🔥 工業電弧高爐&8&l」 &8▸ &f模塊化主控台";
                    case ORE_WASHER -> "&8&l「&3🌊 工業離心洗礦廠&8&l」 &8▸ &f模塊化主控台";
                    case HYDROPONIC_GREENHOUSE -> "&8&l「&a🌱 無塵水培溫室&8&l」 &8▸ &f模塊化主控台";
                    case SOUL_SIMULATOR -> "&8&l「&5👻 電磁靈魂模擬塔&8&l」 &8▸ &f模塊化主控台";
                },
                54
        );
        this.manager = manager;
        this.record = record;
    }

    public ModularMachineRecord getRecord() { return record; }

    private void refresh() {
        inventory.clear();
        setupItems();
    }

    private boolean validateAlive() {
        ModularMachineRecord live = manager.getMachine(record.blockKey());
        if (live == null) {
            viewer.closeInventory();
            return false;
        }
        return true;
    }

    @Override
    protected void setupItems() {
        slotActions.clear();
        ItemStack frame = buildPane(Material.BLACK_STAINED_GLASS_PANE, " ");
        Material accentMat = switch (record.machineType()) {
            case ASSEMBLY_LINE -> Material.CYAN_STAINED_GLASS_PANE;
            case ALCHEMY_VAT -> Material.PURPLE_STAINED_GLASS_PANE;
            case BLAST_FURNACE -> Material.ORANGE_STAINED_GLASS_PANE;
            case ORE_WASHER -> Material.LIGHT_BLUE_STAINED_GLASS_PANE;
            case HYDROPONIC_GREENHOUSE -> Material.LIME_STAINED_GLASS_PANE;
            case SOUL_SIMULATOR -> Material.MAGENTA_STAINED_GLASS_PANE;
        };
        ItemStack accent = buildPane(accentMat, " ");
        for (int i = 0; i < 54; i++) {
            boolean edge = i < 9 || i >= 45;
            inventory.setItem(i, edge ? accent : frame);
        }

        // 槽 4：機台總覽儀表板
        List<String> dash = new ArrayList<>();
        dash.add("&7運行狀態：" + record.status().badge());
        if (record.machineType() == MachineType.ASSEMBLY_LINE) {
            dash.add("&7中央核心：&b" + manager.formatCoreDisplay(record));
        } else if (record.machineType() == MachineType.BLAST_FURNACE) {
            dash.add("&7熱源模式：" + (record.isActiveLavaBoosted()
                    ? "&6&l🔥 岩漿高溫助燃（1.5× 加速中）"
                    : "&e⚡ 純電電弧熔煉（1.0×，可選裝流體倉灌岩漿提速）"));
        } else if (record.machineType() == MachineType.ORE_WASHER) {
            dash.add("&7離心模式：" + (record.isDirectGravelWash()
                    ? "&b🌊 礫石直洗兩段合一（2× 水電，原版複合機率）"
                    : "&3🌊 標準原版濕洗（1× 水電，嚴格忠於原版機率）"));
            dash.add("&7儲水餘量：&b" + manager.getBoundWaterMb(record) + " mB");
        } else if (record.machineType() == MachineType.HYDROPONIC_GREENHOUSE) {
            var plants = manager.collectGreenhousePlants(record);
            dash.add("&7栽培母株：&a" + plants.size() + " / " + ModularModels.GREENHOUSE_MOTHER_SLOTS
                    + " 株 &8｜ &7儲水：&b" + manager.getBoundWaterMb(record) + " mB");
            if (record.isActiveBoneMealBoosted()) {
                dash.add("&7催化狀態：&e✨ 骨粉 1.5× 生長加速中");
            }
        } else if (record.machineType() == MachineType.SOUL_SIMULATOR) {
            var val = ModularPhase2Bridge.validateSoulCoreItem(record.getModuleItem(0), manager.getSoulSimulatorExtraBannedMobs());
            dash.add("&7靈魂核心：" + (val.valid() && val.profile() != null
                    ? "&d" + val.profile().displayName() + " &8[" + val.profile().tier().label() + " · " + val.profile().tier().baseEnergyPerSec() + " J/s]"
                    : "&7尚未裝入滿階 SoulJar 或電動刷怪籠"));
        }
        dash.add("&7綁定倉室："
                + (record.machineType().requiresInputBus() ? "&a輸入 " + record.cachedInputBusCount() + " &8｜ " : "")
                + "&6輸出 " + record.cachedOutputBusCount()
                + " &8｜ &e能源 " + record.cachedEnergyHatchCount()
                + (record.machineType().requiresFluidHatch() || record.cachedFluidHatchCount() > 0
                ? " &8｜ &9流體 " + record.cachedFluidHatchCount() : ""));
        dash.add("&7電網蓄電：&e" + record.cachedEnergyStored() + " &8/ &7" + record.cachedEnergyCapacity()
                + " J &8（上限 " + (record.cachedEnergyMaxInputPerSec() / 20) + " J/t）");
        dash.add("&7並行倍數：&d" + record.cachedParallelMultiplier() + "× &8（非線性熱損係數 ×"
                + ModularModels.computeParallelEnergyFactor(record.cachedParallelMultiplier()) + "）");
        if (record.hasActiveJob()) {
            int pct = record.targetSeconds() > 0
                    ? Math.min(100, (record.progressSeconds() * 100) / record.targetSeconds()) : 0;
            dash.add("&7進行中：&f" + record.activeRecipeName() + " &b(" + record.activeParallel() + "×) &a"
                    + record.progressSeconds() + "/" + record.targetSeconds() + "s (" + pct + "%)");
        }
        dash.add("&7外觀主題：" + record.theme().displayName() + " &8｜ &7朝向：&f" + record.facing().displayName());
        dash.add("&7累計產出：&a" + record.totalCrafted() + " 單位");
        if (record.structureError() != null) {
            dash.add("");
            dash.add("&c⚠ 結構異常：" + record.structureError());
        }
        setBtn(4, "refresh", record.machineType().icon(), "&f&l" + record.machineType().displayName() + " 狀態", dash);

        // 第二排控制按鈕
        setBtn(10, "toggle_enable",
                record.isEnabled() ? Material.LIME_DYE : Material.GRAY_DYE,
                record.isEnabled() ? "&a&l機台運作：開啟中" : "&c&l機台運作：已暫停",
                List.of("&7點擊切換開關機", "&8暫停時不會消耗電力與原料"));

        setBtn(11, "cycle_theme", record.theme().accentBlock(), "&d&l切換 3D 外觀主題 &8(免費)", List.of(
                "&7目前：" + record.theme().displayName(),
                "&8" + record.theme().description(),
                "",
                "&e▸ 點擊即時切換 4 套免費主題"
        ));

        setBtn(12, "rotate_facing", Material.COMPASS, "&b&l旋轉廠房朝向 90°", List.of(
                "&7目前：" + record.facing().displayName(),
                "&7廠房 " + record.machineType().dimensionsLabel() + " 結構需朝該方向延伸",
                "",
                "&e▸ 點擊順時針旋轉 90° 並重新掃描結構"
        ));

        setBtn(14, "diagnose", Material.REDSTONE_TORCH, "&c&l診斷 " + record.machineType().dimensionsLabel() + " 模塊化結構", List.of(
                "&7即時驗證骨架、倉室歸屬衝突與中央腔室",
                "&7若有缺塊將以 &c紅色粒子 &7標記精準座標",
                "",
                "&e▸ 點擊執行結構診斷"
        ));

        setBtn(15, "toggle_sound",
                record.isSoundEnabled() ? Material.NOTE_BLOCK : Material.BARRIER,
                record.isSoundEnabled() ? "&e&l運作音效：開啟" : "&7&l運作音效：靜音",
                List.of("&7點擊切換機械／氣泡音效"));

        setBtn(16, "collect_pending", Material.HOPPER, "&6&l暫存緩衝輸出 &8(" + record.pendingOutputs().size() + ")", List.of(
                "&7當輸出倉滿載時，已完成產物會安全停留在緩衝區",
                "&7絕不吞料或虛空銷毀",
                "",
                record.hasPendingOutputs() ? "&e▸ 點擊直接領取緩衝產物至背包" : "&8目前緩衝區為空"
        ));

        // 第三排（18..26）：依機型呈現「9 格配方記憶槽」或二期專業面板
        if (record.machineType().usesRecipeMemorySlots()) {
            for (int i = 0; i < ModularModels.RECIPE_MEMORY_SLOTS; i++) {
                renderMemorySlot(MEMORY_SLOTS[i], i);
            }
            setBtn(31, "noop", Material.BOOK, "&e&l📖 配方記憶槽使用說明", List.of(
                    "&f▪ 左鍵任一記憶槽 &7→ 開啟圖鑑挑選合法配方",
                    "&f▪ 點擊背包內任一成品 &7→ 快速錄製進第一個空格",
                    "&f▪ 右鍵已設定記憶槽 &7→ 個別啟用／停用該產線",
                    "&f▪ Shift+右鍵記憶槽 &7→ 清除該格配方",
                    "",
                    "&8系統會嚴格驗證核心類型、Slimefun 研究解鎖與等價原料"
            ));
        } else if (record.machineType() == MachineType.ORE_WASHER) {
            renderOreWasherPanel();
        } else if (record.machineType() == MachineType.HYDROPONIC_GREENHOUSE) {
            renderGreenhousePanel();
        } else if (record.machineType() == MachineType.SOUL_SIMULATOR) {
            renderSoulSimulatorPanel();
        }

        setBtn(49, "close", Material.BARRIER, "&c&l關閉介面", List.of("&7點擊關閉主控台"));
    }

    private void renderOreWasherPanel() {
        boolean direct = record.isDirectGravelWash();
        setBtn(WASHER_DIRECT_TOGGLE_SLOT, "toggle_direct_wash",
                direct ? Material.WATER_BUCKET : Material.BUCKET,
                direct ? "&b&l🌊 礫石直洗模式：已開啟" : "&7&l🌊 礫石直洗模式：關閉（單步原版）",
                List.of(
                        "&7關閉：礫石依原版淘金盤機率產出篩礦／燧石／黏土／鐵粒",
                        "&7開啟：礫石命中篩礦時直接接續洗礦出 9 種金屬粉＋石塊",
                        "&e▪ 直洗模式按原版兩段合計收取 &f2× 水量 &e與 &f2× 電費",
                        "",
                        "&a▸ 點擊切換模式"
                ));
        setBtn(31, "noop", Material.BOOK, "&3&l📖 離心洗礦廠運作說明", List.of(
                "&7不需手動設配方！把原料送進「物品輸入倉」並於流體倉灌水即可自動開洗：",
                "&f▪ 篩礦（Sifted Ore） &7→ 隨機 9 種金屬粉 ＋ 石塊（原版機率）",
                "&f▪ 礫石（Gravel） &7→ 原版淘金盤全表（或啟用直洗出粉）",
                "&f▪ 靈魂沙／靈魂土 &7→ 原版地獄淘金盤全表",
                "&8單批基礎耗水 " + manager.getWasherWaterMbPerBatch() + " mB ｜ 基礎電費 "
                        + manager.getWasherBaseEnergyPerSec() + " J/s（支援並行倉擴產）"
        ));
    }

    private void renderGreenhousePanel() {
        for (int i = 0; i < ModularModels.GREENHOUSE_MOTHER_SLOTS; i++) {
            int guiSlot = GREENHOUSE_SLOTS[i];
            ItemStack locked = record.getModuleItem(i);
            if (locked == null || locked.getType().isAir()) {
                setBtn(guiSlot, "noop", Material.LIME_STAINED_GLASS_PANE,
                        "&a栽培母株槽 #" + (i + 1) + " &8[空槽]",
                        List.of(
                                "&7點擊背包內的樹苗、花朵或作物樣品即可鎖定（不消耗母株）",
                                "&a✦ 支援 ExoticGarden／Gastronomicon／FlowerPower／SlimyTreeTaps／原版作物"
                        ));
            } else {
                ModularPhase2Bridge.PlantProfile p = ModularPhase2Bridge.resolvePlantProfile(locked);
                ItemStack icon = locked.clone();
                icon.setAmount(1);
                ItemMeta meta = icon.getItemMeta();
                if (meta != null) {
                    meta.displayName(colorizeItemText("&a✔ 母株 #" + (i + 1) + " &f" + (p != null ? p.displayName() : locked.getType().name())));
                    List<String> lore = new ArrayList<>();
                    if (p != null) {
                        lore.add("&7來源：&f" + p.sourceAddon());
                        lore.add("&7基礎工時：&b" + p.durationSeconds() + "s &8｜ &7單株耗電：&e" + p.energyPerSec() + " J/s");
                        lore.add("&7單批收成：&a" + p.minYield() + "～" + p.maxYield() + " 個"
                                + (p.yieldsSapBonus() ? " &6＋ 順產黏液樹液！" : ""));
                    }
                    lore.add("");
                    lore.add("&e▸ 點擊無損取出母株至背包");
                    meta.lore(lore.stream().map(BaseMenu::colorizeItemText).toList());
                    icon.setItemMeta(meta);
                }
                inventory.setItem(guiSlot, icon);
                slotActions.put(guiSlot, "take_module:" + i);
            }
        }
        setBtn(31, "noop", Material.BOOK, "&a&l📖 無塵水培溫室使用說明", List.of(
                "&f▪ 點擊背包內植物樣品 &7→ 鎖入空母株槽（最多 4 株，不消耗）",
                "&f▪ 同時收成所有已裝母株 &7→ 裝幾株按比例耗幾倍水與電",
                "&f▪ 流體倉必備灌水 &7→ 每株每批耗 " + manager.getGreenhouseWaterMbPerPlant() + " mB 清水",
                "&f▪ 流體倉觸媒槽放骨粉 &7→ 每株耗 1 骨粉享 &e1.5× 生長加速"
        ));
    }

    private void renderSoulSimulatorPanel() {
        ItemStack locked = record.getModuleItem(0);
        if (locked == null || locked.getType().isAir()) {
            setBtn(SOUL_CORE_GUI_SLOT, "noop", Material.PURPLE_STAINED_GLASS_PANE,
                    "&d靈魂核心鎖定槽 &8[尚未裝入]",
                    List.of(
                            "&7點擊背包內的「已集滿 SoulJar 靈魂罐」",
                            "&7或「ElectricSpawners 電動刷怪籠／修復刷怪籠」即可鎖定",
                            "&c▪ 嚴格禁止空罐、破損刷怪籠與 Boss 類生物"
                    ));
        } else {
            var val = ModularPhase2Bridge.validateSoulCoreItem(locked, manager.getSoulSimulatorExtraBannedMobs());
            ItemStack icon = locked.clone();
            icon.setAmount(1);
            ItemMeta meta = icon.getItemMeta();
            if (meta != null) {
                if (val.valid() && val.profile() != null) {
                    var prof = val.profile();
                    meta.displayName(colorizeItemText("&d✔ 已鎖定靈魂核心：&f" + prof.displayName()));
                    meta.lore(List.of(
                            "&7核心類型：&f" + prof.sourceLabel(),
                            "&7危險階級：&e" + prof.tier().label(),
                            "&7基礎電費：&c" + prof.tier().baseEnergyPerSec() + " J/s &8｜ &7基礎週期：&b" + prof.tier().baseDurationSeconds() + "s",
                            "&7模擬產出：&a原版忠實掉落表 ＋ 35% 附產經驗瓶（不吃掠奪加成）",
                            "",
                            "&e▸ 點擊無損取出核心至背包"
                    ).stream().map(BaseMenu::colorizeItemText).toList());
                } else {
                    meta.displayName(colorizeItemText("&c⚠ 無效靈魂核心"));
                    meta.lore(List.of(
                            "&c" + (val.errorMessage() != null ? val.errorMessage() : "無法識別"),
                            "&e▸ 點擊取出至背包"
                    ).stream().map(BaseMenu::colorizeItemText).toList());
                }
                icon.setItemMeta(meta);
            }
            inventory.setItem(SOUL_CORE_GUI_SLOT, icon);
            slotActions.put(SOUL_CORE_GUI_SLOT, "take_module:0");
        }
        setBtn(31, "noop", Material.BOOK, "&5&l📖 電磁靈魂模擬塔使用說明", List.of(
                "&f▪ 點擊背包滿階 SoulJar 或電動刷怪籠 &7→ 鎖入中央模擬槽（不消耗）",
                "&f▪ 按生物危險度分級收高壓電費 &7→ T1 220 / T2 420 / T3 780 / T4 1600 J/s",
                "&f▪ 支援並行控制倉擴產 &7→ 零實體、零卡服、不吃武器掠奪加成",
                "&8拆毀控制器時將 100% 無損退還核心"
        ));
    }

    private void renderMemorySlot(int invSlot, int memIdx) {
        RecipeMemorySlot slot = record.recipeSlots()[memIdx];
        if (slot == null) {
            setBtn(invSlot, "memory:" + memIdx, Material.GRAY_STAINED_GLASS_PANE,
                    "&7配方記憶槽 #" + (memIdx + 1) + " &8[空白]",
                    List.of(
                            "&7尚未綁定自動化配方",
                            "&e▸ 左鍵：開啟圖鑑挑選配方",
                            "&a▸ 或直接點擊背包成品樣品快速錄製"
                    ));
            return;
        }
        ModularRecipe recipe = manager.recipeBridge().getRecipeById(slot.recipeId());
        ItemStack icon = (recipe != null) ? recipe.outputTemplate().clone() : new ItemStack(Material.PAPER);
        icon.setAmount(1);
        ItemMeta meta = icon.getItemMeta();
        if (meta != null) {
            String badge = slot.enabled() ? "&a✔" : "&c✖";
            meta.displayName(colorizeItemText(badge + " &f#" + (memIdx + 1) + " " + slot.displayName()));
            List<String> lore = new ArrayList<>();
            if (recipe == null) {
                lore.add("&c⚠ 此配方目前不存在或已被停用");
            } else {
                boolean allowed = manager.isRecipeAllowedOnMachine(record, recipe);
                lore.add("&7來源：&f" + recipe.categoryLabel() + " &8(" + recipe.sourceAddon() + ")");
                if (!allowed) {
                    lore.add("&c⚠ 與目前中央工作台核心不符（暫不執行）");
                }
                lore.add("&7耗時：&b" + recipe.durationSeconds() + "s &8｜ &7基礎電費：&e" + recipe.energyPerSec() + " J/s");
                if (recipe.requiredFluid() != ModularModels.FluidType.EMPTY && recipe.requiredFluidMb() > 0) {
                    lore.add("&7流體：&9" + recipe.requiredFluid().displayName() + " " + recipe.requiredFluidMb() + " mB");
                }
                if (recipe.requiredCatalystMaterials() != null && !recipe.requiredCatalystMaterials().isEmpty()) {
                    lore.add("&7觸媒槽須備：&e" + recipe.requiredCatalystMaterials().iterator().next().name());
                }
                lore.add("&7原料需求：");
                int shown = 0;
                for (IngredientReq req : recipe.ingredients()) {
                    if (shown++ >= 5) {
                        lore.add(" &8... 等共 " + recipe.ingredients().size() + " 種原料");
                        break;
                    }
                    lore.add(" &8• &f" + req.displayName() + " &7×" + req.amount());
                }
                if (recipe.outputs().size() > 1) {
                    lore.add("&7額外產物：");
                    for (int oi = 1; oi < recipe.outputs().size(); oi++) {
                        ItemStack extra = recipe.outputs().get(oi);
                        lore.add(" &8• &a" + ModularRecipeBridge.friendlyItemName(extra) + " &7×" + extra.getAmount());
                    }
                }
            }
            lore.add("");
            lore.add("&e▸ 左鍵：更換此格配方");
            lore.add("&b▸ 右鍵：切換 " + (slot.enabled() ? "&c停用" : "&a啟用"));
            lore.add("&c▸ Shift+右鍵：清除此格");
            meta.lore(lore.stream().map(BaseMenu::colorizeItemText).toList());
            icon.setItemMeta(meta);
        }
        inventory.setItem(invSlot, icon);
        slotActions.put(invSlot, "memory:" + memIdx);
    }

    @Override
    public void handleClick(InventoryClickEvent event) {
        if (!validateAlive()) return;
        String action = slotActions.get(event.getRawSlot());
        if (action == null || "noop".equals(action)) return;

        switch (action) {
            case "refresh" -> {
                World w = Bukkit.getWorld(record.worldName());
                if (w != null) manager.revalidateMachine(record, w.getBlockAt(record.x(), record.y(), record.z()));
                playClickSound(viewer);
                refresh();
            }
            case "toggle_enable" -> {
                record.setEnabled(!record.isEnabled());
                manager.saveAllAsync();
                playClickSound(viewer);
                refresh();
            }
            case "cycle_theme" -> {
                record.setTheme(record.theme().next());
                manager.saveAllAsync();
                playClickSound(viewer);
                refresh();
            }
            case "rotate_facing" -> {
                record.setFacing(record.facing().nextClockwise());
                World w = Bukkit.getWorld(record.worldName());
                if (w != null) manager.revalidateMachine(record, w.getBlockAt(record.x(), record.y(), record.z()));
                manager.saveAllAsync();
                playClickSound(viewer);
                refresh();
            }
            case "diagnose" -> {
                manager.showStructureDiagnostics(viewer, record);
                refresh();
            }
            case "toggle_sound" -> {
                record.setSoundEnabled(!record.isSoundEnabled());
                manager.saveAllAsync();
                playClickSound(viewer);
                refresh();
            }
            case "collect_pending" -> {
                if (!record.hasPendingOutputs()) {
                    playErrorSound(viewer);
                    return;
                }
                List<ItemStack> remaining = new ArrayList<>();
                int moved = 0;
                for (ItemStack item : record.pendingOutputs()) {
                    HashMap<Integer, ItemStack> ov = viewer.getInventory().addItem(item.clone());
                    if (ov.isEmpty()) {
                        moved += item.getAmount();
                    } else {
                        remaining.addAll(ov.values());
                    }
                }
                record.pendingOutputs().clear();
                record.pendingOutputs().addAll(remaining);
                record.markDirty();
                manager.saveAllAsync();
                if (moved > 0) {
                    playSuccessSound(viewer);
                    viewer.sendActionBar(colorizeItemText("&a已領取 " + moved + " 個暫存成品"));
                } else {
                    playErrorSound(viewer);
                }
                refresh();
            }
            case "toggle_direct_wash" -> {
                record.setDirectGravelWash(!record.isDirectGravelWash());
                manager.saveAllAsync();
                playClickSound(viewer);
                refresh();
            }
            case "close" -> viewer.closeInventory();
            default -> {
                if (action.startsWith("memory:")) {
                    int idx = Integer.parseInt(action.substring("memory:".length()));
                    handleMemorySlotClick(idx, event.getClick());
                } else if (action.startsWith("take_module:")) {
                    int idx = Integer.parseInt(action.substring("take_module:".length()));
                    if (manager.retrieveModuleItemToPlayer(viewer, record, idx)) {
                        playSuccessSound(viewer);
                        refresh();
                    } else {
                        playErrorSound(viewer);
                    }
                }
            }
        }
    }

    private void handleMemorySlotClick(int idx, ClickType click) {
        RecipeMemorySlot existing = record.recipeSlots()[idx];
        if (click == ClickType.SHIFT_RIGHT && existing != null) {
            record.setRecipeSlot(idx, null);
            manager.saveAllAsync();
            playClickSound(viewer);
            refresh();
            return;
        }
        if (click == ClickType.RIGHT && existing != null) {
            record.setRecipeSlot(idx, existing.withEnabled(!existing.enabled()));
            manager.saveAllAsync();
            playClickSound(viewer);
            refresh();
            return;
        }
        playClickSound(viewer);
        new ModularRecipePickerMenu(plugin, manager, viewer, record, idx, 0, null).open();
    }

    @Override
    public void handleBottomClick(InventoryClickEvent event) {
        if (!validateAlive()) return;
        ItemStack clicked = event.getCurrentItem();
        if (clicked == null || clicked.getType().isAir()) return;

        if (record.machineType() == MachineType.HYDROPONIC_GREENHOUSE
                || record.machineType() == MachineType.SOUL_SIMULATOR) {
            if (manager.tryLockModuleItemFromPlayer(viewer, record, clicked)) {
                playSuccessSound(viewer);
                refresh();
            } else {
                playErrorSound(viewer);
            }
            return;
        }
        if (!record.machineType().usesRecipeMemorySlots()) {
            return;
        }

        int emptyIdx = -1;
        for (int i = 0; i < ModularModels.RECIPE_MEMORY_SLOTS; i++) {
            if (record.recipeSlots()[i] == null) {
                emptyIdx = i;
                break;
            }
        }
        if (emptyIdx < 0) {
            viewer.sendActionBar(colorizeItemText("&c9 格配方記憶槽已滿，請先 Shift+右鍵清除其中一格。"));
            playErrorSound(viewer);
            return;
        }

        ModularRecipe found = manager.recipeBridge().findRecipeByOutputSample(
                record.machineType(),
                record.detectedCoreKind(),
                record.detectedAddonCoreId(),
                clicked
        );
        if (found == null) {
            viewer.sendActionBar(colorizeItemText("&c此物品無法在當前核心自動化（請確認工作台類型或點圖鑑瀏覽）。"));
            playErrorSound(viewer);
            return;
        }

        boolean enforce = manager.isEnforceResearchFor(record.machineType());
        if (!manager.recipeBridge().isResearchUnlocked(viewer, found, enforce)) {
            viewer.sendActionBar(colorizeItemText("&c尚未解鎖「" + found.displayName() + "」的 Slimefun 研究！"));
            playErrorSound(viewer);
            return;
        }

        record.setRecipeSlot(emptyIdx, new RecipeMemorySlot(found.recipeId(), found.displayName(), found.outputToken(), true));
        manager.saveAllAsync();
        playSuccessSound(viewer);
        viewer.sendActionBar(colorizeItemText("&a✓ 已將「&f" + found.displayName() + "&a」錄製至記憶槽 #" + (emptyIdx + 1)));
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
