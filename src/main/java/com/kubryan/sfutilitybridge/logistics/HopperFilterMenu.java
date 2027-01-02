package com.kubryan.sfutilitybridge.logistics;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import com.kubryan.sfutilitybridge.gui.GuiTheme;
import com.kubryan.sfutilitybridge.logistics.HopperFilterData.FilterBlockKind;
import com.kubryan.sfutilitybridge.logistics.HopperFilterData.FilterMode;
import com.kubryan.sfutilitybridge.logistics.HopperFilterData.MatchMode;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.List;

/**
 * 漏斗／發射器／投擲器過濾設定 GUI（固定 6 排 54 格，全單擊、防複製、雙色分區排版）：
 * <ul>
 *     <li>第 1～3 排（0..26）：過濾樣本清單區（依升級解鎖 9／18／27 格，未解鎖格以灰色玻璃片標示）。</li>
 *     <li>第 4 排（27..35）：深色玻璃片分隔排。</li>
 *     <li>第 5 排（36..44）：固定功能控制區（36 模式、38 比對精度、40 推入切換、42 容量顯示、44 清空二次確認）。</li>
 *     <li>第 6 排（45..53）：狀態列（49 中央狀態摘要，其餘個人主題畫布對稱收尾）。</li>
 * </ul>
 */
public final class HopperFilterMenu extends BaseMenu {

    private static final int SLOT_MODE = 36;
    private static final int SLOT_MATCH_MODE = 38;
    private static final int SLOT_PUSH = 40;
    private static final int SLOT_CAPACITY = 42;
    private static final int SLOT_CLEAR = 44;
    private static final int SLOT_STATUS = 49;
    private static final long CLEAR_CONFIRM_WINDOW_MS = 3000L;

    private final HopperFilterManager manager;
    private final Location blockLocation;
    private final Material expectedMaterial;
    private final FilterBlockKind expectedKind;
    private final long expectedEpoch;

    private long clearConfirmUntilMs = 0L;

    public HopperFilterMenu(
            SFUtilityBridge plugin,
            HopperFilterManager manager,
            Player viewer,
            Block targetBlock
    ) {
        super(
                plugin,
                viewer,
                "gui.hopper-filter-menu",
                "&8&lSFU 終端 &7| &b&l" + FilterBlockKind.specificBlockLabel(targetBlock.getType().name()) + "過濾設定",
                54
        );
        this.manager = manager;
        this.blockLocation = targetBlock.getLocation().clone();
        this.expectedMaterial = targetBlock.getType();
        this.expectedKind = FilterBlockKind.fromMaterialName(targetBlock.getType().name());
        this.expectedEpoch = manager.getBlockEpoch(targetBlock.getLocation());
    }

    @Override
    protected void setupItems() {
        Block block = resolveValidTargetBlock();
        if (block == null) {
            notifyBlockGoneAndClose();
            return;
        }

        HopperFilterData data = manager.getOrDefaultForMenu(block);
        int unlocked = data.unlockedSlots();

        // 第 1～3 排（0..26）：樣本清單區
        ItemStack lockedPane = buildIcon(
                Material.GRAY_STAINED_GLASS_PANE,
                "&7🔒 尚未解鎖格位",
                List.of(
                        "&7尚未解鎖，使用「&e過濾容量升級&7」提升格數",
                        "&8（每升級一次 +9 格，最高 27 格）"
                ),
                false
        );

        for (int i = 0; i < HopperFilterData.MAX_SLOTS; i++) {
            if (i < unlocked) {
                ItemStack sample = data.getSample(i);
                if (sample != null) {
                    inventory.setItem(i, decorateSampleForDisplay(sample));
                } else {
                    inventory.setItem(i, null);
                }
                slotActions.put(i, "sample_slot");
            } else {
                inventory.setItem(i, lockedPane);
                slotActions.put(i, "locked_slot");
            }
        }

        // 第 4 排（27..35）：個人主題分隔排
        GuiTheme theme = GuiTheme.readFor(plugin, viewer);
        ItemStack divider = theme.createTopDividerPane(Material.LIGHT_BLUE_STAINED_GLASS_PANE);
        for (int i = 27; i <= 35; i++) {
            inventory.setItem(i, divider);
        }

        // 第 5～6 排背景：跟隨個人主題內畫布
        ItemStack spacer = theme.createCanvasItem();
        for (int i = 36; i <= 53; i++) {
            inventory.setItem(i, spacer);
        }

        // 第 5 排固定功能按鈕（36 / 38 / 40 / 42 / 44 均勻對稱）
        renderModeButton(data);
        renderMatchModeButton(data);
        renderPushButton(data);
        renderCapacityButton(data);
        renderClearButton(data);

        // 第 6 排中央狀態摘要
        renderStatusBadge(data);
    }

    private void renderModeButton(HopperFilterData data) {
        boolean isWhitelist = data.mode() == FilterMode.WHITELIST;
        Material icon = isWhitelist ? Material.LIME_WOOL : Material.RED_WOOL;
        String title = isWhitelist ? "&a&l模式：白名單" : "&c&l模式：黑名單";
        List<String> lore = isWhitelist
                ? List.of(
                "&7目前規則：&a只有清單內物品能通過",
                "&8（空清單時什麼都不會通過）",
                "",
                "&e▸ 左鍵點擊切換為 &c黑名單"
        )
                : List.of(
                "&7目前規則：&c清單內物品不能通過",
                "&8（空清單時全部照常通過）",
                "",
                "&e▸ 左鍵點擊切換為 &a白名單"
        );
        inventory.setItem(SLOT_MODE, buildIcon(icon, title, lore, true));
        slotActions.put(SLOT_MODE, "toggle_mode");
    }

    private void renderMatchModeButton(HopperFilterData data) {
        MatchMode mm = data.matchMode();
        Material icon;
        String title;
        List<String> lore;
        boolean glint;
        switch (mm) {
            case MATERIAL_ONLY -> {
                icon = Material.AMETHYST_SHARD;
                title = "&d&l比對：僅比對材質";
                lore = List.of(
                        "&7原版物品將&d忽略耐久、附魔與改名",
                        "&7適合刷怪塔回收各式弓、防具與工具",
                        "&8※ Slimefun 自訂物品仍維持嚴格完全比對",
                        "",
                        "&e▸ 左鍵點擊切換為 &a依黏液 ID 比對"
                );
                glint = true;
            }
            case SLIMEFUN_ID -> {
                icon = Material.SLIME_BALL;
                title = "&a&l比對：依黏液 ID 比對";
                lore = List.of(
                        "&7Slimefun 物品只要 &aID 相同&7即命中",
                        "&7自動忽略電池充能、靈魂瓶進度、美食家品質與匠魂耐久",
                        "&8※ 原版物品維持精準比對，絕不誤吸原版素材",
                        "",
                        "&e▸ 左鍵點擊切換為 &f完全比對"
                );
                glint = true;
            }
            default -> {
                icon = Material.SPYGLASS;
                title = "&f&l比對：完全比對";
                lore = List.of(
                        "&7完全相符才算命中（含耐久、附魔與 NBT）",
                        "&7適合精準分類附魔書或特定道具",
                        "",
                        "&e▸ 左鍵點擊切換為 &d僅比對材質（模糊）"
                );
                glint = false;
            }
        }
        inventory.setItem(SLOT_MATCH_MODE, buildIcon(icon, title, lore, glint));
        slotActions.put(SLOT_MATCH_MODE, "toggle_match_mode");
    }

    private void renderPushButton(HopperFilterData data) {
        boolean blockPush = data.blockPush();
        Material icon = blockPush ? Material.IRON_BARS : Material.OAK_FENCE_GATE;
        String title = blockPush ? "&c&l上游推入：擋下" : "&a&l上游推入：放行";
        List<String> lore = blockPush
                ? List.of(
                "&7上游漏斗／投擲器／漏斗礦車推入時",
                "&c同樣依過濾清單攔截&7（防止繞過分類）",
                "",
                "&e▸ 左鍵點擊改為 &a放行推入"
        )
                : List.of(
                "&7上游推入&a全部放行&7，僅過濾本方塊",
                "&7自身的主動吸入／撿取／發射行為",
                "",
                "&e▸ 左鍵點擊改為 &c擋下推入"
        );
        inventory.setItem(SLOT_PUSH, buildIcon(icon, title, lore, false));
        slotActions.put(SLOT_PUSH, "toggle_push");
    }

    private void renderCapacityButton(HopperFilterData data) {
        int used = data.sampleCount();
        int max = data.unlockedSlots();
        boolean maxed = !HopperFilterData.canUpgrade(data.upgradeLevel());

        List<String> lore = new ArrayList<>();
        lore.add("&7已登錄樣本：&f" + used + " &7/ &e" + max + " 格");
        lore.add("&7目前升級階段：&b" + data.upgradeLevel() + " / " + HopperFilterData.MAX_UPGRADE_LEVEL);
        lore.add("");
        if (maxed) {
            lore.add("&a✔ 已達上限（27 格）");
        } else {
            lore.add("&7主手手持「&e過濾容量升級&7」");
            lore.add("&7右鍵此方塊可解鎖 &a+9 格");
        }
        inventory.setItem(SLOT_CAPACITY, buildIcon(
                maxed ? Material.ENDER_CHEST : Material.CHEST,
                "&e&l過濾格數：&f" + max + " 格",
                lore,
                maxed
        ));
    }

    private void renderClearButton(HopperFilterData data) {
        boolean confirming = System.currentTimeMillis() < clearConfirmUntilMs;
        if (confirming) {
            inventory.setItem(SLOT_CLEAR, buildIcon(
                    Material.RED_CONCRETE,
                    "&c&l⚠ 確定清空？再點一次",
                    List.of(
                            "&e請於 3 秒內再次左鍵點擊確認清空",
                            "&7將會移除全部 &f" + data.sampleCount() + " &7項過濾樣本"
                    ),
                    true
            ));
        } else {
            inventory.setItem(SLOT_CLEAR, buildIcon(
                    Material.BARRIER,
                    "&c&l清空過濾清單",
                    List.of(
                            "&7左鍵清空全部樣本",
                            "&8（需二次確認，避免手滑誤清）"
                    ),
                    false
            ));
        }
        slotActions.put(SLOT_CLEAR, "clear_samples");
    }

    private void renderStatusBadge(HopperFilterData data) {
        int count = data.sampleCount();
        String title;
        Material icon;
        List<String> lore = new ArrayList<>();

        if (count == 0) {
            if (data.mode() == FilterMode.WHITELIST) {
                icon = Material.PAPER;
                title = "&e&l狀態：目前什麼都不會通過";
                lore.add("&7目前為 &a白名單 &7且清單為空");
                lore.add("&7將攔截所有自動吸入與接收");
            } else {
                icon = Material.LIME_DYE;
                title = "&a&l狀態：目前全部照常通過";
                lore.add("&7目前為 &c黑名單 &7且清單為空");
                lore.add("&7所有物品皆可正常通過");
            }
        } else {
            icon = Material.COMPASS;
            title = "&b&l狀態：清單共 " + count + " 項";
            String matchLabel = switch (data.matchMode()) {
                case EXACT -> "&f完全比對";
                case MATERIAL_ONLY -> "&d僅比對材質";
                case SLIMEFUN_ID -> "&b黏液 ID 比對";
            };
            lore.add("&7規則：" + (data.mode() == FilterMode.WHITELIST ? "&a白名單" : "&c黑名單")
                    + " &8| &7比對：" + matchLabel);
            lore.add("&7上游推入：" + (data.blockPush() ? "&c擋下" : "&a放行"));
        }
        lore.add("");
        lore.add("&e▸ 點擊下方背包物品：&f加入樣本（不消耗物品）");
        lore.add("&e▸ 點擊上方清單樣本：&f移除樣本");

        inventory.setItem(SLOT_STATUS, buildIcon(icon, title, lore, false));
    }

    @Override
    public void handleClick(InventoryClickEvent event) {
        int rawSlot = event.getRawSlot();
        String action = slotActions.get(rawSlot);
        if (action == null) {
            return;
        }

        Block block = resolveValidTargetBlock();
        if (block == null) {
            notifyBlockGoneAndClose();
            return;
        }
        if (!manager.canModifyBlock(viewer, block)) {
            viewer.closeInventory();
            return;
        }

        HopperFilterData latest = manager.getOrDefaultForMenu(block);

        switch (action) {
            case "locked_slot" -> {
                playErrorSound(viewer);
                viewer.sendActionBar(colorizeItemText("&7此格尚未解鎖，請使用「&e過濾容量升級&7」擴充格數。"));
            }
            case "sample_slot" -> handleSampleSlotClick(block, latest, rawSlot, event.getCursor());
            case "toggle_mode" -> {
                clearConfirmUntilMs = 0L;
                HopperFilterData updated = latest.withMode(latest.mode().toggle());
                manager.saveFilterData(block, updated);
                playToggleSound(viewer, updated.mode() == FilterMode.WHITELIST);
                refresh();
            }
            case "toggle_match_mode" -> {
                clearConfirmUntilMs = 0L;
                HopperFilterData updated = latest.withMatchMode(latest.matchMode().toggle());
                manager.saveFilterData(block, updated);
                playToggleSound(viewer, updated.matchMode() == MatchMode.MATERIAL_ONLY);
                refresh();
            }
            case "toggle_push" -> {
                clearConfirmUntilMs = 0L;
                HopperFilterData updated = latest.withBlockPush(!latest.blockPush());
                manager.saveFilterData(block, updated);
                playToggleSound(viewer, !updated.blockPush());
                refresh();
            }
            case "clear_samples" -> handleClearClick(block, latest);
            default -> {
            }
        }
    }

    @Override
    public void handleBottomClick(InventoryClickEvent event) {
        ItemStack clicked = event.getCurrentItem();
        if (clicked == null || clicked.getType().isAir()) {
            return;
        }
        Block block = resolveValidTargetBlock();
        if (block == null) {
            notifyBlockGoneAndClose();
            return;
        }
        if (!manager.canModifyBlock(viewer, block)) {
            viewer.closeInventory();
            return;
        }

        HopperFilterData latest = manager.getOrDefaultForMenu(block);
        if (latest.containsSimilar(clicked)) {
            playClickSound(viewer);
            viewer.sendActionBar(colorizeItemText("&e此物品樣本已在過濾清單中。"));
            return;
        }
        int emptySlot = latest.firstEmptyUnlockedSlot();
        if (emptySlot < 0) {
            playErrorSound(viewer);
            viewer.sendActionBar(colorizeItemText("&c過濾清單已滿（" + latest.unlockedSlots() + " 格），請先移除樣本或使用過濾容量升級！"));
            return;
        }

        clearConfirmUntilMs = 0L;
        HopperFilterData updated = latest.withSampleAt(emptySlot, clicked);
        manager.saveFilterData(block, updated);
        playSuccessSound(viewer);
        refresh();
    }

    private void handleSampleSlotClick(Block block, HopperFilterData latest, int slot, ItemStack cursor) {
        if (slot < 0 || slot >= latest.unlockedSlots()) {
            return;
        }
        ItemStack existing = latest.getSample(slot);
        if (existing != null) {
            // 點擊已有樣本 → 移除樣本
            clearConfirmUntilMs = 0L;
            HopperFilterData updated = latest.withSampleAt(slot, null);
            manager.saveFilterData(block, updated);
            playClickSound(viewer);
            refresh();
            return;
        }
        // 電腦版若有游標物品點空格，也可直接複製一份樣本（不消耗）
        if (cursor != null && !cursor.getType().isAir()) {
            if (latest.containsSimilar(cursor)) {
                playClickSound(viewer);
                viewer.sendActionBar(colorizeItemText("&e此物品樣本已在過濾清單中。"));
                return;
            }
            clearConfirmUntilMs = 0L;
            HopperFilterData updated = latest.withSampleAt(slot, cursor);
            manager.saveFilterData(block, updated);
            playSuccessSound(viewer);
            refresh();
        } else {
            viewer.sendActionBar(colorizeItemText("&7提示：直接單擊下方背包物品即可複製為過濾樣本。"));
        }
    }

    private void handleClearClick(Block block, HopperFilterData latest) {
        if (latest.sampleCount() == 0) {
            playClickSound(viewer);
            viewer.sendActionBar(colorizeItemText("&7過濾清單目前已經是空的。"));
            return;
        }
        long now = System.currentTimeMillis();
        if (now < clearConfirmUntilMs) {
            clearConfirmUntilMs = 0L;
            HopperFilterData updated = latest.withClearedSamples();
            manager.saveFilterData(block, updated);
            playSuccessSound(viewer);
            viewer.sendActionBar(colorizeItemText("&a✔ 已清空全部過濾樣本。"));
            refresh();
            return;
        }

        clearConfirmUntilMs = now + CLEAR_CONFIRM_WINDOW_MS;
        playClickSound(viewer);
        refresh();

        final long expectedToken = clearConfirmUntilMs;
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (!viewer.isOnline()) {
                return;
            }
            if (clearConfirmUntilMs == expectedToken && viewer.getOpenInventory().getTopInventory().getHolder() == this) {
                clearConfirmUntilMs = 0L;
                refresh();
            }
        }, 62L);
    }

    private Block resolveValidTargetBlock() {
        if (blockLocation.getWorld() == null) {
            return null;
        }
        if (!blockLocation.getWorld().isChunkLoaded(blockLocation.getBlockX() >> 4, blockLocation.getBlockZ() >> 4)) {
            return null;
        }
        Block block = blockLocation.getBlock();
        if (block.getType() != expectedMaterial) {
            return null;
        }
        if (FilterBlockKind.fromMaterialName(block.getType().name()) != expectedKind) {
            return null;
        }
        if (manager.getBlockEpoch(blockLocation) != expectedEpoch) {
            return null;
        }
        return block;
    }

    private void notifyBlockGoneAndClose() {
        playErrorSound(viewer);
        BaseMenu.sendConfigMessage(plugin, viewer, "messages.hopper-filter-block-gone",
                "&c目標方塊已消失或被拆除，已關閉過濾設定介面。");
        viewer.closeInventory();
    }

    private void refresh() {
        inventory.clear();
        slotActions.clear();
        setupItems();
    }

    private static ItemStack decorateSampleForDisplay(ItemStack pristineSample) {
        ItemStack display = pristineSample.clone();
        display.setAmount(1);
        ItemMeta meta = display.getItemMeta();
        if (meta != null) {
            List<Component> lore = meta.hasLore() && meta.lore() != null
                    ? new ArrayList<>(meta.lore())
                    : new ArrayList<>();
            lore.add(Component.empty());
            lore.add(colorizeItemText("&c▸ 左鍵點擊移除此過濾樣本"));
            meta.lore(lore);
            display.setItemMeta(meta);
        }
        return display;
    }

    private static ItemStack buildStaticPane(Material material, String name) {
        ItemStack pane = new ItemStack(material);
        ItemMeta meta = pane.getItemMeta();
        if (meta != null) {
            meta.displayName(colorizeItemText(name));
            pane.setItemMeta(meta);
        }
        return pane;
    }

    private static ItemStack buildIcon(Material material, String name, List<String> loreLines, boolean glint) {
        ItemStack item = new ItemStack(material);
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
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_ENCHANTS);
            if (glint) {
                meta.setEnchantmentGlintOverride(true);
            }
            item.setItemMeta(meta);
        }
        return item;
    }
}
