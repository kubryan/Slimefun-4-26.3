package com.kubryan.sfutilitybridge.gui;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.elite.PersonalWorldTier;
import com.kubryan.sfutilitybridge.elite.PersonalWorldTierManager;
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
import java.util.Locale;

/**
 * 個人 5 階世界階級切換 GUI（27 格；基岩版自動分流原生表單）。
 */
public final class WorldTierMenu extends BaseMenu {

    private static final int[] TIER_SLOTS = {11, 12, 13, 14, 15};
    private static final int ELITE_CODEX_SLOT = 20;
    private static final int BACK_SLOT = 22;

    public WorldTierMenu(SFUtilityBridge plugin, Player viewer) {
        super(plugin, viewer, "gui.world-tier", "&6&l✦ 個人世界階級", 27);
    }

    @Override
    public void open() {
        var bedrock = plugin.getBedrockFormManager();
        if (bedrock != null && bedrock.isAvailableFor(viewer) && bedrock.openWorldTierForm(viewer)) {
            return;
        }
        super.open();
    }

    @Override
    protected void setupItems() {
        ItemStack bg = makeItem(Material.BLACK_STAINED_GLASS_PANE, " ", List.of());
        for (int i = 0; i < inventory.getSize(); i++) {
            inventory.setItem(i, bg);
        }

        var eliteMgr = plugin.getEliteManager();
        PersonalWorldTierManager tierMgr = (eliteMgr != null) ? eliteMgr.getPersonalTierManager() : null;
        if (tierMgr == null) {
            inventory.setItem(13, makeItem(Material.BARRIER, "&c世界階級系統尚未啟用", List.of()));
            inventory.setItem(BACK_SLOT, makeItem(Material.ARROW, "&f返回", List.of()));
            return;
        }

        tierMgr.evaluateAndUnlock(viewer);
        int selected = tierMgr.getSelectedTier(viewer.getUniqueId());
        int worldBase = eliteMgr.resolveWorldTier(viewer.getWorld());
        int effective = PersonalWorldTier.mergeEffectiveTier(selected, worldBase);

        for (PersonalWorldTier t : PersonalWorldTier.values()) {
            boolean unlocked = tierMgr.isUnlocked(viewer.getUniqueId(), t.getLevel());
            boolean isSelected = (t.getLevel() == selected);
            boolean isEffective = (t.getLevel() == effective);

            List<String> lore = new ArrayList<>();
            lore.add("&7敵對怪對你傷害：&c×" + String.format(Locale.ROOT, "%.2f", t.getIncomingMonsterDamageMult()));
            lore.add("&7詞綴稀有度加成：&d+" + String.format(Locale.ROOT, "%.2f", t.getRarityBiasBonus()));
            lore.add("&7凡品碎屑掉率加成：&e+" + Math.round(t.getExtraEssenceChance() * 100.0) + "%");
            lore.add("&8&m────────────────────");
            lore.add("&7解鎖條件：&f" + t.getUnlockHint());
            if (isEffective && worldBase > selected) {
                lore.add("&b▸ 目前所在世界基礎階級至少為 T" + worldBase);
            }
            lore.add("");
            if (isSelected) {
                lore.add("&a✔ 目前個人選擇中");
            } else if (unlocked) {
                lore.add("&e▸ 點擊切換至 " + t.getColoredName());
            } else {
                lore.add("&c🔒 尚未解鎖");
            }

            Material mat = unlocked ? t.getIcon() : Material.IRON_BARS;
            ItemStack item = makeItem(mat, t.getColoredName(), lore);
            if (isSelected) {
                ItemMeta meta = item.getItemMeta();
                if (meta != null) {
                    meta.setEnchantmentGlintOverride(true);
                    item.setItemMeta(meta);
                }
            }
            inventory.setItem(TIER_SLOTS[t.getLevel()], item);
        }

        inventory.setItem(ELITE_CODEX_SLOT, makeItem(
                Material.BOOK,
                "&c&l✦ 菁英怪詞條圖鑑",
                List.of("&7查看全部 " + com.kubryan.sfutilitybridge.elite.EliteAffix.values().length + " 種菁英詞條效果、反制技巧與互斥", "&e▸ 點擊開啟圖鑑")
        ));
        inventory.setItem(BACK_SLOT, makeItem(Material.ARROW, "&f返回總屬性總覽", List.of()));
    }

    @Override
    public void handleClick(InventoryClickEvent event) {
        int slot = event.getRawSlot();
        if (slot == BACK_SLOT) {
            playClickSound(viewer);
            new StatsOverviewMenu(plugin, viewer).open();
            return;
        }
        if (slot == ELITE_CODEX_SLOT) {
            playClickSound(viewer);
            new com.kubryan.sfutilitybridge.elite.EliteAffixCodexMenu(plugin, viewer).open();
            return;
        }
        var eliteMgr = plugin.getEliteManager();
        PersonalWorldTierManager tierMgr = (eliteMgr != null) ? eliteMgr.getPersonalTierManager() : null;
        if (tierMgr == null) {
            return;
        }
        for (int i = 0; i < TIER_SLOTS.length; i++) {
            if (slot == TIER_SLOTS[i]) {
                String err = tierMgr.selectTier(viewer, i);
                if (err != null) {
                    viewer.sendMessage(colorizeItemText("&c[世界階級] " + err));
                    viewer.playSound(viewer.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
                }
                inventory.clear();
                setupItems();
                return;
            }
        }
    }

    private static ItemStack makeItem(Material mat, String name, List<String> loreLines) {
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
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
            s.setItemMeta(meta);
        }
        return s;
    }
}
