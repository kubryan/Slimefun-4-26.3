package com.kubryan.sfutilitybridge.debugstick;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.bedrock.BedrockFormManager;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import com.kubryan.sfutilitybridge.land.Claim;
import com.kubryan.sfutilitybridge.land.ClaimManager;
import com.kubryan.sfutilitybridge.land.LandFlag;
import io.github.thebusybiscuit.slimefun4.api.items.ItemGroup;
import io.github.thebusybiscuit.slimefun4.api.items.SlimefunItem;
import io.github.thebusybiscuit.slimefun4.api.items.SlimefunItemStack;
import io.github.thebusybiscuit.slimefun4.api.recipes.RecipeType;
import me.mrCookieSlime.Slimefun.api.BlockStorage;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.Tag;
import org.bukkit.block.Block;
import org.bukkit.block.data.Ageable;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.type.Bed;
import org.bukkit.block.data.type.Cake;
import org.bukkit.block.data.type.Chest;
import org.bukkit.block.data.type.Door;
import org.bukkit.block.data.type.Piston;
import org.bukkit.block.data.type.PistonHead;
import org.bukkit.block.data.type.RespawnAnchor;
import org.bukkit.block.data.type.Sapling;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 生存安全調試棒（SFU_DEBUG_STICK）核心管理器：
 * <ul>
 *     <li>左鍵方塊：切換要調整的安全外觀屬性（於 ActionBar 提示）。</li>
 *     <li>右鍵方塊：正向切換屬性值（applyPhysics = false 避免建築連鎖崩塌）。</li>
 *     <li>Shift + 右鍵方塊：Java 版反向切換；基岩版開啟原生屬性表單，避免手機左鍵誤拆。</li>
 *     <li>內建領地 BUILD 權限檢查、Slimefun 方塊保護與防刷物黑名單。</li>
 * </ul>
 */
public final class DebugStickManager implements Listener {

    public static final String DEBUG_STICK_ID = "SFU_DEBUG_STICK";

    private static final Set<Material> BLOCKED_MATERIALS = Set.of(
            Material.BEDROCK, Material.BARRIER, Material.COMMAND_BLOCK,
            Material.CHAIN_COMMAND_BLOCK, Material.REPEATING_COMMAND_BLOCK,
            Material.STRUCTURE_BLOCK, Material.JIGSAW, Material.END_PORTAL_FRAME,
            Material.SPAWNER, Material.TRIAL_SPAWNER, Material.VAULT,
            Material.BEEHIVE, Material.BEE_NEST, Material.COMPOSTER,
            Material.CAULDRON, Material.WATER_CAULDRON, Material.LAVA_CAULDRON, Material.POWDER_SNOW_CAULDRON,
            Material.BREWING_STAND, Material.LECTERN, Material.JUKEBOX,
            Material.CHISELED_BOOKSHELF, Material.SCULK_SHRIEKER, Material.SCULK_CATALYST,
            Material.TNT, Material.FARMLAND, Material.TURTLE_EGG, Material.SNIFFER_EGG,
            Material.SEA_PICKLE, Material.ENDER_CHEST
    );

    private final SFUtilityBridge plugin;
    /** 記錄每位玩家對各材質目前選中的屬性 ID */
    private final Map<UUID, Map<Material, String>> selectedPropertyByPlayer = new ConcurrentHashMap<>();
    private final Map<UUID, Long> lastUseMs = new ConcurrentHashMap<>();

    private boolean featureEnabled;
    private long cooldownMs;

    public DebugStickManager(SFUtilityBridge plugin) {
        this.plugin = plugin;
        reload();
    }

    public void reload() {
        this.featureEnabled = plugin.getConfig().getBoolean("debug-stick.enabled", true);
        this.cooldownMs = Math.max(50L, plugin.getConfig().getLong("debug-stick.cooldown-ms", 120L));
    }

    public boolean isFeatureEnabled() {
        return featureEnabled;
    }

    public void registerSlimefunItem() {
        ItemStack groupIcon = new ItemStack(Material.DEBUG_STICK);
        ItemMeta iconMeta = groupIcon.getItemMeta();
        if (iconMeta != null) {
            iconMeta.displayName(BaseMenu.colorizeItemText("&d&l建築與調試工具"));
            iconMeta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
            groupIcon.setItemMeta(iconMeta);
        }
        int tier = plugin.getConfig().getInt("debug-stick.guide-tier", -95);
        ItemGroup group = new ItemGroup(new NamespacedKey(plugin, "sfu_builder_tools"), groupIcon, tier);

        SlimefunItemStack stickItem = new SlimefunItemStack(
                DEBUG_STICK_ID,
                Material.STICK,
                "&d&lSFU 生存調試棒",
                "&7專為生存建築設計的防刷物安全除錯棒",
                "&7可微調樓梯形狀、半磚上下、柵欄／石牆連接、原木軸向等外觀",
                "",
                "&e▸ 左鍵方塊：&f切換要調整的屬性",
                "&e▸ 右鍵方塊：&f修改屬性值 &8（Shift+右鍵反向／基岩版開選單）",
                "&8※ 自動受領地保護，不可修改黏液機器或刷物屬性",
                "",
                "&7&o怎麼這個類別就我一個好孤單 😢"
        );
        ItemMeta meta = stickItem.getItemMeta();
        if (meta != null) {
            meta.addEnchant(Enchantment.UNBREAKING, 1, true);
            meta.addItemFlags(ItemFlag.HIDE_ENCHANTS, ItemFlag.HIDE_ATTRIBUTES);
            stickItem.setItemMeta(meta);
        }

        ItemStack[] recipe = {
                null, new ItemStack(Material.AMETHYST_SHARD), new ItemStack(Material.ENDER_EYE),
                null, new ItemStack(Material.BLAZE_ROD), new ItemStack(Material.AMETHYST_SHARD),
                new ItemStack(Material.STICK), null, null
        };

        new SlimefunItem(group, stickItem, RecipeType.ENHANCED_CRAFTING_TABLE, recipe).register(plugin);
    }

    public static boolean isSfuDebugStick(ItemStack item) {
        if (item == null || item.getType().isAir()) {
            return false;
        }
        try {
            SlimefunItem sf = SlimefunItem.getByItem(item);
            return sf != null && DEBUG_STICK_ID.equalsIgnoreCase(sf.getId());
        } catch (Throwable ignored) {
            return false;
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = false)
    public void onPlayerInteract(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) {
            return;
        }
        Action action = event.getAction();
        if (action != Action.LEFT_CLICK_BLOCK && action != Action.RIGHT_CLICK_BLOCK) {
            return;
        }
        ItemStack held = event.getItem();
        if (!isSfuDebugStick(held)) {
            return;
        }

        // 只要手持 SFU 調試棒點方塊，立即取消原事件避免左鍵敲壞方塊或右鍵誤開機關
        event.setCancelled(true);

        Player player = event.getPlayer();
        Block block = event.getClickedBlock();
        if (block == null) {
            return;
        }

        if (!featureEnabled) {
            BaseMenu.sendConfigMessage(plugin, player, "messages.feature-not-enabled", "&e生存調試棒目前已停用。");
            return;
        }

        long now = System.currentTimeMillis();
        Long last = lastUseMs.get(player.getUniqueId());
        if (last != null && (now - last) < cooldownMs) {
            return;
        }
        lastUseMs.put(player.getUniqueId(), now);

        String blockError = validateEditableBlock(player, block);
        if (blockError != null) {
            player.playSound(block.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.5f, 1.1f);
            sendActionBarNotice(player, Component.text("✖ " + blockError, NamedTextColor.RED));
            return;
        }

        BlockData data = block.getBlockData();
        List<DebugStickProperty> props = DebugStickProperty.resolveSafeProperties(data);
        if (props.isEmpty()) {
            player.playSound(block.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.5f, 1.1f);
            sendActionBarNotice(player, Component.text("此方塊沒有可供生存模式微調的外觀屬性。", NamedTextColor.GRAY));
            return;
        }

        // 基岩版按 Shift + 右鍵直接開啟原生屬性選擇表單，免左鍵切換
        if (action == Action.RIGHT_CLICK_BLOCK && player.isSneaking()) {
            BedrockFormManager bedrock = plugin.getBedrockFormManager();
            if (bedrock != null && bedrock.isAvailableFor(player)) {
                bedrock.openDebugStickForm(player, block);
                return;
            }
        }

        Map<Material, String> playerMap = selectedPropertyByPlayer.computeIfAbsent(
                player.getUniqueId(), k -> new ConcurrentHashMap<>()
        );
        String selectedId = playerMap.get(block.getType());
        int currentIdx = findPropertyIndex(props, selectedId);

        if (action == Action.LEFT_CLICK_BLOCK) {
            int nextIdx = (currentIdx + 1) % props.size();
            DebugStickProperty chosen = props.get(nextIdx);
            playerMap.put(block.getType(), chosen.id());
            player.playSound(block.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 1.4f);
            sendActionBarNotice(
                    player,
                    Component.text("🔧 選擇屬性：", NamedTextColor.AQUA)
                            .append(Component.text(chosen.displayName(), NamedTextColor.YELLOW, TextDecoration.BOLD))
                            .append(Component.text("  (目前：" + chosen.formatValue(data) + ")", NamedTextColor.GRAY))
            );
            return;
        }

        // RIGHT_CLICK_BLOCK：修改屬性值
        if (currentIdx < 0) {
            currentIdx = 0;
        }
        DebugStickProperty activeProp = props.get(currentIdx);
        playerMap.put(block.getType(), activeProp.id());
        applyPropertyCycle(player, block, activeProp, player.isSneaking());
    }

    /**
     * 執行單次屬性循環修改（Java 右鍵與基岩版表單共用）。
     */
    public boolean applyPropertyCycle(Player player, Block block, DebugStickProperty property, boolean reverse) {
        String err = validateEditableBlock(player, block);
        if (err != null) {
            sendActionBarNotice(player, Component.text("✖ " + err, NamedTextColor.RED));
            return false;
        }
        BlockData data = block.getBlockData();
        property.cycle(data, reverse);
        // applyPhysics = false 避免相鄰方塊更新或紅石連鎖崩塌
        block.setBlockData(data, false);
        player.playSound(block.getLocation(), Sound.BLOCK_AMETHYST_BLOCK_CHIME, 0.6f, 1.35f);

        sendActionBarNotice(
                player,
                Component.text("✔ ", NamedTextColor.GREEN, TextDecoration.BOLD)
                        .append(Component.text(property.displayName() + " → ", NamedTextColor.WHITE))
                        .append(Component.text(property.formatValue(data), NamedTextColor.GOLD, TextDecoration.BOLD))
        );
        return true;
    }

    public String validateEditableBlock(Player player, Block block) {
        if (block == null || block.getType().isAir()) {
            return "無效的目標方塊";
        }
        // 1. 領地建築權限檢查
        ClaimManager cm = plugin.getClaimManager();
        if (cm != null && cm.settings().isEnabled()) {
            Claim claim = cm.getClaimAt(block.getLocation());
            if (claim != null && !cm.flagResolver().isAllowed(player, claim, LandFlag.BUILD)) {
                return "你在此領地沒有建築權限，無法使用調試棒";
            }
        }
        // 2. 禁止修改 Slimefun 自訂方塊
        try {
            if (BlockStorage.check(block) != null) {
                return "不可對黏液科技機器或自訂方塊使用調試棒";
            }
        } catch (Throwable ignored) {
        }
        // 3. 危險／防刷物黑名單
        Material mat = block.getType();
        if (BLOCKED_MATERIALS.contains(mat)
                || Tag.SHULKER_BOXES.isTagged(mat)
                || Tag.BEDS.isTagged(mat)
                || Tag.DOORS.isTagged(mat)
                || Tag.CANDLES.isTagged(mat)
                || Tag.CANDLE_CAKES.isTagged(mat)
                || Tag.FLOWERS.isTagged(mat)) {
            return "基於生存防刷物保護，不可修改此方塊";
        }
        BlockData data = block.getBlockData();
        if (data instanceof Ageable || data instanceof Sapling || data instanceof Bed
                || data instanceof Door || data instanceof Cake || data instanceof Chest
                || data instanceof Piston || data instanceof PistonHead || data instanceof RespawnAnchor) {
            return "基於生存防刷物保護，不可修改此方塊";
        }
        return null;
    }

    private void sendActionBarNotice(Player player, Component msg) {
        if (plugin.getWaypointManager() != null) {
            plugin.getWaypointManager().suppressActionBar(player.getUniqueId(), 2200L);
        }
        player.sendActionBar(msg);
    }

    private static int findPropertyIndex(List<DebugStickProperty> props, String id) {
        if (id == null) {
            return -1;
        }
        for (int i = 0; i < props.size(); i++) {
            if (props.get(i).id().equals(id)) {
                return i;
            }
        }
        return -1;
    }

    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent event) {
        UUID uuid = event.getPlayer().getUniqueId();
        selectedPropertyByPlayer.remove(uuid);
        lastUseMs.remove(uuid);
    }
}
