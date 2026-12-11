package com.kubryan.sfutilitybridge.network;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.input.InputValidator;
import io.github.thebusybiscuit.slimefun4.api.items.SlimefunItem;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.AsyncPlayerChatEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.text.DecimalFormat;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class NetworkTerminalMenu implements Listener {

    private static final int PAGE_SIZE = 45;
    private static final DecimalFormat COMPACT_FORMAT = new DecimalFormat("#,##0.#");

    private final SFUtilityBridge plugin;
    private final NetworkBindingManager bindingManager;
    private final NetworkTransferService transferService;

    private final Map<UUID, TerminalSession> sessions = new ConcurrentHashMap<>();
    private final Set<UUID> awaitingSearchInput = ConcurrentHashMap.newKeySet();

    public NetworkTerminalMenu(
            SFUtilityBridge plugin,
            NetworkBindingManager bindingManager,
            NetworkTransferService transferService
    ) {
        this.plugin = plugin;
        this.bindingManager = bindingManager;
        this.transferService = transferService;
    }

    public void open(Player player) {
        if (player == null || !player.isOnline()) {
            return;
        }
        NetworkBindingManager.AccessCheckResult check = bindingManager.validatePlayerAccess(player);
        if (!check.allowed()) {
            player.sendMessage(ChatColor.RED + check.errorMessage());
            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
            return;
        }

        TerminalSession session = sessions.computeIfAbsent(player.getUniqueId(), k -> new TerminalSession());
        refreshSnapshot(session, check);
        renderMenu(player, session);
    }

    private void refreshSnapshot(TerminalSession session, NetworkBindingManager.AccessCheckResult check) {
        Map<ItemStack, Long> rawMap = NetworksExpansionHook.getAllItemsLongSnapshot(check.transceiverLocation());
        List<NetworkEntry> all = new ArrayList<>(rawMap.size());
        for (Map.Entry<ItemStack, Long> entry : rawMap.entrySet()) {
            ItemStack stack = entry.getKey();
            long count = entry.getValue() != null ? entry.getValue() : 0L;
            if (stack == null || stack.getType().isAir() || count <= 0) {
                continue;
            }
            ItemStack cleanTemplate = stack.clone();
            cleanTemplate.setAmount(1);
            all.add(new NetworkEntry(cleanTemplate, count, buildSearchIndex(cleanTemplate)));
        }
        all.sort(Comparator.comparingLong(NetworkEntry::count).reversed());
        session.allEntries = all;
        session.rangeLabel = NetworkBindingManager.formatRange(check.remoteRange());
        applyFilter(session);
    }

    private void applyFilter(TerminalSession session) {
        String kw = session.searchKeyword == null ? "" : session.searchKeyword.trim().toLowerCase(Locale.ROOT);
        if (kw.isEmpty()) {
            session.filteredEntries = new ArrayList<>(session.allEntries);
        } else {
            List<NetworkEntry> filtered = new ArrayList<>();
            for (NetworkEntry entry : session.allEntries) {
                if (entry.searchIndex().contains(kw)) {
                    filtered.add(entry);
                }
            }
            session.filteredEntries = filtered;
        }
        int maxPage = Math.max(0, (session.filteredEntries.size() - 1) / PAGE_SIZE);
        if (session.page > maxPage) {
            session.page = maxPage;
        }
    }

    private void renderMenu(Player player, TerminalSession session) {
        int totalPages = Math.max(1, (session.filteredEntries.size() + PAGE_SIZE - 1) / PAGE_SIZE);
        String title = ChatColor.DARK_AQUA + "" + ChatColor.BOLD + "網路便捷終端 "
                + ChatColor.DARK_GRAY + "(" + (session.page + 1) + "/" + totalPages + ")";
        TerminalHolder holder = new TerminalHolder(player.getUniqueId());
        Inventory inv = Bukkit.createInventory(holder, 54, title);
        holder.setInventory(inv);

        int start = session.page * PAGE_SIZE;
        int end = Math.min(start + PAGE_SIZE, session.filteredEntries.size());
        for (int i = start; i < end; i++) {
            inv.setItem(i - start, buildDisplayIcon(session.filteredEntries.get(i), session.extractMode));
        }

        // 底部導覽列背景
        ItemStack filler = createControlItem(Material.GRAY_STAINED_GLASS_PANE, " ", List.of());
        for (int slot = 45; slot < 54; slot++) {
            inv.setItem(slot, filler);
        }

        // 45: 上一頁
        if (session.page > 0) {
            inv.setItem(45, createControlItem(Material.ARROW, "&e◀ 上一頁", List.of("&7點擊切換至第 " + session.page + " 頁")));
        }

        // 46: 單擊取出模式切換（專為手機／基岩版觸控設計，一鍵切換 1個 / 1組 / 補齊1組）
        inv.setItem(46, createControlItem(
                session.extractMode.icon(),
                "&6&l單擊取出模式：&a" + session.extractMode.label(),
                List.of(
                        "&7設定直接點擊物品時的取出數量",
                        "&8（方便手機／基岩版無需右鍵即可整組提取）",
                        "",
                        "&e▸ 點擊切換：&f1 個 → 1 組 → 補齊至 1 組"
                )
        ));

        // 47: 搜尋過濾
        boolean hasFilter = session.searchKeyword != null && !session.searchKeyword.isBlank();
        inv.setItem(47, createControlItem(
                hasFilter ? Material.COMPASS : Material.OAK_SIGN,
                hasFilter ? "&b&l搜尋篩選：&f" + session.searchKeyword : "&b&l搜尋網路物品",
                hasFilter
                        ? List.of("&7目前顯示符合條件的 &e" + session.filteredEntries.size() + " &7種物品", "", "&e▸ 點擊：&f輸入新關鍵字")
                        : List.of("&7支援搜尋物品名稱、材質或 Slimefun ID", "", "&e▸ 點擊輸入搜尋關鍵字")
        ));

        // 48: 獨立「清除搜尋篩選」按鈕（篩選中時顯示，方便手機玩家單擊清除）
        if (hasFilter) {
            inv.setItem(48, createControlItem(
                    Material.MILK_BUCKET,
                    "&c&l清除搜尋篩選",
                    List.of("&7目前關鍵字：&f" + session.searchKeyword, "", "&e▸ 點擊恢復顯示全部物品")
            ));
        }

        // 49: 網路狀態與重新整理
        inv.setItem(49, createControlItem(
                Material.NETHER_STAR,
                "&a&l網路連線狀態：已連線",
                List.of(
                        "&7遠程存取範圍：&f" + session.rangeLabel,
                        "&7網路物品種類：&e" + session.allEntries.size() + " 種",
                        "",
                        "&e▸ 點擊重新整理即時庫存"
                )
        ));

        // 51: 下一頁
        if (session.page + 1 < totalPages) {
            inv.setItem(51, createControlItem(Material.ARROW, "&e下一頁 ▶", List.of("&7點擊切換至第 " + (session.page + 2) + " 頁")));
        }

        // 53: 關閉
        inv.setItem(53, createControlItem(Material.BARRIER, "&c關閉終端", List.of()));

        Runnable openTask = () -> {
            if (player.isOnline()) {
                player.openInventory(inv);
            }
        };
        if (InputValidator.isBedrockPlayer(player)) {
            Bukkit.getScheduler().runTaskLater(plugin, openTask, 2L);
        } else {
            openTask.run();
        }
    }

    @EventHandler
    public void onInventoryClick(InventoryClickEvent event) {
        if (!(event.getInventory().getHolder() instanceof TerminalHolder holder)) {
            return;
        }
        event.setCancelled(true);

        if (!(event.getWhoClicked() instanceof Player player)) {
            return;
        }
        if (!player.getUniqueId().equals(holder.ownerId())) {
            return;
        }
        if (event.getClickedInventory() == null || !event.getClickedInventory().equals(event.getInventory())) {
            return;
        }

        TerminalSession session = sessions.get(player.getUniqueId());
        if (session == null) {
            player.closeInventory();
            return;
        }

        int slot = event.getSlot();
        if (slot >= 0 && slot < PAGE_SIZE) {
            int index = session.page * PAGE_SIZE + slot;
            if (index >= session.filteredEntries.size()) {
                return;
            }
            NetworkEntry entry = session.filteredEntries.get(index);
            handleItemExtract(player, session, entry, event.getClick());
            return;
        }

        switch (slot) {
            case 45 -> {
                if (session.page > 0) {
                    session.page--;
                    player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 1.1f);
                    renderMenu(player, session);
                }
            }
            case 46 -> {
                session.extractMode = session.extractMode.next();
                player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 1.25f);
                renderMenu(player, session);
            }
            case 47 -> {
                if (event.isRightClick() && session.searchKeyword != null && !session.searchKeyword.isBlank()) {
                    session.searchKeyword = "";
                    session.page = 0;
                    applyFilter(session);
                    player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 1.0f);
                    renderMenu(player, session);
                } else {
                    awaitingSearchInput.add(player.getUniqueId());
                    player.closeInventory();
                    player.sendMessage(ChatColor.AQUA + "請在聊天室輸入要搜尋的物品名稱或關鍵字（輸入 "
                            + ChatColor.YELLOW + "cancel" + ChatColor.AQUA + " 取消）：");
                }
            }
            case 48 -> {
                if (session.searchKeyword != null && !session.searchKeyword.isBlank()) {
                    session.searchKeyword = "";
                    session.page = 0;
                    applyFilter(session);
                    player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 1.0f);
                    renderMenu(player, session);
                }
            }
            case 49 -> {
                NetworkBindingManager.AccessCheckResult check = bindingManager.validatePlayerAccess(player);
                if (!check.allowed()) {
                    player.closeInventory();
                    player.sendMessage(ChatColor.RED + check.errorMessage());
                    return;
                }
                refreshSnapshot(session, check);
                player.playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.7f, 1.2f);
                renderMenu(player, session);
            }
            case 51 -> {
                int totalPages = Math.max(1, (session.filteredEntries.size() + PAGE_SIZE - 1) / PAGE_SIZE);
                if (session.page + 1 < totalPages) {
                    session.page++;
                    player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 1.1f);
                    renderMenu(player, session);
                }
            }
            case 53 -> player.closeInventory();
        }
    }

    private void handleItemExtract(Player player, TerminalSession session, NetworkEntry entry, ClickType click) {
        ItemStack cleanTemplate = entry.rawTemplate();
        int maxStack = Math.max(1, cleanTemplate.getMaxStackSize());

        NetworkTransferService.TransferResult result;
        if (click == ClickType.SHIFT_LEFT) {
            result = transferService.topUpPlayerInventory(player, cleanTemplate, maxStack);
        } else if (click.isRightClick()) {
            result = transferService.extractToPlayerInventory(player, cleanTemplate, maxStack);
        } else {
            // 單擊（含手機／基岩版觸控）依照玩家目前選擇的取出模式執行
            result = switch (session.extractMode) {
                case ONE -> transferService.extractToPlayerInventory(player, cleanTemplate, 1);
                case STACK -> transferService.extractToPlayerInventory(player, cleanTemplate, maxStack);
                case TOP_UP -> transferService.topUpPlayerInventory(player, cleanTemplate, maxStack);
            };
        }

        if (!result.success()) {
            player.sendMessage(ChatColor.RED + result.message());
            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.7f, 1.0f);
            return;
        }

        player.playSound(player.getLocation(), Sound.ENTITY_ITEM_PICKUP, 0.6f, 1.2f);
        if (result.transferredAmount() > 0) {
            long remaining = Math.max(0L, entry.count() - result.transferredAmount());
            entry.setCount(remaining);
            if (remaining == 0L) {
                session.allEntries.remove(entry);
                session.filteredEntries.remove(entry);
            }
            renderMenu(player, session);
        } else {
            player.sendMessage(ChatColor.GRAY + result.message());
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onChatSearch(AsyncPlayerChatEvent event) {
        Player player = event.getPlayer();
        if (!awaitingSearchInput.remove(player.getUniqueId())) {
            return;
        }
        event.setCancelled(true);
        String msg = event.getMessage().trim();

        Bukkit.getScheduler().runTask(plugin, () -> {
            TerminalSession session = sessions.get(player.getUniqueId());
            if (session == null) {
                return;
            }
            if (!"cancel".equalsIgnoreCase(msg)) {
                session.searchKeyword = msg;
                session.page = 0;
                applyFilter(session);
            }
            NetworkBindingManager.AccessCheckResult check = bindingManager.validatePlayerAccess(player);
            if (!check.allowed()) {
                player.sendMessage(ChatColor.RED + check.errorMessage());
                return;
            }
            renderMenu(player, session);
        });
    }

    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent event) {
        UUID uuid = event.getPlayer().getUniqueId();
        sessions.remove(uuid);
        awaitingSearchInput.remove(uuid);
        transferService.clearPlayer(uuid);
    }

    private ItemStack buildDisplayIcon(NetworkEntry entry, ExtractMode currentMode) {
        ItemStack icon = entry.rawTemplate().clone();
        icon.setAmount(1);
        ItemMeta meta = icon.getItemMeta();
        if (meta != null) {
            List<String> lore = meta.hasLore() && meta.getLore() != null
                    ? new ArrayList<>(meta.getLore())
                    : new ArrayList<>();
            lore.add("");
            lore.add(ChatColor.GRAY + "網路庫存：" + ChatColor.AQUA + formatCount(entry.count()) + ChatColor.GRAY + " 個");
            lore.add(ChatColor.GREEN + "▸ 直接點擊：" + ChatColor.WHITE + currentMode.label());
            lore.add(ChatColor.DARK_GRAY + "（電腦版快捷：右鍵 1 組 / Shift+左鍵補滿 1 組）");
            meta.setLore(lore);
            icon.setItemMeta(meta);
        }
        return icon;
    }

    private static String buildSearchIndex(ItemStack item) {
        StringBuilder sb = new StringBuilder(item.getType().name().toLowerCase(Locale.ROOT));
        ItemMeta meta = item.getItemMeta();
        if (meta != null && meta.hasDisplayName()) {
            sb.append(' ').append(ChatColor.stripColor(meta.getDisplayName()).toLowerCase(Locale.ROOT));
        }
        SlimefunItem sf = SlimefunItem.getByItem(item);
        if (sf != null) {
            sb.append(' ').append(sf.getId().toLowerCase(Locale.ROOT));
        }
        return sb.toString();
    }

    private static String formatCount(long count) {
        if (count >= 1_000_000_000L) {
            return COMPACT_FORMAT.format(count / 1_000_000_000.0) + "B";
        }
        if (count >= 1_000_000L) {
            return COMPACT_FORMAT.format(count / 1_000_000.0) + "M";
        }
        if (count >= 10_000L) {
            return COMPACT_FORMAT.format(count / 1_000.0) + "K";
        }
        return String.format("%,d", count);
    }

    private static ItemStack createControlItem(Material mat, String name, List<String> loreLines) {
        ItemStack item = new ItemStack(mat);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(ChatColor.translateAlternateColorCodes('&', name));
            if (!loreLines.isEmpty()) {
                List<String> colored = new ArrayList<>(loreLines.size());
                for (String line : loreLines) {
                    colored.add(ChatColor.translateAlternateColorCodes('&', line));
                }
                meta.setLore(colored);
            }
            item.setItemMeta(meta);
        }
        return item;
    }

    private enum ExtractMode {
        ONE(Material.IRON_NUGGET, "取出 1 個"),
        STACK(Material.IRON_INGOT, "取出 1 組"),
        TOP_UP(Material.CHEST, "補齊背包至 1 組");

        private final Material icon;
        private final String label;

        ExtractMode(Material icon, String label) {
            this.icon = icon;
            this.label = label;
        }

        public Material icon() { return icon; }
        public String label() { return label; }

        public ExtractMode next() {
            return switch (this) {
                case ONE -> STACK;
                case STACK -> TOP_UP;
                case TOP_UP -> ONE;
            };
        }
    }

    private static final class TerminalSession {
        List<NetworkEntry> allEntries = new ArrayList<>();
        List<NetworkEntry> filteredEntries = new ArrayList<>();
        String searchKeyword = "";
        String rangeLabel = "";
        ExtractMode extractMode = ExtractMode.ONE;
        int page = 0;
    }

    private static final class NetworkEntry {
        private final ItemStack rawTemplate;
        private long count;
        private final String searchIndex;

        private NetworkEntry(ItemStack rawTemplate, long count, String searchIndex) {
            this.rawTemplate = rawTemplate;
            this.count = count;
            this.searchIndex = searchIndex;
        }

        public ItemStack rawTemplate() { return rawTemplate; }
        public long count() { return count; }
        public void setCount(long count) { this.count = count; }
        public String searchIndex() { return searchIndex; }
    }

    private static final class TerminalHolder implements InventoryHolder {
        private final UUID ownerId;
        private Inventory inventory;

        private TerminalHolder(UUID ownerId) {
            this.ownerId = ownerId;
        }

        public UUID ownerId() { return ownerId; }
        public void setInventory(Inventory inventory) { this.inventory = inventory; }

        @Override
        public Inventory getInventory() { return inventory; }
    }
}