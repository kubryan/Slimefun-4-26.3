package com.kubryan.sfutilitybridge.farm;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import com.kubryan.sfutilitybridge.storage.StorageNetworkManager;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Animals;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.Damageable;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 農場管理器 54 格互動選單（支援 Java 與基岩版）：
 * - 第 1 排（0..8）：總開關、自動繁殖開關、超量擊殺開關、保留上限 -1/-5、狀態與重掃、保留上限 +1/+5、粒子預覽、領取全部戰利品、武器裝備槽
 * - 第 3 排（18..26）：9 格繁殖食物槽
 * - 第 5 排（36..44）：9 格內建戰利品槽
 */
public final class FarmManagerMenu extends BaseMenu {

    private static final int SLOT_TOGGLE_MAIN = 0;
    private static final int SLOT_TOGGLE_BREED = 1;
    private static final int SLOT_TOGGLE_CULL = 2;
    private static final int SLOT_LIMIT_DEC = 3;
    private static final int SLOT_STATUS = 4;
    private static final int SLOT_LIMIT_INC = 5;
    private static final int SLOT_PREVIEW = 6;
    private static final int SLOT_COLLECT_ALL = 7;
    private static final int SLOT_WEAPON = 8;
    private static final int SLOT_COLLECT_EXP = 48;

    private final FarmManagerService service;
    private final FarmManagerRecord record;

    public FarmManagerMenu(SFUtilityBridge plugin, FarmManagerService service, Player viewer, FarmManagerRecord record) {
        super(plugin, viewer, "gui.farm-manager-menu", "&8&lSFU 終端 &7| &a&l農場管理器", 54);
        this.service = service;
        this.record = record;
    }

    public FarmManagerRecord getRecord() {
        return record;
    }

    @Override
    protected void setupItems() {
        FenceLoopScanner.ScanResult scan = service.getOrScanPen(record);
        World world = Bukkit.getWorld(record.getWorldName());
        int totalAnimals = 0;
        int adultAnimals = 0;
        if (scan.valid() && world != null) {
            List<Animals> list = service.collectAnimalsInPen(world, record.getY(), scan);
            totalAnimals = list.size();
            for (Animals a : list) {
                if (a.isAdult()) adultAnimals++;
            }
        }

        // 第 1 排控制列
        setIcon(SLOT_TOGGLE_MAIN, "toggle_main",
                record.isEnabled() ? Material.LIME_DYE : Material.GRAY_DYE,
                record.isEnabled() ? "&a&l總開關：運作中" : "&7&l總開關：已暫停",
                List.of("&e▸ 點擊切換總開關"));

        setIcon(SLOT_TOGGLE_BREED, "toggle_breed",
                record.isAutoBreedEnabled() ? Material.WHEAT : Material.BARRIER,
                record.isAutoBreedEnabled() ? "&a&l自動餵食繁殖：開啟" : "&7&l自動餵食繁殖：關閉",
                List.of("&7自動消耗下方食物槽繁殖成年動物", "&e▸ 點擊切換"));

        setIcon(SLOT_TOGGLE_CULL, "toggle_cull",
                record.isAutoCullEnabled() ? Material.IRON_SWORD : Material.BARRIER,
                record.isAutoCullEnabled() ? "&c&l超量自動擊殺：開啟" : "&7&l超量自動擊殺：關閉",
                List.of(
                        "&7當單一物種成年動物超過 &e" + record.getMaxAdultsPerType() + " &7隻時自動擊殺",
                        "&8（自動保護幼崽與有命名牌的寵物）",
                        "&e▸ 點擊切換"
                ));

        setIcon(SLOT_LIMIT_DEC, "limit_dec", Material.RED_STAINED_GLASS_PANE,
                "&c&l減少保留上限",
                List.of("&7目前每種保留：&e" + record.getMaxAdultsPerType() + " &7隻",
                        "&e▸ 左鍵：-1 &8| &e右鍵：-5"));

        List<String> statusLore = new ArrayList<>();
        if (scan.valid()) {
            statusLore.add("&7圍欄狀態：&a✔ 單一封閉柵欄圈正常");
            statusLore.add("&7管理面積：&f" + scan.interiorTiles().size() + " &7格");
            statusLore.add("&7目前動物：&e" + totalAnimals + " &7隻 &8(成年 " + adultAnimals + " 隻)");
        } else {
            statusLore.add("&7圍欄狀態：&c✖ 偵測未通過");
            statusLore.add("&c原因：" + scan.errorMessage());
        }
        statusLore.add("&7每種保留上限：&e" + record.getMaxAdultsPerType() + " &7隻");
        statusLore.add("");
        statusLore.add("&e▸ 點擊立即重新掃描柵欄圍欄");
        setIcon(SLOT_STATUS, "rescan", scan.valid() ? Material.HAY_BLOCK : Material.REDSTONE_BLOCK,
                "&6&l農場狀態總覽", statusLore);

        setIcon(SLOT_LIMIT_INC, "limit_inc", Material.LIME_STAINED_GLASS_PANE,
                "&a&l增加保留上限",
                List.of("&7目前每種保留：&e" + record.getMaxAdultsPerType() + " &7隻",
                        "&e▸ 左鍵：+1 &8| &e右鍵：+5"));

        setIcon(SLOT_PREVIEW, "preview", Material.SPYGLASS,
                "&b&l預覽圍欄邊界粒子",
                List.of("&7綠色＝正常圍欄邊界", "&7紅色＝異常分岔或斷口位置", "&e▸ 點擊顯示粒子"));

        setIcon(SLOT_COLLECT_ALL, "collect_all", Material.HOPPER,
                "&a&l一鍵領取全部戰利品",
                List.of("&7領取下方 9 格內建戰利品槽全部物品", "&8（若旁貼箱子／木桶則會優先自動輸出）", "&e▸ 點擊領取"));

        // Slot 8: 武器裝備槽
        ItemStack weapon = record.getWeapon();
        if (weapon != null && !weapon.getType().isAir()) {
            ItemStack disp = weapon.clone();
            ItemMeta wMeta = disp.getItemMeta();
            if (wMeta != null) {
                List<Component> wLore = wMeta.lore() != null ? new ArrayList<>(wMeta.lore()) : new ArrayList<>();
                wLore.add(Component.empty());
                wLore.add(colorizeItemText("&8&m────────────────"));
                wLore.add(colorizeItemText("&d武器裝備槽 &8(吃搶奪／火焰附加・不消耗耐久)"));
                int looting = weapon.getEnchantmentLevel(Enchantment.LOOTING);
                int fire = weapon.getEnchantmentLevel(Enchantment.FIRE_ASPECT);
                wLore.add(colorizeItemText("&7生效附魔：&e搶奪 Lv." + looting + " &8| &6火焰附加 Lv." + fire));
                wLore.add(colorizeItemText("&e▸ 點擊取回武器至背包"));
                wMeta.lore(wLore);
                disp.setItemMeta(wMeta);
            }
            inventory.setItem(SLOT_WEAPON, disp);
            slotActions.put(SLOT_WEAPON, "take_weapon");
        } else {
            setIcon(SLOT_WEAPON, "noop", Material.NETHERITE_SWORD,
                    "&7武器裝備槽 &8(空)",
                    List.of(
                            "&7點擊下方背包中的「劍」或「斧」即可裝備",
                            "&7支援搶奪（多掉肉）與火焰附加（掉熟肉）",
                            "&a放置於此處自動擊殺不會消耗武器耐久！"
                    ));
        }

        // 第 2 排分隔標示（食物槽標題）
        for (int s = 9; s <= 17; s++) {
            setIcon(s, "noop", Material.YELLOW_STAINED_GLASS_PANE,
                    "&e▼ 以下為 9 格繁殖食物槽（點擊背包食物放入）", List.of());
        }

        // 第 3 排（18..26）：9 格繁殖食物槽
        ItemStack[] foods = record.getFoodSlots();
        for (int i = 0; i < FarmManagerRecord.FOOD_SLOT_COUNT; i++) {
            int slot = 18 + i;
            ItemStack item = foods[i];
            if (item != null && !item.getType().isAir()) {
                inventory.setItem(slot, item.clone());
                slotActions.put(slot, "food:" + i);
            } else {
                slotActions.put(slot, "noop");
            }
        }

        // 第 4 排分隔標示（戰利品槽標題）
        for (int s = 27; s <= 35; s++) {
            setIcon(s, "noop", Material.LIME_STAINED_GLASS_PANE,
                    "&a▼ 以下為 9 格戰利品輸出槽（貼箱子優先自動輸出）", List.of());
        }

        // 第 5 排（36..44）：9 格戰利品槽
        ItemStack[] loots = record.getLootSlots();
        for (int i = 0; i < FarmManagerRecord.LOOT_SLOT_COUNT; i++) {
            int slot = 36 + i;
            ItemStack item = loots[i];
            if (item != null && !item.getType().isAir()) {
                inventory.setItem(slot, item.clone());
                slotActions.put(slot, "loot:" + i);
            } else {
                slotActions.put(slot, "noop");
            }
        }

        // 第 6 排底部列
        for (int s = 45; s <= 53; s++) {
            setIcon(s, "noop", Material.GRAY_STAINED_GLASS_PANE, " ", List.of());
        }
        int storedExp = record.getStoredExp();
        setIcon(SLOT_COLLECT_EXP, "collect_exp",
                storedExp > 0 ? Material.EXPERIENCE_BOTTLE : Material.GLASS_BOTTLE,
                "&a&l經驗儲槽 &7(&e" + storedExp + " 點&7)",
                List.of(
                        "&7目前累積經驗：&e&l" + storedExp + " &7/ &f" + FarmManagerRecord.MAX_STORED_EXP + " &7點",
                        "&7自動收集圍欄內繁殖與擊殺產生的經驗",
                        "",
                        storedExp > 0
                                ? "&e▸ 點擊領取全部經驗 &8（支援修補附魔！）"
                                : "&8目前尚無累積經驗"
                ));
        setIcon(49, "close", Material.BARRIER, "&c&l關閉介面", List.of());

        // 槽位 51：同圍欄牧場採集機協作順序（雙向同步）
        AgroMachineService agroService = plugin.getAgroMachineService();
        List<AgroMachineRecord> linkedRanches = (agroService != null && scan.valid())
                ? agroService.findLinkedRanchCollectors(record, scan)
                : List.of();
        if (!linkedRanches.isEmpty()) {
            boolean cullFirst = agroService.isRanchCullFirst(linkedRanches);
            setIcon(51, "toggle_ranch_order",
                    cullFirst ? Material.IRON_SWORD : Material.SHEARS,
                    cullFirst ? "&c&l牧場協作：先擊殺 → 再採集" : "&a&l牧場協作：先採集 → 再擊殺",
                    List.of(
                            "&a✔ 已偵測到同圍欄 " + linkedRanches.size() + " 台「牧場採集機」",
                            cullFirst
                                    ? "&7目前順序：先執行超量擊殺，剩餘動物再剪毛／擠奶"
                                    : "&7目前順序：先剪羊毛／擠奶，再執行超量擊殺（推薦）",
                            "&e▸ 點擊切換（與牧場採集機介面雙向同步）"
                    ));
        } else {
            setIcon(51, "noop", Material.GRAY_DYE, "&7牧場協作順序 &8(未連動)",
                    List.of("&7在同一圈柵欄放上「牧場採集機」後", "&7即可於此自由切換「先採集」或「先擊殺」"));
        }
    }

    private void setIcon(int slot, String action, Material mat, String name, List<String> loreLines) {
        ItemStack item = new ItemStack(mat);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.displayName(colorizeItemText(name));
            if (!loreLines.isEmpty()) {
                List<Component> lore = new ArrayList<>(loreLines.size());
                for (String line : loreLines) lore.add(colorizeItemText(line));
                meta.lore(lore);
            }
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
            item.setItemMeta(meta);
        }
        inventory.setItem(slot, item);
        slotActions.put(slot, action);
    }

    @Override
    public void handleClick(InventoryClickEvent event) {
        String action = slotActions.get(event.getRawSlot());
        if (action == null || action.equals("noop")) {
            return;
        }
        if (!validateExists()) return;

        if (action.startsWith("food:")) {
            int idx = Integer.parseInt(action.substring(5));
            ItemStack cur = record.getFoodSlots()[idx];
            if (cur != null && !cur.getType().isAir()) {
                record.getFoodSlots()[idx] = null;
                StorageNetworkManager.giveOrDrop(viewer, cur);
                service.saveNowAsync();
                playClickSound(viewer);
                refresh();
            }
            return;
        }

        if (action.startsWith("loot:")) {
            int idx = Integer.parseInt(action.substring(5));
            ItemStack cur = record.getLootSlots()[idx];
            if (cur != null && !cur.getType().isAir()) {
                record.getLootSlots()[idx] = null;
                StorageNetworkManager.giveOrDrop(viewer, cur);
                service.saveNowAsync();
                playClickSound(viewer);
                refresh();
            }
            return;
        }

        switch (action) {
            case "toggle_main" -> {
                record.setEnabled(!record.isEnabled());
                service.saveNowAsync();
                playToggleSound(viewer, record.isEnabled());
                refresh();
            }
            case "toggle_breed" -> {
                record.setAutoBreedEnabled(!record.isAutoBreedEnabled());
                service.saveNowAsync();
                playToggleSound(viewer, record.isAutoBreedEnabled());
                refresh();
            }
            case "toggle_cull" -> {
                record.setAutoCullEnabled(!record.isAutoCullEnabled());
                service.saveNowAsync();
                playToggleSound(viewer, record.isAutoCullEnabled());
                refresh();
            }
            case "toggle_ranch_order" -> {
                AgroMachineService agroService = plugin.getAgroMachineService();
                FenceLoopScanner.ScanResult scan = service.getOrScanPen(record);
                if (agroService != null && scan.valid()) {
                    boolean nextCullFirst = agroService.toggleSyncedRanchOrder(record, scan);
                    playToggleSound(viewer, !nextCullFirst);
                }
                refresh();
            }
            case "limit_dec" -> {
                int delta = event.isRightClick() ? 5 : 1;
                record.setMaxAdultsPerType(record.getMaxAdultsPerType() - delta);
                service.saveNowAsync();
                playClickSound(viewer);
                refresh();
            }
            case "limit_inc" -> {
                int delta = event.isRightClick() ? 5 : 1;
                record.setMaxAdultsPerType(record.getMaxAdultsPerType() + delta);
                service.saveNowAsync();
                playClickSound(viewer);
                refresh();
            }
            case "rescan" -> {
                FenceLoopScanner.ScanResult scan = service.rescanPen(record);
                if (scan.valid()) {
                    playSuccessSound(viewer);
                    viewer.sendMessage(colorizeItemText("&a圍欄重新掃描通過！管理面積：" + scan.interiorTiles().size() + " 格。"));
                } else {
                    playErrorSound(viewer);
                    viewer.sendMessage(colorizeItemText("&c圍欄掃描失敗：" + scan.errorMessage()));
                }
                service.showScanParticles(viewer, record, scan);
                refresh();
            }
            case "preview" -> {
                FenceLoopScanner.ScanResult scan = service.rescanPen(record);
                playClickSound(viewer);
                viewer.closeInventory();
                service.showScanParticles(viewer, record, scan);
            }
            case "collect_all" -> {
                int count = 0;
                ItemStack[] loots = record.getLootSlots();
                for (int i = 0; i < loots.length; i++) {
                    if (loots[i] != null && !loots[i].getType().isAir()) {
                        StorageNetworkManager.giveOrDrop(viewer, loots[i]);
                        loots[i] = null;
                        count++;
                    }
                }
                if (count > 0) {
                    service.saveNowAsync();
                    playSuccessSound(viewer);
                } else {
                    playErrorSound(viewer);
                }
                refresh();
            }
            case "collect_exp" -> {
                int xp = record.takeAllStoredExp();
                if (xp > 0) {
                    viewer.giveExp(xp, true);
                    service.saveNowAsync();
                    viewer.playSound(viewer.getLocation(), org.bukkit.Sound.ENTITY_PLAYER_LEVELUP, 0.7f, 1.2f);
                    viewer.sendActionBar(colorizeItemText("&a已領取農場累積的 &e" + xp + " 點 &a經驗！"));
                } else {
                    playErrorSound(viewer);
                }
                refresh();
            }
            case "take_weapon" -> {
                ItemStack w = record.getWeapon();
                if (w != null && !w.getType().isAir()) {
                    record.setWeapon(null);
                    StorageNetworkManager.giveOrDrop(viewer, w);
                    service.saveNowAsync();
                    playClickSound(viewer);
                    refresh();
                }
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
        // 1. 若點擊的是劍／斧，裝備進武器槽
        if (isWeaponMaterial(clicked.getType())) {
            ItemStack oldWeapon = record.getWeapon();
            record.setWeapon(clicked.clone());
            viewer.getInventory().setItem(pSlot, oldWeapon);
            service.saveNowAsync();
            playSuccessSound(viewer);
            refresh();
            return;
        }

        // 2. 其他物品嘗試放入 9 格繁殖食物槽
        int origAmt = clicked.getAmount();
        ItemStack leftover = FarmManagerService.insertIntoSlotArray(record.getFoodSlots(), clicked);
        int leftAmt = (leftover == null) ? 0 : leftover.getAmount();
        if (leftAmt < origAmt) {
            viewer.getInventory().setItem(pSlot, leftover);
            service.saveNowAsync();
            playClickSound(viewer);
            refresh();
        } else {
            playErrorSound(viewer);
            viewer.sendMessage(colorizeItemText("&e食物槽已滿！"));
        }
    }

    private static boolean isWeaponMaterial(Material mat) {
        String name = mat.name().toUpperCase(Locale.ROOT);
        return name.endsWith("_SWORD") || name.endsWith("_AXE") || mat == Material.TRIDENT || mat == Material.MACE;
    }

    private boolean validateExists() {
        if (record.toLocation() == null || service.getFarmAt(record.toLocation().getBlock()) != record) {
            viewer.closeInventory();
            return false;
        }
        return true;
    }

    private void refresh() {
        inventory.clear();
        slotActions.clear();
        setupItems();
    }
}
