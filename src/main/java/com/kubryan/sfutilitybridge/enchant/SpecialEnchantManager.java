package com.kubryan.sfutilitybridge.enchant;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import com.kubryan.sfutilitybridge.storage.StorageNetworkManager;
import io.github.thebusybiscuit.slimefun4.api.events.PlayerRightClickEvent;
import io.github.thebusybiscuit.slimefun4.api.items.ItemGroup;
import io.github.thebusybiscuit.slimefun4.api.items.SlimefunItem;
import io.github.thebusybiscuit.slimefun4.api.items.SlimefunItemStack;
import io.github.thebusybiscuit.slimefun4.api.recipes.RecipeType;
import io.github.thebusybiscuit.slimefun4.core.handlers.ItemUseHandler;
import io.github.thebusybiscuit.slimefun4.implementation.SlimefunItems;
import io.github.thebusybiscuit.slimefun4.libraries.dough.items.CustomItemStack;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.PluginManager;

import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 特殊附魔系統總控管理器（含 Slimefun 初階／高階附魔卷軸註冊與抽取邏輯）。
 */
public final class SpecialEnchantManager {

    public static final String BASIC_SCROLL_ID = "SFU_ENCHANT_SCROLL_BASIC";
    public static final String ADVANCED_SCROLL_ID = "SFU_ENCHANT_SCROLL_ADVANCED";

    private final SFUtilityBridge plugin;
    private final SpecialEnchantUtil util;
    private final SpecialEnchantAnvilListener anvilListener;
    private final SpecialEnchantEffectListener effectListener;

    private boolean enabled;
    private double basicCurseChance;
    private double advancedCurseChance;

    public SpecialEnchantManager(SFUtilityBridge plugin) {
        this.plugin = plugin;
        this.util = new SpecialEnchantUtil(plugin);
        this.anvilListener = new SpecialEnchantAnvilListener(plugin, util);
        this.effectListener = new SpecialEnchantEffectListener(plugin, util);
        reload();
    }

    public void reload() {
        this.enabled = plugin.getConfig().getBoolean("special-enchantments.enabled", true);
        this.basicCurseChance = Math.clamp(plugin.getConfig().getDouble("special-enchantments.basic-curse-chance", 0.16), 0.0, 0.5);
        this.advancedCurseChance = Math.clamp(plugin.getConfig().getDouble("special-enchantments.advanced-curse-chance", 0.03), 0.0, 0.5);
    }

    public boolean isFeatureEnabled() {
        return enabled;
    }

    public SpecialEnchantUtil getUtil() {
        return util;
    }

    public void registerListeners(PluginManager pm) {
        pm.registerEvents(anvilListener, plugin);
        pm.registerEvents(effectListener, plugin);
    }

    public void start() {
        effectListener.start();
    }

    public void shutdown() {
        effectListener.shutdown();
    }

    /**
     * 向 Slimefun4 註冊「神秘附魔卷軸」分類與初階／高階附魔卷軸。
     */
    public void registerSlimefunItems() {
        int tier = plugin.getConfig().getInt("special-enchantments.guide-tier", -93);
        ItemGroup group = new ItemGroup(
                new NamespacedKey(plugin, "sfu_special_enchants"),
                new CustomItemStack(
                        Material.ENCHANTED_BOOK,
                        "&d&lSFU 特殊附魔卷軸",
                        "",
                        "&7合成附魔卷軸並右鍵開啟",
                        "&7隨機獲得 13 種原創特殊附魔書！"
                ),
                tier
        );

        SlimefunItemStack basicStack = new SlimefunItemStack(
                BASIC_SCROLL_ID,
                Material.PAPER,
                "&b&l初階附魔卷軸",
                "",
                "&7右鍵開啟隨機獲得 1 本「特殊附魔書」",
                "&7等級以 &fI 級 &7為主（小機率 &eII 級&7）",
                "&8（有機率抽到紅字負面詛咒附魔）",
                "",
                "&e▸ 右鍵立即開啟抽獎"
        );

        ItemStack[] basicRecipe = new ItemStack[]{
                null, new ItemStack(Material.AMETHYST_SHARD), null,
                new ItemStack(Material.LAPIS_LAZULI), new ItemStack(Material.BOOK), new ItemStack(Material.LAPIS_LAZULI),
                null, SlimefunItems.MAGIC_LUMP_2, null
        };

        SlimefunItem basicScroll = new SlimefunItem(group, basicStack, RecipeType.MAGIC_WORKBENCH, basicRecipe) {
            @Override
            public void preRegister() {
                addItemHandler((ItemUseHandler) event -> handleScrollUse(event, false));
            }
        };
        basicScroll.register(plugin);

        SlimefunItemStack advancedStack = new SlimefunItemStack(
                ADVANCED_SCROLL_ID,
                Material.GLOBE_BANNER_PATTERN,
                "&d&l高階附魔卷軸",
                "",
                "&7右鍵開啟隨機獲得 1 本「特殊附魔書」",
                "&a大幅提升 &eII～III 級 &a高階附魔機率！",
                "&a並大幅降低抽到負面詛咒的機率",
                "",
                "&e▸ 右鍵立即開啟抽獎"
        );

        ItemStack[] advancedRecipe = new ItemStack[]{
                null, new ItemStack(Material.DIAMOND), null,
                SlimefunItems.ENDER_LUMP_3, basicStack, SlimefunItems.ENDER_LUMP_3,
                null, SlimefunItems.MAGIC_LUMP_3, null
        };

        SlimefunItem advancedScroll = new SlimefunItem(group, advancedStack, RecipeType.MAGIC_WORKBENCH, advancedRecipe) {
            @Override
            public void preRegister() {
                addItemHandler((ItemUseHandler) event -> handleScrollUse(event, true));
            }
        };
        advancedScroll.register(plugin);
    }

    private void handleScrollUse(PlayerRightClickEvent event, boolean advanced) {
        event.cancel();
        Player player = event.getPlayer();
        if (!enabled) {
            BaseMenu.sendConfigMessage(plugin, player, "messages.special-enchant-disabled",
                    "&c特殊附魔系統目前已停用。");
            return;
        }
        if (event.getHand() != EquipmentSlot.HAND) {
            return;
        }

        ItemStack hand = player.getInventory().getItemInMainHand();
        if (hand.getType().isAir() || hand.getAmount() <= 0) {
            return;
        }

        // 消耗 1 張卷軸
        if (hand.getAmount() <= 1) {
            player.getInventory().setItemInMainHand(null);
        } else {
            hand.setAmount(hand.getAmount() - 1);
            player.getInventory().setItemInMainHand(hand);
        }

        // 抽取特殊附魔與等級
        ThreadLocalRandom rng = ThreadLocalRandom.current();
        double curseProb = advanced ? advancedCurseChance : basicCurseChance;
        boolean rollCurse = rng.nextDouble() < curseProb;

        List<SpecialEnchantment> pool = rollCurse
                ? SpecialEnchantment.curseEnchants()
                : SpecialEnchantment.positiveEnchants();
        if (pool.isEmpty()) {
            pool = List.of(SpecialEnchantment.values());
        }

        SpecialEnchantment chosen = pool.get(rng.nextInt(pool.size()));
        int level = rollLevel(chosen.getMaxLevel(), advanced, rng);

        boolean bedrockCompact = plugin.getBedrockFormManager() != null && plugin.getBedrockFormManager().isAvailableFor(player);
        ItemStack book = util.createSingleBook(chosen, level, bedrockCompact);
        StorageNetworkManager.giveOrDrop(player, book);

        if (chosen.isCurse()) {
            player.playSound(player.getLocation(), Sound.ENTITY_WITCH_CELEBRATE, 0.8f, 0.85f);
            player.getWorld().spawnParticle(Particle.SMOKE, player.getLocation().add(0, 1.2, 0), 16, 0.4, 0.4, 0.4, 0.03);
            player.sendMessage(BaseMenu.colorizeItemText(
                    "&8[特殊附魔] &7開啟卷軸……竟然抽到了負面詛咒：" + chosen.formatDisplayLine(level) + " &7！"));
        } else {
            player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.8f, advanced ? 1.35f : 1.1f);
            player.getWorld().spawnParticle(Particle.ENCHANT, player.getLocation().add(0, 1.2, 0), 28, 0.5, 0.5, 0.5, 0.4);
            player.sendMessage(BaseMenu.colorizeItemText(
                    "&d&l[特殊附魔] &a恭喜抽中特殊附魔書：&f" + chosen.formatDisplayLine(level)
                            + " &8（適用：" + chosen.getTargetGroup().getLabel() + "）"));
        }
    }

    private static int rollLevel(int maxLevel, boolean advanced, ThreadLocalRandom rng) {
        if (maxLevel <= 1) {
            return 1;
        }
        double r = rng.nextDouble();
        if (maxLevel == 2) {
            return advanced ? (r < 0.70 ? 2 : 1) : (r < 0.22 ? 2 : 1);
        }
        // maxLevel >= 3
        if (advanced) {
            // 高階卷軸：III 35%、II 45%、I 20%
            if (r < 0.35) return 3;
            if (r < 0.80) return 2;
            return 1;
        } else {
            // 初階卷軸：I 78%、II 20%、III 2%
            if (r < 0.78) return 1;
            if (r < 0.98) return 2;
            return 3;
        }
    }
}
