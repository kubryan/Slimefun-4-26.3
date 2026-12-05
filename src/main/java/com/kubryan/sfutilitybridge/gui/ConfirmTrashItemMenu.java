package com.kubryan.sfutilitybridge.gui;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.filter.TrashFilterManager;
import io.github.thebusybiscuit.slimefun4.api.items.SlimefunItem;
import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.List;

public class ConfirmTrashItemMenu extends BaseMenu {

    private static final String MENU_PATH = "gui.confirm-trash-menu";

    private final String filterToken;
    private final ItemStack previewSource;
    private final int returnPage;

    public ConfirmTrashItemMenu(
            SFUtilityBridge plugin,
            Player viewer,
            String filterToken,
            ItemStack previewSource,
            int returnPage
    ) {
        super(plugin, viewer, MENU_PATH, "&8&l確認錄入銷毀清單 &7| &c黏液科技物品", 27);
        this.filterToken = filterToken;
        this.previewSource = previewSource.clone();
        this.returnPage = Math.max(0, returnPage);
    }

    @Override
    protected void setupItems() {
        ConfigurationSection itemsSection = plugin.getConfig().getConfigurationSection(MENU_PATH + ".items");

        registerButton(
                itemsSection,
                "confirm",
                11,
                Material.LIME_CONCRETE,
                "&a&l✔ 確認錄入銷毀清單",
                List.of(
                        "&7確認將此&d黏液科技物品&7加入自動銷毀",
                        "&c⚠ 日後撿起此物品時將會立即永久消失"
                )
        );

        placeSlimefunPreview(13);

        registerButton(
                itemsSection,
                "cancel",
                15,
                Material.RED_CONCRETE,
                "&c&l✘ 取消錄入",
                List.of("&7不加入此物品並返回過濾器選單")
        );

        fillBackground();
    }

    private void placeSlimefunPreview(int slot) {
        SlimefunItem sfItem = SlimefunItem.getByItem(previewSource);
        ItemStack icon = (sfItem != null) ? sfItem.getItem().clone() : previewSource.clone();
        icon.setAmount(1);

        ItemMeta meta = icon.getItemMeta();
        if (meta != null) {
            Component sfName = (sfItem != null)
                    ? colorizeLegacySection(sfItem.getItemName())
                    : Component.translatable(icon.translationKey());

            meta.displayName(colorizeItemText("&d&l[黏液科技物品] ").append(sfName));

            List<Component> lore = new ArrayList<>();
            lore.add(colorizeItemText("&7物品識別碼：&f" + (sfItem != null ? sfItem.getId() : filterToken)));
            lore.add(Component.empty());
            lore.add(colorizeItemText("&c&l⚠ 請再次確認是否錄入："));
            lore.add(colorizeItemText("&7錄入後，只要撿起此黏液科技物品"));
            lore.add(colorizeItemText("&7系統將會&c直接銷毀&7而不會進入背包。"));
            meta.lore(lore);
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
            icon.setItemMeta(meta);
        }

        getInventory().setItem(slot, icon);
        slotActions.put(slot, "preview");
    }

    @Override
    public void handleClick(InventoryClickEvent event) {
        String action = slotActions.get(event.getSlot());
        if (action == null) {
            return;
        }

        Player player = (Player) event.getWhoClicked();
        TrashFilterManager filterManager = plugin.getTrashFilterManager();

        switch (action) {
            case "confirm" -> {
                TrashFilterManager.AddResult result = filterManager.addEntry(player, filterToken);
                if (result == TrashFilterManager.AddResult.ADDED) {
                    playSuccessSound(player);
                    sendConfigMessage(
                            plugin,
                            player,
                            "messages.trash-filter-added-sf",
                            "&a已確認並將黏液科技物品加入自動銷毀清單。"
                    );
                } else if (result == TrashFilterManager.AddResult.LIMIT_REACHED) {
                    playErrorSound(player);
                    sendConfigMessage(
                            plugin,
                            player,
                            "messages.trash-filter-limit",
                            "&c你的過濾清單已達上限（最多 %max% 項）。",
                            text -> text.replace("%max%", String.valueOf(filterManager.getMaxEntriesPerPlayer()))
                    );
                } else {
                    playErrorSound(player);
                }
                new TrashFilterMenu(plugin, player, returnPage).open();
            }
            case "cancel" -> {
                playClickSound(player);
                new TrashFilterMenu(plugin, player, returnPage).open();
            }
            default -> {
            }
        }
    }
}