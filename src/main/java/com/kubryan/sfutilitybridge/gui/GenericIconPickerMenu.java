package com.kubryan.sfutilitybridge.gui;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * 通用自訂圖示選擇選單（36 格）：
 * 直接共用 {@link HomeIconPickerMenu#PRESET_ICONS}（21 種主題圖示＋手持物品＋恢復預設），
 * 供公開地標（Warp）、個人路徑點（Waypoint）與領地（Land）統一使用。
 */
public final class GenericIconPickerMenu extends BaseMenu {

    private static final int[] PRESET_SLOTS = {
            1, 2, 3, 4, 5, 6, 7,
            10, 11, 12, 13, 14, 15, 16,
            19, 20, 21, 22, 23, 24, 25
    };

    private static final int HAND_SLOT = 29;
    private static final int RESET_SLOT = 31;
    private static final int BACK_SLOT = 33;

    private final String defaultResetLabel;
    private final Consumer<@Nullable Material> onSelect;
    private final Runnable onBack;

    public GenericIconPickerMenu(
            SFUtilityBridge plugin,
            Player viewer,
            String targetDisplayName,
            String defaultResetLabel,
            Consumer<@Nullable Material> onSelect,
            Runnable onBack
    ) {
        super(plugin, viewer, "gui.generic-icon-picker", "&8&lSFU 終端 &7| &b&l更換圖示 &7· &f&l" + targetDisplayName, 36);
        this.defaultResetLabel = defaultResetLabel != null ? defaultResetLabel : "恢復預設圖示";
        this.onSelect = onSelect;
        this.onBack = onBack;
    }

    @Override
    protected void setupItems() {
        ItemStack pane = makeItem(Material.GRAY_STAINED_GLASS_PANE, " ", List.of());
        for (int i = 0; i < inventory.getSize(); i++) {
            inventory.setItem(i, pane);
        }

        List<HomeIconPickerMenu.PresetIcon> presets = HomeIconPickerMenu.PRESET_ICONS;
        for (int i = 0; i < presets.size() && i < PRESET_SLOTS.length; i++) {
            HomeIconPickerMenu.PresetIcon preset = presets.get(i);
            int slot = PRESET_SLOTS[i];
            inventory.setItem(slot, makeItem(
                    preset.material(),
                    "&e" + preset.label(),
                    List.of("&7點擊套用此主題圖示")
            ));
            slotActions.put(slot, "preset:" + preset.material().name());
        }

        ItemStack held = viewer.getInventory().getItemInMainHand();
        boolean hasHeld = held != null && !held.getType().isAir() && held.getType().isItem();
        inventory.setItem(HAND_SLOT, makeItem(
                hasHeld ? held.getType() : Material.BARRIER,
                hasHeld ? "&a使用手中物品作為圖示" : "&7手中目前沒有物品",
                hasHeld
                        ? List.of("&7目前主手：&f" + held.getType().name(), "&e▸ 點擊套用")
                        : List.of("&7先將任意方塊或物品拿在主手", "&7再點此即可套用")
        ));
        slotActions.put(HAND_SLOT, "use-hand");

        inventory.setItem(RESET_SLOT, makeItem(
                Material.MILK_BUCKET,
                "&e" + defaultResetLabel,
                List.of("&7清除自訂圖示並恢復系統預設")
        ));
        slotActions.put(RESET_SLOT, "reset");

        inventory.setItem(BACK_SLOT, makeItem(
                Material.ARROW,
                "&7← 返回",
                List.of("&7取消並返回上一頁")
        ));
        slotActions.put(BACK_SLOT, "back");
    }

    @Override
    public void handleClick(InventoryClickEvent event) {
        String action = slotActions.get(event.getSlot());
        if (action == null) {
            return;
        }
        Player player = (Player) event.getWhoClicked();
        if (action.equals("back")) {
            playClickSound(player);
            if (onBack != null) onBack.run();
            return;
        }
        if (action.equals("reset")) {
            playSuccessSound(player);
            if (onSelect != null) onSelect.accept(null);
            return;
        }
        if (action.equals("use-hand")) {
            ItemStack held = player.getInventory().getItemInMainHand();
            if (held == null || held.getType().isAir() || !held.getType().isItem()) {
                playErrorSound(player);
                player.sendMessage(colorizeItemText("&e請先在主手拿取要作為圖示的物品。"));
                return;
            }
            playSuccessSound(player);
            if (onSelect != null) onSelect.accept(held.getType());
            return;
        }
        if (action.startsWith("preset:")) {
            Material mat = Material.matchMaterial(action.substring("preset:".length()));
            if (mat != null && mat.isItem()) {
                playSuccessSound(player);
                if (onSelect != null) onSelect.accept(mat);
            }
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
