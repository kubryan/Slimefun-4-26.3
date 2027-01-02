package com.kubryan.sfutilitybridge.multiblock;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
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
 * 互動式多方塊逐層藍圖檢視器（54 格）：
 * - 總覽模式：列出所有已註冊的 SFU 自訂多方塊
 * - 逐層模式：以 5×7 視窗（支援大尺寸結構上下左右捲動與分層切換）呈現真實方塊圖示與觸發方塊高亮
 */
public class MultiblockBlueprintMenu extends BaseMenu {

    private static final int VIEW_COLS = 7;
    private static final int VIEW_ROWS = 5;

    private final AbstractSFUMultiblock selected;
    private int layerY;
    private int offsetX;
    private int offsetZ;

    public MultiblockBlueprintMenu(SFUtilityBridge plugin, Player viewer) {
        this(plugin, viewer, null, 0, 0, 0);
    }

    public MultiblockBlueprintMenu(
            SFUtilityBridge plugin,
            Player viewer,
            AbstractSFUMultiblock selected,
            int layerY,
            int offsetX,
            int offsetZ
    ) {
        super(
                plugin,
                viewer,
                "gui.multiblock-blueprint",
                selected == null
                        ? "&8&lSFU 終端 &7| &6&l多方塊藍圖目錄"
                        : "&8&lSFU 終端 &7| &6&l藍圖 &7· &e&l" + com.kubryan.sfutilitybridge.planner.MaterialKey.stripColors(selected.getItemName()),
                54
        );
        this.selected = selected;
        this.layerY = Math.max(0, layerY);
        this.offsetX = Math.max(0, offsetX);
        this.offsetZ = Math.max(0, offsetZ);
    }

    @Override
    protected void setupItems() {
        MultiblockManager mgr = plugin.getMultiblockManager();
        if (mgr == null) {
            registerButton(null, "close", 22, Material.BARRIER, "&c多方塊系統尚未就緒", List.of());
            fillBackground();
            return;
        }

        if (selected == null) {
            setupDirectory(mgr);
        } else {
            setupLayerView(selected);
        }
    }

    private void setupDirectory(MultiblockManager mgr) {
        List<AbstractSFUMultiblock> all = mgr.getAllMultiblocks();
        if (all.isEmpty()) {
            registerButton(
                    null,
                    "empty",
                    22,
                    Material.LIGHTNING_ROD,
                    "&e目前尚未註冊任何自訂多方塊",
                    List.of(
                            "&7多方塊基底框架已就緒！",
                            "&7之後新增繼承 AbstractSFUMultiblock 的多方塊時",
                            "&7會自動出現在此逐層藍圖目錄中。"
                    )
            );
        } else {
            int limit = Math.min(all.size(), 45);
            for (int i = 0; i < limit; i++) {
                AbstractSFUMultiblock mb = all.get(i);
                MultiblockStructure st = mb.getStructure();
                ItemStack icon = mb.getItem().clone();
                icon.setAmount(1);
                ItemMeta meta = icon.getItemMeta();
                if (meta != null) {
                    meta.displayName(colorizeItemText("&6&l" + com.kubryan.sfutilitybridge.planner.MaterialKey.stripColors(mb.getItemName())));
                    meta.lore(List.of(
                            colorizeItemText("&7尺寸：&f" + st.getWidth() + "×" + st.getHeight() + "×" + st.getDepth()),
                            colorizeItemText("&7觸發方塊：&e" + st.getTriggerMatcher().displayName()),
                            Component.empty(),
                            colorizeItemText("&e▸ 點擊開啟逐層結構藍圖")
                    ));
                    meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
                    icon.setItemMeta(meta);
                }
                inventory.setItem(i, icon);
                slotActions.put(i, "open:" + mb.getId());
            }
        }
        registerButton(null, "close", 49, Material.BARRIER, "&c&l關閉", List.of());
        fillBackground();
    }

    private void setupLayerView(AbstractSFUMultiblock mb) {
        MultiblockStructure st = mb.getStructure();
        int maxLayer = st.getHeight() - 1;
        layerY = Math.clamp(layerY, 0, maxLayer);
        int maxOffX = Math.max(0, st.getWidth() - VIEW_COLS);
        int maxOffZ = Math.max(0, st.getDepth() - VIEW_ROWS);
        offsetX = Math.clamp(offsetX, 0, maxOffX);
        offsetZ = Math.clamp(offsetZ, 0, maxOffZ);

        String[] rows = st.getLayers().get(layerY);
        for (int r = 0; r < VIEW_ROWS; r++) {
            int z = offsetZ + r;
            for (int c = 0; c < VIEW_COLS; c++) {
                int x = offsetX + c;
                int slot = r * 9 + (c + 1);
                if (z >= st.getDepth() || x >= st.getWidth()) {
                    continue;
                }
                char ch = rows[z].charAt(x);
                if (ch == MultiblockStructure.CHAR_IGNORE) {
                    continue;
                }
                boolean isTrigger = (layerY == st.getTriggerY() && x == st.getTriggerX() && z == st.getTriggerZ());
                BlockMatcher matcher = (ch == MultiblockStructure.CHAR_MUST_AIR)
                        ? BlockMatcher.air()
                        : st.getKeyMap().get(ch);
                if (matcher == null) {
                    continue;
                }

                ItemStack icon = matcher.representativeItem();
                icon.setAmount(1);
                ItemMeta meta = icon.getItemMeta();
                if (meta != null) {
                    meta.displayName(colorizeItemText((isTrigger ? "&e&l★ [觸發方塊] " : "&f") + matcher.displayName()));
                    List<Component> lore = new ArrayList<>();
                    lore.add(colorizeItemText("&7層數：&b第 " + (layerY + 1) + " 層 &8(相對座標 X=" + x + ", Z=" + z + ")"));
                    if (isTrigger) {
                        lore.add(colorizeItemText("&6右鍵此方塊啟動多方塊（或以板手診斷）"));
                    }
                    meta.lore(lore);
                    meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
                    if (isTrigger) {
                        meta.setEnchantmentGlintOverride(true);
                    }
                    icon.setItemMeta(meta);
                }
                inventory.setItem(slot, icon);
            }
        }

        // 底排控制列
        if (layerY > 0) {
            registerButton(null, "layer-down", 45, Material.ARROW, "&e▼ 下一層（第 " + layerY + " 層）", List.of());
        }
        if (layerY < maxLayer) {
            registerButton(null, "layer-up", 46, Material.ARROW, "&a▲ 上一層（第 " + (layerY + 2) + " 層）", List.of());
        }

        // 3D 實體投影按鈕（槽位 47）
        var holo = plugin.getMultiblockHologramManager();
        if (holo != null) {
            boolean active = holo.hasActiveProjection(viewer);
            registerButton(
                    null,
                    "toggle-3d",
                    47,
                    active ? Material.REDSTONE_TORCH : Material.BEACON,
                    active ? "&c&l關閉 3D 實體投影" : "&b&l✨ 啟動 3D 實體投影",
                    active
                            ? List.of("&7目前已有進行中的 3D 投影", "&e▸ 點擊立即清除投影")
                            : List.of(
                                    "&7在世界中生成專屬半透明 3D 結構投影",
                                    "&7▪ 缺漏處以&b水藍光框&7提示，放錯處以&c紅光框&7高亮",
                                    "&7▪ 支援 Shift+左鍵旋轉方向，蓋完自動關閉",
                                    "",
                                    "&e▸ 點擊後再拿診斷板手右鍵地面錨定"
                            )
            );
        }

        // 材料總表卡
        List<String> matLore = new ArrayList<>();
        matLore.add("&7目前顯示：&b第 " + (layerY + 1) + " / " + st.getHeight() + " 層");
        matLore.add("&7尺寸：&f" + st.getWidth() + "×" + st.getHeight() + "×" + st.getDepth());
        matLore.add("");
        for (MultiblockStructure.MaterialSummary s : st.computeMaterialSummary()) {
            matLore.add("&f▪ " + s.matcher().displayName() + " &e×" + s.count());
        }
        registerButton(null, "noop", 48, Material.CHEST, "&a&l材料總表", matLore);

        registerButton(null, "back-dir", 49, Material.BOOK, "&7&l返回藍圖目錄", List.of());

        if (plugin.getMultiblockHologramManager() != null) {
            registerButton(null, "start-ponder", 50, Material.SPECTRAL_ARROW, "&d&lPonder 逐格教學", List.of(
                    "&7直接在面前 3 格投影逐格動畫教學（免板手）",
                    "&7支援單擊播放／暫停、上一步／下一步、旋轉、顯示整層",
                    "",
                    "&e▸ 點擊開始 Ponder 組裝教學"
            ));
        }

        if (maxOffX > 0) {
            registerButton(null, "scroll-x", 51, Material.COMPASS, "&b橫向捲動視窗",
                    List.of("&7目前 X 偏移：" + offsetX + " / " + maxOffX, "&e▸ 點擊切換視窗位置"));
        }
        if (maxOffZ > 0) {
            registerButton(null, "scroll-z", 52, Material.COMPASS, "&b縱向捲動視窗",
                    List.of("&7目前 Z 偏移：" + offsetZ + " / " + maxOffZ, "&e▸ 點擊切換視窗位置"));
        }
        registerButton(null, "close", 53, Material.BARRIER, "&c&l關閉", List.of());

        fillBackground();
    }

    @Override
    public void handleClick(InventoryClickEvent event) {
        String action = slotActions.get(event.getSlot());
        if (action == null || action.equals("noop")) {
            return;
        }
        if (action.startsWith("open:")) {
            String id = action.substring(5);
            AbstractSFUMultiblock mb = plugin.getMultiblockManager().getById(id);
            if (mb != null) {
                playClickSound(viewer);
                new MultiblockBlueprintMenu(plugin, viewer, mb, 0, 0, 0).open();
            }
            return;
        }
        switch (action) {
            case "layer-down" -> {
                playClickSound(viewer);
                new MultiblockBlueprintMenu(plugin, viewer, selected, Math.max(0, layerY - 1), offsetX, offsetZ).open();
            }
            case "layer-up" -> {
                playClickSound(viewer);
                new MultiblockBlueprintMenu(plugin, viewer, selected, layerY + 1, offsetX, offsetZ).open();
            }
            case "toggle-3d" -> {
                var holo = plugin.getMultiblockHologramManager();
                if (holo != null) {
                    playClickSound(viewer);
                    viewer.closeInventory();
                    if (holo.hasActiveProjection(viewer)) {
                        holo.clearProjection(viewer);
                        viewer.sendActionBar(colorizeItemText("&7已關閉 3D 多方塊藍圖投影。"));
                    } else {
                        holo.beginProjection(viewer, selected);
                    }
                }
            }
            case "start-ponder" -> {
                var holo = plugin.getMultiblockHologramManager();
                if (holo != null && selected != null) {
                    playClickSound(viewer);
                    viewer.closeInventory();
                    holo.beginPonderInFront(viewer, PonderCatalog.fromSfuMultiblock(selected));
                }
            }
            case "scroll-x" -> {
                playClickSound(viewer);
                int maxOffX = Math.max(0, selected.getStructure().getWidth() - VIEW_COLS);
                int nextX = (offsetX + 1) > maxOffX ? 0 : offsetX + 1;
                new MultiblockBlueprintMenu(plugin, viewer, selected, layerY, nextX, offsetZ).open();
            }
            case "scroll-z" -> {
                playClickSound(viewer);
                int maxOffZ = Math.max(0, selected.getStructure().getDepth() - VIEW_ROWS);
                int nextZ = (offsetZ + 1) > maxOffZ ? 0 : offsetZ + 1;
                new MultiblockBlueprintMenu(plugin, viewer, selected, layerY, offsetX, nextZ).open();
            }
            case "back-dir" -> {
                playClickSound(viewer);
                new MultiblockBlueprintMenu(plugin, viewer).open();
            }
            case "close" -> {
                playClickSound(viewer);
                viewer.closeInventory();
            }
            default -> {
            }
        }
    }
}
