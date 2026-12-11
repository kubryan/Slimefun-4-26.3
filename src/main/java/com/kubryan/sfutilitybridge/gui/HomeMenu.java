package com.kubryan.sfutilitybridge.gui;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.input.InputValidator;
import com.kubryan.sfutilitybridge.service.HomeService;
import com.kubryan.sfutilitybridge.service.ServiceResult;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

public class HomeMenu extends BaseMenu {

    public enum SortMode {
        NAME("依名稱 (A→Z)"),
        WORLD("依世界分組");

        private final String label;

        SortMode(String label) {
            this.label = label;
        }

        public String getLabel() {
            return label;
        }

        public SortMode next() {
            return this == NAME ? WORLD : NAME;
        }
    }

    private static final String MENU_PATH = "gui.home-menu";
    private static final int PAGE_SIZE = 36;
    private static final LegacyComponentSerializer LEGACY_SERIALIZER = LegacyComponentSerializer.legacySection();

    private final int page;
    private final boolean deleteMode;
    private final String searchQuery;
    private final SortMode sortMode;

    public HomeMenu(SFUtilityBridge plugin, Player viewer) {
        this(plugin, viewer, 0, false, "", SortMode.NAME);
    }

    public HomeMenu(SFUtilityBridge plugin, Player viewer, int page) {
        this(plugin, viewer, page, false, "", SortMode.NAME);
    }

    public HomeMenu(SFUtilityBridge plugin, Player viewer, int page, boolean deleteMode) {
        this(plugin, viewer, page, deleteMode, "", SortMode.NAME);
    }

    public HomeMenu(
            SFUtilityBridge plugin,
            Player viewer,
            int page,
            boolean deleteMode,
            String searchQuery,
            SortMode sortMode
    ) {
        super(plugin, viewer, MENU_PATH, "&8&lSFUtilityBridge &7| &a家園系統", 54);
        this.page = Math.max(0, page);
        this.deleteMode = deleteMode;
        this.searchQuery = (searchQuery == null) ? "" : searchQuery.trim();
        this.sortMode = (sortMode == null) ? SortMode.NAME : sortMode;
    }

    @Override
    public void open() {
        if (plugin.getBedrockFormManager() != null && plugin.getBedrockFormManager().openHomeForm(viewer)) {
            return;
        }
        super.open();
    }

    @Override
    protected void setupItems() {
        ConfigurationSection itemsSection = plugin.getConfig().getConfigurationSection(MENU_PATH + ".items");
        HomeService homeService = plugin.getServiceManager().getHomeService();
        boolean hasFilter = !searchQuery.isEmpty();

        List<HomeService.HomeEntry> allHomes = new ArrayList<>(homeService.getHomeEntries(viewer));

        // 排序
        if (sortMode == SortMode.WORLD) {
            allHomes.sort(Comparator
                    .comparing((HomeService.HomeEntry e) -> formatWorldDisplay(plugin, e.worldName(), e.validWorld()), String.CASE_INSENSITIVE_ORDER)
                    .thenComparing(HomeService.HomeEntry::name, String.CASE_INSENSITIVE_ORDER));
        } else {
            allHomes.sort(Comparator.comparing(HomeService.HomeEntry::name, String.CASE_INSENSITIVE_ORDER));
        }

        // 關鍵字過濾（同時支援家園名稱、世界別名與原始世界名稱）
        List<HomeService.HomeEntry> homes;
        if (hasFilter) {
            String lowerQuery = searchQuery.toLowerCase(Locale.ROOT);
            homes = allHomes.stream()
                    .filter(entry -> entry.name().toLowerCase(Locale.ROOT).contains(lowerQuery)
                            || entry.worldName().toLowerCase(Locale.ROOT).contains(lowerQuery)
                            || formatWorldDisplay(plugin, entry.worldName(), entry.validWorld())
                            .toLowerCase(Locale.ROOT).contains(lowerQuery))
                    .toList();
        } else {
            homes = allHomes;
        }

        int totalPages = Math.max(1, (int) Math.ceil((double) homes.size() / PAGE_SIZE));
        int safePage = Math.min(page, totalPages - 1);
        int startIndex = safePage * PAGE_SIZE;
        int endIndex = Math.min(startIndex + PAGE_SIZE, homes.size());

        if (homes.isEmpty()) {
            if (hasFilter) {
                registerButton(
                        null,
                        "empty-search",
                        13,
                        Material.SPYGLASS,
                        "&e&l找不到符合「&f" + searchQuery + "&e&l」的家園",
                        List.of(
                                "&7目前共有 &f" + allHomes.size() + " &7個家園",
                                "&e▸ 點擊下方「搜尋家園」可重新輸入或清除篩選"
                        )
                );
            } else {
                registerButton(
                        null,
                        "empty-homes",
                        13,
                        Material.BARRIER,
                        "&7&l你目前尚未設定任何家園",
                        List.of("&8點擊下方「設定新家園」即可建立家園傳送點")
                );
            }
        } else {
            for (int i = startIndex; i < endIndex; i++) {
                HomeService.HomeEntry entry = homes.get(i);
                int slot = i - startIndex;
                String displayHomeName = (entry.name() == null || entry.name().isBlank()) ? "未命名家園" : entry.name();
                String worldDisplay = formatWorldDisplay(plugin, entry.worldName(), entry.validWorld());

                List<String> lore = new ArrayList<>();
                lore.add("&7家園名稱：&f" + displayHomeName);
                lore.add("&7所在世界：&f" + worldDisplay);
                lore.add("&7座標位置：&e" + entry.formatCoords());
                lore.add("");

                if (deleteMode) {
                    lore.add("&c▸ 點擊：&7立即刪除此家園");
                    lore.add("&8（如需傳送請點擊下方切換回傳送模式）");
                    placeBedrockSafeHomeItem(
                            slot,
                            "home-item:" + entry.name(),
                            Material.TNT,
                            "&c&l[刪除] &f" + displayHomeName,
                            lore
                    );
                } else {
                    lore.add("&a▸ 點擊：&7傳送至此家園");
                    lore.add("&8（如需刪除請點擊下方切換為「刪除模式」）");
                    placeBedrockSafeHomeItem(
                            slot,
                            "home-item:" + entry.name(),
                            entry.validWorld() ? Material.RED_BED : Material.GRAY_BED,
                            "&a&l" + displayHomeName,
                            lore
                    );
                }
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

        // 所有玩家（含手機／平板基岩版）皆可使用單擊模式切換，不再依賴右鍵
        registerButton(
                itemsSection,
                "toggle-mode",
                46,
                deleteMode ? Material.RED_DYE : Material.LIME_DYE,
                deleteMode ? "&c&l目前模式：刪除模式" : "&a&l目前模式：傳送模式",
                deleteMode
                        ? List.of("&7目前點擊家園將會&c直接進入刪除確認", "&e▸ 點擊切換回「傳送模式」")
                        : List.of("&7目前點擊家園將會&a直接傳送", "&e▸ 點擊切換為「刪除模式」")
        );

        registerButton(
                itemsSection,
                "set-home",
                47,
                Material.LIME_BED,
                "&2&l設定新家園",
                List.of("&7將目前腳下位置設為家園點", "&e▸ 點擊後輸入家園名稱")
        );

        registerButton(
                itemsSection,
                "search",
                48,
                hasFilter ? Material.COMPASS : Material.NAME_TAG,
                hasFilter ? "&b&l搜尋家園 &7[&f" + searchQuery + "&7]" : "&b&l搜尋家園",
                hasFilter
                        ? List.of(
                        "&7目前篩選：&f" + searchQuery + " &8(" + homes.size() + "/" + allHomes.size() + ")",
                        "&e▸ 點擊：&7輸入新的搜尋關鍵字"
                )
                        : List.of(
                        "&7支援搜尋家園名稱或世界名稱",
                        "&e▸ 點擊輸入搜尋關鍵字"
                )
        );

        registerButton(
                itemsSection,
                "back-main",
                49,
                Material.ARROW,
                "&7&l返回主選單",
                List.of("&7回到 SFUtilityBridge 主選單")
        );

        registerButton(
                itemsSection,
                "sort-mode",
                50,
                Material.HOPPER,
                "&6&l排序方式：&f" + sortMode.getLabel(),
                List.of(
                        "&7目前排序：&e" + sortMode.getLabel(),
                        "&e▸ 點擊切換為「" + sortMode.next().getLabel() + "」"
                )
        );

        registerButton(
                itemsSection,
                "refresh-homes",
                51,
                Material.SUNFLOWER,
                "&e&l重新整理清單",
                List.of("&7重新載入你的家園清單")
        );

        if (hasFilter) {
            registerButton(
                    null,
                    "clear-search",
                    52,
                    Material.MILK_BUCKET,
                    "&c&l清除搜尋篩選",
                    List.of("&7目前關鍵字：&f" + searchQuery, "&e▸ 點擊恢復顯示全部家園")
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

    /**
     * 專為 Geyser / 基岩版優化的物品建構器：
     * 使用單層攤平的 LegacySection Component，防止 Geyser 轉譯巢狀 Component 時退回顯示原版「紅色床」。
     */
    private void placeBedrockSafeHomeItem(
            int slot,
            String actionKey,
            Material material,
            String rawName,
            List<String> rawLore
    ) {
        ItemStack icon = new ItemStack(material);
        ItemMeta meta = icon.getItemMeta();
        if (meta != null) {
            String sectionName = ChatColor.translateAlternateColorCodes('&', rawName);
            meta.displayName(LEGACY_SERIALIZER.deserialize(sectionName).decoration(TextDecoration.ITALIC, false));

            List<Component> loreComponents = new ArrayList<>(rawLore.size());
            for (String line : rawLore) {
                String sectionLine = ChatColor.translateAlternateColorCodes('&', line);
                loreComponents.add(LEGACY_SERIALIZER.deserialize(sectionLine).decoration(TextDecoration.ITALIC, false));
            }
            meta.lore(loreComponents);
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
            icon.setItemMeta(meta);
        }
        getInventory().setItem(slot, icon);
        slotActions.put(slot, actionKey);
    }

    @Override
    public void handleClick(InventoryClickEvent event) {
        String action = slotActions.get(event.getSlot());
        if (action == null) {
            return;
        }

        Player player = (Player) event.getWhoClicked();
        HomeService homeService = plugin.getServiceManager().getHomeService();

        if (action.startsWith("home-item:")) {
            String homeName = action.substring("home-item:".length());
            boolean shouldDelete = deleteMode || event.isRightClick();
            if (shouldDelete) {
                playClickSound(player);
                new ConfirmDeleteMenu(
                        plugin,
                        player,
                        ConfirmDeleteMenu.TargetType.HOME,
                        homeName,
                        page,
                        deleteMode
                ).open();
            } else {
                executeServiceAction(player, "home-teleport", () -> homeService.teleportHome(player, homeName), true);
            }
            return;
        }

        switch (action) {
            case "prev-page" -> {
                playClickSound(player);
                new HomeMenu(plugin, player, Math.max(0, page - 1), deleteMode, searchQuery, sortMode).open();
            }
            case "next-page" -> {
                playClickSound(player);
                new HomeMenu(plugin, player, page + 1, deleteMode, searchQuery, sortMode).open();
            }
            case "toggle-mode" -> {
                boolean nextMode = !deleteMode;
                playToggleSound(player, !nextMode);
                new HomeMenu(plugin, player, page, nextMode, searchQuery, sortMode).open();
            }
            case "set-home" -> {
                playClickSound(player);
                handleSetHome(player, homeService);
            }
            case "search" -> {
                if (!searchQuery.isEmpty() && event.isRightClick()) {
                    playClickSound(player);
                    new HomeMenu(plugin, player, 0, deleteMode, "", sortMode).open();
                    return;
                }
                playClickSound(player);
                handleSearch(player);
            }
            case "clear-search" -> {
                playClickSound(player);
                new HomeMenu(plugin, player, 0, deleteMode, "", sortMode).open();
            }
            case "sort-mode" -> {
                playClickSound(player);
                new HomeMenu(plugin, player, 0, deleteMode, searchQuery, sortMode.next()).open();
            }
            case "refresh-homes" -> {
                playClickSound(player);
                new HomeMenu(plugin, player, page, deleteMode, searchQuery, sortMode).open();
            }
            case "back-main" -> {
                playClickSound(player);
                new MainMenu(plugin, player).open();
            }
            default -> {
            }
        }
    }

    private void handleSearch(Player player) {
        plugin.getChatInputManager().requestInput(
                player,
                "messages.home-input-search",
                "&e請輸入要搜尋的家園或世界關鍵字（輸入 &f- &e清除篩選，輸入 &fcancel &e取消）：",
                input -> {
                    String trimmed = input.trim();
                    if (trimmed.equals("-") || trimmed.equalsIgnoreCase("clear") || trimmed.equals("清除")) {
                        new HomeMenu(plugin, player, 0, deleteMode, "", sortMode).open();
                        return;
                    }
                    new HomeMenu(plugin, player, 0, deleteMode, trimmed, sortMode).open();
                },
                () -> new HomeMenu(plugin, player, page, deleteMode, searchQuery, sortMode).open()
        );
    }

    private void handleSetHome(Player player, HomeService homeService) {
        if (!homeService.isEnabled()) {
            playErrorSound(player);
            sendResult(plugin, player, ServiceResult.notEnabled());
            return;
        }

        plugin.getChatInputManager().requestInput(
                player,
                "messages.home-input-set",
                "&e請輸入要設定的家園名稱（輸入 &fcancel &e或 &f取消 &e以中止）：",
                input -> {
                    if (!InputValidator.isValidHomeName(input)) {
                        playErrorSound(player);
                        sendConfigMessage(
                                plugin,
                                player,
                                "messages.home-input-invalid",
                                "&c家園名稱格式無效（限 1~16 字元，僅支援中英文、數字、底線與連字號）。"
                        );
                        new HomeMenu(plugin, player, page, deleteMode, searchQuery, sortMode).open();
                        return;
                    }
                    var future = homeService.setHome(player, input);
                    executeServiceAction(player, future, false);
                    future.whenComplete((res, err) ->
                            plugin.getServer().getScheduler().runTask(plugin, () -> {
                                if (player.isOnline()) {
                                    new HomeMenu(plugin, player, page, deleteMode, searchQuery, sortMode).open();
                                }
                            })
                    );
                },
                () -> new HomeMenu(plugin, player, page, deleteMode, searchQuery, sortMode).open()
        );
    }
}