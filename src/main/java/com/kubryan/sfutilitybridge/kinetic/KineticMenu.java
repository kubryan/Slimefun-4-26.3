package com.kubryan.sfutilitybridge.kinetic;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import com.kubryan.sfutilitybridge.gui.GuiTheme;
import com.kubryan.sfutilitybridge.kinetic.KineticModels.KineticGeneratorRecord;
import com.kubryan.sfutilitybridge.kinetic.KineticModels.KineticGeneratorType;
import com.kubryan.sfutilitybridge.kinetic.KineticModels.KineticUpgradeType;
import io.github.thebusybiscuit.slimefun4.api.items.SlimefunItem;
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
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 動能綠能工坊（風力風車／水力水車）45 格雙端友善控制台（套用個人 {@link GuiTheme}）。
 * <ul>
 *     <li>支援直接點擊下方背包的風帆葉片／水車斗／升級模組自動裝配。</li>
 *     <li>每次操作皆驗證物件同一性（{@code == record}）與權限，杜絕拆機重放 Stale Reference 刷物。</li>
 * </ul>
 */
public final class KineticMenu extends BaseMenu {

    private final KineticEnergyManager manager;
    private final KineticGeneratorRecord record;
    private final Map<Integer, String> actions = new HashMap<>();

    public KineticMenu(SFUtilityBridge plugin, KineticEnergyManager manager, Player viewer, KineticGeneratorRecord record) {
        super(plugin, viewer, "gui.kinetic-console", "&8&lSFU 終端 &7| &b&l動能綠能 &7· " + record.type().displayName(), 45);
        this.manager = manager;
        this.record = record;
    }

    public KineticGeneratorRecord getRecord() {
        return record;
    }

    @Override
    protected void setupItems() {
        actions.clear();
        GuiTheme theme = GuiTheme.readFor(plugin, viewer);
        ItemStack bezel = theme.createBezelPane();
        ItemStack canvas = theme.createCanvasItem();
        for (int i = 0; i < 45; i++) inventory.setItem(i, bezel);
        for (int i = 19; i <= 25; i++) inventory.setItem(i, canvas);

        int maxCap = manager.getMaxOutputPerSec(record.type());
        double diam = record.rotorCount() > 0
                ? KineticPowerMath.computeWheelRadius(record.type(), record.rotorCount()) * 2.0
                : 0.0;
        World world = Bukkit.getWorld(record.worldName());

        // Slot 4: 即時發電與環境儀表板
        List<String> infoLore = new ArrayList<>();
        infoLore.add("&7目前狀態：" + record.status().badge());
        if (record.rigError() != null) {
            infoLore.add("&c結構缺失：&f" + record.rigError());
        }
        infoLore.add("&7即時發電：&b&l" + record.currentOutputPerSec() + " J/s &8（上限 " + maxCap + " J/s）");
        infoLore.add("&7轉子規模：&f" + record.rotorCount() + "/8 枚"
                + (diam > 0 ? (" &8｜ &e直徑 " + String.format(Locale.ROOT, "%.1fm", diam)) : ""));
        infoLore.add("&7旋轉空間通暢度：&f" + Math.round(record.clearanceRatio() * 100.0) + "%");
        if (record.type() == KineticGeneratorType.WINDMILL) {
            double hMul = KineticPowerMath.computeWindHeightMultiplier(record.y());
            boolean rain = world != null && world.hasStorm();
            boolean thunder = world != null && world.isThundering();
            double wMul = KineticPowerMath.computeWindWeatherMultiplier(rain, thunder, record.upgrade());
            infoLore.add("&7高度係數（Y=" + record.y() + "）：&a" + String.format(Locale.ROOT, "%.2f×", hMul));
            infoLore.add("&7天氣係數（" + (thunder ? "雷暴" : rain ? "雨雪" : "晴朗") + "）：&b" + String.format(Locale.ROOT, "%.2f×", wMul));
            if (record.wakeNeighborCount() > 0) {
                double wakeMul = KineticPowerMath.computeWakeMultiplier(record.wakeNeighborCount());
                infoLore.add("&e⚠ 鄰近 " + record.wakeNeighborCount() + " 座風車尾流干擾：" + String.format(Locale.ROOT, "%.0f%%", wakeMul * 100));
            } else {
                infoLore.add("&7尾流干擾：&a無（周圍 " + Math.round(manager.getWakeRadiusBlocks()) + " 格無重疊風車）");
            }
        } else {
            double fMul = KineticPowerMath.computeWaterFlowMultiplier(record.waterWeightedCount());
            infoLore.add("&7接觸加權水格：&b" + String.format(Locale.ROOT, "%.1f", record.waterWeightedCount())
                    + " &8（係數 " + String.format(Locale.ROOT, "%.2f×", fMul) + "）");
            infoLore.add("&7瀑布落差加成：" + (record.hasWaterfall() ? "&a✔ 已觸發高落差瀑布加成！" : "&7無（輪盤上方引導落水可再增幅）"));
        }
        infoLore.add("&8已整合 Slimefun 電網（直連電容／能源調節器／通量插頭）");
        placeBtn(4, record.type().coreMaterial(), record.type().displayName() + " &7控制台", infoLore, record.currentOutputPerSec() > 0, "rescan");

        // Slot 19: 總開關
        placeBtn(
                19,
                record.isEnabled() ? Material.LIME_DYE : Material.GRAY_DYE,
                record.isEnabled() ? "&a&l總開關：運作中" : "&7&l總開關：已暫停",
                List.of("&7暫停時將停止旋轉並停止輸出電力", "", "&e▸ 點擊切換開關"),
                record.isEnabled(),
                "toggle-enabled"
        );

        // Slot 20: 模組化轉子裝卸（1~8 枚）
        placeBtn(
                20,
                record.type() == KineticGeneratorType.WATERWHEEL ? Material.OAK_BOAT : Material.WHITE_BANNER,
                "&e&l" + record.type().rotorLabel() + " &7(" + record.rotorCount() + "/8)",
                List.of(
                        "&7目前裝配：&f" + record.rotorCount() + " / 8 枚",
                        diam > 0 ? "&73D 巨輪直徑：&b" + String.format(Locale.ROOT, "%.1f m", diam) : "&8尚未裝配轉子",
                        "",
                        "&a▸ 左鍵：從背包裝配 +1 枚",
                        "&c▸ 右鍵：卸下 -1 枚（無損退回）",
                        "&8提示：也可直接點擊下方背包的葉片／水車斗裝配"
                ),
                record.rotorCount() > 0,
                "rotor-slot"
        );

        // Slot 21: 進階升級槽（1 格）
        KineticUpgradeType up = record.upgrade();
        List<String> upLore = new ArrayList<>();
        upLore.add("&7目前安裝：&f" + up.displayName());
        upLore.add(up.summary());
        upLore.add("");
        if (up == KineticUpgradeType.NONE) {
            upLore.add("&a▸ 點擊下方背包中的「高速齒輪箱」或「暴風增幅軸承」即可安裝");
            upLore.add("&e▸ 或左鍵自動從背包搜尋並安裝升級模組");
        } else {
            upLore.add("&c▸ 點擊卸下升級模組（無損退回背包）");
        }
        placeBtn(21, up.iconMaterial(), "&d&l進階升級槽", upLore, up != KineticUpgradeType.NONE, "upgrade-slot");

        // Slot 22: 4 套免費外觀主題切換
        placeBtn(
                22,
                record.theme().iconMaterial(),
                "&b&l外觀風格：&f" + record.theme().displayName(),
                List.of(
                        "&7免費切換 4 套精雕 3D 旋轉主題（即時生效）",
                        "&8不影響發電數值，隨心搭配你的基地建築風格！",
                        "",
                        "&e▸ 點擊切換下一套外觀"
                ),
                false,
                "cycle-theme"
        );

        // Slot 23: 旋轉朝向（N/E/S/W）
        placeBtn(
                23,
                Material.COMPASS,
                "&e&l出軸朝向：&f" + record.facing().displayName(),
                List.of(
                        "&7決定 3D 巨輪掛載於機座哪一側",
                        "&8（注意：對應方向的正前方 1 格需留空）",
                        "",
                        "&e▸ 點擊順時針旋轉 90°"
                ),
                false,
                "rotate-facing"
        );

        // Slot 24: 粒子診斷／阻擋標紅
        placeBtn(
                24,
                Material.REDSTONE_TORCH,
                "&6&l輪盤範圍與阻擋診斷",
                List.of(
                        "&7目前通暢度：&f" + Math.round(record.clearanceRatio() * 100.0) + "%",
                        record.blockedSamples().isEmpty()
                                ? "&a✔ 無實心方塊阻擋輪盤"
                                : "&c✘ 偵測到 " + record.blockedSamples().size() + " 處方塊遮擋",
                        "",
                        "&e▸ 點擊於世界發射綠圈／紅點粒子標示"
                ),
                !record.blockedSamples().isEmpty(),
                "diagnose"
        );

        // Slot 25: 環境音效開關
        placeBtn(
                25,
                record.isSoundEnabled() ? Material.NOTE_BLOCK : Material.BARRIER,
                record.isSoundEnabled() ? "&a&l環境音效：開啟" : "&7&l環境音效：靜音",
                List.of(
                        "&7控制本機是否播放柔和風聲／流水聲",
                        "&8（48 格內無玩家時自動休眠）",
                        "",
                        "&e▸ 點擊切換靜音"
                ),
                record.isSoundEnabled(),
                "toggle-sound"
        );

        // 底排功能鈕
        placeBtn(39, Material.CLOCK, "&e重新掃描機座與環境", List.of("&7補好結構、挖開遮擋或引水後點擊立即刷新"), false, "rescan");
        placeBtn(40, Material.BARRIER, "&c&l關閉控制台", List.of(), false, "close");
        placeBtn(41, Material.SPECTRAL_ARROW, "&b開啟 Ponder 3D 機座教學", List.of("&7觀看 3×3×3 工業機座逐層 3D 組裝動畫"), false, "ponder");
    }

    private void placeBtn(int slot, Material mat, String name, List<String> lore, boolean glint, String action) {
        ItemStack icon = new ItemStack(mat);
        ItemMeta meta = icon.getItemMeta();
        if (meta != null) {
            meta.displayName(colorizeItemText(name));
            List<Component> compLore = new ArrayList<>();
            for (String line : lore) {
                compLore.add(colorizeItemText(line));
            }
            meta.lore(compLore);
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_ENCHANTS);
            if (glint) {
                meta.setEnchantmentGlintOverride(true);
            }
            icon.setItemMeta(meta);
        }
        inventory.setItem(slot, icon);
        if (action != null) {
            actions.put(slot, action);
        }
    }

    private boolean validateLiveAndPermission() {
        if (manager.getGenerator(record.blockKey()) != record) {
            viewer.closeInventory();
            return false;
        }
        if (!manager.canOperate(viewer, record)) {
            viewer.closeInventory();
            return false;
        }
        return true;
    }

    @Override
    public void handleClick(InventoryClickEvent event) {
        if (!validateLiveAndPermission()) return;
        String action = actions.get(event.getRawSlot());
        if (action == null) return;

        switch (action) {
            case "toggle-enabled" -> {
                record.setEnabled(!record.isEnabled());
                manager.evaluateSingleGenerator(record);
                manager.saveAllAsync();
                playClickSound(viewer);
                refresh();
            }
            case "rotor-slot" -> {
                if (event.isRightClick()) {
                    manager.removeRotorToPlayer(viewer, record);
                } else {
                    manager.installRotorFromPlayer(viewer, record, false);
                }
                refresh();
            }
            case "upgrade-slot" -> {
                if (record.upgrade() != KineticUpgradeType.NONE) {
                    manager.removeUpgradeToPlayer(viewer, record);
                } else {
                    if (!manager.installUpgradeFromPlayer(viewer, record, KineticUpgradeType.GEARBOX, false)) {
                        manager.installUpgradeFromPlayer(viewer, record, KineticUpgradeType.TURBO_BEARING, false);
                    }
                }
                refresh();
            }
            case "cycle-theme" -> {
                record.setTheme(record.theme().nextFor(record.type()));
                manager.saveAllAsync();
                playClickSound(viewer);
                refresh();
            }
            case "rotate-facing" -> {
                record.setFacing(record.facing().rotateClockwise());
                manager.evaluateSingleGenerator(record);
                manager.saveAllAsync();
                playClickSound(viewer);
                refresh();
            }
            case "diagnose" -> {
                playClickSound(viewer);
                viewer.closeInventory();
                manager.showDiagnosticParticles(viewer, record);
            }
            case "toggle-sound" -> {
                record.setSoundEnabled(!record.isSoundEnabled());
                manager.saveAllAsync();
                playClickSound(viewer);
                refresh();
            }
            case "rescan" -> {
                manager.evaluateSingleGenerator(record);
                playClickSound(viewer);
                refresh();
            }
            case "ponder" -> {
                playClickSound(viewer);
                viewer.closeInventory();
                viewer.performCommand("ponder start " + record.type().multiblockItemId().toLowerCase(Locale.ROOT));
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
        if (!validateLiveAndPermission()) return;
        ItemStack clicked = event.getCurrentItem();
        if (clicked == null || clicked.getType().isAir()) return;

        SlimefunItem sf = SlimefunItem.getByItem(clicked);
        if (sf == null) return;

        if (record.type().rotorItemId().equals(sf.getId())) {
            if (manager.installRotorFromPlayer(viewer, record, false)) {
                refresh();
            }
            return;
        }
        KineticUpgradeType up = KineticUpgradeType.fromSlimefunId(sf.getId());
        if (up != null) {
            if (manager.installUpgradeFromPlayer(viewer, record, up, false)) {
                refresh();
            }
        }
    }

    private void refresh() {
        inventory.clear();
        setupItems();
    }
}
