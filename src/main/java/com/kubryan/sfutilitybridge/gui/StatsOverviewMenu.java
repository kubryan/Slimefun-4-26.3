package com.kubryan.sfutilitybridge.gui;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.affix.AffixData;
import com.kubryan.sfutilitybridge.affix.AffixManager;
import com.kubryan.sfutilitybridge.affix.AffixType;
import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Apotheosis 風格「角色總屬性加成總覽」GUI（Java 54 格；基岩版自動分流至原生表單）：
 * <ul>
 *     <li>頂部展示實際角色數值（生命／護甲／韌性／攻擊／移速／愛心縮放提醒）。</li>
 *     <li>中央 4 張分類卡彙總 6 部位「詞綴＋寶石」總加成與上限進度。</li>
 *     <li>下方鏡像展示目前穿戴的 6 件裝備。</li>
 * </ul>
 */
public final class StatsOverviewMenu extends BaseMenu {

    public static final AffixType[] DEFENSE_TYPES = {
            AffixType.VITALITY, AffixType.IRONCLAD, AffixType.TOUGH_SKIN, AffixType.KNOCKBACK_RESIST,
            AffixType.DODGE, AffixType.THORNS_AFFIX, AffixType.SHIELD_BASH, AffixType.AEGIS_WARD,
            AffixType.FIRE_WARD, AffixType.PROJECTILE_WARD, AffixType.BLAST_WARD,
            AffixType.REGEN_AURA, AffixType.DEBUFF_RESIST
    };
    public static final AffixType[] MELEE_TYPES = {
            AffixType.SHARP, AffixType.SWIFT_STRIKE, AffixType.CRIT_CHANCE, AffixType.LIFESTEAL,
            AffixType.EXECUTE, AffixType.CLEAVE, AffixType.ARMOR_PIERCE,
            AffixType.ATTACK_REACH, AffixType.BOSS_SLAYER, AffixType.FIRST_STRIKE, AffixType.SOUL_HARVEST
    };
    public static final AffixType[] RANGED_MOBILITY_TYPES = {
            AffixType.POWER_DRAW, AffixType.MULTISHOT_CHANCE, AffixType.SNIPER, AffixType.ARROW_VELOCITY,
            AffixType.STRIDE, AffixType.SWIM_SPEED, AffixType.STEP_HEIGHT, AffixType.JUMP_POWER,
            AffixType.OXYGEN_BONUS, AffixType.REACH_BOOST
    };
    public static final AffixType[] UTILITY_TYPES = {
            AffixType.HASTE_MINE, AffixType.EXP_HUNTER, AffixType.FORTUNE_TOUCH, AffixType.DURABLE_EDGE
    };

    private static final int HEAD_SLOT = 4;
    private static final int DEFENSE_SLOT = 19;
    private static final int MELEE_SLOT = 21;
    private static final int RANGED_SLOT = 23;
    private static final int UTILITY_SLOT = 25;
    private static final int[] EQUIP_SLOTS = {37, 38, 39, 40, 41, 42};
    private static final int PRINT_CHAT_SLOT = 45;
    private static final int SPECIAL_ENCHANT_SLOT = 46;
    private static final int WORLD_TIER_SLOT = 47;
    private static final int BACK_SLOT = 49;
    private static final int CLOSE_SLOT = 53;

    public StatsOverviewMenu(SFUtilityBridge plugin, Player viewer) {
        super(plugin, viewer, "gui.stats-overview", "&6&l✦ 角色總屬性加成總覽", 54);
    }

    @Override
    public void open() {
        var bedrock = plugin.getBedrockFormManager();
        if (bedrock != null && bedrock.isAvailableFor(viewer) && bedrock.openStatsOverviewForm(viewer)) {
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

        double maxHp = attrValue(viewer, Attribute.MAX_HEALTH, 20.0);
        double baseHp = attrBase(viewer, Attribute.MAX_HEALTH, 20.0);
        double armor = attrValue(viewer, Attribute.ARMOR, 0.0);
        double tough = attrValue(viewer, Attribute.ARMOR_TOUGHNESS, 0.0);
        double dmg = attrValue(viewer, Attribute.ATTACK_DAMAGE, 1.0);
        double speed = attrValue(viewer, Attribute.MOVEMENT_SPEED, 0.1);
        double kbRes = attrValue(viewer, Attribute.KNOCKBACK_RESISTANCE, 0.0);
        double reach = attrValue(viewer, Attribute.BLOCK_INTERACTION_RANGE, 4.5);

        List<String> headLore = new ArrayList<>();
        headLore.add("&c❤ 生命值：&f" + fmt(viewer.getHealth()) + " / " + fmt(maxHp) + " &8（基礎 " + fmt(baseHp) + "）");
        if (viewer.isHealthScaled()) {
            headLore.add("&e⚠ 愛心條已縮放顯示為 " + Math.round(viewer.getHealthScale() / 2.0) + " 顆心（實際上限為 " + fmt(maxHp) + "）");
        }
        headLore.add("&b🛡 護甲：&f" + fmt(armor) + " &8| &9韌性：&f" + fmt(tough));
        headLore.add("&c⚔ 近戰攻擊：&f" + fmt(dmg) + " &8| &7抗擊退：&f" + Math.round(kbRes * 100.0) + "%");
        headLore.add("&a⚡ 移動速度：&f" + String.format(Locale.ROOT, "%.3f", speed) + " &8| &e交互距離：&f" + fmt(reach));
        if (plugin.getEliteManager() != null) {
            var tier = plugin.getEliteManager().getPersonalTierManager().getEffectiveTierEnum(viewer);
            headLore.add("&6✦ 世界階級：&f" + tier.getColoredName()
                    + " &8（怪傷 ×" + String.format(Locale.ROOT, "%.2f", tier.getIncomingMonsterDamageMult())
                    + "｜稀有度 +" + String.format(Locale.ROOT, "%.2f", tier.getRarityBiasBonus()) + "）");
        }
        headLore.add("&8▸ 上述為整合原版、技能與詞綴後的「最終實際數值」");
        inventory.setItem(HEAD_SLOT, makeHead(viewer, "&e&l" + viewer.getName() + " 的實際屬性", headLore));

        AffixManager affixMgr = plugin.getAffixManager();
        Map<AffixType, Double> totals = (affixMgr != null && affixMgr.getConfig().isEnabled())
                ? affixMgr.getAttributeManager().computeEquippedAffixTotals(viewer)
                : Map.of();

        inventory.setItem(DEFENSE_SLOT, makeItem(
                Material.IRON_CHESTPLATE,
                "&b&l生存與防禦加成",
                buildGroupLore(affixMgr, totals, DEFENSE_TYPES)
        ));
        inventory.setItem(MELEE_SLOT, makeItem(
                Material.DIAMOND_SWORD,
                "&c&l近戰與輸出加成",
                buildGroupLore(affixMgr, totals, MELEE_TYPES)
        ));
        inventory.setItem(RANGED_SLOT, makeItem(
                Material.BOW,
                "&a&l遠程與機動加成",
                buildGroupLore(affixMgr, totals, RANGED_MOBILITY_TYPES)
        ));
        inventory.setItem(UTILITY_SLOT, makeItem(
                Material.DIAMOND_PICKAXE,
                "&e&l採掘與資源加成",
                buildGroupLore(affixMgr, totals, UTILITY_TYPES)
        ));

        // 鏡像顯示 6 件穿戴裝備
        var inv = viewer.getInventory();
        String[] labels = {"主手", "副手", "頭盔", "胸甲", "護腿", "靴子"};
        ItemStack[] gear = {
                inv.getItemInMainHand(), inv.getItemInOffHand(),
                inv.getHelmet(), inv.getChestplate(), inv.getLeggings(), inv.getBoots()
        };
        for (int i = 0; i < EQUIP_SLOTS.length; i++) {
            ItemStack s = gear[i];
            if (s == null || s.getType().isAir()) {
                inventory.setItem(EQUIP_SLOTS[i], makeItem(
                        Material.GRAY_STAINED_GLASS_PANE,
                        "&7" + labels[i] + "：&8空",
                        List.of()
                ));
                continue;
            }
            ItemStack preview = s.clone();
            preview.setAmount(1);
            if (affixMgr != null) {
                AffixData data = affixMgr.getCodec().read(s);
                if (data != null && !data.isEmpty()) {
                    ItemMeta pm = preview.getItemMeta();
                    if (pm != null) {
                        List<Component> lore = pm.lore() != null ? new ArrayList<>(pm.lore()) : new ArrayList<>();
                        lore.add(Component.empty());
                        lore.add(colorizeItemText("&8部位：&f" + labels[i] + " &8| 品質：" + data.rarity().getColoredName()));
                        pm.lore(lore);
                        preview.setItemMeta(pm);
                    }
                }
            }
            inventory.setItem(EQUIP_SLOTS[i], preview);
        }

        inventory.setItem(PRINT_CHAT_SLOT, makeItem(Material.PAPER, "&e輸出文字版至聊天室", List.of("&7方便複製或截圖核對數值")));
        inventory.setItem(SPECIAL_ENCHANT_SLOT, buildActiveSpecialEnchantsCard(plugin, viewer));
        inventory.setItem(WORLD_TIER_SLOT, makeItem(Material.NETHER_STAR, "&6&l切換個人世界階級", List.of("&7查看 5 階解鎖進度與切換難度／掉落加成")));
        inventory.setItem(BACK_SLOT, makeItem(Material.ARROW, "&f返回個人資訊", List.of()));
        inventory.setItem(CLOSE_SLOT, makeItem(Material.BARRIER, "&c關閉", List.of()));
    }

    @Override
    public void handleClick(InventoryClickEvent event) {
        int slot = event.getRawSlot();
        if (slot == CLOSE_SLOT) {
            playClickSound(viewer);
            viewer.closeInventory();
        } else if (slot == BACK_SLOT) {
            playClickSound(viewer);
            new PlayerInfoMenu(plugin, viewer).open();
        } else if (slot == PRINT_CHAT_SLOT) {
            playClickSound(viewer);
            viewer.closeInventory();
            sendChatSummary(plugin, viewer);
        } else if (slot == SPECIAL_ENCHANT_SLOT) {
            playClickSound(viewer);
            new com.kubryan.sfutilitybridge.enchant.SpecialEnchantCodexMenu(plugin, viewer).open();
        } else if (slot == WORLD_TIER_SLOT) {
            playClickSound(viewer);
            new WorldTierMenu(plugin, viewer).open();
        }
    }

    public static void sendChatSummary(SFUtilityBridge plugin, Player player) {
        double maxHp = attrValue(player, Attribute.MAX_HEALTH, 20.0);
        double baseHp = attrBase(player, Attribute.MAX_HEALTH, 20.0);
        double armor = attrValue(player, Attribute.ARMOR, 0.0);
        double tough = attrValue(player, Attribute.ARMOR_TOUGHNESS, 0.0);
        double dmg = attrValue(player, Attribute.ATTACK_DAMAGE, 1.0);

        player.sendMessage(colorizeItemText("&6&l=== 角色實際屬性明細 ==="));
        player.sendMessage(colorizeItemText(
                "&c❤ 生命值：&f" + fmt(player.getHealth()) + " / " + fmt(maxHp)
                        + " &8（基礎 " + fmt(baseHp) + "）"
        ));
        if (player.isHealthScaled()) {
            player.sendMessage(colorizeItemText(
                    "&e⚠ 愛心條已由其他系統縮放為 &f" + Math.round(player.getHealthScale() / 2.0)
                            + " 顆心&e（實際血量上限仍為 &f" + fmt(maxHp) + "&e）"
            ));
        }
        player.sendMessage(colorizeItemText(
                "&b🛡 護甲：&f" + fmt(armor) + " &8| &9韌性：&f" + fmt(tough) + " &8| &c攻擊：&f" + fmt(dmg)
        ));

        AffixManager affixMgr = plugin.getAffixManager();
        if (affixMgr != null && affixMgr.getConfig().isEnabled()) {
            Map<AffixType, Double> totals = affixMgr.getAttributeManager().computeEquippedAffixTotals(player);
            if (totals.isEmpty()) {
                player.sendMessage(colorizeItemText("&7▸ 目前穿戴裝備無詞綴加成。"));
            } else {
                player.sendMessage(colorizeItemText("&d&l▸ 穿戴詞綴＋寶石總加成："));
                for (Map.Entry<AffixType, Double> entry : totals.entrySet()) {
                    AffixType type = entry.getKey();
                    double val = entry.getValue();
                    if (val <= 0.0) {
                        continue;
                    }
                    double cap = affixMgr.getConfig().getCap(type.getCapKey(), Double.MAX_VALUE);
                    String capNote = (val >= cap - 1e-6) ? " &8[已達上限]" : "";
                    player.sendMessage(colorizeItemText(
                            "  &7• &f" + type.getDisplayName() + " &a" + type.formatValueText(val) + capNote
                    ));
                }
            }
        }
        var sem = plugin.getSpecialEnchantManager();
        if (sem != null && sem.isFeatureEnabled()) {
            var activeEnchants = sem.getUtil().collectEquippedSpecialEnchants(player);
            if (!activeEnchants.isEmpty()) {
                player.sendMessage(colorizeItemText("&d&l▸ 穿戴中生效的特殊附魔："));
                for (var e : activeEnchants.entrySet()) {
                    player.sendMessage(colorizeItemText("  &7• " + e.getKey().formatDisplayLine(e.getValue())));
                }
            }
        }
    }

    private static ItemStack buildActiveSpecialEnchantsCard(SFUtilityBridge plugin, Player player) {
        var sem = plugin.getSpecialEnchantManager();
        List<String> lore = new ArrayList<>();
        if (sem == null || !sem.isFeatureEnabled()) {
            lore.add("&7特殊附魔系統目前已停用");
        } else {
            var active = sem.getUtil().collectEquippedSpecialEnchants(player);
            if (active.isEmpty()) {
                lore.add("&7目前穿戴的 6 部位無生效中的特殊附魔");
            } else {
                for (var e : active.entrySet()) {
                    lore.add("&7• " + e.getKey().formatDisplayLine(e.getValue()));
                }
            }
        }
        lore.add("");
        lore.add("&e▸ 點擊開啟完整「特殊附魔圖鑑」");
        return makeItem(Material.ENCHANTED_BOOK, "&d&l生效中的特殊附魔", lore);
    }

    public static List<String> buildGroupLore(AffixManager affixMgr, Map<AffixType, Double> totals, AffixType[] types) {
        List<String> lines = new ArrayList<>(types.length + 1);
        boolean anyActive = false;
        for (AffixType type : types) {
            double val = totals.getOrDefault(type, 0.0);
            double cap = (affixMgr != null) ? affixMgr.getConfig().getCap(type.getCapKey(), 100.0) : 100.0;
            if (val > 0.0) {
                anyActive = true;
                String suffix = type.isPercentage() ? "%" : "";
                String capped = (val >= cap - 1e-6) ? " &6[滿]" : "";
                lines.add("&a• &f" + type.getDisplayName() + " &a+" + fmt(val) + suffix + " &8/ " + fmt(cap) + suffix + capped);
            } else {
                lines.add("&8• " + type.getDisplayName() + "：0");
            }
        }
        if (!anyActive) {
            lines.add(0, "&7目前無此類詞綴加成");
        }
        return lines;
    }

    private static double attrValue(Player p, Attribute attr, double fallback) {
        AttributeInstance inst = p.getAttribute(attr);
        return (inst != null) ? inst.getValue() : fallback;
    }

    private static double attrBase(Player p, Attribute attr, double fallback) {
        AttributeInstance inst = p.getAttribute(attr);
        return (inst != null) ? inst.getBaseValue() : fallback;
    }

    private static String fmt(double val) {
        return String.format(Locale.ROOT, "%.1f", val);
    }

    private static ItemStack makeHead(Player player, String name, List<String> loreLines) {
        ItemStack head = new ItemStack(Material.PLAYER_HEAD, 1);
        if (head.getItemMeta() instanceof SkullMeta meta) {
            meta.setOwningPlayer(player);
            meta.displayName(colorizeItemText(name));
            List<Component> lore = new ArrayList<>(loreLines.size());
            for (String l : loreLines) {
                lore.add(colorizeItemText(l));
            }
            meta.lore(lore);
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
            head.setItemMeta(meta);
        }
        return head;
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
