package com.kubryan.sfutilitybridge.modular;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.farm.AgroMachineService;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import com.kubryan.sfutilitybridge.modular.ModularModels.HatchKind;
import com.kubryan.sfutilitybridge.slimeae.SlimeAEBridge;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 模塊化倉室 54 格專用介面（支援物品輸入倉 9/18/27 格、物品輸出倉 9/18/27 格與流體／觸媒倉）。
 */
public final class ModularHatchMenu extends BaseMenu {

    private static final long CLEAR_FLUID_CONFIRM_MS = 3000L;

    private final ModularMachineryManager manager;
    private final ModularHatchRecord hatch;
    private final Map<Integer, String> slotActions = new HashMap<>();
    private long clearFluidConfirmUntilMs = 0L;

    public ModularHatchMenu(
            SFUtilityBridge plugin,
            ModularMachineryManager manager,
            Player viewer,
            ModularHatchRecord hatch
    ) {
        super(
                plugin,
                viewer,
                "gui.modular-hatch",
                "&8&lSFU 終端 &7| &b&l" + hatch.tier().label() + " " + hatch.kind().displayName(),
                54
        );
        this.manager = manager;
        this.hatch = hatch;
    }

    public ModularHatchRecord getHatch() { return hatch; }

    private void refresh() {
        inventory.clear();
        setupItems();
    }

    private boolean validateAlive() {
        if (manager.getHatch(hatch.blockKey()) == null) {
            viewer.closeInventory();
            return false;
        }
        return true;
    }

    @Override
    protected void setupItems() {
        slotActions.clear();
        ItemStack bg = buildPane(Material.BLACK_STAINED_GLASS_PANE, " ");
        for (int i = 0; i < 54; i++) inventory.setItem(i, bg);

        if (hatch.kind() == HatchKind.FLUID_HATCH) {
            setupFluidHatchLayout();
        } else {
            setupBusLayout();
        }
    }

    private void setupBusLayout() {
        ItemStack[] slots = hatch.itemSlots();
        // 最多 27 格，擺放於第 2～4 排（slots 9..35）
        for (int i = 0; i < slots.length && i < 27; i++) {
            int invSlot = 9 + i;
            ItemStack item = slots[i];
            if (item != null && !item.getType().isAir() && item.getAmount() > 0) {
                inventory.setItem(invSlot, item.clone());
            } else {
                inventory.setItem(invSlot, buildPane(Material.LIGHT_GRAY_STAINED_GLASS_PANE, "&7空槽 #" + (i + 1)));
            }
            slotActions.put(invSlot, "take:" + i);
        }

        boolean isInput = hatch.kind() == HatchKind.INPUT_BUS || hatch.kind() == HatchKind.ME_INPUT_HATCH;
        boolean isMe = hatch.kind() == HatchKind.ME_INPUT_HATCH || hatch.kind() == HatchKind.ME_OUTPUT_HATCH;
        List<String> infoLore = new ArrayList<>();
        infoLore.add("&7緩衝容量：&f" + slots.length + " 格");
        infoLore.add("&7綁定狀態：" + (hatch.boundControllerKey() != null ? "&a已綁定至工廠" : "&7尚未綁定"));
        if (isMe) {
            World w = Bukkit.getWorld(hatch.worldName());
            SlimeAEBridge.NetworkHandle net = w != null
                    ? SlimeAEBridge.findAdjacentNetworkHandle(w.getBlockAt(hatch.x(), hatch.y(), hatch.z()))
                    : null;
            infoLore.add("&7SlimeAE 連線：" + (net != null
                    ? "&b✔ 已直連 ME 網路（偵測到 " + net.realStorageCount() + " 個真實存儲）"
                    : "&c✖ 未偵測到活躍 ME 線纜／存儲元件"));
            if (hatch.kind() == HatchKind.ME_INPUT_HATCH) {
                infoLore.add("&a✦ GTCEu 智慧按需拉料：開工自動從 ME 硬碟精準抽料");
                infoLore.add("&7（不需手動塞樣品；放入上方槽位可兼作緩衝）");
            } else {
                infoLore.add("&d✦ 成品零延遲直寫 ME 硬碟網；ME 滿載時安全暫存於此");
            }
        } else {
            infoLore.add(isInput ? "&e▸ 點擊背包物品可直接放入此輸入倉" : "&e▸ 點擊上方格子或下方按鈕領取成品");
        }
        Material headerMat = isMe
                ? (isInput ? Material.LIGHT_BLUE_CONCRETE : Material.PURPLE_CONCRETE)
                : (isInput ? Material.CHEST : Material.BARREL);
        setBtn(4, "noop", headerMat,
                (isInput ? "&b&l📥 " : "&d&l📤 ") + (isMe ? "" : hatch.tier().label() + " ") + hatch.kind().displayName(),
                infoLore);

        setBtn(47, "toggle_auto",
                hatch.isAutoTransfer() ? Material.HOPPER : Material.REDSTONE_TORCH,
                hatch.isAutoTransfer() ? "&a&l" + (isMe ? "ME 網路自動" : "相鄰容器自動") + (isInput ? "拉料" : "推料") + "：開啟"
                        : "&7&l" + (isMe ? "ME 網路自動" : "相鄰容器自動") + (isInput ? "拉料" : "推料") + "：關閉",
                List.of(
                        isMe ? "&7開啟後自動與旁貼的 SlimeAE ME 網路雙向收發"
                                : "&7透過 AdjacentStorageBridge 支援旁貼原版箱、",
                        isMe ? "&8（嚴格要求 ME 網路掛載真實硬碟與 ME 控制器）"
                                : "&7蓬鬆木桶、無盡儲存單元與 Networks 量子儲存",
                        "",
                        "&e▸ 點擊切換開關"
                ));

        setBtn(49, "collect_all", Material.ENDER_CHEST, "&a&l一鍵領回全部物品", List.of("&7將此倉室內全部物品移入你的背包"));
        setBtn(53, "close", Material.BARRIER, "&c&l關閉", List.of());
    }

    private void setupFluidHatchLayout() {
        int amt = hatch.fluidAmountMb();
        int cap = Math.max(1, hatch.fluidCapacityMb());
        int pct = Math.min(100, (amt * 100) / cap);

        setBtn(4, "noop", Material.CAULDRON, "&9&l💧 " + hatch.tier().label() + " 流體／觸媒倉", List.of(
                "&7流體種類：&b" + hatch.fluidType().displayName(),
                "&7目前儲量：&f" + amt + " &8/ &7" + cap + " mB &a(" + pct + "%)",
                "&7綁定狀態：" + (hatch.boundControllerKey() != null ? "&a已綁定至煉金槽" : "&7尚未綁定"),
                "",
                "&e▸ 點擊背包內水桶／岩漿桶／牛奶桶／蜂蜜瓶／水瓶／樹液直接灌注！"
        ));

        // 7 格視覺水位條（slots 19..25）
        int filledBars = (int) Math.round((amt / (double) cap) * 7.0);
        Material barMat = hatch.fluidType() == ModularModels.FluidType.EMPTY
                ? Material.GRAY_STAINED_GLASS_PANE : hatch.fluidType().liquidDisplayBlock();
        for (int i = 0; i < 7; i++) {
            boolean filled = i < filledBars && amt > 0;
            setBtn(19 + i, "noop", filled ? barMat : Material.GRAY_STAINED_GLASS_PANE,
                    filled ? "&b" + hatch.fluidType().displayName() + " (" + pct + "%)" : "&8空液槽",
                    List.of("&7儲量：" + amt + " / " + cap + " mB"));
        }

        // 觸媒槽（第 4 排：slots 27..35，依 T1=3 / T2=6 / T3=9 開放）
        ItemStack[] catSlots = hatch.itemSlots();
        int startOffset = (9 - catSlots.length) / 2;
        for (int i = 0; i < catSlots.length; i++) {
            int invSlot = 27 + startOffset + i;
            ItemStack item = catSlots[i];
            if (item != null && !item.getType().isAir() && item.getAmount() > 0) {
                inventory.setItem(invSlot, item.clone());
            } else {
                inventory.setItem(invSlot, buildPane(Material.YELLOW_STAINED_GLASS_PANE, "&e觸媒槽 #" + (i + 1) + " &8(放烈焰粉／靈魂燈籠等)"));
            }
            slotActions.put(invSlot, "take:" + i);
        }

        boolean confirming = System.currentTimeMillis() < clearFluidConfirmUntilMs;
        setBtn(47, "clear_fluid", confirming ? Material.RED_CONCRETE : Material.BUCKET,
                confirming ? "&c&l⚠ 再點一次確認清空全部液體！" : "&c&l清空流體槽",
                List.of(
                        "&7更換不同液種（例如水 ↔ 蜂蜜 ↔ 樹液）前需先清空",
                        confirming ? "&e▸ 3 秒內再點一次立即清空" : "&7點擊進入 3 秒二次確認"
                ));

        setBtn(53, "close", Material.BARRIER, "&c&l關閉", List.of());
    }

    @Override
    public void handleClick(InventoryClickEvent event) {
        if (!validateAlive()) return;
        String action = slotActions.get(event.getRawSlot());
        if (action == null || "noop".equals(action)) return;

        switch (action) {
            case "toggle_auto" -> {
                hatch.setAutoTransfer(!hatch.isAutoTransfer());
                manager.saveAllAsync();
                playClickSound(viewer);
                refresh();
            }
            case "collect_all" -> {
                int moved = 0;
                ItemStack[] slots = hatch.itemSlots();
                for (int i = 0; i < slots.length; i++) {
                    ItemStack cur = slots[i];
                    if (cur == null || cur.getType().isAir() || cur.getAmount() <= 0) continue;
                    slots[i] = null;
                    HashMap<Integer, ItemStack> ov = viewer.getInventory().addItem(cur.clone());
                    if (!ov.isEmpty()) {
                        ItemStack left = ov.values().iterator().next();
                        moved += cur.getAmount() - left.getAmount();
                        slots[i] = left;
                    } else {
                        moved += cur.getAmount();
                    }
                    hatch.markDirty();
                }
                manager.saveAllAsync();
                if (moved > 0) playSuccessSound(viewer);
                else playErrorSound(viewer);
                refresh();
            }
            case "clear_fluid" -> {
                if (hatch.fluidAmountMb() <= 0) {
                    playErrorSound(viewer);
                    return;
                }
                long now = System.currentTimeMillis();
                if (now >= clearFluidConfirmUntilMs) {
                    clearFluidConfirmUntilMs = now + CLEAR_FLUID_CONFIRM_MS;
                    playClickSound(viewer);
                    refresh();
                    return;
                }
                clearFluidConfirmUntilMs = 0L;
                hatch.clearFluid();
                manager.saveAllAsync();
                viewer.playSound(viewer.getLocation(), Sound.ITEM_BUCKET_EMPTY, 0.7f, 0.8f);
                viewer.sendActionBar(colorizeItemText("&e已清空流體槽"));
                refresh();
            }
            case "close" -> viewer.closeInventory();
            default -> {
                if (action.startsWith("take:")) {
                    int idx = Integer.parseInt(action.substring("take:".length()));
                    takeFromSlot(idx);
                }
            }
        }
    }

    @Override
    public void handleBottomClick(InventoryClickEvent event) {
        if (!validateAlive()) return;
        ItemStack clicked = event.getCurrentItem();
        if (clicked == null || clicked.getType().isAir() || clicked.getAmount() <= 0) return;
        int pSlot = event.getSlot();

        // 流體倉優先判定是否為流體容器（桶／瓶／樹液）
        if (hatch.kind() == HatchKind.FLUID_HATCH) {
            ModularMachineryManager.FluidFillResult fill = ModularMachineryManager.classifyFluidContainer(clicked);
            if (fill != null) {
                int added = hatch.insertFluid(fill.fluid(), fill.amountMb());
                if (added <= 0) {
                    playErrorSound(viewer);
                    viewer.sendActionBar(colorizeItemText("&c無法灌入：液槽已滿或液種不同！"));
                    return;
                }
                int leftAmt = clicked.getAmount() - 1;
                if (leftAmt <= 0) {
                    viewer.getInventory().setItem(pSlot, fill.returnItem() != null ? fill.returnItem().clone() : null);
                } else {
                    clicked.setAmount(leftAmt);
                    if (fill.returnItem() != null) {
                        HashMap<Integer, ItemStack> ov = viewer.getInventory().addItem(fill.returnItem().clone());
                        for (ItemStack d : ov.values()) viewer.getWorld().dropItemNaturally(viewer.getLocation(), d);
                    }
                }
                manager.saveAllAsync();
                viewer.playSound(viewer.getLocation(), Sound.ITEM_BUCKET_EMPTY, 0.7f, 1.2f);
                refresh();
                return;
            }
        }

        // 輸出倉不允許手動塞回雜物（防誤放卡住輸出）
        if (hatch.kind() == HatchKind.OUTPUT_BUS) {
            playErrorSound(viewer);
            viewer.sendActionBar(colorizeItemText("&e輸出倉僅供取出成品，請改投入「物品輸入倉」。"));
            return;
        }

        int orig = clicked.getAmount();
        ItemStack leftover = AgroMachineService.insertIntoSlotArray(hatch.itemSlots(), clicked);
        int leftAmt = leftover == null ? 0 : leftover.getAmount();
        if (leftAmt < orig) {
            viewer.getInventory().setItem(pSlot, leftover);
            hatch.markDirty();
            manager.saveAllAsync();
            playClickSound(viewer);
            refresh();
        } else {
            playErrorSound(viewer);
        }
    }

    private void takeFromSlot(int idx) {
        ItemStack[] slots = hatch.itemSlots();
        if (idx < 0 || idx >= slots.length) return;
        ItemStack cur = slots[idx];
        if (cur == null || cur.getType().isAir()) return;
        slots[idx] = null;
        hatch.markDirty();
        HashMap<Integer, ItemStack> ov = viewer.getInventory().addItem(cur.clone());
        if (!ov.isEmpty()) {
            slots[idx] = ov.values().iterator().next();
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
