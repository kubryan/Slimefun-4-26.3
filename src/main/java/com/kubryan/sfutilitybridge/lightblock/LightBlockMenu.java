package com.kubryan.sfutilitybridge.lightblock;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.type.Light;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.BlockDataMeta;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.List;

/**
 * 生存光源方塊（SFU_LIGHT_BLOCK）Java 版精簡編輯介面（27 格）：
 * <ul>
 *     <li>模式 A（手持堆疊）：修改主手該疊光源方塊的預設放置亮度（0～15）。</li>
 *     <li>模式 B（已放置方塊）：即時修改目標光源方塊的亮度（0～15）或一鍵回收（退還預設亮度 15）。</li>
 *     <li>兩種模式皆附帶「周圍光源顯示」快速開關，純單擊操作，過濾 Q／數字鍵／F 誤觸。</li>
 * </ul>
 */
public final class LightBlockMenu extends BaseMenu {

    public enum Mode {
        HELD_STACK,
        PLACED_BLOCK
    }

    private static final int SLOT_INFO = 8;
    private static final int SLOT_VISION_TOGGLE = 17;
    private static final int SLOT_RETRIEVE = 21;
    private static final int SLOT_CLOSE_HELD = 22;
    private static final int SLOT_CLOSE_PLACED = 23;

    private final LightBlockManager manager;
    private final Mode mode;
    private final Block targetBlock;

    private LightBlockMenu(
            SFUtilityBridge plugin,
            LightBlockManager manager,
            Player viewer,
            Mode mode,
            Block targetBlock,
            String title
    ) {
        super(plugin, viewer, null, title, 27);
        this.manager = manager;
        this.mode = mode;
        this.targetBlock = targetBlock;
    }

    public static LightBlockMenu forHeldStack(SFUtilityBridge plugin, LightBlockManager manager, Player viewer) {
        return new LightBlockMenu(plugin, manager, viewer, Mode.HELD_STACK, null, "&8&lSFU 終端 &7| &e&l光源預設亮度");
    }

    public static LightBlockMenu forPlacedBlock(SFUtilityBridge plugin, LightBlockManager manager, Player viewer, Block block) {
        return new LightBlockMenu(plugin, manager, viewer, Mode.PLACED_BLOCK, block, "&8&lSFU 終端 &7| &e&l光源方塊編輯器");
    }

    @Override
    protected void setupItems() {
        int currentLevel = resolveCurrentLevel();
        boolean waterlogged = isTargetWaterlogged();

        // 底部邊框裝飾
        ItemStack border = buildSimpleItem(Material.GRAY_STAINED_GLASS_PANE, "&8", List.of(), false);
        for (int s = 18; s < 27; s++) {
            inventory.setItem(s, border);
        }

        // 0..7 置於第 1 排（Slot 0..7）；8..15 置於第 2 排（Slot 9..16）
        for (int level = 0; level <= 15; level++) {
            int slot = (level < 8) ? level : (level + 1);
            boolean selected = (level == currentLevel);
            inventory.setItem(slot, buildLevelIcon(level, selected));
            slotActions.put(slot, "level:" + level);
        }

        // Slot 8：目前狀態資訊
        if (mode == Mode.HELD_STACK) {
            ItemStack hand = viewer.getInventory().getItemInMainHand();
            int qty = LightBlockManager.isLightBlockItem(hand) ? hand.getAmount() : 0;
            inventory.setItem(SLOT_INFO, buildSimpleItem(
                    Material.GLOWSTONE,
                    "&6&l手持堆疊狀態",
                    List.of(
                            "&7目前預設亮度：" + LightBlockPolicy.colorCodeForLevel(currentLevel) + currentLevel + " &8/ 15",
                            "&7此疊數量：&f" + qty + " &7個",
                            "",
                            "&8點擊左側 0～15 光泡即可套用至整疊",
                            "&8之後連續放置皆為此亮度"
                    ),
                    false
            ));
        } else {
            String coords = (targetBlock != null)
                    ? targetBlock.getX() + ", " + targetBlock.getY() + ", " + targetBlock.getZ()
                    : "-";
            inventory.setItem(SLOT_INFO, buildSimpleItem(
                    Material.GLOWSTONE,
                    "&6&l目標光源資訊",
                    List.of(
                            "&7座標：&f(" + coords + ")",
                            "&7目前亮度：" + LightBlockPolicy.colorCodeForLevel(currentLevel) + currentLevel + " &8/ 15",
                            "&7含水狀態：" + (waterlogged ? "&b含水中（水下照明）" : "&7無"),
                            "",
                            "&8點擊左側 0～15 即時套用亮度"
                    ),
                    false
            ));
        }

        // Slot 17：周圍光源顯示模式快速開關
        boolean visionOn = manager.isVisionEnabled(viewer);
        inventory.setItem(SLOT_VISION_TOGGLE, buildSimpleItem(
                visionOn ? Material.ENDER_EYE : Material.ENDER_PEARL,
                visionOn ? "&a&l周圍光源顯示 &7[&a開啟中&7]" : "&7&l周圍光源顯示 &7[&8已關閉&7]",
                List.of(
                        "&7在半徑 &e" + manager.getVisionRadius() + " &7格內標示所有已放置光源",
                        "&8等同指令 /sfu light，登出後自動關閉",
                        "",
                        visionOn ? "&e▸ 點擊關閉光源顯示" : "&e▸ 點擊開啟光源顯示"
                ),
                visionOn
        ));
        slotActions.put(SLOT_VISION_TOGGLE, "toggle-vision");

        // 底部動作按鈕
        if (mode == Mode.PLACED_BLOCK) {
            inventory.setItem(SLOT_RETRIEVE, buildSimpleItem(
                    Material.HOPPER,
                    "&c&l回收此光源方塊",
                    List.of(
                            "&7移除此格光源方塊" + (waterlogged ? "（並還原原本水方塊）" : ""),
                            "&7自動退還 &e1 個預設亮度 15 光源方塊 &7至背包",
                            "&8（背包滿格時掉落於該位置）",
                            "",
                            "&e▸ 點擊立即回收"
                    ),
                    false
            ));
            slotActions.put(SLOT_RETRIEVE, "retrieve");

            inventory.setItem(SLOT_CLOSE_PLACED, buildSimpleItem(Material.BARRIER, "&7關閉介面", List.of(), false));
            slotActions.put(SLOT_CLOSE_PLACED, "close");
        } else {
            inventory.setItem(SLOT_CLOSE_HELD, buildSimpleItem(Material.BARRIER, "&7關閉介面", List.of(), false));
            slotActions.put(SLOT_CLOSE_HELD, "close");
        }
    }

    @Override
    public void handleClick(InventoryClickEvent event) {
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player)) {
            return;
        }
        // 過濾 Q／數字鍵／F／雙擊等非單擊操作防誤觸
        ClickType clickType = event.getClick();
        if (clickType != ClickType.LEFT && clickType != ClickType.RIGHT) {
            return;
        }
        int slot = event.getRawSlot();
        if (slot < 0 || slot >= inventory.getSize()) {
            return;
        }
        String action = slotActions.get(slot);
        if (action == null) {
            return;
        }

        if ("close".equals(action)) {
            playClickSound(player);
            player.closeInventory();
            return;
        }

        if ("toggle-vision".equals(action)) {
            manager.toggleVision(player);
            open();
            return;
        }

        if ("retrieve".equals(action) && mode == Mode.PLACED_BLOCK) {
            if (manager.retrievePlacedBlock(player, targetBlock)) {
                player.closeInventory();
            } else {
                playErrorSound(player);
                player.closeInventory();
            }
            return;
        }

        if (action.startsWith("level:")) {
            int chosenLevel;
            try {
                chosenLevel = Integer.parseInt(action.substring("level:".length()));
            } catch (NumberFormatException ex) {
                return;
            }
            if (mode == Mode.HELD_STACK) {
                if (manager.updateHeldStackLevel(player, chosenLevel)) {
                    open();
                } else {
                    playErrorSound(player);
                    player.closeInventory();
                }
            } else {
                if (manager.updatePlacedBlockLevel(player, targetBlock, chosenLevel)) {
                    open();
                } else {
                    playErrorSound(player);
                    player.closeInventory();
                }
            }
        }
    }

    private int resolveCurrentLevel() {
        if (mode == Mode.HELD_STACK) {
            return manager.readItemLevel(viewer.getInventory().getItemInMainHand());
        }
        if (targetBlock != null && targetBlock.getType() == Material.LIGHT && targetBlock.getBlockData() instanceof Light light) {
            return LightBlockPolicy.clampLevel(light.getLevel());
        }
        return LightBlockPolicy.DEFAULT_LEVEL;
    }

    private boolean isTargetWaterlogged() {
        return mode == Mode.PLACED_BLOCK
                && targetBlock != null
                && targetBlock.getType() == Material.LIGHT
                && targetBlock.getBlockData() instanceof Light light
                && light.isWaterlogged();
    }

    private ItemStack buildLevelIcon(int level, boolean selected) {
        ItemStack icon = new ItemStack(Material.LIGHT, 1);
        ItemMeta meta = icon.getItemMeta();
        if (meta != null) {
            String title = LightBlockPolicy.colorCodeForLevel(level) + "亮度 " + level
                    + (selected ? " &a✔" : "");
            meta.displayName(colorizeItemText(title));

            List<String> lines = new ArrayList<>();
            if (level == 0) {
                lines.add("&7不發光（僅保留隱形光源佔位）");
            } else if (level <= 5) {
                lines.add("&7微弱氣氛光（約等於微光／弱紅石火把）");
            } else if (level <= 10) {
                lines.add("&7柔和室內光（適合氛圍與局部補光）");
            } else if (level <= 14) {
                lines.add("&7明亮照明（約等於火把等級亮度）");
            } else {
                lines.add("&7最高亮度（等於螢光石／燈籠滿亮度）");
            }
            lines.add("");
            lines.add(selected ? "&a✔ 目前已套用此亮度" : "&e▸ 點擊套用亮度 " + level);

            List<Component> lore = new ArrayList<>(lines.size());
            for (String line : lines) {
                lore.add(colorizeItemText(line));
            }
            meta.lore(lore);

            if (meta instanceof BlockDataMeta bdm) {
                BlockData data = Material.LIGHT.createBlockData();
                if (data instanceof Light lightData) {
                    lightData.setLevel(level);
                    bdm.setBlockData(lightData);
                }
            }
            if (selected) {
                meta.addEnchant(Enchantment.UNBREAKING, 1, true);
                meta.addItemFlags(ItemFlag.HIDE_ENCHANTS);
            }
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
            icon.setItemMeta(meta);
        }
        return icon;
    }

    private ItemStack buildSimpleItem(Material material, String name, List<String> loreLines, boolean glint) {
        ItemStack item = new ItemStack(material, 1);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.displayName(colorizeItemText(name));
            if (loreLines != null && !loreLines.isEmpty()) {
                List<Component> lore = new ArrayList<>(loreLines.size());
                for (String line : loreLines) {
                    lore.add(colorizeItemText(line));
                }
                meta.lore(lore);
            }
            if (glint) {
                meta.addEnchant(Enchantment.UNBREAKING, 1, true);
                meta.addItemFlags(ItemFlag.HIDE_ENCHANTS);
            }
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
            item.setItemMeta(meta);
        }
        return item;
    }
}
