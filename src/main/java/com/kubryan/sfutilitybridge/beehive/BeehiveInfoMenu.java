package com.kubryan.sfutilitybridge.beehive;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import net.kyori.adventure.text.Component;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Beehive;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.BlockState;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.List;

/**
 * 蜂箱／蜂窩內部資訊檢視介面（27 格唯讀介面，Java 與基岩版皆可直接查看）：
 * 顯示箱內蜜蜂數量、蜂蜜等級進度、營火安撫狀態、出口方向與暢通檢查、綁定花朵座標，並提供一鍵重新整理。
 */
public final class BeehiveInfoMenu extends BaseMenu {

    private static final int SLOT_OVERVIEW = 4;
    private static final int SLOT_BEES = 10;
    private static final int SLOT_HONEY = 12;
    private static final int SLOT_CAMPFIRE = 14;
    private static final int SLOT_ENTRANCE = 16;
    private static final int SLOT_FLOWER = 21;
    private static final int SLOT_REFRESH = 22;
    private static final int SLOT_CLOSE = 23;

    private final Block hiveBlock;

    public BeehiveInfoMenu(SFUtilityBridge plugin, Player viewer, Block hiveBlock) {
        super(
                plugin,
                viewer,
                "gui.beehive-info-menu",
                hiveBlock.getType() == Material.BEE_NEST ? "&8&lSFU 終端 &7| &6&l蜂窩內部資訊" : "&8&lSFU 終端 &7| &e&l蜂箱內部資訊",
                27
        );
        this.hiveBlock = hiveBlock;
    }

    @Override
    public void open() {
        if (!isHiveValid()) {
            sendConfigMessage(plugin, viewer, "messages.beehive-missing",
                    "&c此蜂箱已不存在或所在區塊尚未加載。");
            return;
        }
        super.open();
    }

    @Override
    protected void setupItems() {
        if (!isHiveValid()) {
            viewer.closeInventory();
            return;
        }

        // 邊框裝飾
        ItemStack filler = createPane(Material.YELLOW_STAINED_GLASS_PANE);
        for (int i = 0; i < 27; i++) {
            inventory.setItem(i, filler);
        }

        BlockState state = hiveBlock.getState();
        Beehive beehive = (Beehive) state;
        org.bukkit.block.data.type.Beehive hiveData = (org.bukkit.block.data.type.Beehive) hiveBlock.getBlockData();

        boolean isNest = hiveBlock.getType() == Material.BEE_NEST;
        String hiveName = isNest ? "自然蜂窩" : "人工蜂箱";

        int beeCount = beehive.getEntityCount();
        int maxBees = Math.max(1, beehive.getMaxEntities());
        int honeyLevel = hiveData.getHoneyLevel();
        int maxHoney = Math.max(1, hiveData.getMaximumHoneyLevel());
        boolean honeyFull = honeyLevel >= maxHoney;
        boolean sedated = beehive.isSedated();

        BlockFace facing = hiveData.getFacing();
        Block frontBlock = hiveBlock.getRelative(facing);
        boolean entranceClear = frontBlock.isPassable();
        Location flowerLoc = beehive.getFlower();

        // 槽位 4：蜂箱總覽
        setInfoItem(SLOT_OVERVIEW, "noop", hiveBlock.getType(),
                (isNest ? "&6&l" : "&e&l") + hiveName + " 總覽",
                List.of(
                        "&7位置：&f" + hiveBlock.getX() + ", " + hiveBlock.getY() + ", " + hiveBlock.getZ(),
                        "&7箱內蜜蜂：&e" + beeCount + " &7/ &f" + maxBees + " &7隻",
                        "&7蜂蜜等級：&6" + honeyLevel + " &7/ &f" + maxHoney + (honeyFull ? " &a（已滿可採收！）" : ""),
                        "&7營火安撫：" + (sedated ? "&a✔ 安全採收" : "&c✘ 未安撫")
                ));

        // 槽位 10：箱內蜜蜂
        Material beeIcon = beeCount > 0 ? Material.BEE_SPAWN_EGG : Material.BARRIER;
        List<String> beeLore = new ArrayList<>();
        beeLore.add("&7目前在箱內：&e&l" + beeCount + " &7/ &f" + maxBees + " &7隻");
        beeLore.add("&7狀態：" + buildBar(beeCount, maxBees, "&e●", "&8○"));
        beeLore.add("");
        if (beeCount == 0) {
            beeLore.add("&8目前箱內沒有蜜蜂（可能外出採蜜或為空箱）");
        } else if (beeCount >= maxBees) {
            beeLore.add("&a蜂箱住客已滿！");
        } else {
            beeLore.add("&7還可容納 &f" + (maxBees - beeCount) + " &7隻蜜蜂入住");
        }
        ItemStack beeStack = buildInfoStack(beeIcon, "&e&l箱內蜜蜂數量", beeLore);
        beeStack.setAmount(Math.max(1, beeCount));
        inventory.setItem(SLOT_BEES, beeStack);
        slotActions.put(SLOT_BEES, "noop");

        // 槽位 12：蜂蜜等級
        Material honeyIcon = honeyFull ? Material.HONEY_BLOCK : (honeyLevel > 0 ? Material.HONEY_BOTTLE : Material.GLASS_BOTTLE);
        List<String> honeyLore = new ArrayList<>();
        honeyLore.add("&7目前蜂蜜：&6&l" + honeyLevel + " &7/ &f" + maxHoney);
        honeyLore.add("&7進度：" + buildBar(honeyLevel, maxHoney, "&6█", "&8░"));
        honeyLore.add("");
        if (honeyFull) {
            honeyLore.add("&a&l✔ 蜂蜜已滿！");
            honeyLore.add("&7可使用 &f玻璃瓶 &7採收蜂蜜，或用 &f剪刀 &7採收蜂巢");
        } else {
            honeyLore.add("&7距離可採收還差 &e" + (maxHoney - honeyLevel) + " &7階");
        }
        ItemStack honeyStack = buildInfoStack(honeyIcon, "&6&l蜂蜜儲量等級", honeyLore);
        honeyStack.setAmount(Math.max(1, honeyLevel));
        inventory.setItem(SLOT_HONEY, honeyStack);
        slotActions.put(SLOT_HONEY, "noop");

        // 槽位 14：營火安撫狀態
        setInfoItem(SLOT_CAMPFIRE, "noop",
                sedated ? Material.CAMPFIRE : Material.SOUL_CAMPFIRE,
                sedated ? "&a&l營火安撫：已啟用" : "&c&l營火安撫：未偵測到",
                sedated
                        ? List.of(
                                "&7下方偵測到營火煙霧",
                                "&a採收蜂蜜或蜂巢時不會激怒蜜蜂！")
                        : List.of(
                                "&7下方 5 格內未偵測到有效營火",
                                "&c直接採收會激怒箱內蜜蜂！",
                                "&8提示：在蜂箱正下方放置營火即可安撫")
        );

        // 槽位 16：出口方向與暢通檢查
        setInfoItem(SLOT_ENTRANCE, "noop",
                entranceClear ? Material.COMPASS : Material.REDSTONE_BLOCK,
                "&b&l蜂箱出口狀態",
                List.of(
                        "&7出口朝向：&f" + formatFace(facing),
                        "&7前方狀態：" + (entranceClear ? "&a✔ 暢通無阻" : "&c✘ 被方塊擋住！"),
                        entranceClear
                                ? "&8蜜蜂可正常進出蜂箱"
                                : "&e請移除出口前方的阻擋方塊，否則蜜蜂無法進出"
                ));

        // 槽位 21：綁定花朵
        if (flowerLoc != null) {
            int dist = (int) Math.round(hiveBlock.getLocation().distance(flowerLoc));
            setInfoItem(SLOT_FLOWER, "noop", Material.POPPY, "&d&l採蜜花朵紀錄",
                    List.of(
                            "&7花朵座標：&f" + flowerLoc.getBlockX() + ", " + flowerLoc.getBlockY() + ", " + flowerLoc.getBlockZ(),
                            "&7距離蜂箱：&e約 " + dist + " 格"
                    ));
        } else {
            setInfoItem(SLOT_FLOWER, "noop", Material.DEAD_BUSH, "&7採蜜花朵紀錄",
                    List.of(
                            "&8目前尚未紀錄固定花朵位置",
                            "&7在周圍種植花朵可加速蜜蜂產蜜"
                    ));
        }

        // 槽位 22：重新整理
        setInfoItem(SLOT_REFRESH, "refresh", Material.CLOCK, "&b&l重新整理資訊",
                List.of("&7點擊立即重新讀取蜂箱最新狀態"));

        // 槽位 23：關閉
        setInfoItem(SLOT_CLOSE, "close", Material.BARRIER, "&c&l關閉介面",
                List.of("&7點擊關閉此視窗"));
    }

    @Override
    public void handleClick(InventoryClickEvent event) {
        String action = slotActions.get(event.getRawSlot());
        if (action == null || action.equals("noop")) {
            return;
        }
        switch (action) {
            case "refresh" -> {
                playClickSound(viewer);
                inventory.clear();
                slotActions.clear();
                setupItems();
            }
            case "close" -> {
                playClickSound(viewer);
                viewer.closeInventory();
            }
            default -> {
            }
        }
    }

    private boolean isHiveValid() {
        if (hiveBlock == null || !hiveBlock.getWorld().isChunkLoaded(hiveBlock.getX() >> 4, hiveBlock.getZ() >> 4)) {
            return false;
        }
        Material type = hiveBlock.getType();
        if (type != Material.BEEHIVE && type != Material.BEE_NEST) {
            return false;
        }
        return hiveBlock.getState() instanceof Beehive
                && hiveBlock.getBlockData() instanceof org.bukkit.block.data.type.Beehive;
    }

    private void setInfoItem(int slot, String action, Material mat, String name, List<String> loreLines) {
        inventory.setItem(slot, buildInfoStack(mat, name, loreLines));
        slotActions.put(slot, action);
    }

    private ItemStack buildInfoStack(Material mat, String name, List<String> loreLines) {
        ItemStack icon = new ItemStack(mat);
        ItemMeta meta = icon.getItemMeta();
        if (meta != null) {
            meta.displayName(colorizeItemText(name));
            if (!loreLines.isEmpty()) {
                List<Component> lore = new ArrayList<>(loreLines.size());
                for (String line : loreLines) {
                    lore.add(colorizeItemText(line));
                }
                meta.lore(lore);
            }
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
            icon.setItemMeta(meta);
        }
        return icon;
    }

    private ItemStack createPane(Material mat) {
        ItemStack pane = new ItemStack(mat);
        ItemMeta meta = pane.getItemMeta();
        if (meta != null) {
            meta.displayName(Component.text(" "));
            pane.setItemMeta(meta);
        }
        return pane;
    }

    private static String buildBar(int current, int max, String filledSymbol, String emptySymbol) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < max; i++) {
            sb.append(i < current ? filledSymbol : emptySymbol);
        }
        return sb.toString();
    }

    private static String formatFace(BlockFace face) {
        return switch (face) {
            case NORTH -> "北方 (-Z)";
            case SOUTH -> "南方 (+Z)";
            case EAST -> "東方 (+X)";
            case WEST -> "西方 (-X)";
            default -> face.name();
        };
    }
}
