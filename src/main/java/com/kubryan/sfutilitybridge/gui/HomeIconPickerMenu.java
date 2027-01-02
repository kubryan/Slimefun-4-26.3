package com.kubryan.sfutilitybridge.gui;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.service.HomeService;
import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.List;

/**
 * 家園自訂圖示選擇介面（36 格）：
 * 提供 21 種常用主題圖示、使用目前主手物品，以及恢復預設床鋪圖示。
 */
public final class HomeIconPickerMenu extends BaseMenu {

    public record PresetIcon(Material material, String label) {
    }

    public static final List<PresetIcon> PRESET_ICONS = List.of(
            new PresetIcon(Material.RED_BED, "紅色床鋪"),
            new PresetIcon(Material.CYAN_BED, "青色床鋪"),
            new PresetIcon(Material.GRASS_BLOCK, "草地基地"),
            new PresetIcon(Material.OAK_LOG, "森林木屋"),
            new PresetIcon(Material.WHEAT, "麥穗農場"),
            new PresetIcon(Material.CARROT, "牧場莊園"),
            new PresetIcon(Material.DIAMOND_PICKAXE, "礦坑入口"),
            new PresetIcon(Material.CHEST, "倉儲中心"),
            new PresetIcon(Material.ANVIL, "鍛造工坊"),
            new PresetIcon(Material.ENCHANTING_TABLE, "附魔密室"),
            new PresetIcon(Material.BOOKSHELF, "圖書館"),
            new PresetIcon(Material.NETHER_BRICKS, "地獄據點"),
            new PresetIcon(Material.BLAZE_ROD, "烈焰塔"),
            new PresetIcon(Material.END_STONE, "終界基地"),
            new PresetIcon(Material.ENDER_EYE, "終界祭壇"),
            new PresetIcon(Material.PRISMARINE_BRICKS, "海底神殿"),
            new PresetIcon(Material.FISHING_ROD, "釣魚碼頭"),
            new PresetIcon(Material.BEACON, "信標廣場"),
            new PresetIcon(Material.EMERALD, "交易市集"),
            new PresetIcon(Material.AMETHYST_CLUSTER, "晶洞秘境"),
            new PresetIcon(Material.CHERRY_SAPLING, "櫻花庭園")
    );

    private static final int[] PRESET_SLOTS = {
            1, 2, 3, 4, 5, 6, 7,
            10, 11, 12, 13, 14, 15, 16,
            19, 20, 21, 22, 23, 24, 25
    };

    private static final int HAND_SLOT = 29;
    private static final int RESET_SLOT = 31;
    private static final int BACK_SLOT = 33;

    private final String homeName;
    private final int returnPage;
    private final HomeMenu.ClickMode returnMode;
    private final String searchQuery;
    private final HomeMenu.SortMode sortMode;

    public HomeIconPickerMenu(
            SFUtilityBridge plugin,
            Player viewer,
            String homeName,
            int returnPage,
            HomeMenu.ClickMode returnMode,
            String searchQuery,
            HomeMenu.SortMode sortMode
    ) {
        super(plugin, viewer, "gui.home-icon-picker", "&8&lSFU 終端 &7| &b&l更換圖示 &7· &f&l" + homeName, 36);
        this.homeName = homeName;
        this.returnPage = returnPage;
        this.returnMode = returnMode;
        this.searchQuery = searchQuery;
        this.sortMode = sortMode;
    }

    @Override
    protected void setupItems() {
        ItemStack pane = makeItem(Material.GRAY_STAINED_GLASS_PANE, " ", List.of());
        for (int i = 0; i < inventory.getSize(); i++) {
            inventory.setItem(i, pane);
        }

        for (int i = 0; i < PRESET_ICONS.size() && i < PRESET_SLOTS.length; i++) {
            PresetIcon preset = PRESET_ICONS.get(i);
            int slot = PRESET_SLOTS[i];
            inventory.setItem(slot, makeItem(
                    preset.material(),
                    "&a" + preset.label(),
                    List.of("&7點擊將家園「&f" + homeName + "&7」圖示設為此圖示")
            ));
            slotActions.put(slot, "preset:" + preset.material().name());
        }

        ItemStack mainHand = viewer.getInventory().getItemInMainHand();
        boolean hasHandItem = !mainHand.getType().isAir() && mainHand.getType().isItem();
        inventory.setItem(HAND_SLOT, makeItem(
                hasHandItem ? mainHand.getType() : Material.BARRIER,
                hasHandItem ? "&e&l使用目前主手物品" : "&7主手目前為空",
                hasHandItem
                        ? List.of("&7材質：&f" + mainHand.getType().name(), "&e▸ 點擊套用為主手物品圖示")
                        : List.of("&8手持任一物品再打開此選單即可自訂任意圖示")
        ));
        slotActions.put(HAND_SLOT, hasHandItem ? "use-hand" : "noop");

        inventory.setItem(RESET_SLOT, makeItem(
                Material.LIGHT_GRAY_BED,
                "&f&l恢復預設床鋪圖示",
                List.of("&7移除自訂圖示設定")
        ));
        slotActions.put(RESET_SLOT, "reset");

        inventory.setItem(BACK_SLOT, makeItem(
                Material.ARROW,
                "&e◀ 返回家園清單",
                List.of()
        ));
        slotActions.put(BACK_SLOT, "back");
    }

    @Override
    public void handleClick(InventoryClickEvent event) {
        String action = slotActions.get(event.getRawSlot());
        if (action == null || action.equals("noop")) {
            return;
        }
        HomeService homeService = plugin.getServiceManager().getHomeService();
        if (action.equals("back")) {
            playClickSound(viewer);
            reopenHomeMenu();
            return;
        }
        Material chosen = null;
        if (action.startsWith("preset:")) {
            chosen = Material.matchMaterial(action.substring("preset:".length()));
        } else if (action.equals("use-hand")) {
            ItemStack hand = viewer.getInventory().getItemInMainHand();
            if (!hand.getType().isAir() && hand.getType().isItem()) {
                chosen = hand.getType();
            } else {
                playErrorSound(viewer);
                return;
            }
        } else if (action.equals("reset")) {
            chosen = null;
        } else {
            return;
        }

        playSuccessSound(viewer);
        var future = homeService.setHomeIcon(viewer, homeName, chosen);
        executeServiceAction(viewer, future, false);
        future.whenComplete((res, err) ->
                plugin.getServer().getScheduler().runTask(plugin, () -> {
                    if (viewer.isOnline()) {
                        reopenHomeMenu();
                    }
                })
        );
    }

    private void reopenHomeMenu() {
        new HomeMenu(plugin, viewer, returnPage, returnMode, searchQuery, sortMode).open();
    }

    private static ItemStack makeItem(Material mat, String name, List<String> loreLines) {
        ItemStack stack = new ItemStack(mat, 1);
        ItemMeta meta = stack.getItemMeta();
        if (meta != null) {
            meta.displayName(colorizeItemText(name));
            if (!loreLines.isEmpty()) {
                List<Component> lore = new ArrayList<>(loreLines.size());
                for (String line : loreLines) lore.add(colorizeItemText(line));
                meta.lore(lore);
            }
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
            stack.setItemMeta(meta);
        }
        return stack;
    }
}
