package com.kubryan.sfutilitybridge.gui;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import net.kyori.adventure.text.Component;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.List;

/**
 * 通用「重新記錄腳下位置」確認選單（27 格）：
 * 顯示舊座標與目前腳下新座標，供公開地標（Warp）、個人路徑點（Waypoint）與領地（Land）統一使用。
 */
public final class GenericRelocateConfirmMenu extends BaseMenu {

    private static final int INFO_SLOT = 4;
    private static final int CONFIRM_SLOT = 11;
    private static final int CANCEL_SLOT = 15;

    private final String label;
    private final String oldCoordsText;
    private final Location newLoc;
    private final Runnable onConfirm;
    private final Runnable onCancel;

    public GenericRelocateConfirmMenu(
            SFUtilityBridge plugin,
            Player viewer,
            String label,
            String oldCoordsText,
            Runnable onConfirm,
            Runnable onCancel
    ) {
        super(plugin, viewer, "gui.generic-relocate-confirm", "&8&lSFU 終端 &7| &6&l重設位置 &7· &f&l" + label, 27);
        this.label = label;
        this.oldCoordsText = oldCoordsText != null ? oldCoordsText : "預設位置";
        this.newLoc = viewer.getLocation().clone();
        this.onConfirm = onConfirm;
        this.onCancel = onCancel;
    }

    @Override
    protected void setupItems() {
        ItemStack pane = makeItem(Material.GRAY_STAINED_GLASS_PANE, " ", List.of());
        for (int i = 0; i < inventory.getSize(); i++) {
            inventory.setItem(i, pane);
        }

        String newWorld = newLoc.getWorld() != null ? newLoc.getWorld().getName() : "未知";
        String newCoords = newWorld + " (" + newLoc.getBlockX() + ", " + newLoc.getBlockY() + ", " + newLoc.getBlockZ() + ")";
        inventory.setItem(INFO_SLOT, makeItem(
                Material.COMPASS,
                "&e&l" + label,
                List.of(
                        "&7原本座標：&f" + oldCoordsText,
                        "&a新的座標：&f" + newCoords,
                        "",
                        "&7確認後將覆蓋原本的傳送／標記位置"
                )
        ));

        inventory.setItem(CONFIRM_SLOT, makeItem(
                Material.LIME_CONCRETE,
                "&a&l✔ 確認更新為腳下位置",
                List.of("&7點擊立即更新為目前腳下座標")
        ));
        slotActions.put(CONFIRM_SLOT, "confirm");

        inventory.setItem(CANCEL_SLOT, makeItem(
                Material.RED_CONCRETE,
                "&c&l✘ 取消",
                List.of("&7保留原本位置並返回上一頁")
        ));
        slotActions.put(CANCEL_SLOT, "cancel");
    }

    @Override
    public void handleClick(InventoryClickEvent event) {
        String action = slotActions.get(event.getSlot());
        if (action == null) {
            return;
        }
        Player player = (Player) event.getWhoClicked();
        if (action.equals("confirm")) {
            playSuccessSound(player);
            if (onConfirm != null) onConfirm.run();
        } else if (action.equals("cancel")) {
            playClickSound(player);
            if (onCancel != null) onCancel.run();
        }
    }

    private static ItemStack makeItem(Material material, String name, List<String> loreLines) {
        ItemStack stack = new ItemStack(material);
        ItemMeta meta = stack.getItemMeta();
        if (meta != null) {
            meta.displayName(colorizeItemText(name));
            if (!loreLines.isEmpty()) {
                List<Component> colored = new ArrayList<>(loreLines.size());
                for (String line : loreLines) {
                    colored.add(colorizeItemText(line));
                }
                meta.lore(colored);
            }
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
            stack.setItemMeta(meta);
        }
        return stack;
    }
}
