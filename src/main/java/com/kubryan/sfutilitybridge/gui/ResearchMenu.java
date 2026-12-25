package com.kubryan.sfutilitybridge.gui;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.input.InputValidator;
import com.kubryan.sfutilitybridge.xp.XpBankManager;
import io.github.thebusybiscuit.slimefun4.api.items.SlimefunItem;
import io.github.thebusybiscuit.slimefun4.api.player.PlayerProfile;
import io.github.thebusybiscuit.slimefun4.api.researches.Research;
import io.github.thebusybiscuit.slimefun4.implementation.Slimefun;
import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.scheduler.BukkitTask;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

public class ResearchMenu extends BaseMenu {

    private static final String MENU_PATH = "gui.research-menu";
    private static final int PAGE_SIZE = 36;
    private static final PlainTextComponentSerializer PLAIN_SERIALIZER = PlainTextComponentSerializer.plainText();
    private static final Map<UUID, PendingSearch> PENDING_SEARCHES = new ConcurrentHashMap<>();
    private static final AtomicBoolean LISTENER_REGISTERED = new AtomicBoolean(false);

    public static void clearStaticState() {
        for (PendingSearch ps : PENDING_SEARCHES.values()) {
            if (ps != null && ps.timeoutTask() != null) {
                ps.timeoutTask().cancel();
            }
        }
        PENDING_SEARCHES.clear();
        LISTENER_REGISTERED.set(false);
    }

    private final int page;
    private final boolean onlyUnlockable;
    private final String searchQuery;
    private final Set<String> pendingUnlocks = new HashSet<>();
    private PlayerProfile cachedProfile;

    public ResearchMenu(SFUtilityBridge plugin, Player viewer) {
        this(plugin, viewer, 0, false, "");
    }

    public ResearchMenu(SFUtilityBridge plugin, Player viewer, int page) {
        this(plugin, viewer, page, false, "");
    }

    public ResearchMenu(SFUtilityBridge plugin, Player viewer, int page, boolean onlyUnlockable) {
        this(plugin, viewer, page, onlyUnlockable, "");
    }

    public ResearchMenu(SFUtilityBridge plugin, Player viewer, int page, boolean onlyUnlockable, String searchQuery) {
        super(plugin, viewer, MENU_PATH, "&8&lSFUtilityBridge &7| &d科技研究助手", 54);
        this.page = Math.max(0, page);
        this.onlyUnlockable = onlyUnlockable;
        this.searchQuery = (searchQuery == null) ? "" : searchQuery.trim();
        ensureListenerRegistered(plugin);
    }

    @Override
    public void open() {
        Optional<PlayerProfile> loaded = PlayerProfile.find(viewer);
        if (loaded.isPresent()) {
            this.cachedProfile = loaded.get();
            super.open();
            return;
        }

        PlayerProfile.get(viewer, profile ->
                Bukkit.getScheduler().runTask(plugin, () -> {
                    if (!viewer.isOnline()) {
                        return;
                    }
                    this.cachedProfile = profile;
                    super.open();
                })
        );
    }

    @Override
    protected void setupItems() {
        ConfigurationSection itemsSection = getItemsSection(MENU_PATH);
        PlayerProfile profile = this.cachedProfile;

        List<Research> allResearches = Slimefun.getRegistry().getResearches().stream()
                .filter(Research::isEnabled)
                .toList();

        int totalCount = allResearches.size();
        int unlockedCount = 0;
        List<Research> lockedList = new ArrayList<>();

        for (Research research : allResearches) {
            if (profile != null && profile.hasUnlocked(research)) {
                unlockedCount++;
            } else {
                lockedList.add(research);
            }
        }

        boolean creative = viewer.getGameMode() == GameMode.CREATIVE;
        int playerLevel = viewer.getLevel();

        List<Research> unlockableList = new ArrayList<>();
        int minRequiredLevel = Integer.MAX_VALUE;
        for (Research research : lockedList) {
            int cost = research.getCost();
            if (cost < minRequiredLevel) {
                minRequiredLevel = cost;
            }
            if (creative || playerLevel >= cost) {
                unlockableList.add(research);
            }
        }

        List<Research> baseList = onlyUnlockable ? unlockableList : lockedList;
        List<Research> displayList;
        if (searchQuery.isEmpty()) {
            displayList = new ArrayList<>(baseList);
        } else {
            String lowerQuery = searchQuery.toLowerCase(Locale.ROOT);
            displayList = baseList.stream()
                    .filter(r -> matchesSearch(r, lowerQuery))
                    .collect(ArrayList::new, ArrayList::add, ArrayList::addAll);
        }

        // 排序：可立即解鎖的排最前，其次依所需經驗等級由低到高排序
        displayList.sort(Comparator
                .comparing((Research r) -> !(creative || playerLevel >= r.getCost()))
                .thenComparingInt(Research::getCost)
                .thenComparing(r -> r.getName(viewer), String.CASE_INSENSITIVE_ORDER)
        );

        int totalPages = Math.max(1, (int) Math.ceil((double) displayList.size() / PAGE_SIZE));
        int safePage = Math.min(page, totalPages - 1);
        int startIndex = safePage * PAGE_SIZE;
        int endIndex = Math.min(startIndex + PAGE_SIZE, displayList.size());

        if (lockedList.isEmpty()) {
            registerButton(
                    null,
                    "all-unlocked",
                    13,
                    Material.NETHER_STAR,
                    "&a&l恭喜！你已解鎖所有黏液科技研究",
                    List.of("&7目前研究完成度：&e" + unlockedCount + " &7/ &e" + totalCount + " &a(100%)")
            );
        } else if (displayList.isEmpty() && !searchQuery.isEmpty()) {
            registerButton(
                    null,
                    "clear-search",
                    13,
                    Material.BARRIER,
                    "&c&l找不到符合「&f" + searchQuery + "&c&l」的研究",
                    List.of(
                            "&7目前篩選條件：" + (onlyUnlockable ? "&a僅顯示可解鎖" : "&f全部未解鎖"),
                            "&8（支援搜尋研究名稱、研究 ID 或解鎖物品名稱）",
                            "",
                            "&e▸ 點擊清除搜尋關鍵字"
                    )
            );
        } else if (displayList.isEmpty()) {
            registerButton(
                    null,
                    "toggle-unlockable-filter",
                    13,
                    Material.CLOCK,
                    "&e&l目前沒有符合等級的可解鎖研究",
                    List.of(
                            "&7目前經驗等級：&e" + playerLevel + " 級",
                            "&7剩餘未解鎖研究：&f" + lockedList.size() + " &7項",
                            "&7下一項最低需要：&e" + minRequiredLevel + " 級",
                            "",
                            "&a▸ 點擊切換回「顯示全部未解鎖」"
                    )
            );
        } else {
            for (int i = startIndex; i < endIndex; i++) {
                Research research = displayList.get(i);
                int slot = i - startIndex;
                placeResearchIcon(slot, research, playerLevel, creative);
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

        registerXpBankButton(itemsSection);

        int percent = totalCount > 0 ? Math.round((unlockedCount * 100.0f) / totalCount) : 100;
        registerButton(
                itemsSection,
                "progress-info",
                47,
                Material.EXPERIENCE_BOTTLE,
                "&b&l研究進度總覽",
                List.of(
                        "&7已解鎖研究：&a" + unlockedCount + " &7/ &e" + totalCount + " &7(" + percent + "%)",
                        "&7待解鎖研究：&f" + lockedList.size() + " &7項",
                        "&7目前等級可解鎖：&a" + unlockableList.size() + " &7項",
                        "&7目前經驗等級：&e" + playerLevel + " 級"
                )
        );

        ConfigurationSection filterSection = (itemsSection != null) ? itemsSection.getConfigurationSection("filter-unlockable") : null;
        int filterSlot = (filterSection != null) ? filterSection.getInt("slot", 48) : 48;
        registerButton(
                null,
                "toggle-unlockable-filter",
                filterSlot,
                onlyUnlockable ? Material.LIME_DYE : Material.GRAY_DYE,
                onlyUnlockable ? "&a&l篩選：僅顯示可解鎖" : "&e&l篩選：顯示全部未解鎖",
                List.of(
                        "&7隱藏經驗不足的灰字項目，方便連續批次解鎖",
                        "",
                        "&7目前等級可解鎖：&a" + unlockableList.size() + " &7項",
                        "&7全部未解鎖項目：&f" + lockedList.size() + " &7項",
                        "&7目前模式：" + (onlyUnlockable ? "&a&l僅顯示可解鎖" : "&f顯示全部未解鎖"),
                        "&e▸ 點擊切換篩選模式"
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

        registerSearchButton(itemsSection, displayList.size());

        registerButton(
                itemsSection,
                "refresh-research",
                51,
                Material.SUNFLOWER,
                "&e&l重新整理清單",
                List.of("&7重新排序並更新可解鎖研究")
        );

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

    private void placeResearchIcon(int slot, Research research, int playerLevel, boolean creative) {
        int cost = research.getCost();
        boolean canAfford = creative || playerLevel >= cost;
        String researchName = research.getName(viewer);

        ItemStack icon = resolveResearchIcon(research);
        ItemMeta meta = icon.getItemMeta();
        if (meta != null) {
            meta.displayName(colorizeItemText(
                    (canAfford ? "&a&l[可解鎖] &f" : "&c&l[等級不足] &7") + researchName
            ));

            List<Component> lore = new ArrayList<>();
            lore.add(colorizeItemText("&7所需經驗等級：&e" + cost + " 級 &8(目前：" + playerLevel + " 級)"));

            List<SlimefunItem> affected = research.getAffectedItems();
            if (!affected.isEmpty()) {
                lore.add(Component.empty());
                lore.add(colorizeItemText("&7包含解鎖項目："));
                int previewLimit = Math.min(4, affected.size());
                for (int i = 0; i < previewLimit; i++) {
                    SlimefunItem sfItem = affected.get(i);
                    if (sfItem != null) {
                        lore.add(colorizeItemText("&8▪ ").append(colorizeLegacySection(sfItem.getItemName())));
                    }
                }
                if (affected.size() > previewLimit) {
                    lore.add(colorizeItemText("&8  ...等共 " + affected.size() + " 項物品"));
                }
            }

            lore.add(Component.empty());
            if (canAfford) {
                lore.add(colorizeItemText(
                        creative
                                ? "&a▸ 點擊立即解鎖（創造模式免消耗）"
                                : "&a▸ 點擊立即消耗 &e" + cost + " 級&a解鎖"
                ));
                meta.setEnchantmentGlintOverride(true);
            } else {
                lore.add(colorizeItemText("&c✘ 經驗等級不足（還差 " + (cost - playerLevel) + " 級）"));
            }

            meta.lore(lore);
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
            icon.setItemMeta(meta);
        }

        getInventory().setItem(slot, icon);
        slotActions.put(slot, "unlock-research:" + research.getKey().asString());
    }

    private void registerXpBankButton(ConfigurationSection itemsSection) {
        ConfigurationSection bankSection = (itemsSection != null) ? itemsSection.getConfigurationSection("xp-bank") : null;
        int slot = (bankSection != null) ? bankSection.getInt("slot", 46) : 46;
        XpBankManager xpBank = plugin.getXpBankManager();

        if (xpBank == null || !xpBank.isFeatureEnabled()) {
            return;
        }

        int balance = xpBank.getBalance(viewer.getUniqueId());
        int equivLevel = xpBank.estimateLevelForExperience(balance);
        int currentXp = xpBank.getTotalExperience(viewer);
        boolean bedrock = InputValidator.isBedrockPlayer(viewer);

        ItemStack icon = new ItemStack(Material.KNOWLEDGE_BOOK);
        ItemMeta meta = icon.getItemMeta();
        if (meta != null) {
            meta.displayName(colorizeItemText("&6&l隨身經驗存摺"));
            if (balance > 0) {
                meta.setEnchantmentGlintOverride(true);
            }

            List<Component> lore = new ArrayList<>();
            lore.add(colorizeItemText("&7安全儲存經驗點數，避免探險死亡噴等"));
            lore.add(Component.empty());
            lore.add(colorizeItemText("&7存摺餘額：&b&l" + balance + " &7點 &8(約 0 → " + equivLevel + " 級)"));
            lore.add(colorizeItemText("&7身上經驗：&e" + currentXp + " &7點 &8(目前 " + viewer.getLevel() + " 級)"));
            lore.add(Component.empty());

            if (bedrock) {
                lore.add(colorizeItemText("&e▸ 點擊開啟經驗存摺操作表單"));
            } else {
                lore.add(colorizeItemText("&a▸ 左鍵點擊：&7存入身上全部經驗"));
                lore.add(colorizeItemText("&a▸ Shift + 左鍵：&7存入 5 級經驗"));
                lore.add(colorizeItemText("&b▸ 右鍵點擊：&7提領全部存摺經驗"));
                lore.add(colorizeItemText("&b▸ Shift + 右鍵：&7提領 5 級經驗"));
            }

            meta.lore(lore);
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
            icon.setItemMeta(meta);
        }

        getInventory().setItem(slot, icon);
        slotActions.put(slot, "xp-bank");
    }

    private void handleXpBankClick(Player player, InventoryClickEvent event) {
        XpBankManager xpBank = plugin.getXpBankManager();
        if (xpBank == null || !xpBank.isFeatureEnabled()) {
            playErrorSound(player);
            sendConfigMessage(plugin, player, "messages.feature-not-enabled", "&e此功能目前已停用。");
            return;
        }

        if (InputValidator.isBedrockPlayer(player)
                && plugin.getBedrockFormManager() != null
                && plugin.getBedrockFormManager().isAvailableFor(player)) {
            player.closeInventory();
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (player.isOnline()) {
                    plugin.getBedrockFormManager().openXpBankForm(
                            player,
                            () -> new ResearchMenu(plugin, player, page, onlyUnlockable, searchQuery).open()
                    );
                }
            }, 2L);
            return;
        }

        if (event.isRightClick()) {
            if (event.isShiftClick()) {
                xpBank.withdrawLevels(player, 5);
            } else {
                xpBank.withdrawAll(player);
            }
        } else {
            if (event.isShiftClick()) {
                xpBank.depositLevels(player, 5);
            } else {
                xpBank.depositAll(player);
            }
        }

        new ResearchMenu(plugin, player, page, onlyUnlockable, searchQuery).open();
    }

    private ItemStack resolveResearchIcon(Research research) {
        for (SlimefunItem sfItem : research.getAffectedItems()) {
            if (sfItem != null && sfItem.getItem() != null && !sfItem.getItem().getType().isAir()) {
                ItemStack clone = sfItem.getItem().clone();
                clone.setAmount(1);
                return clone;
            }
        }
        return new ItemStack(Material.ENCHANTED_BOOK);
    }

    @Override
    public void handleClick(InventoryClickEvent event) {
        String action = slotActions.get(event.getSlot());
        if (action == null) {
            return;
        }

        Player player = (Player) event.getWhoClicked();

        if (action.startsWith("unlock-research:")) {
            String keyStr = action.substring("unlock-research:".length());
            handleUnlockResearch(player, keyStr);
            return;
        }

        switch (action) {
            case "prev-page" -> {
                playClickSound(player);
                new ResearchMenu(plugin, player, Math.max(0, page - 1), onlyUnlockable, searchQuery).open();
            }
            case "next-page" -> {
                playClickSound(player);
                new ResearchMenu(plugin, player, page + 1, onlyUnlockable, searchQuery).open();
            }
            case "xp-bank" -> handleXpBankClick(player, event);
            case "toggle-unlockable-filter" -> {
                boolean nextFilter = !onlyUnlockable;
                playToggleSound(player, nextFilter);
                new ResearchMenu(plugin, player, 0, nextFilter, searchQuery).open();
            }
            case "search-research" -> {
                if (!searchQuery.isEmpty() && event.isRightClick()) {
                    playClickSound(player);
                    new ResearchMenu(plugin, player, 0, onlyUnlockable, "").open();
                    return;
                }
                playClickSound(player);
                promptSearchInput(player);
            }
            case "clear-search" -> {
                playClickSound(player);
                new ResearchMenu(plugin, player, 0, onlyUnlockable, "").open();
            }
            case "refresh-research" -> {
                playClickSound(player);
                new ResearchMenu(plugin, player, page, onlyUnlockable, searchQuery).open();
            }
            case "back-main" -> {
                playClickSound(player);
                new MainMenu(plugin, player).open();
            }
            default -> {
            }
        }
    }

    private void handleUnlockResearch(Player player, String keyStr) {
        // 防止快速批次連點在 1 tick 刷新前重複扣等
        if (!pendingUnlocks.add(keyStr)) {
            return;
        }

        if (!isSlimefunResearchingEnabled()) {
            pendingUnlocks.remove(keyStr);
            playErrorSound(player);
            sendConfigMessage(
                    plugin,
                    player,
                    "messages.research-disabled",
                    "&c伺服器目前已停用黏液科技研究系統。"
            );
            return;
        }

        NamespacedKey key = NamespacedKey.fromString(keyStr);
        Research target = (key == null) ? null : Slimefun.getRegistry().getResearches().stream()
                .filter(r -> r.getKey().equals(key))
                .findFirst()
                .orElse(null);

        if (target == null || !target.isEnabled()) {
            pendingUnlocks.remove(keyStr);
            playErrorSound(player);
            new ResearchMenu(plugin, player, page, onlyUnlockable, searchQuery).open();
            return;
        }

        if (cachedProfile != null && cachedProfile.hasUnlocked(target)) {
            pendingUnlocks.remove(keyStr);
            playErrorSound(player);
            new ResearchMenu(plugin, player, page, onlyUnlockable, searchQuery).open();
            return;
        }

        boolean creative = player.getGameMode() == GameMode.CREATIVE;
        int cost = target.getCost();
        if (!creative && player.getLevel() < cost) {
            pendingUnlocks.remove(keyStr);
            playErrorSound(player);
            sendConfigMessage(
                    plugin,
                    player,
                    "messages.research-not-enough-xp",
                    "&c經驗等級不足！解鎖 &f%research% &c需要 &e%cost% 級&c。",
                    text -> text.replace("%research%", target.getName(player))
                            .replace("%cost%", String.valueOf(cost))
            );
            return;
        }

        if (!creative && cost > 0) {
            player.setLevel(Math.max(0, player.getLevel() - cost));
        }

        target.unlock(player, true);
        playSuccessSound(player);
        sendConfigMessage(
                plugin,
                player,
                "messages.research-unlocked",
                "&a已成功解鎖研究：&f%research%&a！",
                text -> text.replace("%research%", target.getName(player))
        );

        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (player.isOnline() && player.getOpenInventory().getTopInventory().getHolder() instanceof ResearchMenu) {
                new ResearchMenu(plugin, player, page, onlyUnlockable, searchQuery).open();
            }
        }, 1L);
    }

    /**
     * 跨版本相容檢查 Slimefun 研究系統是否啟用：
     * 新版／分支 Slimefun4 可能移除了 SlimefunRegistry#isResearchingEnabled()，改透過反射安全查詢。
     */
    private static boolean isSlimefunResearchingEnabled() {
        try {
            Object registry = Slimefun.getRegistry();
            if (registry != null) {
                var method = registry.getClass().getMethod("isResearchingEnabled");
                Object result = method.invoke(registry);
                if (result instanceof Boolean enabled) {
                    return enabled;
                }
            }
        } catch (NoSuchMethodException ignored) {
            // 新版 Slimefun4 已將該方法移至 ConfigManager 或 Config
        } catch (Throwable ignored) {
        }
        try {
            var cfgMethod = Slimefun.class.getMethod("getCfg");
            Object cfg = cfgMethod.invoke(null);
            if (cfg != null) {
                var getBool = cfg.getClass().getMethod("getBoolean", String.class);
                Object result = getBool.invoke(cfg, "options.enable-researches");
                if (result instanceof Boolean enabled) {
                    return enabled;
                }
            }
        } catch (Throwable ignored) {
        }
        return true;
    }

    private void registerSearchButton(ConfigurationSection itemsSection, int matchedCount) {
        ConfigurationSection searchSection = (itemsSection != null) ? itemsSection.getConfigurationSection("search-research") : null;
        int slot = (searchSection != null) ? searchSection.getInt("slot", 50) : 50;

        ItemStack icon = new ItemStack(Material.NAME_TAG);
        ItemMeta meta = icon.getItemMeta();
        if (meta != null) {
            List<Component> lore = new ArrayList<>();
            if (searchQuery.isEmpty()) {
                meta.displayName(colorizeItemText("&b&l搜尋研究與物品"));
                lore.add(colorizeItemText("&7依研究名稱或解鎖物品名稱快速過濾"));
                lore.add(colorizeItemText("&8（例如：噴射背包、電容、發電機）"));
                lore.add(Component.empty());
                lore.add(colorizeItemText("&e▸ 點擊輸入搜尋關鍵字"));
            } else {
                meta.displayName(colorizeItemText("&b&l搜尋篩選：&e" + searchQuery));
                meta.setEnchantmentGlintOverride(true);
                lore.add(colorizeItemText("&7目前關鍵字：&f" + searchQuery));
                lore.add(colorizeItemText("&7符合研究數：&e" + matchedCount + " &7項"));
                lore.add(Component.empty());
                lore.add(colorizeItemText("&a▸ 左鍵點擊：輸入新的關鍵字"));
                lore.add(colorizeItemText("&c▸ 右鍵點擊：清除搜尋篩選"));
            }
            meta.lore(lore);
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
            icon.setItemMeta(meta);
        }

        getInventory().setItem(slot, icon);
        slotActions.put(slot, "search-research");
    }

    private void promptSearchInput(Player player) {
        if (plugin.getBedrockFormManager() != null
                && plugin.getBedrockFormManager().isAvailableFor(player)) {
            player.closeInventory();
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (player.isOnline()) {
                    plugin.getBedrockFormManager().openResearchSearchForm(
                            player,
                            searchQuery,
                            rawInput -> {
                                String trimmed = (rawInput == null) ? "" : rawInput.trim();
                                String nextQuery = trimmed.equals("-") ? "" : trimmed;
                                new ResearchMenu(plugin, player, 0, onlyUnlockable, nextQuery).open();
                            },
                            () -> new ResearchMenu(plugin, player, page, onlyUnlockable, searchQuery).open()
                    );
                }
            }, 2L);
            return;
        }

        player.closeInventory();
        UUID uuid = player.getUniqueId();
        PendingSearch previous = PENDING_SEARCHES.remove(uuid);
        if (previous != null) {
            previous.timeoutTask().cancel();
        }

        int timeoutSeconds = Math.max(5, plugin.getConfig().getInt("input.timeout-seconds", 30));
        sendConfigMessage(
                plugin,
                player,
                "messages.research-input-search",
                "&e請輸入要搜尋的研究或物品名稱（輸入 &f- &e清除篩選，輸入 &fcancel &e取消）："
        );

        BukkitTask timeoutTask = Bukkit.getScheduler().runTaskLater(plugin, () -> {
            PendingSearch expired = PENDING_SEARCHES.remove(uuid);
            if (expired != null && player.isOnline()) {
                sendConfigMessage(
                        plugin,
                        player,
                        "messages.chat-input-timeout",
                        "&e輸入已逾時（%seconds% 秒），操作已自動取消。",
                        text -> text.replace("%seconds%", String.valueOf(timeoutSeconds))
                );
            }
        }, timeoutSeconds * 20L);

        PENDING_SEARCHES.put(uuid, new PendingSearch(onlyUnlockable, searchQuery, timeoutTask));
    }

    private boolean matchesSearch(Research research, String lowerQuery) {
        String researchName = stripFormatting(research.getName(viewer)).toLowerCase(Locale.ROOT);
        if (researchName.contains(lowerQuery)) {
            return true;
        }
        if (research.getKey().getKey().toLowerCase(Locale.ROOT).contains(lowerQuery)) {
            return true;
        }
        for (SlimefunItem sfItem : research.getAffectedItems()) {
            if (sfItem == null) {
                continue;
            }
            String itemName = stripFormatting(sfItem.getItemName()).toLowerCase(Locale.ROOT);
            if (itemName.contains(lowerQuery) || sfItem.getId().toLowerCase(Locale.ROOT).contains(lowerQuery)) {
                return true;
            }
        }
        return false;
    }

    private String stripFormatting(String raw) {
        if (raw == null || raw.isEmpty()) {
            return "";
        }
        return PLAIN_SERIALIZER.serialize(colorizeLegacySection(raw));
    }

    private static void ensureListenerRegistered(SFUtilityBridge plugin) {
        if (LISTENER_REGISTERED.compareAndSet(false, true)) {
            Bukkit.getPluginManager().registerEvents(new SearchChatListener(plugin), plugin);
        }
    }

    private record PendingSearch(boolean onlyUnlockable, String previousQuery, BukkitTask timeoutTask) {
    }

    private static final class SearchChatListener implements Listener {

        private final SFUtilityBridge plugin;

        private SearchChatListener(SFUtilityBridge plugin) {
            this.plugin = plugin;
        }

        @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
        public void onAsyncChat(AsyncChatEvent event) {
            Player player = event.getPlayer();
            PendingSearch pending = PENDING_SEARCHES.remove(player.getUniqueId());
            if (pending == null) {
                return;
            }

            event.setCancelled(true);
            pending.timeoutTask().cancel();

            String input = PLAIN_SERIALIZER.serialize(event.message()).trim();
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (!player.isOnline()) {
                    return;
                }
                if (input.equalsIgnoreCase("cancel") || input.equals("取消")) {
                    sendConfigMessage(
                            plugin,
                            player,
                            "messages.chat-input-cancelled",
                            "&7已取消本次輸入。"
                    );
                    new ResearchMenu(plugin, player, 0, pending.onlyUnlockable(), pending.previousQuery()).open();
                    return;
                }

                String nextQuery = input.equals("-") ? "" : input;
                new ResearchMenu(plugin, player, 0, pending.onlyUnlockable(), nextQuery).open();
            });
        }

        @EventHandler
        public void onPlayerQuit(PlayerQuitEvent event) {
            PendingSearch pending = PENDING_SEARCHES.remove(event.getPlayer().getUniqueId());
            if (pending != null) {
                pending.timeoutTask().cancel();
            }
        }
    }
}