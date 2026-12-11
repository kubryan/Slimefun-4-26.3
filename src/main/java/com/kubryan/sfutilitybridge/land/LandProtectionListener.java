package com.kubryan.sfutilitybridge.land;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.Tag;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.inventory.InventoryHolder;

import java.util.EnumSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 領地第一階段核心保護監聽器 + 進出領地 ActionBar 提示。
 */
public final class LandProtectionListener implements Listener {

    private static final long NOTIFY_COOLDOWN_MS = 1500L;

    private static final Set<Material> USE_BLOCKS = EnumSet.of(
            Material.LEVER,
            Material.REPEATER,
            Material.COMPARATOR,
            Material.NOTE_BLOCK,
            Material.DAYLIGHT_DETECTOR,
            Material.BELL,
            Material.ANVIL,
            Material.CHIPPED_ANVIL,
            Material.DAMAGED_ANVIL,
            Material.CRAFTING_TABLE,
            Material.ENCHANTING_TABLE,
            Material.GRINDSTONE,
            Material.LOOM,
            Material.SMITHING_TABLE,
            Material.STONECUTTER,
            Material.CARTOGRAPHY_TABLE,
            Material.BEACON,
            Material.RESPAWN_ANCHOR,
            Material.LODESTONE,
            Material.JUKEBOX,
            Material.LECTERN,
            Material.CHISELED_BOOKSHELF,
            Material.DECORATED_POT,
            Material.COMPOSTER,
            Material.CAULDRON,
            Material.WATER_CAULDRON,
            Material.LAVA_CAULDRON,
            Material.POWDER_SNOW_CAULDRON
    );

    private final SFUtilityBridge plugin;
    private final ClaimManager claimManager;
    private final SelectionManager selectionManager;
    private final Map<UUID, Long> lastDenyNotifyMs = new ConcurrentHashMap<>();

    public LandProtectionListener(
            SFUtilityBridge plugin,
            ClaimManager claimManager,
            SelectionManager selectionManager
    ) {
        this.plugin = Objects.requireNonNull(plugin, "plugin");
        this.claimManager = Objects.requireNonNull(claimManager, "claimManager");
        this.selectionManager = Objects.requireNonNull(selectionManager, "selectionManager");
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onBlockBreak(BlockBreakEvent event) {
        if (!claimManager.settings().isEnabled()) {
            return;
        }
        Claim claim = claimManager.getClaimAt(event.getBlock().getLocation());
        if (claim == null) {
            return;
        }
        Player player = event.getPlayer();
        if (!canBreakOrPlace(player, claim, LandFlag.DESTROY)) {
            event.setCancelled(true);
            notifyDenied(player, "messages.land-deny-break", "&c你沒有權限在此領地破壞方塊。");
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onBlockPlace(BlockPlaceEvent event) {
        if (!claimManager.settings().isEnabled()) {
            return;
        }
        Claim claim = claimManager.getClaimAt(event.getBlockPlaced().getLocation());
        if (claim == null) {
            return;
        }
        Player player = event.getPlayer();
        if (!canBreakOrPlace(player, claim, LandFlag.PLACE)) {
            event.setCancelled(true);
            notifyDenied(player, "messages.land-deny-place", "&c你沒有權限在此領地放置方塊。");
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onInteract(PlayerInteractEvent event) {
        if (!claimManager.settings().isEnabled()) {
            return;
        }
        if (selectionManager.isSelectionTool(event.getItem())) {
            return;
        }
        Action action = event.getAction();
        if (action != Action.RIGHT_CLICK_BLOCK && action != Action.PHYSICAL) {
            return;
        }
        Block block = event.getClickedBlock();
        if (block == null) {
            return;
        }
        Claim claim = claimManager.getClaimAt(block.getLocation());
        if (claim == null) {
            return;
        }

        Player player = event.getPlayer();
        Material type = block.getType();
        FlagResolver resolver = claimManager.flagResolver();

        // 1. 床
        if (Tag.BEDS.isTagged(type)) {
            if (!resolver.isAllowed(player, claim, LandFlag.BED)) {
                event.setCancelled(true);
                notifyDenied(player, "messages.land-deny-bed", "&c你沒有權限使用此領地的床。");
            }
            return;
        }

        // 2. 容器（箱子、木桶、熔爐、漏斗、界伏盒等）
        if (block.getState() instanceof InventoryHolder) {
            if (!resolver.isAllowed(player, claim, LandFlag.CONTAINER)) {
                event.setCancelled(true);
                notifyDenied(player, "messages.land-deny-container", "&c你沒有權限開啟此領地的容器。");
            }
            return;
        }

        // 3. 門、活板門、柵欄門、按鈕、拉桿、壓力板等互動方塊
        if (isUsableBlock(type)) {
            if (!resolver.isAllowed(player, claim, LandFlag.USE)) {
                event.setCancelled(true);
                notifyDenied(player, "messages.land-deny-use", "&c你沒有權限與此領地的方塊互動。");
            }
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onPlayerMove(PlayerMoveEvent event) {
        if (!claimManager.settings().isEnabled()) {
            return;
        }
        Location from = event.getFrom();
        Location to = event.getTo();
        if (to == null) {
            return;
        }
        // 僅在跨 X/Z 方塊座標或切換世界時才查表
        if (from.getBlockX() == to.getBlockX()
                && from.getBlockZ() == to.getBlockZ()
                && Objects.equals(from.getWorld(), to.getWorld())) {
            return;
        }

        Claim fromClaim = claimManager.getClaimAt(from);
        Claim toClaim = claimManager.getClaimAt(to);
        if (isSameClaim(fromClaim, toClaim)) {
            return;
        }

        Player player = event.getPlayer();
        if (toClaim != null && !claimManager.flagResolver().isAllowed(player, toClaim, LandFlag.MOVE)) {
            event.setCancelled(true);
            notifyDenied(player, "messages.land-deny-move", "&c你沒有權限進入領地 &f" + toClaim.name() + "&c。");
            return;
        }

        if (toClaim != null) {
            String ownerName = resolveOwnerName(toClaim.owner());
            player.sendActionBar(BaseMenu.colorizeItemText(
                    "&a進入領地：&f" + toClaim.name() + " &7(" + ownerName + ")"
            ));
        } else if (fromClaim != null) {
            player.sendActionBar(BaseMenu.colorizeItemText(
                    "&7已離開領地：&f" + fromClaim.name()
            ));
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onPlayerTeleport(PlayerTeleportEvent event) {
        if (!claimManager.settings().isEnabled()) {
            return;
        }
        Location to = event.getTo();
        if (to == null) {
            return;
        }
        Claim toClaim = claimManager.getClaimAt(to);
        if (toClaim == null) {
            return;
        }

        Player player = event.getPlayer();
        FlagResolver resolver = claimManager.flagResolver();
        if (!resolver.isAllowed(player, toClaim, LandFlag.TP)
                || !resolver.isAllowed(player, toClaim, LandFlag.MOVE)) {
            event.setCancelled(true);
            notifyDenied(player, "messages.land-deny-tp", "&c你沒有權限傳送至領地 &f" + toClaim.name() + "&c。");
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent event) {
        lastDenyNotifyMs.remove(event.getPlayer().getUniqueId());
    }

    /**
     * 若針對特定玩家或領地明確設定了 DESTROY/PLACE，優先以該細項為準；否則參考總開關 BUILD。
     */
    private boolean canBreakOrPlace(Player player, Claim claim, LandFlag specificFlag) {
        FlagResolver resolver = claimManager.flagResolver();
        if (resolver.isAdminBypass(player) || claim.owner().equals(player.getUniqueId())) {
            return true;
        }
        UUID uuid = player.getUniqueId();
        boolean hasSpecificOverride = claim.getPlayerFlag(uuid, specificFlag) != FlagState.INHERIT
                || claim.getClaimFlag(specificFlag) != FlagState.INHERIT;
        if (hasSpecificOverride) {
            return resolver.isAllowed(player, claim, specificFlag);
        }
        return resolver.isAllowed(player, claim, LandFlag.BUILD)
                || resolver.isAllowed(player, claim, specificFlag);
    }

    private boolean isUsableBlock(Material type) {
        return USE_BLOCKS.contains(type)
                || Tag.DOORS.isTagged(type)
                || Tag.TRAPDOORS.isTagged(type)
                || Tag.FENCE_GATES.isTagged(type)
                || Tag.BUTTONS.isTagged(type)
                || Tag.PRESSURE_PLATES.isTagged(type);
    }

    private boolean isSameClaim(Claim a, Claim b) {
        if (a == b) {
            return true;
        }
        return a != null && b != null && a.id().equals(b.id());
    }

    private String resolveOwnerName(UUID ownerUuid) {
        OfflinePlayer offline = Bukkit.getOfflinePlayer(ownerUuid);
        String name = offline.getName();
        return (name != null && !name.isBlank()) ? name : "未知玩家";
    }

    private void notifyDenied(Player player, String path, String defaultMsg) {
        long now = System.currentTimeMillis();
        UUID uuid = player.getUniqueId();
        Long last = lastDenyNotifyMs.get(uuid);
        if (last != null && (now - last) < NOTIFY_COOLDOWN_MS) {
            return;
        }
        lastDenyNotifyMs.put(uuid, now);
        BaseMenu.sendConfigMessage(plugin, player, path, defaultMsg);
    }
}