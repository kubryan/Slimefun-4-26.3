package com.kubryan.sfutilitybridge.harvest;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import io.github.thebusybiscuit.slimefun4.api.items.SlimefunItem;
import io.github.thebusybiscuit.slimefun4.implementation.Slimefun;
import io.github.thebusybiscuit.slimefun4.libraries.dough.protection.Interaction;
import me.mrCookieSlime.Slimefun.api.BlockStorage;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.Tag;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.Damageable;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.function.BiPredicate;

/**
 * 農作物右鍵收穫與自動補種管理器。
 */
public class RightClickHarvestManager implements Listener {

    private static final Set<String> BUILTIN_FERTILIZER_SF_IDS = Set.of(
            "ORGANIC_FERTILIZER",
            "FERTILIZER",
            "MYSTICAL_FERTILIZER",
            "MAGICAL_FERTILIZER"
    );

    private final SFUtilityBridge plugin;
    private final NamespacedKey playerToggleKey;
    private final NamespacedKey skipSeedsKey;
    private final VanillaCropAdapter vanillaAdapter = new VanillaCropAdapter();
    private final SlimefunCropAdapter slimefunAdapter = new SlimefunCropAdapter();
    private final List<CropAdapter> adapters = new ArrayList<>();
    private final Set<String> extraFertilizerSfIds = new HashSet<>();

    private volatile BiPredicate<Player, Block> regionHarvestChecker = (player, block) -> true;

    private boolean featureEnabled;
    private boolean requireSeedInDrops;
    private boolean consumeHoeDurability;
    private boolean playHarvestSound;

    public RightClickHarvestManager(SFUtilityBridge plugin) {
        this.plugin = Objects.requireNonNull(plugin, "plugin");
        this.playerToggleKey = new NamespacedKey(plugin, "right_click_harvest_enabled");
        this.skipSeedsKey = new NamespacedKey(plugin, "right_click_harvest_skip_seeds");
        this.adapters.add(slimefunAdapter);
        this.adapters.add(vanillaAdapter);
        reload();
    }

    /**
     * 供外部擴充額外作物轉接器（優先順序高於內建原版轉接器）。
     */
    public void registerAdapter(CropAdapter adapter) {
        Objects.requireNonNull(adapter, "adapter");
        adapters.add(0, adapter);
    }

    /**
     * 供未來領地模組掛載收穫權限檢查（回傳 false 時禁止右鍵收穫）。
     */
    public void setRegionHarvestChecker(BiPredicate<Player, Block> checker) {
        this.regionHarvestChecker = Objects.requireNonNull(checker, "checker");
    }

    public void reload() {
        this.featureEnabled = plugin.getConfig().getBoolean("right-click-harvest.enabled", true);
        this.requireSeedInDrops = plugin.getConfig().getBoolean("right-click-harvest.require-seed-in-drops", true);
        this.consumeHoeDurability = plugin.getConfig().getBoolean("right-click-harvest.consume-hoe-durability", false);
        this.playHarvestSound = plugin.getConfig().getBoolean("right-click-harvest.play-sound", true);

        extraFertilizerSfIds.clear();
        for (String id : plugin.getConfig().getStringList("right-click-harvest.fertilizer-slimefun-ids")) {
            if (id != null && !id.isBlank()) {
                extraFertilizerSfIds.add(id.trim().toUpperCase(Locale.ROOT));
            }
        }
        slimefunAdapter.reloadRules(plugin.getConfig());
    }

    public boolean isFeatureEnabled() {
        return featureEnabled;
    }

    public boolean isHarvestEnabledFor(Player player) {
        if (!featureEnabled || player == null) {
            return false;
        }
        Byte val = player.getPersistentDataContainer().get(playerToggleKey, PersistentDataType.BYTE);
        return val == null || val == (byte) 1;
    }

    public boolean toggleHarvest(Player player) {
        if (player == null) {
            return false;
        }
        boolean next = !isHarvestEnabledFor(player);
        player.getPersistentDataContainer().set(playerToggleKey, PersistentDataType.BYTE, next ? (byte) 1 : (byte) 0);
        return next;
    }

    /**
     * 玩家個人設定：收穫時是否過濾掉多餘的種子掉落（預設關閉）。
     */
    public boolean isSkipSeedsEnabledFor(Player player) {
        if (player == null) {
            return false;
        }
        Byte val = player.getPersistentDataContainer().get(skipSeedsKey, PersistentDataType.BYTE);
        return val != null && val == (byte) 1;
    }

    public boolean toggleSkipSeeds(Player player) {
        if (player == null) {
            return false;
        }
        boolean next = !isSkipSeedsEnabledFor(player);
        player.getPersistentDataContainer().set(skipSeedsKey, PersistentDataType.BYTE, next ? (byte) 1 : (byte) 0);
        return next;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPlayerInteract(PlayerInteractEvent event) {
        if (!featureEnabled || event.getAction() != Action.RIGHT_CLICK_BLOCK) {
            return;
        }
        // 只處理主手事件，避免主副手重複觸發
        if (event.getHand() != EquipmentSlot.HAND) {
            return;
        }

        Player player = event.getPlayer();
        if (!isHarvestEnabledFor(player)) {
            return;
        }
        GameMode mode = player.getGameMode();
        if (mode == GameMode.ADVENTURE || mode == GameMode.SPECTATOR) {
            return;
        }

        Block block = event.getClickedBlock();
        if (block == null) {
            return;
        }

        ItemStack mainHand = player.getInventory().getItemInMainHand();
        // 持有骨粉或其他催熟／施肥物品時，保留原版／擴充催熟行為
        if (isFertilizerItem(mainHand)) {
            return;
        }

        boolean sfEnabled = Bukkit.getPluginManager().isPluginEnabled("Slimefun");
        SlimefunItem sfBlockItem = sfEnabled ? BlockStorage.check(block) : null;

        CropAdapter matchedAdapter = null;
        for (CropAdapter adapter : adapters) {
            if (adapter.supports(block, sfBlockItem)) {
                matchedAdapter = adapter;
                break;
            }
        }
        if (matchedAdapter == null || !matchedAdapter.isMature(block, sfBlockItem)) {
            return;
        }

        // 保護與領地權限檢查
        if (sfEnabled && !Slimefun.getProtectionManager().hasPermission(player, block, Interaction.BREAK_BLOCK)) {
            return;
        }
        if (!regionHarvestChecker.test(player, block)) {
            return;
        }

        // 只有鋤頭的幸運附魔生效；其他物品即使有幸運也以無幸運計算
        boolean holdingHoe = isHoeItem(mainHand);
        ItemStack effectiveTool = holdingHoe ? mainHand : new ItemStack(Material.WOODEN_HOE);

        List<ItemStack> drops = matchedAdapter.computeDrops(block, sfBlockItem, effectiveTool, player);
        if (drops.isEmpty()) {
            return;
        }

        boolean deducted = matchedAdapter.deductReplantCost(drops, block, sfBlockItem);
        if (!deducted && requireSeedInDrops) {
            // 本次掉落不含可補種種子時保留成熟作物，不免費補種
            return;
        }

        if (!matchedAdapter.replant(block, sfBlockItem)) {
            return;
        }

        // 取消原右鍵互動，防止主手拿方塊或工具時誤放方塊或觸發物品功能
        event.setCancelled(true);
        event.setUseInteractedBlock(Event.Result.DENY);
        event.setUseItemInHand(Event.Result.DENY);

        // 生成剩餘掉落於地面（不直接進背包）；若玩家開啟「收穫不掉種子」則過濾純種子掉落
        boolean skipSeeds = isSkipSeedsEnabledFor(player);
        World world = block.getWorld();
        Location dropLocation = block.getLocation().add(0.5, 0.5, 0.5);
        List<ItemStack> filteredDrops = new ArrayList<>();
        for (ItemStack drop : drops) {
            if (drop == null || drop.getType().isAir() || drop.getAmount() <= 0) {
                continue;
            }
            if (skipSeeds && isSeedDrop(drop, sfEnabled)) {
                continue;
            }
            filteredDrops.add(drop);
        }
        var sem = plugin.getSpecialEnchantManager();
        var enchantUtil = (sem != null && sem.isFeatureEnabled()) ? sem.getUtil() : null;
        List<ItemStack> groundDrops = (holdingHoe && enchantUtil != null)
                ? enchantUtil.processHarvestedDrops(player, mainHand, dropLocation, filteredDrops)
                : filteredDrops;
        for (ItemStack drop : groundDrops) {
            world.dropItemNaturally(dropLocation, drop);
        }

        if (holdingHoe && consumeHoeDurability) {
            damageHoeOnePoint(player, mainHand);
        }

        if (playHarvestSound) {
            world.playSound(dropLocation, Sound.ITEM_CROP_PLANT, 0.75f, 1.15f);
        }
    }

    private static boolean isSeedDrop(ItemStack drop, boolean sfEnabled) {
        if (sfEnabled) {
            SlimefunItem sfItem = SlimefunItem.getByItem(drop);
            if (sfItem != null) {
                String id = sfItem.getId().toUpperCase(Locale.ROOT);
                return id.endsWith("_SEED") || id.endsWith("_SEEDS");
            }
        }
        Material mat = drop.getType();
        return mat == Material.WHEAT_SEEDS
                || mat == Material.BEETROOT_SEEDS
                || mat == Material.MELON_SEEDS
                || mat == Material.PUMPKIN_SEEDS
                || mat == Material.TORCHFLOWER_SEEDS
                || mat == Material.PITCHER_POD;
    }

    private boolean isFertilizerItem(@Nullable ItemStack item) {
        if (item == null || item.getType().isAir()) {
            return false;
        }
        if (item.getType() == Material.BONE_MEAL) {
            return true;
        }
        if (!Bukkit.getPluginManager().isPluginEnabled("Slimefun")) {
            return false;
        }
        SlimefunItem sfItem = SlimefunItem.getByItem(item);
        if (sfItem == null) {
            return false;
        }
        String id = sfItem.getId().toUpperCase(Locale.ROOT);
        if (BUILTIN_FERTILIZER_SF_IDS.contains(id) || extraFertilizerSfIds.contains(id)) {
            return true;
        }
        return id.contains("FERTILIZER") || id.contains("BONEMEAL") || id.contains("BONE_MEAL");
    }

    private static boolean isHoeItem(@Nullable ItemStack item) {
        if (item == null || item.getType().isAir()) {
            return false;
        }
        Material mat = item.getType();
        if (Tag.ITEMS_HOES.isTagged(mat) || mat.name().endsWith("_HOE")) {
            return true;
        }
        if (Bukkit.getPluginManager().isPluginEnabled("Slimefun")) {
            SlimefunItem sfItem = SlimefunItem.getByItem(item);
            if (sfItem != null && sfItem.getId().toUpperCase(Locale.ROOT).endsWith("_HOE")) {
                return true;
            }
        }
        return false;
    }

    private void damageHoeOnePoint(Player player, ItemStack hoe) {
        if (player.getGameMode() == GameMode.CREATIVE) {
            return;
        }
        // Slimefun 電動工具不扣原版耐久
        if (Bukkit.getPluginManager().isPluginEnabled("Slimefun")) {
            SlimefunItem sfItem = SlimefunItem.getByItem(hoe);
            if (sfItem instanceof io.github.thebusybiscuit.slimefun4.core.attributes.Rechargeable) {
                return;
            }
        }
        ItemMeta meta = hoe.getItemMeta();
        if (!(meta instanceof Damageable damageable) || meta.isUnbreakable()) {
            return;
        }
        int maxDurability = damageable.hasMaxDamage()
                ? damageable.getMaxDamage()
                : hoe.getType().getMaxDurability();
        if (maxDurability <= 0) {
            return;
        }
        int remaining = maxDurability - damageable.getDamage();
        boolean guardActive = plugin.getDurabilityGuardManager() != null
                && plugin.getDurabilityGuardManager().isFeatureEnabled()
                && plugin.getDurabilityGuardManager().isGuardEnabledFor(player);
        if (guardActive && remaining <= 1) {
            return;
        }
        var sem = plugin.getSpecialEnchantManager();
        var enchantUtil = (sem != null && sem.isFeatureEnabled()) ? sem.getUtil() : null;
        if (enchantUtil != null && enchantUtil.isInsuredBroken(hoe)) {
            return;
        }
        int adjustedRaw = (enchantUtil != null) ? enchantUtil.adjustRawToolDamageForCurse(hoe, 1) : 1;
        int unbreaking = hoe.getEnchantmentLevel(org.bukkit.enchantments.Enchantment.UNBREAKING);
        int actualDamage = 0;
        for (int i = 0; i < adjustedRaw; i++) {
            if (unbreaking > 0 && java.util.concurrent.ThreadLocalRandom.current().nextInt(unbreaking + 1) > 0) {
                continue;
            }
            actualDamage++;
        }
        if (actualDamage <= 0) {
            return;
        }
        int nextDamage = damageable.getDamage() + actualDamage;
        if (enchantUtil != null && enchantUtil.tryTriggerInsuranceLock(player, hoe, nextDamage, maxDurability)) {
            return;
        }
        if (nextDamage >= maxDurability) {
            if (guardActive) {
                damageable.setDamage(Math.max(0, maxDurability - 1));
                hoe.setItemMeta(damageable);
                return;
            }
            ItemStack brokenClone = hoe.clone();
            player.getInventory().setItemInMainHand(null);
            player.playSound(player.getLocation(), Sound.ENTITY_ITEM_BREAK, 0.8f, 1.0f);
            Bukkit.getPluginManager().callEvent(new org.bukkit.event.player.PlayerItemBreakEvent(player, brokenClone));
        } else {
            damageable.setDamage(nextDamage);
            hoe.setItemMeta(damageable);
        }
    }
}