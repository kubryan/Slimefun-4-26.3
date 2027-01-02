package com.kubryan.sfutilitybridge.gui;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.waypoint.WaypointManager;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.List;

/**
 * 手動輸入座標建立路徑點：第一步選擇目標世界（預設標記目前世界），選擇後透過聊天輸入 X Y Z [選填名稱]。
 */
public class WaypointWorldSelectMenu extends BaseMenu {

    public WaypointWorldSelectMenu(SFUtilityBridge plugin, Player viewer) {
        super(plugin, viewer, "gui.waypoint-world-menu", "&8&lSFU 終端 &7| &b&l路徑點目標世界", 36);
    }

    @Override
    protected void setupItems() {
        List<World> worlds = new ArrayList<>(Bukkit.getWorlds());
        World currentWorld = viewer.getWorld();
        worlds.sort((a, b) -> {
            if (a.equals(currentWorld)) return -1;
            if (b.equals(currentWorld)) return 1;
            return a.getName().compareToIgnoreCase(b.getName());
        });

        int[] slots = {10, 11, 12, 13, 14, 15, 16, 19, 20, 21, 22, 23, 24, 25};
        for (int i = 0; i < Math.min(worlds.size(), slots.length); i++) {
            World world = worlds.get(i);
            boolean isCurrent = world.equals(currentWorld);
            String alias = formatWorldDisplay(plugin, world.getName(), true);
            Material mat = switch (world.getEnvironment()) {
                case NETHER -> Material.NETHERRACK;
                case THE_END -> Material.END_STONE;
                default -> Material.GRASS_BLOCK;
            };

            ItemStack icon = new ItemStack(mat);
            ItemMeta meta = icon.getItemMeta();
            if (meta != null) {
                meta.displayName(colorizeItemText((isCurrent ? "&a&l[目前世界] " : "&b&l") + alias));
                List<Component> lore = new ArrayList<>();
                lore.add(colorizeItemText("&7世界識別名：&f" + world.getName()));
                lore.add(colorizeItemText("&7允許高度 Y：&e" + world.getMinHeight() + " &7~ &e" + (world.getMaxHeight() - 1)));
                lore.add(Component.empty());
                lore.add(colorizeItemText("&e▸ 點擊選擇此世界並輸入 X Y Z 座標"));
                meta.lore(lore);
                meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
                if (isCurrent) {
                    meta.setEnchantmentGlintOverride(true);
                }
                icon.setItemMeta(meta);
            }
            inventory.setItem(slots[i], icon);
            slotActions.put(slots[i], "world:" + world.getName());
        }

        registerButton(null, "back", 31, Material.ARROW, "&7&l返回路徑點清單", List.of());
        fillBackground();
    }

    @Override
    public void handleClick(InventoryClickEvent event) {
        String action = slotActions.get(event.getSlot());
        if (action == null) {
            return;
        }
        if ("back".equals(action)) {
            playClickSound(viewer);
            new WaypointMenu(plugin, viewer).open();
            return;
        }
        if (action.startsWith("world:")) {
            String worldName = action.substring("world:".length());
            playClickSound(viewer);
            promptManualCoordinates(worldName);
        }
    }

    private void promptManualCoordinates(String worldName) {
        String alias = formatWorldDisplay(plugin, worldName, true);
        plugin.getChatInputManager().requestInput(
                viewer,
                "messages.waypoint-manual-input-prompt",
                "&b已選擇世界「&f" + alias + "&b」，請在聊天室輸入座標：&eX Y Z [選填名稱]\n"
                        + "&7範例：&f120 64 -350 石油礦區 &8（輸入 &ccancel &8取消，%timeout% 秒後逾時）",
                rawInput -> handleParsedInput(worldName, rawInput),
                () -> new WaypointMenu(plugin, viewer).open()
        );
    }

    private void handleParsedInput(String worldName, String rawInput) {
        WaypointManager wm = plugin.getWaypointManager();
        if (wm == null) {
            return;
        }
        String[] parts = rawInput.trim().split("\\s+", 4);
        if (parts.length < 3) {
            playErrorSound(viewer);
            viewer.sendMessage(colorizeItemText("&c格式錯誤！請至少輸入三個數字：&eX Y Z &7（可選第 4 欄為名稱），例如：&f120 64 -350 礦洞"));
            promptManualCoordinates(worldName);
            return;
        }

        int x;
        int y;
        int z;
        try {
            x = (int) Math.round(Double.parseDouble(parts[0]));
            y = (int) Math.round(Double.parseDouble(parts[1]));
            z = (int) Math.round(Double.parseDouble(parts[2]));
        } catch (NumberFormatException ex) {
            playErrorSound(viewer);
            viewer.sendMessage(colorizeItemText("&c座標必須為有效數字！請重新輸入 &eX Y Z [選填名稱]&c。"));
            promptManualCoordinates(worldName);
            return;
        }

        String customName = parts.length >= 4 ? parts[3].trim() : null;
        WaypointManager.CreateResult result = wm.createWaypointManual(viewer, worldName, x, y, z, customName);
        if (result.success() && result.waypoint() != null) {
            playSuccessSound(viewer);
            sendConfigMessage(
                    plugin,
                    viewer,
                    "messages.waypoint-created",
                    "&a已建立探索路徑點「&f%name%&a」並開啟羅盤導航。",
                    s -> s.replace("%name%", result.waypoint().name())
            );
            new WaypointMenu(plugin, viewer).open();
        } else {
            playErrorSound(viewer);
            viewer.sendMessage(colorizeItemText(result.errorMessage() != null ? result.errorMessage() : "&c建立路徑點失敗。"));
            new WaypointMenu(plugin, viewer).open();
        }
    }
}
