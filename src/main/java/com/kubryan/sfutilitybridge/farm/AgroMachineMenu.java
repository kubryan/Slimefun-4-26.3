package com.kubryan.sfutilitybridge.farm;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import com.kubryan.sfutilitybridge.storage.StorageNetworkManager;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.Tag;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.List;

/**
 * 自動化農牧擴充 5 台機器通用 54 格管理介面（Java 與基岩版皆可直接操作）。
 */
public final class AgroMachineMenu extends BaseMenu {

    private static final int SLOT_TOGGLE = 0;
    private static final int SLOT_OPTION = 2;
    private static final int SLOT_DESTROY_FILTER = 3;
    private static final int SLOT_STATUS = 4;
    private static final int SLOT_PREVIEW = 6;
    private static final int SLOT_COLLECT_ALL = 7;
    private static final int SLOT_TOOL = 8;
    private static final int SLOT_COLLECT_EXP = 48;
    private static final int SLOT_CLOSE = 49;

    private final AgroMachineService service;
    private final AgroMachineRecord record;

    public AgroMachineMenu(SFUtilityBridge plugin, AgroMachineService service, Player viewer, AgroMachineRecord record) {
        super(plugin, viewer, "gui.agro-machine-menu", "&8&lSFU 終端 &7| &a&l" + record.getType().getDisplayName(), 54);
        this.service = service;
        this.record = record;
    }

    public AgroMachineRecord getRecord() {
        return record;
    }

    @Override
    protected void setupItems() {
        AgroMachineType type = record.getType();
        World world = Bukkit.getWorld(record.getWorldName());
        Block block = (world != null) ? world.getBlockAt(record.getX(), record.getY(), record.getZ()) : null;

        // 第 1 排控制列
        for (int s = 0; s <= 8; s++) {
            setIcon(s, "noop", Material.GRAY_STAINED_GLASS_PANE, " ", List.of());
        }

        setIcon(SLOT_TOGGLE, "toggle",
                record.isEnabled() ? Material.LIME_DYE : Material.GRAY_DYE,
                record.isEnabled() ? "&a&l總開關：運作中" : "&7&l總開關：已暫停",
                List.of("&e▸ 點擊切換運作狀態"));

        if (type == AgroMachineType.CROP_HARVESTER) {
            setIcon(SLOT_OPTION, "toggle_option",
                    record.isOptionFlag() ? Material.BARRIER : Material.WHEAT_SEEDS,
                    record.isOptionFlag() ? "&e&l不收種子：已開啟" : "&a&l不收種子：關閉（正常收集）",
                    List.of("&7開啟後收割小麥／甜菜將只保留作物，不塞滿箱子", "&e▸ 點擊切換"));
        } else if (type == AgroMachineType.RANCH_COLLECTOR) {
            boolean cullFirst = record.isOptionFlag();
            boolean linked = service.hasLinkedFarmManager(record);
            setIcon(SLOT_OPTION, "toggle_option",
                    cullFirst ? Material.IRON_SWORD : Material.SHEARS,
                    cullFirst ? "&c&l協作順序：先擊殺 → 再採集" : "&a&l協作順序：先採集 → 再擊殺",
                    List.of(
                            linked
                                    ? "&a✔ 已與同圍欄的「農場管理器」雙向同步"
                                    : "&8（放置同圍欄農場管理器後將自動雙向同步）",
                            cullFirst
                                    ? "&7超量動物將優先由農場管理器擊殺，再進行採集"
                                    : "&7優先剪羊毛／擠奶，再由農場管理器超量擊殺",
                            "&e▸ 點擊切換（兩邊介面同步生效）"
                    ));
        } else if (type == AgroMachineType.TREE_FORESTER) {
            boolean fenceMode = record.isOptionFlag();
            int fSize = service.getForestryRadius() * 2 + 1;
            setIcon(SLOT_OPTION, "toggle_option",
                    fenceMode ? Material.OAK_FENCE : Material.GRASS_BLOCK,
                    fenceMode ? "&e&l圈選模式：圍欄模式" : "&a&l圈選模式：預設 " + fSize + "×" + fSize,
                    List.of(
                            fenceMode
                                    ? "&7以緊鄰或嵌入的封閉柵欄／柵欄門／石牆作為林區邊界"
                                    : "&7以本機為中心掃描預設 &f" + fSize + "×" + fSize + " &7林區範圍",
                            "&8（圍欄模式最高支援 40×40／1600 格大林場）",
                            "&e▸ 點擊切換「預設模式 ↔ 圍欄模式」"
                    ));

            boolean destroyOn = record.isDestroyFilterEnabled();
            int filterCount = countDestroyFilterEntries();
            setIcon(SLOT_DESTROY_FILTER, "toggle_destroy_filter",
                    destroyOn ? Material.LAVA_BUCKET : Material.BUCKET,
                    destroyOn ? "&c&l過濾銷毀模式：開啟 &7(" + filterCount + "/9)" : "&7&l過濾銷毀模式：關閉 &8(" + filterCount + "/9)",
                    List.of(
                            "&7開啟後，砍樹產出若命中下方「&c銷毀黑名單&7」",
                            "&7將直接銷毀（不塞滿箱子與輸出槽，支援黏液果樹物品）",
                            "&8提示：點擊背包任一非斧頭物品即可登記範例（不消耗物品）",
                            "&e▸ 點擊切換開關"
                    ));
        }

        // 狀態總覽（槽位 4）
        List<String> statusLore = new ArrayList<>();
        int r = service.getRadiusFor(type);
        int size = r * 2 + 1;
        switch (type) {
            case CROP_HARVESTER -> {
                statusLore.add("&7作用範圍：&f" + size + "×" + size + " &8（垂直 Y-2～Y+1）");
                statusLore.add("&7狀態：&a✔ 正常運作中");
                statusLore.add("&8提示：可放置於中央水上方或疊放於溫室灑水器上");
            }
            case RANCH_COLLECTOR -> {
                FenceLoopScanner.ScanResult pen = service.resolveRanchPen(record);
                if (pen.valid()) {
                    statusLore.add("&7偵測模式：&a✔ 共用封閉柵欄圈");
                    statusLore.add("&7管理面積：&f" + pen.interiorTiles().size() + " &7格");
                } else {
                    statusLore.add("&7偵測模式：&b獨立 " + size + "×" + size + " 範圍");
                    statusLore.add("&8（若連著或疊放於農場管理器柵欄將自動共用圍欄）");
                }
            }
            case TREE_FORESTER -> {
                if (record.isOptionFlag()) {
                    FenceLoopScanner.ScanResult pen = service.resolveForesterPen(record);
                    if (pen.valid()) {
                        statusLore.add("&7圈選模式：&e✔ 圍欄模式（封閉柵欄／石牆）");
                        statusLore.add("&7管理面積：&f" + pen.interiorTiles().size() + " &7格 &8（向上 " + service.getMaxTreeHeight() + " 格）");
                    } else {
                        statusLore.add("&7圈選模式：&c✘ 圍欄未閉合或未連接柵欄！");
                        statusLore.add("&c原因：&7" + pen.errorMessage());
                        statusLore.add("&8提示：點右側望遠鏡可用紅光標出缺口，或切回預設模式");
                    }
                } else {
                    statusLore.add("&7圈選模式：&a✔ 預設林區 &f" + size + "×" + size + " &8（向上 " + service.getMaxTreeHeight() + " 格）");
                }
                statusLore.add("&7過濾銷毀：" + (record.isDestroyFilterEnabled()
                        ? "&c已開啟 &7(" + countDestroyFilterEntries() + " 項黑名單)"
                        : "&8已關閉"));
                statusLore.add("&7支援：&a2×2 大樹全補種 &8｜ &a黏液果樹自動收果＋原位補種");
            }
            case GREENHOUSE_SPRINKLER -> {
                boolean hasWater = block != null && service.hasAdjacentWater(block);
                statusLore.add("&7作用範圍：&f" + size + "×" + size + " &8（垂直 Y-2～Y+1）");
                statusLore.add("&7水源偵測：" + (hasWater ? "&a✔ 已接通水源（自動耕地保濕）" : "&c✘ 周圍未偵測到水源！"));
                statusLore.add("&8提示：下方或四周任一格接水即可運作");
            }
            case AUTO_FISHER -> {
                int waterCount = block != null ? service.countNearbyWater(block) : 0;
                statusLore.add("&7水域檢查：&f" + waterCount + " / 6 格水源 " + (waterCount >= 6 ? "&a✔ 達標" : "&c✘ 水源不足！"));
                statusLore.add("&7經驗儲槽：&e" + record.getStoredExp() + " &7點");
            }
        }
        setIcon(SLOT_STATUS, "noop", type.getBlockMaterial(), "&6&l" + type.getDisplayName() + " 狀態", statusLore);

        setIcon(SLOT_PREVIEW, "preview", Material.SPYGLASS, "&b&l預覽作用範圍粒子",
                List.of("&7點擊在地上顯示綠色作用邊界粒子"));

        if (type.hasOutputSlots()) {
            setIcon(SLOT_COLLECT_ALL, "collect_all", Material.HOPPER, "&a&l一鍵領取全部產物",
                    List.of("&7領取下方 9 格內建輸出槽物品", "&8（若旁貼箱子／木桶將優先自動輸出）", "&e▸ 點擊領取"));
        }

        // 工具槽（槽位 8）
        if (type.hasToolSlot()) {
            ItemStack tool = record.getTool();
            if (tool != null && !tool.getType().isAir()) {
                ItemStack disp = tool.clone();
                ItemMeta meta = disp.getItemMeta();
                if (meta != null) {
                    List<Component> lore = meta.lore() != null ? new ArrayList<>(meta.lore()) : new ArrayList<>();
                    lore.add(Component.empty());
                    lore.add(colorizeItemText("&8&m────────────────"));
                    lore.add(colorizeItemText("&d工具裝備槽 &8(不消耗耐久)"));
                    if (type == AgroMachineType.AUTO_FISHER) {
                        lore.add(colorizeItemText("&7生效附魔：&b餌釣 Lv." + tool.getEnchantmentLevel(Enchantment.LURE)
                                + " &8| &e海之眷顧 Lv." + tool.getEnchantmentLevel(Enchantment.LUCK_OF_THE_SEA)));
                    } else {
                        lore.add(colorizeItemText("&7生效附魔：&e時運 Lv." + tool.getEnchantmentLevel(Enchantment.FORTUNE)));
                    }
                    lore.add(colorizeItemText("&e▸ 點擊取回工具至背包"));
                    meta.lore(lore);
                    disp.setItemMeta(meta);
                }
                inventory.setItem(SLOT_TOOL, disp);
                slotActions.put(SLOT_TOOL, "take_tool");
            } else {
                Material hintMat = switch (type) {
                    case TREE_FORESTER -> Material.IRON_AXE;
                    case AUTO_FISHER -> Material.FISHING_ROD;
                    default -> Material.IRON_HOE;
                };
                String hintDesc = switch (type) {
                    case TREE_FORESTER -> "&7點擊背包中的「斧頭」裝備（吃時運，不耗耐久）";
                    case AUTO_FISHER -> "&7點擊背包中的「釣竿」裝備（吃餌釣＋海之眷顧，不耗耐久）";
                    default -> "&7點擊背包中的「鋤／鎬／斧」裝備（吃時運，不耗耐久）";
                };
                setIcon(SLOT_TOOL, "noop", hintMat, "&7工具裝備槽 &8(空)", List.of(hintDesc));
            }
        }

        // 第 2～3 排：耗材輸入槽（牧場採集機／溫室灑水器）或 過濾銷毀黑名單槽（林業管理器）
        if (type == AgroMachineType.TREE_FORESTER) {
            for (int s = 9; s <= 17; s++) {
                setIcon(s, "noop", Material.ORANGE_STAINED_GLASS_PANE,
                        "&c▼ 過濾銷毀黑名單（點擊背包物品登記不消耗｜點下方圖示移除）", List.of());
            }
            ItemStack[] filters = record.getInputSlots();
            for (int i = 0; i < AgroMachineRecord.INPUT_SLOT_COUNT; i++) {
                int slot = 18 + i;
                ItemStack cur = filters[i];
                if (cur != null && !cur.getType().isAir()) {
                    ItemStack disp = cur.clone();
                    disp.setAmount(1);
                    ItemMeta meta = disp.getItemMeta();
                    if (meta != null) {
                        List<Component> lore = meta.lore() != null ? new ArrayList<>(meta.lore()) : new ArrayList<>();
                        lore.add(Component.empty());
                        lore.add(colorizeItemText("&c✖ 過濾銷毀黑名單範例"));
                        lore.add(colorizeItemText("&e▸ 點擊移出黑名單"));
                        meta.lore(lore);
                        disp.setItemMeta(meta);
                    }
                    inventory.setItem(slot, disp);
                    slotActions.put(slot, "filter_remove:" + i);
                } else {
                    slotActions.put(slot, "noop");
                }
            }
        } else if (type.hasInputSlots()) {
            String inputTitle = (type == AgroMachineType.GREENHOUSE_SPRINKLER)
                    ? "&e▼ 骨粉加速槽（點擊背包骨粉放入，消耗骨粉催熟翻倍）"
                    : "&e▼ 耗材槽（點擊背包空桶／玻璃瓶放入，供擠奶與採蜂蜜瓶）";
            for (int s = 9; s <= 17; s++) {
                setIcon(s, "noop", Material.YELLOW_STAINED_GLASS_PANE, inputTitle, List.of());
            }
            ItemStack[] inputs = record.getInputSlots();
            for (int i = 0; i < AgroMachineRecord.INPUT_SLOT_COUNT; i++) {
                int slot = 18 + i;
                ItemStack cur = inputs[i];
                if (cur != null && !cur.getType().isAir()) {
                    inventory.setItem(slot, cur.clone());
                    slotActions.put(slot, "input:" + i);
                } else {
                    slotActions.put(slot, "noop");
                }
            }
        } else {
            for (int s = 9; s <= 26; s++) {
                setIcon(s, "noop", Material.BLACK_STAINED_GLASS_PANE, " ", List.of());
            }
        }

        // 第 4～5 排：產物輸出槽
        if (type.hasOutputSlots()) {
            for (int s = 27; s <= 35; s++) {
                setIcon(s, "noop", Material.LIME_STAINED_GLASS_PANE,
                        "&a▼ 內建產物輸出槽（旁貼箱子／木桶將優先自動輸出）", List.of());
            }
            ItemStack[] outputs = record.getOutputSlots();
            for (int i = 0; i < AgroMachineRecord.OUTPUT_SLOT_COUNT; i++) {
                int slot = 36 + i;
                ItemStack cur = outputs[i];
                if (cur != null && !cur.getType().isAir()) {
                    inventory.setItem(slot, cur.clone());
                    slotActions.put(slot, "output:" + i);
                } else {
                    slotActions.put(slot, "noop");
                }
            }
        } else {
            for (int s = 27; s <= 44; s++) {
                setIcon(s, "noop", Material.BLACK_STAINED_GLASS_PANE, " ", List.of());
            }
        }

        // 第 6 排底部列
        for (int s = 45; s <= 53; s++) {
            setIcon(s, "noop", Material.GRAY_STAINED_GLASS_PANE, " ", List.of());
        }
        if (type.hasExpTank()) {
            int xp = record.getStoredExp();
            setIcon(SLOT_COLLECT_EXP, "collect_exp",
                    xp > 0 ? Material.EXPERIENCE_BOTTLE : Material.GLASS_BOTTLE,
                    "&a&l經驗儲槽 &7(&e" + xp + " 點&7)",
                    List.of(
                            "&7目前累積釣魚經驗：&e&l" + xp + " &7/ &f" + AgroMachineRecord.MAX_STORED_EXP + " &7點",
                            "",
                            xp > 0 ? "&e▸ 點擊領取全部經驗 &8（支援修補附魔！）" : "&8目前尚無累積經驗"
                    ));
        }
        setIcon(SLOT_CLOSE, "close", Material.BARRIER, "&c&l關閉介面", List.of());
    }

    private void setIcon(int slot, String action, Material mat, String name, List<String> loreLines) {
        ItemStack icon = new ItemStack(mat);
        ItemMeta meta = icon.getItemMeta();
        if (meta != null) {
            meta.displayName(colorizeItemText(name));
            if (!loreLines.isEmpty()) {
                List<Component> lore = new ArrayList<>(loreLines.size());
                for (String line : loreLines) lore.add(colorizeItemText(line));
                meta.lore(lore);
            }
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
            icon.setItemMeta(meta);
        }
        inventory.setItem(slot, icon);
        slotActions.put(slot, action);
    }

    @Override
    public void handleClick(InventoryClickEvent event) {
        String action = slotActions.get(event.getRawSlot());
        if (action == null || action.equals("noop")) {
            return;
        }
        if (!validateExists()) return;

        if (action.startsWith("filter_remove:")) {
            int idx = Integer.parseInt(action.substring("filter_remove:".length()));
            if (idx >= 0 && idx < AgroMachineRecord.INPUT_SLOT_COUNT && record.getInputSlots()[idx] != null) {
                record.getInputSlots()[idx] = null;
                service.saveNowAsync();
                playClickSound(viewer);
                refresh();
            }
            return;
        }

        if (action.startsWith("input:")) {
            int idx = Integer.parseInt(action.substring(6));
            ItemStack cur = record.getInputSlots()[idx];
            if (cur != null && !cur.getType().isAir()) {
                record.getInputSlots()[idx] = null;
                StorageNetworkManager.giveOrDrop(viewer, cur);
                service.saveNowAsync();
                playClickSound(viewer);
                refresh();
            }
            return;
        }

        if (action.startsWith("output:")) {
            int idx = Integer.parseInt(action.substring(7));
            ItemStack cur = record.getOutputSlots()[idx];
            if (cur != null && !cur.getType().isAir()) {
                record.getOutputSlots()[idx] = null;
                StorageNetworkManager.giveOrDrop(viewer, cur);
                service.saveNowAsync();
                playClickSound(viewer);
                refresh();
            }
            return;
        }

        switch (action) {
            case "toggle" -> {
                record.setEnabled(!record.isEnabled());
                service.saveNowAsync();
                playToggleSound(viewer, record.isEnabled());
                refresh();
            }
            case "toggle_option" -> {
                if (record.getType() == AgroMachineType.RANCH_COLLECTOR) {
                    boolean nextCullFirst = service.toggleSyncedRanchOrder(record);
                    playToggleSound(viewer, !nextCullFirst);
                } else {
                    record.setOptionFlag(!record.isOptionFlag());
                    service.saveNowAsync();
                    playToggleSound(viewer, record.isOptionFlag());
                }
                refresh();
            }
            case "toggle_destroy_filter" -> {
                record.setDestroyFilterEnabled(!record.isDestroyFilterEnabled());
                service.saveNowAsync();
                playToggleSound(viewer, record.isDestroyFilterEnabled());
                refresh();
            }
            case "preview" -> {
                playClickSound(viewer);
                viewer.closeInventory();
                service.showRangeParticles(viewer, record);
            }
            case "collect_all" -> {
                int moved = 0;
                ItemStack[] out = record.getOutputSlots();
                for (int i = 0; i < out.length; i++) {
                    if (out[i] != null && !out[i].getType().isAir()) {
                        StorageNetworkManager.giveOrDrop(viewer, out[i]);
                        out[i] = null;
                        moved++;
                    }
                }
                if (moved > 0) {
                    service.saveNowAsync();
                    playSuccessSound(viewer);
                } else {
                    playErrorSound(viewer);
                }
                refresh();
            }
            case "take_tool" -> {
                ItemStack t = record.getTool();
                if (t != null && !t.getType().isAir()) {
                    record.setTool(null);
                    StorageNetworkManager.giveOrDrop(viewer, t);
                    service.saveNowAsync();
                    playClickSound(viewer);
                    refresh();
                }
            }
            case "collect_exp" -> {
                int xp = record.takeAllStoredExp();
                if (xp > 0) {
                    viewer.giveExp(xp, true);
                    service.saveNowAsync();
                    viewer.playSound(viewer.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.7f, 1.2f);
                    viewer.sendActionBar(colorizeItemText("&a已領取自動漁網累積的 &e" + xp + " 點 &a經驗！"));
                } else {
                    playErrorSound(viewer);
                }
                refresh();
            }
            case "close" -> {
                playClickSound(viewer);
                viewer.closeInventory();
            }
            default -> {
            }
        }
    }

    @Override
    public void handleBottomClick(InventoryClickEvent event) {
        ItemStack clicked = event.getCurrentItem();
        if (clicked == null || clicked.getType().isAir() || clicked.getAmount() <= 0) {
            return;
        }
        if (!validateExists()) return;

        int pSlot = event.getSlot();
        AgroMachineType type = record.getType();

        // 1. 若為可接受的工具，放入工具槽
        if (type.hasToolSlot() && isValidToolFor(type, clicked.getType())) {
            ItemStack old = record.getTool();
            record.setTool(clicked.clone());
            viewer.getInventory().setItem(pSlot, old);
            service.saveNowAsync();
            playSuccessSound(viewer);
            refresh();
            return;
        }

        // 2. 林業管理器：點擊背包非斧頭物品 → 登記為「過濾銷毀黑名單範例」（不消耗玩家原物品！）
        if (type == AgroMachineType.TREE_FORESTER) {
            ItemStack[] filters = record.getInputSlots();
            if (AgroMachineService.matchesDestroyFilter(clicked, filters)) {
                playErrorSound(viewer);
                viewer.sendActionBar(colorizeItemText("&e該物品已在過濾銷毀黑名單中！"));
                return;
            }
            for (int i = 0; i < filters.length; i++) {
                if (filters[i] == null || filters[i].getType().isAir()) {
                    ItemStack template = clicked.clone();
                    template.setAmount(1);
                    filters[i] = template;
                    service.saveNowAsync();
                    playSuccessSound(viewer);
                    viewer.sendActionBar(colorizeItemText("&c✔ 已將此物品加入林業過濾銷毀黑名單（原物品未消耗）"));
                    refresh();
                    return;
                }
            }
            playErrorSound(viewer);
            viewer.sendActionBar(colorizeItemText("&c過濾銷毀黑名單 9 格已滿，請先點擊上方圖示移除舊項目！"));
            return;
        }

        // 3. 若為可接受的耗材，放入輸入槽
        if (type.hasInputSlots() && isValidInputFor(type, clicked.getType())) {
            int orig = clicked.getAmount();
            ItemStack leftover = AgroMachineService.insertIntoSlotArray(record.getInputSlots(), clicked);
            int leftAmt = leftover == null ? 0 : leftover.getAmount();
            if (leftAmt < orig) {
                viewer.getInventory().setItem(pSlot, leftover);
                service.saveNowAsync();
                playClickSound(viewer);
                refresh();
            } else {
                playErrorSound(viewer);
            }
            return;
        }

        playErrorSound(viewer);
    }

    private static boolean isValidToolFor(AgroMachineType type, Material mat) {
        return switch (type) {
            case CROP_HARVESTER -> Tag.ITEMS_HOES.isTagged(mat) || Tag.ITEMS_PICKAXES.isTagged(mat) || Tag.ITEMS_AXES.isTagged(mat);
            case TREE_FORESTER -> Tag.ITEMS_AXES.isTagged(mat);
            case AUTO_FISHER -> mat == Material.FISHING_ROD;
            default -> false;
        };
    }

    private static boolean isValidInputFor(AgroMachineType type, Material mat) {
        return switch (type) {
            case RANCH_COLLECTOR -> mat == Material.BUCKET || mat == Material.GLASS_BOTTLE;
            case GREENHOUSE_SPRINKLER -> mat == Material.BONE_MEAL;
            default -> false;
        };
    }

    private boolean validateExists() {
        World w = Bukkit.getWorld(record.getWorldName());
        if (w == null || service.getMachineAt(w.getBlockAt(record.getX(), record.getY(), record.getZ())) != record) {
            viewer.closeInventory();
            return false;
        }
        return true;
    }

    private int countDestroyFilterEntries() {
        int count = 0;
        for (ItemStack s : record.getInputSlots()) {
            if (s != null && !s.getType().isAir()) {
                count++;
            }
        }
        return count;
    }

    private void refresh() {
        inventory.clear();
        slotActions.clear();
        setupItems();
    }
}
