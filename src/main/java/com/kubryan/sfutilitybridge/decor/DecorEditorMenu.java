package com.kubryan.sfutilitybridge.decor;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import net.kyori.adventure.text.Component;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Rotation;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Entity;
import org.bukkit.entity.ItemFrame;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.List;

/**
 * 盔甲座與展示框裝飾編輯器 GUI（27 格，Java 與基岩皆可單擊操作）。
 */
public final class DecorEditorMenu extends BaseMenu {

    private final Entity target;

    public DecorEditorMenu(SFUtilityBridge plugin, Player viewer, Entity target) {
        super(
                plugin,
                viewer,
                "gui.decor-editor-menu",
                target instanceof ArmorStand ? "&8&lSFU 終端 &7| &6&l盔甲座編輯器" : "&8&lSFU 終端 &7| &b&l展示框編輯器",
                27
        );
        this.target = target;
    }

    @Override
    protected void setupItems() {
        if (target == null || !target.isValid() || target.isDead()) {
            viewer.closeInventory();
            return;
        }
        ItemStack pane = new ItemStack(Material.GRAY_STAINED_GLASS_PANE);
        ItemMeta pm = pane.getItemMeta();
        if (pm != null) {
            pm.displayName(Component.text(" "));
            pane.setItemMeta(pm);
        }
        for (int i = 0; i < 27; i++) {
            inventory.setItem(i, pane);
        }

        if (target instanceof ArmorStand stand) {
            setupArmorStandMenu(stand);
        } else if (target instanceof ItemFrame frame) {
            setupItemFrameMenu(frame);
        }
        setBtn(22, "close", Material.BARRIER, "&c&l關閉編輯器", List.of());
    }

    private void setupArmorStandMenu(ArmorStand stand) {
        boolean locked = DecorEditorManager.isArmorStandLocked(stand);
        setBtn(2, "as_arms", stand.hasArms() ? Material.STICK : Material.BONE,
                "&e顯示手臂：" + badge(stand.hasArms()), List.of("&e▸ 點擊切換是否顯示雙手"));
        setBtn(3, "as_plate", stand.hasBasePlate() ? Material.SMOOTH_STONE_SLAB : Material.GRAY_DYE,
                "&e底部石板：" + badge(stand.hasBasePlate()), List.of("&e▸ 點擊切換顯示或隱藏底座"));
        setBtn(4, "as_small", stand.isSmall() ? Material.TOTEM_OF_UNDYING : Material.ARMOR_STAND,
                "&e迷你尺寸：" + badge(stand.isSmall()), List.of("&e▸ 點擊切換一般／迷你盔甲座"));
        setBtn(5, "as_gravity", stand.hasGravity() ? Material.ANVIL : Material.FEATHER,
                "&e重力影響：" + badge(stand.hasGravity()), List.of("&e▸ 關閉後可懸空擺放裝飾"));
        setBtn(6, "as_lock", locked ? Material.IRON_DOOR : Material.OAK_DOOR,
                "&c鎖定裝備防誤拿：" + badge(locked), List.of("&e▸ 開啟後禁止直接點擊拿取裝備"));

        setBtn(10, "pose_default", Material.ARMOR_STAND, "&f姿勢：立正", List.of("&e▸ 點擊套用"));
        setBtn(11, "pose_salute", Material.SHIELD, "&b姿勢：敬禮", List.of("&e▸ 點擊套用"));
        setBtn(12, "pose_combat", Material.DIAMOND_SWORD, "&c姿勢：持劍戰鬥", List.of("&e▸ 點擊套用"));
        setBtn(13, "pose_sit", Material.OAK_STAIRS, "&a姿勢：坐姿", List.of("&e▸ 點擊套用"));
        setBtn(14, "pose_run", Material.LEATHER_BOOTS, "&e姿勢：奔跑", List.of("&e▸ 點擊套用"));
        setBtn(15, "rot_left", Material.ARROW, "&b向左旋轉 15°", List.of("&e▸ 點擊微調朝向"));
        setBtn(16, "rot_right", Material.SPECTRAL_ARROW, "&b向右旋轉 15°", List.of("&e▸ 點擊微調朝向"));
    }

    private void setupItemFrameMenu(ItemFrame frame) {
        boolean invisible = !frame.isVisible();
        boolean fixed = frame.isFixed();
        setBtn(11, "if_invisible", invisible ? Material.GLASS : Material.ITEM_FRAME,
                "&b隱形展示框：" + badge(invisible),
                List.of("&7開啟後隱藏展示框外框，只顯示內部物品", "&e▸ 點擊切換"));
        setBtn(13, "if_fixed", fixed ? Material.BEDROCK : Material.OAK_PLANKS,
                "&c鎖定防誤拆／旋轉：" + badge(fixed),
                List.of("&7開啟後無法誤敲掉落或誤點旋轉（仍可蹲下空手右鍵編輯）", "&e▸ 點擊切換"));
        setBtn(15, "if_rotate", Material.COMPASS,
                "&e旋轉內部物品 &7(" + frame.getRotation().name() + ")",
                List.of("&e▸ 點擊順時針旋轉 45°"));
    }

    private void setBtn(int slot, String action, Material mat, String name, List<String> loreLines) {
        ItemStack icon = new ItemStack(mat);
        ItemMeta meta = icon.getItemMeta();
        if (meta != null) {
            meta.displayName(colorizeItemText(name));
            if (!loreLines.isEmpty()) {
                List<Component> lore = new ArrayList<>(loreLines.size());
                for (String s : loreLines) lore.add(colorizeItemText(s));
                meta.lore(lore);
            }
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
            icon.setItemMeta(meta);
        }
        inventory.setItem(slot, icon);
        slotActions.put(slot, action);
    }

    private static String badge(boolean on) {
        return on ? "&a✔ 開啟" : "&7✘ 關閉";
    }

    @Override
    public void handleClick(InventoryClickEvent event) {
        String action = slotActions.get(event.getRawSlot());
        if (action == null || action.equals("noop")) return;
        if ("close".equals(action)) {
            playClickSound(viewer);
            viewer.closeInventory();
            return;
        }
        if (target == null || !target.isValid() || target.isDead()) {
            viewer.closeInventory();
            return;
        }

        if (target instanceof ArmorStand stand) {
            switch (action) {
                case "as_arms" -> stand.setArms(!stand.hasArms());
                case "as_plate" -> stand.setBasePlate(!stand.hasBasePlate());
                case "as_small" -> stand.setSmall(!stand.isSmall());
                case "as_gravity" -> stand.setGravity(!stand.hasGravity());
                case "as_lock" -> DecorEditorManager.setArmorStandLocked(stand, !DecorEditorManager.isArmorStandLocked(stand));
                case "pose_default" -> DecorEditorManager.applyPresetPose(stand, "default");
                case "pose_salute" -> DecorEditorManager.applyPresetPose(stand, "salute");
                case "pose_combat" -> DecorEditorManager.applyPresetPose(stand, "combat");
                case "pose_sit" -> DecorEditorManager.applyPresetPose(stand, "sit");
                case "pose_run" -> DecorEditorManager.applyPresetPose(stand, "run");
                case "rot_left" -> rotateStand(stand, -15f);
                case "rot_right" -> rotateStand(stand, 15f);
                default -> { return; }
            }
            playClickSound(viewer);
            refresh();
        } else if (target instanceof ItemFrame frame) {
            switch (action) {
                case "if_invisible" -> frame.setVisible(!frame.isVisible());
                case "if_fixed" -> frame.setFixed(!frame.isFixed());
                case "if_rotate" -> {
                    Rotation[] rots = Rotation.values();
                    frame.setRotation(rots[(frame.getRotation().ordinal() + 1) % rots.length]);
                }
                default -> { return; }
            }
            playClickSound(viewer);
            refresh();
        }
    }

    private static void rotateStand(ArmorStand stand, float deltaYaw) {
        Location loc = stand.getLocation();
        loc.setYaw(loc.getYaw() + deltaYaw);
        stand.teleport(loc);
    }

    private void refresh() {
        inventory.clear();
        slotActions.clear();
        setupItems();
    }
}
