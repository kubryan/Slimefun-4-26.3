package com.kubryan.sfutilitybridge.apotheosis;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.enchant.SpecialEnchantManager;
import com.kubryan.sfutilitybridge.enchant.SpecialEnchantUtil;
import com.kubryan.sfutilitybridge.enchant.SpecialEnchantment;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.enchantments.EnchantmentOffer;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.enchantment.EnchantItemEvent;
import org.bukkit.event.enchantment.PrepareItemEnchantEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 附魔台屬性化服務（Phase C-1）：
 * <ul>
 *     <li>蹲下＋右鍵附魔台：開啟三屬性明細 GUI 或基岩版原生表單。</li>
 *     <li>普通右鍵附魔台：開啟原版附魔台並於 ActionBar 顯示三屬性摘要。</li>
 *     <li>力量 ≥ 30 解鎖 31–50 級附魔選項並讓特殊附魔進池；奧秘提高特殊附魔機率；穩定抵銷詛咒。</li>
 * </ul>
 */
public final class EnchantingStatsService implements Listener {

    private final SFUtilityBridge plugin;
    private final ApotheosisConfig config;

    public EnchantingStatsService(SFUtilityBridge plugin, ApotheosisConfig config) {
        this.plugin = plugin;
        this.config = config;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onEnchantTableInteract(PlayerInteractEvent event) {
        if (!config.isEnchantingStatsEnabled()) {
            return;
        }
        if (event.getAction() != Action.RIGHT_CLICK_BLOCK || event.getHand() != EquipmentSlot.HAND) {
            return;
        }
        Block block = event.getClickedBlock();
        if (block == null || block.getType() != Material.ENCHANTING_TABLE) {
            return;
        }
        Player player = event.getPlayer();
        EnchantingTableStats stats = EnchantingTableStats.scanAround(block, config.getEnchantingMaxPower());

        if (player.isSneaking() && player.getInventory().getItemInMainHand().getType().isAir()) {
            event.setCancelled(true);
            openStatsMenu(player, stats);
            return;
        }

        // 普通右鍵：維持原版附魔台介面，同時送出 ActionBar 三屬性摘要
        player.sendActionBar(BaseMenu.colorizeItemText(
                "&b✦ 力量 &f" + stats.power() + "/" + stats.maxPower()
                        + " &8| &d奧秘 &f" + stats.arcana() + "%"
                        + " &8| &a穩定 &f" + stats.stability() + "%"
                        + (stats.unlocksSpecialEnchants(config.getEnchantingSpecialUnlockPower()) ? " &6[特殊附魔已解鎖]" : "")
        ));
    }

    public void openStatsMenu(Player player, EnchantingTableStats stats) {
        if (plugin.getBedrockFormManager() != null && plugin.getBedrockFormManager().isAvailableFor(player)) {
            if (plugin.getBedrockFormManager().openEnchantingStatsForm(player, stats)) {
                return;
            }
        }
        new EnchantingStatsGui(plugin, player, stats, config).open();
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPrepareEnchant(PrepareItemEnchantEvent event) {
        if (!config.isEnchantingStatsEnabled()) {
            return;
        }
        EnchantingTableStats stats = EnchantingTableStats.scanAround(
                event.getEnchantBlock(),
                config.getEnchantingMaxPower()
        );
        if (stats.power() <= 30) {
            return;
        }
        EnchantmentOffer[] offers = event.getOffers();
        int cap = stats.effectiveLevelCap();
        // 依力量比例放大第 2、3 格附魔需求等級（最高達 50 級）
        if (offers.length >= 2 && offers[1] != null) {
            int midCost = Math.min(cap - 2, Math.max(offers[1].getCost(), (int) Math.round(cap * 0.72)));
            offers[1].setCost(Math.max(1, midCost));
        }
        if (offers.length >= 3 && offers[2] != null) {
            offers[2].setCost(cap);
        }
    }

    @EventHandler(priority = EventPriority.NORMAL, ignoreCancelled = true)
    public void onEnchantItem(EnchantItemEvent event) {
        if (!config.isEnchantingStatsEnabled()) {
            return;
        }
        EnchantingTableStats stats = EnchantingTableStats.scanAround(
                event.getEnchantBlock(),
                config.getEnchantingMaxPower()
        );

        // 1. 穩定屬性抵銷原版負面詛咒
        double survive = stats.curseSurvivalFactor();
        if (survive < 1.0) {
            event.getEnchantsToAdd().entrySet().removeIf(entry -> {
                Enchantment ench = entry.getKey();
                boolean isCurse = ench.equals(Enchantment.BINDING_CURSE) || ench.equals(Enchantment.VANISHING_CURSE);
                return isCurse && ThreadLocalRandom.current().nextDouble() >= survive;
            });
        }

        // 2. 高力量＋奧秘：突破原版上限 +1（僅限力量 ≥ tableMinPower、花費 ≥ tableMinCost、原版上限 ≥ 2 的附魔）
        boolean overCapTriggered = false;
        if (config.isOverCapEnabled()) {
            double overChance = OverCapEnchantCalculator.computeTableOverCapChance(
                    stats.power(),
                    event.getExpLevelCost(),
                    stats.arcana(),
                    config.getOverCapTableMinPower(),
                    config.getOverCapTableMinCost(),
                    config.getOverCapTableBaseChance(),
                    config.getOverCapTableMaxChance()
            );
            if (overChance > 0.0 && ThreadLocalRandom.current().nextDouble() < overChance) {
                List<Map.Entry<Enchantment, Integer>> overCandidates = new ArrayList<>();
                for (Map.Entry<Enchantment, Integer> e : event.getEnchantsToAdd().entrySet()) {
                    int vanillaMax = e.getKey().getMaxLevel();
                    int effectiveMax = OverCapEnchantCalculator.effectiveMaxLevel(
                            vanillaMax,
                            config.getOverCapExtraLevels(),
                            config.getOverCapHardMaxLevel()
                    );
                    int tableCap = OverCapEnchantCalculator.tableBreakCapMaxLevel(vanillaMax, effectiveMax);
                    if (vanillaMax >= 2 && e.getValue() >= vanillaMax && e.getValue() < tableCap) {
                        overCandidates.add(e);
                    }
                }
                if (!overCandidates.isEmpty()) {
                    Map.Entry<Enchantment, Integer> chosen = overCandidates.get(
                            ThreadLocalRandom.current().nextInt(overCandidates.size())
                    );
                    int newLevel = chosen.getValue() + 1;
                    chosen.setValue(newLevel);
                    overCapTriggered = true;
                    event.getEnchanter().sendMessage(BaseMenu.colorizeItemText(
                            "&d[附魔台] 高能共鳴！&e附魔突破原版上限（+" + (newLevel - chosen.getKey().getMaxLevel())
                                    + " 級），可在鐵砧進一步向上合成。"
                    ));
                }
            }
        }

        // 2b. 高力量＋奧秘：小機率讓既有未滿等原版附魔 +1 級（不超過原版上限）
        if (!overCapTriggered && stats.power() >= 36 && event.getExpLevelCost() >= 30
                && ThreadLocalRandom.current().nextDouble() < (stats.arcana() / 200.0)) {
            for (Map.Entry<Enchantment, Integer> e : event.getEnchantsToAdd().entrySet()) {
                if (e.getValue() < e.getKey().getMaxLevel()) {
                    e.setValue(e.getValue() + 1);
                    break;
                }
            }
        }

        // 2c. 附魔台自然覺醒詞綴（無詞綴裝備依力量／奧秘機率直接賦予詞綴）
        var affixMgr = plugin.getAffixManager();
        if (affixMgr != null && affixMgr.getConfig().isEnabled()) {
            ItemStack targetItem = event.getItem();
            var equipCat = com.kubryan.sfutilitybridge.affix.EquipCategory.classify(
                    targetItem, affixMgr.getConfig().getSlimefunWhitelist()
            );
            if (equipCat != null && affixMgr.getCodec().read(targetItem) == null) {
                double awakenChance = com.kubryan.sfutilitybridge.affix.AffixSourceListener.computeEnchantAwakenChance(
                        stats.power(),
                        stats.arcana(),
                        affixMgr.getConfig().getSourceEnchantTableChance(),
                        affixMgr.getConfig().getSourceEnchantTableMaxChance()
                );
                if (awakenChance > 0.0 && ThreadLocalRandom.current().nextDouble() < awakenChance) {
                    int worldTier = (plugin.getEliteManager() != null)
                            ? plugin.getEliteManager().resolveEffectiveTier(event.getEnchanter())
                            : 0;
                    double tierBias = com.kubryan.sfutilitybridge.elite.PersonalWorldTier.fromLevel(worldTier).getRarityBiasBonus();
                    double bias = 0.9 + (stats.arcana() / 100.0) + tierBias;
                    long seed = ThreadLocalRandom.current().nextLong();
                    Player enchanter = event.getEnchanter();
                    plugin.getServer().getScheduler().runTask(plugin, () -> {
                        if (affixMgr.getCodec().read(targetItem) != null) {
                            return;
                        }
                        var data = com.kubryan.sfutilitybridge.affix.AffixItemCodec.rollDeterministic(
                                seed, equipCat, targetItem.getType(), affixMgr.getConfig(), bias, worldTier
                        );
                        affixMgr.getCodec().write(targetItem, data);
                        affixMgr.syncItemAttributesAndLore(targetItem);
                        enchanter.sendMessage(BaseMenu.colorizeItemText(
                                "&d[附魔台] 詞綴覺醒！裝備額外獲得 " + data.rarity().getColoredName() + " &d品質詞綴！"
                        ));
                    });
                }
            }
        }

        // 3. 力量達門檻：依奧秘機率額外賦予一條無衝突的特殊附魔
        SpecialEnchantManager sem = plugin.getSpecialEnchantManager();
        if (sem == null || !stats.unlocksSpecialEnchants(config.getEnchantingSpecialUnlockPower())) {
            return;
        }
        double specialChance = stats.specialEnchantBonusChance(config.getEnchantingSpecialUnlockPower());
        if (ThreadLocalRandom.current().nextDouble() >= specialChance) {
            return;
        }

        ItemStack item = event.getItem();
        SpecialEnchantUtil util = sem.getUtil();
        Map<SpecialEnchantment, Integer> existing = new LinkedHashMap<>(util.getEnchants(item));

        List<SpecialEnchantment> candidates = new ArrayList<>();
        for (SpecialEnchantment se : SpecialEnchantment.values()) {
            if (se.isCurse() && ThreadLocalRandom.current().nextDouble() >= survive) {
                continue;
            }
            if (!se.canApplyTo(item)) {
                continue;
            }
            if (util.hasConflict(item, se, existing)) {
                continue;
            }
            boolean conflictsWithPending = event.getEnchantsToAdd().keySet().stream()
                    .anyMatch(se::conflictsWithVanilla);
            if (!conflictsWithPending) {
                candidates.add(se);
            }
        }
        if (candidates.isEmpty()) {
            return;
        }

        Collections.shuffle(candidates, ThreadLocalRandom.current());
        SpecialEnchantment chosen = candidates.get(0);
        int level = (stats.arcana() >= 60 && chosen.getMaxLevel() >= 2 && ThreadLocalRandom.current().nextDouble() < 0.35)
                ? 2
                : 1;
        existing.put(chosen, Math.max(existing.getOrDefault(chosen, 0), level));

        // 延後 1 tick 寫入，確保原版附魔已套用到物品上
        Player enchanter = event.getEnchanter();
        plugin.getServer().getScheduler().runTask(plugin, () -> {
            util.setEnchants(item, existing);
            enchanter.sendMessage(BaseMenu.colorizeItemText(
                    "&d[附魔台] 奧秘共鳴觸發！額外獲得特殊附魔：" + chosen.formatDisplayLine(level)
            ));
        });
    }

    private static final class EnchantingStatsGui extends BaseMenu {

        private final EnchantingTableStats stats;
        private final ApotheosisConfig config;

        EnchantingStatsGui(SFUtilityBridge plugin, Player viewer, EnchantingTableStats stats, ApotheosisConfig config) {
            super(plugin, viewer, "gui.enchanting-stats", "&5&l✦ 附魔台三屬性明細", 27);
            this.stats = stats;
            this.config = config;
        }

        @Override
        protected void setupItems() {
            ItemStack bg = makeItem(Material.BLACK_STAINED_GLASS_PANE, " ", List.of());
            for (int i = 0; i < inventory.getSize(); i++) {
                inventory.setItem(i, bg);
            }

            inventory.setItem(11, makeItem(
                    Material.BOOKSHELF,
                    "&b&l力量（Eterna）：&f" + stats.power() + " / " + stats.maxPower(),
                    List.of(
                            "&7來源：書架 (+2)、雕紋書架 (+2.5)、講台 (+1.5)",
                            "&7偵測數量：&f" + stats.bookshelfCount() + " 個",
                            "&e▸ 目前等級上限：&f" + stats.effectiveLevelCap() + " 級",
                            config.isOverCapEnabled() && stats.power() >= config.getOverCapTableMinPower()
                                    ? "&d✦ 已達超上限共鳴門檻（可突破原版 +1 級；鐵砧最高 +" + config.getOverCapExtraLevels() + " / 硬上限 " + config.getOverCapHardMaxLevel() + "）"
                                    : "&7▸ 力量達 " + config.getOverCapTableMinPower() + " 且花費 ≥ " + config.getOverCapTableMinCost() + " 級可機率突破原版上限",
                            stats.unlocksSpecialEnchants(config.getEnchantingSpecialUnlockPower())
                                    ? "&a✔ 已達門檻，特殊附魔已進入附魔池"
                                    : "&c✖ 力量達 " + config.getEnchantingSpecialUnlockPower() + " 即可解鎖特殊附魔進池"
                    )
            ));

            int bonusPct = (int) Math.round(stats.specialEnchantBonusChance(config.getEnchantingSpecialUnlockPower()) * 100.0);
            inventory.setItem(13, makeItem(
                    Material.AMETHYST_CLUSTER,
                    "&d&l奧秘（Arcana）：&f" + stats.arcana() + "%",
                    List.of(
                            "&7來源：蠟燭 (+2.5)、紫水晶塊 (+2)、紫水晶簇 (+4)、頭顱 (+6~12)",
                            "&7偵測數量：&f" + stats.arcanaBlockCount() + " 個",
                            "&e▸ 特殊附魔額外觸發率：&f" + bonusPct + "%"
                    )
            ));

            inventory.setItem(15, makeItem(
                    Material.CRYING_OBSIDIAN,
                    "&a&l穩定（Stability）：&f" + stats.stability() + "%",
                    List.of(
                            "&7來源：黑曜石 (+3)、哭泣黑曜石 (+5)、獄髓塊 (+15)",
                            "&7偵測數量：&f" + stats.stabilityBlockCount() + " 個",
                            "&e▸ 負面詛咒抵銷率：&f" + stats.stability() + "%"
                    )
            ));

            inventory.setItem(20, makeItem(
                    Material.BOOK,
                    "&d&l✦ 特殊附魔圖鑑",
                    List.of("&7查看全部 " + SpecialEnchantment.values().length + " 種特殊附魔效果、互斥與部位", "&e▸ 點擊開啟圖鑑")
            ));
            inventory.setItem(22, makeItem(Material.BARRIER, "&c關閉明細", List.of("&7普通右鍵附魔台即可進行附魔")));
        }

        @Override
        public void handleClick(InventoryClickEvent event) {
            int slot = event.getRawSlot();
            if (slot == 20) {
                playClickSound(viewer);
                new com.kubryan.sfutilitybridge.enchant.SpecialEnchantCodexMenu(plugin, viewer).open();
            } else if (slot == 22) {
                viewer.closeInventory();
            }
        }

        private static ItemStack makeItem(Material mat, String name, List<String> loreLines) {
            ItemStack s = new ItemStack(mat, 1);
            var meta = s.getItemMeta();
            if (meta != null) {
                meta.displayName(colorizeItemText(name));
                if (!loreLines.isEmpty()) {
                    List<Component> comps = new ArrayList<>(loreLines.size());
                    for (String line : loreLines) {
                        comps.add(colorizeItemText(line));
                    }
                    meta.lore(comps);
                }
                meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
                s.setItemMeta(meta);
            }
            return s;
        }
    }
}
