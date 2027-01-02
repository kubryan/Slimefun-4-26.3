package com.kubryan.sfutilitybridge.gui;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.List;

/**
 * 終端底部 6 格捷徑自訂編輯器（Java 54 格；基岩版自動分流至原生表單）：
 * <ul>
 *     <li>總覽模式（{@code selectedIndex < 0}）：呈現底部 6 格（Slot 46～51），點擊任一格切換功能。</li>
 *     <li>選取模式（{@code selectedIndex >= 0}）：列出全部候選功能（已存在別格自動互換）與清空留白。</li>
 * </ul>
 */
public final class TerminalShortcutEditorMenu extends BaseMenu {

    // 總覽模式：6 格置中鏡像槽位（Slot 46..51）
    private static final int[] MIRROR_SLOTS = {19, 20, 21, 23, 24, 25};
    private static final int MIRROR_LOCKED_CLOSE = 22;
    private static final int RESET_SLOT = 40;

    // 選取模式：候選功能網格
    private static final int[] PICKER_SLOTS = {
            10, 11, 12, 13, 14, 15, 16,
            19, 20, 21, 22, 23, 24, 25,
            28, 29, 30, 31, 32, 33, 34,
            37, 38, 39, 40, 41, 42, 43
    };
    private static final int CLEAR_SLOT = 45;
    private static final int PREV_PAGE_SLOT = 48;
    private static final int BACK_SLOT = 49;
    private static final int NEXT_PAGE_SLOT = 50;

    private final TerminalShortcutStore store;
    private int selectedIndex;
    private int pickerPage;
    private final List<TerminalShortcut> displayedCandidates = new ArrayList<>();

    public TerminalShortcutEditorMenu(SFUtilityBridge plugin, Player viewer, int selectedIndex) {
        this(plugin, viewer, selectedIndex, 0);
    }

    public TerminalShortcutEditorMenu(SFUtilityBridge plugin, Player viewer, int selectedIndex, int pickerPage) {
        super(plugin, viewer, "gui.terminal-shortcut-editor",
                selectedIndex >= 0
                        ? GuiTitleFormatter.format("&6&l更換第 " + (selectedIndex + 1) + " 格捷徑")
                        : GuiTitleFormatter.format("&6&l自訂底部捷徑"),
                54);
        this.store = plugin.getTerminalShortcutStore();
        this.selectedIndex = (selectedIndex >= 0 && selectedIndex < TerminalShortcut.SLOT_COUNT) ? selectedIndex : -1;
        this.pickerPage = Math.max(0, pickerPage);
    }

    @Override
    public void open() {
        var bedrock = plugin.getBedrockFormManager();
        if (bedrock != null && bedrock.isAvailableFor(viewer) && bedrock.openShortcutEditorForm(viewer)) {
            return;
        }
        super.open();
    }

    @Override
    protected void setupItems() {
        displayedCandidates.clear();
        ItemStack bg = makeItem(Material.BLACK_STAINED_GLASS_PANE, " ", List.of(), false);
        for (int i = 0; i < inventory.getSize(); i++) {
            inventory.setItem(i, bg);
        }

        if (store == null) {
            inventory.setItem(22, makeItem(Material.BARRIER, "&c捷徑儲存系統尚未就緒", List.of(), false));
            inventory.setItem(BACK_SLOT, makeItem(Material.ARROW, "&f返回終端", List.of(), false));
            return;
        }

        TerminalShortcut[] layout = store.getLayout(viewer.getUniqueId());
        if (selectedIndex < 0) {
            setupOverviewMode(layout);
        } else {
            setupPickerMode(layout);
        }
    }

    private void setupOverviewMode(TerminalShortcut[] layout) {
        inventory.setItem(4, makeItem(
                Material.COMPASS,
                "&e&l點擊下方任一槽位更換功能",
                List.of(
                        "&7Slot 46～51 共 6 格皆可自由配置（45／52 為裝飾邊框、53 為關閉鈕）",
                        "&7若選擇的功能已放在別格，將自動互換位置防止重複",
                        "&8提示：亦可於終端主介面直接「右鍵」任一底部捷徑！"
                ),
                false
        ));

        for (int i = 0; i < TerminalShortcut.SLOT_COUNT; i++) {
            TerminalShortcut sc = layout[i];
            int guiSlot = TerminalShortcut.SHORTCUT_GUI_SLOTS[i];
            List<String> lore = new ArrayList<>();
            lore.add("&7對應終端槽位：&f#" + guiSlot + "（第 " + (i + 1) + " 格）");
            lore.add("&7功能說明：&f" + sc.getDescription());
            lore.add("");
            lore.add("&e▸ 點擊更換此格捷徑");
            inventory.setItem(MIRROR_SLOTS[i], makeItem(
                    sc.getIcon(),
                    sc.getDisplayName() + " &8[#" + (i + 1) + "]",
                    lore,
                    !sc.isEmpty()
            ));
        }

        inventory.setItem(MIRROR_LOCKED_CLOSE, makeItem(
                Material.GRAY_STAINED_GLASS_PANE,
                "&7底部防誤觸分隔",
                List.of("&7終端第 53 格固定保留為紅色關閉按鈕"),
                false
        ));

        inventory.setItem(RESET_SLOT, makeItem(
                Material.TNT_MINECART,
                "&c&l一鍵還原預設捷徑",
                List.of("&7將 6 個槽位恢復為伺服器預設配置", "&e▸ 點擊立即還原"),
                false
        ));
        inventory.setItem(BACK_SLOT, makeItem(Material.ARROW, "&a◀ 返回實用橋接終端", List.of(), false));
    }

    private void setupPickerMode(TerminalShortcut[] layout) {
        TerminalShortcut current = layout[selectedIndex];
        inventory.setItem(4, makeItem(
                current.getIcon(),
                "&e&l目前編輯：第 " + (selectedIndex + 1) + " 格（" + current.getDisplayName() + "&e&l）",
                List.of("&7點擊下方任一功能立即套用（若已在別格會自動互換）"),
                !current.isEmpty()
        ));

        List<TerminalShortcut> candidates = TerminalShortcut.selectableCandidates();
        int perPage = PICKER_SLOTS.length;
        int totalPages = Math.max(1, (candidates.size() + perPage - 1) / perPage);
        if (pickerPage >= totalPages) {
            pickerPage = totalPages - 1;
        }
        int start = pickerPage * perPage;
        int end = Math.min(start + perPage, candidates.size());
        for (int i = start; i < end; i++) {
            TerminalShortcut sc = candidates.get(i);
            displayedCandidates.add(sc);
            int existingIdx = findIndex(layout, sc);
            boolean isHere = (existingIdx == selectedIndex);
            boolean isElsewhere = (existingIdx >= 0 && existingIdx != selectedIndex);

            List<String> lore = new ArrayList<>();
            lore.add("&7" + sc.getDescription());
            lore.add("");
            if (isHere) {
                lore.add("&a✔ 目前已設定在此槽位");
            } else if (isElsewhere) {
                lore.add("&e⇄ 目前位於第 " + (existingIdx + 1) + " 格（點擊將自動互換）");
            } else {
                lore.add("&e▸ 點擊放進第 " + (selectedIndex + 1) + " 格");
            }
            inventory.setItem(PICKER_SLOTS[i - start], makeItem(sc.getIcon(), sc.getDisplayName(), lore, isHere));
        }

        inventory.setItem(CLEAR_SLOT, makeItem(
                Material.GRAY_DYE,
                "&7清空此格（留白）",
                List.of("&7移除第 " + (selectedIndex + 1) + " 格捷徑並保留空白"),
                false
        ));
        if (totalPages > 1 && pickerPage > 0) {
            inventory.setItem(PREV_PAGE_SLOT, makeItem(
                    Material.SPECTRAL_ARROW,
                    "&e◀ 上一頁 &7(" + pickerPage + "/" + totalPages + ")",
                    List.of("&7檢視前頁候選功能"),
                    false
            ));
        }
        inventory.setItem(BACK_SLOT, makeItem(
                Material.ARROW,
                "&f返回 6 格編輯總覽",
                totalPages > 1 ? List.of("&7第 " + (pickerPage + 1) + " / " + totalPages + " 頁") : List.of(),
                false
        ));
        if (totalPages > 1 && pickerPage + 1 < totalPages) {
            inventory.setItem(NEXT_PAGE_SLOT, makeItem(
                    Material.SPECTRAL_ARROW,
                    "&e下一頁 ▶ &7(" + (pickerPage + 2) + "/" + totalPages + ")",
                    List.of("&7檢視更多候選功能"),
                    false
            ));
        }
    }

    @Override
    public void handleClick(InventoryClickEvent event) {
        int slot = event.getRawSlot();
        if (store == null) {
            if (slot == BACK_SLOT) {
                new MainMenu(plugin, viewer).open();
            }
            return;
        }

        if (selectedIndex < 0) {
            if (slot == BACK_SLOT) {
                playClickSound(viewer);
                new MainMenu(plugin, viewer).open();
                return;
            }
            if (slot == RESET_SLOT) {
                store.reset(viewer.getUniqueId());
                viewer.playSound(viewer.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 0.8f, 1.4f);
                viewer.sendMessage(colorizeItemText("&a[終端捷徑] 已還原為預設底部捷徑配置！"));
                setupItems();
                return;
            }
            for (int i = 0; i < MIRROR_SLOTS.length; i++) {
                if (slot == MIRROR_SLOTS[i]) {
                    playClickSound(viewer);
                    new TerminalShortcutEditorMenu(plugin, viewer, i).open();
                    return;
                }
            }
            return;
        }

        // 選取模式
        if (slot == BACK_SLOT) {
            playClickSound(viewer);
            new TerminalShortcutEditorMenu(plugin, viewer, -1).open();
            return;
        }
        if (slot == PREV_PAGE_SLOT && pickerPage > 0) {
            playClickSound(viewer);
            new TerminalShortcutEditorMenu(plugin, viewer, selectedIndex, pickerPage - 1).open();
            return;
        }
        if (slot == NEXT_PAGE_SLOT) {
            int totalPages = Math.max(1, (TerminalShortcut.selectableCandidates().size() + PICKER_SLOTS.length - 1) / PICKER_SLOTS.length);
            if (pickerPage + 1 < totalPages) {
                playClickSound(viewer);
                new TerminalShortcutEditorMenu(plugin, viewer, selectedIndex, pickerPage + 1).open();
                return;
            }
        }
        if (slot == CLEAR_SLOT) {
            store.assign(viewer.getUniqueId(), selectedIndex, TerminalShortcut.EMPTY);
            viewer.playSound(viewer.getLocation(), Sound.UI_BUTTON_CLICK, 0.8f, 0.9f);
            viewer.sendMessage(colorizeItemText("&e[終端捷徑] 已清空第 " + (selectedIndex + 1) + " 格。"));
            new MainMenu(plugin, viewer).open();
            return;
        }
        for (int i = 0; i < displayedCandidates.size(); i++) {
            if (slot == PICKER_SLOTS[i]) {
                TerminalShortcut chosen = displayedCandidates.get(i);
                int swappedFrom = store.assign(viewer.getUniqueId(), selectedIndex, chosen);
                viewer.playSound(viewer.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.7f, 1.3f);
                if (swappedFrom >= 0) {
                    viewer.sendMessage(colorizeItemText(
                            "&a[終端捷徑] 已將 " + chosen.getDisplayName()
                                    + " &a移至第 &f" + (selectedIndex + 1)
                                    + " &a格（並與第 &f" + (swappedFrom + 1) + " &a格互換）！"
                    ));
                } else {
                    viewer.sendMessage(colorizeItemText(
                            "&a[終端捷徑] 已將第 &f" + (selectedIndex + 1)
                                    + " &a格設為 " + chosen.getDisplayName() + "&a！"
                    ));
                }
                new MainMenu(plugin, viewer).open();
                return;
            }
        }
    }

    private static int findIndex(TerminalShortcut[] layout, TerminalShortcut target) {
        for (int i = 0; i < layout.length; i++) {
            if (layout[i] == target) {
                return i;
            }
        }
        return -1;
    }

    private static ItemStack makeItem(Material mat, String name, List<String> loreLines, boolean glint) {
        ItemStack s = new ItemStack(mat, 1);
        ItemMeta meta = s.getItemMeta();
        if (meta != null) {
            meta.displayName(colorizeItemText(name));
            if (loreLines != null && !loreLines.isEmpty()) {
                List<Component> lore = new ArrayList<>(loreLines.size());
                for (String l : loreLines) {
                    lore.add(colorizeItemText(l));
                }
                meta.lore(lore);
            }
            if (glint) {
                meta.setEnchantmentGlintOverride(true);
            }
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_ENCHANTS);
            s.setItemMeta(meta);
        }
        return s;
    }
}
