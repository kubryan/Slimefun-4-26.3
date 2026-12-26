package com.kubryan.sfutilitybridge.copper;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import com.kubryan.sfutilitybridge.land.Claim;
import com.kubryan.sfutilitybridge.land.ClaimManager;
import com.kubryan.sfutilitybridge.land.LandFlag;
import io.github.thebusybiscuit.slimefun4.api.items.SlimefunItem;
import me.mrCookieSlime.Slimefun.api.BlockStorage;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.Tag;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.Container;
import org.bukkit.block.data.Bisected;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.type.Door;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockFormEvent;
import org.bukkit.event.entity.EntityChangeBlockEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.Damageable;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.EnumMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 銅塊氧還系統（原版任一斧頭版）：
 * <ul>
 *     <li>手持原版任一斧頭 <b>蹲下 + 左鍵</b>：未上蠟銅系列方塊一階一階<b>氧化</b>（未氧化 → 斑駁 → 鏽蝕 → 氧化）</li>
 *     <li>手持原版任一斧頭 <b>蹲下 + 右鍵</b>：未上蠟銅系列方塊一階一階<b>還原</b>（氧化 → 鏽蝕 → 斑駁 → 未氧化）</li>
 *     <li>已上蠟（{@code WAXED_*}）的銅系列方塊無法透過此方式操作氧化與還原</li>
 * </ul>
 * 啟動時動態掃描伺服器版本中所有 4 階原版銅方塊家族，完整保留 BlockData（含雙格銅門上下同步）、
 * 領地建築權限、Slimefun 方塊保護與耐久防爆檢查。
 */
public final class CopperOxidationManager implements Listener {

    private static final String[] STAGE_LABELS = {
            "未氧化",
            "斑駁",
            "鏽蝕",
            "氧化"
    };

    private final SFUtilityBridge plugin;
    /** 每個未上蠟銅方塊對應的 4 階家族資訊 */
    private final Map<Material, CopperEntry> copperIndex = new EnumMap<>(Material.class);
    private final Map<UUID, Long> cooldowns = new ConcurrentHashMap<>();

    private boolean enabled;
    private boolean consumeDurability;
    private long cooldownMs;

    private record CopperEntry(Material[] stages, int stageIndex) {
    }

    public CopperOxidationManager(SFUtilityBridge plugin) {
        this.plugin = plugin;
        buildCopperIndex();
        reload();
    }

    public void reload() {
        this.enabled = plugin.getConfig().getBoolean("copper-oxidation.enabled", true);
        this.consumeDurability = plugin.getConfig().getBoolean("copper-oxidation.consume-durability", true);
        this.cooldownMs = Math.max(50L, plugin.getConfig().getLong("copper-oxidation.cooldown-ms", 120L));
    }

    public boolean isFeatureEnabled() {
        return enabled;
    }

    public int getSupportedBlockCount() {
        return copperIndex.size();
    }

    /**
     * 動態建立當前伺服器版本支援的所有未上蠟銅系列方塊 4 階氧化對照表。
     */
    private void buildCopperIndex() {
        copperIndex.clear();
        for (Material mat : Material.values()) {
            if (!mat.isBlock()) {
                continue;
            }
            String name = mat.name();
            if (!name.startsWith("EXPOSED_") || name.startsWith("WAXED_")) {
                continue;
            }
            String base = name.substring("EXPOSED_".length());
            Material stage0 = "COPPER".equals(base)
                    ? Material.matchMaterial("COPPER_BLOCK")
                    : Material.matchMaterial(base);
            Material stage1 = mat;
            Material stage2 = Material.matchMaterial("WEATHERED_" + base);
            Material stage3 = Material.matchMaterial("OXIDIZED_" + base);

            if (stage0 == null || stage2 == null || stage3 == null) {
                continue;
            }
            if (!stage0.isBlock() || !stage2.isBlock() || !stage3.isBlock()) {
                continue;
            }
            Material[] stages = {stage0, stage1, stage2, stage3};
            for (int i = 0; i < stages.length; i++) {
                copperIndex.put(stages[i], new CopperEntry(stages, i));
            }
        }
    }

    /**
     * 全域保護：攔截所有 Slimefun 銅方塊（例如庫存線纜、通量輸入／輸出點）之自然氧化、雷擊去蠟或實體變更。
     */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onSlimefunCopperOxidation(BlockFormEvent event) {
        Block block = event.getBlock();
        if (!isAnyCopperBlock(block.getType())) {
            return;
        }
        if (isSlimefunBlock(block)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onSlimefunCopperEntityChange(EntityChangeBlockEvent event) {
        Block block = event.getBlock();
        if (!isAnyCopperBlock(block.getType())) {
            return;
        }
        if (isSlimefunBlock(block)) {
            event.setCancelled(true);
        }
    }

    /**
     * 全域保護：防止玩家手持任何斧頭（特別是蹲下右鍵繞過 Slimefun 介面時）把 Slimefun 上蠟銅方塊刮蠟導致生鏽。
     */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onSlimefunCopperScrapeGuard(PlayerInteractEvent event) {
        if (event.getAction() != Action.RIGHT_CLICK_BLOCK) {
            return;
        }
        Block block = event.getClickedBlock();
        if (block == null || !isAnyCopperBlock(block.getType())) {
            return;
        }
        ItemStack tool = event.getItem();
        if (tool == null || !tool.getType().name().endsWith("_AXE")) {
            return;
        }
        if (!isSlimefunBlock(block)) {
            return;
        }
        // 未蹲下且方塊具備 BlockUseHandler（如通量節點、風車／水車核心、灑水器等互動機器）時，
        // 放行給 Slimefun 開啟 GUI（其 handler 內部會 cancel 原版事件不刮蠟）；其餘情況一律攔截防刮蠟
        if (!event.getPlayer().isSneaking()) {
            try {
                SlimefunItem sf = BlockStorage.check(block);
                if (sf != null && hasBlockUseHandler(sf)) {
                    return;
                }
            } catch (Throwable ignored) {
            }
        }
        event.setCancelled(true);
    }

    private static boolean hasBlockUseHandler(SlimefunItem sf) {
        for (io.github.thebusybiscuit.slimefun4.api.items.ItemHandler handler : sf.getHandlers()) {
            if (handler instanceof io.github.thebusybiscuit.slimefun4.core.handlers.BlockUseHandler) {
                return true;
            }
        }
        return false;
    }

    private boolean isAnyCopperBlock(Material mat) {
        return mat != null && (copperIndex.containsKey(mat) || isWaxedCopperBlock(mat));
    }

    private static boolean isSlimefunBlock(Block block) {
        try {
            return BlockStorage.hasBlockInfo(block);
        } catch (Throwable ignored) {
            return false;
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPlayerInteract(PlayerInteractEvent event) {
        if (!enabled || event.getHand() != EquipmentSlot.HAND) {
            return;
        }
        Action action = event.getAction();
        if (action != Action.LEFT_CLICK_BLOCK && action != Action.RIGHT_CLICK_BLOCK) {
            return;
        }

        Player player = event.getPlayer();
        if (!player.isSneaking()) {
            return;
        }
        Block block = event.getClickedBlock();
        if (block == null) {
            return;
        }

        ItemStack tool = event.getItem();
        if (!isVanillaAxe(tool)) {
            return;
        }

        Material currentType = block.getType();

        // 已上蠟銅方塊：
        // 若玩家啟用了工具右鍵改方塊保護（普通右鍵被攔截、必須蹲下+右鍵才去蠟），則蹲下右鍵直接放行原版除蠟以徹底解除死鎖；
        // 其餘情況（左鍵嘗試氧化，或未開工具保護時的蹲下右鍵）則維持提示。
        if (isWaxedCopperBlock(currentType)) {
            if (isSlimefunBlock(block)) {
                return;
            }
            boolean toolGuardActive = plugin.getToolTransformGuardManager() != null
                    && plugin.getToolTransformGuardManager().isEnabledFor(player);
            if (action == Action.RIGHT_CLICK_BLOCK && toolGuardActive) {
                return;
            }
            event.setCancelled(true);
            if (!checkCooldown(player)) {
                return;
            }
            String hint = toolGuardActive
                    ? "&e已上蠟的銅系列方塊無法調整氧化程度（請蹲下 + 右鍵除蠟後再操作）"
                    : "&e已上蠟的銅系列方塊無法調整氧化程度（請鬆開蹲下以原版右鍵除蠟）";
            player.sendActionBar(BaseMenu.colorizeItemText(hint));
            player.playSound(block.getLocation(), Sound.BLOCK_DISPENSER_FAIL, 0.5f, 1.3f);
            return;
        }

        CopperEntry entry = copperIndex.get(currentType);
        if (entry == null) {
            return;
        }

        // 排除 Slimefun 機器／自訂方塊
        try {
            if (BlockStorage.hasBlockInfo(block)) {
                return;
            }
        } catch (Throwable ignored) {
        }

        // 靈魂出竅期間不可操作
        if (plugin.getSoulProjectionManager() != null && plugin.getSoulProjectionManager().isProjecting(player)) {
            event.setCancelled(true);
            return;
        }

        // 保護含有物品的銅箱（避免切換方塊材質導致容器內物品清空）
        if (block.getState() instanceof Container container && !container.getInventory().isEmpty()) {
            event.setCancelled(true);
            if (!checkCooldown(player)) {
                return;
            }
            player.sendActionBar(BaseMenu.colorizeItemText("&e請先清空此銅箱內的物品，再調整氧化程度！"));
            player.playSound(block.getLocation(), Sound.BLOCK_DISPENSER_FAIL, 0.5f, 1.3f);
            return;
        }

        // 領地建築權限檢查
        ClaimManager cm = plugin.getClaimManager();
        if (cm != null && cm.settings().isEnabled()) {
            Claim claim = cm.getClaimAt(block.getLocation());
            if (claim != null && !cm.flagResolver().isAllowed(player, claim, LandFlag.BUILD)) {
                event.setCancelled(true);
                BaseMenu.sendConfigMessage(plugin, player, "messages.copper-oxidation-no-land-permission",
                        "&c你在此領地沒有建築權限，無法調整銅塊氧化程度。");
                return;
            }
        }

        // 攔截事件，避免左鍵破壞方塊或右鍵重複觸發原版除鏽
        event.setCancelled(true);
        if (!checkCooldown(player)) {
            return;
        }

        boolean oxidize = (action == Action.LEFT_CLICK_BLOCK);
        int currentStage = entry.stageIndex();
        int targetStage = oxidize ? currentStage + 1 : currentStage - 1;

        if (targetStage < 0 || targetStage >= entry.stages().length) {
            String limitMsg = oxidize
                    ? "&7此銅方塊已達最高階段（&3氧化&7）"
                    : "&7此銅方塊已還原至最初階段（&6未氧化&7）";
            player.sendActionBar(BaseMenu.colorizeItemText(limitMsg));
            return;
        }

        // 若啟用耐久消耗且工具僅剩 1 耐久，保護工具不被用爆
        if (consumeDurability && player.getGameMode() != GameMode.CREATIVE && isToolAboutToBreak(tool)) {
            player.sendActionBar(BaseMenu.colorizeItemText("&c斧頭耐久即將耗盡，已中止操作以保護工具！"));
            player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.7f, 0.7f);
            return;
        }

        Material targetMat = entry.stages()[targetStage];
        if (!applyCopperStage(block, targetMat)) {
            return;
        }

        if (consumeDurability && player.getGameMode() != GameMode.CREATIVE
                && !com.kubryan.sfutilitybridge.land.LandProtectionListener.isItemDurabilityDisabledAt(plugin.getClaimManager(), block.getLocation())) {
            damageAxeOnce(tool);
        }

        Location center = block.getLocation().add(0.5, 0.5, 0.5);
        if (oxidize) {
            block.getWorld().spawnParticle(Particle.SCRAPE, center, 10, 0.35, 0.35, 0.35, 0.02);
            block.getWorld().playSound(center, Sound.ITEM_AXE_SCRAPE, 0.9f, 0.85f);
            player.sendActionBar(BaseMenu.colorizeItemText(
                    "&b銅塊氧化：&f" + STAGE_LABELS[currentStage] + " &7→ &3" + STAGE_LABELS[targetStage]
            ));
        } else {
            block.getWorld().spawnParticle(Particle.WAX_OFF, center, 10, 0.35, 0.35, 0.35, 0.02);
            block.getWorld().playSound(center, Sound.ITEM_AXE_SCRAPE, 0.9f, 1.15f);
            player.sendActionBar(BaseMenu.colorizeItemText(
                    "&6銅塊還原：&f" + STAGE_LABELS[currentStage] + " &7→ &e" + STAGE_LABELS[targetStage]
            ));
        }
    }

    /**
     * 切換銅方塊材質並完整保留所有 BlockData 屬性；若為雙格銅門則同步更新上下兩格。
     */
    private boolean applyCopperStage(Block block, Material targetMat) {
        BlockData currentData = block.getBlockData();
        if (currentData instanceof Door door) {
            Block otherHalf = (door.getHalf() == Bisected.Half.BOTTOM)
                    ? block.getRelative(BlockFace.UP)
                    : block.getRelative(BlockFace.DOWN);
            BlockData newMain = convertBlockData(currentData, targetMat);
            if (newMain == null) {
                return false;
            }
            BlockData otherData = otherHalf.getBlockData();
            if (otherData instanceof Door && otherHalf.getType() == block.getType()) {
                BlockData newOther = convertBlockData(otherData, targetMat);
                if (newOther != null) {
                    // 關閉物理更新避免更新第一半時把門折斷掉落
                    block.setBlockData(newMain, false);
                    otherHalf.setBlockData(newOther, false);
                    return true;
                }
            }
            block.setBlockData(newMain, false);
            return true;
        }

        BlockData newData = convertBlockData(currentData, targetMat);
        if (newData == null) {
            return false;
        }
        block.setBlockData(newData, true);
        return true;
    }

    private static BlockData convertBlockData(BlockData oldData, Material targetMat) {
        String oldStr = oldData.getAsString();
        String targetKey = targetMat.getKey().toString();
        int bracketIdx = oldStr.indexOf('[');
        String newStr = (bracketIdx >= 0)
                ? targetKey + oldStr.substring(bracketIdx)
                : targetKey;
        try {
            return Bukkit.createBlockData(newStr);
        } catch (IllegalArgumentException ex) {
            return targetMat.createBlockData();
        }
    }

    private boolean isVanillaAxe(ItemStack item) {
        if (item == null || item.getType().isAir()) {
            return false;
        }
        if (!Tag.ITEMS_AXES.isTagged(item.getType())) {
            return false;
        }
        // 僅限原版斧頭，避免與 Slimefun 特殊斧頭或自訂工具衝突
        try {
            if (SlimefunItem.getByItem(item) != null) {
                return false;
            }
        } catch (Throwable ignored) {
        }
        return true;
    }

    private boolean isWaxedCopperBlock(Material mat) {
        if (mat == null || !mat.isBlock()) {
            return false;
        }
        String name = mat.name();
        if (!name.startsWith("WAXED_")) {
            return false;
        }
        String unwaxedName = name.substring("WAXED_".length());
        Material unwaxed = Material.matchMaterial(unwaxedName);
        return (unwaxed != null && copperIndex.containsKey(unwaxed))
                || name.toUpperCase(Locale.ROOT).contains("COPPER");
    }

    private boolean checkCooldown(Player player) {
        long now = System.currentTimeMillis();
        Long last = cooldowns.get(player.getUniqueId());
        if (last != null && now - last < cooldownMs) {
            return false;
        }
        cooldowns.put(player.getUniqueId(), now);
        return true;
    }

    private static boolean isToolAboutToBreak(ItemStack tool) {
        ItemMeta meta = tool.getItemMeta();
        if (!(meta instanceof Damageable damageable) || meta.isUnbreakable()) {
            return false;
        }
        int maxDurability = tool.getType().getMaxDurability();
        if (maxDurability <= 0) {
            return false;
        }
        return damageable.getDamage() >= maxDurability - 1;
    }

    private static void damageAxeOnce(ItemStack tool) {
        ItemMeta meta = tool.getItemMeta();
        if (!(meta instanceof Damageable damageable) || meta.isUnbreakable()) {
            return;
        }
        int maxDurability = tool.getType().getMaxDurability();
        if (maxDurability <= 0) {
            return;
        }
        int unbreaking = tool.getEnchantmentLevel(Enchantment.UNBREAKING);
        if (unbreaking > 0 && ThreadLocalRandom.current().nextInt(unbreaking + 1) != 0) {
            return;
        }
        int nextDamage = Math.min(maxDurability - 1, damageable.getDamage() + 1);
        damageable.setDamage(nextDamage);
        tool.setItemMeta(meta);
    }
}
