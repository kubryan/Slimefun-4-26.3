package com.kubryan.sfutilitybridge.furniture;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.furniture.FurnitureDefinition.DisplaySlotSpec;
import com.kubryan.sfutilitybridge.furniture.FurnitureInstance.DisplaySlotEntry;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import com.kubryan.sfutilitybridge.service.ServiceResult;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.ItemStack;

import java.util.List;
import java.util.UUID;

/**
 * 展示架／桌面／花盆物品管理選單（27 格，全單擊按鈕）：
 * <ul>
 *     <li>單擊空展示格 → 將玩家主手物品放上展示（消耗 1 個）。</li>
 *     <li>單擊已擺放展示格 → 安全取回背包。</li>
 *     <li>下方對應按鈕 → 單擊切換「直立陳列 ↔ 平放桌面」（花盆免切換）。</li>
 * </ul>
 */
public final class FurnitureDisplaySlotMenu extends BaseMenu {

    private final FurnitureManager manager;
    private final UUID instanceId;

    public FurnitureDisplaySlotMenu(
            SFUtilityBridge plugin,
            FurnitureManager manager,
            Player viewer,
            UUID instanceId
    ) {
        super(plugin, viewer, null, "&8&lSFU 終端 &7| &6&l傢俱展示格管理", 27);
        this.manager = manager;
        this.instanceId = instanceId;
    }

    public UUID getInstanceId() {
        return instanceId;
    }

    @Override
    protected void setupItems() {
        FurnitureInstance inst = manager.getById(instanceId);
        if (inst == null) {
            viewer.closeInventory();
            return;
        }
        FurnitureDefinition def = manager.getRegistry().getById(inst.definitionId());
        if (def == null || !def.hasDisplaySlots()) {
            viewer.closeInventory();
            return;
        }

        var filler = FurnitureWorkbenchMenu.guiItem(Material.GRAY_STAINED_GLASS_PANE, " ", List.of());
        for (int i = 0; i < 27; i++) {
            inventory.setItem(i, filler);
        }

        List<DisplaySlotSpec> specs = def.displaySlots();
        int[] itemSlots = switch (specs.size()) {
            case 1 -> new int[]{13};
            case 2 -> new int[]{11, 15};
            default -> new int[]{11, 13, 15};
        };

        for (int i = 0; i < specs.size() && i < itemSlots.length; i++) {
            DisplaySlotSpec spec = specs.get(i);
            int slot = itemSlots[i];
            DisplaySlotEntry entry = inst.getDisplayItem(i);
            if (entry == null) {
                inventory.setItem(slot, FurnitureWorkbenchMenu.guiItem(
                        Material.LIME_STAINED_GLASS_PANE,
                        "&a&l[空位] " + spec.label(),
                        List.of(
                                def.flowerPot() ? "&7請手持原版花朵／樹苗／蕨類" : "&7請將要展示的物品拿在主手",
                                "&e▸ 單擊放入 1 個主手物品"
                        )
                ));
                slotActions.put(slot, "put:" + i);
            } else {
                ItemStack visual = manager.getRenderer().deserializeItem(entry.itemBase64());
                if (visual == null) {
                    visual = FurnitureWorkbenchMenu.guiItem(Material.PAPER, "&f已擺放物品", List.of());
                } else {
                    visual = visual.clone();
                    visual.setAmount(1);
                }
                inventory.setItem(slot, visual);
                slotActions.put(slot, "take:" + i);

                // 下排提供單擊切換直立／平放姿勢按鈕（花盆除外）
                if (!def.flowerPot()) {
                    int poseSlot = slot + 9;
                    inventory.setItem(poseSlot, FurnitureWorkbenchMenu.guiItem(
                            entry.flatPose() ? Material.HEAVY_WEIGHTED_PRESSURE_PLATE : Material.ARMOR_STAND,
                            entry.flatPose() ? "&e姿勢：平放桌面" : "&b姿勢：直立陳列",
                            List.of("&7單擊切換此格的直立／平放姿勢", "&8（點擊上方物品可取回背包）")
                    ));
                    slotActions.put(poseSlot, "pose:" + i);
                }
            }
        }

        inventory.setItem(18, FurnitureWorkbenchMenu.guiItem(Material.WRITABLE_BOOK, "&e進入傢俱編輯面板",
                List.of("&7旋轉／微調／換色／收回此傢俱")));
        slotActions.put(18, "open:edit");

        inventory.setItem(26, FurnitureWorkbenchMenu.guiItem(Material.BARRIER, "&c關閉介面", List.of()));
        slotActions.put(26, "close");
    }

    @Override
    public void handleClick(InventoryClickEvent event) {
        event.setCancelled(true);
        ClickType ct = event.getClick();
        if (ct == ClickType.DROP || ct == ClickType.CONTROL_DROP || ct == ClickType.NUMBER_KEY
                || ct == ClickType.SWAP_OFFHAND || ct == ClickType.DOUBLE_CLICK) {
            return;
        }
        String action = slotActions.get(event.getRawSlot());
        if (action == null) {
            return;
        }
        FurnitureInstance inst = manager.getById(instanceId);
        if (inst == null) {
            viewer.closeInventory();
            return;
        }

        if ("close".equals(action)) {
            viewer.closeInventory();
            return;
        }
        if ("open:edit".equals(action)) {
            playClickSound(viewer);
            manager.openEditor(viewer, inst);
            return;
        }

        ServiceResult res = null;
        if (action.startsWith("put:")) {
            int idx = Integer.parseInt(action.substring(4));
            res = manager.putDisplayItemFromHand(viewer, inst, idx);
        } else if (action.startsWith("take:")) {
            int idx = Integer.parseInt(action.substring(5));
            res = manager.takeDisplayItem(viewer, inst, idx);
        } else if (action.startsWith("pose:")) {
            int idx = Integer.parseInt(action.substring(5));
            res = manager.toggleDisplaySlotPose(viewer, inst, idx);
        }

        if (res != null) {
            FurnitureManager.sendResult(viewer, res);
            if (res.status() != ServiceResult.Status.SUCCESS) {
                playErrorSound(viewer);
            }
        }
        open();
    }
}
