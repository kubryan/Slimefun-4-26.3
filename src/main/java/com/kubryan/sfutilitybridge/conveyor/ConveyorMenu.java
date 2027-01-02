package com.kubryan.sfutilitybridge.conveyor;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.conveyor.ConveyorModels.BeltSpeed;
import com.kubryan.sfutilitybridge.conveyor.ConveyorModels.BeltVisualState;
import com.kubryan.sfutilitybridge.conveyor.ConveyorModels.ConveyorBelt;
import com.kubryan.sfutilitybridge.conveyor.ConveyorModels.OpResult;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import com.kubryan.sfutilitybridge.gui.MainMenu;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * Java 版視覺輸送帶總覽清單與單條控制台 GUI：
 * <ul>
 *     <li>支援總覽模式（斷線條目置頂標紅＋一鍵清理確認）與單條設定面板（偵測模式／4 套外觀／3 段速度／暫停／高亮／二次確認刪除）。</li>
 *     <li>若由既有 INPUT 端點開啟，同步提供「＋ 以此起點建立新輸送帶」按鈕。</li>
 *     <li>嚴格過濾 Q／數字鍵／F 鍵誤觸與快速連點。</li>
 * </ul>
 */
public final class ConveyorMenu extends BaseMenu {

    private static final int[] LIST_SLOTS = {
            10, 11, 12, 13, 14, 15, 16,
            19, 20, 21, 22, 23, 24, 25,
            28, 29, 30, 31, 32, 33, 34,
            37, 38, 39, 40, 41, 42, 43
    };
    private static final long CLICK_DEBOUNCE_MS = 180L;

    private final ConveyorManager manager;
    @Nullable
    private String selectedBeltId;
    @Nullable
    private final List<ConveyorBelt> filteredEndpointBelts;
    @Nullable
    private final Block endpointInputBlock;

    private int page = 0;
    private boolean confirmingDelete = false;
    private boolean confirmingBulkCleanup = false;
    private long lastClickMs = 0L;
    private final Map<Integer, String> slotBeltIds = new HashMap<>();

    /** 開啟個人視覺輸送帶總覽清單 */
    public ConveyorMenu(SFUtilityBridge plugin, Player viewer, ConveyorManager manager) {
        super(plugin, viewer, null, "&8&lSFU 終端 &7| &6&l視覺輸送帶控制台", 54);
        this.manager = manager;
        this.selectedBeltId = null;
        this.filteredEndpointBelts = null;
        this.endpointInputBlock = null;
    }

    /** 開啟指定單條輸送帶設定面板 */
    public ConveyorMenu(
            SFUtilityBridge plugin,
            Player viewer,
            ConveyorManager manager,
            String beltId,
            @Nullable Block endpointInputBlock
    ) {
        super(plugin, viewer, null, "&8&lSFU 終端 &7| &6&l視覺輸送帶設定", 54);
        this.manager = manager;
        this.selectedBeltId = beltId;
        this.filteredEndpointBelts = null;
        this.endpointInputBlock = endpointInputBlock;
    }

    /** 開啟指定端點關聯輸送帶清單（1 對多分流／多對 1 匯流情境） */
    public ConveyorMenu(
            SFUtilityBridge plugin,
            Player viewer,
            ConveyorManager manager,
            List<ConveyorBelt> endpointBelts,
            @Nullable Block endpointInputBlock
    ) {
        super(plugin, viewer, null, "&8&lSFU 終端 &7| &6&l端點輸送帶清單", 54);
        this.manager = manager;
        this.selectedBeltId = null;
        this.filteredEndpointBelts = List.copyOf(endpointBelts);
        this.endpointInputBlock = endpointInputBlock;
    }

    @Override
    protected void setupItems() {
        slotBeltIds.clear();
        fillBorder();

        if (selectedBeltId != null) {
            setupDetailView();
        } else {
            setupListView();
        }
    }

    private void setupListView() {
        List<ConveyorBelt> belts = (filteredEndpointBelts != null)
                ? filteredEndpointBelts.stream()
                        .map(b -> manager.getRepository().getById(b.id()).orElse(null))
                        .filter(java.util.Objects::nonNull)
                        .toList()
                : manager.listPlayerBeltsSorted(viewer);

        int pageSize = LIST_SLOTS.length;
        int totalPages = Math.max(1, (int) Math.ceil(belts.size() / (double) pageSize));
        page = Math.max(0, Math.min(page, totalPages - 1));

        // 頂部資訊格（Slot 4）
        int ownedCount = manager.getRepository().countByOwner(viewer.getUniqueId());
        int maxAllowed = manager.getConfig().maxPerPlayer();
        boolean bypass = viewer.isOp() || viewer.hasPermission(ConveyorManager.BYPASS_PERMISSION);
        int disconnectedCount = manager.countDisconnectedFor(viewer.getUniqueId());
        inventory.setItem(4, makeItem(
                Material.POLISHED_DEEPSLATE_SLAB,
                "&6&l視覺輸送帶總覽 &7(" + ownedCount + "/" + (bypass ? "∞" : maxAllowed) + ")",
                List.of(
                        "&7純 Slimefun CargoNet 3D 視覺輸送帶（100% 只讀不碰物品）",
                        "&7槽型磨製深板岩台階＋兩側切製銅條＋頻道色環機匣",
                        "",
                        "&7物流斷線條目：" + (disconnectedCount > 0 ? "&c" + disconnectedCount + " 條（已置頂標紅）" : "&a0 條"),
                        "&8※ 已知限制：同材質同光澤之細部附魔／PDC 差異視覺合併顯示"
                ),
                true
        ));

        if (belts.isEmpty()) {
            inventory.setItem(22, makeItem(
                    Material.BARRIER,
                    "&7尚未建立任何視覺輸送帶",
                    List.of(
                            "&7請於黏液指南「漏斗與搬家物流」合成 &6視覺輸送帶捲",
                            "&7再依序右鍵同網同頻道的 &e輸入節點 → 中繼節點 → 輸出節點",
                            "&8（工具可重複使用、不消耗）"
                    ),
                    false
            ));
        } else {
            int start = page * pageSize;
            int end = Math.min(belts.size(), start + pageSize);
            for (int i = start; i < end; i++) {
                ConveyorBelt belt = belts.get(i);
                int slot = LIST_SLOTS[i - start];
                inventory.setItem(slot, buildBeltSummaryItem(belt));
                slotBeltIds.put(slot, belt.id());
                slotActions.put(slot, "open_belt");
            }
        }

        // 底部功能列
        // Slot 45：上一頁 / 返回主選單
        if (page > 0) {
            placeAction(45, "prev_page", Material.ARROW, "&e◀ 上一頁", List.of("&7第 " + page + " / " + totalPages + " 頁"));
        } else {
            placeAction(45, "back_main", Material.OAK_DOOR, "&e◀ 返回主選單", List.of("&7回到「黏液科技」分類頁籤"));
        }

        // Slot 47：個人觀看視覺輸送帶開關（/conveyor toggle）
        boolean visible = manager.isVisibleFor(viewer);
        placeAction(
                47,
                "toggle_personal_view",
                visible ? Material.ENDER_EYE : Material.ENDER_PEARL,
                (visible ? "&a&l個人輸送帶動畫：顯示中" : "&7&l個人輸送帶動畫：已隱藏"),
                List.of(
                        "&7僅影響你自己的畫面顯示（可隨時用 /conveyor toggle 切換）",
                        "&7已同步保存至「個人功能總控面板」",
                        "",
                        visible ? "&e▸ 點擊隱藏所有視覺輸送帶" : "&e▸ 點擊恢復顯示視覺輸送帶"
                )
        );

        // Slot 49：若從 INPUT 端點進入，提供「＋ 以此起點建立新輸送帶」
        if (endpointInputBlock != null) {
            placeAction(
                    49,
                    "start_new_from_input",
                    Material.EMERALD,
                    "&a&l＋ 以此起點建立新輸送帶",
                    List.of(
                            "&7起點座標：&f" + endpointInputBlock.getX() + ", "
                                    + endpointInputBlock.getY() + ", " + endpointInputBlock.getZ(),
                            "&7支援 1 對多分流至其他同網同頻道輸出節點",
                            "",
                            "&e▸ 點擊開始鋪設新輸送帶"
                    )
            );
        }

        // Slot 51：一鍵清理全部斷線條目（若有斷線）
        if (disconnectedCount > 0 && filteredEndpointBelts == null) {
            if (confirmingBulkCleanup) {
                placeAction(
                        51,
                        "bulk_cleanup_confirm",
                        Material.REDSTONE_BLOCK,
                        "&c&l⚠ 再次點擊確認清理 " + disconnectedCount + " 條斷線條目",
                        List.of(
                                "&7將移除你名下所有狀態為「&c物流斷線&7」的輸送帶紀錄",
                                "&a絕不會影響任何真實方塊、Slimefun 節點或箱子物品",
                                "",
                                "&c▸ 立即點擊確認清理"
                        )
                );
            } else {
                placeAction(
                        51,
                        "bulk_cleanup_arm",
                        Material.TNT_MINECART,
                        "&c&l一鍵清理斷線條目 &7(" + disconnectedCount + " 條)",
                        List.of(
                                "&7清除已拆除或斷網的視覺輸送帶紀錄以釋放額度",
                                "&8需二次點擊確認，避免誤刪",
                                "",
                                "&e▸ 點擊進入清理確認"
                        )
                );
            }
        }

        // Slot 53：下一頁 / 關閉
        if (page < totalPages - 1) {
            placeAction(53, "next_page", Material.ARROW, "&e下一頁 ▶", List.of("&7第 " + (page + 2) + " / " + totalPages + " 頁"));
        } else {
            placeAction(53, "close", Material.BARRIER, "&c關閉介面", List.of("&7點擊關閉控制台"));
        }
    }

    private void setupDetailView() {
        Optional<ConveyorBelt> opt = manager.getRepository().getById(selectedBeltId);
        if (opt.isEmpty()) {
            selectedBeltId = null;
            confirmingDelete = false;
            setupListView();
            return;
        }
        ConveyorBelt belt = opt.get();
        BeltVisualState state = manager.getState(belt.id());
        int flow1m = manager.getRecentMinuteFlow(belt.id());
        double length = manager.getBeltLength(belt);

        // 頂部總覽卡片（Slot 4）
        inventory.setItem(4, buildBeltSummaryItem(belt));

        // Slot 20：切換偵測模式
        placeAction(
                20,
                "cycle_detect_mode",
                Material.COMPARATOR,
                "&b&l偵測模式：&f" + belt.detectMode().displayName(),
                List.of(
                        "&7" + belt.detectMode().description(),
                        "",
                        "&8模式循環：雙端交叉驗證 → 僅監聽來源 → 僅監聽目標",
                        "&e▸ 點擊切換下一個模式"
                )
        );

        // Slot 22：切換外觀主題（4 套）
        Material themeIcon = resolveMaterial(belt.theme().iconMaterial(), Material.POLISHED_DEEPSLATE_SLAB);
        placeAction(
                22,
                "cycle_theme",
                themeIcon,
                "&6&l外觀主題：&f" + belt.theme().displayName(),
                List.of(
                        "&7" + belt.theme().description(),
                        "",
                        "&84 套主題可即時切換，無須重新鋪設",
                        "&e▸ 點擊切換下一套外觀"
                )
        );

        // Slot 24：切換滑動速度（3 段）
        BeltSpeed speed = BeltSpeed.nearest(belt.speedBlocksPerSec());
        placeAction(
                24,
                "cycle_speed",
                Material.SUGAR,
                "&e&l滑動速度：&f" + speed.label(),
                List.of(
                        "&7僅影響 3D 物品與橫紋滑動視覺速度",
                        "&8絕不改變 Slimefun 原生物流真實傳輸速率",
                        "",
                        "&e▸ 點擊切換慢速／標準／高速"
                )
        );

        // Slot 29：暫停／啟用
        placeAction(
                29,
                "toggle_enabled",
                belt.enabled() ? Material.LIME_DYE : Material.GRAY_DYE,
                belt.enabled() ? "&a&l狀態開關：啟用中" : "&e&l狀態開關：已暫停",
                List.of(
                        "&7目前即時狀態：" + state.legacyColor() + state.label(),
                        "&7全長：&f" + String.format(Locale.ROOT, "%.1f", length) + " 格 §8｜ &7近 1 分鐘流量：&b" + flow1m,
                        "",
                        belt.enabled() ? "&e▸ 點擊暫停此輸送帶" : "&a▸ 點擊恢復運作"
                )
        );

        // Slot 31：5 秒粒子高亮節點
        placeAction(
                31,
                "highlight_nodes",
                Material.GLOWSTONE_DUST,
                "&d&l高亮標示節點（5 秒）",
                List.of(
                        "&7於起點（綠）、中繼轉角（電火花）與終點（終界光點）",
                        "&7顯示 5 秒專屬粒子提示，方便檢修位置",
                        "",
                        "&e▸ 點擊發送高亮粒子"
                )
        );

        // Slot 33：刪除輸送帶（二次確認）
        if (confirmingDelete) {
            placeAction(
                    33,
                    "delete_confirm",
                    Material.REDSTONE_BLOCK,
                    "&c&l⚠ 再次點擊確認刪除此輸送帶",
                    List.of(
                            "&7刪除僅移除 3D 視覺覆蓋層與資料庫紀錄",
                            "&a絕不會影響原本的 Slimefun 物流節點與箱子物品",
                            "",
                            "&c▸ 立即點擊確認刪除"
                    )
            );
        } else {
            placeAction(
                    33,
                    "delete_arm",
                    Material.TNT,
                    "&c&l刪除此輸送帶",
                    List.of(
                            "&7刪除絕不會影響原本的 Slimefun 物流節點與容器",
                            "&8需二次點擊確認，避免誤刪",
                            "",
                            "&e▸ 點擊進入刪除確認"
                    )
            );
        }

        // 底部列
        placeAction(45, "back_list", Material.ARROW, "&e◀ 返回輸送帶清單", List.of("&7回到總覽清單"));

        if (endpointInputBlock != null) {
            placeAction(
                    49,
                    "start_new_from_input",
                    Material.EMERALD,
                    "&a&l＋ 以此起點建立新輸送帶",
                    List.of(
                            "&7保留本條輸送帶，並從同一輸入節點拉出分流新線",
                            "",
                            "&e▸ 點擊開始鋪設新輸送帶"
                    )
            );
        }

        placeAction(53, "close", Material.BARRIER, "&c關閉介面", List.of("&7點擊關閉控制台"));
    }

    private ItemStack buildBeltSummaryItem(ConveyorBelt belt) {
        BeltVisualState state = manager.getState(belt.id());
        int flow1m = manager.getRecentMinuteFlow(belt.id());
        double length = manager.getBeltLength(belt);

        Material mat = switch (state) {
            case CARGO_DISCONNECTED -> Material.RED_CONCRETE;
            case BUDGET_DEGRADED -> Material.ORANGE_CONCRETE;
            case PAUSED -> Material.GRAY_CONCRETE;
            default -> resolveMaterial(ConveyorModels.channelWoolMaterialName(belt.cargoFrequency()), Material.WHITE_WOOL);
        };

        String titlePrefix = (state == BeltVisualState.CARGO_DISCONNECTED) ? "&c&l[斷線] " : "&6&l";
        List<String> lore = new ArrayList<>();
        lore.add("&7狀態：" + state.legacyColor() + state.label());
        lore.add("&7頻道：&b#" + belt.cargoFrequency() + "（" + ConveyorModels.channelColorLabel(belt.cargoFrequency()) + "）");
        lore.add("&7起點：&f" + belt.inputNode().formatShort());
        lore.add("&7終點：&f" + belt.outputNode().formatShort());
        lore.add("&7中繼轉角：&f" + belt.relayNodes().size() + " 個 &8｜ &7全長：&f" + String.format(Locale.ROOT, "%.1f", length) + " 格");
        lore.add("&7偵測模式：&f" + belt.detectMode().displayName());
        lore.add("&7外觀主題：&f" + belt.theme().displayName() + " &8｜ &7速度：&f" + BeltSpeed.nearest(belt.speedBlocksPerSec()).blocksPerSec() + " 格/秒");
        lore.add("&7近 1 分鐘偵測傳輸：&b" + flow1m + " 件");
        if (state == BeltVisualState.BUDGET_DEGRADED) {
            lore.add("&6⚠ 全服活躍上限觸發：暫降級僅顯示底板（有流量時自動恢復）");
        } else if (state == BeltVisualState.CARGO_DISCONNECTED) {
            lore.add("&c⚠ 節點已拆除、斷網或改頻道，修復後自動恢復或可直接刪除");
        }
        if (selectedBeltId == null) {
            lore.add("");
            lore.add("&e▸ 點擊開啟單條設定面板");
        }

        return makeItem(mat, titlePrefix + "輸送帶 #" + belt.cargoFrequency() + " (" + belt.worldName() + ")",
                lore, state == BeltVisualState.ACTIVE);
    }

    @Override
    public void handleClick(InventoryClickEvent event) {
        event.setCancelled(true);
        if (event.getRawSlot() < 0 || event.getRawSlot() >= inventory.getSize()) {
            return;
        }
        // 嚴格過濾 Q、數字鍵、F 鍵、Shift 連點等誤觸
        ClickType click = event.getClick();
        if (click == ClickType.DROP || click == ClickType.CONTROL_DROP
                || click == ClickType.NUMBER_KEY || click == ClickType.SWAP_OFFHAND
                || click == ClickType.DOUBLE_CLICK) {
            return;
        }
        long now = System.currentTimeMillis();
        if ((now - lastClickMs) < CLICK_DEBOUNCE_MS) {
            return;
        }
        lastClickMs = now;

        int slot = event.getRawSlot();
        String action = slotActions.get(slot);
        if (action == null) {
            return;
        }

        switch (action) {
            case "open_belt" -> {
                String beltId = slotBeltIds.get(slot);
                if (beltId != null) {
                    this.selectedBeltId = beltId;
                    this.confirmingDelete = false;
                    this.confirmingBulkCleanup = false;
                    playClick();
                    open();
                }
            }
            case "prev_page" -> {
                page = Math.max(0, page - 1);
                confirmingBulkCleanup = false;
                playClick();
                open();
            }
            case "next_page" -> {
                page++;
                confirmingBulkCleanup = false;
                playClick();
                open();
            }
            case "back_main" -> {
                playClick();
                new MainMenu(plugin, viewer, MainMenu.Category.SLIMEFUN).open();
            }
            case "back_list" -> {
                selectedBeltId = null;
                confirmingDelete = false;
                playClick();
                open();
            }
            case "close" -> {
                playClick();
                viewer.closeInventory();
            }
            case "toggle_personal_view" -> {
                boolean nowVisible = manager.toggleVisibleFor(viewer);
                viewer.sendMessage(colorizeItemText(nowVisible
                        ? "&a[視覺輸送帶] 已開啟個人視覺輸送帶動畫顯示。"
                        : "&e[視覺輸送帶] 已隱藏個人視覺輸送帶動畫（可隨時用 /conveyor toggle 恢復）。"));
                playClick();
                open();
            }
            case "start_new_from_input" -> {
                if (endpointInputBlock != null) {
                    viewer.closeInventory();
                    OpResult<ConveyorManager.PlacementSession> res = manager.beginSessionAtInput(viewer, endpointInputBlock);
                    viewer.sendMessage(colorizeItemText((res.success() ? "&a" : "&c") + "[視覺輸送帶] " + res.message()));
                }
            }
            case "bulk_cleanup_arm" -> {
                confirmingBulkCleanup = true;
                playClick();
                open();
            }
            case "bulk_cleanup_confirm" -> {
                confirmingBulkCleanup = false;
                int cleaned = manager.cleanupDisconnectedForPlayer(viewer);
                viewer.sendMessage(colorizeItemText("&a[視覺輸送帶] 已清理 " + cleaned + " 條物流斷線紀錄（不影響真實方塊與物品）。"));
                viewer.playSound(viewer.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.7f, 1.2f);
                open();
            }
            case "cycle_detect_mode" -> {
                if (selectedBeltId != null) {
                    OpResult<ConveyorBelt> res = manager.cycleDetectMode(viewer, selectedBeltId);
                    notifyResult(res);
                    confirmingDelete = false;
                    open();
                }
            }
            case "cycle_theme" -> {
                if (selectedBeltId != null) {
                    OpResult<ConveyorBelt> res = manager.cycleTheme(viewer, selectedBeltId);
                    notifyResult(res);
                    confirmingDelete = false;
                    open();
                }
            }
            case "cycle_speed" -> {
                if (selectedBeltId != null) {
                    OpResult<ConveyorBelt> res = manager.cycleSpeed(viewer, selectedBeltId);
                    notifyResult(res);
                    confirmingDelete = false;
                    open();
                }
            }
            case "toggle_enabled" -> {
                if (selectedBeltId != null) {
                    OpResult<ConveyorBelt> res = manager.toggleBeltEnabled(viewer, selectedBeltId);
                    notifyResult(res);
                    confirmingDelete = false;
                    open();
                }
            }
            case "highlight_nodes" -> {
                if (selectedBeltId != null) {
                    manager.getRepository().getById(selectedBeltId).ifPresent(belt -> {
                        manager.getRenderer().highlightBelt(viewer, belt);
                        viewer.sendMessage(colorizeItemText("&d[視覺輸送帶] 已發送 5 秒節點粒子高亮提示。"));
                    });
                    playClick();
                }
            }
            case "delete_arm" -> {
                confirmingDelete = true;
                playClick();
                open();
            }
            case "delete_confirm" -> {
                if (selectedBeltId != null) {
                    OpResult<ConveyorBelt> res = manager.deleteBelt(viewer, selectedBeltId);
                    notifyResult(res);
                    confirmingDelete = false;
                    selectedBeltId = null;
                    open();
                }
            }
            default -> {
            }
        }
    }

    private void notifyResult(OpResult<?> res) {
        if (res.success()) {
            playClick();
        } else {
            playErrorSound(viewer);
            viewer.sendMessage(colorizeItemText("&c[視覺輸送帶] " + res.message()));
        }
    }

    private void playClick() {
        viewer.playSound(viewer.getLocation(), Sound.UI_BUTTON_CLICK, 0.5f, 1.2f);
    }

    private void placeAction(int slot, String actionKey, Material mat, String name, List<String> lore) {
        inventory.setItem(slot, makeItem(mat, name, lore, false));
        slotActions.put(slot, actionKey);
    }

    private void fillBorder() {
        ItemStack pane = makeItem(Material.BLACK_STAINED_GLASS_PANE, "&8 ", List.of(), false);
        for (int i = 0; i < 54; i++) {
            int row = i / 9;
            int col = i % 9;
            if (row == 0 || row == 5 || col == 0 || col == 8) {
                inventory.setItem(i, pane);
            }
        }
    }

    private static ItemStack makeItem(Material mat, String name, List<String> loreLines, boolean glint) {
        ItemStack item = new ItemStack(mat);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.displayName(colorizeItemText(name));
            if (loreLines != null && !loreLines.isEmpty()) {
                List<net.kyori.adventure.text.Component> lore = new ArrayList<>(loreLines.size());
                for (String line : loreLines) {
                    lore.add(colorizeItemText(line));
                }
                meta.lore(lore);
            }
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
            if (glint) {
                meta.setEnchantmentGlintOverride(true);
            }
            item.setItemMeta(meta);
        }
        return item;
    }

    private static Material resolveMaterial(String name, Material fallback) {
        Material m = Material.matchMaterial(name);
        return m != null ? m : fallback;
    }
}
