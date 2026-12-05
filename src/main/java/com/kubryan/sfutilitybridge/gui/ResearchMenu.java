package com.kubryan.sfutilitybridge.gui;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import io.github.thebusybiscuit.slimefun4.api.items.SlimefunItem;
import io.github.thebusybiscuit.slimefun4.api.player.PlayerProfile;
import io.github.thebusybiscuit.slimefun4.api.researches.Research;
import io.github.thebusybiscuit.slimefun4.implementation.Slimefun;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

public class ResearchMenu extends BaseMenu {

    private static final String MENU_PATH = "gui.research-menu";
    private static final int PAGE_SIZE = 36;

    private final int page;
    private final boolean onlyUnlockable;
    private final Set<String> pendingUnlocks = new HashSet<>();
    private PlayerProfile cachedProfile;

    public ResearchMenu(SFUtilityBridge plugin, Player viewer) {
        this(plugin, viewer, 0, false);
    }

    public ResearchMenu(SFUtilityBridge plugin, Player viewer, int page) {
        this(plugin, viewer, page, false);
    }

    public ResearchMenu(SFUtilityBridge plugin, Player viewer, int page, boolean onlyUnlockable) {
        super(plugin, viewer, MENU_PATH, "&8&lSFUtilityBridge &7| &d科技研究助手", 54);
        this.page = Math.max(0, page);
        this.onlyUnlockable = onlyUnlockable;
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
        ConfigurationSection itemsSection = plugin.getConfig().getConfigurationSection(MENU_PATH + ".items");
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

        List<Research> displayList = onlyUnlockable ? unlockableList : lockedList;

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
                new ResearchMenu(plugin, player, Math.max(0, page - 1), onlyUnlockable).open();
            }
            case "next-page" -> {
                playClickSound(player);
                new ResearchMenu(plugin, player, page + 1, onlyUnlockable).open();
            }
            case "toggle-unlockable-filter" -> {
                boolean nextFilter = !onlyUnlockable;
                playToggleSound(player, nextFilter);
                new ResearchMenu(plugin, player, 0, nextFilter).open();
            }
            case "refresh-research" -> {
                playClickSound(player);
                new ResearchMenu(plugin, player, page, onlyUnlockable).open();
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

        if (!Slimefun.getRegistry().isResearchingEnabled()) {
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
            new ResearchMenu(plugin, player, page, onlyUnlockable).open();
            return;
        }

        if (cachedProfile != null && cachedProfile.hasUnlocked(target)) {
            pendingUnlocks.remove(keyStr);
            playErrorSound(player);
            new ResearchMenu(plugin, player, page, onlyUnlockable).open();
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
                new ResearchMenu(plugin, player, page, onlyUnlockable).open();
            }
        }, 1L);
    }
}