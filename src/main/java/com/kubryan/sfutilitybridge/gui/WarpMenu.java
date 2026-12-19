package com.kubryan.sfutilitybridge.gui;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.input.InputValidator;
import com.kubryan.sfutilitybridge.service.ServiceResult;
import com.kubryan.sfutilitybridge.service.WarpService;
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
import java.util.UUID;

public class WarpMenu extends BaseMenu {

    public enum ClickMode {
        TELEPORT,
        ICON,
        RELOCATE,
        RENAME,
        DELETE;

        public ClickMode next() {
            return switch (this) {
                case TELEPORT -> ICON;
                case ICON -> RELOCATE;
                case RELOCATE -> RENAME;
                case RENAME -> DELETE;
                case DELETE -> TELEPORT;
            };
        }
    }

    public enum SortMode {
        NAME("依名稱 (A→Z)"),
        MINE_FIRST("我的地標優先"),
        WORLD("依世界分組");

        private final String label;

        SortMode(String label) {
            this.label = label;
        }

        public String getLabel() {
            return label;
        }

        public SortMode next() {
            return switch (this) {
                case NAME -> MINE_FIRST;
                case MINE_FIRST -> WORLD;
                case WORLD -> NAME;
            };
        }
    }

    private static final String MENU_PATH = "gui.warp-menu";
    private static final int PAGE_SIZE = 36;
    private static final LegacyComponentSerializer LEGACY_SERIALIZER = LegacyComponentSerializer.legacySection();

    private final int page;
    private final ClickMode clickMode;
    private final String searchQuery;
    private final SortMode sortMode;

    public WarpMenu(SFUtilityBridge plugin, Player viewer) {
        this(plugin, viewer, 0, ClickMode.TELEPORT, "", SortMode.NAME);
    }

    public WarpMenu(SFUtilityBridge plugin, Player viewer, int page) {
        this(plugin, viewer, page, ClickMode.TELEPORT, "", SortMode.NAME);
    }

    public WarpMenu(SFUtilityBridge plugin, Player viewer, int page, boolean deleteMode) {
        this(plugin, viewer, page, deleteMode ? ClickMode.DELETE : ClickMode.TELEPORT, "", SortMode.NAME);
    }

    public WarpMenu(
            SFUtilityBridge plugin,
            Player viewer,
            int page,
            boolean deleteMode,
            String searchQuery,
            SortMode sortMode
    ) {
        this(plugin, viewer, page, deleteMode ? ClickMode.DELETE : ClickMode.TELEPORT, searchQuery, sortMode);
    }

    public WarpMenu(
            SFUtilityBridge plugin,
            Player viewer,
            int page,
            ClickMode clickMode,
            String searchQuery,
            SortMode sortMode
    ) {
        super(plugin, viewer, MENU_PATH, "&8&lSFUtilityBridge &7| &e地點管理", 54);
        this.page = Math.max(0, page);
        this.clickMode = (clickMode == null) ? ClickMode.TELEPORT : clickMode;
        this.searchQuery = (searchQuery == null) ? "" : searchQuery.trim();
        this.sortMode = (sortMode == null) ? SortMode.NAME : sortMode;
    }

    @Override
    public void open() {
        if (plugin.getBedrockFormManager() != null && plugin.getBedrockFormManager().openWarpForm(viewer)) {
            return;
        }
        super.open();
    }

    @Override
    protected void setupItems() {
        ConfigurationSection itemsSection = getItemsSection(MENU_PATH);
        WarpService warpService = plugin.getServiceManager().getWarpService();
        boolean hasFilter = !searchQuery.isEmpty();

        List<WarpService.WarpEntry> allEntries = new ArrayList<>(warpService.getWarpEntries(viewer));
        UUID viewerUuid = viewer.getUniqueId();

        // 排序
        switch (sortMode) {
            case MINE_FIRST -> allEntries.sort(Comparator
                    .comparing((WarpService.WarpEntry e) -> !(e.ownerUuid() != null && e.ownerUuid().equals(viewerUuid)))
                    .thenComparing(WarpService.WarpEntry::name, String.CASE_INSENSITIVE_ORDER));
            case WORLD -> allEntries.sort(Comparator
                    .comparing((WarpService.WarpEntry e) -> formatWorldDisplay(plugin, e.worldName(), e.validWorld()), String.CASE_INSENSITIVE_ORDER)
                    .thenComparing(WarpService.WarpEntry::name, String.CASE_INSENSITIVE_ORDER));
            case NAME -> allEntries.sort(Comparator.comparing(WarpService.WarpEntry::name, String.CASE_INSENSITIVE_ORDER));
        }

        // 關鍵字過濾（同時支援地標名稱、創建者與世界名稱）
        List<WarpService.WarpEntry> entries;
        if (hasFilter) {
            String lowerQuery = searchQuery.toLowerCase(Locale.ROOT);
            entries = allEntries.stream()
                    .filter(entry -> entry.name().toLowerCase(Locale.ROOT).contains(lowerQuery)
                            || entry.ownerName().toLowerCase(Locale.ROOT).contains(lowerQuery)
                            || entry.worldName().toLowerCase(Locale.ROOT).contains(lowerQuery)
                            || formatWorldDisplay(plugin, entry.worldName(), entry.validWorld())
                            .toLowerCase(Locale.ROOT).contains(lowerQuery))
                    .toList();
        } else {
            entries = allEntries;
        }

        int totalPages = Math.max(1, (int) Math.ceil((double) entries.size() / PAGE_SIZE));
        int safePage = Math.min(page, totalPages - 1);
        int startIndex = safePage * PAGE_SIZE;
        int endIndex = Math.min(startIndex + PAGE_SIZE, entries.size());

        if (entries.isEmpty()) {
            if (hasFilter) {
                registerButton(
                        null,
                        "empty-search",
                        13,
                        Material.SPYGLASS,
                        "&e&l找不到符合「&f" + searchQuery + "&e&l」的地標",
                        List.of(
                                "&7目前共有 &f" + allEntries.size() + " &7個可用地標",
                                "&e▸ 點擊下方「搜尋地標」可重新輸入或清除篩選"
                        )
                );
            } else {
                registerButton(
                        null,
                        "empty-warps",
                        13,
                        Material.BARRIER,
                        "&7&l目前沒有可用的傳送地標",
                        List.of("&8點擊下方「創建新地標」即可建立第一個地標")
                );
            }
        } else {
            for (int i = startIndex; i < endIndex; i++) {
                WarpService.WarpEntry entry = entries.get(i);
                int slot = i - startIndex;
                boolean isMine = entry.ownerUuid() != null && entry.ownerUuid().equals(viewerUuid);
                boolean canManage = entry.canDelete();
                String actionPrefix = canManage ? "warp-item:" : "warp-readonly:";
                String displayWarpName = (entry.name() == null || entry.name().isBlank()) ? "未命名地標" : entry.name();
                String worldDisplay = formatWorldDisplay(plugin, entry.worldName(), entry.validWorld());

                List<String> lore = new ArrayList<>();
                lore.add("&7地標名稱：&f" + displayWarpName);
                lore.add("&7創建者：&f" + entry.ownerName());
                lore.add("&7所在世界：&f" + worldDisplay);
                lore.add("&7座標位置：&e" + entry.formatCoords());
                lore.add("");

                switch (clickMode) {
                    case DELETE -> {
                        if (canManage) {
                            lore.add("&c▸ 點擊：&7進入刪除確認");
                            placeBedrockSafeWarpItem(
                                    slot,
                                    actionPrefix + entry.name(),
                                    Material.TNT,
                                    "&c&l[刪除] &f" + displayWarpName,
                                    lore
                            );
                        } else {
                            lore.add("&8▸ 無權限刪除（僅創建者或管理員可刪除）");
                            placeBedrockSafeWarpItem(
                                    slot,
                                    "warp-locked:" + entry.name(),
                                    Material.BARRIER,
                                    "&7&l[不可刪除] &8" + displayWarpName,
                                    lore
                            );
                        }
                    }
                    case RENAME -> {
                        if (canManage) {
                            lore.add("&e▸ 點擊：&7重新命名此地標（保留原座標與擁有者）");
                            lore.add("&8（支援中英文名稱，輸入後立即生效）");
                            placeBedrockSafeWarpItem(
                                    slot,
                                    actionPrefix + entry.name(),
                                    Material.NAME_TAG,
                                    "&e&l[改名] &f" + displayWarpName,
                                    lore
                            );
                        } else {
                            lore.add("&8▸ 無權限改名（僅創建者或管理員可修改）");
                            placeBedrockSafeWarpItem(
                                    slot,
                                    "warp-locked-rename:" + entry.name(),
                                    Material.BARRIER,
                                    "&7&l[不可改名] &8" + displayWarpName,
                                    lore
                            );
                        }
                    }
                    case ICON -> {
                        if (canManage) {
                            lore.add("&b▸ 點擊：&7更換此地標的顯示圖示");
                            placeBedrockSafeWarpItem(slot, actionPrefix + entry.name(), resolveWarpIcon(entry, isMine), "&b&l[圖示] &f" + displayWarpName, lore);
                        } else {
                            lore.add("&8▸ 無權限修改（僅創建者或管理員可改圖示）");
                            placeBedrockSafeWarpItem(slot, "warp-locked-icon:" + entry.name(), Material.BARRIER, "&7&l[不可修改] &8" + displayWarpName, lore);
                        }
                    }
                    case RELOCATE -> {
                        if (canManage) {
                            lore.add("&6▸ 點擊：&7重新記錄為目前腳下位置");
                            placeBedrockSafeWarpItem(slot, actionPrefix + entry.name(), Material.RECOVERY_COMPASS, "&6&l[重設位置] &f" + displayWarpName, lore);
                        } else {
                            lore.add("&8▸ 無權限修改（僅創建者或管理員可重設位置）");
                            placeBedrockSafeWarpItem(slot, "warp-locked-relocate:" + entry.name(), Material.BARRIER, "&7&l[不可修改] &8" + displayWarpName, lore);
                        }
                    }
                    case TELEPORT -> {
                        lore.add("&a▸ 點擊：&7傳送至此地標");
                        if (canManage) {
                            lore.add("&8（如需改圖示、重設位置、改名或刪除請點下方切換模式）");
                        } else {
                            lore.add("&8▸ 僅創建者或管理員可修改或刪除");
                        }
                        placeBedrockSafeWarpItem(
                                slot,
                                actionPrefix + entry.name(),
                                resolveWarpIcon(entry, isMine),
                                "&e&l" + displayWarpName,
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

        // 五段單擊模式切換：傳送 → 圖示 → 重設位置 → 改名 → 刪除
        Material modeMat = switch (clickMode) {
            case TELEPORT -> Material.LIME_DYE;
            case ICON -> Material.LIGHT_BLUE_DYE;
            case RELOCATE -> Material.ORANGE_DYE;
            case RENAME -> Material.YELLOW_DYE;
            case DELETE -> Material.RED_DYE;
        };
        String modeTitle = switch (clickMode) {
            case TELEPORT -> "&a&l目前模式：傳送模式";
            case ICON -> "&b&l目前模式：更換圖示模式";
            case RELOCATE -> "&6&l目前模式：重設位置模式";
            case RENAME -> "&e&l目前模式：重新命名模式";
            case DELETE -> "&c&l目前模式：刪除模式";
        };
        List<String> modeLore = switch (clickMode) {
            case TELEPORT -> List.of("&7目前點擊地標圖示將會&a直接傳送", "&e▸ 點擊切換為「更換圖示模式」");
            case ICON -> List.of("&7目前點擊地標將會&b開啟圖示選擇器", "&e▸ 點擊切換為「重設位置模式」");
            case RELOCATE -> List.of("&7目前點擊地標將會&6重新記錄腳下位置", "&e▸ 點擊切換為「重新命名模式」");
            case RENAME -> List.of("&7目前點擊地標將會&e輸入新名稱（保留原座標）", "&e▸ 點擊切換為「刪除模式」");
            case DELETE -> List.of("&7目前點擊可刪除的地標將會&c進入刪除確認", "&e▸ 點擊切換回「傳送模式」");
        };
        registerButton(itemsSection, "toggle-mode", 46, modeMat, modeTitle, modeLore);

        boolean admin = warpService.isWarpAdmin(viewer);
        int owned = warpService.getOwnedWarpCount(viewer);
        int max = warpService.getMaxWarpsPerPlayer();
        List<String> createLore = new ArrayList<>();
        createLore.add("&7將腳下位置設為公開傳送地標");
        createLore.add(admin
                ? "&7個人額度：&d管理員無限制"
                : "&7個人額度：&e" + owned + " &7/ &e" + max + " &7個");
        createLore.add("&e▸ 點擊後輸入地標名稱");

        registerButton(
                itemsSection,
                "create-warp",
                47,
                Material.EMERALD,
                "&a&l創建新地標",
                createLore
        );

        registerButton(
                itemsSection,
                "search",
                48,
                hasFilter ? Material.COMPASS : Material.NAME_TAG,
                hasFilter ? "&b&l搜尋地標 &7[&f" + searchQuery + "&7]" : "&b&l搜尋地標",
                hasFilter
                        ? List.of(
                        "&7目前篩選：&f" + searchQuery + " &8(" + entries.size() + "/" + allEntries.size() + ")",
                        "&e▸ 點擊：&7輸入新的搜尋關鍵字"
                )
                        : List.of(
                        "&7支援搜尋地標名稱、創建者或世界",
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
                "refresh-warps",
                51,
                Material.SUNFLOWER,
                "&e&l重新整理清單",
                List.of("&7重新載入目前所有可用地標")
        );

        if (hasFilter) {
            registerButton(
                    null,
                    "clear-search",
                    52,
                    Material.MILK_BUCKET,
                    "&c&l清除搜尋篩選",
                    List.of("&7目前關鍵字：&f" + searchQuery, "&e▸ 點擊恢復顯示全部地標")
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

    private static Material resolveWarpIcon(WarpService.WarpEntry entry, boolean isMine) {
        if (entry != null && entry.iconMaterial() != null && !entry.iconMaterial().isBlank()) {
            Material mat = Material.matchMaterial(entry.iconMaterial());
            if (mat != null && mat.isItem() && !mat.isAir()) {
                return mat;
            }
        }
        return isMine ? Material.LODESTONE : Material.COMPASS;
    }

    private void placeBedrockSafeWarpItem(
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
        WarpService warpService = plugin.getServiceManager().getWarpService();

        if (action.startsWith("warp-locked:")) {
            String warpName = action.substring("warp-locked:".length());
            executeServiceAction(player, warpService.deleteWarp(player, warpName), false);
            return;
        }

        if (action.startsWith("warp-locked-rename:")) {
            String warpName = action.substring("warp-locked-rename:".length());
            executeServiceAction(player, warpService.renameWarp(player, warpName, warpName), false);
            return;
        }

        if (action.startsWith("warp-locked-icon:")) {
            String warpName = action.substring("warp-locked-icon:".length());
            executeServiceAction(player, warpService.setWarpIcon(player, warpName, null), false);
            return;
        }

        if (action.startsWith("warp-locked-relocate:")) {
            String warpName = action.substring("warp-locked-relocate:".length());
            executeServiceAction(player, warpService.relocateWarp(player, warpName), false);
            return;
        }

        if (action.startsWith("warp-readonly:")) {
            String warpName = action.substring("warp-readonly:".length());
            if (clickMode == ClickMode.RENAME) {
                executeServiceAction(player, warpService.renameWarp(player, warpName, warpName), false);
                return;
            }
            if (clickMode == ClickMode.ICON) {
                executeServiceAction(player, warpService.setWarpIcon(player, warpName, null), false);
                return;
            }
            if (clickMode == ClickMode.RELOCATE) {
                executeServiceAction(player, warpService.relocateWarp(player, warpName), false);
                return;
            }
            boolean shouldDelete = (clickMode == ClickMode.DELETE) || event.isRightClick();
            if (shouldDelete) {
                executeServiceAction(player, warpService.deleteWarp(player, warpName), false);
            } else {
                executeServiceAction(player, "warp-teleport", () -> warpService.teleportWarp(player, warpName), true);
            }
            return;
        }

        if (action.startsWith("warp-item:")) {
            String warpName = action.substring("warp-item:".length());
            if (clickMode == ClickMode.ICON) {
                playClickSound(player);
                new GenericIconPickerMenu(
                        plugin,
                        player,
                        warpName,
                        "恢復預設地標圖示",
                        mat -> warpService.setWarpIcon(player, warpName, mat).thenAccept(res ->
                                org.bukkit.Bukkit.getScheduler().runTask(plugin, () -> {
                                    sendResult(plugin, player, res);
                                    new WarpMenu(plugin, player, page, clickMode, searchQuery, sortMode).open();
                                })),
                        () -> new WarpMenu(plugin, player, page, clickMode, searchQuery, sortMode).open()
                ).open();
                return;
            }
            if (clickMode == ClickMode.RELOCATE) {
                playClickSound(player);
                String oldCoords = warpService.getWarpEntries(player).stream()
                        .filter(e -> e.name().equalsIgnoreCase(warpName))
                        .map(e -> formatWorldDisplay(plugin, e.worldName(), e.validWorld()) + " (" + e.formatCoords() + ")")
                        .findFirst().orElse("未知");
                new GenericRelocateConfirmMenu(
                        plugin,
                        player,
                        "地標：" + warpName,
                        oldCoords,
                        () -> warpService.relocateWarp(player, warpName).thenAccept(res ->
                                org.bukkit.Bukkit.getScheduler().runTask(plugin, () -> {
                                    sendResult(plugin, player, res);
                                    new WarpMenu(plugin, player, page, clickMode, searchQuery, sortMode).open();
                                })),
                        () -> new WarpMenu(plugin, player, page, clickMode, searchQuery, sortMode).open()
                ).open();
                return;
            }
            if (clickMode == ClickMode.RENAME) {
                playClickSound(player);
                handleRenameWarp(player, warpService, warpName);
                return;
            }
            boolean shouldDelete = (clickMode == ClickMode.DELETE) || event.isRightClick();
            if (shouldDelete) {
                playClickSound(player);
                new ConfirmDeleteMenu(
                        plugin,
                        player,
                        ConfirmDeleteMenu.TargetType.WARP,
                        warpName,
                        page,
                        clickMode == ClickMode.DELETE
                ).open();
            } else {
                executeServiceAction(player, "warp-teleport", () -> warpService.teleportWarp(player, warpName), true);
            }
            return;
        }

        switch (action) {
            case "prev-page" -> {
                playClickSound(player);
                new WarpMenu(plugin, player, Math.max(0, page - 1), clickMode, searchQuery, sortMode).open();
            }
            case "next-page" -> {
                playClickSound(player);
                new WarpMenu(plugin, player, page + 1, clickMode, searchQuery, sortMode).open();
            }
            case "toggle-mode" -> {
                ClickMode nextMode = clickMode.next();
                playToggleSound(player, nextMode == ClickMode.TELEPORT);
                new WarpMenu(plugin, player, page, nextMode, searchQuery, sortMode).open();
            }
            case "create-warp" -> {
                playClickSound(player);
                handleCreateWarp(player, warpService);
            }
            case "search" -> {
                if (!searchQuery.isEmpty() && event.isRightClick()) {
                    playClickSound(player);
                    new WarpMenu(plugin, player, 0, clickMode, "", sortMode).open();
                    return;
                }
                playClickSound(player);
                handleSearch(player);
            }
            case "clear-search" -> {
                playClickSound(player);
                new WarpMenu(plugin, player, 0, clickMode, "", sortMode).open();
            }
            case "sort-mode" -> {
                playClickSound(player);
                new WarpMenu(plugin, player, 0, clickMode, searchQuery, sortMode.next()).open();
            }
            case "refresh-warps" -> {
                playClickSound(player);
                new WarpMenu(plugin, player, page, clickMode, searchQuery, sortMode).open();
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
                "messages.warp-input-search",
                "&e請輸入要搜尋的地標、創建者或世界關鍵字（輸入 &f- &e清除篩選，輸入 &fcancel &e取消）：",
                input -> {
                    String trimmed = input.trim();
                    if (trimmed.equals("-") || trimmed.equalsIgnoreCase("clear") || trimmed.equals("清除")) {
                        new WarpMenu(plugin, player, 0, clickMode, "", sortMode).open();
                        return;
                    }
                    new WarpMenu(plugin, player, 0, clickMode, trimmed, sortMode).open();
                },
                () -> new WarpMenu(plugin, player, page, clickMode, searchQuery, sortMode).open()
        );
    }

    private void handleCreateWarp(Player player, WarpService warpService) {
        if (!warpService.isEnabled()) {
            playErrorSound(player);
            sendResult(plugin, player, ServiceResult.notEnabled());
            return;
        }

        plugin.getChatInputManager().requestInput(
                player,
                "messages.warp-input-create",
                "&e請輸入要創建的地標名稱（輸入 &fcancel &e或 &f取消 &e以中止）：",
                input -> {
                    if (!InputValidator.isValidWarpName(input)) {
                        playErrorSound(player);
                        sendConfigMessage(
                                plugin,
                                player,
                                "messages.warp-input-invalid",
                                "&c地標名稱格式無效（限 1~16 字元，僅支援中英文、數字、底線與連字號）。"
                        );
                        new WarpMenu(plugin, player, page, clickMode, searchQuery, sortMode).open();
                        return;
                    }

                    var future = warpService.createWarp(player, input);
                    executeServiceAction(player, future, false);
                    future.whenComplete((res, err) ->
                            plugin.getServer().getScheduler().runTask(plugin, () -> {
                                if (player.isOnline()) {
                                    new WarpMenu(plugin, player, page, clickMode, searchQuery, sortMode).open();
                                }
                            })
                    );
                },
                () -> new WarpMenu(plugin, player, page, clickMode, searchQuery, sortMode).open()
        );
    }

    private void handleRenameWarp(Player player, WarpService warpService, String oldWarpName) {
        if (!warpService.isEnabled()) {
            playErrorSound(player);
            sendResult(plugin, player, ServiceResult.notEnabled());
            return;
        }

        plugin.getChatInputManager().requestInput(
                player,
                "messages.warp-input-rename",
                "&e請輸入地標 &f" + oldWarpName + " &e的新名稱（輸入 &fcancel &e或 &f取消 &e以中止）：",
                input -> {
                    if (!InputValidator.isValidWarpName(input)) {
                        playErrorSound(player);
                        sendConfigMessage(
                                plugin,
                                player,
                                "messages.warp-input-invalid",
                                "&c地標名稱格式無效（限 1~16 字元，僅支援中英文、數字、底線與連字號）。"
                        );
                        new WarpMenu(plugin, player, page, clickMode, searchQuery, sortMode).open();
                        return;
                    }

                    var future = warpService.renameWarp(player, oldWarpName, input);
                    executeServiceAction(player, future, false);
                    future.whenComplete((res, err) ->
                            plugin.getServer().getScheduler().runTask(plugin, () -> {
                                if (player.isOnline()) {
                                    new WarpMenu(plugin, player, page, clickMode, searchQuery, sortMode).open();
                                }
                            })
                    );
                },
                () -> new WarpMenu(plugin, player, page, clickMode, searchQuery, sortMode).open()
        );
    }
}