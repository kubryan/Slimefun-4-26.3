package com.kubryan.sfutilitybridge.gui;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.filter.TrashFilterManager;
import io.github.thebusybiscuit.slimefun4.api.items.SlimefunItem;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.List;

public class TrashFilterMenu extends BaseMenu {

    private static final String MENU_PATH = "gui.trash-filter-menu";
    private static final int PAGE_SIZE = 36;
    private static final long CONFIRM_WINDOW_MS = 3000L;

    private final int page;
    private long confirmCleanUntil = 0L;
    private long confirmClearUntil = 0L;

    public TrashFilterMenu(SFUtilityBridge plugin, Player viewer) {
        this(plugin, viewer, 0);
    }

    public TrashFilterMenu(SFUtilityBridge plugin, Player viewer, int page) {
        super(plugin, viewer, MENU_PATH, "&8&lSFUtilityBridge &7| &6隨身雜物過濾器", 54);
        this.page = Math.max(0, page);
    }

    @Override
    protected void setupItems() {
        ConfigurationSection itemsSection = getItemsSection(MENU_PATH);
        TrashFilterManager filterManager = plugin.getTrashFilterManager();

        List<String> entries = filterManager.getEntries(viewer);
        int totalPages = Math.max(1, (int) Math.ceil((double) entries.size() / PAGE_SIZE));
        int safePage = Math.min(page, totalPages - 1);
        int startIndex = safePage * PAGE_SIZE;
        int endIndex = Math.min(startIndex + PAGE_SIZE, entries.size());

        if (entries.isEmpty()) {
            registerButton(
                    null,
                    "empty-filter",
                    13,
                    Material.HOPPER,
                    "&7&l目前尚未設定任何自動銷毀物品",
                    List.of(
                            "&e▸ 直接點擊你下方背包中的任意物品",
                            "&7  即可將該物品錄入自動銷毀清單",
                            "&8（若錄入黏液科技物品，系統會先跳出二次確認）"
                    )
            );
        } else {
            for (int i = startIndex; i < endIndex; i++) {
                String token = entries.get(i);
                int slot = i - startIndex;
                placeFilterEntryIcon(slot, token, filterManager);
            }
        }

        if (safePage > 0) {
            registerButton(
                    null,
                    "prev-page",
                    45,
                    Material.ARROW,
                    "&e&l上一頁",
                    List.of("&7目前第 &f" + (safePage + 1) + " &7/ &f" + totalPages + " &7頁")
            );
        }

        boolean enabled = filterManager.isFilterEnabledFor(viewer);
        registerButton(
                itemsSection,
                "toggle-filter",
                46,
                enabled ? Material.LIME_DYE : Material.GRAY_DYE,
                enabled ? "&a&l過濾狀態：已開啟" : "&c&l過濾狀態：已暫停",
                List.of(
                        "&7已錄入項目：&e" + entries.size() + " &7/ &e" + filterManager.getMaxEntriesPerPlayer() + " &7種",
                        enabled ? "&7撿起清單內物品時將&c自動銷毀" : "&7目前已暫停銷毀，所有物品正常拾取",
                        enabled ? "&e▸ 點擊暫停過濾器" : "&e▸ 點擊啟用過濾器"
                )
        );

        registerButton(
                itemsSection,
                "add-common-junk",
                47,
                Material.COBBLESTONE,
                "&e&l前期地形挖礦雜物預設包",
                List.of(
                        "&7包含圓石、深板岩、苔石、安山/閃長/花崗岩、",
                        "&7凝灰岩、方解石、泥土、礫石、泥巴、砂岩與地獄石",
                        "&8（僅過濾無附魔與無自訂標籤的純原版方塊）",
                        "",
                        "&a▸ 第 1 次點擊：&7一鍵套用預設包",
                        "&c▸ 再次點擊：&7一鍵移除預設包項目"
                )
        );

        long now = System.currentTimeMillis();
        boolean confirmClean = now <= confirmCleanUntil;
        boolean filterEnabled = filterManager.isFilterEnabledFor(viewer);
        if (confirmClean) {
            List<String> confirmCleanLore = new ArrayList<>();
            confirmCleanLore.add("&c將永久銷毀背包中所有符合過濾清單的物品！");
            if (!filterEnabled) {
                confirmCleanLore.add("&e⚠ 注意：你目前處於「暫停過濾」狀態，確認後仍會執行一次性清理");
            }
            confirmCleanLore.add("&e▸ 請於 3 秒內再次點擊確認清理");
            registerButton(
                    null,
                    "clean-inventory",
                    48,
                    Material.RED_CONCRETE,
                    "&c&l⚠ 再次點擊確認清理背包！",
                    confirmCleanLore
            );
        } else {
            registerButton(
                    itemsSection,
                    "clean-inventory",
                    48,
                    Material.BRUSH,
                    "&b&l立即清理背包雜物",
                    List.of(
                            "&7掃描目前背包並銷毀符合過濾清單的物品",
                            "&8（自動跳過附魔、自訂命名與特殊容器物品；需二次確認）",
                            "&e▸ 點擊一次進入清理確認"
                    )
            );
        }

        registerButton(
                itemsSection,
                "back-main",
                49,
                Material.ARROW,
                "&7&l返回主選單",
                List.of("&7回到 SFUtilityBridge 主選單")
        );

        boolean confirmClear = now <= confirmClearUntil;
        if (confirmClear) {
            registerButton(
                    null,
                    "clear-all",
                    51,
                    Material.RED_WOOL,
                    "&c&l⚠ 再次點擊確認清空清單！",
                    List.of(
                            "&7將清空全部 &f" + entries.size() + " &7項過濾規則",
                            "&e▸ 請於 3 秒內再次點擊確認清空"
                    )
            );
        } else {
            registerButton(
                    itemsSection,
                    "clear-all",
                    51,
                    Material.LAVA_BUCKET,
                    "&c&l清空所有過濾項目",
                    List.of("&7移除目前清單中所有已錄入的物品", "&8（需二次確認防誤觸）", "&e▸ 點擊一次進入清空確認")
            );
        }

        if (safePage + 1 < totalPages) {
            registerButton(
                    null,
                    "next-page",
                    53,
                    Material.ARROW,
                    "&e&l下一頁",
                    List.of("&7目前第 &f" + (safePage + 1) + " &7/ &f" + totalPages + " &7頁")
            );
        }

        fillBackground();
    }

    private void placeFilterEntryIcon(int slot, String token, TrashFilterManager filterManager) {
        ItemStack icon;
        Component title;
        List<Component> lore = new ArrayList<>();

        if (filterManager.isSlimefunToken(token)) {
            SlimefunItem sfItem = filterManager.resolveSlimefunItem(token);
            icon = (sfItem != null) ? sfItem.getItem().clone() : new ItemStack(Material.SLIME_BALL);
            icon.setAmount(1);
            Component sfName = (sfItem != null)
                    ? colorizeLegacySection(sfItem.getItemName())
                    : colorizeItemText("&d" + token);
            title = colorizeItemText("&d[黏液科技] ").append(sfName);
            lore.add(colorizeItemText("&7類型：&d黏液科技物品"));
        } else {
            Material mat = filterManager.resolveVanillaMaterial(token);
            icon = new ItemStack(mat != null ? mat : Material.BARRIER);
            title = colorizeItemText("&f[原版] ")
                    .append(Component.translatable(icon.translationKey()).color(NamedTextColor.WHITE));
            lore.add(colorizeItemText("&7類型：&a純原版物品 &8(自動保護附魔與特殊物品)"));
        }

        lore.add(Component.empty());
        lore.add(colorizeItemText("&c▸ 點擊：&7從銷毀清單移除"));

        ItemMeta meta = icon.getItemMeta();
        if (meta != null) {
            meta.displayName(title);
            meta.lore(lore);
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
            icon.setItemMeta(meta);
        }

        getInventory().setItem(slot, icon);
        slotActions.put(slot, "remove-entry:" + token);
    }

    @Override
    public void handleClick(InventoryClickEvent event) {
        String action = slotActions.get(event.getSlot());
        if (action == null) {
            return;
        }

        Player player = (Player) event.getWhoClicked();
        TrashFilterManager filterManager = plugin.getTrashFilterManager();

        if (action.startsWith("remove-entry:")) {
            String token = action.substring("remove-entry:".length());
            if (filterManager.removeEntry(player, token)) {
                playClickSound(player);
                sendConfigMessage(
                        plugin,
                        player,
                        "messages.trash-filter-removed",
                        "&e已從自動銷毀清單移除該物品。"
                );
            }
            new TrashFilterMenu(plugin, player, page).open();
            return;
        }

        switch (action) {
            case "prev-page" -> {
                playClickSound(player);
                new TrashFilterMenu(plugin, player, Math.max(0, page - 1)).open();
            }
            case "next-page" -> {
                playClickSound(player);
                new TrashFilterMenu(plugin, player, page + 1).open();
            }
            case "toggle-filter" -> {
                boolean nowEnabled = filterManager.toggleFilter(player);
                playToggleSound(player, nowEnabled);
                sendConfigMessage(
                        plugin,
                        player,
                        nowEnabled ? "messages.trash-filter-enabled" : "messages.trash-filter-disabled",
                        nowEnabled ? "&a已開啟隨身雜物自動銷毀。" : "&e已暫停隨身雜物自動銷毀。"
                );
                new TrashFilterMenu(plugin, player, page).open();
            }
            case "add-common-junk" -> {
                if (event.isRightClick()) {
                    int removed = filterManager.removeCommonMiningJunk(player);
                    if (removed > 0) {
                        playClickSound(player);
                        sendConfigMessage(
                                plugin,
                                player,
                                "messages.trash-filter-common-removed",
                                "&e已從清單中移除 &f%count% &e種地形挖礦預設雜物。",
                                text -> text.replace("%count%", String.valueOf(removed))
                        );
                    } else {
                        playErrorSound(player);
                        sendConfigMessage(
                                plugin,
                                player,
                                "messages.trash-filter-common-remove-none",
                                "&e清單中目前沒有可移除的預設包項目。"
                        );
                    }
                    new TrashFilterMenu(plugin, player, page).open();
                    return;
                }

                // 單擊智慧切換：未套用滿則套用；若皆已在清單中則自動移除（基岩版觸控友好）
                int added = filterManager.addCommonMiningJunk(player);
                if (added > 0) {
                    playSuccessSound(player);
                    sendConfigMessage(
                            plugin,
                            player,
                            "messages.trash-filter-common-added",
                            "&a已套用前期地形挖礦雜物預設包（新增 &f%count% &a種方塊）。",
                            text -> text.replace("%count%", String.valueOf(added))
                    );
                } else {
                    int removed = filterManager.removeCommonMiningJunk(player);
                    if (removed > 0) {
                        playClickSound(player);
                        sendConfigMessage(
                                plugin,
                                player,
                                "messages.trash-filter-common-removed",
                                "&e已從清單中移除 &f%count% &e種地形挖礦預設雜物。",
                                text -> text.replace("%count%", String.valueOf(removed))
                        );
                    } else {
                        playErrorSound(player);
                        sendConfigMessage(
                                plugin,
                                player,
                                "messages.trash-filter-common-none",
                                "&e你的過濾清單已達上限。"
                        );
                    }
                }
                new TrashFilterMenu(plugin, player, page).open();
            }
            case "clean-inventory" -> {
                confirmClearUntil = 0L;
                if (filterManager.getEntries(player).isEmpty()) {
                    confirmCleanUntil = 0L;
                    playErrorSound(player);
                    sendConfigMessage(
                            plugin,
                            player,
                            "messages.trash-filter-clean-empty-list",
                            "&e你的過濾清單目前是空的，請先點擊背包物品加入過濾清單。"
                    );
                    return;
                }
                long now = System.currentTimeMillis();
                if (now > confirmCleanUntil) {
                    confirmCleanUntil = now + CONFIRM_WINDOW_MS;
                    playClickSound(player);
                    inventory.clear();
                    slotActions.clear();
                    setupItems();
                    return;
                }
                confirmCleanUntil = 0L;
                TrashFilterManager.CleanResult result = filterManager.cleanInventory(player);
                if (result.itemCount() > 0) {
                    playSuccessSound(player);
                    sendConfigMessage(
                            plugin,
                            player,
                            "messages.trash-filter-cleaned",
                            "&a已清理背包中的雜物（共清理 &f%stacks% &a格、&f%items% &a個物品）。",
                            text -> text
                                    .replace("%stacks%", String.valueOf(result.stackCount()))
                                    .replace("%items%", String.valueOf(result.itemCount()))
                    );
                } else {
                    playErrorSound(player);
                    sendConfigMessage(
                            plugin,
                            player,
                            "messages.trash-filter-clean-none",
                            "&e背包中沒有符合過濾清單的雜物。"
                    );
                }
                inventory.clear();
                slotActions.clear();
                setupItems();
            }
            case "clear-all" -> {
                confirmCleanUntil = 0L;
                if (filterManager.getEntries(player).isEmpty()) {
                    confirmClearUntil = 0L;
                    playErrorSound(player);
                    player.sendMessage(colorizeItemText("&e你的過濾清單目前已經是空的。"));
                    return;
                }
                long now = System.currentTimeMillis();
                if (now > confirmClearUntil) {
                    confirmClearUntil = now + CONFIRM_WINDOW_MS;
                    playClickSound(player);
                    inventory.clear();
                    slotActions.clear();
                    setupItems();
                    return;
                }
                confirmClearUntil = 0L;
                filterManager.clearEntries(player);
                playClickSound(player);
                sendConfigMessage(
                        plugin,
                        player,
                        "messages.trash-filter-cleared",
                        "&e已清空所有自動銷毀清單項目。"
                );
                new TrashFilterMenu(plugin, player, 0).open();
            }
            case "back-main" -> {
                playClickSound(player);
                new MainMenu(plugin, player).open();
            }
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

        Player player = (Player) event.getWhoClicked();
        TrashFilterManager filterManager = plugin.getTrashFilterManager();
        String token = filterManager.toFilterToken(clicked);
        if (token == null) {
            return;
        }

        if (filterManager.containsEntry(player, token)) {
            playErrorSound(player);
            sendConfigMessage(
                    plugin,
                    player,
                    "messages.trash-filter-duplicate",
                    "&e此物品已經在你的自動銷毀清單中。"
            );
            return;
        }

        if (filterManager.getEntries(player).size() >= filterManager.getMaxEntriesPerPlayer()) {
            playErrorSound(player);
            sendConfigMessage(
                    plugin,
                    player,
                    "messages.trash-filter-limit",
                    "&c你的過濾清單已達上限（最多 %max% 項）。",
                    text -> text.replace("%max%", String.valueOf(filterManager.getMaxEntriesPerPlayer()))
            );
            return;
        }

        if (filterManager.isSlimefunToken(token)) {
            playClickSound(player);
            new ConfirmTrashItemMenu(plugin, player, token, clicked, page).open();
            return;
        }

        TrashFilterManager.AddResult result = filterManager.addEntry(player, token);
        if (result == TrashFilterManager.AddResult.ADDED) {
            playSuccessSound(player);
            sendConfigMessage(
                    plugin,
                    player,
                    "messages.trash-filter-added-vanilla",
                    "&a已將該原版物品類型加入自動銷毀清單（僅銷毀無附魔、無特殊標籤的純原版物品）。"
            );
            new TrashFilterMenu(plugin, player, page).open();
        } else {
            playErrorSound(player);
        }
    }
}