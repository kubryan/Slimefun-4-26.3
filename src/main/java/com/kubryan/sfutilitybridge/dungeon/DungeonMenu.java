package com.kubryan.sfutilitybridge.dungeon;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.dungeon.DungeonModels.DifficultyDef;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;

/**
 * 地牢實例入口與難度選擇 GUI（27 格）。
 */
public final class DungeonMenu extends BaseMenu {

    private final DungeonManager manager;
    private static final int[] DIFF_SLOTS = {11, 13, 15};

    public DungeonMenu(SFUtilityBridge plugin, Player viewer, DungeonManager manager) {
        super(plugin, viewer, "gui.dungeon-menu", "&5&l⚔ 虛空地牢實例", 27);
        this.manager = manager;
    }

    @Override
    protected void setupItems() {
        ItemStack bg = makeItem(Material.BLACK_STAINED_GLASS_PANE, " ", List.of());
        for (int i = 0; i < inventory.getSize(); i++) {
            inventory.setItem(i, bg);
        }

        List<DifficultyDef> diffs = new ArrayList<>(manager.getConfig().getDifficulties().values());
        for (int i = 0; i < diffs.size() && i < DIFF_SLOTS.length; i++) {
            DifficultyDef d = diffs.get(i);
            Material mat = switch (i) {
                case 0 -> Material.IRON_SWORD;
                case 1 -> Material.DIAMOND_SWORD;
                default -> Material.NETHERITE_SWORD;
            };
            int slot = DIFF_SLOTS[i];
            inventory.setItem(slot, makeItem(
                    mat,
                    "&e&l難度：" + d.label(),
                    List.of(
                            "&7怪物血量：&f" + String.format("%.1f×", d.mobHealthMult())
                                    + " &8| &7Boss 血量：&f" + String.format("%.1f×", d.bossHealthMult()),
                            "&7戰利品階級加成：&d+" + d.lootTierBonus(),
                            "&7入場鑰匙：&b" + manager.getConfig().getEntryKeyDisplayName() + " ×" + d.keyAmount(),
                            "&8▸ 死亡採假死保護（保留裝備、回入口房）",
                            "",
                            "&e▸ 點擊建立並進入地牢實例"
                    )
            ));
            slotActions.put(slot, "start:" + d.id());
        }

        if (manager.getInstanceOfPlayer(viewer.getUniqueId()) != null) {
            inventory.setItem(22, makeItem(
                    Material.ENDER_PEARL,
                    "&a&l重返進行中的地牢",
                    List.of("&e▸ 點擊傳回入口房")
            ));
            slotActions.put(22, "return");
        } else {
            inventory.setItem(22, makeItem(
                    Material.BOOK,
                    "&b地牢說明",
                    List.of(
                            "&7純原生虛空實例，目前在線實例：&e"
                                    + manager.getActiveInstanceCount() + " / " + manager.getConfig().getMaxConcurrentInstances(),
                            "&8入場鑰匙於實例完全就緒後才會扣除",
                            "&8指令：/dungeon [return|leave]"
                    )
            ));
            slotActions.put(22, "noop");
        }
    }

    @Override
    public void handleClick(InventoryClickEvent event) {
        String action = slotActions.get(event.getRawSlot());
        if (action == null || action.equals("noop")) {
            return;
        }
        if (action.equals("return")) {
            viewer.closeInventory();
            manager.returnToInstance(viewer);
            return;
        }
        if (action.startsWith("start:")) {
            String diffId = action.substring(6);
            viewer.playSound(viewer.getLocation(), Sound.UI_BUTTON_CLICK, 0.8f, 1.2f);
            viewer.closeInventory();
            manager.startSoloRun(viewer, diffId);
        }
    }

    private static ItemStack makeItem(Material mat, String name, List<String> loreLines) {
        ItemStack s = new ItemStack(mat, 1);
        var meta = s.getItemMeta();
        if (meta != null) {
            meta.displayName(colorizeItemText(name));
            if (!loreLines.isEmpty()) {
                List<Component> comps = new ArrayList<>(loreLines.size());
                for (String line : loreLines) comps.add(colorizeItemText(line));
                meta.lore(comps);
            }
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
            s.setItemMeta(meta);
        }
        return s;
    }
}
