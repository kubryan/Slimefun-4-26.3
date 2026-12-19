package com.kubryan.sfutilitybridge.gui;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.input.InputValidator;
import com.kubryan.sfutilitybridge.service.HomeService;
import com.kubryan.sfutilitybridge.service.ServiceResult;
import com.kubryan.sfutilitybridge.teleport.HomeTeleportAnimationManager;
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

    public enum ClickMode {
        TELEPORT,
        RENAME,
        ICON,
        RELOCATE,
        DELETE;

        public ClickMode next() {
            return switch (this) {
                case TELEPORT -> RENAME;
                case RENAME -> ICON;
                case ICON -> RELOCATE;
                case RELOCATE -> DELETE;
                case DELETE -> TELEPORT;
            };
        }
    }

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
    private final ClickMode clickMode;
    private final String searchQuery;
    private final SortMode sortMode;

    public HomeMenu(SFUtilityBridge plugin, Player viewer) {
        this(plugin, viewer, 0, ClickMode.TELEPORT, "", SortMode.NAME);
    }

    public HomeMenu(SFUtilityBridge plugin, Player viewer, int page) {
        this(plugin, viewer, page, ClickMode.TELEPORT, "", SortMode.NAME);
    }

    public HomeMenu(SFUtilityBridge plugin, Player viewer, int page, boolean deleteMode) {
        this(plugin, viewer, page, deleteMode ? ClickMode.DELETE : ClickMode.TELEPORT, "", SortMode.NAME);
    }

    public HomeMenu(
            SFUtilityBridge plugin,
            Player viewer,
            int page,
            boolean deleteMode,
            String searchQuery,
            SortMode sortMode
    ) {
        this(plugin, viewer, page, deleteMode ? ClickMode.DELETE : ClickMode.TELEPORT, searchQuery, sortMode);
    }

    public HomeMenu(
            SFUtilityBridge plugin,
            Player viewer,
            int page,
            ClickMode clickMode,
            String searchQuery,
            SortMode sortMode
    ) {
        super(plugin, viewer, MENU_PATH, "&8&lSFUtilityBridge &7| &a家園系統", 54);
        this.page = Math.max(0, page);
        this.clickMode = (clickMode == null) ? ClickMode.TELEPORT : clickMode;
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
        ConfigurationSection itemsSection = getItemsSection(MENU_PATH);
        HomeService homeService = plugin.getServiceManager().getHomeService();
        boolean hasFilter = !searchQuery.isEmpty();

        List<HomeService.HomeEntry> allHomes = new ArrayList<>(homeService.getHomeEntries(viewer));

        if (sortMode == SortMode.WORLD) {
            allHomes.sort(Comparator
                    .comparing((HomeService.HomeEntry e) -> formatWorldDisplay(plugin, e.worldName(), e.validWorld()), String.CASE_INSENSITIVE_ORDER)
                    .thenComparing(HomeService.HomeEntry::name, String.CASE_INSENSITIVE_ORDER));
        } else {
            allHomes.sort(Comparator.comparing(HomeService.HomeEntry::name, String.CASE_INSENSITIVE_ORDER));
        }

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

                switch (clickMode) {
                    case DELETE -> {
                        lore.add("&c▸ 點擊：&7進入刪除確認");
                        lore.add("&8（如需傳送或改名請點擊下方切換模式）");
                        placeBedrockSafeHomeItem(
                                slot,
                                "home-item:" + entry.name(),
                                Material.TNT,
                                "&c&l[刪除] &f" + displayHomeName,
                                lore
                        );
                    }
                    case RENAME -> {
                        lore.add("&e▸ 點擊：&7重新命名此家園（保留原座標）");
                        lore.add("&8（支援中英文名稱，輸入後立即生效）");
                        placeBedrockSafeHomeItem(
                                slot,
                                "home-item:" + entry.name(),
                                Material.NAME_TAG,
                                "&e&l[改名] &f" + displayHomeName,
                                lore
                        );
                    }
                    case ICON -> {
                        lore.add("&b▸ 點擊：&7更換此家園的圖示（精選面板／主手物品）");
                        lore.add("&8（保留名稱與座標）");
                        Material iconMat = (entry.icon() != null) ? entry.icon() : (entry.validWorld() ? Material.RED_BED : Material.GRAY_BED);
                        placeBedrockSafeHomeItem(
                                slot,
                                "home-item:" + entry.name(),
                                iconMat,
                                "&b&l[圖示] &f" + displayHomeName,
                                lore
                        );
                    }
                    case RELOCATE -> {
                        lore.add("&6▸ 點擊：&7重新記錄為目前腳下位置（含確認視窗）");
                        lore.add("&8（保留名稱與自訂圖示，免刪重設）");
                        Material iconMat = (entry.icon() != null) ? entry.icon() : Material.COMPASS;
                        placeBedrockSafeHomeItem(
                                slot,
                                "home-item:" + entry.name(),
                                iconMat,
                                "&6&l[重設位置] &f" + displayHomeName,
                                lore
                        );
                    }
                    case TELEPORT -> {
                        lore.add("&a▸ 點擊：&7傳送至此家園");
                        lore.add("&8（如需改名、換圖示、更新位置或刪除，請切換下方模式）");
                        Material iconMat = (entry.icon() != null) ? entry.icon() : (entry.validWorld() ? Material.RED_BED : Material.GRAY_BED);
                        placeBedrockSafeHomeItem(
                                slot,
                                "home-item:" + entry.name(),
                                iconMat,
                                "&a&l" + displayHomeName,
                                lore
                        );
                    }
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

        // 五段單擊模式切換：傳送 → 改名 → 換圖示 → 更新位置 → 刪除
        Material modeMat = switch (clickMode) {
            case TELEPORT -> Material.LIME_DYE;
            case RENAME -> Material.YELLOW_DYE;
            case ICON -> Material.CYAN_DYE;
            case RELOCATE -> Material.ORANGE_DYE;
            case DELETE -> Material.RED_DYE;
        };
        String modeTitle = switch (clickMode) {
            case TELEPORT -> "&a&l目前模式：傳送模式";
            case RENAME -> "&e&l目前模式：重新命名模式";
            case ICON -> "&b&l目前模式：更換圖示模式";
            case RELOCATE -> "&6&l目前模式：更新位置模式";
            case DELETE -> "&c&l目前模式：刪除模式";
        };
        List<String> modeLore = switch (clickMode) {
            case TELEPORT -> List.of("&7目前點擊家園將會&a直接傳送", "&e▸ 點擊切換為「重新命名模式」");
            case RENAME -> List.of("&7目前點擊家園將會&e輸入新名稱（保留原座標）", "&e▸ 點擊切換為「更換圖示模式」");
            case ICON -> List.of("&7目前點擊家園將會&b開啟圖示選擇面板", "&e▸ 點擊切換為「更新位置模式」");
            case RELOCATE -> List.of("&7目前點擊家園將會&6更新為目前腳下位置", "&e▸ 點擊切換為「刪除模式」");
            case DELETE -> List.of("&7目前點擊家園將會&c進入刪除確認", "&e▸ 點擊切換回「傳送模式」");
        };
        registerButton(itemsSection, "toggle-mode", 46, modeMat, modeTitle, modeLore);

        registerButton(
                itemsSection,
                "set-home",
                47,
                Material.LIME_BED,
                "&2&l設定新家園",
                List.of("&7將目前腳下位置設為家園點", "&e▸ 點擊後輸入家園名稱（支援中文）")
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
                    40,
                    Material.MILK_BUCKET,
                    "&c&l清除搜尋篩選",
                    List.of("&7目前關鍵字：&f" + searchQuery, "&e▸ 點擊恢復顯示全部家園")
            );
        }

        HomeTeleportAnimationManager animManager = plugin.getHomeTeleportAnimationManager();
        if (animManager == null || !animManager.isFeatureEnabled()) {
            registerButton(
                    itemsSection,
                    "toggle-animation",
                    52,
                    Material.GRAY_DYE,
                    "&7&l歸航鏡頭動畫：&c全服已停用",
                    List.of(
                            "&7管理員目前已關閉無縫傳送鏡頭動畫",
                            "&8點擊家園將使用預設直接傳送"
                    )
            );
        } else {
            boolean animEnabled = animManager.isAnimationEnabledFor(viewer);
            registerButton(
                    itemsSection,
                    "toggle-animation",
                    52,
                    animEnabled ? Material.ENDER_EYE : Material.ENDER_PEARL,
                    animEnabled ? "&b&l歸航鏡頭動畫：&a已開啟" : "&b&l歸航鏡頭動畫：&7已關閉",
                    animEnabled
                            ? List.of(
                            "&7啟動 3 秒歸航協議與科技錨點特效",
                            "&7高空升空 ➔ 淡出切換 ➔ 俯衝降落",
                            "&e▸ 點擊切換為「關閉（直接傳送）」"
                    )
                            : List.of(
                            "&7目前已關閉無縫鏡頭動畫，改用直接傳送",
                            "&e▸ 點擊切換為「開啟（無縫鏡頭動畫）」"
                    )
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
            if (clickMode == ClickMode.RENAME) {
                playClickSound(player);
                handleRenameHome(player, homeService, homeName);
                return;
            }
            if (clickMode == ClickMode.ICON) {
                playClickSound(player);
                new HomeIconPickerMenu(plugin, player, homeName, page, clickMode, searchQuery, sortMode).open();
                return;
            }
            if (clickMode == ClickMode.RELOCATE) {
                playClickSound(player);
                HomeService.HomeEntry targetEntry = homeService.getHomeEntries(player).stream()
                        .filter(e -> e.name().equalsIgnoreCase(homeName))
                        .findFirst()
                        .orElse(new HomeService.HomeEntry(homeName, "unknown", 0, 0, 0, false));
                new HomeRelocateConfirmMenu(plugin, player, targetEntry, page, clickMode, searchQuery, sortMode).open();
                return;
            }
            boolean shouldDelete = (clickMode == ClickMode.DELETE) || event.isRightClick();
            if (shouldDelete) {
                playClickSound(player);
                new ConfirmDeleteMenu(
                        plugin,
                        player,
                        ConfirmDeleteMenu.TargetType.HOME,
                        homeName,
                        page,
                        clickMode == ClickMode.DELETE
                ).open();
            } else {
                executeServiceAction(player, "home-teleport", () -> homeService.teleportHome(player, homeName), true);
            }
            return;
        }

        switch (action) {
            case "prev-page" -> {
                playClickSound(player);
                new HomeMenu(plugin, player, Math.max(0, page - 1), clickMode, searchQuery, sortMode).open();
            }
            case "next-page" -> {
                playClickSound(player);
                new HomeMenu(plugin, player, page + 1, clickMode, searchQuery, sortMode).open();
            }
            case "toggle-mode" -> {
                ClickMode nextMode = clickMode.next();
                playToggleSound(player, nextMode == ClickMode.TELEPORT);
                new HomeMenu(plugin, player, page, nextMode, searchQuery, sortMode).open();
            }
            case "set-home" -> {
                playClickSound(player);
                handleSetHome(player, homeService);
            }
            case "search" -> {
                if (!searchQuery.isEmpty() && event.isRightClick()) {
                    playClickSound(player);
                    new HomeMenu(plugin, player, 0, clickMode, "", sortMode).open();
                    return;
                }
                playClickSound(player);
                handleSearch(player);
            }
            case "clear-search" -> {
                playClickSound(player);
                new HomeMenu(plugin, player, 0, clickMode, "", sortMode).open();
            }
            case "sort-mode" -> {
                playClickSound(player);
                new HomeMenu(plugin, player, 0, clickMode, searchQuery, sortMode.next()).open();
            }
            case "refresh-homes" -> {
                playClickSound(player);
                new HomeMenu(plugin, player, page, clickMode, searchQuery, sortMode).open();
            }
            case "toggle-animation" -> {
                HomeTeleportAnimationManager animManager = plugin.getHomeTeleportAnimationManager();
                if (animManager == null || !animManager.isFeatureEnabled()) {
                    playErrorSound(player);
                    sendConfigMessage(plugin, player, "messages.feature-not-enabled", "&e此功能尚未啟用。");
                    return;
                }
                boolean nextEnabled = animManager.toggleAnimationFor(player);
                playToggleSound(player, nextEnabled);
                sendConfigMessage(
                        plugin,
                        player,
                        nextEnabled ? "messages.home-teleport-anim-enabled" : "messages.home-teleport-anim-disabled",
                        nextEnabled
                                ? "&a已開啟家園無縫傳送鏡頭動畫（歸航協議）。"
                                : "&e已關閉家園無縫傳送鏡頭動畫，改回直接傳送。"
                );
                new HomeMenu(plugin, player, page, clickMode, searchQuery, sortMode).open();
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
                        new HomeMenu(plugin, player, 0, clickMode, "", sortMode).open();
                        return;
                    }
                    new HomeMenu(plugin, player, 0, clickMode, trimmed, sortMode).open();
                },
                () -> new HomeMenu(plugin, player, page, clickMode, searchQuery, sortMode).open()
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
                        new HomeMenu(plugin, player, page, clickMode, searchQuery, sortMode).open();
                        return;
                    }
                    var future = homeService.setHome(player, input);
                    executeServiceAction(player, future, false);
                    future.whenComplete((res, err) ->
                            plugin.getServer().getScheduler().runTask(plugin, () -> {
                                if (player.isOnline()) {
                                    new HomeMenu(plugin, player, page, clickMode, searchQuery, sortMode).open();
                                }
                            })
                    );
                },
                () -> new HomeMenu(plugin, player, page, clickMode, searchQuery, sortMode).open()
        );
    }

    private void handleRenameHome(Player player, HomeService homeService, String oldHomeName) {
        if (!homeService.isEnabled()) {
            playErrorSound(player);
            sendResult(plugin, player, ServiceResult.notEnabled());
            return;
        }

        plugin.getChatInputManager().requestInput(
                player,
                "messages.home-input-rename",
                "&e請輸入家園 &f" + oldHomeName + " &e的新名稱（輸入 &fcancel &e或 &f取消 &e以中止）：",
                input -> {
                    if (!InputValidator.isValidHomeName(input)) {
                        playErrorSound(player);
                        sendConfigMessage(
                                plugin,
                                player,
                                "messages.home-input-invalid",
                                "&c家園名稱格式無效（限 1~16 字元，僅支援中英文、數字、底線與連字號）。"
                        );
                        new HomeMenu(plugin, player, page, clickMode, searchQuery, sortMode).open();
                        return;
                    }
                    var future = homeService.renameHome(player, oldHomeName, input);
                    executeServiceAction(player, future, false);
                    future.whenComplete((res, err) ->
                            plugin.getServer().getScheduler().runTask(plugin, () -> {
                                if (player.isOnline()) {
                                    new HomeMenu(plugin, player, page, clickMode, searchQuery, sortMode).open();
                                }
                            })
                    );
                },
                () -> new HomeMenu(plugin, player, page, clickMode, searchQuery, sortMode).open()
        );
    }
}