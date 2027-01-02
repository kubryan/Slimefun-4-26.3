package com.kubryan.sfutilitybridge.chunkdestroyer;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.chunkdestroyer.ChunkDestroyerModels.DestroyerMachine;
import com.kubryan.sfutilitybridge.chunkdestroyer.ChunkDestroyerModels.FilterMode;
import com.kubryan.sfutilitybridge.chunkdestroyer.ChunkDestroyerModels.MiningMode;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import com.kubryan.sfutilitybridge.gui.GuiTheme;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 區塊破壞器 Java 54 格雙色鑲框控制台（內建「主控制台＋27 格輸出槽」與「T4+ 自訂過濾名單」雙視圖）。
 */
public final class ChunkDestroyerMenu extends BaseMenu {

    private static final int[] FILTER_GRID_SLOTS = {
            10, 11, 12, 13, 14, 15, 16,
            19, 20, 21, 22, 23, 24, 25,
            29, 30, 31, 32
    };

    private final ChunkDestroyerManager manager;
    private final String blockKey;
    private boolean filterView;
    private boolean confirmReset;
    private long confirmClearFilterUntil;
    private final List<Material> displayedFilterList = new ArrayList<>();

    public ChunkDestroyerMenu(SFUtilityBridge plugin, ChunkDestroyerManager manager, Player viewer, String blockKey) {
        this(plugin, manager, viewer, blockKey, false);
    }

    public ChunkDestroyerMenu(
            SFUtilityBridge plugin,
            ChunkDestroyerManager manager,
            Player viewer,
            String blockKey,
            boolean filterView
    ) {
        super(
                plugin,
                viewer,
                "gui.chunk-destroyer",
                resolveMenuTitle(manager, blockKey, filterView),
                54
        );
        this.manager = manager;
        this.blockKey = blockKey;
        this.filterView = filterView;
    }

    private static String resolveMenuTitle(ChunkDestroyerManager mgr, String key, boolean filterView) {
        DestroyerMachine m = mgr.getMachine(key);
        if (m == null) {
            return "&8&lSFU 終端 &7| &c&l區塊破壞器";
        }
        String prefix = "&8&lSFU 終端 &7| " + m.tier().coreDisplayName();
        return filterView ? prefix + " &7· &d&l過濾名單" : prefix + " &7· &b&l控制台";
    }

    @Override
    protected void setupItems() {
        DestroyerMachine m = manager.getMachine(blockKey);
        if (m == null) {
            ItemStack missing = buildIcon(Material.BARRIER, "&c機器已不存在", List.of("&7該區塊破壞器核心已被移除"), false);
            inventory.setItem(22, missing);
            return;
        }
        if (filterView && m.tier().supportsCustomFilter()) {
            renderFilterView(m);
        } else {
            filterView = false;
            renderMainConsole(m);
        }
    }

    private void renderMainConsole(DestroyerMachine m) {
        GuiTheme theme = GuiTheme.readFor(plugin, viewer);
        ItemStack bezel = theme.createBezelPane();
        ItemStack divider = theme.createTopDividerPane(Material.CYAN_STAINED_GLASS_PANE);

        for (int i = 0; i < 9; i++) {
            inventory.setItem(i, bezel);
        }
        for (int i = 36; i <= 44; i++) {
            inventory.setItem(i, divider);
        }
        for (int i = 45; i < 54; i++) {
            inventory.setItem(i, bezel);
        }

        ChunkDestroyerTier tier = m.tier();
        World w = Bukkit.getWorld(m.worldName());
        String rigErr = (w != null && w.isChunkLoaded(m.chunkX(), m.chunkZ()))
                ? ChunkDestroyerStructure.validateLiveRig(w.getBlockAt(m.x(), m.y(), m.z()), tier)
                : null;
        int charge = manager.getCurrentEnergy(m);
        int cap = manager.getCapacity(tier);
        int costPerBlock = manager.getEnergyPerBlock(tier);
        int speedPerSec = manager.getBlocksPerBatch(tier) * 2;

        // Slot 0: 狀態總覽
        List<String> infoLore = new ArrayList<>();
        infoLore.add("&7狀態：" + m.status().badge());
        infoLore.add("&7結構：" + (rigErr == null ? "&a✔ 5×5×4 龍門完整" : "&c✘ " + rigErr));
        infoLore.add("&7區塊：&fChunk (" + m.chunkX() + ", " + m.chunkZ() + ") &8(固定 1×1)");
        infoLore.add("&7範圍：&eY = " + m.yMax() + " → " + m.yMin() + " &8｜ &7目前層：&bY = " + m.cursor().y());
        infoLore.add("&7進度：&a" + String.format(Locale.ROOT, "%.1f%%", m.progressPercent())
                + " &8｜ &7累計開採：&f" + String.format(Locale.ROOT, "%,d", m.totalMined()) + " 格");
        infoLore.add("&7速率：&e" + speedPerSec + " 格/秒 &8｜ &7耗電：&b" + costPerBlock + " J/格");
        infoLore.add("&7電量：&b" + String.format(Locale.ROOT, "%,d", charge) + " &7/ &f" + String.format(Locale.ROOT, "%,d", cap) + " J");
        if (tier.supportsSelfChunkLoading()) {
            infoLore.add("&3✦ T5 內建本區塊自動加載：" + (m.isChunkTicketHeld() ? "&a運作中" : "&7待命"));
        }
        inventory.setItem(0, buildIcon(tier.pillarMaterial(), tier.coreDisplayName(), infoLore, m.isRunning()));

        // Slot 2: 啟動 / 暫停
        inventory.setItem(2, buildIcon(
                m.isRunning() ? Material.REDSTONE_BLOCK : Material.EMERALD_BLOCK,
                m.isRunning() ? "&c&l⏸ 暫停機器" : "&a&l▶ 啟動區塊破壞器",
                List.of(
                        m.isRunning() ? "&7目前運轉中，點擊安全暫停並收回活塞" : "&7點擊驗證 5×5×4 結構並從斷點繼續開採",
                        "&8每人同時運行上限：" + manager.countRunningMachines(m.ownerUuid()) + " / " + manager.getMaxRunningPerPlayer() + " 台"
                ),
                true
        ));
        slotActions.put(2, "toggle-run");

        // Slot 4: 雙模式切換
        if (tier.supportsOreOnlyMode()) {
            boolean ore = m.mode() == MiningMode.ORE_ONLY;
            inventory.setItem(4, buildIcon(
                    ore ? Material.DIAMOND_ORE : Material.IRON_PICKAXE,
                    "&e&l模式：&f" + m.mode().displayName(),
                    List.of(
                            "&7" + m.mode().description(),
                            "",
                            "&e▸ 點擊切換「整地挖空 ↔ 精準採礦」"
                    ),
                    ore
            ));
            slotActions.put(4, "toggle-mode");
        } else {
            inventory.setItem(4, buildIcon(
                    Material.GRAY_DYE,
                    "&7模式：整地挖空 &8(T2 解鎖精準採礦)",
                    List.of("&7升級至 T2 黃金核心即可切換「精準採礦原地換石」模式"),
                    false
            ));
        }

        // Slot 6: Y 層範圍設定 & Slot 7: 一鍵重設 Y 層（生存 Java 與基岩版皆可直接點擊）
        if (tier.supportsCustomYRange()) {
            inventory.setItem(6, buildIcon(
                    Material.COMPASS,
                    "&b&lY 層掃描範圍 &7(" + m.yMax() + " → " + m.yMin() + ")",
                    List.of(
                            "&7自訂本機要挖掘的垂直層數區間：",
                            "&f▪ 左鍵 / 右鍵 &7→ 下限 Y -16 / +16",
                            "&f▪ Shift+左 / 右鍵 &7→ 上限 Y -16 / +16",
                            "&f▪ 按 Q（或點右側重設鈕） &7→ 重設全深度"
                    ),
                    false
            ));
            slotActions.put(6, "adjust-y");

            inventory.setItem(7, buildIcon(
                    Material.REPEATER,
                    "&e&l重設 Y 層全深度",
                    List.of(
                            "&7一鍵將挖掘範圍還原為「核心下 2 格 → 世界底部」",
                            "&8（相容生存模式與基岩版，無需中鍵點擊）"
                    ),
                    false
            ));
            slotActions.put(7, "reset-y");
        } else {
            inventory.setItem(6, buildIcon(
                    Material.GRAY_DYE,
                    "&7Y 層範圍：" + m.yMax() + " → " + m.yMin() + " &8(T3 解鎖自訂)",
                    List.of("&7升級至 T3 鑽石核心即可自訂起迄挖掘 Y 層"),
                    false
            ));
        }

        // Slot 8: 重置掃描斷點
        inventory.setItem(8, buildIcon(
                confirmReset ? Material.TNT : Material.RECOVERY_COMPASS,
                confirmReset ? "&c&l⚠ 再次點擊確認重置斷點！" : "&e&l重置掃描進度",
                List.of(
                        "&7將掃描遊標重置回 Y=" + m.yMax() + " 重新開始（不影響已挖物品）",
                        confirmReset ? "&c▸ 再次點擊立即重置" : "&e▸ 點擊一次進入確認"
                ),
                confirmReset
        ));
        slotActions.put(8, "reset-cursor");

        // Slots 9..35: 27 格輸出緩存槽
        ItemStack[] out = m.outputSlots();
        for (int i = 0; i < ChunkDestroyerModels.OUTPUT_SLOTS; i++) {
            ItemStack st = out[i];
            if (st != null && !st.getType().isAir() && st.getAmount() > 0) {
                inventory.setItem(9 + i, st.clone());
                slotActions.put(9 + i, "take:" + i);
            } else {
                inventory.setItem(9 + i, null);
                slotActions.remove(9 + i);
            }
        }

        // 中排分隔標題（Slot 40）
        inventory.setItem(40, buildIcon(
                Material.HOPPER,
                "&7▲ 27 格輸出緩存（點擊取走） &8｜ &7▼ 功能設定",
                List.of(
                        tier.supportsExternalPush()
                                ? "&a✔ T3+ 自動推送相鄰箱子／簡易儲物網路，放不下才進上方緩存"
                                : "&7輸出槽滿時會自動暫停並保留斷點，絕不掉落地面"
                ),
                false
        ));

        // Slot 45: 基礎雜物虛空開關
        inventory.setItem(45, buildIcon(
                m.isVoidDefaultTrash() ? Material.LAVA_BUCKET : Material.BUCKET,
                "&6&l基礎雜物虛空銷毀 &7[" + (m.isVoidDefaultTrash() ? "&a開" : "&c關") + "&7]",
                List.of(
                        "&7自動銷毀圓石、深板岩、泥土、砂礫、花崗／閃長／安山岩、凝灰岩、地獄石",
                        "&e▸ 點擊切換開關"
                ),
                m.isVoidDefaultTrash()
        ));
        slotActions.put(45, "toggle-trash");

        // Slot 46: 抽液＆玻璃防倒灌 (T2+)
        if (tier.supportsLiquidDrain()) {
            inventory.setItem(46, buildIcon(
                    m.isDrainLiquids() ? Material.SPONGE : Material.GLASS,
                    "&b&l抽液＆邊緣玻璃防倒灌",
                    List.of(
                            "&7抽乾水／岩漿：" + (m.isDrainLiquids() ? "&a✔ 開啟" : "&c✘ 關閉"),
                            "&7邊緣補玻璃牆：" + (m.isSealLiquidWalls() ? "&a✔ 開啟" : "&c✘ 關閉"),
                            "",
                            "&e▸ 左鍵切換抽液 ｜ 右鍵切換邊緣補玻璃"
                    ),
                    m.isDrainLiquids()
            ));
            slotActions.put(46, "toggle-liquid");
        } else {
            inventory.setItem(46, buildIcon(
                    Material.GRAY_DYE,
                    "&7抽液＆邊緣防倒灌 &8(T2 解鎖)",
                    List.of("&7升級至 T2 黃金核心即可抽乾水／岩漿並在邊緣自動補玻璃"),
                    false
            ));
        }

        // Slot 47: 絲綢之觸切換 (T3+)
        if (tier.supportsSilkTouch()) {
            inventory.setItem(47, buildIcon(
                    m.isSilkTouch() ? Material.ENCHANTED_BOOK : Material.BOOK,
                    "&d&l絲綢之觸模式 &7[" + (m.isSilkTouch() ? "&a開" : "&c關") + "&7]",
                    List.of(
                            "&7以原版絲綢之觸無損採集礦石、玻璃、冰與幽匿（非倍率）",
                            "&e▸ 點擊切換開關"
                    ),
                    m.isSilkTouch()
            ));
            slotActions.put(47, "toggle-silk");
        } else {
            inventory.setItem(47, buildIcon(
                    Material.GRAY_DYE,
                    "&7絲綢之觸切換 &8(T3 解鎖)",
                    List.of("&7升級至 T3 鑽石核心即可自由切換絲綢之觸"),
                    false
            ));
        }

        // Slot 48: 自訂過濾名單 (T4+)
        if (tier.supportsCustomFilter()) {
            inventory.setItem(48, buildIcon(
                    Material.COMPARATOR,
                    "&d&l自訂過濾名單 &7(" + m.customFilterMaterials().size() + "/" + ChunkDestroyerModels.MAX_CUSTOM_FILTER_ENTRIES + ")",
                    List.of(
                            "&7模式：&f" + m.filterMode().displayName(),
                            m.filterMode() == FilterMode.KEEP_ONLY
                                    ? "&a✦ 精準採礦＋白名單保留：清單內方塊亦視為額外採集目標"
                                    : "&7黑名單銷毀模式下僅銷毀掉落物，不會額外去挖清單方塊",
                            "",
                            "&e▸ 點擊開啟自訂過濾名單編輯器"
                    ),
                    !m.customFilterMaterials().isEmpty()
            ));
            slotActions.put(48, "open-filter");
        } else {
            inventory.setItem(48, buildIcon(
                    Material.GRAY_DYE,
                    "&7自訂過濾名單 &8(T4 解鎖)",
                    List.of("&7升級至 T4 黑曜石核心即可自訂 18 格過濾／採集名單"),
                    false
            ));
        }

        // Slot 49: 特效／音效開關
        inventory.setItem(49, buildIcon(
                m.isEffectsEnabled() ? Material.FIREWORK_STAR : Material.GRAY_DYE,
                "&e&l碎裂粒子＆音效 &7[" + (m.isEffectsEnabled() ? "&a開" : "&c靜音") + "&7]",
                List.of(
                        "&7控制碎裂方塊粒子、龍門雷射與挖掘音效（無人靠近時自動省電關閉）",
                        "&e▸ 點擊切換開關"
                ),
                m.isEffectsEnabled()
        ));
        slotActions.put(49, "toggle-effects");

        // Slot 50: 重新整理
        inventory.setItem(50, buildIcon(
                Material.CLOCK,
                "&b&l刷新即時進度",
                List.of("&7重新讀取電量、掃描層數與輸出槽物品"),
                false
        ));
        slotActions.put(50, "refresh");

        // Slot 51: 一鍵領取全部輸出槽
        inventory.setItem(51, buildIcon(
                Material.CHEST,
                "&a&l一鍵領取全部輸出",
                List.of("&7將上方 27 格輸出槽內所有物品收進背包（滿包自動留槽）"),
                true
        ));
        slotActions.put(51, "collect-all");

        // Slot 53: 關閉
        inventory.setItem(53, buildIcon(Material.BARRIER, "&c&l關閉控制台", List.of(), false));
        slotActions.put(53, "close");
    }

    private void renderFilterView(DestroyerMachine m) {
        GuiTheme theme = GuiTheme.readFor(plugin, viewer);
        ItemStack bezel = theme.createBezelPane();
        for (int i = 0; i < 54; i++) {
            inventory.setItem(i, bezel);
        }

        displayedFilterList.clear();
        displayedFilterList.addAll(m.customFilterMaterials());

        inventory.setItem(4, buildIcon(
                Material.COMPARATOR,
                "&d&l自訂過濾／採集名單 &7(" + displayedFilterList.size() + "/" + ChunkDestroyerModels.MAX_CUSTOM_FILTER_ENTRIES + ")",
                List.of(
                        "&7目前過濾模式：&e" + m.filterMode().displayName() + " &8（" + m.filterMode().description() + "）",
                        "&f▪ 點擊下方背包內任意物品 &7→ 加入此清單",
                        "&f▪ 點擊上方清單內圖示 &7→ 移出此清單"
                ),
                true
        ));

        for (int i = 0; i < FILTER_GRID_SLOTS.length; i++) {
            int slot = FILTER_GRID_SLOTS[i];
            if (i < displayedFilterList.size()) {
                Material mat = displayedFilterList.get(i);
                inventory.setItem(slot, buildIcon(
                        mat,
                        "&f" + mat.name(),
                        List.of("&c▸ 點擊移出清單"),
                        false
                ));
                slotActions.put(slot, "filter-remove:" + i);
            } else {
                inventory.setItem(slot, buildIcon(Material.LIGHT_GRAY_STAINED_GLASS_PANE, "&8[空位]", List.of(), false));
                slotActions.remove(slot);
            }
        }

        inventory.setItem(47, buildIcon(
                m.filterMode() == FilterMode.KEEP_ONLY ? Material.EMERALD : Material.COAL,
                "&e&l切換模式：&f" + m.filterMode().displayName(),
                List.of("&7" + m.filterMode().description(), "&e▸ 點擊切換「黑名單虛空 ↔ 白名單保留」"),
                true
        ));
        slotActions.put(47, "filter-toggle-mode");

        inventory.setItem(49, buildIcon(Material.ARROW, "&a◀ 返回主控制台", List.of(), false));
        slotActions.put(49, "close-filter");

        boolean confirmClear = System.currentTimeMillis() <= confirmClearFilterUntil;
        inventory.setItem(51, buildIcon(
                confirmClear ? Material.RED_WOOL : Material.LAVA_BUCKET,
                confirmClear ? "&c&l⚠ 再次點擊確認清空名單！" : "&c&l清空全部名單",
                confirmClear
                        ? List.of("&7將會清空全部 &f" + displayedFilterList.size() + " &7項自訂材質", "&e▸ 請於 3 秒內再次點擊確認")
                        : List.of("&7清除所有自訂材質項目", "&8（需二次點擊確認防誤觸）"),
                confirmClear
        ));
        slotActions.put(51, "filter-clear");
    }

    @Override
    public void handleClick(InventoryClickEvent event) {
        DestroyerMachine m = manager.getMachine(blockKey);
        if (m == null) {
            viewer.closeInventory();
            return;
        }
        String action = slotActions.get(event.getRawSlot());
        if (action == null) {
            return;
        }

        if (action.startsWith("take:")) {
            int idx = Integer.parseInt(action.substring(5));
            ItemStack[] out = m.outputSlots();
            if (idx >= 0 && idx < out.length && out[idx] != null && !out[idx].getType().isAir()) {
                Map<Integer, ItemStack> left = viewer.getInventory().addItem(out[idx].clone());
                if (left.isEmpty()) {
                    out[idx] = null;
                } else {
                    out[idx] = left.values().iterator().next();
                }
                m.markDirty();
                manager.saveDirtyAsync();
                playClickSound(viewer);
                refreshSelf();
            }
            return;
        }

        if (action.startsWith("filter-remove:")) {
            int idx = Integer.parseInt(action.substring("filter-remove:".length()));
            if (idx >= 0 && idx < displayedFilterList.size()) {
                m.customFilterMaterials().remove(displayedFilterList.get(idx));
                m.markDirty();
                manager.saveDirtyAsync();
                playClickSound(viewer);
                refreshSelf();
            }
            return;
        }

        switch (action) {
            case "toggle-run" -> {
                confirmReset = false;
                manager.toggleRunning(viewer, m);
                refreshSelf();
            }
            case "toggle-mode" -> {
                confirmReset = false;
                MiningMode next = (m.mode() == MiningMode.CLEAR) ? MiningMode.ORE_ONLY : MiningMode.CLEAR;
                m.setMode(next);
                manager.saveDirtyAsync();
                playClickSound(viewer);
                refreshSelf();
            }
            case "adjust-y" -> {
                confirmReset = false;
                World w = Bukkit.getWorld(m.worldName());
                int worldMin = (w != null) ? w.getMinHeight() : -64;
                int maxAllowedY = Math.max(worldMin, m.y() - 2);
                ClickType ct = event.getClick();
                if (ct == ClickType.MIDDLE || ct == ClickType.DROP || ct == ClickType.CONTROL_DROP) {
                    m.setYRange(worldMin, maxAllowedY);
                } else if (event.isShiftClick()) {
                    int delta = event.isRightClick() ? 16 : -16;
                    int nextMax = Math.clamp(m.yMax() + delta, m.yMin(), maxAllowedY);
                    m.setYRange(m.yMin(), nextMax);
                } else {
                    int delta = event.isRightClick() ? 16 : -16;
                    int nextMin = Math.clamp(m.yMin() + delta, worldMin, m.yMax());
                    m.setYRange(nextMin, m.yMax());
                }
                manager.saveDirtyAsync();
                playClickSound(viewer);
                refreshSelf();
            }
            case "reset-y" -> {
                confirmReset = false;
                World w = Bukkit.getWorld(m.worldName());
                int worldMin = (w != null) ? w.getMinHeight() : -64;
                int maxAllowedY = Math.max(worldMin, m.y() - 2);
                m.setYRange(worldMin, maxAllowedY);
                manager.saveDirtyAsync();
                playClickSound(viewer);
                refreshSelf();
            }
            case "reset-cursor" -> {
                if (!confirmReset) {
                    confirmReset = true;
                    playClickSound(viewer);
                    refreshSelf();
                } else {
                    confirmReset = false;
                    m.resetCursor();
                    manager.saveDirtyAsync();
                    viewer.playSound(viewer.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 0.8f, 1.3f);
                    viewer.sendMessage(colorizeItemText("&a[區塊破壞器] 已將掃描遊標重置至 Y=" + m.yMax() + "。"));
                    refreshSelf();
                }
            }
            case "toggle-trash" -> {
                m.setVoidDefaultTrash(!m.isVoidDefaultTrash());
                manager.saveDirtyAsync();
                playClickSound(viewer);
                refreshSelf();
            }
            case "toggle-liquid" -> {
                if (event.isRightClick()) {
                    m.setSealLiquidWalls(!m.isSealLiquidWalls());
                } else {
                    m.setDrainLiquids(!m.isDrainLiquids());
                }
                manager.saveDirtyAsync();
                playClickSound(viewer);
                refreshSelf();
            }
            case "toggle-silk" -> {
                m.setSilkTouch(!m.isSilkTouch());
                manager.saveDirtyAsync();
                playClickSound(viewer);
                refreshSelf();
            }
            case "open-filter" -> {
                playClickSound(viewer);
                new ChunkDestroyerMenu(plugin, manager, viewer, blockKey, true).open();
            }
            case "close-filter" -> {
                playClickSound(viewer);
                new ChunkDestroyerMenu(plugin, manager, viewer, blockKey, false).open();
            }
            case "filter-toggle-mode" -> {
                m.setFilterMode(m.filterMode() == FilterMode.VOID_LIST ? FilterMode.KEEP_ONLY : FilterMode.VOID_LIST);
                manager.saveDirtyAsync();
                playClickSound(viewer);
                refreshSelf();
            }
            case "filter-clear" -> {
                if (m.customFilterMaterials().isEmpty()) {
                    confirmClearFilterUntil = 0L;
                    playErrorSound(viewer);
                    return;
                }
                long now = System.currentTimeMillis();
                if (now > confirmClearFilterUntil) {
                    confirmClearFilterUntil = now + 3000L;
                    playClickSound(viewer);
                    refreshSelf();
                    return;
                }
                confirmClearFilterUntil = 0L;
                m.customFilterMaterials().clear();
                m.markDirty();
                manager.saveDirtyAsync();
                playClickSound(viewer);
                refreshSelf();
            }
            case "toggle-effects" -> {
                m.setEffectsEnabled(!m.isEffectsEnabled());
                manager.saveDirtyAsync();
                playClickSound(viewer);
                refreshSelf();
            }
            case "refresh" -> {
                playClickSound(viewer);
                refreshSelf();
            }
            case "collect-all" -> {
                int moved = manager.collectAllOutputToPlayer(viewer, m);
                if (moved > 0) {
                    viewer.playSound(viewer.getLocation(), Sound.ENTITY_ITEM_PICKUP, 0.8f, 1.2f);
                    viewer.sendMessage(colorizeItemText("&a[區塊破壞器] 已領取 &f" + moved + " &a個物品至背包！"));
                } else {
                    playErrorSound(viewer);
                    viewer.sendMessage(colorizeItemText("&7[區塊破壞器] 輸出槽目前為空，或你的背包空間已滿。"));
                }
                refreshSelf();
            }
            case "close" -> {
                playClickSound(viewer);
                viewer.closeInventory();
            }
            default -> {
            }
        }
    }

    @Override
    public void handleBottomClick(InventoryClickEvent event) {
        if (!filterView) {
            return;
        }
        DestroyerMachine m = manager.getMachine(blockKey);
        if (m == null || !m.tier().supportsCustomFilter()) {
            return;
        }
        ItemStack clicked = event.getCurrentItem();
        if (clicked == null || clicked.getType().isAir()) {
            return;
        }
        Material mat = clicked.getType();
        if (m.customFilterMaterials().contains(mat)) {
            viewer.sendMessage(colorizeItemText("&e[區塊破壞器] 該材質已在清單中。"));
            return;
        }
        if (m.customFilterMaterials().size() >= ChunkDestroyerModels.MAX_CUSTOM_FILTER_ENTRIES) {
            playErrorSound(viewer);
            viewer.sendMessage(colorizeItemText("&c[區塊破壞器] 自訂清單已達上限（" + ChunkDestroyerModels.MAX_CUSTOM_FILTER_ENTRIES + " 項）。"));
            return;
        }
        m.customFilterMaterials().add(mat);
        m.markDirty();
        manager.saveDirtyAsync();
        playClickSound(viewer);
        refreshSelf();
    }

    private void refreshSelf() {
        slotActions.clear();
        setupItems();
    }

    private static ItemStack buildIcon(Material mat, String name, List<String> loreLines, boolean glint) {
        ItemStack s = new ItemStack(mat);
        ItemMeta meta = s.getItemMeta();
        if (meta != null) {
            meta.displayName(colorizeItemText(name));
            if (loreLines != null && !loreLines.isEmpty()) {
                List<Component> lore = new ArrayList<>(loreLines.size());
                for (String l : loreLines) {
                    lore.add(colorizeItemText(l));
                }
                meta.lore(lore);
            }
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_ENCHANTS);
            if (glint) {
                meta.setEnchantmentGlintOverride(true);
            }
            s.setItemMeta(meta);
        }
        return s;
    }
}
