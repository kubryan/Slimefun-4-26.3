package com.kubryan.sfutilitybridge.enchant;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.affix.LockedSlotSession;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.EnchantmentStorageMeta;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * SFU 祛魔機介面（54 格安全鎖格）：
 * <ul>
 *     <li>單擊選擇背包內附魔裝備或附魔書（支援拆分多附魔書）。</li>
 *     <li>支援精準單條剝離或一鍵全抽，原裝備完整保留（含詞綴、寶石、耐久與自訂名）。</li>
 *     <li>保留突破原版上限的附魔等級（如保護 VI）不降級，並支援特殊附魔與紅字負面詛咒。</li>
 * </ul>
 */
public final class DisenchanterGui extends BaseMenu {

    private static final int PREVIEW_SLOT = 4;
    private static final int EXTRACT_ALL_SLOT = 45;
    private static final int CLOSE_SLOT = 49;
    private static final int CODEX_SLOT = 53;
    private static final int[] GRID_SLOTS = {
            10, 11, 12, 13, 14, 15, 16,
            19, 20, 21, 22, 23, 24, 25,
            28, 29, 30, 31, 32, 33, 34,
            37, 38, 39, 40, 41, 42, 43
    };

    private record ExtractEntry(
            boolean isSpecial,
            Enchantment vanillaEnchant,
            SpecialEnchantment specialEnchant,
            int level,
            boolean isCurse,
            int xpCost
    ) {}

    private final SpecialEnchantManager manager;
    private final LockedSlotSession lockedSlots;
    private final List<ExtractEntry> displayedEntries = new ArrayList<>();
    private int lockedInventorySlot = -1;

    public DisenchanterGui(
            SFUtilityBridge plugin,
            Player viewer,
            SpecialEnchantManager manager,
            LockedSlotSession lockedSlots
    ) {
        super(plugin, viewer, "gui.disenchanter", "&3&l✦ SFU 祛魔機", 54);
        this.manager = manager;
        this.lockedSlots = lockedSlots;
    }

    @Override
    protected void setupItems() {
        displayedEntries.clear();
        fillBackground(Material.BLACK_STAINED_GLASS_PANE);

        ItemStack target = resolveLockedItem();
        int booksOwned = countPlainBooks(viewer);
        int playerLevel = viewer.getLevel();

        if (target == null) {
            inventory.setItem(PREVIEW_SLOT, createSimpleItem(
                    Material.LECTERN,
                    "&e&l請點擊下方背包中的附魔物品",
                    List.of(
                            "&7支援原版附魔（含突破上限等級）、特殊附魔與負面詛咒",
                            "&7亦支援拆分含有多條附魔的附魔書",
                            "&8▸ 每剝離 1 條附魔消耗：&f1 本普通書 + 經驗等級",
                            "&8▸ 一般 3 級（超上限每級 +3）｜特殊 6 級｜詛咒 15 級",
                            "&8▸ 目前持有普通書：&f" + booksOwned + " 本 &8｜等級：&a" + playerLevel
                    )
            ));
            inventory.setItem(EXTRACT_ALL_SLOT, createSimpleItem(
                    Material.GRAY_DYE,
                    "&7一鍵全抽（尚未選取物品）",
                    List.of("&8請先點擊下方背包內的附魔裝備或書")
            ));
        } else {
            inventory.setItem(PREVIEW_SLOT, target.clone());
            List<ExtractEntry> entries = collectEntries(target);
            int totalCost = DisenchanterCalculator.totalBatchCost(entries.stream().map(ExtractEntry::xpCost).toList());
            int totalBooks = entries.size();

            int limit = Math.min(entries.size(), GRID_SLOTS.length);
            for (int i = 0; i < limit; i++) {
                ExtractEntry entry = entries.get(i);
                displayedEntries.add(entry);
                inventory.setItem(GRID_SLOTS[i], renderEntryIcon(entry, booksOwned, playerLevel));
            }

            if (entries.isEmpty()) {
                inventory.setItem(22, createSimpleItem(
                        Material.PAPER,
                        "&7此物品已沒有可剝離的附魔",
                        List.of("&8可點擊其他裝備繼續祛魔")
                ));
                inventory.setItem(EXTRACT_ALL_SLOT, createSimpleItem(
                        Material.GRAY_DYE,
                        "&7一鍵全抽（無可用附魔）",
                        List.of("&8所有附魔已抽取完畢")
                ));
            } else {
                boolean canAffordAll = booksOwned >= totalBooks && playerLevel >= totalCost;
                inventory.setItem(EXTRACT_ALL_SLOT, createSimpleItem(
                        canAffordAll ? Material.ENCHANTED_BOOK : Material.RED_DYE,
                        "&b&l一鍵全抽（共 " + totalBooks + " 條）",
                        List.of(
                                "&7將所有附魔逐條抽至獨立附魔書",
                                "&7保留原裝備（含詞綴、寶石、耐久、名稱）",
                                "&8&m────────────────────",
                                "&f消耗普通書：" + (booksOwned >= totalBooks ? "&a" : "&c") + totalBooks + " &7（持有 " + booksOwned + "）",
                                "&a消耗經驗等級：" + (playerLevel >= totalCost ? "&a" : "&c") + totalCost + " 級 &7（目前 " + playerLevel + " 級）",
                                "",
                                canAffordAll ? "&e▸ 點擊一次抽出全部附魔" : "&c✖ 書本或經驗等級不足"
                        )
                ));
            }
        }

        inventory.setItem(CLOSE_SLOT, createSimpleItem(Material.BARRIER, "&c關閉祛魔機", List.of("&7解鎖物品並離開")));
        inventory.setItem(CODEX_SLOT, createSimpleItem(
                Material.BOOK,
                "&d&l✦ 特殊附魔圖鑑",
                List.of("&7查看全部 " + SpecialEnchantment.values().length + " 種特殊附魔效果、互斥與詛咒移除規則", "&e▸ 點擊開啟圖鑑")
        ));
    }

    @Override
    public void handleBottomClick(InventoryClickEvent event) {
        int slot = event.getSlot();
        ItemStack clicked = viewer.getInventory().getItem(slot);
        if (clicked == null || clicked.getType().isAir()) {
            return;
        }
        if (manager.getUtil().isInsuredBroken(clicked)) {
            viewer.sendMessage(colorizeItemText("&c[祛魔] 此裝備處於「耐久保險・待修復」狀態，請先修復後再操作。"));
            viewer.playSound(viewer.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
            return;
        }
        List<ExtractEntry> entries = collectEntries(clicked);
        if (entries.isEmpty()) {
            viewer.sendMessage(colorizeItemText("&c[祛魔] 這件物品沒有可剝離的附魔。"));
            viewer.playSound(viewer.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
            return;
        }
        this.lockedInventorySlot = slot;
        lockedSlots.lock(viewer.getUniqueId(), slot);
        viewer.playSound(viewer.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 1.2f);
        refresh();
    }

    @Override
    public void handleClick(InventoryClickEvent event) {
        int slot = event.getRawSlot();
        if (slot == CLOSE_SLOT) {
            viewer.closeInventory();
            return;
        }
        if (slot == CODEX_SLOT) {
            playClickSound(viewer);
            lockedSlots.unlock(viewer.getUniqueId());
            this.lockedInventorySlot = -1;
            new SpecialEnchantCodexMenu(plugin, viewer).open();
            return;
        }
        if (lockedInventorySlot < 0) {
            return;
        }
        if (slot == EXTRACT_ALL_SLOT) {
            executeExtractAll();
            return;
        }
        for (int i = 0; i < displayedEntries.size(); i++) {
            if (slot == GRID_SLOTS[i]) {
                executeExtractSingle(displayedEntries.get(i));
                return;
            }
        }
    }

    @Override
    public void handleClose(InventoryCloseEvent event) {
        lockedSlots.unlock(viewer.getUniqueId());
        this.lockedInventorySlot = -1;
    }

    private void executeExtractSingle(ExtractEntry entry) {
        ItemStack target = resolveLockedItem();
        if (target == null) {
            return;
        }
        if (countPlainBooks(viewer) < 1) {
            viewer.sendMessage(colorizeItemText("&c[祛魔] 需要至少 1 本普通書。"));
            viewer.playSound(viewer.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
            return;
        }
        if (viewer.getLevel() < entry.xpCost()) {
            viewer.sendMessage(colorizeItemText("&c[祛魔] 經驗等級不足（需要 " + entry.xpCost() + " 級）。"));
            viewer.playSound(viewer.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
            return;
        }

        ItemStack resultBook = extractEntryToBook(target, entry);
        if (resultBook == null) {
            viewer.sendMessage(colorizeItemText("&c[祛魔] 找不到該附魔，已取消操作。"));
            refresh();
            return;
        }

        consumePlainBooks(viewer, 1);
        viewer.setLevel(Math.max(0, viewer.getLevel() - entry.xpCost()));
        target = cleanupEmptyEnchantedBook(target);
        viewer.getInventory().setItem(lockedInventorySlot, target);
        giveOrDrop(viewer, resultBook);

        viewer.playSound(viewer.getLocation(), Sound.BLOCK_GRINDSTONE_USE, 0.8f, 1.25f);
        viewer.sendMessage(colorizeItemText("&a[祛魔] 成功剝離 1 條附魔並封裝成附魔書！"));
        refresh();
    }

    private void executeExtractAll() {
        ItemStack target = resolveLockedItem();
        if (target == null) {
            return;
        }
        List<ExtractEntry> entries = collectEntries(target);
        if (entries.isEmpty()) {
            return;
        }
        int totalBooks = entries.size();
        int totalCost = DisenchanterCalculator.totalBatchCost(entries.stream().map(ExtractEntry::xpCost).toList());
        if (countPlainBooks(viewer) < totalBooks) {
            viewer.sendMessage(colorizeItemText("&c[祛魔] 普通書不足（一鍵全抽需要 " + totalBooks + " 本）。"));
            viewer.playSound(viewer.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
            return;
        }
        if (viewer.getLevel() < totalCost) {
            viewer.sendMessage(colorizeItemText("&c[祛魔] 經驗等級不足（一鍵全抽需要 " + totalCost + " 級）。"));
            viewer.playSound(viewer.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
            return;
        }

        List<ItemStack> createdBooks = new ArrayList<>(totalBooks);
        for (ExtractEntry entry : entries) {
            ItemStack book = extractEntryToBook(target, entry);
            if (book != null) {
                createdBooks.add(book);
            }
        }
        if (createdBooks.isEmpty()) {
            refresh();
            return;
        }

        int actualCost = DisenchanterCalculator.totalBatchCost(entries.stream().map(ExtractEntry::xpCost).toList());
        consumePlainBooks(viewer, createdBooks.size());
        viewer.setLevel(Math.max(0, viewer.getLevel() - actualCost));
        target = cleanupEmptyEnchantedBook(target);
        viewer.getInventory().setItem(lockedInventorySlot, target);
        for (ItemStack book : createdBooks) {
            giveOrDrop(viewer, book);
        }

        viewer.playSound(viewer.getLocation(), Sound.BLOCK_ENCHANTMENT_TABLE_USE, 0.9f, 1.15f);
        viewer.sendMessage(colorizeItemText("&a[祛魔] 已一次抽出 &f" + createdBooks.size() + " &a本獨立附魔書！"));
        refresh();
    }

    private ItemStack extractEntryToBook(ItemStack target, ExtractEntry entry) {
        if (entry.isSpecial()) {
            SpecialEnchantUtil util = manager.getUtil();
            Map<SpecialEnchantment, Integer> specials = new LinkedHashMap<>(util.getEnchants(target));
            Integer lvl = specials.remove(entry.specialEnchant());
            if (lvl == null) {
                return null;
            }
            util.setEnchants(target, specials);
            return util.createSpecialBook(Map.of(entry.specialEnchant(), lvl));
        }

        Enchantment ench = entry.vanillaEnchant();
        ItemMeta meta = target.getItemMeta();
        if (meta == null) {
            return null;
        }
        int removedLevel = 0;
        if (target.getType() == Material.ENCHANTED_BOOK && meta instanceof EnchantmentStorageMeta storage) {
            removedLevel = storage.getStoredEnchantLevel(ench);
            if (removedLevel <= 0) {
                return null;
            }
            storage.removeStoredEnchant(ench);
            target.setItemMeta(storage);
        } else {
            removedLevel = meta.getEnchantLevel(ench);
            if (removedLevel <= 0) {
                return null;
            }
            meta.removeEnchant(ench);
            target.setItemMeta(meta);
        }

        ItemStack book = new ItemStack(Material.ENCHANTED_BOOK, 1);
        if (book.getItemMeta() instanceof EnchantmentStorageMeta bookMeta) {
            // ignoreLevelRestriction = true，完整保留突破原版上限等級（例：保護 VI）
            bookMeta.addStoredEnchant(ench, removedLevel, true);
            book.setItemMeta(bookMeta);
        }
        return book;
    }

    private ItemStack cleanupEmptyEnchantedBook(ItemStack target) {
        if (target.getType() != Material.ENCHANTED_BOOK) {
            return target;
        }
        boolean hasSpecial = !manager.getUtil().getEnchants(target).isEmpty();
        boolean hasVanilla = (target.getItemMeta() instanceof EnchantmentStorageMeta storage)
                && !storage.getStoredEnchants().isEmpty();
        if (!hasSpecial && !hasVanilla) {
            return new ItemStack(Material.BOOK, 1);
        }
        return target;
    }

    private List<ExtractEntry> collectEntries(ItemStack item) {
        List<ExtractEntry> list = new ArrayList<>();
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            Map<Enchantment, Integer> vanillaMap = (item.getType() == Material.ENCHANTED_BOOK
                    && meta instanceof EnchantmentStorageMeta storage)
                    ? storage.getStoredEnchants()
                    : meta.getEnchants();
            for (Map.Entry<Enchantment, Integer> e : vanillaMap.entrySet()) {
                Enchantment ench = e.getKey();
                int lvl = e.getValue();
                boolean isCurse = ench.equals(Enchantment.BINDING_CURSE) || ench.equals(Enchantment.VANISHING_CURSE);
                int cost = DisenchanterCalculator.vanillaExtractCost(lvl, ench.getMaxLevel(), isCurse);
                list.add(new ExtractEntry(false, ench, null, lvl, isCurse, cost));
            }
        }
        Map<SpecialEnchantment, Integer> specialMap = manager.getUtil().getEnchants(item);
        for (Map.Entry<SpecialEnchantment, Integer> e : specialMap.entrySet()) {
            SpecialEnchantment se = e.getKey();
            int cost = DisenchanterCalculator.specialExtractCost(se.isCurse());
            list.add(new ExtractEntry(true, null, se, e.getValue(), se.isCurse(), cost));
        }
        return list;
    }

    private ItemStack renderEntryIcon(ExtractEntry entry, int booksOwned, int playerLevel) {
        boolean canAfford = booksOwned >= 1 && playerLevel >= entry.xpCost();
        ItemStack icon = new ItemStack(entry.isCurse() ? Material.WITHER_ROSE : Material.ENCHANTED_BOOK, 1);
        ItemMeta meta = icon.getItemMeta();
        if (meta != null) {
            Component title;
            List<Component> lore = new ArrayList<>();
            if (entry.isSpecial()) {
                title = colorizeItemText(entry.specialEnchant().formatDisplayLine(entry.level()));
                lore.add(colorizeItemText(entry.isCurse() ? "&c類型：特殊負面詛咒" : "&d類型：SFU 特殊附魔"));
            } else {
                boolean overCap = entry.level() > entry.vanillaEnchant().getMaxLevel();
                NamedTextColor color = entry.isCurse()
                        ? NamedTextColor.RED
                        : (overCap ? NamedTextColor.LIGHT_PURPLE : NamedTextColor.AQUA);
                title = entry.vanillaEnchant().displayName(entry.level())
                        .color(color)
                        .decoration(TextDecoration.ITALIC, false);
                if (entry.isCurse()) {
                    lore.add(colorizeItemText("&c類型：原版負面詛咒"));
                } else if (overCap) {
                    lore.add(colorizeItemText("&d類型：突破上限原版附魔（保留等級）"));
                } else {
                    lore.add(colorizeItemText("&7類型：原版附魔"));
                }
            }
            lore.add(colorizeItemText("&8&m────────────────────"));
            lore.add(colorizeItemText("&f消耗普通書：" + (booksOwned >= 1 ? "&a1" : "&c1") + " &7（持有 " + booksOwned + "）"));
            lore.add(colorizeItemText("&a消耗經驗等級：" + (playerLevel >= entry.xpCost() ? "&a" : "&c") + entry.xpCost() + " 級"));
            lore.add(Component.empty());
            lore.add(colorizeItemText(canAfford ? "&e▸ 點擊將此附魔剝離至獨立附魔書" : "&c✖ 書本或經驗等級不足"));

            meta.displayName(title);
            meta.lore(lore);
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
            icon.setItemMeta(meta);
        }
        return icon;
    }

    private ItemStack resolveLockedItem() {
        if (lockedInventorySlot < 0) {
            return null;
        }
        ItemStack stack = viewer.getInventory().getItem(lockedInventorySlot);
        if (stack == null || stack.getType().isAir()) {
            lockedInventorySlot = -1;
            return null;
        }
        return stack;
    }

    private static int countPlainBooks(Player player) {
        int total = 0;
        for (ItemStack s : player.getInventory().getStorageContents()) {
            if (s != null && s.getType() == Material.BOOK && !s.hasItemMeta()) {
                total += s.getAmount();
            }
        }
        return total;
    }

    private static void consumePlainBooks(Player player, int amount) {
        int remaining = amount;
        ItemStack[] contents = player.getInventory().getStorageContents();
        for (int i = 0; i < contents.length && remaining > 0; i++) {
            ItemStack s = contents[i];
            if (s == null || s.getType() != Material.BOOK || s.hasItemMeta()) {
                continue;
            }
            int take = Math.min(remaining, s.getAmount());
            remaining -= take;
            if (s.getAmount() <= take) {
                contents[i] = null;
            } else {
                s.setAmount(s.getAmount() - take);
            }
        }
        player.getInventory().setStorageContents(contents);
    }

    private static void giveOrDrop(Player player, ItemStack item) {
        Map<Integer, ItemStack> overflow = player.getInventory().addItem(item);
        for (ItemStack left : overflow.values()) {
            player.getWorld().dropItemNaturally(player.getLocation(), left);
        }
    }

    private void fillBackground(Material mat) {
        ItemStack pane = createSimpleItem(mat, " ", List.of());
        for (int i = 0; i < inventory.getSize(); i++) {
            inventory.setItem(i, pane);
        }
    }

    private void refresh() {
        inventory.clear();
        setupItems();
    }

    private static ItemStack createSimpleItem(Material mat, String name, List<String> loreLines) {
        ItemStack stack = new ItemStack(mat, 1);
        ItemMeta meta = stack.getItemMeta();
        if (meta != null) {
            meta.displayName(colorizeItemText(name));
            if (loreLines != null && !loreLines.isEmpty()) {
                List<Component> lore = new ArrayList<>(loreLines.size());
                for (String line : loreLines) {
                    lore.add(colorizeItemText(line));
                }
                meta.lore(lore);
            }
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
            stack.setItemMeta(meta);
        }
        return stack;
    }
}
