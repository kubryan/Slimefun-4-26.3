package com.kubryan.sfutilitybridge.ranking;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import com.kubryan.sfutilitybridge.gui.GuiTheme;
import com.kubryan.sfutilitybridge.gui.MainMenu;
import com.kubryan.sfutilitybridge.ranking.HonorLeaderboardService.LeaderboardSnapshot;
import com.kubryan.sfutilitybridge.ranking.HonorLeaderboardService.RankCategory;
import com.kubryan.sfutilitybridge.ranking.HonorLeaderboardService.RankEntry;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;

import java.util.ArrayList;
import java.util.List;

/**
 * 跨端榮譽排行榜 Java 箱子介面（54 格雙色鑲框，套用個人 {@link GuiTheme}）：
 * <ul>
 *     <li>頂排（2..6）：5 大榮譽分頁（mcMMO 戰力／有效遊玩／生態釣魚／美食圖鑑／開荒任務）。</li>
 *     <li>頒獎台（21 #2、22 #1 發光、23 #3）＋ 下排（28..34 #4～#10）＋ 個人排名卡（Slot 40）。</li>
 * </ul>
 */
public final class HonorLeaderboardMenu extends BaseMenu {

    private static final int[] PODIUM_SLOTS = {22, 21, 23}; // #1 中央、#2 左、#3 右
    private static final int[] LOWER_SLOTS = {28, 29, 30, 31, 32, 33, 34}; // #4 .. #10

    private final RankCategory activeCategory;

    public HonorLeaderboardMenu(SFUtilityBridge plugin, Player viewer) {
        this(plugin, viewer, HonorLeaderboardService.parseCategory(
                null,
                plugin.getMcMmoBridgeManager() != null && plugin.getMcMmoBridgeManager().isAvailable()
        ));
    }

    public HonorLeaderboardMenu(SFUtilityBridge plugin, Player viewer, RankCategory category) {
        super(
                plugin,
                viewer,
                "gui.honor-leaderboard",
                "&8&lSFU 終端 &7| &6&l榮譽排行 &7· &e&l" + (category != null ? category.displayName() : "排行"),
                54
        );
        this.activeCategory = (category != null) ? category : RankCategory.PLAYTIME;
    }

    @Override
    protected void setupItems() {
        GuiTheme theme = GuiTheme.readFor(plugin, viewer);
        ItemStack bezel = theme.createBezelPane();
        ItemStack divider = theme.createTopDividerPane(activeCategory.accentPane());
        ItemStack canvas = theme.createCanvasItem();

        for (int i = 0; i < 54; i++) {
            inventory.setItem(i, bezel);
        }
        for (int i = 9; i <= 17; i++) {
            inventory.setItem(i, divider);
        }
        int[] rowStarts = {19, 28, 37};
        for (int s : rowStarts) {
            for (int c = 0; c < 7; c++) {
                inventory.setItem(s + c, canvas);
            }
        }

        // 頂排 5 大分類頁籤
        for (RankCategory cat : RankCategory.values()) {
            boolean selected = (cat == activeCategory);
            String title = selected ? "&6&l" + cat.displayName() + " &f●" : "&7" + cat.displayName();
            List<String> lore = List.of(
                    "&7" + cat.description(),
                    "",
                    selected ? "&a✔ 目前檢視中" : "&e▸ 單擊切換排行榜"
            );
            inventory.setItem(cat.tabSlot(), buildIcon(cat.icon(), title, lore, selected));
            slotActions.put(cat.tabSlot(), "tab:" + cat.name());
            if (selected) {
                inventory.setItem(cat.tabSlot() + 9, theme.createIndicatorPane("&f▲ " + cat.displayName()));
            }
        }

        LeaderboardSnapshot snapshot = HonorLeaderboardService.query(
                plugin, activeCategory, 10, viewer.getUniqueId(), viewer.getName()
        );

        if (!snapshot.available()) {
            inventory.setItem(31, buildIcon(
                    Material.BARRIER,
                    "&e此排行項目目前未啟用",
                    List.of("&7" + snapshot.unavailableReason()),
                    false
            ));
        } else if (snapshot.topEntries().isEmpty()) {
            inventory.setItem(31, buildIcon(
                    Material.PAPER,
                    "&7暫無上榜紀錄",
                    List.of("&7成為第一位登上「&e" + activeCategory.displayName() + "&7」的玩家吧！"),
                    false
            ));
        } else {
            List<RankEntry> entries = snapshot.topEntries();
            for (int i = 0; i < entries.size() && i < 10; i++) {
                RankEntry entry = entries.get(i);
                int slot = (i < 3) ? PODIUM_SLOTS[i] : LOWER_SLOTS[i - 3];
                boolean isViewer = (entry.playerUuid() != null && entry.playerUuid().equals(viewer.getUniqueId()))
                        || entry.playerName().equalsIgnoreCase(viewer.getName());
                String medal = HonorLeaderboardService.medalPrefix(entry.rank());
                String rankColor = switch (entry.rank()) {
                    case 1 -> "&6&l";
                    case 2 -> "&f&l";
                    case 3 -> "&c&l";
                    default -> "&e";
                };
                List<String> lore = new ArrayList<>();
                lore.add("&7成績：&b&l" + entry.formattedScore());
                lore.add("&7名次：&f第 " + entry.rank() + " 名 &8/ 共 " + snapshot.totalParticipants() + " 人");
                if (isViewer) {
                    lore.add("&a★ 這就是你！");
                }
                inventory.setItem(slot, buildRankHead(
                        entry,
                        rankColor + medal + " " + entry.playerName(),
                        lore,
                        entry.rank() == 1
                ));
            }
        }

        // 個人當前排名卡（Slot 40）
        List<String> myLore = new ArrayList<>();
        if (snapshot.viewerEntry() != null) {
            myLore.add("&7我的名次：&e第 " + snapshot.viewerEntry().rank() + " 名 &8/ 共 " + snapshot.totalParticipants() + " 人");
            myLore.add("&7目前成績：&a" + snapshot.viewerEntry().formattedScore());
        } else {
            myLore.add("&7尚未在此榜單留下紀錄");
        }
        myLore.add("&8提示：於 Discord 輸入 /rank 也能隨時查詢！");
        inventory.setItem(40, buildViewerHead("&b&l我的名次 · " + viewer.getName(), myLore));

        // 底部導覽列
        inventory.setItem(49, buildIcon(Material.ARROW, "&e◀ 返回收集與任務", List.of("&7回到 SFUtilityBridge 主選單"), false));
        slotActions.put(49, "back");
        inventory.setItem(53, buildIcon(Material.BARRIER, "&c&l關閉選單", List.of(), false));
        slotActions.put(53, "close");
    }

    @Override
    public void handleClick(InventoryClickEvent event) {
        String action = slotActions.get(event.getRawSlot());
        if (action == null) {
            return;
        }
        if ("back".equals(action)) {
            playClickSound(viewer);
            new MainMenu(plugin, viewer, MainMenu.Category.COLLECTION).open();
            return;
        }
        if ("close".equals(action)) {
            playClickSound(viewer);
            viewer.closeInventory();
            return;
        }
        if (action.startsWith("tab:")) {
            RankCategory clicked = RankCategory.fromTabSlot(event.getRawSlot());
            if (clicked != null && clicked != activeCategory) {
                playClickSound(viewer);
                new HonorLeaderboardMenu(plugin, viewer, clicked).open();
            }
        }
    }

    private ItemStack buildRankHead(RankEntry entry, String title, List<String> loreLines, boolean glint) {
        ItemStack skull = new ItemStack(Material.PLAYER_HEAD);
        ItemMeta meta = skull.getItemMeta();
        if (meta instanceof SkullMeta sm) {
            if (entry.playerUuid() != null) {
                sm.setOwningPlayer(Bukkit.getOfflinePlayer(entry.playerUuid()));
            } else {
                Player online = Bukkit.getPlayerExact(entry.playerName());
                if (online != null) {
                    sm.setOwningPlayer(online);
                }
            }
            sm.displayName(colorizeItemText(title));
            sm.lore(loreLines.stream().map(BaseMenu::colorizeItemText).toList());
            sm.addItemFlags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_ENCHANTS);
            if (glint) {
                sm.setEnchantmentGlintOverride(true);
            }
            skull.setItemMeta(sm);
        }
        return skull;
    }

    private ItemStack buildViewerHead(String title, List<String> loreLines) {
        ItemStack skull = new ItemStack(Material.PLAYER_HEAD);
        ItemMeta meta = skull.getItemMeta();
        if (meta instanceof SkullMeta sm) {
            sm.setOwningPlayer(viewer);
            sm.displayName(colorizeItemText(title));
            sm.lore(loreLines.stream().map(BaseMenu::colorizeItemText).toList());
            sm.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
            skull.setItemMeta(sm);
        }
        return skull;
    }

    private static ItemStack buildIcon(Material mat, String name, List<String> loreLines, boolean glint) {
        ItemStack icon = new ItemStack(mat);
        ItemMeta meta = icon.getItemMeta();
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
            icon.setItemMeta(meta);
        }
        return icon;
    }
}
